package com.cognara.app.data

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

enum class SceneType(val label: String) {
    SLIDE("幻灯片"),
    QUIZ("测验"),
    SIM("交互仿真"),
    PBL("项目制学习"),
    MINDMAP("思维导图"),
    CODE("代码讲解"),
    GAME("互动游戏");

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
    /**
     * function / projectile / probability / pendulum / wave / circuit /
     * energy / cube3d / molecule3d / terrain3d (Canvas software 3D).
     */
    val simKind: String = "",
    val code: String = "",
    val codeLanguage: String = "kotlin",
    val mindNodes: List<String> = emptyList(),
    /** Whiteboard action lines: text:… / shape:circle|rect|arrow / chart:1,2,3 */
    val whiteboard: List<String> = emptyList(),
    /**
     * Staged classroom action lines, one per line (17 kinds):
     * speak:文本 / board:文本 / shape:circle|rect|arrow|line|triangle /
     * chart:1,2,3 / spotlight:序号 / laser:0.5,0.4 / pause:秒 / ask:问题 /
     * highlight:序号 / underline:序号 / circle:序号 /
     * arrow:0.2,0.3>0.8,0.6 / table:表头|表头;单元格|单元格 /
     * code_highlight:行号 / quiz_prompt:文本 / discussion_start:话题 /
     * summary_card:文本
     */
    val actions: List<String> = emptyList(),
    /** GAME scene matching pairs, each "左=右". */
    val gamePairs: List<String> = emptyList(),
    /** PBL stage: 0 讨论 / 1 计划 / 2 动手 / 3 复盘. */
    val pblStage: Int = 0,
)

/** Simulation template ids the renderer understands (SIM scene simKind). */
object SimKinds {
    val all: List<String> = listOf(
        "function", "projectile", "probability", "pendulum",
        "wave", "circuit", "energy",
        "cube3d", "molecule3d", "terrain3d",
    )
    val threeDimensional: List<String> = listOf("cube3d", "molecule3d", "terrain3d")

    /** Normalize model/legacy spellings; unknown kinds fall back to function. */
    fun normalize(raw: String): String = when (raw.trim().lowercase().replace("-", "").replace("_", "")) {
        "cube", "cube3d", "geometry3d", "solid3d" -> "cube3d"
        "molecule", "molecule3d", "chemistry3d" -> "molecule3d"
        "terrain", "terrain3d", "landform3d" -> "terrain3d"
        "gravity" -> "energy"
        in all -> raw.trim().lowercase()
        else -> if (raw.isBlank()) "" else "function"
    }

    fun is3D(raw: String): Boolean = normalize(raw) in threeDimensional
}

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
    /** Deterministic seed for the generated cover art. */
    val coverSeed: Int = 0,
    /** Accumulated study time in seconds. */
    val studySeconds: Long = 0,
    val completed: Boolean = false,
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
        ProviderPreset("minimax", "MiniMax", "https://api.minimax.chat/v1", "MiniMax-Text-01", "MiniMax 开放平台兼容接口；模型名以平台为准，可改"),
        ProviderPreset("doubao", "豆包 / 火山方舟", "https://ark.cn-beijing.volces.com/api/v3", "doubao-1-5-pro-32k-250115", "火山方舟兼容接口；模型名通常填推理接入点 ID，以控制台为准，可改"),
        ProviderPreset("siliconflow", "SiliconFlow 硅基流动", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3", "一个 Key 用多家开源模型"),
        ProviderPreset("ollama", "Ollama（本机）", "http://127.0.0.1:11434/v1", "llama3.1", "本机或局域网 Ollama；Key 可填任意非空字符串，地址/模型可改"),
        ProviderPreset("xai", "xAI / Grok", "https://api.x.ai/v1", "grok-3-mini", "xAI 官方兼容接口；模型名以平台为准，可改"),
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
    /** Per-step model routing; empty = use [model]. */
    val outlineModel: String = "",
    val sceneModel: String = "",
    val discussionModel: String = "",
    val subtitleEnabled: Boolean = true,
    val playbackSpeed: Float = 1f,
    val ttsPitch: Float = 1f,
    val immersive: Boolean = false,
)

/** A document in the knowledge base (imported material / notes). */
data class KnowledgeDoc(
    val id: String = newId(),
    val title: String = "",
    val folder: String = "",
    val content: String = "",
    /** Origin label: file name, URL, or 手动添加. */
    val source: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** One message in the course-planning workbench conversation. role: user / assistant */
data class WorkbenchMessage(
    val id: String = newId(),
    val role: String = "user",
    val content: String = "",
    val at: Long = System.currentTimeMillis(),
)

/** A quiz attempt that was not fully correct, derived from [AttemptRecord]. */
data class WrongItem(
    val courseTitle: String = "",
    val sceneTitle: String = "",
    val correct: Int = 0,
    val total: Int = 0,
    val at: Long = 0L,
)
