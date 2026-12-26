package com.cognara.app.agent

import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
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
        return withTimeoutOrNull(35_000) {
            withContext(Dispatchers.IO) {
                val sections = mutableListOf<String>()
                fetchWikipedia(query).takeIf { it.isNotBlank() }?.let {
                    sections += "【维基百科】\n$it"
                }
                fetchSnippets(query).takeIf { it.isNotBlank() }?.let {
                    sections += "【搜索结果摘录】\n$it"
                }
                sections.joinToString("\n\n").take(MAX_TOTAL_CHARS)
            }
        } ?: ""
    }

    private fun fetchWikipedia(topic: String): String = runCatching {
        val encoded = URLEncoder.encode(topic, "UTF-8")
        val url = "https://zh.wikipedia.org/w/api.php?action=query" +
            "&generator=search&gsrsearch=$encoded&gsrlimit=3&gsrnamespace=0" +
            "&prop=extracts&explaintext=1&exlimit=max&format=json&formatversion=2"
        parseWikipedia(get(url))
    }.getOrDefault("")

    private fun fetchSnippets(topic: String): String {
        val encoded = URLEncoder.encode(topic, "UTF-8")
        val duck = runCatching {
            parseDuckDuckGo(get("https://html.duckduckgo.com/html/?q=$encoded"))
        }.getOrDefault("")
        if (duck.isNotBlank()) return duck
        return runCatching {
            parseBing(get("https://www.bing.com/search?q=$encoded&setlang=zh-Hans"))
        }.getOrDefault("")
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            return response.body?.string().orEmpty()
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
