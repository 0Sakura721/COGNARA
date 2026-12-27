package com.cognara.app

import com.cognara.app.data.AppSettings
import com.cognara.app.net.ReasoningDialect
import com.cognara.app.net.ReasoningEffort
import com.cognara.app.net.ReasoningParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 思考强度：档位归一、方言识别与各家请求字段翻译（纯 JVM）。 */
class CognaraV8ReasoningTest {

    @Test
    fun defaultsStayUntouchedForCompatibility() {
        val settings = AppSettings()
        assertEquals("AUTO", settings.reasoningEffort)
        assertEquals("AUTO", settings.reasoningDialect)
        assertTrue(ReasoningParams.fields("AUTO", "DEEPSEEK", "https://api.deepseek.com", "deepseek-chat").isEmpty())
        assertTrue(ReasoningParams.fields(null, null, "", "").isEmpty())
        assertTrue(ReasoningParams.fields("", "", "", "").isEmpty())
        assertEquals(ReasoningEffort.AUTO, ReasoningEffort.byId(null))
        assertEquals(ReasoningEffort.AUTO, ReasoningEffort.byId("no-such"))
        assertEquals(ReasoningEffort.HIGH, ReasoningEffort.byId("high"))
        assertEquals(ReasoningDialect.AUTO, ReasoningDialect.byId("unknown"))
    }

    @Test
    fun dialectAutoResolvesFromBaseUrl() {
        assertEquals(ReasoningDialect.DEEPSEEK, ReasoningParams.resolveDialect("AUTO", "https://api.deepseek.com"))
        assertEquals(ReasoningDialect.OPENROUTER, ReasoningParams.resolveDialect("AUTO", "https://openrouter.ai/api/v1"))
        assertEquals(ReasoningDialect.DASHSCOPE, ReasoningParams.resolveDialect("AUTO", "https://dashscope.aliyuncs.com/compatible-mode/v1"))
        assertEquals(ReasoningDialect.ZHIPU, ReasoningParams.resolveDialect("AUTO", "https://open.bigmodel.cn/api/paas/v4"))
        assertEquals(ReasoningDialect.ARK, ReasoningParams.resolveDialect("AUTO", "https://ark.cn-beijing.volces.com/api/v3"))
        assertEquals(ReasoningDialect.SILICONFLOW, ReasoningParams.resolveDialect("AUTO", "https://api.siliconflow.cn/v1"))
        assertEquals(ReasoningDialect.MOONSHOT, ReasoningParams.resolveDialect("AUTO", "https://api.moonshot.cn/v1"))
        assertEquals(ReasoningDialect.OPENAI, ReasoningParams.resolveDialect("AUTO", "https://api.openai.com/v1"))
        assertEquals(ReasoningDialect.OPENAI, ReasoningParams.resolveDialect("AUTO", "不是网址"))
        // 显式方言优先于地址。
        assertEquals(ReasoningDialect.OPENAI, ReasoningParams.resolveDialect("OPENAI", "https://api.deepseek.com"))
    }

    @Test
    fun deepSeekUsesThinkingToggleAndEffort() {
        val off = ReasoningParams.fields("OFF", "DEEPSEEK", "https://api.deepseek.com", "deepseek-chat")
        assertEquals("{\"thinking\":{\"type\":\"disabled\"}}", ReasoningParams.renderFields(off))
        val high = ReasoningParams.fields("HIGH", "DEEPSEEK", "https://api.deepseek.com", "deepseek-chat")
        assertEquals(
            "{\"thinking\":{\"type\":\"enabled\"}, \"reasoning_effort\":\"high\"}",
            ReasoningParams.renderFields(high),
        )
        val max = ReasoningParams.fields("MAX", "DEEPSEEK", "https://api.deepseek.com", "deepseek-chat")
        assertEquals("max", max["reasoning_effort"])
    }

