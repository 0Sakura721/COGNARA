package com.cognara.app.data

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class SceneType(val label: String) {
    SLIDE("幻灯片"),
    QUIZ("测验"),
    SIM("交互仿真"),
    PBL("项目制学习"),
    MINDMAP("思维导图"),
    CODE("代码讲解");

    companion object {
        fun fromName(name: String): SceneType =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: SLIDE
    }
}

/** kind: SINGLE / MULTI / JUDGE / FILL */
data class QuizQuestion(
    val id: String = newId(),
    val kind: String = "SINGLE",
    val prompt: String = "",
    val options: List<String> = emptyList(),
    val answer: List<Int> = emptyList(),
    val fillAnswer: String = "",
    val explanation: String = "",
)

data class Milestone(
    val id: String = newId(),
    val title: String = "",
    val detail: String = "",
    val done: Boolean = false,
)

data class Scene(
    val id: String = newId(),
    val type: SceneType = SceneType.SLIDE,
    val title: String = "",
    val body: String = "",
    val bullets: List<String> = emptyList(),
    val formula: String = "",
    val narration: String = "",
    val questions: List<QuizQuestion> = emptyList(),
    val milestones: List<Milestone> = emptyList(),
    /** function / projectile / probability / pendulum */
    val simKind: String = "",
    val code: String = "",
    val codeLanguage: String = "kotlin",
    val mindNodes: List<String> = emptyList(),
    /** Whiteboard action lines: text:… / shape:circle|rect|arrow / chart:1,2,3 */
    val whiteboard: List<String> = emptyList(),
)

data class Course(
    val id: String = newId(),
    val title: String = "",
    val topic: String = "",
    val summary: String = "",
    val scenes: List<Scene> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    /** 示例课 / 模型生成 / 本地模板 / 导入 */
    val source: String = "本地模板",
    val progressScene: Int = 0,
    val mastery: Int = 0,
)

data class OutlineItem(
    val id: String = newId(),
    val type: SceneType = SceneType.SLIDE,
    val title: String = "",
    val goal: String = "",
)

data class CourseOutline(
    val title: String = "",
    val summary: String = "",
    val items: List<OutlineItem> = emptyList(),
)

data class AttemptRecord(
    val id: String = newId(),
    val courseId: String = "",
    val courseTitle: String = "",
    val sceneTitle: String = "",
    val correct: Int = 0,
    val total: Int = 0,
    val at: Long = System.currentTimeMillis(),
)

data class ProviderPreset(
    val id: String,
    val name: String,
    val baseUrl: String,
    val defaultModel: String,
    val hint: String,
)

object Providers {
    val all: List<ProviderPreset> = listOf(
        ProviderPreset("deepseek", "DeepSeek（首推）", "https://api.deepseek.com", "deepseek-chat", "国内直连，中文课堂生成效果好"),
        ProviderPreset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", "官方接口"),
        ProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "deepseek/deepseek-chat", "一个 Key 用多家模型"),
        ProviderPreset("moonshot", "Moonshot / Kimi", "https://api.moonshot.cn/v1", "moonshot-v1-8k", "长材料友好"),
        ProviderPreset("qwen", "通义千问 Qwen", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", "阿里云百炼兼容接口"),
        ProviderPreset("glm", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash", "智谱开放平台"),
        ProviderPreset("custom", "自定义（OpenAI 兼容）", "", "", "填任意兼容 /chat/completions 的地址"),
    )

    fun byId(id: String): ProviderPreset = all.firstOrNull { it.id == id } ?: all.first()
}

data class AppSettings(
    val themeMode: String = "SYSTEM", // SYSTEM / LIGHT / DARK
    val providerId: String = "deepseek",
    val baseUrl: String = "https://api.deepseek.com",
    val model: String = "deepseek-chat",
    val ttsEnabled: Boolean = true,
    val ttsRate: Float = 1.0f,
    val classmatesEnabled: Boolean = true,
    val autoPlay: Boolean = false,
    val spotlightEnabled: Boolean = true,
    val laserEnabled: Boolean = true,
    val teacherName: String = "林老师",
)
