package com.cognara.app

import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.ModelUsage
import com.cognara.app.data.Scene
import com.cognara.app.engine.ReportImage
import com.cognara.app.net.ChatClient
import com.cognara.app.net.ChatTurn
import com.cognara.app.net.ModelConfigValidator
import com.cognara.app.net.UsageEstimator
import com.cognara.app.net.describeHttpError
import com.cognara.app.net.describeNetworkError
import com.cognara.app.ui.studyStreakDays
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.3.0 分工 C 纯逻辑：用量估算、预设校验、错误文案、报告图数据。 */
class UsageEstimatorTest {

    @Test
    fun chineseCountsAboutOneTokenPerCharacter() {
        assertEquals(4, UsageEstimator.estimateTokens("你好世界"))
        assertEquals(6, UsageEstimator.estimateTokens("光合作用。真")) // 含全角句号
    }

    @Test
    fun englishCountsAboutFourCharactersPerToken() {
        assertEquals(0, UsageEstimator.estimateTokens(""))
        assertEquals(2, UsageEstimator.estimateTokens("hello"))
        assertEquals(3, UsageEstimator.estimateTokens("hello world"))
    }

    @Test
    fun inputEstimateAddsPerTurnOverhead() {
        val turns = listOf(ChatTurn("system", "你好"), ChatTurn("user", "hello"))
        // 2 + 4 overhead, 2 + 4 overhead
        assertEquals(12, UsageEstimator.estimateInputTokens(turns))
        assertEquals(0, UsageEstimator.estimateInputTokens(emptyList()))
    }

    @Test
    fun modelUsageAddsAndTotals() {
        val total = ModelUsage(2, 100, 50) + ModelUsage(1, 10, 5)
        assertEquals(ModelUsage(3, 110, 55), total)
        assertEquals(165L, total.totalTokens)
    }
}

class ModelConfigValidatorTest {

    @Test
    fun presetBaseUrlsAreValid() {
        assertNull(ModelConfigValidator.validateBaseUrl("https://api.deepseek.com"))
        assertNull(ModelConfigValidator.validateBaseUrl("https://api.openai.com/v1"))
        assertNull(ModelConfigValidator.validateBaseUrl("https://open.bigmodel.cn/api/paas/v4"))
        assertNull(ModelConfigValidator.validateBaseUrl("http://127.0.0.1:11434/v1"))
        assertNull(ModelConfigValidator.validateBaseUrl("https://example.com/v1/"))
    }

    @Test
    fun brokenBaseUrlsGetChineseErrors() {
        assertTrue(ModelConfigValidator.validateBaseUrl("")!!.contains("请填写"))
        assertTrue(ModelConfigValidator.validateBaseUrl("api.deepseek.com")!!.contains("http"))
        assertTrue(ModelConfigValidator.validateBaseUrl("https://api.deepseek .com")!!.contains("空格"))
        assertTrue(ModelConfigValidator.validateBaseUrl("https://api.deepseek.com?key=1")!!.contains("参数"))
        assertTrue(ModelConfigValidator.validateBaseUrl("https:///v1") != null)
    }

    @Test
    fun modelNamesAreValidated() {
        assertNull(ModelConfigValidator.validateModel("deepseek-chat"))
        assertNull(ModelConfigValidator.validateModel("deepseek-ai/DeepSeek-V3"))
        assertTrue(ModelConfigValidator.validateModel("")!!.contains("模型名称"))
        assertTrue(ModelConfigValidator.validateModel("deep seek")!!.contains("空格"))
        assertEquals(
            ModelConfigValidator.validateBaseUrl(""),
            ModelConfigValidator.validate("", "deepseek-chat"),
        )
        assertNull(ModelConfigValidator.validate("https://api.deepseek.com", "deepseek-chat"))
    }

    @Test
    fun chatUrlStillResolvesVersionedBases() {
        val client = ChatClient()
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            client.chatUrl("https://api.deepseek.com"),
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            client.chatUrl("https://open.bigmodel.cn/api/paas/v4"),
        )
        assertEquals(
            "https://example.com/v1/chat/completions",
            client.chatUrl("https://example.com/v1/chat/completions/"),
        )
    }
}

class ConnectionErrorTextTest {

    @Test
    fun httpErrorsAreDistinctAndActionable() {
        assertTrue(describeHttpError(401, "bad key").contains("API Key 无效"))
        assertTrue(describeHttpError(404, "").contains("不存在"))
        assertTrue(describeHttpError(429, "").contains("额度"))
        assertTrue(describeHttpError(400, "model not found").contains("模型名称"))
        assertTrue(describeHttpError(503, "").contains("服务商"))
    }

    @Test
    fun networkErrorsAreDistinct() {
        assertTrue(describeNetworkError(SocketTimeoutException()).contains("超时"))
        assertTrue(describeNetworkError(UnknownHostException()).contains("域名"))
    }
}

class ReportImageDataTest {

    private fun course() = Course(
        id = "c1",
        title = "光合作用",
        scenes = listOf(Scene(title = "导入"), Scene(title = "测验")),
        mastery = 130,
        studySeconds = 3661,
        completed = true,
    )

    @Test
    fun buildDataAggregatesOnlyThisCourseAndClamps() {
        val attempts = listOf(
            AttemptRecord(courseId = "c1", correct = 3, total = 4),
            AttemptRecord(courseId = "c1", correct = 1, total = 1),
            AttemptRecord(courseId = "other", correct = 0, total = 10),
            AttemptRecord(courseId = "c1", correct = 0, total = 0),
        )
        val data = ReportImage.buildData(course(), attempts, dateMillis = 0L)
        assertEquals("光合作用", data.courseTitle)
        assertEquals(100, data.masteryPercent)
        assertEquals(80, data.accuracyPercent)
        assertEquals("80%", data.accuracyLabel)
        assertEquals(2, data.sceneCount)
        assertTrue(data.completed)
        assertTrue(data.dateLabel.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
    }

    @Test
    fun buildDataWithoutAttemptsShowsUntestedNotZero() {
        val data = ReportImage.buildData(
            course().copy(title = "", mastery = -5, studySeconds = -10),
            emptyList(),
        )
        assertEquals("COGNARA 课堂", data.courseTitle)
        assertEquals(0, data.masteryPercent)
        assertNull(data.accuracyPercent)
        assertEquals("未测验", data.accuracyLabel)
        assertEquals("0 秒", data.studyLabel)
    }

    @Test
    fun durationAndFileNameFormatting() {
        assertEquals("45 秒", ReportImage.formatDuration(45))
        assertEquals("12 分钟", ReportImage.formatDuration(720))
        assertEquals("1 小时 1 分", ReportImage.formatDuration(3661))
        val data = ReportImage.buildData(course().copy(title = "a/b:c d"), emptyList())
        assertEquals("COGNARA课后报告-a_b_c_d.png", ReportImage.fileName(data))
    }
}

class StudyStreakTest {

    @Test
    fun streakCountsTodayAndYesterday() {
        val today = Calendar.getInstance()
        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        assertEquals(0, studyStreakDays(emptyList()))
        assertEquals(1, studyStreakDays(listOf(today.timeInMillis)))
        assertEquals(
            2,
            studyStreakDays(listOf(today.timeInMillis, yesterday.timeInMillis)),
        )
        val threeDaysAgo = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -3) }
        assertEquals(0, studyStreakDays(listOf(threeDaysAgo.timeInMillis)))
    }
}
