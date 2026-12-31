package com.cognara.app.agent

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Material import: local file text extraction and URL fetching.
 * PDF support is deliberately basic (FlateDecode streams + Tj/TJ text
 * operators); scanned or custom-encoded PDFs may yield "" and the UI
 * says so instead of pretending.
 *
 * Office / ebook formats (docx / pptx / xlsx / epub) are zip containers:
 * text is pulled from their XML parts with bounded reads (zip-bomb caps
 * below). Legacy binary doc/ppt/xls are NOT supported and yield "".
 * Images and audio/video are archived as files by the knowledge base (see
 * [mediaKind] / [mediaSource]); image text is then recognized on-device
 * by ML Kit OCR (engine/OcrEngine, source labelled [OCR_SOURCE_LABEL])
 * with manual transcription as the fallback, and live speech can be
 * recorded into a doc via the transcription panel (source
 * [TRANSCRIPT_SOURCE_LABEL]). Archived audio/video files themselves are
 * still not transcribed.
 */
object MaterialImport {

    private const val MAX_CHARS = 200_000
    private const val MAX_URL_CHARS = 20_000

    /** Cap for one uncompressed zip entry read during office/epub parsing. */
    private const val MAX_ENTRY_BYTES = 16 * 1024 * 1024
    private const val MAX_ZIP_TOTAL_BYTES = 64 * 1024 * 1024
    private const val MAX_ZIP_ENTRIES = 2_000

    /** UI-side cap for a single archived image/audio/video material file. */
    const val MAX_MEDIA_BYTES = 256L * 1024 * 1024

    /** UI-side cap for a single text/office/pdf material file. */
    const val MAX_FILE_BYTES = 64L * 1024 * 1024

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    /** Cap for one inflated PDF stream; beyond it the stream is dropped. */
    private const val MAX_INFLATE_BYTES = 8 * 1024 * 1024

    /** Cap for one fetched page body. */
    private const val MAX_FETCH_BYTES = 5L * 1024 * 1024