    @Test
    fun openAiCompatibleUsesStandardEffort() {
        assertEquals(
            mapOf("reasoning_effort" to "none"),
            ReasoningParams.fields("OFF", "OPENAI", "https://api.openai.com/v1", "o4-mini"),
        )
        assertEquals(
            mapOf("reasoning_effort" to "low"),
            ReasoningParams.fields("LOW", "OPENAI", "https://api.openai.com/v1", "o4-mini"),
        )
        assertEquals(
            mapOf("reasoning_effort" to "medium"),
            ReasoningParams.fields("MEDIUM", "OPENAI", "https://api.openai.com/v1", "o4-mini"),
        )
        // 标准 OpenAI 不认 max，收敛到 high 避免 400。
        assertEquals(
            mapOf("reasoning_effort" to "high"),
            ReasoningParams.fields("MAX", "OPENAI", "https://api.openai.com/v1", "o4-mini"),
        )
    }

    @Test
    fun openRouterUsesReasoningObject() {
        assertEquals(
            "{\"reasoning\":{\"effort\":\"high\"}}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("HIGH", "OPENROUTER", "https://openrouter.ai/api/v1", "x"),
            ),
        )
    }

    @Test
    fun dashScopeAndSiliconFlowUseEnableThinking() {
        assertEquals(
            "{\"enable_thinking\":false}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("OFF", "DASHSCOPE", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
            ),
        )
        assertEquals(
            "{\"enable_thinking\":true, \"reasoning_effort\":\"high\"}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("HIGH", "DASHSCOPE", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
            ),
        )
        assertEquals(
            "{\"enable_thinking\":true, \"reasoning_effort\":\"low\"}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("LOW", "SILICONFLOW", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3"),
            ),
        )
    }

    @Test
    fun zhipuConvergesMediumToHigh() {
        assertEquals(
            "{\"thinking\":{\"type\":\"enabled\"}, \"reasoning_effort\":\"high\"}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("MEDIUM", "ZHIPU", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
            ),
        )
        assertEquals(
            "{\"thinking\":{\"type\":\"enabled\"}, \"reasoning_effort\":\"max\"}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("MAX", "ZHIPU", "https://open.bigmodel.cn/api/paas/v4", "glm-5.3"),
            ),
        )
    }

    @Test
    fun arkUsesThinkingAndEffort() {
        assertEquals(
            "{\"thinking\":{\"type\":\"disabled\"}}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("OFF", "ARK", "https://ark.cn-beijing.volces.com/api/v3", "doubao"),
            ),
        )
        assertEquals(
            "{\"thinking\":{\"type\":\"enabled\"}, \"reasoning_effort\":\"medium\"}",
            ReasoningParams.renderFields(
                ReasoningParams.fields("MEDIUM", "ARK", "https://ark.cn-beijing.volces.com/api/v3", "doubao"),
            ),
        )
    }

    @Test
    fun moonshotDistinguishesK3AndK2() {
        // K3 只接受 reasoning_effort（low/high/max），不发 thinking。
        val k3 = ReasoningParams.fields("MEDIUM", "MOONSHOT", "https://api.moonshot.cn/v1", "kimi-k3")
        assertEquals("{\"reasoning_effort\":\"high\"}", ReasoningParams.renderFields(k3))
        assertFalse(k3.containsKey("thinking"))
        // K2 用 thinking 开关，不发 reasoning_effort。
        val k2 = ReasoningParams.fields("OFF", "MOONSHOT", "https://api.moonshot.cn/v1", "kimi-k2.6")
        assertEquals("{\"thinking\":{\"type\":\"disabled\"}}", ReasoningParams.renderFields(k2))
        assertFalse(k2.containsKey("reasoning_effort"))
    }

    @Test
    fun describeTellsTheTruthForAutoAndConcrete() {
        assertTrue(
            ReasoningParams.describe("AUTO", "DEEPSEEK", "https://api.deepseek.com", "deepseek-chat")
                .contains("不发送思考参数"),
        )
        val text = ReasoningParams.describe("HIGH", "AUTO", "https://openrouter.ai/api/v1", "x")
        assertTrue(text.contains("深入"))
        assertTrue(text.contains("OpenRouter"))
        assertTrue(text.contains("\"reasoning\":{\"effort\":\"high\"}"))
    }
}
