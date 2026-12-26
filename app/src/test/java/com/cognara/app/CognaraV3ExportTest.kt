package com.cognara.app

import com.cognara.app.agent.MaterialImport
import com.cognara.app.agent.WebResearch
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.engine.ExportFiles
import com.cognara.app.engine.HtmlExport
import com.cognara.app.engine.VideoExport
import com.cognara.app.engine.ZipExporter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private fun zipOf(vararg parts: Pair<String, String>): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        parts.forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

private fun zipEntries(bytes: ByteArray): Map<String, String> {
    val entries = linkedMapOf<String, String>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            entry = zip.nextEntry
        }
    }
    return entries
}

private fun sampleCourse(): Course = Course(
    id = "course-1",
    title = "光合作用入门",
    topic = "光合作用",
    summary = "从光反应到暗反应。",
    scenes = listOf(
        Scene(
            type = SceneType.SLIDE,
            title = "什么是光合作用",
            body = "植物把光能转成化学能。",
            bullets = listOf("需要光照", "释放氧气"),
            formula = "6CO2 + 6H2O → C6H12O6 + 6O2",
            narration = "同学们先看这个总反应式。",
        ),
        Scene(
            type = SceneType.QUIZ,
            title = "小测验",
            questions = listOf(
                QuizQuestion(
                    kind = "SINGLE",
                    prompt = "光合作用释放的气体是？",
                    options = listOf("二氧化碳", "氧气"),
                    answer = listOf(1),
                    explanation = "水分解产生氧气。",
                ),
                QuizQuestion(
                    kind = "MULTI",
                    prompt = "哪些是光合作用的条件？",
                    options = listOf("光照", "黑暗", "二氧化碳"),
                    answer = listOf(0, 2),
                ),
                QuizQuestion(
                    kind = "FILL",
                    prompt = "光合作用的场所是____。",
                    fillAnswer = "叶绿体",
                ),
            ),
        ),
    ),
)

class HtmlExportTest {

