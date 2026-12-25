package com.cognara.app.engine

import com.cognara.app.data.Course
import com.cognara.app.data.CourseJson
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.SceneType

/** Playback Engine: pure state machine driving the classroom player. */
data class PlaybackState(
    val sceneIndex: Int = 0,
    val playing: Boolean = false,
    val finished: Boolean = false,
    val spotlightIndex: Int = -1,
)

object Playback {
    fun next(state: PlaybackState, sceneCount: Int): PlaybackState {
        if (sceneCount <= 0) return state.copy(playing = false, finished = true)
        return if (state.sceneIndex >= sceneCount - 1) {
            state.copy(playing = false, finished = true, spotlightIndex = -1)
        } else {
            state.copy(sceneIndex = state.sceneIndex + 1, finished = false, spotlightIndex = -1)
        }
    }

    fun prev(state: PlaybackState): PlaybackState =
        state.copy(
            sceneIndex = (state.sceneIndex - 1).coerceAtLeast(0),
            finished = false,
            spotlightIndex = -1,
        )

    fun jumpTo(state: PlaybackState, index: Int, sceneCount: Int): PlaybackState {
        if (sceneCount <= 0) return state
        return state.copy(
            sceneIndex = index.coerceIn(0, sceneCount - 1),
            finished = false,
            spotlightIndex = -1,
        )
    }

    fun togglePlay(state: PlaybackState): PlaybackState =
        if (state.finished) state.copy(sceneIndex = 0, finished = false, playing = true)
        else state.copy(playing = !state.playing)

    fun progress(state: PlaybackState, sceneCount: Int): Float =
        if (sceneCount <= 0) 0f else (state.sceneIndex + 1).toFloat() / sceneCount.toFloat()
}

/**
 * Action Engine vocabulary: what the teacher agent can do on stage.
 * 17 kinds (OpenMAIC has 21; the remaining 4 have no honest native
 * equivalent yet and are not faked). Bullet-targeting marks carry a
 * 0-based [bulletIndex], or -1 plus [text] when the model named the text.
 */
sealed class ClassroomAction {
    data class Speak(val text: String) : ClassroomAction()
    data class BoardText(val text: String) : ClassroomAction()
    data class BoardShape(val shape: String) : ClassroomAction()
    data class BoardChart(val values: List<Float>) : ClassroomAction()
    data class Spotlight(val bulletIndex: Int) : ClassroomAction()
    data class Laser(val xFraction: Float, val yFraction: Float) : ClassroomAction()
    data class Pause(val seconds: Float) : ClassroomAction()
    data class Ask(val question: String) : ClassroomAction()
    data class Highlight(val bulletIndex: Int, val text: String = "") : ClassroomAction()
    data class Underline(val bulletIndex: Int, val text: String = "") : ClassroomAction()
    data class CircleMark(val bulletIndex: Int, val text: String = "") : ClassroomAction()

    /** Arrow across the stage; fractions are 0..1 of the stage box. */
    data class Arrow(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val bulletIndex: Int = -1,
    ) : ClassroomAction()

    /** Table card; first row is the header. */
    data class Table(val rows: List<List<String>>) : ClassroomAction()

    /** Highlight one code line (0-based) in a CODE scene. */
    data class CodeHighlight(val lineIndex: Int) : ClassroomAction()
    data class QuizPrompt(val text: String) : ClassroomAction()
    data class DiscussionStart(val topic: String) : ClassroomAction()
    data class SummaryCard(val text: String) : ClassroomAction()
}

object ActionEngine {
    /** All 17 action kinds, in teaching order (for prompts and UI copy). */
    val kinds: List<String> = listOf(
        "speak", "board", "shape", "chart", "spotlight", "laser", "pause", "ask",
        "highlight", "underline", "circle", "arrow", "table", "code_highlight",
        "quiz_prompt", "discussion_start", "summary_card",
    )

    /** True for actions drawn on the whiteboard card. */
    fun isBoardAction(action: ClassroomAction): Boolean =
        action is ClassroomAction.BoardText ||
            action is ClassroomAction.BoardShape ||
            action is ClassroomAction.BoardChart ||
            action is ClassroomAction.Table

