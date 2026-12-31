package com.cognara.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Pure transcript assembly (no Android types), unit-tested on the JVM.
 * Continuous recognition delivers one segment per utterance; segments are
 * joined into readable Chinese text.
 */
object TranscriptText {

    private val sentenceEnders = setOf('。', '！', '？', '…', '.', '!', '?')
    private val clauseEnders = setOf('，', '、', '；', '：', ',', ';', ':')

    /**
     * Join recognized [segments] in order: blanks dropped, an immediately
     * repeated segment (a common restart echo) dropped, and a "。" is
     * inserted between segments when the previous one has no ending
     * punctuation of its own.
     */
    fun joinSegments(segments: List<String>): String {
        val sb = StringBuilder()
        var lastSegment: String? = null
        for (raw in segments) {
            val segment = raw.trim()
            if (segment.isEmpty() || segment == lastSegment) continue
            lastSegment = segment
            if (sb.isNotEmpty()) {
                val prev = sb.last()
                if (prev !in sentenceEnders && prev !in clauseEnders && prev != '\n') {
                    sb.append('。')
                }
            }
            sb.append(segment)
        }
        return sb.toString()
    }

    /** Live display text: committed segments plus the in-flight partial. */
    fun mergePartial(committed: String, partial: String): String {
        val tail = partial.trim()
        if (tail.isEmpty()) return committed
        if (committed.isBlank()) return tail
        return joinSegments(listOf(committed, tail))
    }
}

private fun recognizerIntent(partialResults: Boolean): Intent =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
        )
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.CHINA.toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partialResults)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
    }

private fun recognitionErrorText(error: Int): String = when (error) {
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
        "没有麦克风权限，无法语音输入；请在系统设置里允许 COGNARA 使用麦克风，或打字输入"
    SpeechRecognizer.ERROR_NO_MATCH,
    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
    -> "没听清，再试一次或打字输入"
    SpeechRecognizer.ERROR_NETWORK,
    SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
    -> "语音识别需要网络，当前网络不可用"
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别服务正忙，稍后再试"
    else -> "语音识别失败（错误码 $error），可以打字输入"
}

private fun firstResult(results: Bundle?): String =
    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        ?.firstOrNull()
        .orEmpty()

/**
 * Voice question button backed by the system SpeechRecognizer.
 *
 * Honest failure modes: no recognizer on the device, or the microphone
 * permission is missing/denied (the RECORD_AUDIO permission must also be
 * declared in the manifest) — both surface through [onError] instead of
 * silently doing nothing.
 */
@Composable
fun VoiceInputButton(
    onText: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    // Live mic level (-2..10 dB-ish) + partial transcript, so the
    // learner sees the button actually hearing them.
    var rms by remember { mutableStateOf(0f) }
    var partial by remember { mutableStateOf("") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    // True after the user taps stop: stopListening() asks the service
    // to finish and still deliver its final result, so the recognizer
    // must stay alive until onResults / onError (the terminal states),
    // which destroy it. Destroying immediately discarded the result.
    var stopping by remember { mutableStateOf(false) }

    fun destroyRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        listening = false
        stopping = false
        rms = 0f
        partial = ""
    }

    fun stop() {
        val sr = recognizer
        if (sr == null) {
            listening = false
            return
        }
        stopping = true
        listening = false
        runCatching { sr.stopListening() }
            .onFailure { destroyRecognizer() }
    }

    DisposableEffect(Unit) {
        onDispose { destroyRecognizer() }
    }

    fun start() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("这台设备没有可用的语音识别服务，可以打字提问")
            return
        }
        destroyRecognizer()
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { rms = rmsdB }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                // Not terminal: the final result is still coming.
                if (!stopping) listening = false
            }

            override fun onError(error: Int) {
                val wasStopping = stopping
                destroyRecognizer()
                // A no-match right after a manual stop is just the
                // user ending early, not an error worth a message.
                if (wasStopping && error == SpeechRecognizer.ERROR_NO_MATCH) {
                    return
                }
                onError(recognitionErrorText(error))
            }

            override fun onResults(results: Bundle?) {
                destroyRecognizer()
                val text = firstResult(results)
                if (text.isNotBlank()) onText(text) else onError("没听清，再试一次或打字提问")
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partial = firstResult(partialResults)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        runCatching { sr.startListening(recognizerIntent(partialResults = true)) }
            .onFailure {
                destroyRecognizer()
                onError("语音识别启动失败，可以打字提问")
            }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) start()
        else onError("没有麦克风权限，无法语音提问；可以打字提问，或到系统设置里开启权限")
    }

    val tokens = cognaraTokens()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            if (listening) {
                val transition = rememberInfiniteTransition(label = "micPulse")
                val pulse by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        tween(1200, easing = LinearEasing),
                        RepeatMode.Restart,
                    ),
                    label = "micPulsePhase",
                )
                Box(
                    Modifier.size((48f + 14f * pulse).dp)
                        .clip(CircleShape)
                        .background(
                            AtelierTheme.colors.error.copy(alpha = 0.16f * (1f - pulse)),
                        ),
                )
            }
            Box(
                modifier.size(48.dp).clip(CircleShape)
                    .semantics {
                        contentDescription = when {
                            listening -> "停止录音"
                            stopping -> "正在识别"
                            else -> "语音输入"
                        }
                        role = Role.Button
                        selected = listening
                    }
                    .background(
                        if (listening) AtelierTheme.colors.error.copy(alpha = 0.16f) else tokens.paper,
                    )
                    .border(
                        1.dp,
                        if (listening) AtelierTheme.colors.error.copy(alpha = 0.45f) else tokens.hairline,
                        CircleShape,
                    )
                    .clickable {
                        when {
                            listening -> stop()
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED -> start()
                            else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon(
                    if (listening) "stop" else "mic",
                    size = 22.dp,
                    tint = if (listening) {
                        AtelierTheme.colors.error
                    } else {
                        tokens.accent
                    },
                )
            }
        }
        if (listening) {
            Spacer(Modifier.heightIn(min = 6.dp))
            VoiceWaveform(rms = rms, color = AtelierTheme.colors.error)
            Text(
                partial.ifBlank { "正在听…说完点停止" },
                style = AtelierTheme.text.bodySmall,
                color = if (partial.isBlank()) tokens.softInk else tokens.ink,
                modifier = Modifier.widthIn(max = 190.dp).padding(top = 4.dp),
            )
        } else if (stopping) {
            Spacer(Modifier.heightIn(min = 6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "识别中",
                    style = AtelierTheme.text.bodySmall,
                    color = tokens.softInk,
                )
                Spacer(Modifier.width(6.dp))
                TypingDots(tokens.accent)
            }
        }
    }
}

