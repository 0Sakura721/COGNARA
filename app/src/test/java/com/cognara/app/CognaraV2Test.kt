package com.cognara.app

import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.MaterialImport
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.CourseJson
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.engine.ActionEngine
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.engine.CodeRunner
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.PptxExporter
import com.cognara.app.engine.StudyStats
import com.cognara.app.engine.ZipExporter
import com.cognara.app.ui.materialWithDocs
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** v0.2.0 新增字段的 JSON 往返与旧数据兼容（org.json 需 Robolectric）。 */
@RunWith(RobolectricTestRunner::class)
class NewFieldsJsonTest {

    @Test
    fun courseAndSceneNewFieldsRoundTrip() {
        val base = SampleCourse.create()
        val course = base.copy(
            coverSeed = 424242,
            studySeconds = 3661L,
            completed = true,
            progressScene = 5,
            mastery = 75,
            scenes = base.scenes.map { scene ->
                when (scene.type) {
                    SceneType.GAME -> scene.copy(
                        gamePairs = listOf("顶点式=y = a(x-h)²+k", "对称轴=x = h"),
                        actions = listOf("speak:来配对", "pause:2", "ask:哪一对最有把握？"),
                    )
                    SceneType.PBL -> scene.copy(pblStage = 2)
                    else -> scene
                }
            },
        )
        val decoded = CourseJson.decodeCourse(CourseJson.encodeCourse(course))
        assertNotNull(decoded)
        decoded ?: return
        assertEquals(424242, decoded.coverSeed)
        assertEquals(3661L, decoded.studySeconds)
        assertTrue(decoded.completed)
        assertEquals(5, decoded.progressScene)
        assertEquals(75, decoded.mastery)
        val game = decoded.scenes.first { it.type == SceneType.GAME }
        assertEquals(listOf("顶点式=y = a(x-h)²+k", "对称轴=x = h"), game.gamePairs)
        assertEquals(3, game.actions.size)
        assertEquals(2, decoded.scenes.first { it.type == SceneType.PBL }.pblStage)
    }

    @Test
    fun oldJsonWithoutNewFieldsGetsDefaults() {
        val old = """{"title":"旧课","scenes":[{"type":"GAME","title":"配对"}]}"""
        val decoded = CourseJson.decodeCourse(old)
        assertNotNull(decoded)
        decoded ?: return
        assertEquals(0, decoded.coverSeed)
        assertEquals(0L, decoded.studySeconds)
        assertFalse(decoded.completed)
        val scene = decoded.scenes.single()
        assertEquals(SceneType.GAME, scene.type)
        assertTrue(scene.gamePairs.isEmpty())
        assertTrue(scene.actions.isEmpty())
        assertEquals(0, scene.pblStage)
    }

    @Test
    fun decodeSceneJsonToleratesWrapperAndClampsStage() {
        val wrapped = """{"scene":{"type":"PBL","title":"项目","pblStage":9,""" +
            """"milestones":[{"title":"讨论：定目标","detail":"写清目标"}]}}"""
        val scene = CourseJson.decodeSceneJson(wrapped)
        assertNotNull(scene)
        assertEquals(SceneType.PBL, scene!!.type)
        assertEquals(3, scene.pblStage)
        assertEquals(1, scene.milestones.size)
        assertNull(CourseJson.decodeSceneJson("不是 JSON"))
    }

    @Test
    fun outlineParsesGameAndPblTypes() {
        val text = """{"title":"课","summary":"s","items":[""" +
            """{"type":"GAME","title":"配对","goal":"巩固"},""" +
            """{"type":"pbl","title":"项目","goal":"讨论→计划→动手→复盘"}]}"""
        val outline = CourseJson.decodeOutline(text, "主题")
        assertNotNull(outline)
        assertEquals(SceneType.GAME, outline!!.items[0].type)
        assertEquals(SceneType.PBL, outline.items[1].type)
    }

    @Test
    fun markdownExportCoversGameAndPblStage() {
        val markdown = Exporter.toMarkdown(SampleCourse.create())
        assertTrue(markdown.contains("配对游戏："))
        assertTrue(markdown.contains("项目阶段：讨论"))
    }
}

class ActionEngineTest {

