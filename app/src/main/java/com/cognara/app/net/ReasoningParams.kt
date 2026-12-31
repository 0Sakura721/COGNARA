package com.cognara.app.net

/**
 * 思考强度档位（持久化为 id 字符串）：
 * AUTO 不发送任何思考参数，完全交给模型默认；其余档位按接口方言翻译为
 * 对应的请求字段。不支持的模型由服务商返回错误，UI 会原样提示并允许换档。
 */
enum class ReasoningEffort(val id: String, val label: String, val hint: String) {
    AUTO("AUTO", "默认", "不发思考参数，由模型和服务商决定"),
    OFF("OFF", "关闭", "关闭深度思考，响应更快（部分推理模型不可关）"),
    LOW("LOW", "轻度", "少量思考，适合大纲和简单改写"),
    MEDIUM("MEDIUM", "均衡", "速度和深度兼顾，日常课程推荐"),
    HIGH("HIGH", "深入", "更充分地推理，复杂材料和难题更稳"),
    MAX("MAX", "极限", "最长思考链，更慢、更耗 token"),

    ;

    companion object {
        fun byId(id: String?): ReasoningEffort =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: AUTO
    }
}

/** 请求里思考参数的方言；AUTO 按 Base URL 的域名自动识别。 */
enum class ReasoningDialect(val id: String, val label: String, val hint: String) {
    AUTO("AUTO", "自动识别", "按接口地址识别服务商"),
    OPENAI("OPENAI", "OpenAI 兼容", "标准 reasoning_effort 字段"),
    DEEPSEEK("DEEPSEEK", "DeepSeek", "thinking + reasoning_effort"),
    OPENROUTER("OPENROUTER", "OpenRouter", "reasoning.effort"),
    DASHSCOPE("DASHSCOPE", "阿里百炼", "enable_thinking + reasoning_effort"),
    ZHIPU("ZHIPU", "智谱 GLM", "thinking + reasoning_effort"),
    ARK("ARK", "火山方舟", "thinking + reasoning_effort"),
    SILICONFLOW("SILICONFLOW", "硅基流动", "enable_thinking + reasoning_effort"),
    MOONSHOT("MOONSHOT", "Kimi / Moonshot", "K3 用 reasoning_effort，K2 用 thinking"),

    ;

    companion object {
        fun byId(id: String?): ReasoningDialect =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: AUTO
    }
}

/**
 * 纯函数：把「思考强度 + 方言 + 地址 + 模型」翻译成要并入请求体的字段。
 * 不依赖 Android / org.json，方便 JVM 单测。
 */
object ReasoningParams {

    /** 实际生效的方言（AUTO 时按地址推断；未知地址按 OpenAI 兼容处理）。 */
    fun resolveDialect(
        dialectId: String?,
        baseUrl: String,
    ): ReasoningDialect {
        val requested = ReasoningDialect.byId(dialectId)
        if (requested != ReasoningDialect.AUTO) return requested
        val host = runCatching { java.net.URI(baseUrl.trim()).host.orEmpty() }.getOrDefault("")
            .lowercase()
        return when {
            hostMatches(host, "deepseek.com") -> ReasoningDialect.DEEPSEEK
            hostMatches(host, "openrouter.ai") -> ReasoningDialect.OPENROUTER
            hostMatches(host, "dashscope.aliyuncs.com") -> ReasoningDialect.DASHSCOPE
            hostMatches(host, "bigmodel.cn") -> ReasoningDialect.ZHIPU
            hostMatches(host, "volces.com") -> ReasoningDialect.ARK
            hostMatches(host, "siliconflow.cn") ||
                hostMatches(host, "siliconflow.com") ->
                ReasoningDialect.SILICONFLOW
            hostMatches(host, "moonshot.cn") || hostMatches(host, "moonshot.ai") ->
                ReasoningDialect.MOONSHOT
            else -> ReasoningDialect.OPENAI
        }
    }

    /**
     * 域名匹配必须卡住标签边界：只认域名本身或其子域名，
     * evil-deepseek.com / notdeepseek.com 这类后缀仿冒不算。
     */
    fun hostMatches(host: String, domain: String): Boolean {
        val normalizedHost = host.trim().lowercase().trimEnd('.')
        val normalizedDomain = domain.trim().lowercase().trimEnd('.')
        return normalizedHost == normalizedDomain ||
            normalizedHost.endsWith(".$normalizedDomain")
    }

