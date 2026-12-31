package com.cognara.app.net

import java.io.BufferedReader
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class ChatTurn(val role: String, val content: String)

/**
 * Rough token estimate from character counts (the API's real usage is not
 * read back). CJK characters are roughly one token each in most tokenizers;
 * other text averages about four characters per token. Always labelled as
 * an estimate in the UI.
 */
object UsageEstimator {
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (c in text) {
            if (c.code in 0x2E80..0x9FFF || c.code in 0xF900..0xFAFF || c.code in 0xFF00..0xFFEF) {
                cjk++
            } else if (!c.isWhitespace()) {
                other++
            }
        }
        return cjk + (other + 3) / 4
    }

    fun estimateInputTokens(turns: List<ChatTurn>): Int =
        turns.sumOf { estimateTokens(it.content) + 4 }
}

/** Validation for provider presets / custom endpoints, with Chinese messages. */
object ModelConfigValidator {

    /** Returns a Chinese error message, or null when [baseUrl] looks usable. */
    fun validateBaseUrl(baseUrl: String): String? {
        val url = baseUrl.trim()
        if (url.isEmpty()) return "请填写接口地址（Base URL）"
        if (url.any { it.isWhitespace() }) return "接口地址里不能有空格"
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return "接口地址要以 http:// 或 https:// 开头"
        }
        if (url.contains('?') || url.contains('#')) {
            return "接口地址不要带 ?参数 或 #锚点，只填到路径为止"
        }
        val uri = runCatching { URI(url) }.getOrNull()
            ?: return "接口地址格式不对，检查一下有没有多余符号"
        val host = uri.host
        if (host.isNullOrBlank()) return "接口地址缺少域名，例如 https://api.deepseek.com"
        if (uri.port != -1 && uri.port !in 1..65535) return "接口地址的端口号不对"
        if (uri.userInfo != null) return "接口地址不要带用户名密码，Key 填在下方输入框"
        // 明文 http 会把 API Key 与对话内容裸奔在网络上，只放行
        // 本机回环（本机 Ollama 等）；不做全局 cleartext 放行。
        if (uri.scheme.equals("http", ignoreCase = true) && !isLoopbackHost(host)) {
            return "http 是明文连接，API Key 和对话内容会被窃听，已拦截。" +
                "请改用 https 地址（只有本机 127.0.0.1 / localhost 可用 http）"
        }
        return null
    }

    /** 回环地址判定：localhost、127.0.0.0/8、::1。 */
    fun isLoopbackHost(host: String): Boolean {
        val normalized = host.trim().trim('[', ']').lowercase()
        if (normalized == "localhost" || normalized.endsWith(".localhost")) return true
        if (normalized == "::1") return true
        val parts = normalized.split('.')
        return parts.size == 4 && parts[0] == "127" &&
            parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
    }

    /** Returns a Chinese error message, or null when [model] looks usable. */
    fun validateModel(model: String): String? {
        val name = model.trim()
        if (name.isEmpty()) return "请填写模型名称"
        if (name.any { it.isWhitespace() || it.isISOControl() }) {
            return "模型名称里不能有空格或换行"
        }
        if (name.length > 200) return "模型名称太长了，检查是不是粘贴错了内容"
        return null
    }

    /** First validation error for the pair, or null when both are usable. */
    fun validate(baseUrl: String, model: String): String? =
        validateBaseUrl(baseUrl) ?: validateModel(model)
}

/** Outcome of a connection test, already worded for the settings UI. */
data class ConnectionTestResult(val ok: Boolean, val message: String)

/**
 * 错误 detail 可能回显请求头，展示前抹掉 Bearer/Basic 凭据，
 * 避免 API Key 被抄进界面、日志或截图。
 */
