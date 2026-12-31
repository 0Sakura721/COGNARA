package com.cognara.app.transcribe

import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import com.cognara.app.net.readBodyLimited
import com.cognara.app.net.redactCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject

/** 转写接口返回：整段文本 + 可选分段（verbose_json）。 */
data class TranscriptionResult(
    val text: String,
    val segments: List<TranscriptSegment>,
)

/**
 * BYOK Whisper 兼容转写客户端：POST {base}/audio/transcriptions
 * （multipart：file + model + response_format=verbose_json）。
 * 上传进度按已写字节回调；[cancelAll] 可中断。错误诚实映射：
 * 404 多半是服务商不支持转写接口，明说而不是假装成功。
 */
class TranscribeClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(600, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    private val activeCalls: MutableSet<Call> =
        Collections.newSetFromMap(ConcurrentHashMap())

    fun cancelAll() {
        activeCalls.forEach { runCatching { it.cancel() } }
    }

    /** RequestBody wrapper reporting written bytes for upload progress. */
    private class ProgressBody(
        private val file: File,
        private val mediaType: String,
        private val onProgress: (written: Long, total: Long) -> Unit,
    ) : RequestBody() {
        override fun contentType() = mediaType.toMediaType()
        override fun contentLength(): Long = file.length()

        override fun writeTo(sink: BufferedSink) {
            val total = file.length()
            var written = 0L
            file.source().use { source ->
                val buffer = okio.Buffer()
                while (true) {
                    val read = source.read(buffer, 64 * 1024)
                    if (read < 0) break
                    sink.write(buffer, read)
                    written += read
                    onProgress(written, total)
                }
            }
        }
    }

    suspend fun transcribe(
        baseUrl: String,
        apiKey: String,
        model: String,
        file: File,
        fileName: String,
        onUploadProgress: (written: Long, total: Long) -> Unit = { _, _ -> },
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) throw IOException("还没有填 API Key，无法调用转写接口")
        val effectiveModel = model.trim().ifBlank { DEFAULT_TRANSCRIBE_MODEL }
        val safeFileName = TranscribeFormats.sanitizeFileName(fileName)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                safeFileName,
                ProgressBody(
                    file,
                    TranscribeFormats.mimeTypeOf(safeFileName),
                    onUploadProgress,
                ),
            )
            .addFormDataPart("model", effectiveModel)
            .addFormDataPart("response_format", "verbose_json")
            .build()
        val request = Request.Builder()
            .url(TranscribeUrls.transcriptionsUrl(baseUrl))
            .header("Authorization", "Bearer $apiKey")
            .post(body)
            .build()
        val call = http.newCall(request)
        activeCalls.add(call)
        // 协程取消连带取消 OkHttp call，不等读超时。
        val cancelHandle = currentCoroutineContext()[Job]
            ?.invokeOnCompletion { cause ->
            if (cause is CancellationException) runCatching { call.cancel() }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    // 错误体只读 4KB detail。
                    val detail = runCatching {
                        readBodyLimited(response.body, 4L * 1024)
                    }.getOrDefault("")
                    throw IOException(describeHttp(response.code, detail))
                }
                // 转写响应限 8MB，超限抛中文异常而不是吃满内存。
                val text = readBodyLimited(
                    response.body,
                    MAX_RESPONSE_BYTES,
                    overflowMessage = "转写接口返回内容过大（超过 8MB 上限），已中止处理",
                )
                parseResult(text)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            if (call.isCanceled()) throw IOException("转写已取消")
            // Already-worded HTTP errors pass through; network ones map.
            if (e.message?.contains("转写") == true ||
                e.message?.contains("接口") == true
            ) {
                throw e
            }
            throw IOException(describeNetwork(e))
        } finally {
            cancelHandle?.dispose()
            activeCalls.remove(call)
        }
    }

    companion object {
        /** 转写响应体上限。 */
        const val MAX_RESPONSE_BYTES: Long = 8L * 1024 * 1024
    }

    private fun parseResult(body: String): TranscriptionResult {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) throw IOException("转写接口返回了空内容")
        // Some compatible endpoints ignore verbose_json and return
        // plain text; accept it as the transcript without segments.
        if (!trimmed.startsWith("{")) {
            return TranscriptionResult(trimmed, emptyList())
        }
        val json = runCatching { JSONObject(trimmed) }.getOrNull()
            ?: throw IOException("转写接口返回的内容无法解析")
        val text = json.optString("text").trim()
        val segments = mutableListOf<TranscriptSegment>()
        val arr = json.optJSONArray("segments")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val segmentText = obj.optString("text").trim()
                if (segmentText.isEmpty()) continue
                segments.add(
                    TranscriptSegment(
                        startSeconds = obj.optDouble("start", 0.0),
                        endSeconds = obj.optDouble("end", 0.0),
                        text = segmentText,
                    ),
                )
            }
        }
        if (text.isEmpty() && segments.isEmpty()) {
            throw IOException("转写接口没有返回文字（音频可能没有人声）")
        }
        return TranscriptionResult(
            text = text.ifBlank { segments.joinToString("") { it.text } },
            segments = segments,
        )
    }

    private fun describeHttp(code: Int, detail: String): String {
        val hint = when {
            code == 401 || code == 403 ->
                "API Key 无效或没有转写权限（$code），检查 Key 是否填对"
            code == 404 ->
                "转写接口不存在（404）：当前服务商可能不支持 Whisper 兼容转写，" +
                    "换支持转写的服务商或检查接口地址"
            code == 400 ->
                "转写请求被拒绝（400）：模型名或文件格式可能不被支持，检查转写模型名"
            code == 413 -> "文件太大被接口拒绝（413），剪成几段或压缩后再转写"
            code == 429 -> "请求太频繁或额度不足（429），稍后再试或检查账户余额"
            code in 500..599 -> "转写服务商那边出错了（$code），稍后再试"
            else -> "转写接口返回 $code"
        }
        val trimmed = redactCredentials(detail).trim().take(200)
        return if (trimmed.isEmpty()) hint else "$hint：$trimmed"
    }

    private fun describeNetwork(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "转写连接超时：网络太慢或接口地址不可达，检查网络后重试"
        is UnknownHostException -> "找不到这个域名：检查接口地址拼写和网络连接"
        is SSLException -> "HTTPS 证书校验失败：接口地址可能不对，或网络被拦截"
        is IOException -> "转写网络请求失败：${error.message ?: "未知网络错误"}"
        else -> "转写请求失败：${error.message ?: "未知错误"}"
    }
}