    /**
     * 字段值只包含 String/Boolean/嵌套 Map<String, Any>，由 ChatClient 转成
     * JSONObject。AUTO 档位永远返回空 Map（不发任何思考参数）。
     */
    fun fields(
        effortId: String?,
        dialectId: String?,
        baseUrl: String,
        model: String,
    ): Map<String, Any> {
        val effort = ReasoningEffort.byId(effortId)
        if (effort == ReasoningEffort.AUTO) return emptyMap()
        val dialect = resolveDialect(dialectId, baseUrl)
        val enabled = effort != ReasoningEffort.OFF
        val wire = effort.id.lowercase()
        val lowerModel = model.trim().lowercase()
        return when (dialect) {
            ReasoningDialect.AUTO -> emptyMap()

            ReasoningDialect.OPENAI -> mapOf(
                // OpenAI 的推理模型接受 none/low/medium/high；max 不在标准里，
                // 收敛到 high，避免直接 400。
                "reasoning_effort" to when (effort) {
                    ReasoningEffort.OFF -> "none"
                    ReasoningEffort.LOW -> "low"
                    ReasoningEffort.MEDIUM -> "medium"
                    ReasoningEffort.HIGH -> "high"
                    ReasoningEffort.MAX -> "high"
                    ReasoningEffort.AUTO -> "medium"
                },
            )

            ReasoningDialect.DEEPSEEK -> linkedMapOf<String, Any>().apply {
                put("thinking", mapOf("type" to if (enabled) "enabled" else "disabled"))
                if (enabled) put("reasoning_effort", wire)
            }

            ReasoningDialect.OPENROUTER -> mapOf(
                // OpenRouter 关闭思考的 effort 值是 none，不是 off。
                "reasoning" to mapOf(
                    "effort" to if (effort == ReasoningEffort.OFF) "none" else wire,
                ),
            )

            ReasoningDialect.DASHSCOPE -> linkedMapOf<String, Any>().apply {
                put("enable_thinking", enabled)
                if (enabled) put("reasoning_effort", wire)
            }

            ReasoningDialect.ZHIPU -> linkedMapOf<String, Any>().apply {
                put("thinking", mapOf("type" to if (enabled) "enabled" else "disabled"))
                if (enabled) {
                    // GLM 的思考强度只有 low/high/max；medium 收敛到 high。
                    put(
                        "reasoning_effort",
                        if (effort == ReasoningEffort.MEDIUM) "high" else wire,
                    )
                }
            }

            ReasoningDialect.ARK -> linkedMapOf<String, Any>().apply {
                put("thinking", mapOf("type" to if (enabled) "enabled" else "disabled"))
                if (enabled) put("reasoning_effort", wire)
            }

            ReasoningDialect.SILICONFLOW -> linkedMapOf<String, Any>().apply {
                put("enable_thinking", enabled)
                if (enabled) put("reasoning_effort", wire)
            }

            ReasoningDialect.MOONSHOT -> {
                if (lowerModel.startsWith("kimi-k3")) {
                    // K3 系列始终思考、不接受 thinking 字段，只认
                    // reasoning_effort（low/high/max）。OFF 无对应值，
                    // 钳到 low（最接近关闭）；medium 收敛到 high。
                    linkedMapOf<String, Any>().apply {
                        put(
                            "reasoning_effort",
                            when (effort) {
                                ReasoningEffort.OFF,
                                ReasoningEffort.LOW -> "low"
                                ReasoningEffort.MEDIUM,
                                ReasoningEffort.HIGH -> "high"
                                else -> wire
                            },
                        )
                    }
                } else {
                    // K2 系列等用 thinking 开关；推理强度字段不兼容。
                    mapOf("thinking" to mapOf("type" to if (enabled) "enabled" else "disabled"))
                }
            }
        }
    }

    /** 设置页/工作台的一句话说明，明确当前会发出的字段。 */
    fun describe(
        effortId: String?,
        dialectId: String?,
        baseUrl: String,
        model: String,
    ): String {
        val effort = ReasoningEffort.byId(effortId)
        if (effort == ReasoningEffort.AUTO) {
            return "当前：默认 · 不发送思考参数（模型怎么默认就怎么来）"
        }
        val dialect = resolveDialect(dialectId, baseUrl)
        val fields = fields(effortId, dialectId, baseUrl, model)
        return "当前：${effort.label} · ${dialect.label} → ${renderFields(fields)}"
    }

    /** 把字段 Map 渲染成 {"reasoning_effort":"high"} 这样的预览文字。 */
    fun renderFields(fields: Map<String, Any>): String =
        fields.entries.joinToString(", ", "{", "}") { (key, value) ->
            val rendered = when (value) {
                is Map<*, *> -> value.entries.joinToString(", ", "{", "}") { (k, v) ->
                    "\"$k\":${renderValue(v)}"
                }
                else -> renderValue(value)
            }
            "\"$key\":$rendered"
        }

    private fun renderValue(value: Any?): String = when (value) {
        is String -> "\"$value\""
        is Boolean, is Number -> value.toString()
        else -> "\"$value\""
    }
}
