package com.cognara.app.agent

import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType

/** What a workbench edit instruction asks for. */
enum class WorkbenchEditKind {
    SIMPLIFY, DETAIL, EXAMPLE, HARDER,
    CONVERT_QUIZ, CONVERT_SIM3D, ADD_SCENE_AFTER,
    DELETE, MOVE_UP, MOVE_DOWN, REWRITE,
}

/**
 * One parsed workbench edit command against an existing course.
 * [sceneIndex] is 0-based, or -1 for "the scene being viewed / last one".
 */
data class WorkbenchEditCommand(
    val kind: WorkbenchEditKind,
    val sceneIndex: Int,
    val instruction: String,
    val simKind: String = "",
    val label: String,
)

/**
 * Parses conversational edit instructions like「把第 3 页改简单点」
 * 「第二场景加个例子」「把最后一页换成测验」「在第 2 页后面加一页总结」.
 * Pure functions so parsing and local structural edits are unit-testable.
 * Returns null for planning chat that is not an edit of an existing course.
 */
object WorkbenchCommands {

    private val chineseDigits = mapOf(
        '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10,
    )

    /** 0-based scene index named in [text], -1 when none / "这一页". */
    fun sceneIndexIn(text: String, sceneCount: Int): Int {
        if (sceneCount <= 0) return -1
        if (text.contains("最后一") || text.contains("末页") || text.contains("最后场景")) {
            return sceneCount - 1
        }
        if (text.contains("第一页") || text.contains("首页") || text.contains("开头")) return 0
        val arabic = Regex("""第\s*(\d{1,2})\s*(页|场景|节|张|个)""").find(text)
        if (arabic != null) {
            val n = arabic.groupValues[1].toIntOrNull() ?: return -1
            return (n - 1).coerceIn(0, sceneCount - 1)
        }
        val chinese = Regex("""第\s*([一二两三四五六七八九十]{1,3})\s*(页|场景|节|张|个)""").find(text)
        if (chinese != null) {
            val n = chineseNumber(chinese.groupValues[1]) ?: return -1
            return (n - 1).coerceIn(0, sceneCount - 1)
        }
        return -1
    }

    private fun chineseNumber(text: String): Int? {
        if (text.length == 1) return chineseDigits[text[0]]
        if (text.startsWith("十")) {
            val rest = if (text.length > 1) chineseDigits[text[1]] ?: return null else 0
            return 10 + rest
        }
        if (text.endsWith("十") && text.length == 2) {
            return (chineseDigits[text[0]] ?: return null) * 10
        }
        return null
    }

    private fun simKindIn(text: String): String = when {
        text.contains("分子") || text.contains("化学") || text.contains("原子") -> "molecule3d"
        text.contains("地形") || text.contains("地理") || text.contains("山地") ||
            text.contains("等高") -> "terrain3d"
        else -> "cube3d"
    }

