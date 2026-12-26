package com.cognara.app.data

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

/* ---------------- 本地多档案（可 WebDAV 同步） ---------------- */

/** Legacy rows (pre-v3) and blank ids belong to this profile. */
const val DEFAULT_PROFILE_ID: String = "default"
const val DEFAULT_PROFILE_NAME: String = "默认档案"

/**
 * One local learner profile on this device. Courses, attempts and
 * knowledge docs carry [LearnerProfile.id] and are filtered by it;
 * profiles never leave the device except through an explicit
 * backup / share-code export the user triggers.
 */
data class LearnerProfile(
    val id: String = newId(),
    val name: String = DEFAULT_PROFILE_NAME,
    /** Deterministic seed for the avatar colour block. */
    val colorSeed: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** Last rename/edit time; WebDAV sync conflict resolution uses it. */
    val updatedAt: Long = createdAt,
)

/** Pure profile rules, unit-tested in CognaraV4ProfileTest. */
object ProfileLogic {
    /** Blank / legacy ids mean the default profile, never "no profile". */
    fun normalizeId(raw: String?): String =
        raw?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_PROFILE_ID

    fun belongsTo(itemProfileId: String?, activeProfileId: String?): Boolean =
        normalizeId(itemProfileId) == normalizeId(activeProfileId)

    fun <T> filterByProfile(
        items: List<T>,
        activeProfileId: String?,
        profileIdOf: (T) -> String?,
    ): List<T> = items.filter { belongsTo(profileIdOf(it), activeProfileId) }

    /** Trim, collapse whitespace, cap length; blank stays blank (invalid). */
    fun normalizeName(raw: String): String =
        raw.trim().replace(Regex("\\s+"), " ").take(16)

    fun isNameTaken(profiles: List<LearnerProfile>, name: String, exceptId: String? = null): Boolean {
        val target = normalizeName(name)
        if (target.isEmpty()) return false
        return profiles.any { it.id != exceptId && normalizeName(it.name).equals(target, ignoreCase = true) }
    }

    /** The last remaining profile can never be deleted. */
    fun canDelete(profiles: List<LearnerProfile>, id: String): Boolean =
        profiles.size > 1 && profiles.any { it.id == id }

    /** Profile to activate after deleting [deletedId] (oldest survivor). */
    fun fallbackAfterDelete(profiles: List<LearnerProfile>, deletedId: String): LearnerProfile? =
        profiles.filter { it.id != deletedId }.minByOrNull { it.createdAt }

    /** Stable avatar colour seed from the nickname. */
    fun colorSeedFor(name: String): Int {
        var hash = 0
        for (c in normalizeName(name).ifBlank { DEFAULT_PROFILE_NAME }) {
            hash = hash * 31 + c.code
        }
        return (hash and 0x7fffffff) % 100000
    }
}

/** A whole-profile backup payload (see CourseJson profile backup codec). */
data class ProfileBackup(
    val profileName: String = DEFAULT_PROFILE_NAME,
    val colorSeed: Int = 0,
    val courses: List<Course> = emptyList(),
    val attempts: List<AttemptRecord> = emptyList(),
    val docs: List<KnowledgeDoc> = emptyList(),
)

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
        "wave", "circuit", "energy", "dsl",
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
    /** Owning local profile; legacy courses belong to [DEFAULT_PROFILE_ID]. */
    val profileId: String = DEFAULT_PROFILE_ID,
    /** Knowledge docs this course was built from (classroom ZIP scope). */
    val materialDocIds: List<String> = emptyList(),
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
    val profileId: String = DEFAULT_PROFILE_ID,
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
    /** Theme preset id (see ThemePresets in ui/Theme.kt); unknown ids fall back to COGNARA. */
    val themePresetId: String = "COGNARA",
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
    /** Currently active local profile (see [LearnerProfile]). */
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    /** TTS voice preset id (see [TtsVoicePresets]); CUSTOM = manual sliders. */
    val ttsVoicePreset: String = TtsVoicePresets.CUSTOM_ID,
    /** Whisper-compatible transcription model name (audio file transcription). */
    val transcribeModel: String = "whisper-1",
)

