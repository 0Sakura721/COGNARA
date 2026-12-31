package com.cognara.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.ui.TeacherTts
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Planar YUV 4:2:0 frame (BT.601 limited range), chroma at half resolution. */
internal class YuvPlanes(val y: ByteArray, val u: ByteArray, val v: ByteArray)

/** Parsed WAV payload: raw interleaved PCM plus its format. */
internal class WavPcm(
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val pcm: ByteArray,
) {
    val durationMs: Long
        get() = VideoExport.pcmDurationMs(pcm.size, sampleRate, channels, bitsPerSample)
}

/**
 * MP4 export: 1280×720, 15 fps, about 4 seconds per scene (cover included),
 * simple cross-fade between scenes, narration burned in as a subtitle bar
 * **and** spoken on an AAC audio track synthesized scene by scene with the
 * system TTS engine. Each scene lasts max(4 s, narration + tail) so audio
 * and picture stay aligned.
 *
 * Honest degradation: if TTS is unavailable / has no Chinese voice, a WAV
 * cannot be parsed, or AAC encoding / muxing with audio fails, the export
 * falls back to the silent video and [ExportResult.audioNote] says why.
 * Individual scenes whose synthesis fails stay silent within an otherwise
 * voiced video, also noted. The UI copy must surface [ExportResult]
 * instead of promising audio unconditionally.
 *
 * Implementation: narration WAVs are parsed to PCM, normalized to mono
 * 24 kHz, and streamed slot by slot (silence-padded) into the AAC
 * encoder — no whole-timeline PCM copy ever exists. Encoded audio is
 * interleaved with the AVC video samples by presentation timestamp into
 * [MediaMuxer]. Video slots are rendered on demand inside the encode
 * loop: only the current slot's YUV planes (plus the next slot's during
 * a cross-fade) are alive, and each [Bitmap] is recycled as soon as its
 * YUV conversion is done, so memory does not grow with scene count.
 * The AVC encoder runs in byte-buffer mode (`COLOR_FormatYUV420Flexible`,
 * filled through [MediaCodec.getInputImage] so plane strides are
 * honoured). Timestamps come from the frame/sample index, so export runs
 * as fast as the encoders allow instead of in real time.
 *
 * Any encoder/muxer failure returns a null file (partial file deleted)
 * instead of crashing; coroutine cancellation is rethrown after cleanup.
 * [onProgress] is invoked off the main thread (except possibly during
 * TTS synthesis) with values in 0f..1f.
 */
object VideoExport {

    const val WIDTH = 1280
    const val HEIGHT = 720
    const val FPS = 15
    const val SECONDS_PER_SCENE = 4
    private const val FRAMES_PER_SCENE = FPS * SECONDS_PER_SCENE
    private const val TRANSITION_FRAMES = 8
    private const val BIT_RATE = 2_500_000
    private const val TIMEOUT_US = 10_000L

    /** Narration timeline format: mono 16-bit PCM at this rate, AAC-LC. */
    internal const val AUDIO_SAMPLE_RATE = 24_000
    private const val AUDIO_BIT_RATE = 64_000

    /** Quiet tail after each scene's narration before the next scene. */
    internal const val AUDIO_TAIL_MS = 300L

    /** Per-scene narration cap so one huge scene cannot stall the export. */
    internal const val MAX_NARRATION_CHARS = 800

    /** Whole-export TTS budget; past it the export degrades to silent. */
    private const val TTS_TOTAL_TIMEOUT_MS = 180_000L

    /** Export outcome: [file] null on failure; audio honesty in the rest. */
    data class ExportResult(
        val file: File?,
        val audioIncluded: Boolean,
        val audioNote: String,
    )

