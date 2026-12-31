package com.cognara.app.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.cognara.app.engine.PlaybackRhythm
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

private const val SYNTH_TIMEOUT_MS = 90_000L
private const val TEACHER_UTTERANCE_ID = "cognara-teacher"

/**
 * One-shot narration synthesis for exporters: spins up a throwaway
 * [TeacherTts], synthesizes [text] to WAV [file], shuts the engine down.
 * False on any failure (no engine / no Chinese voice / timeout / empty
 * file) so the caller can degrade to silent output and say so.
 */
suspend fun synthesizeSpeechToWav(
    context: Context,
    text: String,
    file: File,
    rate: Float = 1.0f,
): Boolean {
    val tts = TeacherTts(context.applicationContext)
    return try {
        tts.setRate(rate)
        tts.synthesizeToFile(text, file)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    } finally {
        tts.shutdown()
    }
}

/** Android TextToSpeech wrapper for the teacher voice. */
class TeacherTts(context: Context) {
    @Volatile
    private var ready = false

    @Volatile
    private var initFailed = false
    private var pending: String? = null
    private var pendingPitch: Float? = null
    private var rate = 1.0f
    private var pitch = 1.0f

    // Real speaking state from utterance callbacks (not a UI timer).
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    // Null while the engine is still initializing; false when no
    // Chinese voice is available so the UI can say narration degraded
    // to subtitles instead of silently producing no sound.
    private val _chineseVoiceAvailable = MutableStateFlow<Boolean?>(null)
    val chineseVoiceAvailable: StateFlow<Boolean?> =
        _chineseVoiceAvailable.asStateFlow()

    // Sentence queue bookkeeping: one speak() call is queued sentence
    // by sentence with a silent breath between sentences, so the
    // teacher pauses at punctuation instead of reading in one rush.
    // Utterance ids look like "cognara-teacher-<seq>-<sentenceIndex>"
    // (gaps use "<seq>-gap-<index>"); only the last sentence finishing
    // clears the speaking state.
    @Volatile
    private var speakSeq = 0

    @Volatile
    private var lastUtteranceId: String? = null

    @Volatile
    private var sentenceOffsets: List<Int> = emptyList()

    // Character range of the original text currently being voiced,
    // from onRangeStart (API 26+); null when idle or unsupported, in
    // which case the subtitle karaoke falls back to its own pacing.
    private val _spokenRange = MutableStateFlow<IntRange?>(null)
    val spokenRange: StateFlow<IntRange?> = _spokenRange.asStateFlow()

    private fun utteranceIndex(id: String?): Int? {
        if (id == null || !id.startsWith(TEACHER_UTTERANCE_ID)) return null
        return id.substringAfterLast('-').toIntOrNull()
    }