    @Test
    fun parsesEveryActionKind() {
        assertEquals(
            ClassroomAction.Speak("同学们好"),
            ActionEngine.parseAction("speak:同学们好"),
        )
        assertEquals(
            ClassroomAction.BoardText("顶点 (h, k)"),
            ActionEngine.parseAction("board:顶点 (h, k)"),
        )
        // Legacy whiteboard prefix still means board text.
        assertEquals(
            ClassroomAction.BoardText("旧板书"),
            ActionEngine.parseAction("text:旧板书"),
        )
        assertEquals(
            ClassroomAction.BoardShape("triangle"),
            ActionEngine.parseAction("shape:Triangle"),
        )
        assertEquals(
            ClassroomAction.BoardChart(listOf(1f, 3f, 5f)),
            ActionEngine.parseAction("chart:1,3,5"),
        )
        assertEquals(
            ClassroomAction.Spotlight(2),
            ActionEngine.parseAction("spotlight:2"),
        )
        assertEquals(
            ClassroomAction.Laser(0.5f, 0.4f),
            ActionEngine.parseAction("laser:0.5,0.4"),
        )
        assertEquals(
            ClassroomAction.Pause(2f),
            ActionEngine.parseAction("pause:2"),
        )
        assertEquals(
            ClassroomAction.Ask("最高点在哪里？"),
            ActionEngine.parseAction("ask:最高点在哪里？"),
        )
    }

    @Test
    fun clampsLaserAndPause() {
        assertEquals(
            ClassroomAction.Laser(1f, 0f),
            ActionEngine.parseAction("laser:1.5,-0.2"),
        )
        assertEquals(
            ClassroomAction.Pause(30f),
            ActionEngine.parseAction("pause:99"),
        )
    }

    @Test
    fun rejectsInvalidActions() {
        assertNull(ActionEngine.parseAction("没有冒号"))
        assertNull(ActionEngine.parseAction("speak:"))
        assertNull(ActionEngine.parseAction("shape:star"))
        assertNull(ActionEngine.parseAction("chart:abc"))
        assertNull(ActionEngine.parseAction("spotlight:-1"))
        assertNull(ActionEngine.parseAction("laser:0.5"))
        assertNull(ActionEngine.parseAction("pause:-3"))
        assertNull(ActionEngine.parseAction("dance:转圈"))
        assertNull(ActionEngine.parseAction(""))
    }

    @Test
    fun explicitActionsWinAndDerivedFallbackWorks() {
        val explicit = Scene(
            narration = "讲解稿",
            actions = listOf("speak:开场", "无效行", "ask:想一想？"),
        )
        assertEquals(
            listOf(ClassroomAction.Speak("开场"), ClassroomAction.Ask("想一想？")),
            ActionEngine.actionsFor(explicit),
        )

        val derived = Scene(
            narration = "讲解稿",
            whiteboard = listOf("text:板书", "shape:circle", "chart:1,2"),
            bullets = listOf("要点一", "要点二"),
        )
        val actions = ActionEngine.actionsFor(derived)
        assertEquals(ClassroomAction.Speak("讲解稿"), actions[0])
        assertTrue(actions.contains(ClassroomAction.BoardText("板书")))
        assertTrue(actions.contains(ClassroomAction.BoardShape("circle")))
        assertTrue(actions.contains(ClassroomAction.BoardChart(listOf(1f, 2f))))
        assertEquals(ClassroomAction.Spotlight(1), actions.last())
    }
}

class CodeRunnerTest {

    @Test
    fun evaluatesArithmeticWithPrecedence() {
        assertEquals("7", CodeRunner.run("print(1 + 2 * 3)"))
        assertEquals("9", CodeRunner.run("print((1 + 2) * 3)"))
        assertEquals("1", CodeRunner.run("print(10 % 3)"))
        assertEquals("2.5", CodeRunner.run("print(5 / 2)"))
        assertEquals("-3", CodeRunner.run("print(-(1 + 2))"))
    }

    @Test
    fun variablesStringsAndComparisons() {
        val code = """
            val a = 2
            var b = a * 3
            b = b + 1
            print(b)
            print("结果是：" + b)
            print(b > a)
            print("顶点" == "顶点")
        """.trimIndent()
        assertEquals("7\n结果是：7\ntrue\ntrue", CodeRunner.run(code))
    }

    @Test
    fun bareExpressionAndComments() {
        assertEquals("5", CodeRunner.run("2 + 3 // 这是注释"))
        assertEquals("a//b", CodeRunner.run("""print("a//b")"""))
        assertTrue(CodeRunner.run("").contains("没有输出"))
        assertTrue(CodeRunner.run("// 只有注释").contains("没有输出"))
    }

