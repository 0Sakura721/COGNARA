package com.cognara.app

import com.cognara.app.agent.SceneQuality
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.SceneType
import com.cognara.app.engine.PlaybackRhythm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** v0.10 课堂节奏与生成质量修复层。 */
@RunWith(RobolectricTestRunner::class)
class CognaraV10Test {

    @Test
    fun splitSentencesKeepsPunctuationAndMergesFragments() {
        val parts = PlaybackRhythm.splitSentences("先看这个例子。好。为什么会这样呢？因为条件变了")
        assertEquals(3, parts.size)
        assertTrue(parts[0].endsWith("好。"))
        assertTrue(parts[1].endsWith("？"))
    }

    @Test
    fun speakMillisGrowsWithLength() {
        val short = PlaybackRhythm.speakMillis("你好。")
        val long = PlaybackRhythm.speakMillis("这是一个比较长的讲解句子，用来说明一个重要的概念。")
        assertTrue(long > short)
        assertTrue(short > 0)
    }

    @Test
    fun karaokeAtStaysInBounds() {
        val text = "第一句讲概念。第二句举例子。第三句做总结。"
        val (index, fraction) = PlaybackRhythm.karaokeAt(text, 0.5f)
        assertTrue(index in 0..2)
        assertTrue(fraction in 0f..1f)
        val (lastIndex, _) = PlaybackRhythm.karaokeAt(text, 1f)
        assertEquals(2, lastIndex)
    }

    @Test
    fun repairOutlineFillsMissingSceneTypes() {
        val outline = CourseOutline(
            title = "光合作用",
            items = listOf(
                OutlineItem(type = SceneType.SLIDE, title = "什么是光合作用"),
                OutlineItem(type = SceneType.SLIDE, title = "反应过程"),
            ),
        )
        val repaired = SceneQuality.repairOutline(outline, "光合作用")
        val types = repaired.items.map { it.type }.toSet()
        assertTrue(SceneType.SIM in types)
        assertTrue(SceneType.QUIZ in types)
        assertTrue(SceneType.GAME in types)
        assertTrue(SceneType.PBL in types)
        assertTrue(SceneType.MINDMAP in types)
        assertEquals(SceneType.SLIDE, repaired.items.first().type)
        assertEquals(SceneType.SLIDE, repaired.items.last().type)
    }

    @Test
    fun repairQuestionsSpreadsAnswerPositions() {
        val questions = (1..4).map { i ->
            QuizQuestion(
                id = "q$i",
                prompt = "第 $i 题？",
                options = listOf("正确项$i", "干扰甲$i", "干扰乙$i", "干扰丙$i"),
                answer = listOf(0),
                explanation = "解析$i",
            )
        }
        val repaired = SceneQuality.repairQuestions(questions, "测验")
        val positions = repaired.map { it.answer.first() }.toSet()
        assertTrue("答案位置不应全挤在 A：$positions", positions.size > 1)
        repaired.forEach { q ->
            assertTrue(q.answer.first() in q.options.indices)
            assertTrue(q.options[q.answer.first()].startsWith("正确项"))
        }
    }
}
