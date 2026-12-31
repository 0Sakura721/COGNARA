package com.cognara.app.transcribe

/**
 * 音视频文件转写的纯逻辑：路径决策（BYOK Whisper 兼容接口 vs 诚实降级）、
 * 时间戳格式化、segments 排版、降级笔记骨架。全部不依赖 Android 框架，
 * 可在纯 JVM 单元测试里跑（见 CognaraV7SyncTest）。
 *
 * 诚实原则：设备上的实时语音识别只能听麦克风，不能转已有文件，
 * 所以没有可用转写接口时绝不假装转写成功——只生成带音轨信息与
 * 时间戳锚点的笔记骨架，并明说未转写的原因与开启方法。
 */

/** Whisper 兼容接口常见单文件上限（OpenAI 为 25MB），超过不上传。 */
const val TRANSCRIBE_MAX_UPLOAD_BYTES: Long = 25L * 1024 * 1024

const val DEFAULT_TRANSCRIBE_MODEL: String = "whisper-1"

/** 转写接口通常接受的扩展名（音频 + 常见视频容器，服务端抽音轨）。 */
object TranscribeFormats {
    val supportedExtensions: Set<String> = setOf(
        "mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr",
        "mp4", "mov", "m4v", "webm", "mkv", "3gp",
    )

    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase().trim()

    fun isSupported(fileName: String): Boolean =
        extensionOf(fileName) in supportedExtensions

    fun mimeTypeOf(fileName: String): String = when (extensionOf(fileName)) {
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "aac" -> "audio/aac"
        "wav" -> "audio/wav"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "amr" -> "audio/amr"
        "mp4", "m4v" -> "video/mp4"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "3gp" -> "video/3gpp"
        else -> "application/octet-stream"
    }

    fun isVideo(fileName: String): Boolean =
        mimeTypeOf(fileName).startsWith("video/")

    /**
     * multipart 文件名清洗：去掉引号、换行与控制字符（会破坏
     * Content-Disposition 头、甚至注入额外表单字段），路径分隔符
     * 也换掉，只留纯文件名。清洗后为空则用兜底名。
     */
    fun sanitizeFileName(fileName: String): String {
        val cleaned = fileName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .map { c ->
                if (c == '"' || c == '\'' || c.isISOControl()) '_' else c
            }
            .joinToString("")
            .trim()
            .trim('.')
        return cleaned.ifBlank { "audio.bin" }
    }
}

/** 抽到的音轨信息（MediaExtractor / MediaMetadataRetriever），降级骨架用。 */
data class AudioTrackInfo(
    val durationMs: Long = 0L,
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val mimeType: String = "",
    val hasAudioTrack: Boolean = false,
) {
    val durationSeconds: Long get() = (durationMs + 999) / 1000
}

/** 转写路径决策结果。 */
sealed interface TranscribeDecision {
    /** 走 BYOK Whisper 兼容接口。 */
    data object UseApi : TranscribeDecision

    /** 诚实降级：只生成笔记骨架，[reason] 直接展示给用户。 */
    data class Degrade(val reason: String) : TranscribeDecision
}

object TranscribeDecider {

    /**
     * 决策顺序：格式不支持 -> 没配 Key/地址 -> 文件超上限 -> 用接口。
     * [fileSizeBytes] 未知时传 -1：先按可用接口处理，拷贝时再以
     * 上限截断并降级（见 TranscribeEngine）。
     */
    fun decide(
        fileName: String,
        fileSizeBytes: Long,
        baseUrl: String,
        hasApiKey: Boolean,
        maxUploadBytes: Long = TRANSCRIBE_MAX_UPLOAD_BYTES,
    ): TranscribeDecision {
        if (!TranscribeFormats.isSupported(fileName)) {
            return TranscribeDecision.Degrade(
                "这个文件格式（.${TranscribeFormats.extensionOf(fileName).ifBlank { "未知" }}）" +
                    "转写接口一般不接受。支持 mp3/m4a/wav/ogg/flac 与 mp4/mov/webm 等，" +
                    "先转成这些格式再试。本次只生成了笔记骨架，没有转写出文字。",
            )
        }
        if (!hasApiKey || baseUrl.isBlank()) {
            return TranscribeDecision.Degrade(
                "还没有配置模型 API Key，无法调用转写接口。去「我的 → 模型（BYOK）」" +
                    "填好支持 Whisper 兼容转写的服务商地址与 Key 后再转写。" +
                    "本次只生成了带时间戳的笔记骨架，没有转写出文字。",
            )
        }
        if (fileSizeBytes > maxUploadBytes) {
            return TranscribeDecision.Degrade(
                "文件 ${formatBytes(fileSizeBytes)} 超过转写接口单文件上限 " +
                    "${formatBytes(maxUploadBytes)}，没有上传。把文件剪成几段或压缩后再逐段转写。" +
                    "本次只生成了带时间戳的笔记骨架，没有转写出文字。",
            )
        }
        return TranscribeDecision.UseApi
    }

    /** 接口调用失败后的降级说明（保留原始错误，不吞掉）。 */
    fun degradeAfterApiFailure(errorMessage: String): String =
        "转写接口调用失败：$errorMessage。本次只生成了带时间戳的笔记骨架，" +
            "没有转写出文字；检查「我的 → 模型（BYOK）」的地址/Key 与转写模型名后可重试。"