    @Test
    fun errorsAreReportedPerLineAndExecutionContinues() {
        val out = CodeRunner.run("print(1 / 0)\nprint(42)")
        assertTrue(out.contains("第 1 行出错"))
        assertTrue(out.contains("除数不能为 0"))
        assertTrue(out.endsWith("42"))

        assertTrue(CodeRunner.run("print(x)").contains("还没有赋值"))
        assertTrue(CodeRunner.run("print(1 \$ 2)").contains("不支持的符号"))
        assertTrue(CodeRunner.run("print(\"未闭合)").contains("出错"))
        assertTrue(CodeRunner.run("for (i in 1..3) print(i)").contains("出错"))
    }
}

/** ZIP / PPTX 导出（ZIP 内含 course.json，走 org.json 需 Robolectric）。 */
@RunWith(RobolectricTestRunner::class)
class ExportFilesTest {

    private fun zipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    @Test
    fun zipExportImportRoundTrip() {
        val course = SampleCourse.create().copy(studySeconds = 120, completed = true)
        val bytes = ZipExporter.export(course)
        val entries = zipEntries(bytes)
        assertEquals(setOf("course.json", "course.md"), entries.keys)
        assertTrue(entries.getValue("course.md").toString(Charsets.UTF_8).contains("# 二次函数"))

        val restored = ZipExporter.import(bytes)
        assertNotNull(restored)
        assertEquals(course.title, restored!!.title)
        assertEquals(course.scenes.size, restored.scenes.size)
        assertEquals(120L, restored.studySeconds)
        assertTrue(restored.completed)
        assertEquals(
            5,
            restored.scenes.first { it.type == SceneType.GAME }.gamePairs.size,
        )
    }

    @Test
    fun zipImportToleratesRawJsonAndRejectsGarbage() {
        val json = Exporter.toJson(SampleCourse.create())
        val restored = ZipExporter.import(json.toByteArray(Charsets.UTF_8))
        assertNotNull(restored)
        assertEquals("二次函数：从抛物线到最值", restored!!.title)
        assertNull(ZipExporter.import("not a zip or json".toByteArray(Charsets.UTF_8)))
    }

    @Test
    fun pptxIsZipWithOneSlidePartPerScene() {
        val course = SampleCourse.create()
        val bytes = PptxExporter.export(course)
        // ZIP local-file signature.
        assertEquals('P'.code.toByte(), bytes[0])
        assertEquals('K'.code.toByte(), bytes[1])
        val entries = zipEntries(bytes)
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("ppt/presentation.xml"))
        assertTrue(entries.containsKey("ppt/slideMasters/slideMaster1.xml"))
        assertTrue(entries.containsKey("ppt/theme/theme1.xml"))
        val slides = entries.keys.filter {
            it.startsWith("ppt/slides/slide") && it.endsWith(".xml")
        }
        assertEquals(course.scenes.size, slides.size)
        assertTrue(entries.containsKey("ppt/slides/slide${course.scenes.size}.xml"))
        val contentTypes = entries.getValue("[Content_Types].xml").toString(Charsets.UTF_8)
        assertTrue(contentTypes.contains("/ppt/slides/slide${course.scenes.size}.xml"))
        val firstSlide = entries.getValue("ppt/slides/slide1.xml").toString(Charsets.UTF_8)
        assertTrue(firstSlide.contains("导入：一颗球的轨迹"))
    }

    @Test
    fun pptxEscapesXmlAndFallsBackForEmptyCourse() {
        val course = Course(
            title = "空课",
            summary = "简介",
            scenes = listOf(Scene(title = "A & B <C>", body = "正文 \"引号\"")),
        )
        val entries = zipEntries(PptxExporter.export(course))
        val slide = entries.getValue("ppt/slides/slide1.xml").toString(Charsets.UTF_8)
        assertTrue(slide.contains("A &amp; B &lt;C&gt;"))
        assertFalse(slide.contains("<C>"))

        val emptyEntries = zipEntries(PptxExporter.export(Course(title = "只有标题")))
        assertTrue(emptyEntries.containsKey("ppt/slides/slide1.xml"))
        assertFalse(emptyEntries.containsKey("ppt/slides/slide2.xml"))
    }
}

class StudyStatsTest {

    private val day = 86_400_000L

    private fun attempt(correct: Int, total: Int, at: Long, scene: String = "随堂测验") =
        AttemptRecord(
            courseId = "c1",
            courseTitle = "二次函数",
            sceneTitle = scene,
            correct = correct,
            total = total,
            at = at,
        )