    /**
     * Parse one action line (17 kinds):
     * speak:文本 / board:文本 / shape:circle|rect|arrow|line|triangle /
     * chart:1,2,3 / spotlight:序号 / laser:0.5,0.4 / pause:秒 / ask:问题 /
     * highlight:序号或文本 / underline:序号或文本 / circle:序号或文本 /
     * arrow:0.2,0.3>0.8,0.6 或 arrow:序号 /
     * table:表头1|表头2;单元格|单元格 /
     * code_highlight:行号(从1数) / quiz_prompt:文本 /
     * discussion_start:话题 / summary_card:文本
     * Legacy text:文本 is board text; full-width colon and common aliases
     * (quiz/discussion/summary/codehighlight) are tolerated.
     * Null = not a valid action.
     */
    fun parseAction(line: String): ClassroomAction? {
        val trimmed = line.trim()
        val sep = trimmed.indexOfFirst { it == ':' || it == '：' }
        if (sep <= 0) return null
        val kind = trimmed.substring(0, sep).trim().lowercase().replace('-', '_')
        val rest = trimmed.substring(sep + 1).trim()
        if (rest.isEmpty()) return null
        return when (kind) {
            "speak" -> rest.takeIf { it.isNotEmpty() }?.let { ClassroomAction.Speak(it) }
            "board", "text" -> rest.takeIf { it.isNotEmpty() }?.let { ClassroomAction.BoardText(it) }
            "shape" -> rest.lowercase().takeIf {
                it in setOf("circle", "rect", "arrow", "line", "triangle")
            }?.let { ClassroomAction.BoardShape(it) }
            "chart" -> rest.split(",").mapNotNull { it.trim().toFloatOrNull() }
                .takeIf { it.isNotEmpty() }?.let { ClassroomAction.BoardChart(it) }
            "spotlight" -> rest.toIntOrNull()?.takeIf { it >= 0 }
                ?.let { ClassroomAction.Spotlight(it) }
            "laser" -> {
                val parts = rest.split(",").mapNotNull { it.trim().toFloatOrNull() }
                if (parts.size == 2) {
                    ClassroomAction.Laser(
                        parts[0].coerceIn(0f, 1f),
                        parts[1].coerceIn(0f, 1f),
                    )
                } else null
            }
            "pause" -> rest.toFloatOrNull()?.takeIf { it >= 0f }
                ?.let { ClassroomAction.Pause(it.coerceAtMost(30f)) }
            "ask" -> ClassroomAction.Ask(rest)
            "highlight" -> bulletMark(rest) { index, text ->
                ClassroomAction.Highlight(index, text)
            }
            "underline" -> bulletMark(rest) { index, text ->
                ClassroomAction.Underline(index, text)
            }
            "circle" -> bulletMark(rest) { index, text ->
                ClassroomAction.CircleMark(index, text)
            }
            "arrow" -> parseArrow(rest)
            "table" -> parseTable(rest)
            "code_highlight", "codehighlight", "code_line" ->
                rest.toIntOrNull()?.takeIf { it >= 1 }
                    ?.let { ClassroomAction.CodeHighlight(it - 1) }
            "quiz_prompt", "quizprompt", "quiz" -> ClassroomAction.QuizPrompt(rest)
            "discussion_start", "discussionstart", "discussion" ->
                ClassroomAction.DiscussionStart(rest)
            "summary_card", "summarycard", "summary" -> ClassroomAction.SummaryCard(rest)
            else -> null
        }
    }

    /** "2" targets bullet 2; "2:文本" both; anything else is matched by text. */
    private fun <T : ClassroomAction> bulletMark(
        rest: String,
        build: (Int, String) -> T,
    ): T? {
        val head = rest.substringBefore(':').substringBefore('：').trim()
        val index = head.toIntOrNull()
        return when {
            index != null && index >= 0 -> build(
                index,
                rest.drop(head.length).trimStart(':', '：', ' ').trim(),
            )
            rest.isNotBlank() -> build(-1, rest)
            else -> null
        }
    }

    /** arrow:0.2,0.3>0.8,0.6 across the stage, or arrow:序号 pointing at a bullet. */
    private fun parseArrow(rest: String): ClassroomAction.Arrow? {
        val index = rest.toIntOrNull()
        if (index != null) {
            if (index < 0) return null
            val y = (0.30f + index * 0.13f).coerceAtMost(0.88f)
            return ClassroomAction.Arrow(0.06f, y - 0.08f, 0.30f, y, bulletIndex = index)
        }
        val sides = rest.split(">", "->", "→")
        if (sides.size != 2) return null
        val from = sides[0].split(",").mapNotNull { it.trim().toFloatOrNull() }
        val to = sides[1].split(",").mapNotNull { it.trim().toFloatOrNull() }
        if (from.size != 2 || to.size != 2) return null
        return ClassroomAction.Arrow(
            from[0].coerceIn(0f, 1f), from[1].coerceIn(0f, 1f),
            to[0].coerceIn(0f, 1f), to[1].coerceIn(0f, 1f),
        )
    }

    /** table:表头1|表头2;行1|行1 — rows split on ; or newline, cells on |. */
    private fun parseTable(rest: String): ClassroomAction.Table? {
        val rows = rest.split(";", "；", "\n")
            .map { row -> row.split("|", "｜").map { it.trim() }.filter { it.isNotEmpty() } }
            .filter { it.isNotEmpty() }
            .take(8)
            .map { it.take(5) }
        return rows.takeIf { it.isNotEmpty() }?.let { ClassroomAction.Table(it) }
    }