fun redactCredentials(detail: String): String = detail
    .replace(Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+"), "$1 ***")
    .replace(Regex("(?i)(authorization\\s*[:=]\\s*)\\S+"), "$1***")

/** Map an HTTP failure to an honest, actionable Chinese explanation. */
fun describeHttpError(code: Int, detail: String): String {
    val hint = when {
        code == 401 || code == 403 ->
            "API Key 无效或没有权限（$code），检查 Key 是否填对、账户是否开通"
        code == 404 ->
            "接口或模型不存在（404），检查接口地址和模型名称"
        code == 400 && detail.contains("model", ignoreCase = true) ->
            "模型名称可能不存在（400），检查模型名称是否与平台一致"
        code == 429 -> "请求太频繁或额度不足（429），稍后再试或检查账户余额"
        code in 500..599 -> "服务商那边出错了（$code），稍后再试"
        else -> "模型接口返回 $code"
    }
    val trimmed = redactCredentials(detail).trim().take(200)
    return if (trimmed.isEmpty()) hint else "$hint：$trimmed"
}

/** Map a network exception to an honest, actionable Chinese explanation. */
fun describeNetworkError(error: Throwable): String = when (error) {
    is SocketTimeoutException -> "连接超时：网络太慢或接口地址不可达，检查网络后重试"
    is UnknownHostException -> "找不到这个域名：检查接口地址拼写和网络连接"
    is SSLException -> "HTTPS 证书校验失败：接口地址可能不对，或网络被拦截"
    is IOException -> "网络请求失败：${error.message ?: "未知网络错误"}"
    else -> "请求失败：${error.message ?: "未知错误"}"
}

/**
 * SSE 一帧的解析结果。reasoning 与 content 分别累积、互不排斥：
 * 同一帧两者都有时都要收（旧实现收到 reasoning 就丢掉同帧 content）。
 * [error] 非空表示服务商在流中途发了 error 帧，调用方应抛错，
 * 不能把已收到的半截当成功。
 */
data class SseDelta(
    val content: String = "",
    val reasoning: String = "",
    val error: String? = null,
)

object SseParser {
    /** 解析 data: 后面的 JSON 文本；无法解析的帧返回空增量。 */
    fun parse(data: String): SseDelta {
        val json = runCatching { JSONObject(data) }.getOrNull()
            ?: return SseDelta()
        // error 帧：{"error":{"message":"..."}} 或 {"error":"..."}。
        val errorValue = json.opt("error")
        if (errorValue != null && errorValue != JSONObject.NULL) {
            val message = when (errorValue) {
                is JSONObject -> errorValue.optString("message")
                    .ifBlank { errorValue.optString("code") }
                is String -> errorValue
                else -> ""
            }
            return SseDelta(
                error = redactCredentials(message)
                    .ifBlank { "模型接口在生成中途返回了错误" },
            )
        }
        val choices = json.optJSONArray("choices") ?: return SseDelta()
        if (choices.length() == 0) return SseDelta()
        val first = choices.optJSONObject(0) ?: return SseDelta()
        val payload = first.optJSONObject("delta")
            ?: first.optJSONObject("message")
            ?: return SseDelta()
        val reasoning = (
            if (payload.isNull("reasoning_content")) "" else {
                payload.optString("reasoning_content")
            }
            ).ifEmpty { (payload.opt("reasoning") as? String).orEmpty() }
            .ifEmpty {
                val nested = payload.optJSONObject("reasoning")
                if (nested == null || nested.isNull("content")) "" else {
                    nested.optString("content")
                }
            }
        val content = if (payload.isNull("content")) {
            ""
        } else {
            payload.optString("content")
        }
        return SseDelta(content = content, reasoning = reasoning)
    }
}

/** 限量读响应体为文本；超限且 [overflowMessage] 非空时抛中文异常。 */
internal fun readBodyLimited(
    body: okhttp3.ResponseBody?,
    capBytes: Long,
    overflowMessage: String? = null,
): String {
    if (body == null) return ""
    if (overflowMessage != null && body.contentLength() > capBytes) {
        throw IOException(overflowMessage)
    }
    val buffer = java.io.ByteArrayOutputStream()
    body.byteStream().use { input ->
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            if (buffer.size() + read > capBytes) {
                if (overflowMessage != null) throw IOException(overflowMessage)
                val keep = (capBytes - buffer.size()).toInt().coerceAtLeast(0)
                if (keep > 0) buffer.write(chunk, 0, keep)
                break
            }
            buffer.write(chunk, 0, read)
        }
    }
    return buffer.toString(Charsets.UTF_8.name())
}