    /**
     * Export [course] to an MP4 in the app Downloads folder (also
     * published to the system Downloads collection on Android 10+),
     * with TTS narration audio when synthesis works. See [ExportResult].
     */
    suspend fun exportWithAudio(
        context: Context,
        course: Course,
        onProgress: (Float) -> Unit,
    ): ExportResult {
        val appContext = context.applicationContext
        val file = withContext(Dispatchers.IO) {
            runCatching {
                ExportFiles.uniqueFile(
                    ExportFiles.downloadsDir(appContext),
                    ExportFiles.safeName(course.title) + ".mp4",
                )
            }.getOrNull()
        } ?: return ExportResult(null, false, "无法创建导出文件")
        val scenes = course.scenes.ifEmpty {
            listOf(Scene(title = course.title.ifBlank { "COGNARA 课堂" }, body = course.summary))
        }
        val slotCount = scenes.size + 1 // cover + scenes

        // 1) Synthesize narration and lay out the audio timeline. Any
        //    failure here degrades to silent video with an honest note.
        var audioNote = ""
        var plan: AudioPlan? = null
        try {
            val (built, note) = buildAudioPlan(appContext, course, scenes) { fraction ->
                onProgress(fraction * 0.25f)
            }
            plan = built
            audioNote = note
        } catch (e: CancellationException) {
            runCatching { file.delete() }
            throw e
        } catch (e: Exception) {
            audioNote = "语音合成失败（${e.message ?: "未知错误"}），已降级为无声视频，讲解以字幕呈现"
        }

        // 2) AAC-encode the timeline up front; failure also degrades.
        var encodedAudio: EncodedAudio? = null
        if (plan != null) {
            encodedAudio = try {
                withContext(Dispatchers.Default) { encodeAac(plan) }
            } catch (e: CancellationException) {
                runCatching { file.delete() }
                throw e
            } catch (e: Exception) {
                audioNote = "音频编码失败（${e.message ?: "未知错误"}），已降级为无声视频，讲解以字幕呈现"
                null
            }
        }
        var audioIncluded = encodedAudio != null
        val slotFrames = if (audioIncluded && plan != null) {
            plan.slotFrames
        } else {
            List(slotCount) { FRAMES_PER_SCENE }
        }

        // 3) Encode video (+ interleaved audio). If the muxed export
        //    fails while audio was included, retry once silent.
        val ok = try {
            withContext(Dispatchers.Default) {
                encode(course, scenes, file, slotFrames, encodedAudio) { fraction ->
                    onProgress(0.25f + fraction * 0.75f)
                }
            }
            file.exists() && file.length() > 0
        } catch (e: CancellationException) {
            runCatching { file.delete() }
            throw e
        } catch (e: Exception) {
            if (!audioIncluded) {
                false
            } else {
                audioIncluded = false
                audioNote = "带音频导出失败（${e.message ?: "未知错误"}），已降级为无声视频，讲解以字幕呈现"
                runCatching { file.delete() }
                try {
                    withContext(Dispatchers.Default) {
                        encode(
                            course, scenes, file,
                            List(slotCount) { FRAMES_PER_SCENE }, null,
                        ) { fraction -> onProgress(0.25f + fraction * 0.75f) }
                    }
                    file.exists() && file.length() > 0
                } catch (retry: CancellationException) {
                    runCatching { file.delete() }
                    throw retry
                } catch (retry: Exception) {
                    false
                }
            }
        }
        if (!ok) {
            runCatching { file.delete() }
            return ExportResult(null, false, audioNote)
        }
        ExportFiles.publishToDownloads(appContext, file, "video/mp4")
        runCatching { onProgress(1f) }
        return ExportResult(file, audioIncluded, audioNote)
    }

    /** Compatibility wrapper for callers that only need the file. */
    suspend fun export(
        context: Context,
        course: Course,
        onProgress: (Float) -> Unit,
    ): File? = exportWithAudio(context, course, onProgress).file

    /* ---------------- narration plan (TTS -> PCM timeline) ---------------- */

    private class AudioPlan(
        /** Mono 16-bit PCM per slot at [AUDIO_SAMPLE_RATE]; null = silent. */
        val slotPcm: List<ByteArray?>,
        /** Video frames per slot (cover first), aligned to [slotPcm]. */
        val slotFrames: List<Int>,
    )

    /** Text spoken for the cover slot. Pure; unit-tested. */
    internal fun coverNarration(course: Course): String {
        val title = course.title.ifBlank { "COGNARA 课堂" }
        val summary = course.summary.trim()
        return if (summary.isBlank()) title else "$title。$summary"
    }

    /** Text spoken for one scene: narration, falling back to body. Pure. */
    internal fun sceneNarration(scene: Scene): String =
        scene.narration.ifBlank { SimDsl.stripFromBody(scene.body) }.trim()

    /** Frames a slot needs so its narration fits (min 4 s). Pure. */
    internal fun slotFramesForAudio(audioMs: Long): Int {
        val neededMs = maxOf(SECONDS_PER_SCENE * 1000L, audioMs + AUDIO_TAIL_MS)
        val frames = (neededMs * FPS + 999) / 1000
        return frames.toInt().coerceAtLeast(FRAMES_PER_SCENE)
    }

