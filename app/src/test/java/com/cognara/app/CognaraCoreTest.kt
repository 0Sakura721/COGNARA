package com.cognara.app

import com.cognara.app.agent.Generation
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.CourseJson
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.SceneType
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.Playback
import com.cognara.app.engine.PlaybackState
import com.cognara.app.engine.QuizGrader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CourseJsonTest {

    @Test
    fun courseRoundTrip() {
        val course = SampleCourse.create()
        val decoded = CourseJson.decodeCourse(CourseJson.encodeCourse(course))
        assertNotNull(decoded)
        assertEquals(course.title, decoded!!.title)
        assertEquals(course.scenes.size, decoded.scenes.size)
        val quiz = decoded.scenes.first { it.type == SceneType.QUIZ }
        assertEquals(4, quiz.questions.size)
        assertEquals(listOf(0, 1, 2), quiz.questions[1].answer)
        val pbl = decoded.scenes.first { it.type == SceneType.PBL }
        assertEquals(4, pbl.milestones.size)
        val game = decoded.scenes.first { it.type == SceneType.GAME }
        assertEquals(5, game.gamePairs.size)
    }

    @Test
    fun tolerantDecodeWithFencesAndProse() {
        val json = CourseJson.encodeCourse(SampleCourse.create())
        val wrapped = "好的，这是课堂：\n```json\n$json\n```\n希望对你有帮助"
        val decoded = CourseJson.decodeCourse(wrapped)
        assertNotNull(decoded)
        assertEquals("二次函数：从抛物线到最值", decoded!!.title)
    }

    @Test
    fun decodeRejectsGarbage() {
        assertNull(CourseJson.decodeCourse("not json at all"))
        assertNull(CourseJson.decodeCourse("{}"))
        assertNull(CourseJson.decodeCourse(""))
    }

    @Test
    fun outlineRoundTripAndParse() {
        val outline = LocalCourse.outline("光合作用", "")
        val parsed = CourseJson.decodeOutline(CourseJson.encodeOutline(outline), "光合作用")
        assertNotNull(parsed)
        assertEquals(outline.items.size, parsed!!.items.size)
        assertEquals(SceneType.SIM, parsed.items[3].type)
    }

    @Test
    fun extractJsonHandlesBracesInStrings() {
        val text = """前缀 {"title":"含 } 大括号","items":[]} 后缀"""
        assertEquals("""{"title":"含 } 大括号","items":[]}""", CourseJson.extractJson(text))
    }
}

class QuizGraderTest {

    private fun question(kind: String, answer: List<Int> = listOf(0), fill: String = "") =
        QuizQuestion(kind = kind, prompt = "题", options = listOf("A", "B", "C", "D"), answer = answer, fillAnswer = fill)

    @Test
    fun singleChoice() {
        assertTrue(QuizGrader.grade(question("SINGLE", listOf(1)), setOf(1), ""))
        assertFalse(QuizGrader.grade(question("SINGLE", listOf(1)), setOf(0), ""))
        assertFalse(QuizGrader.grade(question("SINGLE", listOf(1)), emptySet(), ""))
    }

    @Test
    fun multiChoiceRequiresExactSet() {
        val q = question("MULTI", listOf(0, 2))
        assertTrue(QuizGrader.grade(q, setOf(2, 0), ""))
        assertFalse(QuizGrader.grade(q, setOf(0), ""))
        assertFalse(QuizGrader.grade(q, setOf(0, 1, 2), ""))
    }

    @Test
    fun judgeAndFill() {
        assertTrue(QuizGrader.grade(question("JUDGE", listOf(1)), setOf(1), ""))
        assertTrue(QuizGrader.grade(question("FILL", fill = "迁移"), emptySet(), " 迁移 "))
        assertFalse(QuizGrader.grade(question("FILL", fill = "迁移"), emptySet(), ""))
        assertFalse(QuizGrader.grade(question("FILL", fill = "迁移"), emptySet(), "背诵"))
    }