    fun extractText(name: String, bytes: ByteArray): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> extractPdfText(bytes)
            "docx" -> extractDocxText(bytes)
            "pptx" -> extractPptxText(bytes)
            "xlsx" -> extractXlsxText(bytes)
            "epub" -> extractEpubText(bytes)
            "html", "htm" -> htmlToText(decodeText(bytes))
            "txt", "md", "markdown", "csv", "json", "log", "text", "" -> decodeText(bytes)
            // Legacy binary Office and archived media have no text to extract.
            "doc", "ppt", "xls" -> ""
            else -> {
                if (mediaKind(name) != null) {
                    ""
                } else {
                    val text = decodeText(bytes)
                    if (printableRatio(text) > 0.85) text else ""
                }
            }
        }.take(MAX_CHARS)
    }

    /* ---------------- archived media (image / audio / video) ---------------- */

    enum class MediaKind(val label: String) {
        IMAGE("图片材料"),
        AUDIO("音频材料"),
        VIDEO("视频材料"),
    }

    private val imageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
    private val audioExts = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "wma")
    private val videoExts = setOf("mp4", "mov", "mkv", "webm", "avi", "3gp", "m4v")

    /** Media kind for a file name, or null when it is not image/audio/video. */
    fun mediaKind(name: String): MediaKind? =
        when (name.substringAfterLast('.', "").lowercase()) {
            in imageExts -> MediaKind.IMAGE
            in audioExts -> MediaKind.AUDIO
            in videoExts -> MediaKind.VIDEO
            else -> null
        }

    /**
     * KnowledgeDoc.source value for an archived media file. The relative
     * path (under filesDir, e.g. "materials/<id>.jpg") rides after an
     * internal marker so no schema change is needed; [displaySource]
     * strips the marker for display.
     */
    fun mediaSource(kind: MediaKind, fileName: String, relativePath: String): String =
        "${kind.label} · $fileName · COGNARA_MEDIA:$relativePath"

    /** Source label shown for image docs whose content came from OCR. */
    const val OCR_SOURCE_LABEL = "图片 OCR"

    /** Source label for docs created by live recording transcription. */
    const val TRANSCRIPT_SOURCE_LABEL = "录音转写"

    /**
     * [mediaSource] variant marking that the doc content was recognized
     * from the image by on-device OCR, e.g. "图片材料（图片 OCR）· a.jpg".
     */
    fun ocrMediaSource(fileName: String, relativePath: String): String =
        "${MediaKind.IMAGE.label}（$OCR_SOURCE_LABEL）· $fileName · COGNARA_MEDIA:$relativePath"

    /**
     * Add the 图片 OCR label to an existing media source (re-OCR of an
     * older doc) without disturbing the archived-file marker. Idempotent;
     * non-media sources are returned unchanged.
     */
    fun withOcrLabel(source: String): String {
        if (source.contains(OCR_SOURCE_LABEL)) return source
        val marker = " · COGNARA_MEDIA:"
        val index = source.indexOf(marker)
        if (index < 0) return source
        return source.substring(0, index) + "（$OCR_SOURCE_LABEL）" + source.substring(index)
    }

    fun mediaPathFromSource(source: String): String? =
        source.substringAfter("COGNARA_MEDIA:", "")
            .trim()
            .takeWhile { !it.isWhitespace() }
            .ifBlank { null }

    fun mediaKindFromSource(source: String): MediaKind? {
        val path = mediaPathFromSource(source) ?: return null
        return mediaKind(path) ?: MediaKind.entries.firstOrNull { source.startsWith(it.label) }
    }

    /** Source label with the internal media marker removed. */
    fun displaySource(source: String): String =
        source.substringBefore(" · COGNARA_MEDIA:").trim()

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
            val inflated = inflate(data)
            if (inflated == null && looksZlib(data)) {
                // Compressed stream that failed or blew the inflate cap:
                // abandon it instead of scanning compressed bytes as text.
                searchFrom = streamEnd + 9
                continue
            }
            val content = inflated ?: data.toString(Charsets.ISO_8859_1)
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

    private fun looksZlib(data: ByteArray): Boolean =
        data.size >= 2 && (data[0].toInt() and 0xFF) == 0x78

    /** Inflate with a hard output cap; null when over cap or not zlib. */
    private fun inflate(data: ByteArray): String? = runCatching {
        InflaterInputStream(ByteArrayInputStream(data)).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > MAX_INFLATE_BYTES) return@runCatching null
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.ISO_8859_1.name())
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

    /* ---------------- Office / EPUB (zip + XML) ---------------- */

    /**
     * Read selected zip entries with hard caps. Keys are normalized entry
     * paths (forward slashes); lookup is case-insensitive via [zipEntry].
     * Returns an empty map for non-zip input instead of throwing.
     */
    private fun readZipEntries(
        bytes: ByteArray,
        keep: (String) -> Boolean,
    ): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        runCatching {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var scanned = 0
                var entry = zip.nextEntry
                while (entry != null && scanned < MAX_ZIP_ENTRIES) {
                    scanned++
                    val path = entry.name.replace('\\', '/').trimStart('/')
                    if (!entry.isDirectory && keep(path.lowercase())) {
                        val data = readCapped(zip, MAX_ENTRY_BYTES)
                        total += data.size
                        if (total > MAX_ZIP_TOTAL_BYTES) break
                        entries[path] = data
                    }
                    entry = zip.nextEntry
                }
            }
        }
        return entries
    }

    private fun readCapped(input: ZipInputStream, cap: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() <= cap) {
            val read = input.read(buffer, 0, minOf(buffer.size, cap + 1 - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun zipEntry(entries: Map<String, ByteArray>, path: String): ByteArray? =
        entries.entries.firstOrNull { it.key.equals(path, ignoreCase = true) }?.value

    private fun xmlText(bytes: ByteArray?): String =
        bytes?.let { decodeText(it) } ?: ""

    /** Text runs `<…:t>…</…:t>` (w:t / a:t / plain t), entities decoded. */
    private val textRunPattern =
        Regex("""<(?:[A-Za-z0-9_]+:)?t(?:\s[^>]*)?>(.*?)</(?:[A-Za-z0-9_]+:)?t>""", RegexOption.DOT_MATCHES_ALL)

    private fun textRuns(xml: String): List<String> =
        textRunPattern.findAll(xml).map { decodeEntities(it.groupValues[1]) }.toList()

    /** Paragraph lines: split on `</…:p>`, join the runs inside each. */
    private fun paragraphLines(xml: String): List<String> {
        val withTabs = xml
            .replace(Regex("""<(?:[A-Za-z0-9_]+:)?tab[^>]*/>"""), "<x:t> </x:t>")
            .replace(Regex("""<(?:[A-Za-z0-9_]+:)?br[^>]*/>"""), "</x:p>")
        return withTabs.split(Regex("""</(?:[A-Za-z0-9_]+:)?p>"""))
            .map { chunk -> textRuns(chunk).joinToString("").trim() }
            .filter { it.isNotEmpty() }
    }

    fun extractDocxText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) { it.startsWith("word/") && it.endsWith(".xml") }
        val main = xmlText(zipEntry(entries, "word/document.xml"))
        if (main.isBlank()) return ""
        val lines = paragraphLines(main).toMutableList()
        // Headers / footers / footnotes carry real text too; append them.
        entries.keys
            .filter {
                val name = it.substringAfterLast('/').lowercase()
                name.startsWith("header") || name.startsWith("footer") ||
                    name == "footnotes.xml" || name == "endnotes.xml"
            }
            .sorted()
            .forEach { lines += paragraphLines(xmlText(entries[it])) }
        return lines.joinToString("\n").take(MAX_CHARS)
    }

    fun extractPptxText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) {
            (it.startsWith("ppt/slides/") || it.startsWith("ppt/notesslides/")) &&
                it.endsWith(".xml")
        }
        fun slideNumber(path: String): Int =
            path.substringAfterLast('/').filter { it.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE
        val slides = entries.keys
            .filter { it.lowercase().startsWith("ppt/slides/") }
            .sortedBy { slideNumber(it) }
        if (slides.isEmpty()) return ""
        val notes = entries.keys
            .filter { it.lowercase().startsWith("ppt/notesslides/") }
            .associateBy { slideNumber(it) }
        val sb = StringBuilder()
        slides.forEachIndexed { index, path ->
            val lines = paragraphLines(xmlText(entries[path]))
            if (lines.isNotEmpty()) {
                sb.append("【第 ").append(index + 1).append(" 页】\n")
                sb.append(lines.joinToString("\n")).append('\n')
            }
            val noteLines = notes[slideNumber(path)]
                ?.let { paragraphLines(xmlText(entries[it])) }
                .orEmpty()
                .filter { it.toIntOrNull() == null } // drop the slide-number placeholder
            if (noteLines.isNotEmpty()) {
                sb.append("备注：").append(noteLines.joinToString("\n")).append('\n')
            }
        }
        return sb.toString().trim().take(MAX_CHARS)
    }

    fun extractXlsxText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) {
            it.startsWith("xl/") && (it.endsWith(".xml") || it.endsWith(".rels"))
        }
        val sheetPaths = entries.keys
            .filter {
                val lower = it.lowercase()
                lower.startsWith("xl/worksheets/") && lower.endsWith(".xml")
            }
            .sortedBy { it.substringAfterLast('/').filter { c -> c.isDigit() }.toIntOrNull() ?: Int.MAX_VALUE }
        if (sheetPaths.isEmpty()) return ""
        val sharedStrings = xmlText(zipEntry(entries, "xl/sharedStrings.xml"))
            .split(Regex("""</(?:[A-Za-z0-9_]+:)?si>"""))
            .dropLast(1)
            .map { chunk -> textRuns(chunk).joinToString("") }
        val sheetNames = xlsxSheetNames(entries)
        val sb = StringBuilder()
        sheetPaths.forEachIndexed { index, path ->
            val rows = xlsxRows(xmlText(entries[path]), sharedStrings)
            if (rows.isEmpty()) return@forEachIndexed
            val name = sheetNames[path.substringAfterLast('/').lowercase()]
                ?: "第 ${index + 1} 表"
            sb.append("【").append(name).append("】\n")
            sb.append(rows.joinToString("\n")).append('\n')
        }
        return sb.toString().trim().take(MAX_CHARS)
    }

    /** worksheet file name (lowercase) → sheet display name, via workbook rels. */
    private fun xlsxSheetNames(entries: Map<String, ByteArray>): Map<String, String> {
        val workbook = xmlText(zipEntry(entries, "xl/workbook.xml"))
        val rels = xmlText(zipEntry(entries, "xl/_rels/workbook.xml.rels"))
        if (workbook.isBlank() || rels.isBlank()) return emptyMap()
        val targets = mutableMapOf<String, String>()
        Regex("""<Relationship\b[^>]*>""").findAll(rels).forEach { match ->
            val id = xmlAttr(match.value, "Id")
            val target = xmlAttr(match.value, "Target")
            if (id != null && target != null) targets[id] = target
        }
        val names = mutableMapOf<String, String>()
        Regex("""<(?:[A-Za-z0-9_]+:)?sheet\b[^>]*>""").findAll(workbook).forEach { match ->
            val name = xmlAttr(match.value, "name")?.let { decodeEntities(it) }
            val relId = xmlAttr(match.value, "r:id") ?: xmlAttr(match.value, "id")
            val target = relId?.let { targets[it] }
            if (name != null && target != null) {
                names[target.substringAfterLast('/').lowercase()] = name
            }
        }
        return names
    }

    private fun xlsxRows(xml: String, sharedStrings: List<String>): List<String> {
        val rowPattern = Regex(
            """<(?:[A-Za-z0-9_]+:)?row\b[^>]*>(.*?)</(?:[A-Za-z0-9_]+:)?row>""",
            RegexOption.DOT_MATCHES_ALL,
        )
        val cellPattern = Regex(
            """<(?:[A-Za-z0-9_]+:)?c\b([^>]*?)(?:/>|>(.*?)</(?:[A-Za-z0-9_]+:)?c>)""",
            RegexOption.DOT_MATCHES_ALL,
        )
        val valuePattern = Regex(
            """<(?:[A-Za-z0-9_]+:)?v>(.*?)</(?:[A-Za-z0-9_]+:)?v>""",
            RegexOption.DOT_MATCHES_ALL,
        )
        fun cellText(attrs: String, inner: String?): String {
            if (inner.isNullOrBlank()) return ""
            val type = xmlAttr(attrs, "t") ?: ""
            val rawValue = valuePattern.find(inner)?.groupValues?.get(1)?.trim()
            return when (type) {
                "s" -> rawValue?.toIntOrNull()
                    ?.let { sharedStrings.getOrNull(it) } ?: ""
                "inlineStr" -> textRuns(inner).joinToString("")
                "str", "e" -> decodeEntities(rawValue ?: textRuns(inner).joinToString(""))
                "b" -> if (rawValue == "1") "TRUE" else "FALSE"
                else -> decodeEntities(rawValue ?: "")
            }.trim()
        }
        val rows = mutableListOf<String>()
        val rowChunks = rowPattern.findAll(xml).map { it.groupValues[1] }.toList()
        val chunks = rowChunks.ifEmpty { listOf(xml) }
        chunks.forEach { chunk ->
            val cells = cellPattern.findAll(chunk)
                .map { cellText(it.groupValues[1], it.groupValues.getOrNull(2)) }
                .toList()
            val line = cells.joinToString("\t").trim()
            if (line.isNotBlank()) rows += line
        }
        return rows
    }

    fun extractEpubText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) {
            it.endsWith(".xml") || it.endsWith(".opf") || it.endsWith(".xhtml") ||
                it.endsWith(".html") || it.endsWith(".htm")
        }
        if (entries.isEmpty()) return ""
        val container = xmlText(zipEntry(entries, "META-INF/container.xml"))
        val opfPath = Regex("""full-path\s*=\s*"([^"]+)"""").find(container)
            ?.groupValues?.get(1)
            ?: entries.keys.firstOrNull { it.lowercase().endsWith(".opf") }
        val orderedPaths = mutableListOf<String>()
        var bookTitle = ""
        if (opfPath != null) {
            val opf = xmlText(zipEntry(entries, opfPath))
            bookTitle = Regex(
                """<(?:[A-Za-z0-9_]+:)?title[^>]*>(.*?)</(?:[A-Za-z0-9_]+:)?title>""",
                RegexOption.DOT_MATCHES_ALL,
            ).find(opf)?.groupValues?.get(1)?.let { decodeEntities(it).trim() } ?: ""
            val manifest = mutableMapOf<String, String>()
            Regex("""<(?:[A-Za-z0-9_]+:)?item\b[^>]*>""").findAll(opf).forEach { match ->
                val id = xmlAttr(match.value, "id")
                val href = xmlAttr(match.value, "href")
                if (id != null && href != null) manifest[id] = href
            }
            val opfDir = opfPath.substringBeforeLast('/', "")
            Regex("""<(?:[A-Za-z0-9_]+:)?itemref\b[^>]*>""").findAll(opf).forEach { match ->
                val href = xmlAttr(match.value, "idref")?.let { manifest[it] } ?: return@forEach
                orderedPaths += resolveZipPath(opfDir, href)
            }
        }
        val paths = orderedPaths.ifEmpty {
            entries.keys
                .filter {
                    val lower = it.lowercase()
                    lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
                }
                .sorted()
        }
        val sb = StringBuilder()
        if (bookTitle.isNotBlank()) sb.append(bookTitle).append("\n\n")
        paths.forEach { path ->
            val raw = xmlText(zipEntry(entries, path))
            if (raw.isBlank()) return@forEach
            val withoutHead = raw
                .replace(Regex("""(?is)<head.*?</head>"""), " ")
                .replace(Regex("""(?is)<title.*?</title>"""), " ")
            val text = htmlToText(withoutHead)
            if (text.isNotBlank()) sb.append(text).append("\n\n")
            if (sb.length > MAX_CHARS) return sb.toString().trim().take(MAX_CHARS)
        }
        return sb.toString().trim().take(MAX_CHARS)
    }

    private fun xmlAttr(tag: String, name: String): String? =
        Regex("""\b${Regex.escape(name)}\s*=\s*"([^"]*)"""").find(tag)?.groupValues?.get(1)
            ?: Regex("""\b${Regex.escape(name)}\s*=\s*'([^']*)'""").find(tag)?.groupValues?.get(1)

    /** Resolve [href] against [baseDir] inside a zip, normalizing `.`/`..`. */
    private fun resolveZipPath(baseDir: String, href: String): String {
        val decoded = runCatching {
            URLDecoder.decode(href.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(href)
        val clean = decoded.substringBefore('#')
        val joined = when {
            clean.startsWith("/") -> clean.trimStart('/')
            baseDir.isBlank() -> clean
            else -> "$baseDir/$clean"
        }
        val segments = mutableListOf<String>()
        joined.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments += segment
            }
        }
        return segments.joinToString("/")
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
            val contentType = body.contentType()
            val typeOk = contentType == null ||
                contentType.type == "text" ||
                (contentType.type == "application" && contentType.subtype in setOf(
                    "json", "xml", "xhtml+xml", "javascript",
                ))
            if (!typeOk) {
                throw IOException("链接返回的不是网页文本（${contentType}），无法抽取")
            }
            if (body.contentLength() > MAX_FETCH_BYTES) {
                throw IOException("页面太大（超过 5MB），已停止抓取")
            }
            val htmlBytes = body.byteStream().use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (out.size() + read > MAX_FETCH_BYTES) {
                        throw IOException("页面太大（超过 5MB），已停止抓取")
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            val charset = contentType?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val html = htmlBytes.toString(charset)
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

    /** Single-pass HTML/XML entity decoding (also used by WebResearch). */
    fun decodeEntities(text: String): String =
        Regex("""&(#x[0-9A-Fa-f]+|#\d+|[A-Za-z]+);""").replace(text) { match ->
            when (val entity = match.groupValues[1]) {
                "nbsp" -> " "
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "amp" -> "&"
                else -> when {
                    entity.startsWith("#x") ->
                        entity.drop(2).toIntOrNull(16)?.let { codePointToString(it) }
                            ?: match.value
                    entity.startsWith("#") ->
                        entity.drop(1).toIntOrNull()?.let { codePointToString(it) }
                            ?: match.value
                    else -> match.value
                }
            }
        }

    private fun codePointToString(codePoint: Int): String? =
        if (codePoint in 0..0x10FFFF) String(Character.toChars(codePoint)) else null
}