    /**
     * Staged action sequence for a scene. Explicit [com.cognara.app.data.Scene.actions]
     * win; when absent (or entirely unparseable) the sequence is derived from
     * narration / whiteboard / bullets as before.
     */
    fun actionsFor(scene: com.cognara.app.data.Scene): List<ClassroomAction> {
        if (scene.actions.isNotEmpty()) {
            val parsed = scene.actions.mapNotNull { parseAction(it) }
            if (parsed.isNotEmpty()) return parsed
        }
        val actions = mutableListOf<ClassroomAction>()
        if (scene.narration.isNotBlank()) actions.add(ClassroomAction.Speak(scene.narration))
        scene.whiteboard.forEach { line ->
            when {
                line.startsWith("text:") -> actions.add(ClassroomAction.BoardText(line.removePrefix("text:").trim()))
                line.startsWith("shape:") -> actions.add(ClassroomAction.BoardShape(line.removePrefix("shape:").trim()))
                line.startsWith("chart:") -> {
                    val values = line.removePrefix("chart:").split(",")
                        .mapNotNull { it.trim().toFloatOrNull() }
                    if (values.isNotEmpty()) actions.add(ClassroomAction.BoardChart(values))
                }
            }
        }
        if (scene.bullets.isNotEmpty()) actions.add(ClassroomAction.Highlight(0))
        scene.bullets.indices.forEach { actions.add(ClassroomAction.Spotlight(it)) }
        return actions
    }
}

object QuizGrader {
    fun grade(question: QuizQuestion, selected: Set<Int>, fill: String): Boolean =
        when (question.kind.uppercase()) {
            "FILL" -> normalize(fill) == normalize(question.fillAnswer) && fill.isNotBlank()
            else -> selected.isNotEmpty() && selected == question.answer.toSet()
        }

    fun score(questions: List<QuizQuestion>, answers: Map<String, Pair<Set<Int>, String>>): Pair<Int, Int> {
        var correct = 0
        questions.forEach { q ->
            val a = answers[q.id]
            if (a != null && grade(q, a.first, a.second)) correct++
        }
        return correct to questions.size
    }

    private fun normalize(s: String): String =
        s.trim().lowercase().replace(" ", "").replace("。", "").replace("，", ",")
}

object Exporter {
    fun toJson(course: Course): String = CourseJson.encodeCourse(course)

    fun fromJson(text: String): Course? = CourseJson.decodeCourse(text)

    fun toMarkdown(course: Course): String {
        val sb = StringBuilder()
        sb.append("# ").append(course.title).append("\n\n")
        if (course.summary.isNotBlank()) sb.append(course.summary).append("\n\n")
        sb.append("> 由 COGNARA 生成 · 来源：").append(course.source).append("\n\n")
        course.scenes.forEachIndexed { index, scene ->
            sb.append("## ").append(index + 1).append(". ").append(scene.title)
                .append("（").append(scene.type.label).append("）\n\n")
            if (scene.body.isNotBlank()) sb.append(scene.body).append("\n\n")
            scene.bullets.forEach { sb.append("- ").append(it).append("\n") }
            if (scene.bullets.isNotEmpty()) sb.append("\n")
            if (scene.formula.isNotBlank()) sb.append("公式：`").append(scene.formula).append("`\n\n")
            if (scene.narration.isNotBlank()) sb.append("老师讲解：").append(scene.narration).append("\n\n")
            if (scene.type == SceneType.CODE && scene.code.isNotBlank()) {
                sb.append("```").append(scene.codeLanguage).append("\n")
                    .append(scene.code).append("\n```\n\n")
            }
            scene.questions.forEachIndexed { qi, q ->
                sb.append("**测验 ").append(qi + 1).append("：** ").append(q.prompt).append("\n")
                q.options.forEachIndexed { oi, opt ->
                    sb.append("- ").append(('A' + oi)).append(". ").append(opt).append("\n")
                }
                val answerText = if (q.kind.uppercase() == "FILL") q.fillAnswer
                else q.answer.joinToString(", ") { ('A' + it).toString() }
                sb.append("\n答案：").append(answerText)
                if (q.explanation.isNotBlank()) sb.append("。解析：").append(q.explanation)
                sb.append("\n\n")
            }
            scene.milestones.forEach { m ->
                sb.append("- [").append(if (m.done) "x" else " ").append("] **")
                    .append(m.title).append("**")
                if (m.detail.isNotBlank()) sb.append(" — ").append(m.detail)
                sb.append("\n")
            }
            if (scene.milestones.isNotEmpty()) sb.append("\n")
            if (scene.mindNodes.isNotEmpty()) {
                sb.append("思维导图节点：").append(scene.mindNodes.joinToString(" · ")).append("\n\n")
            }
            if (scene.gamePairs.isNotEmpty()) {
                sb.append("配对游戏：\n")
                scene.gamePairs.forEach { sb.append("- ").append(it).append("\n") }
                sb.append("\n")
            }
            if (scene.type == SceneType.PBL) {
                val stages = listOf("讨论", "计划", "动手", "复盘")
                sb.append("项目阶段：").append(stages.getOrElse(scene.pblStage) { "讨论" }).append("\n\n")
            }
        }
        return sb.toString()
    }
}