    @Test
    fun streakStudyDaysAndAccuracy() {
        val now = System.currentTimeMillis()
        val attempts = listOf(
            attempt(3, 4, now),
            attempt(4, 5, now - day),
            attempt(2, 4, now - 2 * day),
            attempt(1, 2, now - 4 * day),
        )
        assertEquals(3, StudyStats.streakDays(attempts, now))
        assertEquals(4, StudyStats.studyDays(attempts))
        assertEquals(10f / 15f, StudyStats.accuracy(attempts), 0.001f)
        // Streak ending yesterday still counts; an old attempt alone does not.
        assertEquals(
            2,
            StudyStats.streakDays(listOf(attempt(1, 1, now - day), attempt(1, 1, now - 2 * day)), now),
        )
        assertEquals(0, StudyStats.streakDays(listOf(attempt(1, 1, now - 5 * day)), now))
        assertEquals(0, StudyStats.streakDays(emptyList(), now))
        assertEquals(0f, StudyStats.accuracy(emptyList()), 0.001f)
    }

    @Test
    fun wrongItemsFilterAndOrder() {
        val now = System.currentTimeMillis()
        val attempts = listOf(
            attempt(4, 4, now), // fully correct: excluded
            attempt(0, 0, now - day), // no questions: excluded
            attempt(2, 4, now - 2 * day, scene = "旧错题"),
            attempt(3, 5, now - day, scene = "新错题"),
        )
        val wrong = StudyStats.wrongItems(attempts)
        assertEquals(2, wrong.size)
        assertEquals("新错题", wrong[0].sceneTitle)
        assertEquals("旧错题", wrong[1].sceneTitle)
        assertEquals(3, wrong[0].correct)
        assertEquals(5, wrong[0].total)
    }

    @Test
    fun summarizeAggregatesCourses() {
        val now = System.currentTimeMillis()
        val courses = listOf(
            Course(title = "甲", studySeconds = 600, completed = true),
            Course(title = "乙", studySeconds = -50, completed = false),
        )
        val summary = StudyStats.summarize(courses, listOf(attempt(1, 2, now)), now)
        assertEquals(600L, summary.totalStudySeconds)
        assertEquals(1, summary.completedCourses)
        assertEquals(2, summary.totalCourses)
        assertEquals(1, summary.attemptCount)
        assertEquals(1, summary.streakDays)
        assertEquals(1, summary.wrongItems.size)
    }
}

class MaterialImportTest {

    @Test
    fun extractsPlainTextAndMarkdown() {
        assertEquals(
            "光合作用的原理",
            MaterialImport.extractText("课文.txt", "光合作用的原理".toByteArray(Charsets.UTF_8)),
        )
        assertTrue(
            MaterialImport.extractText("笔记.md", "# 标题\n正文".toByteArray(Charsets.UTF_8))
                .contains("正文"),
        )
        // UTF-8 BOM is stripped.
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "带 BOM".toByteArray(Charsets.UTF_8)
        assertEquals("带 BOM", MaterialImport.extractText("a.txt", bom))
    }

    @Test
    fun extractsGbkTextAndRejectsBinary() {
        val gbk = "光合作用".toByteArray(charset("GBK"))
        assertEquals("光合作用", MaterialImport.extractText("课文.txt", gbk))
        // Control-char soup stays unprintable even after the GBK fallback.
        val binary = ByteArray(64) { (it % 32).toByte() }
        assertEquals("", MaterialImport.extractText("data.bin", binary))
    }