    @Test
    fun escapesCourseTextAgainstInjection() {
        val evil = sampleCourse().copy(
            title = "<script>alert(1)</script>",
            scenes = listOf(
                Scene(
                    title = "\"><img src=x onerror=alert(2)>",
                    body = "a & b < c",
                    questions = listOf(
                        QuizQuestion(
                            kind = "FILL",
                            prompt = "填空",
                            fillAnswer = "\"><script>alert(3)</script>",
                        ),
                    ),
                ),
            ),
        )
        val html = HtmlExport.html(evil)
        assertFalse(html.contains("<script>alert"))
        assertFalse(html.contains("<img src=x"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertTrue(html.contains("a &amp; b &lt; c"))
        assertTrue(html.contains("data-fill=\"&quot;&gt;&lt;script&gt;"))
        assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;&#39;", HtmlExport.esc("<a href=\"x\">&'"))
    }

    @Test
    fun structureHasCoverTocKeyboardThemeAndQuizGrading() {
        val html = HtmlExport.html(sampleCourse())
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue(html.contains("光合作用入门"))
        assertTrue(html.contains("id=\"toc\""))
        assertTrue(html.contains("data-go=\"1\""))
        assertTrue(html.contains("data-go=\"2\""))
        assertTrue(html.contains("ArrowRight"))
        assertTrue(html.contains("ArrowLeft"))
        assertTrue(html.contains("prefers-color-scheme: dark"))
        assertTrue(html.contains("data-theme"))
        // Quiz: single/multi answers + fill answer + explanation + score.
        assertTrue(html.contains("data-kind=\"SINGLE\" data-answer=\"1\""))
        assertTrue(html.contains("data-kind=\"MULTI\" data-answer=\"0,2\""))
        assertTrue(html.contains("data-kind=\"FILL\" data-fill=\"叶绿体\""))
        assertTrue(html.contains("解析：水分解产生氧气。"))
        assertTrue(html.contains("测验 0 / 3"))
        assertTrue(html.contains("老师讲解"))
        assertTrue(html.contains("同学们先看这个总反应式。"))
        // Fully offline: no external resources.
        assertFalse(html.contains("http://"))
        assertFalse(html.contains("https://"))
        assertFalse(html.contains("src=\""))
    }

    @Test
    fun emptyCourseStillExportsOneSlide() {
        val html = HtmlExport.html(Course(title = "只有标题", summary = "简介"))
        assertTrue(html.contains("只有标题"))
        assertTrue(html.contains("1 / 2"))
    }
}

class OfficeMaterialTest {

    @Test
    fun docxExtractsParagraphsAndHeader() {
        val bytes = zipOf(
            "word/document.xml" to """
                <w:document xmlns:w="urn:x"><w:body>
                <w:p><w:r><w:t>光合作用</w:t></w:r><w:r><w:t>的原理</w:t></w:r></w:p>
                <w:p><w:r><w:t>第二段 &amp; 注释</w:t></w:r><w:r><w:tab/></w:r><w:r><w:t>尾巴</w:t></w:r></w:p>
                </w:body></w:document>
            """.trimIndent(),
            "word/header1.xml" to "<w:hdr xmlns:w=\"urn:x\"><w:p><w:r><w:t>页眉文字</w:t></w:r></w:p></w:hdr>",
        )
        val text = MaterialImport.extractText("讲义.docx", bytes)
        assertTrue(text.contains("光合作用的原理"))
        assertTrue(text.contains("第二段 & 注释 尾巴"))
        assertTrue(text.contains("页眉文字"))
    }

    @Test
    fun pptxExtractsSlidesInOrderWithNotes() {
        fun slide(vararg lines: String): String =
            "<p:sld xmlns:a=\"urn:a\" xmlns:p=\"urn:p\">" +
                lines.joinToString("") { "<a:p><a:r><a:t>$it</a:t></a:r></a:p>" } +
                "</p:sld>"
        val bytes = zipOf(
            "ppt/slides/slide2.xml" to slide("第二页标题", "要点二"),
            "ppt/slides/slide10.xml" to slide("第十页"),
            "ppt/slides/slide1.xml" to slide("第一页标题"),
            "ppt/notesSlides/notesSlide1.xml" to slide("1", "讲稿备注"),
        )
        val text = MaterialImport.extractText("课件.pptx", bytes)
        assertTrue(text.indexOf("第一页标题") < text.indexOf("第二页标题"))
        assertTrue(text.indexOf("第二页标题") < text.indexOf("第十页"))
        assertTrue(text.contains("【第 1 页】"))
        assertTrue(text.contains("备注：讲稿备注"))
    }

    @Test
    fun xlsxExtractsSharedInlineAndSheetNames() {
        val bytes = zipOf(
            "xl/workbook.xml" to """
                <workbook xmlns:r="urn:r"><sheets>
                <sheet name="成绩表" sheetId="1" r:id="rId1"/>
                </sheets></workbook>
            """.trimIndent(),
            "xl/_rels/workbook.xml.rels" to """
                <Relationships>
                <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                </Relationships>
            """.trimIndent(),
            "xl/sharedStrings.xml" to """
                <sst><si><t>姓名</t></si><si><t>小明</t></si></sst>
            """.trimIndent(),
            "xl/worksheets/sheet1.xml" to """
                <worksheet><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>分数</t></is></c></row>
                <row r="2"><c r="A2" t="s"><v>1</v></c><c r="B2"><v>95</v></c><c r="C2"/></row>
                </sheetData></worksheet>
            """.trimIndent(),
        )
        val text = MaterialImport.extractText("成绩.xlsx", bytes)
        assertTrue(text.contains("【成绩表】"))
        assertTrue(text.contains("姓名\t分数"))
        assertTrue(text.contains("小明\t95"))
    }

    @Test
    fun epubFollowsSpineOrderAndTitle() {
        val bytes = zipOf(
            "META-INF/container.xml" to """
                <container><rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                </rootfiles></container>
            """.trimIndent(),
            "OEBPS/content.opf" to """
                <package xmlns:dc="urn:dc">
                <metadata><dc:title>植物学入门</dc:title></metadata>
                <manifest>
                <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                </manifest>
                <spine><itemref idref="ch1"/><itemref idref="ch2"/></spine>
                </package>
            """.trimIndent(),
            "OEBPS/ch2.xhtml" to "<html><head><title>二</title></head><body><p>第二章内容</p></body></html>",
            "OEBPS/text/ch1.xhtml" to "<html><body><h1>第一章</h1><p>光合作用&amp;呼吸</p></body></html>",
        )
        val text = MaterialImport.extractText("植物学.epub", bytes)
        assertTrue(text.startsWith("植物学入门"))
        assertTrue(text.indexOf("第一章") < text.indexOf("第二章内容"))
        assertTrue(text.contains("光合作用&呼吸"))
    }

    @Test
    fun corruptOfficeAndLegacyBinaryYieldEmptyHonestly() {
        val junk = "not a zip at all".toByteArray(Charsets.UTF_8)
        assertEquals("", MaterialImport.extractText("a.docx", junk))
        assertEquals("", MaterialImport.extractText("a.pptx", junk))
        assertEquals("", MaterialImport.extractText("a.xlsx", junk))
        assertEquals("", MaterialImport.extractText("a.epub", junk))
        assertEquals("", MaterialImport.extractText("a.doc", junk))
        assertEquals("", MaterialImport.extractText("photo.jpg", junk))
        assertEquals("", MaterialImport.extractText("lecture.mp4", junk))
    }

    @Test
    fun mediaKindAndSourceMarkerRoundTrip() {
        assertEquals(MaterialImport.MediaKind.IMAGE, MaterialImport.mediaKind("板书.JPG"))
        assertEquals(MaterialImport.MediaKind.AUDIO, MaterialImport.mediaKind("录音.m4a"))
        assertEquals(MaterialImport.MediaKind.VIDEO, MaterialImport.mediaKind("实验.mp4"))
        assertEquals(null, MaterialImport.mediaKind("讲义.docx"))
        val source = MaterialImport.mediaSource(
            MaterialImport.MediaKind.IMAGE, "板书.jpg", "materials/abc.jpg",
        )
        assertEquals("materials/abc.jpg", MaterialImport.mediaPathFromSource(source))
        assertEquals(MaterialImport.MediaKind.IMAGE, MaterialImport.mediaKindFromSource(source))
        assertEquals("图片材料 · 板书.jpg", MaterialImport.displaySource(source))
        assertEquals(null, MaterialImport.mediaPathFromSource("讲义.docx"))
    }
}

class WebResearchParseTest {

    @Test
    fun parsesWikipediaExtractsWithEscapes() {
        val json = """
            {"query":{"pages":[
              {"title":"光合作用","extract":"光合作用是植物利用光能的过程。\n第二行 \"引号\" 与 氧气。"},
              {"title":"叶绿体","extract":"叶绿体是光合作用的场所。"}
            ]}}
        """.trimIndent()
        val text = WebResearch.parseWikipedia(json)
        assertTrue(text.contains("《光合作用》"))
        assertTrue(text.contains("光合作用是植物利用光能的过程。"))
        assertTrue(text.contains("第二行 \"引号\""))
        assertTrue(text.contains("《叶绿体》"))
        assertEquals("", WebResearch.parseWikipedia(""))
        assertEquals("", WebResearch.parseWikipedia("{\"query\":{}}"))
    }

    @Test
    fun parsesDuckDuckGoSnippets() {
        val html = """
            <div class="result">
              <a class="result__a" href="//duckduckgo.com/l/?uddg=x">光合作用 - <b>百科</b></a>
              <a class="result__snippet" href="x">植物利用光能合成有机物 &amp; 释放氧气。</a>
            </div>
            <div class="result">
              <a class="result__a" href="y">叶绿体结构</a>
              <a class="result__snippet" href="y">类囊体薄膜上分布着色素。</a>
            </div>
        """.trimIndent()
        val text = WebResearch.parseDuckDuckGo(html)
        assertTrue(text.contains("- 光合作用 - 百科：植物利用光能合成有机物 & 释放氧气。"))
        assertTrue(text.contains("- 叶绿体结构：类囊体薄膜上分布着色素。"))
        assertEquals("", WebResearch.parseDuckDuckGo("<html>无结果</html>"))
    }

    @Test
    fun parsesBingSnippets() {
        val html = """
            <ol>
            <li class="b_algo"><h2><a href="https://example.com">光合作用原理</a></h2>
            <div><p>光反应与暗反应两个阶段。</p></div></li>
            <li class="b_algo"><h2><a href="https://example.org">影响因素</a></h2>
            <p>光照强度 &lt; 二氧化碳浓度。</p></li>
            </ol>
        """.trimIndent()
        val text = WebResearch.parseBing(html)
        assertTrue(text.contains("- 光合作用原理：光反应与暗反应两个阶段。"))
        assertTrue(text.contains("光照强度 < 二氧化碳浓度。"))
        assertEquals("", WebResearch.parseBing(""))
    }
}

/** fullZip goes through CourseJson (org.json), hence Robolectric. */
@RunWith(RobolectricTestRunner::class)
class FullZipExportTest {

    @Test
    fun fullZipContainsCourseMaterialsAttemptsAndManifest() {
        val course = sampleCourse()
        val attempts = listOf(
            AttemptRecord(
                courseId = "course-1", courseTitle = course.title,
                sceneTitle = "小测验", correct = 2, total = 3, at = 1_700_000_000_000,
            ),
            AttemptRecord(
                courseId = "other-course", courseTitle = "别的课",
                sceneTitle = "测验", correct = 1, total = 1, at = 1_700_000_100_000,
            ),
        )
        val docs = listOf(
            KnowledgeDoc(
                title = "课文", folder = "生物", content = "光合作用课文内容",
                source = "课文.txt",
            ),
            KnowledgeDoc(
                title = "板书", folder = "生物", content = "手动转录的板书",
                source = MaterialImport.mediaSource(
                    MaterialImport.MediaKind.IMAGE, "板书.jpg", "materials/abc.jpg",
                ),
            ),
        )
        val entries = zipEntries(ExportFiles.fullZip(course, attempts, docs))
        assertEquals(
            setOf(
                "course.json", "course.md", "course.html",
                "materials/01-课文.txt", "materials/02-板书.txt",
                "attempts.json", "attempts.md", "manifest.txt",
            ),
            entries.keys,
        )
        assertTrue(entries.getValue("course.md").contains("光合作用入门"))
        assertTrue(entries.getValue("course.html").contains("<!DOCTYPE html>"))
        assertTrue(entries.getValue("materials/01-课文.txt").contains("光合作用课文内容"))
        assertTrue(entries.getValue("materials/02-板书.txt").contains("手动转录的板书"))
        // Internal media marker must not leak into the exported material.
        assertFalse(entries.getValue("materials/02-板书.txt").contains("COGNARA_MEDIA"))
        val attemptsJson = entries.getValue("attempts.json")
        assertTrue(attemptsJson.contains("\"sceneTitle\": \"小测验\""))
        assertTrue(attemptsJson.contains("\"correct\": 2"))
        assertFalse(attemptsJson.contains("别的课"))
        assertTrue(entries.getValue("attempts.md").contains("2 / 3"))
        assertTrue(entries.getValue("manifest.txt").contains("材料：2 份"))
        // The full package still re-imports as a course.
        val restored = ZipExporter.import(ExportFiles.fullZip(course, attempts, docs))
        assertNotNull(restored)
        assertEquals(course.title, restored?.title)
        assertEquals(2, restored?.scenes?.size)
    }

    @Test
    fun safeNameAndUniqueFile() {
        assertEquals("a_b_c", ExportFiles.safeName("a/b c"))
        assertEquals("cognara-course", ExportFiles.safeName("///"))
    }
}

class VideoExportPureTest {

    @Test
    fun rgbToYuvKnownColors() {
        // 2x2: white, black / red, blue (ARGB).
        val pixels = intArrayOf(
            0xFFFFFFFF.toInt(), 0xFF000000.toInt(),
            0xFFFF0000.toInt(), 0xFF0000FF.toInt(),
        )
        val planes = VideoExport.rgbToYuv(pixels, 2, 2)
        assertEquals(4, planes.y.size)
        assertEquals(1, planes.u.size)
        assertEquals(235, planes.y[0].toInt() and 0xFF) // white Y
        assertEquals(16, planes.y[1].toInt() and 0xFF) // black Y
        // Chroma sampled from top-left (white): neutral 128/128.
        assertEquals(128, planes.u[0].toInt() and 0xFF)
        assertEquals(128, planes.v[0].toInt() and 0xFF)
        // Pure red 2x2: U below neutral, V well above.
        val red = VideoExport.rgbToYuv(IntArray(4) { 0xFFFF0000.toInt() }, 2, 2)
        assertTrue((red.u[0].toInt() and 0xFF) < 128)
        assertTrue((red.v[0].toInt() and 0xFF) > 200)
    }

    @Test
    fun blendPlanesEndpointsAndMidpoint() {
        val black = VideoExport.rgbToYuv(IntArray(4) { 0xFF000000.toInt() }, 2, 2)
        val white = VideoExport.rgbToYuv(IntArray(4) { 0xFFFFFFFF.toInt() }, 2, 2)
        val atStart = VideoExport.blendPlanes(black, white, 0f)
        val atEnd = VideoExport.blendPlanes(black, white, 1f)
        val mid = VideoExport.blendPlanes(black, white, 0.5f)
        assertEquals(16, atStart.y[0].toInt() and 0xFF)
        assertEquals(235, atEnd.y[0].toInt() and 0xFF)
        val midY = mid.y[0].toInt() and 0xFF
        assertTrue(midY in 120..132)
    }
}