/**
 * Five-bar mic level meter: bar heights follow the recognizer RMS so
 * the waveform dances with the learner's actual voice, with a gentle
 * idle sway so silence still looks alive rather than frozen.
 */
@Composable
internal fun VoiceWaveform(rms: Float, color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(900, easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "waveformPhase",
    )
    val level = ((rms + 2f) / 12f).coerceIn(0.06f, 1f)
    Row(
        modifier.heightIn(min = 26.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(5) { index ->
            val sway = 0.5f + 0.5f * sin((phase + index * 0.18f) * 2f * PI.toFloat())
            val height = 5f + 19f * level * (0.45f + 0.55f * sway) *
                if (index == 2) 1f else 0.78f
            Box(
                Modifier.width(4.dp).heightIn(min = height.dp, max = height.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color.copy(alpha = 0.55f + 0.45f * level)),
            )
        }
    }
}

/**
 * Continuous recording transcription panel: the system recognizer only
 * handles one utterance at a time, so this restarts it after every final
 * result (and after silence timeouts) and stitches segments together
 * with [TranscriptText], showing partial results live. The user reviews
 * / edits the text, then [onSave] hands it to the caller (the knowledge
 * base stores it as a doc). Recognition quality and network needs depend
 * entirely on the device's recognition service; when none is available
 * or errors keep repeating, that is said plainly via [onError] and the
 * panel stops instead of spinning.
 */
@Composable
fun TranscriptionPanel(
    onSave: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val handler = remember { Handler(Looper.getMainLooper()) }

    var active by remember { mutableStateOf(false) } // user wants recording
    var listening by remember { mutableStateOf(false) } // recognizer running
    var segments by remember { mutableStateOf<List<String>>(emptyList()) }
    var partial by remember { mutableStateOf("") }
    var editedText by remember { mutableStateOf<String?>(null) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var consecutiveErrors by remember { mutableStateOf(0) }
    var rms by remember { mutableStateOf(0f) }

    val committed = TranscriptText.joinSegments(segments)
    val displayText = editedText ?: TranscriptText.mergePartial(committed, partial)

    fun destroyRecognizer() {
        runCatching { recognizer?.destroy() }
        recognizer = null
        listening = false
    }

    fun finish(message: String?) {
        active = false
        partial = ""
        destroyRecognizer()
        if (message != null) onError(message)
    }

    // (Re)start one recognition round. Declared as a lateinit-style local
    // via a holder so the listener can schedule its own restart.
    val startRound = remember { arrayOfNulls<() -> Unit>(1) }
    startRound[0] = {
        if (active) {
            destroyRecognizer()
            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { listening = true }
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) { rms = rmsdB }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onError(error: Int) {
                    listening = false
                    partial = ""
                    if (!active) return
                    when (error) {
                        // Silence between sentences is normal: keep going.
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> handler.postDelayed({ startRound[0]?.invoke() }, 250)
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            finish(recognitionErrorText(error))
                        else -> {
                            consecutiveErrors++
                            if (consecutiveErrors >= 3) {
                                finish(
                                    recognitionErrorText(error) +
                                        "。已停止转写，前面识别到的文字还在，可以保存或打字补充",
                                )
                            } else {
                                handler.postDelayed({ startRound[0]?.invoke() }, 600)
                            }
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    listening = false
                    val text = firstResult(results).trim()
                    partial = ""
                    if (text.isNotEmpty()) {
                        segments = segments + text
                        editedText = null
                        consecutiveErrors = 0
                    }
                    if (active) {
                        handler.postDelayed({ startRound[0]?.invoke() }, 250)
                    } else {
                        // Terminal result after a manual stop: release
                        // the recognizer now instead of waiting for the
                        // delayed force-clean.
                        destroyRecognizer()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    partial = firstResult(partialResults)
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            runCatching { sr.startListening(recognizerIntent(partialResults = true)) }
                .onFailure {
                    finish("语音识别启动失败，可以打字记录")
                }
        }
    }

    fun startTranscribing() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("这台设备没有可用的语音识别服务，无法录音转写；可以打字新建笔记")
            return
        }
        // Fold manual edits back into the segment list before continuing,
        // so continuing never silently discards corrections.
        editedText?.trim()?.takeIf { it.isNotEmpty() }?.let { segments = listOf(it) }
        editedText = null
        consecutiveErrors = 0
        active = true
        startRound[0]?.invoke()
    }

    fun stopTranscribing() {
        active = false
        // Let the in-flight utterance deliver its final result if it can;
        // force-clean shortly after either way.
        runCatching { recognizer?.stopListening() }
        handler.postDelayed({
            if (!active) {
                partial = ""
                destroyRecognizer()
            }
        }, 1_200)
    }

    DisposableEffect(Unit) {
        onDispose {
            active = false
            handler.removeCallbacksAndMessages(null)
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startTranscribing()
        } else {
            onError("没有麦克风权限，无法录音转写；可以打字新建笔记，或到系统设置里开启权限")
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "对着手机说话，识别会一段一段接下去；停下后可修改再保存为知识库资料。" +
                "识别由系统语音服务完成（部分设备需要网络），准确率以系统服务为准。",
            style = AtelierTheme.text.bodySmall,
            color = AtelierTheme.colors.onSurfaceVariant,
        )
        if (active || listening) {
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(AtelierTheme.colors.surfaceVariant.copy(alpha = 0.6f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VoiceWaveform(rms = rms, color = AtelierTheme.colors.error)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (listening) "正在听…" else "识别中…",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                }
                // Committed segments in ink, the in-flight partial in
                // accent bold so it reads as still-forming text.
                val committedText = TranscriptText.joinSegments(segments)
                val partialText = partial.trim()
                if (committedText.isBlank() && partialText.isBlank()) {
                    Text(
                        "开始说话吧",
                        style = AtelierTheme.text.bodyLarge,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                } else {
                    val tokens = cognaraTokens()
                    Text(
                        buildAnnotatedString {
                            if (committedText.isNotBlank()) {
                                withStyle(SpanStyle(color = tokens.ink)) {
                                    append(committedText)
                                }
                            }
                            if (partialText.isNotBlank()) {
                                if (committedText.isNotBlank()) append(" ")
                                withStyle(
                                    SpanStyle(
                                        color = tokens.accent,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                ) { append(partialText) }
                            }
                        },
                        style = AtelierTheme.text.bodyLarge,
                    )
                }
            }
        } else {
            OutlinedTextField(
                value = displayText,
                onValueChange = { editedText = it },
                label = { Text("转写文本（可修改）") },
                placeholder = { Text("点「开始转写」后对着手机说话") },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (active) {
                Button(onClick = { stopTranscribing() }) {
                    CognaraIcon("stop", size = 16.dp, tint = AtelierTheme.colors.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("停止转写")
                }
            } else {
                Button(onClick = {
                    if (ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        startTranscribing()
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) {
                    CognaraIcon("mic", size = 16.dp, tint = AtelierTheme.colors.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(if (segments.isEmpty()) "开始转写" else "继续转写")
                }
            }
            OutlinedButton(
                onClick = {
                    val text = displayText.trim()
                    if (text.isNotEmpty()) {
                        onSave(text)
                        segments = emptyList()
                        partial = ""
                        editedText = null
                    }
                },
                enabled = !active && displayText.isNotBlank(),
            ) {
                CognaraIcon("check", size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text("保存为资料")
            }
            if (segments.isNotEmpty() || displayText.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        segments = emptyList()
                        partial = ""
                        editedText = null
                    },
                    enabled = !active,
                ) { Text("清空") }
            }
        }
    }
}