    @Test
    fun htmlToTextStripsTagsScriptsAndEntities() {
        val html = """
            <html><head><style>.x{color:red}</style><script>alert(1)</script></head>
            <body><h1>标题&amp;副标题</h1><p>第一段&nbsp;内容</p><p>第二段&lt;注&gt;</p></body></html>
        """.trimIndent()
        val text = MaterialImport.htmlToText(html)
        assertTrue(text.contains("标题&副标题"))
        assertTrue(text.contains("第一段 内容"))
        assertTrue(text.contains("第二段<注>"))
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("color"))
    }

    private fun pdfWithStream(streamBytes: ByteArray): ByteArray {
        val head = "%PDF-1.4\n1 0 obj\n<< /Length ${streamBytes.size} >>\nstream\n"
            .toByteArray(Charsets.ISO_8859_1)
        val tail = "\nendstream\nendobj\n%%EOF".toByteArray(Charsets.ISO_8859_1)
        return head + streamBytes + tail
    }

    @Test
    fun extractsTextFromPlainPdfStream() {
        val content = "BT /F1 24 Tf (Hello PDF) Tj (Second Line) Tj ET"
        val pdf = pdfWithStream(content.toByteArray(Charsets.ISO_8859_1))
        val text = MaterialImport.extractText("讲义.pdf", pdf)
        assertTrue(text.contains("Hello PDF"))
        assertTrue(text.contains("Second Line"))
    }

    @Test
    fun extractsTextFromFlatePdfStreamAndTjArray() {
        val content = "BT [(Flate) 120 (Text)] TJ ET"
        val compressed = ByteArrayOutputStream().also { out ->
            DeflaterOutputStream(out).use { it.write(content.toByteArray(Charsets.ISO_8859_1)) }
        }.toByteArray()
        val text = MaterialImport.extractText("讲义.pdf", pdfWithStream(compressed))
        assertTrue(text.contains("FlateText"))
    }

    @Test
    fun pdfWithoutTextYieldsEmptyHonestly() {
        assertEquals("", MaterialImport.extractText("scan.pdf", "not a pdf".toByteArray()))
        val noText = pdfWithStream("BT ET".toByteArray(Charsets.ISO_8859_1))
        assertEquals("", MaterialImport.extractText("scan.pdf", noText))
    }
}

class GamePblTemplateTest {

    @Test
    fun localOutlineAndCourseCoverGameAndPbl() {
        val outline = LocalCourse.outline("光合作用", "")
        assertTrue(outline.items.any { it.type == SceneType.GAME })
        assertTrue(outline.items.any { it.type == SceneType.PBL })

        val course = LocalCourse.course("光合作用", "", outline)
        val game = course.scenes.first { it.type == SceneType.GAME }
        assertEquals(5, game.gamePairs.size)
        val lefts = game.gamePairs.map { it.substringBefore("=") }
        val rights = game.gamePairs.map { it.substringAfter("=") }
        assertTrue(lefts.all { it.isNotBlank() } && rights.all { it.isNotBlank() })
        assertEquals(lefts.size, lefts.distinct().size)
        assertEquals(rights.size, rights.distinct().size)

        val pbl = course.scenes.first { it.type == SceneType.PBL }
        assertEquals(0, pbl.pblStage)
        assertEquals(
            listOf("讨论", "计划", "动手", "复盘"),
            pbl.milestones.map { it.title.substringBefore("：") },
        )
        // Every local scene ships a parseable action sequence.
        course.scenes.forEach { scene ->
            assertTrue(scene.actions.isNotEmpty())
            assertTrue(scene.actions.all { ActionEngine.parseAction(it) != null })
        }
    }

    @Test
    fun sampleCourseGameAndPblStructure() {
        val course = SampleCourse.create()
        val game = course.scenes.first { it.type == SceneType.GAME }
        assertEquals(5, game.gamePairs.size)
        assertTrue(game.gamePairs.all { it.contains("=") })
        val pbl = course.scenes.first { it.type == SceneType.PBL }
        assertEquals(4, pbl.milestones.size)
        assertEquals(
            listOf("讨论", "计划", "动手", "复盘"),
            pbl.milestones.map { it.title.substringBefore("：") },
        )
        // All seven scene types are present exactly as the UI renders them.
        assertEquals(SceneType.entries.toSet(), course.scenes.map { it.type }.toSet())
    }

    @Test
    fun localRewriteIsLabelledAndStructural() {
        val scene = SampleCourse.create().scenes[1]
        val shorter = LocalCourse.localRewrite(scene, "精简一点")
        assertTrue(shorter.bullets.size <= 2)
        assertTrue(shorter.narration.contains("本地改写"))
        val withExample = LocalCourse.localRewrite(scene, "加个例子")
        assertTrue(withExample.bullets.size > scene.bullets.size)
        assertTrue(withExample.narration.contains("本地改写"))
    }

    @Test
    fun knowledgeDocsFoldIntoMaterialOnlyWhenSelected() {
        val docs = listOf(
            KnowledgeDoc(id = "a", title = "课文", content = "光合作用内容"),
            KnowledgeDoc(id = "b", title = "讲义", content = "牛顿定律内容"),
        )
        val folded = materialWithDocs("基础材料", docs, setOf("a"))
        assertTrue(folded.contains("基础材料"))
        assertTrue(folded.contains("【知识库资料：课文】"))
        assertTrue(folded.contains("光合作用内容"))
        assertFalse(folded.contains("牛顿定律内容"))
        assertEquals("基础材料", materialWithDocs("基础材料", docs, emptySet()))
    }
}
