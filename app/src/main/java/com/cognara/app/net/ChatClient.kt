package com.cognara.app.net

import java.io.BufferedReader
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class ChatTurn(val role: String, val content: String)

/** OpenAI-compatible streaming chat client (BYOK). */
class ChatClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activeCall: Call? = null

    /** Cancel the in-flight request, if any (used by cancelGeneration). */
    fun cancelCurrent() {
        activeCall?.cancel()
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
    ): String = withContext(Dispatchers.IO) {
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
        body.put("stream", true)
        body.put("temperature", 0.7)

        val request = Request.Builder()
            .url(chatUrl(baseUrl))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = http.newCall(request)
        activeCall = call
        try {
            call.execute().use { response ->
                val responseBody = response.body ?: throw IOException("模型接口没有返回内容")
                if (!response.isSuccessful) {
                    val detail = runCatching { responseBody.string().take(400) }.getOrDefault("")
                    throw IOException("模型接口返回 ${response.code}：$detail")
                }
                val full = StringBuilder()
                val reader = BufferedReader(responseBody.charStream())
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line ?: break
                    if (!current.startsWith("data:")) continue
                    val data = current.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val delta = runCatching {
                        val json = JSONObject(data)
                        val choices = json.optJSONArray("choices") ?: return@runCatching ""
                        if (choices.length() == 0) return@runCatching ""
                        val first = choices.optJSONObject(0) ?: return@runCatching ""
                        val deltaObj = first.optJSONObject("delta")
                        val messageObj = first.optJSONObject("message")
                        when {
                            deltaObj != null -> deltaObj.optString("content")
                            messageObj != null -> messageObj.optString("content")
                            else -> ""
                        }
                    }.getOrDefault("")
                    if (delta.isNotEmpty()) {
                        full.append(delta)
                        onDelta(delta)
                    }
                }
                val text = full.toString()
                if (text.isBlank()) throw IOException("模型返回了空内容，请检查模型名称或稍后重试")
                text
            }
        } finally {
            if (activeCall === call) activeCall = null
        }
    }

    suspend fun complete(
        baseUrl: String,
        apiKey: String,
        model: String,
        turns: List<ChatTurn>,
    ): String = stream(baseUrl, apiKey, model, turns)
}