    /**
     * Parse [text] as an edit of a course with [sceneCount] scenes.
     * An edit verb is required, so ordinary planning chat returns null.
     */
    fun parse(text: String, sceneCount: Int): WorkbenchEditCommand? {
        val clean = text.trim()
        if (clean.isEmpty() || sceneCount <= 0) return null
        val index = sceneIndexIn(clean, sceneCount)
        val targetsScene = index >= 0 || clean.contains("这一页") ||
            clean.contains("这页") || clean.contains("当前场景") || clean.contains("这个场景")

        fun command(kind: WorkbenchEditKind, label: String, simKind: String = "") =
            WorkbenchEditCommand(kind, index, clean, simKind, label)

        // Negated / questioning delete talk is not a delete order:
        // 「不要删掉第3页」「别删除这一页」「为什么不执行删除」must not
        // destroy a scene. Checked before the DELETE branch below.
        val negatedDelete = listOf(
            "不要删", "别删", "不能删", "不许删", "禁止删", "不要删除", "别删除",
            "不能删除", "不要去掉", "别去掉", "不能去掉", "为什么不", "为何不",
            "怎么不", "是不是不能删", "可以不删", "不用删", "无需删",
        ).any { clean.contains(it) }

        return when {
            (clean.contains("换成测验") || clean.contains("改成测验") ||
                clean.contains("变成测验") || clean.contains("换成题目")) && targetsScene ->
                command(WorkbenchEditKind.CONVERT_QUIZ, "换成测验场景")
            (clean.contains("3d") || clean.contains("3D") || clean.contains("三维") ||
                clean.contains("立体")) &&
                (clean.contains("换") || clean.contains("改") || clean.contains("加")) &&
                targetsScene ->
                command(WorkbenchEditKind.CONVERT_SIM3D, "换成 3D 仿真", simKindIn(clean))
            (clean.contains("后面加") || clean.contains("之后加") ||
                clean.contains("加一页") || clean.contains("新增一页") ||
                clean.contains("插入一页")) && targetsScene ->
                command(WorkbenchEditKind.ADD_SCENE_AFTER, "在后面新增一页")
            !negatedDelete &&
                (clean.contains("删掉") || clean.contains("删除") || clean.contains("去掉")) &&
                targetsScene ->
                command(WorkbenchEditKind.DELETE, "删除场景")
            clean.contains("上移") && targetsScene ->
                command(WorkbenchEditKind.MOVE_UP, "上移场景")
            clean.contains("下移") && targetsScene ->
                command(WorkbenchEditKind.MOVE_DOWN, "下移场景")
            (clean.contains("加例子") || clean.contains("加个例子") ||
                clean.contains("举个例子") || clean.contains("多举例") ||
                clean.contains("生活例子")) && targetsScene ->
                command(WorkbenchEditKind.EXAMPLE, "加生活例子")
            (clean.contains("简单点") || clean.contains("改简单") ||
                clean.contains("通俗") || clean.contains("易懂") ||
                clean.contains("精简") || clean.contains("简短")) && targetsScene ->
                command(WorkbenchEditKind.SIMPLIFY, "改简单点")
            (clean.contains("难一点") || clean.contains("加难") ||
                clean.contains("挑战")) && targetsScene ->
                command(WorkbenchEditKind.HARDER, "加难一点")
            (clean.contains("详细") || clean.contains("展开讲") ||
                clean.contains("多讲点") || clean.contains("补充")) && targetsScene ->
                command(WorkbenchEditKind.DETAIL, "讲详细点")
            targetsScene && (clean.contains("改") || clean.contains("重写") ||
                clean.contains("换")) ->
                command(WorkbenchEditKind.REWRITE, "按指令改写")
            else -> null
        }
    }

    /** Instruction handed to the model / local rewrite for rewrite-like kinds. */
    fun rewriteInstruction(command: WorkbenchEditCommand): String = when (command.kind) {
        WorkbenchEditKind.SIMPLIFY -> "改简单点：用更通俗的话讲，删掉枝节，保留核心结论。原指令：${command.instruction}"
        WorkbenchEditKind.DETAIL -> "讲详细点：展开原因和步骤，补上关键细节。原指令：${command.instruction}"
        WorkbenchEditKind.EXAMPLE -> "加例子：补一个贴近生活的具体例子，并说明它对应哪个概念。原指令：${command.instruction}"
        WorkbenchEditKind.HARDER -> "加难一点：补一道挑战思考或反例讨论。原指令：${command.instruction}"
        else -> command.instruction
    }

    /**
     * Local structural conversion to a quiz scene: questions are built from
     * the scene's own bullets (honest template, labelled in the UI log).
     */
    fun convertToQuiz(scene: Scene): Scene {
        val points = scene.bullets.ifEmpty { listOf(scene.body.take(40)) }
            .filter { it.isNotBlank() }.ifEmpty { listOf(scene.title) }
        val questions = points.take(3).mapIndexed { i, point ->
            QuizQuestion(
                kind = "SINGLE",
                prompt = "关于「${scene.title}」，下列说法正确的是？",
                options = listOf(
                    point,
                    "与「${scene.title}」无关的说法",
                    "把结论完全反过来说",
                    "只记住标题就够了",
                ).shuffledWithSeed(scene.id.hashCode() + i),
                answer = listOf(
                    listOf(
                        point,
                        "与「${scene.title}」无关的说法",
                        "把结论完全反过来说",
                        "只记住标题就够了",
                    ).shuffledWithSeed(scene.id.hashCode() + i).indexOf(point),
                ),
                explanation = "要点回顾：$point",
            )
        }
        return scene.copy(
            type = SceneType.QUIZ,
            body = "先独立作答，再看解析。（由工作台把「${scene.title}」的要点本地转成测验；接入模型后可再让老师按主题出题。）",
            narration = "来做个小测验，检验一下「${scene.title}」有没有真正理解。",
            questions = questions,
            actions = listOf(
                "speak:来做个小测验，检验一下有没有真正理解。",
                "quiz_prompt:先独立想一想，再作答",
                "pause:2",
            ),
        )
    }

