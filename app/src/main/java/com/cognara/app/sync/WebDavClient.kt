package com.cognara.app.sync

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Base64
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** WebDAV 请求失败，message 已是可直接展示的中文说明。 */
class WebDavException(message: String, val code: Int = -1) : IOException(message)

/**
 * 最小 WebDAV 客户端（OkHttp）：PROPFIND / PUT / GET / MKCOL / DELETE，
 * Basic Auth。只做同步需要的操作；错误按状态码诚实映射
 * （见 [WebDavErrors]），不吞 401/404 假装成功。
 */
class WebDavClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val activeCalls: MutableSet<Call> =
        Collections.newSetFromMap(ConcurrentHashMap())

    /** Cancel every in-flight WebDAV request (sync cancel button). */
    fun cancelAll() {
        activeCalls.forEach { runCatching { it.cancel() } }
    }

    private fun basicAuth(username: String, password: String): String =
        "Basic " + Base64.getEncoder()
            .encodeToString("$username:$password".toByteArray(Charsets.UTF_8))

    private fun request(
        url: String,
        username: String,
        password: String,
        method: String,
        body: String? = null,
        contentType: String = "application/json; charset=utf-8",
        extraHeaders: Map<String, String> = emptyMap(),
    ): Request {
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", basicAuth(username, password))
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "PUT" -> builder.put(
                (body ?: "").toRequestBody(contentType.toMediaType()),
            )
            // Empty body so Content-Length: 0 is sent (some servers
            // reject MKCOL without it).
            "MKCOL" -> builder.method(
                "MKCOL",
                ByteArray(0).toRequestBody(null),
            )
            "PROPFIND" -> builder.method(
                "PROPFIND",
                (body ?: PROPFIND_BODY).toRequestBody(
                    "application/xml; charset=utf-8".toMediaType(),
                ),
            )
            else -> builder.method(
                method,
                body?.toRequestBody(contentType.toMediaType()),
            )
        }
        return builder.build()
    }

    private data class RawResponse(val code: Int, val body: String)

    private suspend fun execute(request: Request): RawResponse =
        withContext(Dispatchers.IO) {
            val call = http.newCall(request)
            activeCalls.add(call)
            try {
                call.execute().use { response ->
                    RawResponse(
                        response.code,
                        runCatching { response.body?.string().orEmpty() }
                            .getOrDefault(""),
                    )
                }
            } catch (e: IOException) {
                if (call.isCanceled()) throw IOException("同步已取消")
                throw WebDavException(describeNetwork(e))
            } finally {
                activeCalls.remove(call)
            }
        }

    private fun describeNetwork(error: Throwable): String = when (error) {
        is SocketTimeoutException -> "连接 WebDAV 超时：网络太慢或服务器地址不可达，检查网络后重试"
        is UnknownHostException -> "找不到这个域名：检查 WebDAV 服务器地址拼写和网络连接"
        is SSLException -> "HTTPS 证书校验失败：服务器地址可能不对，或网络被拦截"
        is IOException -> "WebDAV 网络请求失败：${error.message ?: "未知网络错误"}"
        else -> "WebDAV 请求失败：${error.message ?: "未知错误"}"
    }

    private fun ensureSuccess(response: RawResponse, what: String) {
        if (!WebDavErrors.isSuccess(response.code)) {
            throw WebDavException(
                "${what}失败：${WebDavErrors.describe(response.code, response.body)}",
                response.code,
            )
        }
    }

    /**
     * 连接测试：PROPFIND 远程目录。目录不存在（404）时尝试逐级
     * MKCOL 建好再确认；401/403 直接报账号问题。返回成功说明。
     */
    suspend fun testConnection(
        config: SyncConfig,
        password: String,
    ): String {
        WebDavPaths.validateServerUrl(config.serverUrl)?.let {
            throw WebDavException(it)
        }
        WebDavPaths.validateRemoteDir(config.remoteDir)?.let {
            throw WebDavException(it)
        }
        if (config.username.isBlank()) throw WebDavException("请填写 WebDAV 账号")
        if (password.isBlank()) throw WebDavException("请填写 WebDAV 密码")
        val collection = WebDavPaths.collectionUrl(config.serverUrl, config.remoteDir)
        val probe = execute(
            request(
                collection, config.username, password, "PROPFIND",
                extraHeaders = mapOf("Depth" to "0"),
            ),
        )
        when {
            WebDavErrors.isSuccess(probe.code) ->
                return "连接成功：远程目录「${WebDavPaths.sanitizeRemoteDir(config.remoteDir)}」可访问"
            probe.code == 404 -> {
                ensureCollections(config, password)
                return "连接成功：已创建远程目录「${WebDavPaths.sanitizeRemoteDir(config.remoteDir)}」"
            }
            else -> throw WebDavException(
                "连接测试失败：${WebDavErrors.describe(probe.code, probe.body)}",
                probe.code,
            )
        }
    }

    /**
     * 逐级 MKCOL 建远程目录链。已存在（405/301/成功）视为就绪；
     * 401/403 等真错误抛出。
     */
    suspend fun ensureCollections(config: SyncConfig, password: String) {
        for (url in WebDavPaths.collectionChain(config.serverUrl, config.remoteDir)) {
            val response = execute(
                request(url, config.username, password, "MKCOL"),
            )
            when {
                WebDavErrors.isSuccess(response.code) -> Unit
                // 405 Method Not Allowed on MKCOL usually means it exists.
                response.code == 405 -> Unit
                response.code == 301 || response.code == 302 -> Unit
                else -> throw WebDavException(
                    "创建远程目录失败：${WebDavErrors.describe(response.code, response.body)}",
                    response.code,
                )
            }
        }
    }

    /** GET 文本；404 返回 null（清单/实体尚不存在），其它错误抛出。 */
    suspend fun getText(
        config: SyncConfig,
        password: String,
        url: String,
        what: String,
    ): String? {
        val response = execute(request(url, config.username, password, "GET"))
        return when {
            response.code == 404 -> null
            WebDavErrors.isSuccess(response.code) -> response.body
            else -> throw WebDavException(
                "下载${what}失败：${WebDavErrors.describe(response.code, response.body)}",
                response.code,
            )
        }
    }

    suspend fun putText(
        config: SyncConfig,
        password: String,
        url: String,
        text: String,
        what: String,
    ) {
        val response = execute(
            request(url, config.username, password, "PUT", body = text),
        )
        ensureSuccess(response, "上传$what")
    }

    /** DELETE；404 视为已删除（幂等），其它错误抛出。 */
    suspend fun delete(
        config: SyncConfig,
        password: String,
        url: String,
        what: String,
    ) {
        val response = execute(request(url, config.username, password, "DELETE"))
        if (response.code == 404) return
        ensureSuccess(response, "删除远程$what")
    }

    companion object {
        private const val PROPFIND_BODY: String =
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<propfind xmlns="DAV:"><prop><resourcetype/></prop></propfind>"""
    }
}