    private fun installUtteranceListener() {
        runCatching {
            engine.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {
                        if (id == null || !id.startsWith(TEACHER_UTTERANCE_ID)) return
                        _speaking.value = true
                        val index = utteranceIndex(id)
                        val offset = index?.let { sentenceOffsets.getOrNull(it) }
                        if (offset != null) _spokenRange.value = offset..offset
                    }

                    override fun onRangeStart(
                        utteranceId: String?,
                        start: Int,
                        end: Int,
                        frame: Int,
                    ) {
                        val index = utteranceIndex(utteranceId) ?: return
                        val offset = sentenceOffsets.getOrNull(index) ?: return
                        _spokenRange.value = (offset + start)..(offset + end)
                    }

                    override fun onDone(id: String?) {
                        if (id != null && id == lastUtteranceId) {
                            _speaking.value = false
                            _spokenRange.value = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id != null && id == lastUtteranceId) {
                            _speaking.value = false
                            _spokenRange.value = null
                        }
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id != null && id == lastUtteranceId) {
                            _speaking.value = false
                            _spokenRange.value = null
                        }
                    }
                },
            )
        }
    }

    private val engine: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            installUtteranceListener()
            val availability = runCatching {
                engine.isLanguageAvailable(Locale.CHINA)
            }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            _chineseVoiceAvailable.value =
                availability >= TextToSpeech.LANG_AVAILABLE
            engine.language = Locale.CHINA
            engine.setSpeechRate(rate)
            engine.setPitch(pitch)
            pending?.let { text ->
                val p = pendingPitch
                if (p != null) speak(text, p) else speak(text)
            }
            pending = null
            pendingPitch = null
        } else {
            // No usable engine: synthesizeToFile must fail fast instead of
            // waiting out its timeout once per scene.
            initFailed = true
            _chineseVoiceAvailable.value = false
            _speaking.value = false
            pending = null
            pendingPitch = null
        }
    }

    fun setRate(value: Float) {
        rate = value.coerceIn(0.5f, 2.0f)
        if (ready) engine.setSpeechRate(rate)
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2.0f)
        if (ready) engine.setPitch(pitch)
    }

    fun speak(text: String) = speakInternal(text, null)

    /** Speak with a one-off pitch (does not change the stored pitch). */
    fun speak(text: String, pitch: Float) = speakInternal(text, pitch)

    private fun speakInternal(text: String, pitchOverride: Float?) {
        if (text.isBlank()) return
        if (!ready) {
            pending = text
            pendingPitch = pitchOverride
            return
        }
        engine.setPitch(pitchOverride?.coerceIn(0.5f, 2.0f) ?: pitch)
        val sentences = PlaybackRhythm.splitSentences(text)
            .ifEmpty { listOf(text.trim()) }
        // Map each sentence back to its offset in the original text so
        // onRangeStart can drive the subtitle karaoke highlight.
        val offsets = mutableListOf<Int>()
        var cursor = 0
        for (sentence in sentences) {
            val found = text.indexOf(sentence, cursor)
            val offset = if (found >= 0) found else cursor
            offsets.add(offset)
            cursor = offset + sentence.length
        }
        sentenceOffsets = offsets
        val seq = ++speakSeq
        lastUtteranceId = "$TEACHER_UTTERANCE_ID-$seq-${sentences.lastIndex}"
        _spokenRange.value = null
        sentences.forEachIndexed { index, sentence ->
            if (index > 0) {
                runCatching {
                    engine.playSilentUtterance(
                        PlaybackRhythm.sentenceGapMillis(sentences[index - 1]),
                        TextToSpeech.QUEUE_ADD,
                        "$TEACHER_UTTERANCE_ID-$seq-gap-$index",
                    )
                }
            }
            engine.speak(
                sentence,
                if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                "$TEACHER_UTTERANCE_ID-$seq-$index",
            )
        }
    }

    /** True once the engine finished initializing successfully. */
    val isReady: Boolean get() = ready

    /** Wait (polling) for engine init; false on timeout / init failure. */
    suspend fun awaitReady(timeoutMs: Long = 8_000): Boolean {
        var waited = 0L
        while (!ready && !initFailed && waited < timeoutMs) {
            delay(50)
            waited += 50
        }
        return ready
    }

    /**
     * Synthesize [text] to a WAV [file] (for MP4 export narration) and
     * suspend until the engine reports done/error. False when the engine
     * is unavailable, Chinese voice data is missing, synthesis errors or
     * times out, or the file ends up empty — callers degrade honestly
     * (silent video) instead of shipping a broken audio track. Not safe
     * to call concurrently on one instance; call sequentially.
     */
    suspend fun synthesizeToFile(text: String, file: File): Boolean {
        if (text.isBlank()) return false
        if (!awaitReady()) return false
        val languageAvailable = runCatching {
            engine.isLanguageAvailable(Locale.CHINA)
        }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        if (languageAvailable < TextToSpeech.LANG_AVAILABLE) return false
        runCatching {
            engine.language = Locale.CHINA
            engine.setSpeechRate(rate)
            engine.setPitch(pitch)
            file.parentFile?.mkdirs()
            if (file.exists()) file.delete()
        }
        val utteranceId = "cognara-synth-" + UUID.randomUUID().toString()
        val finished = withTimeoutOrNull<Boolean>(SYNTH_TIMEOUT_MS) {
            suspendCancellableCoroutine<Boolean> { cont ->
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) = Unit
                    override fun onDone(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(true)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(id: String?) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }

                    override fun onError(id: String?, errorCode: Int) {
                        if (id == utteranceId && cont.isActive) cont.resume(false)
                    }
                })
                val result = runCatching {
                    engine.synthesizeToFile(text, null, file, utteranceId)
                }.getOrDefault(TextToSpeech.ERROR)
                if (result != TextToSpeech.SUCCESS && cont.isActive) cont.resume(false)
                cont.invokeOnCancellation { runCatching { engine.stop() } }
            }
        }
        // Synthesis borrowed the utterance listener; give it back so
        // speaking state keeps tracking teacher narration afterwards.
        installUtteranceListener()
        _spokenRange.value = null
        _speaking.value = false
        return finished == true && file.exists() && file.length() > 44
    }

    fun stop() {
        pending = null
        pendingPitch = null
        lastUtteranceId = null
        _spokenRange.value = null
        _speaking.value = false
        runCatching { engine.stop() }
    }

    fun shutdown() {
        lastUtteranceId = null
        _spokenRange.value = null
        _speaking.value = false
        runCatching {
            engine.stop()
            engine.shutdown()
        }
    }
}

@Composable
fun rememberTeacherTts(rate: Float): TeacherTts = rememberTeacherTts(rate, 1.0f)

@Composable
fun rememberTeacherTts(rate: Float, pitch: Float): TeacherTts {
    val context = LocalContext.current
    val tts = remember { TeacherTts(context) }
    DisposableEffect(tts) {
        onDispose { tts.shutdown() }
    }
    LaunchedEffect(rate) { tts.setRate(rate) }
    LaunchedEffect(pitch) { tts.setPitch(pitch) }
    return tts
}