    /** Local structural conversion to a 3D simulation scene. */
    fun convertToSim3D(scene: Scene, simKind: String): Scene {
        val kind = simKind.ifBlank { "cube3d" }
        val (title, hint) = when (kind) {
            "molecule3d" -> "3D 分子结构" to "拖动旋转分子，双指或滑杆缩放，观察球棍模型的空间排布。"
            "terrain3d" -> "3D 地形" to "拖动旋转地形网格，观察高低起伏与坡面朝向。"
            else -> "3D 几何体" to "拖动旋转几何体，观察每个面的朝向与明暗变化。"
        }
        return scene.copy(
            type = SceneType.SIM,
            title = if (scene.title.contains("3D")) scene.title else "${scene.title} · $title",
            body = hint + "（由工作台本地转换，原要点保留在下方。）",
            simKind = kind,
            narration = "我们把「${scene.title}」放到三维空间里看。先拖动旋转一圈，再说说你观察到了什么。",
            actions = listOf(
                "speak:我们把这一页放到三维空间里看，拖动旋转一圈。",
                "highlight:0",
                "ask:转到背面时，你看到了什么？",
            ),
        )
    }

    /** A new scene to insert after the target, shaped by the instruction. */
    fun buildInsertedScene(after: Scene, instruction: String): Scene = when {
        instruction.contains("测验") || instruction.contains("题目") ->
            convertToQuiz(
                after.copy(
                    id = com.cognara.app.data.newId(),
                    title = "${after.title} · 随堂测验",
                ),
            )
        instruction.contains("例子") || instruction.contains("举例") -> Scene(
            type = SceneType.SLIDE,
            title = "${after.title} · 生活例子",
            body = "把「${after.title}」放到日常情境里：先想一个你见过的例子，再对照上一页的要点逐条验证。",
            bullets = listOf(
                "例子里出现了哪个核心概念？",
                "如果条件变了，结果会怎样？",
                "这个例子有没有反例？",
            ),
            narration = "举个生活中的例子，把刚才的概念落到实处。",
            actions = listOf(
                "speak:举个生活中的例子，把概念落到实处。",
                "highlight:0",
                "discussion_start:你还能想到别的例子吗？",
            ),
        )
        instruction.contains("总结") -> Scene(
            type = SceneType.SLIDE,
            title = "小结：${after.title}",
            body = after.bullets.joinToString("；").ifBlank { after.body.take(120) },
            bullets = after.bullets.take(3),
            narration = "我们小结一下这一部分，抓住最关键的几点。",
            actions = listOf(
                "speak:我们小结一下这一部分。",
                "summary_card:${after.bullets.firstOrNull() ?: after.title}",
            ),
        )
        else -> Scene(
            type = SceneType.SLIDE,
            title = "${after.title} · 补充",
            body = "（工作台新增页）按指令「$instruction」补充内容，可在场景编辑里继续完善。",
            bullets = listOf("补充要点一", "补充要点二"),
            narration = "这一页是补充内容，我们把刚才没讲透的地方补上。",
            actions = listOf("speak:这一页是补充内容。", "highlight:0"),
        )
    }

    /** Deterministic shuffle so converted quizzes are stable across saves. */
    private fun List<String>.shuffledWithSeed(seed: Int): List<String> {
        val random = kotlin.random.Random(seed)
        return shuffled(random)
    }
}
