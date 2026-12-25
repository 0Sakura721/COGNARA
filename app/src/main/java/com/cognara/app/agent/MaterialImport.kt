package com.cognara.app.agent

import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.InflaterInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Material import: local file text extraction and URL fetching.
 * PDF support is deliberately basic (FlateDecode streams + Tj/TJ text
 * operators); scanned or custom-encoded PDFs may yield "" and the UI
 * says so instead of pretending.
 */
object MaterialImport {

    private const val MAX_CHARS = 200_000
    private const val MAX_URL_CHARS = 20_000

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun extractText(name: String, bytes: ByteArray): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> extractPdfText(bytes)
            "txt", "md", "markdown", "csv", "json", "log", "text", "" -> decodeText(bytes)
            else -> {
                val text = decodeText(bytes)
                if (printableRatio(text) > 0.85) text else ""
            }
        }.take(MAX_CHARS)
    }

    private fun decodeText(bytes: ByteArray): String {
        val utf8 = bytes.toString(Charsets.UTF_8)
        val replacements = utf8.count { it == '\uFFFD' }
        if (replacements > 0 && replacements > utf8.length / 50) {
            // Likely GBK-encoded Chinese text.
            runCatching { return bytes.toString(charset("GBK")) }
        }
        return utf8.trimStart('\uFEFF')
    }

    private fun printableRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        val printable = text.count { !it.isISOControl() || it == '\n' || it == '\t' || it == '\r' }
        return printable.toDouble() / text.length
    }

    /* ---------------- basic PDF text extraction ---------------- */

    fun extractPdfText(bytes: ByteArray): String {
        // ISO-8859-1 keeps a 1:1 byte<->char mapping for stream scanning.
        val raw = bytes.toString(Charsets.ISO_8859_1)
        val out = StringBuilder()
        var searchFrom = 0
        while (true) {
            val streamStart = raw.indexOf("stream", searchFrom)
            if (streamStart < 0) break
            // Skip the "stream" of "endstream".
            if (streamStart >= 3 && raw.substring(streamStart - 3, streamStart) == "end") {
                searchFrom = streamStart + 6
                continue
            }
            var dataStart = streamStart + 6
            if (dataStart < raw.length && raw[dataStart] == '\r') dataStart++
            if (dataStart < raw.length && raw[dataStart] == '\n') dataStart++
            val streamEnd = raw.indexOf("endstream", dataStart)
            if (streamEnd < 0) break
            val data = bytes.copyOfRange(dataStart, streamEnd)
            val content = inflate(data) ?: data.toString(Charsets.ISO_8859_1)
            val text = textFromContentStream(content)
            if (text.isNotBlank()) {
                out.append(text).append('\n')
                if (out.length > MAX_CHARS) break
            }
            searchFrom = streamEnd + 9
        }
        val result = out.toString().replace(Regex("[ \\t]+"), " ").trim()
        // Custom-encoded fonts often decode to control-char soup: be honest.
        return if (printableRatio(result) > 0.8) result.take(MAX_CHARS) else ""
    }

    private fun inflate(data: ByteArray): String? = runCatching {
        InflaterInputStream(ByteArrayInputStream(data)).use { input ->
            input.readBytes().toString(Charsets.ISO_8859_1)
        }
    }.getOrNull()

    private val literalString = """\((?:\\.|[^\\()])*\)"""
    private val tjPattern = Regex("""($literalString)\s*(?:Tj|'|")""")
    private val hexTjPattern = Regex("""<([0-9A-Fa-f\s]+)>\s*Tj""")
    private val tjArrayPattern = Regex("""\[((?:$literalString|<[0-9A-Fa-f\s]+>|-?\d+\.?\d*|\s)+)\]\s*TJ""")
    private val stringInArray = Regex("""$literalString|<([0-9A-Fa-f\s]+)>""")

    private fun textFromContentStream(content: String): String {
        if (!content.contains("Tj") && !content.contains("TJ")) return ""
        val pieces = mutableListOf<Pair<Int, String>>()
        tjPattern.findAll(content).forEach { match ->
            pieces.add(match.range.first to unescapePdfLiteral(match.groupValues[1]))
        }
        hexTjPattern.findAll(content).forEach { match ->
            pieces.add(match.range.first to decodePdfHex(match.groupValues[1]))
        }
        tjArrayPattern.findAll(content).forEach { match ->
            val joined = stringInArray.findAll(match.groupValues[1]).joinToString("") { part ->
                if (part.value.startsWith("(")) unescapePdfLiteral(part.value)
                else decodePdfHex(part.groupValues[1])
            }
            pieces.add(match.range.first to joined)
        }
        return pieces.sortedBy { it.first }.joinToString(" ") { it.second }.trim()
    }

    private fun unescapePdfLiteral(literal: String): String {
        val inner = literal.removePrefix("(").removeSuffix(")")
        val sb = StringBuilder()
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            if (c == '\\' && i + 1 < inner.length) {
                val next = inner[i + 1]
                when {
                    next == 'n' -> { sb.append('\n'); i += 2 }
                    next == 'r' -> { sb.append('\r'); i += 2 }
                    next == 't' -> { sb.append('\t'); i += 2 }
                    next == '(' || next == ')' || next == '\\' -> { sb.append(next); i += 2 }
                    next in '0'..'7' -> {
                        var j = i + 1
                        var value = 0
                        var digits = 0
                        while (j < inner.length && digits < 3 && inner[j] in '0'..'7') {
                            value = value * 8 + (inner[j] - '0')
                            j++
                            digits++
                        }
                        sb.append(value.toChar())
                        i = j
                    }
                    next == '\n' || next == '\r' -> i += 2 // line continuation
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(c)
                i++
            }
        }
        // UTF-16BE with BOM sometimes hides inside literal strings.
        val text = sb.toString()
        return if (text.length >= 2 && text[0].code == 0xFE && text[1].code == 0xFF) {
            val byteArray = ByteArray(text.length) { text[it].code.toByte() }
            runCatching { byteArray.toString(Charsets.UTF_16BE).trimStart('\uFEFF') }
                .getOrDefault(text)
        } else {
            text
        }
    }

    private fun decodePdfHex(hex: String): String {
        val clean = hex.replace(Regex("\\s"), "")
        if (clean.isEmpty()) return ""
        val padded = if (clean.length % 2 == 1) clean + "0" else clean
        val bytes = runCatching {
            ByteArray(padded.length / 2) { padded.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        }.getOrNull() ?: return ""
        return when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                runCatching { bytes.toString(Charsets.UTF_16BE).trimStart('\uFEFF') }.getOrDefault("")
            else -> bytes.toString(Charsets.UTF_8)
        }
    }

    /* ---------------- URL fetching ---------------- */

    /** Fetch a page and return its readable text (tags/scripts stripped). */
    suspend fun fetchUrl(url: String): String = withContext(Dispatchers.IO) {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            throw IOException("链接需要以 http:// 或 https:// 开头")
        }
        val request = Request.Builder()
            .url(trimmed)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
            )
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("抓取失败：HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("页面没有返回内容")
            val html = body.string()
            val text = htmlToText(html)
            if (text.isBlank()) throw IOException("页面里没有抽到可读文本（可能是脚本渲染的页面）")
            text.take(MAX_URL_CHARS)
        }
    }

    fun htmlToText(html: String): String {
        var text = html
        text = text.replace(Regex("(?is)<script.*?</script>"), " ")
        text = text.replace(Regex("(?is)<style.*?</style>"), " ")
        text = text.replace(Regex("(?is)<noscript.*?</noscript>"), " ")
        text = text.replace(Regex("(?is)<!--.*?-->"), " ")
        text = text.replace(Regex("(?i)<br\\s*/?>"), "\n")
        text = text.replace(Regex("(?i)</(p|div|li|h[1-6]|tr|section|article)>"), "\n")
        text = text.replace(Regex("<[^>]+>"), " ")
        text = decodeEntities(text)
        return text.lines()
            .map { it.replace(Regex("[ \\t]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun decodeEntities(text: String): String {
        var result = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        result = Regex("&#(\\d+);").replace(result) { match ->
            match.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: match.value
        }
        result = Regex("&#x([0-9A-Fa-f]+);").replace(result) { match ->
            match.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: match.value
        }
        return result.replace("&amp;", "&")
    }
}