/** One TTS voice preset: a pitch/rate combination applied via settings. */
data class TtsVoicePreset(
    val id: String,
    val label: String,
    val rate: Float,
    val pitch: Float,
    val description: String,
)

object TtsVoicePresets {
    const val CUSTOM_ID: String = "CUSTOM"

    val all: List<TtsVoicePreset> = listOf(
        TtsVoicePreset("TEACHER_CALM", "老师沉稳", 0.95f, 0.88f, "语速稍慢、音高偏低，适合正式讲解"),
        TtsVoicePreset("TEACHER_CLEAR", "老师清亮", 1.0f, 1.12f, "音高明亮，适合低年级与重点强调"),
        TtsVoicePreset("CLASSMATE_LIVELY", "同学活泼", 1.08f, 1.28f, "语速轻快、音高活泼，像同桌在讨论"),
        TtsVoicePreset("STORYTELLER", "温和讲述", 0.9f, 0.96f, "放慢讲述，适合故事与材料精读"),
    )

    /** Null for CUSTOM / unknown ids: manual rate+pitch sliders apply. */
    fun byId(id: String?): TtsVoicePreset? = all.firstOrNull { it.id == id }
}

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
    val profileId: String = DEFAULT_PROFILE_ID,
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

/* ---------------- Agent 工作台：上下文估算 / 压缩 / @引用 ---------------- */

/**
 * Pure helpers for the workbench conversation context. Token counts are
 * rough estimates (CJK ~1 token/char, other text ~4 chars/token), only
 * used to warn before the prompt gets unwieldy.
 */
object WorkbenchContext {
    // Compiled once: referencedDocs runs per keystroke in the workbench.
    private val MentionRegex = Regex("@《([^》]+)》")
    /** Estimated-token threshold above which compression is suggested. */
    const val COMPRESSION_THRESHOLD_TOKENS: Int = 6000

