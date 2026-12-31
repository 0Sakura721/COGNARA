package com.cognara.app.transcribe

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.cognara.app.net.ModelConfigValidator
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 转写进度阶段（UI 显示百分比 + 阶段说明，可取消）。 */
data class TranscribeProgress(
    val stage: String,
    val fraction: Float,
)

/** 转写结果：真转写稿或诚实降级的笔记骨架，二选一、绝不混淆。 */
sealed interface TranscribeOutcome {
    val fileName: String
    val docTitle: String
    val docContent: String
    val sourceLabel: String
    val message: String

    data class Transcribed(
        override val fileName: String,
        override val docTitle: String,
        override val docContent: String,
        override val sourceLabel: String,
        override val message: String,
        val segmentCount: Int,
    ) : TranscribeOutcome

    data class Degraded(
        override val fileName: String,
        override val docTitle: String,
        override val docContent: String,
        override val sourceLabel: String,
        override val message: String,
        val reason: String,
    ) : TranscribeOutcome
}

/**
 * 音视频文件转写引擎：
 * 1. MediaExtractor / MediaMetadataRetriever 探音轨信息；
 * 2. [TranscribeDecider] 决策：有 Key 且文件不超上限走 Whisper
 *    兼容接口，否则诚实降级为时间戳笔记骨架；
 * 3. 接口失败同样降级骨架并保留原始错误，不假装转写成功。
 *
 * 大文件不做假分片：超过接口上限直接明说并建议剪段/压缩
 * （压缩音频按字节切分并不保证可解码，宁可诚实）。
 */