    @Test
    fun scoreCountsCorrect() {
        val q1 = question("SINGLE", listOf(0))
        val q2 = question("SINGLE", listOf(1))
        val result = QuizGrader.score(
            listOf(q1, q2),
            mapOf(q1.id to (setOf(0) to ""), q2.id to (setOf(0) to "")),
        )
        assertEquals(1 to 2, result)
    }
}

class PlaybackTest {

    @Test
    fun nextPrevJump() {
        var state = PlaybackState(sceneIndex = 0)
        state = Playback.next(state, 3)
        assertEquals(1, state.sceneIndex)
        state = Playback.next(state, 3)
        assertEquals(2, state.sceneIndex)
        state = Playback.next(state, 3)
        assertTrue(state.finished)
        assertFalse(state.playing)
        state = Playback.prev(state)
        assertEquals(1, state.sceneIndex)
        assertFalse(state.finished)
        state = Playback.jumpTo(state, 99, 3)
        assertEquals(2, state.sceneIndex)
        state = Playback.jumpTo(state, -5, 3)
        assertEquals(0, state.sceneIndex)
    }

    @Test
    fun togglePlayRestartsWhenFinished() {
        val finished = PlaybackState(sceneIndex = 2, finished = true)
        val restarted = Playback.togglePlay(finished)
        assertEquals(0, restarted.sceneIndex)
        assertTrue(restarted.playing)
        assertFalse(restarted.finished)
    }

    @Test
    fun progressFraction() {
        assertEquals(0.5f, Playback.progress(PlaybackState(sceneIndex = 1), 4), 0.001f)
        assertEquals(0f, Playback.progress(PlaybackState(), 0), 0.001f)
    }
}

@RunWith(RobolectricTestRunner::class)
class GenerationAndExportTest {

    @Test
    fun localCourseStructure() {
        val outline = LocalCourse.outline("牛顿第二定律", "")
        val course = LocalCourse.course("牛顿第二定律", "", outline)
        assertEquals("本地模板", course.source)
        assertEquals(outline.items.size, course.scenes.size)
        assertTrue(course.scenes.any { it.type == SceneType.QUIZ && it.questions.isNotEmpty() })
        assertTrue(course.scenes.any { it.type == SceneType.PBL && it.milestones.isNotEmpty() })
        assertTrue(course.scenes.any { it.type == SceneType.SIM })
        assertTrue(course.scenes.any { it.type == SceneType.GAME && it.gamePairs.isNotEmpty() })
        assertTrue(course.scenes.all { it.narration.isNotBlank() })
        assertTrue(course.scenes.all { it.actions.isNotEmpty() })
    }

    @Test
    fun sampleCourseCoversAllSceneTypes() {
        val types = SampleCourse.create().scenes.map { it.type }.toSet()
        assertEquals(SceneType.entries.toSet(), types)
    }

    @Test
    fun exportMarkdownAndJsonRoundTrip() {
        val course = SampleCourse.create()
        val markdown = Exporter.toMarkdown(course)
        assertTrue(markdown.contains("# 二次函数"))
        assertTrue(markdown.contains("答案："))
        assertTrue(markdown.contains("COGNARA"))
        val restored = Exporter.fromJson(Exporter.toJson(course))
        assertNotNull(restored)
        assertEquals(course.scenes.size, restored!!.scenes.size)
    }

    @Test
    fun parseDiscussion() {
        val text = """[{"name":"小满","text":"为什么？"},{"name":"阿澈","text":"反例呢"}]"""
        val parsed = Generation.parseDiscussion(text)
        assertEquals(2, parsed.size)
        assertEquals("小满" to "为什么？", parsed[0])
        assertTrue(Generation.parseDiscussion("没有数组").isEmpty())
    }

    @Test
    fun promptsContainTopicAndJsonContract() {
        assertTrue(Generation.outlinePrompt("光合作用", "").contains("光合作用"))
        val outline = LocalCourse.outline("光合作用", "")
        val coursePrompt = Generation.coursePrompt("光合作用", "", outline)
        assertTrue(coursePrompt.contains("narration"))
        assertTrue(coursePrompt.contains("gamePairs"))
        assertTrue(coursePrompt.contains("actions"))
        assertTrue(Generation.outlinePrompt("光合作用", "").contains("GAME"))
    }
}
