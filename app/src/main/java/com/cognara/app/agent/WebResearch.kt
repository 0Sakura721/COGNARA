package com.cognara.app.agent

import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Keyless web research for course creation: Chinese Wikipedia extracts plus
 * search-result snippets (DuckDuckGo HTML, Bing as fallback). No API key,
 * no account — just public pages with a browser-like User-Agent.
 *
 * Honest degradation: any timeout / HTTP error / empty parse simply drops
 * that source, and when everything fails [research] returns "" so the
 * caller can proceed without research material and say so. The returned
 * text is capped and labelled by source; it is reference material for the
 * model, not verified fact.
 */
object WebResearch {

    private const val MAX_TOTAL_CHARS = 8_000
    private const val MAX_WIKI_CHARS = 5_000
    private const val MAX_SNIPPETS = 5
    private const val MAX_BODY_BYTES = 2 * 1024 * 1024
    private const val SOURCE_TIMEOUT_MS = 15_000L
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    /**
     * Research [topic]; returns labelled plain text (≤ [MAX_TOTAL_CHARS]
     * chars) or "" when nothing could be fetched.
     */
    suspend fun research(topic: String): String {
        val query = topic.trim()
        if (query.isEmpty()) return ""
        // Each source gets its own timeout and lands in its slot as soon
        // as it finishes, so one hanging source cannot discard results
        // the other already produced.
        val slots = arrayOfNulls<String>(2)
        withTimeoutOrNull(35_000) {
            coroutineScope {
                launch {
                    val wiki = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                        fetchWikipedia(query)
                    }.orEmpty()
                    if (wiki.isNotBlank()) slots[0] = "【维基百科】\n$wiki"
                }
                launch {
                    val snippets = withTimeoutOrNull(SOURCE_TIMEOUT_MS * 2) {
                        fetchSnippets(query)
                    }.orEmpty()
                    if (snippets.isNotBlank()) slots[1] = "【搜索结果摘录】\n$snippets"
                }
            }
        }
        return slots.filterNotNull().joinToString("\n\n").take(MAX_TOTAL_CHARS)
    }

    private suspend fun fetchWikipedia(topic: String): String = try {
        val encoded = URLEncoder.encode(topic, "UTF-8")
        val url = "https://zh.wikipedia.org/w/api.php?action=query" +
            "&generator=search&gsrsearch=$encoded&gsrlimit=3&gsrnamespace=0" +
            "&prop=extracts&explaintext=1&exlimit=max&format=json&formatversion=2"
        parseWikipedia(get(url))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        ""
    }

    private suspend fun fetchSnippets(topic: String): String {
        val encoded = URLEncoder.encode(topic, "UTF-8")
        // Each engine times out on its own; a hung DuckDuckGo must not
        // eat Bing's budget (or vice versa).
        val duck = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
            try {
                parseDuckDuckGo(get("https://html.duckduckgo.com/html/?q=$encoded"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        }.orEmpty()
        if (duck.isNotBlank()) return duck
        return withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
            try {
                parseBing(get("https://www.bing.com/search?q=$encoded&setlang=zh-Hans"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ""
            }
        }.orEmpty()
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .get()
            .build()
        val call = http.newCall(request)
        // Blocking execute() ignores coroutine cancellation on its own;
        // cancelling the call is what actually frees the socket/thread.
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) runCatching { call.cancel() }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) return@withContext ""
                val body = response.body ?: return@withContext ""
                val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                val out = ByteArrayOutputStream()
                body.byteStream().use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (out.size() < MAX_BODY_BYTES) {
                        val read = input.read(
                            buffer, 0,
                            minOf(buffer.size, MAX_BODY_BYTES - out.size()),
                        )
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                }
                out.toString(charset.name())
            }
        } finally {
            handle?.dispose()
        }
    }

    /* ---------------- parsers (pure, unit-tested; no network) ---------------- */

    /**
     * Extract `title` + `extract` pairs from the Wikipedia API JSON
     * (formatversion=2: query.pages is an array). Regex-based so it stays
     * testable on the plain JVM without org.json.
     */
    fun parseWikipedia(json: String): String {
        if (json.isBlank()) return ""
        val titles = jsonStringValues(json, "title")
        val extracts = jsonStringValues(json, "extract")
        if (extracts.isEmpty()) return ""
        val sb = StringBuilder()
        extracts.forEachIndexed { index, extract ->
            val text = extract.trim()
            if (text.isEmpty()) return@forEachIndexed
            val title = titles.getOrNull(index)?.trim().orEmpty()
            if (title.isNotEmpty()) sb.append("《").append(title).append("》\n")
            sb.append(text.take(2_200)).append("\n\n")
            if (sb.length > MAX_WIKI_CHARS) return sb.toString().trim().take(MAX_WIKI_CHARS)
        }
        return sb.toString().trim().take(MAX_WIKI_CHARS)
    }

    /** DuckDuckGo HTML results: result__a titles + result__snippet bodies. */
    fun parseDuckDuckGo(html: String): String {
        if (html.isBlank()) return ""
        val titles = Regex(
            """class="result__a"[^>]*>(.*?)</a>""",
            RegexOption.DOT_MATCHES_ALL,
        ).findAll(html).map { cleanHtml(it.groupValues[1]) }.toList()
        val snippets = Regex(
            """class="result__snippet"[^>]*>(.*?)</a>""",
            RegexOption.DOT_MATCHES_ALL,
        ).findAll(html).map { cleanHtml(it.groupValues[1]) }.toList()
        return formatSnippets(titles, snippets)
    }

    /** Bing results: each b_algo block holds an h2 link and a p snippet. */
    fun parseBing(html: String): String {
        if (html.isBlank()) return ""
        val titles = mutableListOf<String>()
        val snippets = mutableListOf<String>()
        Regex(
            """<li class="b_algo".*?</li>""",
            RegexOption.DOT_MATCHES_ALL,
        ).findAll(html).forEach { block ->
            val title = Regex("""<h2[^>]*>.*?<a[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
                .find(block.value)?.groupValues?.get(1)?.let { cleanHtml(it) }.orEmpty()
            val snippet = Regex("""<p[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
                .find(block.value)?.groupValues?.get(1)?.let { cleanHtml(it) }.orEmpty()
            if (title.isNotBlank() || snippet.isNotBlank()) {
                titles += title
                snippets += snippet
            }
        }
        return formatSnippets(titles, snippets)
    }

    private fun formatSnippets(titles: List<String>, snippets: List<String>): String {
        val lines = mutableListOf<String>()
        val count = maxOf(titles.size, snippets.size).coerceAtMost(MAX_SNIPPETS)
        for (i in 0 until count) {
            val title = titles.getOrNull(i).orEmpty()
            val snippet = snippets.getOrNull(i).orEmpty()
            if (title.isBlank() && snippet.isBlank()) continue
            lines += when {
                title.isNotBlank() && snippet.isNotBlank() -> "- $title：$snippet"
                title.isNotBlank() -> "- $title"
                else -> "- $snippet"
            }
        }
        return lines.joinToString("\n").take(3_000)
    }

    private fun cleanHtml(fragment: String): String =
        MaterialImport.decodeEntities(fragment.replace(Regex("<[^>]+>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()

    /** All JSON string values for [key], unescaped, in document order. */
    private fun jsonStringValues(json: String, key: String): List<String> =
        Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
            .findAll(json)
            .map { unescapeJson(it.groupValues[1]) }
            .toList()

    private fun unescapeJson(text: String): String {
        if (!text.contains('\\')) return text
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                when (val next = text[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'b' -> { sb.append('\b'); i += 2 }
                    'f' -> { sb.append('\u000C'); i += 2 }
                    'u' -> {
                        val hex = text.substring(i + 2, minOf(i + 6, text.length))
                        val code = hex.toIntOrNull(16)
                        if (code != null && hex.length == 4) {
                            sb.append(code.toChar())
                            i += 6
                        } else {
                            sb.append(next)
                            i += 2
                        }
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