    /** Messages kept verbatim at the tail when compressing. */
    const val KEEP_RECENT_MESSAGES: Int = 4

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (c in text) {
            if (c.code in 0x4E00..0x9FFF || c.code in 0x3400..0x4DBF ||
                c.code in 0x3040..0x30FF || c.code in 0xAC00..0xD7AF
            ) {
                cjk++
            } else if (!c.isWhitespace()) {
                other++
            }
        }
        return cjk + (other + 3) / 4
    }

    fun estimateTokens(messages: List<WorkbenchMessage>, material: String = ""): Int =
        messages.sumOf { estimateTokens(it.content) } + estimateTokens(material)

    fun needsCompression(estimatedTokens: Int): Boolean =
        estimatedTokens > COMPRESSION_THRESHOLD_TOKENS

    /**
     * Local extractive compression (honestly not a model summary): older
     * turns collapse into one summary message, the most recent
     * [KEEP_RECENT_MESSAGES] stay verbatim. No-op when already short.
     */
    fun compress(messages: List<WorkbenchMessage>): List<WorkbenchMessage> {
        if (messages.size <= KEEP_RECENT_MESSAGES + 1) return messages
        val older = messages.dropLast(KEEP_RECENT_MESSAGES)
        val recent = messages.takeLast(KEEP_RECENT_MESSAGES)
        val lines = older.map { msg ->
            val who = if (msg.role.equals("user", ignoreCase = true)) "我" else "规划智能体"
            val firstLine = msg.content.lineSequence().firstOrNull { it.isNotBlank() }
                ?.trim().orEmpty()
            "$who：${firstLine.take(60)}"
        }
        var summary = "【本地摘要压缩，未使用模型】此前 ${older.size} 条对话要点：\n" +
            lines.joinToString("\n")
        if (summary.length > 900) summary = summary.take(900) + "…"
        return listOf(
            WorkbenchMessage(role = "assistant", content = summary, at = older.last().at),
        ) + recent
    }

    /**
     * The in-progress @mention query at the end of [input] ("" right after
     * typing @), or null when the input does not end with a mention.
     * A mention ends at whitespace or the closing 》 of an inserted one.
     */
    fun mentionQuery(input: String): String? {
        val at = input.lastIndexOf('@')
        if (at < 0) return null
        val tail = input.substring(at + 1)
        if (tail.any { it.isWhitespace() || it == '》' }) return null
        if (tail.length > 24) return null
        return tail.removePrefix("《")
    }

    /** Replace the trailing @query with a finished @《标题》 mention. */
    fun insertMention(input: String, title: String): String {
        val at = input.lastIndexOf('@')
        val head = if (at >= 0) input.substring(0, at) else input
        val separator = if (head.isEmpty() || head.endsWith(" ") || head.endsWith("\n")) "" else " "
        return head + separator + "@《" + title.trim() + "》 "
    }

    /** Docs referenced by @《标题》 in [input] plus explicitly picked ids. */
    fun referencedDocs(
        input: String,
        docs: List<KnowledgeDoc>,
        pickedIds: Set<String> = emptySet(),
    ): List<KnowledgeDoc> {
        val mentionedTitles = MentionRegex.findAll(input)
            .map { it.groupValues[1].trim() }.toSet()
        return docs.filter { it.id in pickedIds || it.title.trim() in mentionedTitles }
    }

    /** Material block for referenced docs, capped so prompts stay bounded. */
    fun referencedMaterial(docs: List<KnowledgeDoc>, maxChars: Int = 6000): String {
        if (docs.isEmpty()) return ""
        val builder = StringBuilder()
        for (doc in docs) {
            val block = "【引用资料：${doc.title}】\n" + doc.content.take(3000)
            if (builder.length + block.length > maxChars && builder.isNotEmpty()) break
            if (builder.isNotEmpty()) builder.append("\n\n")
            builder.append(block.take(maxChars - builder.length))
        }
        return builder.toString()
    }
}

/* ---------------- 生成步骤 checklist（纯状态机） ---------------- */

enum class GenStepState { PENDING, ACTIVE, DONE, FAILED }

data class GenerationStep(
    val label: String,
    val state: GenStepState = GenStepState.PENDING,
)

/** 规划 → 大纲 → 逐场景生成 → 完成，driven by the ViewModel. */
object GenerationChecklist {
    const val STEP_PLAN: Int = 0
    const val STEP_OUTLINE: Int = 1
    const val STEP_SCENES: Int = 2
    const val STEP_DONE: Int = 3

    fun initial(): List<GenerationStep> = listOf(
        GenerationStep("规划"),
        GenerationStep("大纲"),
        GenerationStep("逐场景生成"),
        GenerationStep("完成（校验并保存）"),
    )

    /** Steps before [index] done, [index] active, the rest pending. */
    fun activate(index: Int): List<GenerationStep> = initial().mapIndexed { i, step ->
        step.copy(
            state = when {
                i < index -> GenStepState.DONE
                i == index -> GenStepState.ACTIVE
                else -> GenStepState.PENDING
            },
        )
    }

    /** Outline ready; scene generation has not started yet. */
    fun outlineDone(): List<GenerationStep> = initial().mapIndexed { i, step ->
        step.copy(
            state = if (i <= STEP_OUTLINE) GenStepState.DONE else GenStepState.PENDING,
        )
    }

    fun complete(): List<GenerationStep> =
        initial().map { it.copy(state = GenStepState.DONE) }

    /** The currently active step (or [index]) failed; earlier stay done. */
    fun fail(steps: List<GenerationStep>, index: Int? = null): List<GenerationStep> {
        val target = index ?: steps.indexOfFirst { it.state == GenStepState.ACTIVE }
        if (target < 0) return steps
        return steps.mapIndexed { i, step ->
            if (i == target) step.copy(state = GenStepState.FAILED) else step
        }
    }
}