class TranscribeEngine(
    private val context: Context,
    private val client: TranscribeClient = TranscribeClient(),
) {
    fun cancel() = client.cancelAll()

    suspend fun transcribe(
        uri: Uri,
        baseUrl: String,
        apiKey: String,
        model: String,
        onProgress: (TranscribeProgress) -> Unit = {},
    ): TranscribeOutcome = withContext(Dispatchers.IO) {
        val fileName = queryDisplayName(uri).ifBlank { "音视频文件" }
        onProgress(TranscribeProgress("正在读取音轨信息…", 0.05f))
        val info = probeAudioTrack(uri)
        val size = querySize(uri)
        val decision = TranscribeDecider.decide(
            fileName = fileName,
            fileSizeBytes = size,
            baseUrl = baseUrl,
            hasApiKey = apiKey.isNotBlank(),
        )
        when (decision) {
            is TranscribeDecision.Degrade -> degraded(fileName, info, decision.reason)
            TranscribeDecision.UseApi -> {
                // 入口先校验接口地址（含明文 http 拦截）：地址不合法
                // 直接诚实降级，不把 Key 发去可疑地址。
                val urlError = ModelConfigValidator.validateBaseUrl(baseUrl)
                if (urlError != null) {
                    degraded(
                        fileName, info,
                        TranscribeDecider.degradeAfterApiFailure(urlError),
                    )
                } else {
                    try {
                        transcribeViaApi(
                            uri, fileName, info, baseUrl, apiKey, model, onProgress,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 不只 IOException：解析/拷贝/运行时异常一律降级
                        // 骨架并保留原因，不让转写入口直接崩掉。
                        if (e.message == "转写已取消") throw e
                        degraded(
                            fileName,
                            info,
                            TranscribeDecider.degradeAfterApiFailure(
                                e.message ?: "未知错误",
                            ),
                        )
                    }
                }
            }
        }
    }

    private suspend fun transcribeViaApi(
        uri: Uri,
        fileName: String,
        info: AudioTrackInfo,
        baseUrl: String,
        apiKey: String,
        model: String,
        onProgress: (TranscribeProgress) -> Unit,
    ): TranscribeOutcome {
        val effectiveModel = model.trim().ifBlank { DEFAULT_TRANSCRIBE_MODEL }
        // createTempFile 原子建唯一文件，避免同毫秒并发转写互相覆盖
        // 或被预先放置的同名文件劫持；扩展名只留字母数字。
        val safeExtension = TranscribeFormats.extensionOf(fileName)
            .filter { it.isLetterOrDigit() }
            .ifBlank { "bin" }
        val tempFile = File.createTempFile(
            "transcribe-", ".$safeExtension", context.cacheDir,
        )
        try {
            onProgress(TranscribeProgress("正在准备文件…", 0.1f))
            val copied = copyUriCapped(uri, tempFile, TRANSCRIBE_MAX_UPLOAD_BYTES)
            if (!copied) {
                return degraded(
                    fileName,
                    info,
                    TranscribeDecider.degradeAfterApiFailure(
                        "文件超过转写接口单文件上限 " +
                            TranscribeDecider.formatBytes(TRANSCRIBE_MAX_UPLOAD_BYTES) +
                            "，没有上传。把文件剪成几段或压缩后再逐段转写",
                    ),
                )
            }
            onProgress(TranscribeProgress("正在上传并转写…", 0.3f))
            val result = client.transcribe(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = effectiveModel,
                file = tempFile,
                fileName = TranscribeFormats.sanitizeFileName(fileName),
                onUploadProgress = { written, total ->
                    val fraction = if (total > 0) {
                        0.3f + 0.55f * (written.toFloat() / total.toFloat())
                    } else {
                        0.3f
                    }
                    onProgress(TranscribeProgress("正在上传并转写…", fraction))
                },
            )
            onProgress(TranscribeProgress("转写完成，正在存入知识库…", 0.95f))
            val content = TranscriptFormat.transcriptDocContent(
                fileName = fileName,
                model = effectiveModel,
                segments = result.segments,
                fullText = result.text,
                durationMs = info.durationMs,
            )
            return TranscribeOutcome.Transcribed(
                fileName = fileName,
                docTitle = TranscriptFormat.docTitle(fileName, transcribed = true),
                docContent = content,
                sourceLabel = TranscriptFormat.sourceLabel(fileName, transcribed = true),
                message = "转写完成：${result.text.length} 字" +
                    if (result.segments.isNotEmpty()) {
                        "（${result.segments.size} 个时间戳分段）"
                    } else {
                        ""
                    } + "，已存入知识库，@引用时会进入生成材料",
                segmentCount = result.segments.size,
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun degraded(
        fileName: String,
        info: AudioTrackInfo,
        reason: String,
    ): TranscribeOutcome.Degraded = TranscribeOutcome.Degraded(
        fileName = fileName,
        docTitle = TranscriptFormat.docTitle(fileName, transcribed = false),
        docContent = TranscriptFormat.skeletonDocContent(fileName, info, reason),
        sourceLabel = TranscriptFormat.sourceLabel(fileName, transcribed = false),
        message = "没有转写出文字，已生成时间戳笔记骨架存入知识库。$reason",
        reason = reason,
    )

    /* ---------------- SAF / MediaExtractor probing ---------------- */

    private fun queryDisplayName(uri: Uri): String = runCatching {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
        }.orEmpty()
    }.getOrDefault("")

    private fun querySize(uri: Uri): Long = runCatching {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.SIZE), null, null, null,
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    /**
     * 音轨信息：MediaExtractor 找 audio 轨道读采样率/声道/时长，
     * 时长再用 MediaMetadataRetriever 兜底。读不到就如实返回空信息，
     * 骨架里会明说没能读出。
     */
    private fun probeAudioTrack(uri: Uri): AudioTrackInfo {
        var durationMs = 0L
        var sampleRate = 0
        var channels = 0
        var mime = ""
        var hasAudio = false
        runCatching {
            val extractor = MediaExtractor()
            try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    extractor.setDataSource(
                        afd.fileDescriptor, afd.startOffset, afd.length,
                    )
                } ?: extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val trackMime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (!trackMime.startsWith("audio/")) continue
                    hasAudio = true
                    mime = trackMime
                    if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000
                    }
                    break
                }
            } finally {
                extractor.release()
            }
        }
        if (durationMs <= 0) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    durationMs = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION,
                    )?.toLongOrNull() ?: 0L
                    if (!hasAudio) {
                        hasAudio = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO,
                        ) == "yes"
                    }
                } finally {
                    retriever.release()
                }
            }
        }
        return AudioTrackInfo(
            durationMs = durationMs.coerceAtLeast(0L),
            sampleRateHz = sampleRate,
            channelCount = channels,
            mimeType = mime,
            hasAudioTrack = hasAudio,
        )
    }

    /** Stream-copy the picked file to cache, aborting past [capBytes]. */
    private suspend fun copyUriCapped(uri: Uri, target: File, capBytes: Long): Boolean {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("读不到所选文件")
        var total = 0L
        input.use { stream ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > capBytes) return false
                    output.write(buffer, 0, read)
                }
            }
        }
        return true
    }
}