    /**
     * Synthesize every slot's narration and build the PCM timeline.
     * Returns (plan, note); plan is null when no slot produced audio.
     */
    private suspend fun buildAudioPlan(
        context: Context,
        course: Course,
        scenes: List<Scene>,
        onProgress: (Float) -> Unit,
    ): Pair<AudioPlan?, String> {
        val texts = listOf(coverNarration(course)) + scenes.map { sceneNarration(it) }
        if (texts.all { it.isBlank() }) {
            return null to "课程没有旁白文本，导出为无声视频，讲解以字幕呈现"
        }
        // Unique subdir per export: concurrent exports (or a leftover
        // from a killed one) must not share / delete each other's WAVs.
        val tempDir = File(
            context.cacheDir,
            "cognara-export-tts/" + UUID.randomUUID().toString(),
        )
        val slotPcm = arrayOfNulls<ByteArray>(texts.size)
        var failedSlots = 0
        var truncatedSlots = 0
        var timedOut = false
        try {
            // TextToSpeech wants a Looper thread; synthesis itself suspends.
            // A total budget bounds the whole narration phase: past it we
            // degrade to a silent export instead of hanging forever.
            val finished = withTimeoutOrNull(TTS_TOTAL_TIMEOUT_MS) {
                withContext(Dispatchers.Main) {
                    val tts = TeacherTts(context)
                    try {
                        texts.forEachIndexed { index, rawText ->
                            currentCoroutineContext().ensureActive()
                            val text = rawText.trim()
                            if (text.isNotBlank()) {
                                if (text.length > MAX_NARRATION_CHARS) truncatedSlots++
                                val wavFile = File(tempDir, "slot-$index.wav")
                                val synthesized = tts.synthesizeToFile(
                                    text.take(MAX_NARRATION_CHARS), wavFile,
                                )
                                val pcm = if (synthesized) {
                                    // Reading + WAV parsing + resampling are
                                    // CPU/IO work: keep them off the main
                                    // thread TTS needed for its Looper.
                                    withContext(Dispatchers.Default) {
                                        runCatching { wavFile.readBytes() }.getOrNull()
                                            ?.let { bytes -> parseWav(bytes) }
                                            ?.let { wav -> normalizeNarrationPcm(wav) }
                                            ?.takeIf { it.isNotEmpty() }
                                    }
                                } else {
                                    null
                                }
                                if (pcm != null) slotPcm[index] = pcm else failedSlots++
                            }
                            runCatching { onProgress((index + 1).toFloat() / texts.size) }
                        }
                    } finally {
                        tts.shutdown()
                    }
                }
            }
            timedOut = finished == null
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
        if (timedOut) {
            return null to "语音合成超时，已降级为无声视频，讲解以字幕呈现"
        }
        val voicedSlots = slotPcm.count { it != null }
        if (voicedSlots == 0) {
            return null to "语音合成不可用（设备没有可用的中文语音引擎，或合成失败），" +
                "已降级为无声视频，讲解以字幕呈现"
        }
        val slotFrames = slotPcm.map { pcm ->
            slotFramesForAudio(
                if (pcm == null) {
                    0
                } else {
                    pcmDurationMs(pcm.size, AUDIO_SAMPLE_RATE, 1, 16)
                },
            )
        }
        // No timeline copy: the AAC encoder streams these segments with
        // silence padding, so slot PCM exists exactly once.
        val note = buildString {
            append("已包含语音讲解（$voicedSlots/${texts.size} 段合成成功）")
            if (failedSlots > 0) append("，$failedSlots 段合成失败、该段静音")
            if (truncatedSlots > 0) {
                append("，$truncatedSlots 段旁白超过 $MAX_NARRATION_CHARS 字、只朗读前段")
            }
        }
        return AudioPlan(slotPcm.toList(), slotFrames) to note
    }

    /* ---------------- WAV / PCM pure helpers (unit-tested) ---------------- */

    /** Duration of raw PCM in milliseconds. Pure. */
    internal fun pcmDurationMs(
        pcmBytes: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
    ): Long {
        val bytesPerSecond = sampleRate.toLong() * channels * (bitsPerSample / 8)
        if (bytesPerSecond <= 0) return 0
        return pcmBytes.toLong() * 1000 / bytesPerSecond
    }

    /**
     * Parse a RIFF/WAVE file into its PCM payload. Only uncompressed PCM
     * (format 1, or extensible wrapping PCM) is accepted; anything else —
     * truncated, compressed, missing chunks — returns null so the caller
     * degrades instead of muxing garbage. Pure.
     */
    internal fun parseWav(bytes: ByteArray): WavPcm? {
        if (bytes.size < 44) return null
        if (!bytes.asciiAt(0, "RIFF") || !bytes.asciiAt(8, "WAVE")) return null
        var audioFormat = -1
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var dataStart = -1
        var dataSize = 0
        var offset = 12
        while (offset + 8 <= bytes.size) {
            val chunkId = bytes.ascii(offset, 4)
            val chunkSize = bytes.u32le(offset + 4)
            val chunkStart = offset + 8
            if (chunkSize < 0 || chunkStart > bytes.size) return null
            val available = minOf(chunkSize.toLong(), (bytes.size - chunkStart).toLong())
            when (chunkId) {
                "fmt " -> {
                    if (available < 16) return null
                    audioFormat = bytes.u16le(chunkStart)
                    channels = bytes.u16le(chunkStart + 2)
                    sampleRate = bytes.u32le(chunkStart + 4).toInt()
                    bitsPerSample = bytes.u16le(chunkStart + 14)
                }
                "data" -> {
                    dataStart = chunkStart
                    dataSize = available.toInt()
                }
            }
            // Chunks are word-aligned: odd sizes carry one pad byte.
            val advance = chunkStart + chunkSize + (chunkSize and 1)
            if (advance <= offset || advance > Int.MAX_VALUE) break
            offset = advance.toInt()
            if (dataStart >= 0 && audioFormat >= 0) break
        }
        // 0xFFFE = WAVE_FORMAT_EXTENSIBLE; TTS engines emit plain PCM (1),
        // extensible files from them still carry PCM samples.
        if (audioFormat != 1 && audioFormat != 0xFFFE) return null
        if (channels <= 0 || sampleRate <= 0 || bitsPerSample <= 0) return null
        if (dataStart < 0 || dataSize <= 0) return null
        val frameBytes = channels * (bitsPerSample / 8)
        if (frameBytes <= 0) return null
        val usable = dataSize - (dataSize % frameBytes)
        if (usable <= 0) return null
        return WavPcm(
            sampleRate = sampleRate,
            channels = channels,
            bitsPerSample = bitsPerSample,
            pcm = bytes.copyOfRange(dataStart, dataStart + usable),
        )
    }

    private fun ByteArray.ascii(offset: Int, length: Int): String =
        String(this, offset, length, Charsets.US_ASCII)

    private fun ByteArray.asciiAt(offset: Int, expected: String): Boolean =
        size >= offset + expected.length && ascii(offset, expected.length) == expected

    private fun ByteArray.u16le(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or ((this[offset + 1].toInt() and 0xFF) shl 8)

    private fun ByteArray.u32le(offset: Int): Long =
        (this[offset].toLong() and 0xFF) or
            ((this[offset + 1].toLong() and 0xFF) shl 8) or
            ((this[offset + 2].toLong() and 0xFF) shl 16) or
            ((this[offset + 3].toLong() and 0xFF) shl 24)

    /** Interleaved 16-bit PCM -> mono by channel averaging. Pure. */
    internal fun downmixToMono16(pcm: ByteArray, channels: Int): ByteArray {
        if (channels <= 1) return pcm.copyOf(pcm.size - (pcm.size % 2))
        val frameBytes = channels * 2
        val frames = pcm.size / frameBytes
        val out = ByteArray(frames * 2)
        for (frame in 0 until frames) {
            var sum = 0
            for (channel in 0 until channels) {
                sum += readSample16(pcm, frame * frameBytes + channel * 2)
            }
            writeSample16(out, frame * 2, sum / channels)
        }
        return out
    }

    /** Mono 16-bit PCM sample-rate conversion, linear interpolation. Pure. */
    internal fun resampleMono16(pcm: ByteArray, fromRate: Int, toRate: Int): ByteArray {
        if (fromRate <= 0 || toRate <= 0 || pcm.size < 2) return ByteArray(0)
        if (fromRate == toRate) return pcm.copyOf(pcm.size - (pcm.size % 2))
        val inSamples = pcm.size / 2
        val outSamples = (inSamples.toLong() * toRate / fromRate).toInt()
        if (outSamples <= 0) return ByteArray(0)
        val out = ByteArray(outSamples * 2)
        for (i in 0 until outSamples) {
            val sourcePos = i.toLong() * fromRate / toRate
            val index = sourcePos.toInt().coerceAtMost(inSamples - 1)
            val next = minOf(index + 1, inSamples - 1)
            val fraction = (i.toLong() * fromRate % toRate).toFloat() / toRate
            val a = readSample16(pcm, index * 2)
            val b = readSample16(pcm, next * 2)
            writeSample16(out, i * 2, (a + (b - a) * fraction).toInt())
        }
        return out
    }

    /**
     * WAV -> mono 16-bit PCM at [AUDIO_SAMPLE_RATE], or null when the WAV
     * is not 16-bit PCM (the only shape Android TTS writes). Pure.
     */
    internal fun normalizeNarrationPcm(wav: WavPcm): ByteArray? {
        if (wav.bitsPerSample != 16) return null
        val mono = downmixToMono16(wav.pcm, wav.channels)
        if (mono.isEmpty()) return null
        return resampleMono16(mono, wav.sampleRate, AUDIO_SAMPLE_RATE)
            .takeIf { it.isNotEmpty() }
    }

    private fun readSample16(pcm: ByteArray, byteOffset: Int): Int {
        val value = (pcm[byteOffset].toInt() and 0xFF) or
            ((pcm[byteOffset + 1].toInt() and 0xFF) shl 8)
        return if (value >= 0x8000) value - 0x10000 else value
    }

    private fun writeSample16(pcm: ByteArray, byteOffset: Int, sample: Int) {
        val clamped = sample.coerceIn(-32768, 32767)
        pcm[byteOffset] = (clamped and 0xFF).toByte()
        pcm[byteOffset + 1] = ((clamped shr 8) and 0xFF).toByte()
    }

    /* ---------------- AAC encoding (timeline -> samples) ---------------- */

    private class AacSample(val ptsUs: Long, val data: ByteArray, val flags: Int)

    private class EncodedAudio(val format: MediaFormat, val samples: List<AacSample>)

    /**
     * Encode the narration to AAC samples in memory, streaming the slot
     * PCM (silence-padded to each slot's frame count) into the encoder
     * chunk by chunk. Throws on failure.
     */
    private fun encodeAac(plan: AudioPlan): EncodedAudio {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC, AUDIO_SAMPLE_RATE, 1,
        ).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BIT_RATE)
            setInteger(
                MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC,
            )
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val samples = mutableListOf<AacSample>()
            var outputFormat: MediaFormat? = null
            val info = MediaCodec.BufferInfo()
            // Streaming feeder over slot segments + silence padding.
            val samplesPerFrame = AUDIO_SAMPLE_RATE / FPS // 1600, exact
            val slotBytes = plan.slotFrames.map { it.toLong() * samplesPerFrame * 2 }
            val totalBytes = slotBytes.sum()
            var fedBytes = 0L
            var slotIndex = 0
            var slotOffset = 0L
            val chunk = ByteArray(8192)
            fun fillChunk(limit: Int): Int {
                val cap = minOf(limit, chunk.size)
                var written = 0
                while (written < cap && slotIndex < slotBytes.size) {
                    val remainingInSlot = slotBytes[slotIndex] - slotOffset
                    if (remainingInSlot <= 0) {
                        slotIndex++
                        slotOffset = 0
                        continue
                    }
                    val want = minOf((cap - written).toLong(), remainingInSlot)
                        .toInt()
                    val pcm = plan.slotPcm.getOrNull(slotIndex)
                    val fromPcm = if (pcm != null && slotOffset < pcm.size) {
                        minOf(want.toLong(), pcm.size - slotOffset).toInt()
                    } else {
                        0
                    }
                    if (fromPcm > 0) {
                        pcm!!.copyInto(
                            chunk, written, slotOffset.toInt(),
                            slotOffset.toInt() + fromPcm,
                        )
                    }
                    if (want > fromPcm) {
                        chunk.fill(0, written + fromPcm, written + want)
                    }
                    written += want
                    slotOffset += want
                }
                return written
            }
            var inputDone = false
            var outputDone = false
            var stallRounds = 0
            while (!outputDone) {
                var progressed = false
                if (!inputDone) {
                    val inputIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        progressed = true
                        val buffer = encoder.getInputBuffer(inputIndex)
                            ?: error("no audio input buffer")
                        if (fedBytes < totalBytes) {
                            val count = fillChunk(buffer.capacity())
                            buffer.clear()
                            buffer.put(chunk, 0, count)
                            val ptsUs = (fedBytes / 2) * 1_000_000L / AUDIO_SAMPLE_RATE
                            encoder.queueInputBuffer(inputIndex, 0, count, ptsUs, 0)
                            fedBytes += count
                        } else {
                            val ptsUs = (totalBytes / 2) * 1_000_000L / AUDIO_SAMPLE_RATE
                            encoder.queueInputBuffer(
                                inputIndex, 0, 0, ptsUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        }
                    }
                }
                while (true) {
                    val outputIndex = encoder.dequeueOutputBuffer(
                        info, if (inputDone) TIMEOUT_US else 0L,
                    )
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            progressed = true
                            outputFormat = encoder.outputFormat
                        }
                        outputIndex >= 0 -> {
                            progressed = true
                            val buffer = encoder.getOutputBuffer(outputIndex)
                            val isConfig =
                                info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                            if (!isConfig && info.size > 0 && buffer != null) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val data = ByteArray(info.size)
                                buffer.get(data)
                                samples += AacSample(
                                    info.presentationTimeUs, data, info.flags,
                                )
                            }
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                        else -> break
                    }
                    if (outputDone) break
                }
                if (progressed) {
                    stallRounds = 0
                } else if (++stallRounds > 600) {
                    error("audio encoder stalled")
                }
            }
            val finalFormat = outputFormat ?: encoder.outputFormat
            check(samples.isNotEmpty()) { "audio encoder produced no samples" }
            return EncodedAudio(finalFormat, samples)
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
        }
    }

    /* ---------------- video (+ audio) muxing ---------------- */

    private suspend fun encode(
        course: Course,
        scenes: List<Scene>,
        file: File,
        slotFrames: List<Int>,
        audio: EncodedAudio?,
        onProgress: (Float) -> Unit,
    ) {
        // Frame 0 block is the cover; then one frame block per scene.
        // Slots render on demand inside the encode loop: only the
        // current slot's planes (plus the next slot's while cross-fading)
        // stay alive, however many scenes the course has.
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            val totalFrames = slotFrames.sum()
            var currentSlot = -1
            var currentPlanes: YuvPlanes? = null
            var nextPlanes: YuvPlanes? = null

            fun renderSlot(slot: Int): YuvPlanes {
                val bitmap = if (slot == 0) {
                    renderCover(course, scenes.size, audio != null)
                } else {
                    renderScene(course, scenes[slot - 1], slot - 1, scenes.size)
                }
                try {
                    return bitmapToYuv(bitmap)
                } finally {
                    bitmap.recycle()
                }
            }

            fun planesForFrame(frameIndex: Int): YuvPlanes {
                var slot = 0
                var within = frameIndex
                while (slot < slotFrames.lastIndex && within >= slotFrames[slot]) {
                    within -= slotFrames[slot]
                    slot++
                }
                if (slot != currentSlot) {
                    // Advance: the prefetched next slot becomes current.
                    currentPlanes = if (slot == currentSlot + 1 && nextPlanes != null) {
                        nextPlanes
                    } else {
                        renderSlot(slot)
                    }
                    currentSlot = slot
                    nextPlanes = null
                }
                val slotLength = slotFrames[slot]
                val fadeStart = slotLength - TRANSITION_FRAMES
                if (within >= fadeStart && slot < slotFrames.lastIndex) {
                    val next = nextPlanes ?: renderSlot(slot + 1).also { nextPlanes = it }
                    val alpha = (within - fadeStart + 1).toFloat() / (TRANSITION_FRAMES + 1)
                    return blendPlanes(currentPlanes!!, next, alpha)
                }
                return currentPlanes!!
            }

            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT,
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val muxerObj = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = muxerObj

            val info = MediaCodec.BufferInfo()
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            var audioSampleIndex = 0

            // Write every audio sample due by [upToPtsUs] so the two
            // tracks interleave in presentation order.
            fun flushAudio(upToPtsUs: Long) {
                if (audio == null || audioTrackIndex < 0) return
                while (audioSampleIndex < audio.samples.size &&
                    audio.samples[audioSampleIndex].ptsUs <= upToPtsUs
                ) {
                    val sample = audio.samples[audioSampleIndex]
                    val bufferInfo = MediaCodec.BufferInfo().apply {
                        set(0, sample.data.size, sample.ptsUs, sample.flags)
                    }
                    muxerObj.writeSampleData(
                        audioTrackIndex, ByteBuffer.wrap(sample.data), bufferInfo,
                    )
                    audioSampleIndex++
                }
            }

            var frameIndex = 0
            var inputDone = false
            var outputDone = false
            var stallRounds = 0
            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                var progressed = false
                if (!inputDone) {
                    val inputIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        progressed = true
                        if (frameIndex < totalFrames) {
                            val size = fillInputBuffer(
                                encoder, inputIndex,
                                planesForFrame(frameIndex),
                            )
                            val ptsUs = frameIndex * 1_000_000L / FPS
                            encoder.queueInputBuffer(inputIndex, 0, size, ptsUs, 0)
                            frameIndex++
                            runCatching { onProgress(frameIndex.toFloat() / totalFrames) }
                        } else {
                            val ptsUs = totalFrames * 1_000_000L / FPS
                            encoder.queueInputBuffer(
                                inputIndex, 0, 0, ptsUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        }
                    }
                }
                // Drain whatever output is ready.
                while (true) {
                    val outputIndex = encoder.dequeueOutputBuffer(
                        info, if (inputDone) TIMEOUT_US else 0L,
                    )
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            progressed = true
                            if (videoTrackIndex < 0) {
                                videoTrackIndex = muxerObj.addTrack(encoder.outputFormat)
                                if (audio != null) {
                                    audioTrackIndex = muxerObj.addTrack(audio.format)
                                }
                                muxerObj.start()
                                muxerStarted = true
                            }
                        }
                        outputIndex >= 0 -> {
                            progressed = true
                            val buffer = encoder.getOutputBuffer(outputIndex)
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                info.size = 0
                            }
                            if (info.size > 0 && buffer != null) {
                                check(muxerStarted) { "encoder output before format change" }
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                muxerObj.writeSampleData(videoTrackIndex, buffer, info)
                                flushAudio(info.presentationTimeUs)
                            }
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                        else -> break
                    }
                    if (outputDone) break
                }
                if (progressed) {
                    stallRounds = 0
                } else if (++stallRounds > 600) {
                    error("encoder stalled")
                }
            }
            // Any audio past the last video timestamp still belongs in.
            flushAudio(Long.MAX_VALUE)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    private fun fillInputBuffer(codec: MediaCodec, index: Int, planes: YuvPlanes): Int {
        val image = runCatching { codec.getInputImage(index) }.getOrNull()
        if (image != null && image.planes.size >= 3) {
            fillPlane(image.planes[0], planes.y, WIDTH, HEIGHT)
            fillPlane(image.planes[1], planes.u, WIDTH / 2, HEIGHT / 2)
            fillPlane(image.planes[2], planes.v, WIDTH / 2, HEIGHT / 2)
            return 0 // size must be 0 when the input Image was filled
        }
        // Fallback for encoders without an input Image: assume NV12 layout
        // (Y plane followed by interleaved UV). Rare; failure still returns
        // a null file from export instead of crashing.
        val buffer = codec.getInputBuffer(index) ?: error("no input buffer")
        buffer.clear()
        buffer.put(planes.y)
        val chroma = planes.u.size
        val interleaved = ByteArray(chroma * 2)
        for (i in 0 until chroma) {
            interleaved[i * 2] = planes.u[i]
            interleaved[i * 2 + 1] = planes.v[i]
        }
        buffer.put(interleaved)
        return planes.y.size + interleaved.size
    }

    private fun fillPlane(
        plane: android.media.Image.Plane,
        src: ByteArray,
        srcWidth: Int,
        srcHeight: Int,
    ) {
        val buffer = plane.buffer
        buffer.clear()
        if (plane.pixelStride == 1) {
            for (row in 0 until srcHeight) {
                buffer.position(row * plane.rowStride)
                buffer.put(src, row * srcWidth, srcWidth)
            }
        } else {
            for (row in 0 until srcHeight) {
                val rowBase = row * plane.rowStride
                val srcBase = row * srcWidth
                for (col in 0 until srcWidth) {
                    buffer.put(rowBase + col * plane.pixelStride, src[srcBase + col])
                }
            }
        }
    }

    private fun bitmapToYuv(bitmap: Bitmap): YuvPlanes {
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        return rgbToYuv(pixels, WIDTH, HEIGHT)
    }

    /** ARGB pixels → planar YUV420 (BT.601 limited range). Pure; unit-tested. */
    internal fun rgbToYuv(pixels: IntArray, width: Int, height: Int): YuvPlanes {
        val yPlane = ByteArray(width * height)
        val uPlane = ByteArray(width / 2 * (height / 2))
        val vPlane = ByteArray(width / 2 * (height / 2))
        for (row in 0 until height) {
            for (col in 0 until width) {
                val pixel = pixels[row * width + col]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yPlane[row * width + col] = y.coerceIn(0, 255).toByte()
                if (row % 2 == 0 && col % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val chromaIndex = (row / 2) * (width / 2) + col / 2
                    uPlane[chromaIndex] = u.coerceIn(0, 255).toByte()
                    vPlane[chromaIndex] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return YuvPlanes(yPlane, uPlane, vPlane)
    }

    /** Linear blend of two frames; [alpha] 0 = [a], 1 = [b]. Pure; unit-tested. */
    internal fun blendPlanes(a: YuvPlanes, b: YuvPlanes, alpha: Float): YuvPlanes {
        fun blend(x: ByteArray, y: ByteArray): ByteArray {
            val out = ByteArray(x.size)
            val keep = 1f - alpha
            for (i in x.indices) {
                val value = (x[i].toInt() and 0xFF) * keep + (y[i].toInt() and 0xFF) * alpha
                out[i] = value.toInt().coerceIn(0, 255).toByte()
            }
            return out
        }
        return YuvPlanes(blend(a.y, b.y), blend(a.u, b.u), blend(a.v, b.v))
    }

    /* ---------------- frame rendering (Canvas) ---------------- */

    private data class Palette(val bg: Int, val accent: Int)

    private val palettes = listOf(
        Palette(Color.rgb(18, 28, 48), Color.rgb(94, 156, 255)),
        Palette(Color.rgb(16, 40, 36), Color.rgb(64, 199, 160)),
        Palette(Color.rgb(42, 26, 52), Color.rgb(190, 130, 255)),
        Palette(Color.rgb(48, 32, 18), Color.rgb(255, 176, 92)),
        Palette(Color.rgb(20, 36, 54), Color.rgb(92, 200, 235)),
    )

    private fun renderCover(course: Course, sceneCount: Int, audioIncluded: Boolean): Bitmap {
        val palette = palettes[0]
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.bg)
        drawAccentBar(canvas, palette)
        var y = 150f
        y += drawText(canvas, "COGNARA 课堂", 80f, y, 30f, palette.accent, bold = true)
        y += 18f
        y += drawText(
            canvas, course.title.ifBlank { "COGNARA 课堂" }, 80f, y, 64f,
            Color.WHITE, bold = true, maxLines = 2,
        )
        y += 16f
        if (course.summary.isNotBlank()) {
            y += drawText(
                canvas, course.summary, 80f, y, 32f,
                Color.rgb(198, 210, 228), maxLines = 3,
            )
        }
        drawText(
            canvas, if (audioIncluded) {
                "共 $sceneCount 个场景 · 含语音讲解，字幕同步呈现"
            } else {
                "共 $sceneCount 个场景 · 无声视频，讲解以字幕呈现"
            },
            80f, HEIGHT - 120f, 28f, Color.rgb(160, 176, 200),
        )
        return bitmap
    }

    private fun renderScene(course: Course, scene: Scene, index: Int, total: Int): Bitmap {
        val palette = palettes[(index + 1) % palettes.size]
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.bg)
        drawAccentBar(canvas, palette)

        var y = 56f
        drawText(
            canvas, "${index + 1} / $total · ${scene.type.label}", 80f, y, 28f,
            palette.accent, bold = true,
        )
        drawText(
            canvas, course.title, WIDTH - 480f, y, 26f,
            Color.rgb(150, 166, 192), maxWidth = 400,
        )
        y += 54f
        y += drawText(
            canvas, scene.title.ifBlank { "场景 ${index + 1}" }, 80f, y, 52f,
            Color.WHITE, bold = true, maxLines = 2,
        )
        y += 14f
        if (scene.body.isNotBlank()) {
            y += drawText(
                canvas, SimDsl.stripFromBody(scene.body), 80f, y, 31f,
                Color.rgb(205, 216, 235), maxLines = 3,
            )
            y += 10f
        }
        val lines = sceneLines(scene)
        val subtitleTop = HEIGHT - 128f
        for (line in lines) {
            if (y > subtitleTop - 52f) break
            val height = measureText(line, 32f, WIDTH - 190, maxLines = 2)
            if (y + height > subtitleTop - 8f) break
            y += drawText(canvas, line, 96f, y, 32f, Color.WHITE, maxLines = 2)
            y += 12f
        }

        // Subtitle bar: narration, falling back to the scene body.
        val subtitle = scene.narration.ifBlank { SimDsl.stripFromBody(scene.body) }.trim()
        if (subtitle.isNotBlank()) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(205, 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(64f, subtitleTop, WIDTH - 64f, HEIGHT - 36f), 18f, 18f, paint,
            )
            drawText(
                canvas, subtitle, 96f, subtitleTop + 16f, 29f, Color.WHITE,
                maxLines = 2, maxWidth = WIDTH - 192,
            )
        }
        // Progress segments.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent }
        val fraction = (index + 1).toFloat() / total.coerceAtLeast(1)
        canvas.drawRect(0f, HEIGHT - 8f, WIDTH * fraction, HEIGHT.toFloat(), paint)
        return bitmap
    }

    private fun sceneLines(scene: Scene): List<String> {
        val lines = mutableListOf<String>()
        scene.bullets.forEach { lines += "• $it" }
        if (scene.formula.isNotBlank()) lines += "公式：${scene.formula}"
        if (scene.type == SceneType.SIM) {
            lines += "交互仿真（${scene.simKind.ifBlank { "模板" }}）请在 App 内动手操作"
        }
        if (scene.code.isNotBlank()) {
            scene.code.lines().filter { it.isNotBlank() }.take(4).forEach { lines += it }
        }
        scene.questions.forEachIndexed { qi, q -> lines += "测验 ${qi + 1}：${q.prompt}" }
        scene.milestones.forEach { lines += (if (it.done) "☑ " else "☐ ") + it.title }
        scene.gamePairs.forEach { lines += "配对：${it.substringBefore('=')} → ?" }
        if (scene.mindNodes.isNotEmpty()) lines += scene.mindNodes.joinToString(" · ")
        return lines
    }

    private fun drawAccentBar(canvas: Canvas, palette: Palette) {
        val paint = Paint().apply { color = palette.accent }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 10f, paint)
        canvas.drawCircle(WIDTH - 90f, 86f, 54f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
        })
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun layout(
        text: String,
        size: Float,
        color: Int,
        bold: Boolean,
        maxWidth: Int,
        maxLines: Int,
    ): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, textPaint(size, color, bold), maxWidth.coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, 1.18f)
        .setMaxLines(maxLines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()

    private fun measureText(text: String, size: Float, maxWidth: Int, maxLines: Int): Float =
        layout(text, size, Color.WHITE, bold = false, maxWidth = maxWidth, maxLines = maxLines)
            .height.toFloat()

    /** Draw wrapped text at ([x], [y]); returns the height consumed. */
    private fun drawText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        bold: Boolean = false,
        maxLines: Int = 1,
        maxWidth: Int = WIDTH - 160,
    ): Float {
        if (text.isBlank()) return 0f
        val layout = layout(text, size, color, bold, maxWidth, maxLines)
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }
}