/** OpenAI-compatible streaming chat client (BYOK). */
class ChatClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // 整次调用上限 10 分钟：流式生成再慢也不能无限挂着。
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    // Every in-flight call, not just the latest: generation, ask-teacher and
    // discussion can overlap, and cancelCurrent must reach all of them on
    // this client instead of only the most recently started one.
    private val activeCalls: MutableSet<Call> =
        Collections.newSetFromMap(ConcurrentHashMap())

    /**
     * Usage hook: called once per attempted request (including failures and
     * cancellations, with whatever output arrived) with estimated input /
     * output token counts. Invoked on a background thread; must be cheap and
     * must not throw (guarded anyway) so streaming/cancellation are untouched.
     */
    @Volatile
    var usageListener: ((inputTokens: Int, outputTokens: Int) -> Unit)? = null

    private fun reportUsage(inputTokens: Int, outputTokens: Int) {
        runCatching { usageListener?.invoke(inputTokens, outputTokens) }
    }

    /** Cancel every in-flight request on this client. */
    fun cancelCurrent() {
        activeCalls.forEach { runCatching { it.cancel() } }
    }

    fun chatUrl(baseUrl: String): String {
        val base = baseUrl.trim().trimEnd('/')
        return when {
            base.endsWith("/chat/completions") -> base
            // Versioned base such as /v1, /v3 (火山方舟), /v4 (智谱).
            Regex("""/v\d+$""").containsMatchIn(base) -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }
    }

    private fun requestBody(
        model: String,
        turns: List<ChatTurn>,
        stream: Boolean,
        reasoning: Map<String, Any> = emptyMap(),
    ): JSONObject {
        val messages = JSONArray()
        turns.forEach { turn ->
            val obj = JSONObject()
            obj.put("role", turn.role)
            obj.put("content", turn.content)
            messages.put(obj)
        }
        val body = JSONObject()
        body.put("model", model)
        body.put("messages", messages)
        body.put("stream", stream)
        // 开了思考参数的请求不带 temperature：部分推理模型固定采样值，
        // 显式传 0.7 会直接 400；默认档仍保持原有 0.7 行为。
        if (reasoning.isEmpty()) body.put("temperature", 0.7)
        reasoning.forEach { (key, value) ->
            body.put(key, toJsonValue(value))
        }
        return body
    }

    private fun toJsonValue(value: Any?): Any = when (value) {
        is Map<*, *> -> JSONObject().apply {
            value.forEach { (k, v) -> put(k.toString(), toJsonValue(v)) }
        }
        is Iterable<*> -> JSONArray().apply { value.forEach { put(toJsonValue(it)) } }
        else -> value ?: JSONObject.NULL
    }

    private fun buildRequest(baseUrl: String, apiKey: String, body: JSONObject): Request =
        Request.Builder()
            .url(chatUrl(baseUrl))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

    /**
     * Stream a completion. [onDelta] is called on a background thread with
     * each text chunk; returns the full text. Throws IOException with a
     * readable message on HTTP / network failure.
     */
    suspend fun stream(
        baseUrl: String,
        apiKey: String,
        model: String,
        turns: List<ChatTurn>,
        onDelta: (String) -> Unit = {},
        reasoning: Map<String, Any> = emptyMap(),
    ): String = withContext(Dispatchers.IO) {
        ModelConfigValidator.validate(baseUrl, model)?.let { throw IOException(it) }
        val request = buildRequest(
            baseUrl, apiKey,
            requestBody(model, turns, stream = true, reasoning = reasoning),
        )
        val call = http.newCall(request)
        activeCalls.add(call)
        // 协程取消连带取消 OkHttp call，不等读超时才停。
        val cancelHandle = currentCoroutineContext()[Job]
            ?.invokeOnCompletion { cause ->
            if (cause is CancellationException) runCatching { call.cancel() }
        }
        val full = StringBuilder()
        val thinking = StringBuilder()
        try {
            call.execute().use { response ->
                val responseBody = response.body ?: throw IOException("模型接口没有返回内容")
                if (!response.isSuccessful) {
                    // 错误体只读 4KB detail。
                    val detail = runCatching {
                        readBodyLimited(responseBody, 4L * 1024)
                    }.getOrDefault("")
                    throw IOException(describeHttpError(response.code, detail))
                }
                val reader = BufferedReader(responseBody.charStream())
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line ?: break
                    if (!current.startsWith("data:")) continue
                    val data = current.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = SseParser.parse(data)
                    delta.error?.let { throw IOException(it) }
                    if (delta.reasoning.isNotEmpty()) {
                        thinking.append(delta.reasoning)
                    }
                    if (delta.content.isNotEmpty()) {
                        full.append(delta.content)
                        onDelta(delta.content)
                    }
                }
                val text = full.toString()
                if (text.isBlank()) throw IOException("模型返回了空内容，请检查模型名称或稍后重试")
                text
            }
        } finally {
            cancelHandle?.dispose()
            activeCalls.remove(call)
            reportUsage(
                UsageEstimator.estimateInputTokens(turns),
                UsageEstimator.estimateTokens(full.toString()) +
                    UsageEstimator.estimateTokens(thinking.toString()),
            )
        }
    }

    suspend fun complete(
        baseUrl: String,
        apiKey: String,
        model: String,
        turns: List<ChatTurn>,
        reasoning: Map<String, Any> = emptyMap(),
    ): String = stream(baseUrl, apiKey, model, turns, reasoning = reasoning)

    /**
     * Minimal availability probe with the current preset + key: one tiny
     * non-streaming request (max_tokens=1) and a short timeout, so the
     * settings page can report success / 401 / timeout / unknown model
     * distinctly. Deliberately NOT registered in [activeCalls]: testing must
     * never steal cancelGeneration's target, and cancelling a generation
     * must not kill the probe. Counts as one (tiny) usage request.
     */
    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String,
        reasoning: Map<String, Any> = emptyMap(),
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        ModelConfigValidator.validate(baseUrl, model)?.let {
            return@withContext ConnectionTestResult(false, it)
        }
        if (apiKey.isBlank()) {
            return@withContext ConnectionTestResult(false, "还没有填 API Key，先填 Key 再测试")
        }
        val turns = listOf(ChatTurn("user", "ping"))
        val body = requestBody(model.trim(), turns, stream = false, reasoning = reasoning)
        body.put("max_tokens", 1)
        if (reasoning.isEmpty()) body.put("temperature", 0)
        val probeHttp = http.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
        var outputTokens = 0
        val probeCall = probeHttp.newCall(buildRequest(baseUrl, apiKey, body))
        val cancelHandle = currentCoroutineContext()[Job]
            ?.invokeOnCompletion { cause ->
            if (cause is CancellationException) runCatching { probeCall.cancel() }
        }
        try {
            probeCall.execute().use { response ->
                // 成功体限 1MB、错误体只读 4KB detail。
                val cap = if (response.isSuccessful) 1024L * 1024 else 4L * 1024
                val text = runCatching {
                    readBodyLimited(response.body, cap)
                }.getOrDefault("")
                if (!response.isSuccessful) {
                    return@withContext ConnectionTestResult(
                        false,
                        describeHttpError(response.code, text.take(400)),
                    )
                }
                val content = runCatching {
                    val choices = JSONObject(text).optJSONArray("choices")
                    choices?.optJSONObject(0)?.optJSONObject("message")?.let { message ->
                        if (message.isNull("content")) "" else message.optString("content").orEmpty()
                    }.orEmpty()
                }.getOrDefault("")
                outputTokens = UsageEstimator.estimateTokens(content)
                ConnectionTestResult(
                    true,
                    "连接成功：接口可达，模型「${model.trim()}」可用" +
                        if (content.isNotBlank()) "（回复：${content.take(30)}）" else "",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ConnectionTestResult(false, describeNetworkError(e))
        } finally {
            cancelHandle?.dispose()
            reportUsage(UsageEstimator.estimateInputTokens(turns), outputTokens)
        }
    }
}