    fun formatBytes(bytes: Long): String = when {
        bytes < 0 -> "未知大小"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    }
}

/** Whisper verbose_json 的一个分段。 */
data class TranscriptSegment(
    val startSeconds: Double,
    val endSeconds: Double,
    val text: String,
)

object TranscriptFormat {

    /** 秒 -> mm:ss，满一小时 -> h:mm:ss。负数按 0 处理。 */
    fun timestamp(seconds: Double): String {
        val total = seconds.coerceAtLeast(0.0).toLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) {
            "%d:%02d:%02d".format(h, m, s)
        } else {
            "%02d:%02d".format(m, s)
        }
    }

    fun timestampMs(ms: Long): String = timestamp(ms.coerceAtLeast(0L) / 1000.0)

    /**
     * segments -> 带时间戳分段的转写稿：
     * ```
     * [00:00] 第一段文字
     * [00:12] 第二段文字
     * ```
     * 空文本段跳过；没有 segments 时回退到整段文本。
     */
    fun formatSegments(segments: List<TranscriptSegment>, fallbackText: String): String {
        val lines = segments
            .filter { it.text.isNotBlank() }
            .sortedBy { it.startSeconds }
            .map { "[${timestamp(it.startSeconds)}] ${it.text.trim()}" }
        return if (lines.isNotEmpty()) lines.joinToString("\n") else fallbackText.trim()
    }

    /** 转写稿知识库文档正文：来源说明 + 分段正文，可直接 @引用。 */
    fun transcriptDocContent(
        fileName: String,
        model: String,
        segments: List<TranscriptSegment>,
        fullText: String,
        durationMs: Long = 0L,
    ): String {
        val builder = StringBuilder()
        builder.appendLine("来源文件：$fileName")
        builder.appendLine("转写方式：Whisper 兼容接口（模型 $model）")
        if (durationMs > 0) builder.appendLine("时长：${timestampMs(durationMs)}")
        builder.appendLine()
        builder.append(formatSegments(segments, fullText))
        return builder.toString().trim()
    }

    /**
     * 降级笔记骨架：音轨信息 + 未转写原因 + 按时长铺的时间戳锚点，
     * 用户点开原文件边听边往锚点后补笔记。
     */
    fun skeletonDocContent(
        fileName: String,
        info: AudioTrackInfo,
        reason: String,
    ): String {
        val builder = StringBuilder()
        builder.appendLine("来源文件：$fileName")
        builder.appendLine("状态：未转写（笔记骨架）")
        builder.appendLine()
        builder.appendLine("【为什么没有转写】")
        builder.appendLine(reason)
        builder.appendLine()
        builder.appendLine("【音轨信息】")
        if (info.durationMs > 0) {
            builder.appendLine("时长：${timestampMs(info.durationMs)}")
        } else {
            builder.appendLine("时长：没能读出（文件可能损坏或格式特殊）")
        }
        if (info.hasAudioTrack) {
            val rate = if (info.sampleRateHz > 0) "${info.sampleRateHz} Hz" else "未知采样率"
            val channels = when (info.channelCount) {
                1 -> "单声道"
                2 -> "双声道"
                else -> if (info.channelCount > 0) "${info.channelCount} 声道" else "未知声道"
            }
            builder.appendLine("音轨：$rate · $channels" +
                if (info.mimeType.isNotBlank()) " · ${info.mimeType}" else "")
        } else {
            builder.appendLine("音轨：没找到音频轨道（可能是无声视频或格式特殊）")
        }
        builder.appendLine()
        builder.appendLine("【时间戳笔记】边听边在锚点后补记：")
        anchorSeconds(info.durationMs).forEach { second ->
            builder.appendLine("[${timestamp(second.toDouble())}] ")
        }
        return builder.toString().trim()
    }

    /**
     * 骨架锚点间隔：短文件密、长文件疏，总锚点数控制在约 30 个内。
     * 时长未知时只给 00:00 一个锚点。
     */
    fun anchorSeconds(durationMs: Long): List<Long> {
        val durationSec = durationMs / 1000
        if (durationSec <= 0) return listOf(0L)
        val step = when {
            durationSec <= 120 -> 15L
            durationSec <= 600 -> 30L
            durationSec <= 1800 -> 60L
            else -> 120L
        }
        val anchors = mutableListOf<Long>()
        var at = 0L
        while (at < durationSec && anchors.size < 40) {
            anchors.add(at)
            at += step
        }
        return anchors
    }

    /** 知识库文档标题：文件名去扩展名 + 后缀标记。 */
    fun docTitle(fileName: String, transcribed: Boolean): String {
        val base = fileName.substringBeforeLast('.').ifBlank { fileName }
        return if (transcribed) "$base · 转写稿" else "$base · 笔记骨架（未转写）"
    }

    fun sourceLabel(fileName: String, transcribed: Boolean): String =
        if (transcribed) "音视频转写 · $fileName" else "音视频笔记骨架（未转写）· $fileName"
}

/** 转写接口 URL 拼接（与 ChatClient.chatUrl 同一套版本段规则）。 */
object TranscribeUrls {
    fun transcriptionsUrl(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        return when {
            base.endsWith("/audio/transcriptions") -> base
            Regex("""/v\d+$""").containsMatchIn(base) -> "$base/audio/transcriptions"
            else -> "$base/v1/audio/transcriptions"
        }
    }
}
