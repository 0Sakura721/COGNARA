package com.cognara.app.agent

import com.cognara.app.data.Course
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.Milestone
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.data.SimKinds
import com.cognara.app.engine.ActionEngine
import com.cognara.app.engine.SimDsl
import com.cognara.app.engine.SimDslResult
import kotlin.random.Random

/**
 * 生成后质量修复层：模型输出先过这里再进课堂。
 *
 * 提示词再好，模型也会漏字段、把答案全放 A、写越界的动作序号、
 * 给出跑不起来的仿真 DSL。与其把这些毛病原样呈现给学生，
 * 不如用确定性规则兜底：对齐大纲、补齐讲解稿与动作编排、
 * 修题目结构、降级坏仿真。所有修复都是结构性的，
 * 不冒充模型写了它没写的内容（补位场景来自本地模板并保留其标注风格）。
 */
object SceneQuality {

    // ---------------------------------------------------------------- 大纲

    /**
     * 修模型大纲：去重、补齐必需场景类型、保证导入在首总结在尾、
     * goal 不为空。用户手改过的大纲不走这里（只修模型刚产出的）。
     */
    fun repairOutline(outline: CourseOutline, topic: String): CourseOutline {
        val fallback = LocalCourse.outline(topic.ifBlank { outline.title }, "")
        val items = outline.items
            .map { item ->
                item.copy(
                    title = item.title.trim().take(28).ifBlank { defaultTitle(item.type) },
                    goal = item.goal.trim().ifBlank { defaultGoal(item.type) },
                )
            }
            .distinctBy { it.type to it.title }
            .toMutableList()
        if (items.isEmpty()) return fallback

        // 必需类型缺失时，从本地模板借对应场景插入教学顺序上合理的位置。
        val required = listOf(
            SceneType.MINDMAP, SceneType.SIM, SceneType.GAME,
            SceneType.QUIZ, SceneType.PBL,
        )
        for (type in required) {
            if (items.none { it.type == type }) {
                val donor = fallback.items.first { it.type == type }
                items.add(insertPositionFor(type, items), donor)
            }
        }
        // 首尾必须是幻灯片：导入与总结。
        if (items.first().type != SceneType.SLIDE) {
            items.add(0, fallback.items.first())
        }
        if (items.last().type != SceneType.SLIDE) {
            items.add(fallback.items.last())
        }
        // 太长时优先删中段多余的幻灯片，保住互动场景。
        while (items.size > 12) {
            val idx = items.indices.firstOrNull { i ->
                i in 1 until items.lastIndex && items[i].type == SceneType.SLIDE &&
                    items.count { it.type == SceneType.SLIDE } > 3
            } ?: break
            items.removeAt(idx)
        }
        return outline.copy(
            title = outline.title.trim().ifBlank { fallback.title },
            summary = outline.summary.trim().ifBlank { fallback.summary },
            items = items,
        )
    }

    private fun insertPositionFor(type: SceneType, items: List<OutlineItem>): Int {
        // 总结页之前、且尽量贴合梯度：导图靠前，项目靠后。
        val beforeSummary = (items.size - 1).coerceAtLeast(1)
        return when (type) {
            SceneType.MINDMAP -> minOf(2, beforeSummary)
            SceneType.SIM -> minOf(3, beforeSummary)
            SceneType.GAME -> minOf(4, beforeSummary)
            SceneType.QUIZ -> beforeSummary
            SceneType.PBL -> beforeSummary
            else -> beforeSummary
        }.coerceIn(1, items.size)
    }

    private fun defaultTitle(type: SceneType): String = when (type) {
        SceneType.SLIDE -> "概念讲解"
        SceneType.QUIZ -> "随堂测验"
        SceneType.SIM -> "动手仿真"
        SceneType.PBL -> "项目实践"
        SceneType.MINDMAP -> "知识结构图"
        SceneType.CODE -> "代码演示"
        SceneType.GAME -> "互动游戏"
    }

    private fun defaultGoal(type: SceneType): String = when (type) {
        SceneType.SLIDE -> "目标：能说清本页核心概念；活动：跟随讲解并回答提问；衔接：承接上文，引出下一页"
        SceneType.QUIZ -> "目标：能独立判断核心概念；活动：先独立作答再看解析；衔接：检测前面的理解"
        SceneType.SIM -> "目标：能通过调参数观察变化规律；活动：先预测再拖动验证；衔接：把概念变成可观察现象"
        SceneType.PBL -> "目标：能把所学用出来；活动：讨论→计划→动手→复盘四阶段推进；衔接：综合运用全课内容"
        SceneType.MINDMAP -> "目标：能说清概念之间的关系；活动：读图并指出分支联系；衔接：把零散概念连成网络"
        SceneType.CODE -> "目标：能读懂并预测代码输出；活动：先预测再运行验证；衔接：把方法写成程序"
        SceneType.GAME -> "目标：能准确对应概念与含义；活动：配对并说明理由；衔接：在游戏中巩固概念"
    }

    // ---------------------------------------------------------------- 整课

    /**
     * 把模型整课对齐到用户确认过的大纲：数量、顺序、类型、标题以大纲为准，
     * 缺失的场景用本地模板同类型场景补位，多余的截断；每页再做单页修复。
     */
    fun repairCourse(course: Course, topic: String, outline: CourseOutline): Course {
        val local = LocalCourse.course(topic, "", outline)
        val scenes = outline.items.mapIndexed { index, item ->
            val raw = course.scenes.getOrNull(index)
            val base = when {
                raw == null -> local.scenes[index]
                // 类型对不上大纲时，结构化字段（题/配对/里程碑）多半也对不上，
                // 保留模型写的正文要点，结构部分借本地模板补齐。
                raw.type != item.type -> local.scenes[index].copy(
                    body = raw.body.ifBlank { local.scenes[index].body },
                    bullets = raw.bullets.ifEmpty { local.scenes[index].bullets },
                    narration = raw.narration.ifBlank { local.scenes[index].narration },
                    formula = raw.formula.ifBlank { local.scenes[index].formula },
                )
                else -> raw
            }
            repairScene(
                base.copy(type = item.type, title = item.title.ifBlank { base.title }),
                topic = topic,
                prevTitle = outline.items.getOrNull(index - 1)?.title.orEmpty(),
                nextTitle = outline.items.getOrNull(index + 1)?.title.orEmpty(),
                isFirst = index == 0,
                isLast = index == outline.items.lastIndex,
            )
        }
        return course.copy(scenes = scenes)
    }

    /** 单页修复（改写场景也走这里，串场信息缺失时传空）。 */
    fun repairScene(
        scene: Scene,
        topic: String = "",
        prevTitle: String = "",
        nextTitle: String = "",
        isFirst: Boolean = false,
        isLast: Boolean = false,
    ): Scene {
        val bullets = cleanBullets(scene.bullets)
        var body = scene.body.trim()
        var simKind = SimKinds.normalize(scene.simKind)

        // 坏掉的 DSL 仿真不要把错误卡片留给学生：剥掉代码块，降级为模板仿真。
        if (scene.type == SceneType.SIM) {
            when (SimDsl.parseScene(scene.copy(body = body, simKind = simKind))) {
                is SimDslResult.Broken -> {
                    body = SimDsl.stripFromBody(body)
                        .ifBlank { "拖动滑杆改变参数，观察变化。先预测，再验证。" }
                    simKind = LocalCourse.localSimKind(topic.ifBlank { scene.title })
                        .takeIf { it != "function" } ?: "function"
                }
                is SimDslResult.Ready -> simKind = SimDsl.KIND
                is SimDslResult.Absent -> {
                    if (simKind.isBlank() || simKind == SimDsl.KIND) {
                        simKind = LocalCourse.localSimKind(topic.ifBlank { scene.title })
                    }
                }
            }
        }

        val questions = if (scene.type == SceneType.QUIZ) {
            repairQuestions(scene.questions, scene.title)
        } else {
            scene.questions
        }
        val gamePairs = if (scene.type == SceneType.GAME) {
            repairGamePairs(scene.gamePairs, bullets, scene.title)
        } else {
            scene.gamePairs
        }
        val milestones = if (scene.type == SceneType.PBL) {
            repairMilestones(scene.milestones)
        } else {
            scene.milestones
        }
        val mindNodes = if (scene.type == SceneType.MINDMAP) {
            repairMindNodes(scene.mindNodes, topic.ifBlank { scene.title }, bullets)
        } else {
            scene.mindNodes
        }
        val code = if (scene.type == SceneType.CODE && scene.code.isBlank()) {
            "for step in range(1, 4):\n    print(f\"第{step}步：先预测，再运行验证\")"
        } else {
            scene.code
        }

        val narration = repairNarration(
            scene.narration, scene, bullets, prevTitle, nextTitle, isFirst, isLast,
        )
        val actions = repairActions(scene.actions, scene, bullets, narration, isLast)
        val whiteboard = scene.whiteboard
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(4)
            .ifEmpty {
                buildList {
                    add("text:" + scene.title.take(14))
                    if (scene.formula.isNotBlank()) add("text:" + scene.formula.take(24))
                }
            }

        return scene.copy(
            body = body,
            bullets = bullets,
            narration = narration,
            questions = questions,
            gamePairs = gamePairs,
            milestones = milestones,
            mindNodes = mindNodes,
            code = code,
            codeLanguage = if (scene.type == SceneType.CODE) "python" else scene.codeLanguage,
            simKind = if (scene.type == SceneType.SIM) simKind else scene.simKind,
            actions = actions,
            whiteboard = whiteboard,
            pblStage = scene.pblStage.coerceIn(0, 3),
        )
    }

    private fun cleanBullets(bullets: List<String>): List<String> =
        bullets.map { it.trim().trimStart('-', '•', '·', ' ') }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(6)
            .map { if (it.length > 64) it.take(63) + "…" else it }

    /**
     * 讲解稿修复：缺失时按页型拼一段口语稿；过长时按句截断；
     * 首尾串场只在完全缺失时补，不改动模型写好的稿子。
     */
    private fun repairNarration(
        raw: String,
        scene: Scene,
        bullets: List<String>,
        prevTitle: String,
        nextTitle: String,
        isFirst: Boolean,
        isLast: Boolean,
    ): String {
        var text = raw.trim()
        if (text.isBlank()) {
            val core = bullets.firstOrNull()?.substringAfter("：")?.trim().orEmpty()
            text = when (scene.type) {
                SceneType.QUIZ -> "来做个小测验。先独立想，提交之后我们再一起看解析，" +
                    "错在哪里比对了几道更重要。"
                SceneType.SIM -> "我们来动手。先猜一猜参数变大时会发生什么，" +
                    "把预测说出来，再拖动滑杆验证，猜错了也没关系，关键是看清为什么。"
                SceneType.GAME -> "来玩个配对游戏。先配最有把握的一对，" +
                    "剩下的用排除法，配完想一想每一对为什么能对上。"
                SceneType.PBL -> "最后做个小项目，按讨论、计划、动手、复盘四步走。" +
                    "先定目标，再搭骨架，做出能用的版本，最后讲给别人听。"
                SceneType.MINDMAP -> "把刚才的概念连成一张网。孤立的点容易忘，" +
                    "关系记住之后，忘了细节也能推回来。"
                SceneType.CODE -> "我们逐行看这段代码。运行之前先猜输出，" +
                    "猜和实际不一样的地方，就是最值得看的地方。"
                SceneType.SLIDE -> buildString {
                    append("这一页我们讲「").append(scene.title).append("」。")
                    if (core.isNotBlank()) append("最核心的一句是：").append(core).append("。")
                    append("先想想你原来是怎么理解的，再往下看。")
                }
            }
        }
        if (text.length > 300) {
            val cut = text.take(300)
            val lastStop = maxOf(cut.lastIndexOf('。'), cut.lastIndexOf('？'), cut.lastIndexOf('！'))
            text = if (lastStop > 120) cut.take(lastStop + 1) else cut + "…"
        }
        // 串场：非首尾页且稿子完全没提上一页时，补一句承接。
        if (!isFirst && prevTitle.isNotBlank() && !text.contains(prevTitle.take(6)) &&
            text.length < 240
        ) {
            text = "接着上一页「$prevTitle」，我们来看「${scene.title}」。" + text
        }
        if (isLast && !text.contains("总结") && !text.contains("下课") && text.length < 240) {
            text += "最后总结一句：把今天的核心问题再想一遍，能自己讲出来，就是真懂了。"
        } else if (!isLast && nextTitle.isNotBlank() && text.length < 200 &&
            !text.contains(nextTitle.take(6))
        ) {
            text += "带着这个认识，我们进入下一页「$nextTitle」。"
        }
        return text
    }

    /**
     * 动作修复：丢掉解析不了或序号越界的动作；编排太薄时按要点补齐
     * 开场、高亮、互动与收束，保证每一页都能「演」起来。
     */
    private fun repairActions(
        raw: List<String>,
        scene: Scene,
        bullets: List<String>,
        narration: String,
        isLast: Boolean,
    ): List<String> {
        val valid = raw.map { it.trim() }.filter { line ->
            val action = ActionEngine.parseAction(line) ?: return@filter false
            val index = bulletIndexOf(line)
            index == null || index in bullets.indices || bullets.isEmpty() && index == 0 ||
                action is com.cognara.app.engine.ClassroomAction.CodeHighlight
        }.distinct().take(12).toMutableList()

        val kinds = valid.map { it.substringBefore(':').substringBefore('：').lowercase() }
        if ("speak" !in kinds) {
            val opening = narration.substringBefore('。').trim()
                .ifBlank { "这一页我们讲「${scene.title}」" }
            valid.add(0, "speak:$opening。")
        }
        if (valid.size < 4) {
            if (bullets.isNotEmpty() && "board" !in kinds) {
                valid.add(1.coerceAtMost(valid.size), "board:" + scene.title.take(12))
            }
            bullets.indices.take(3).forEach { i ->
                if ("highlight:$i" !in valid && "spotlight:$i" !in valid) {
                    valid.add("highlight:$i")
                }
            }
            val interactive = listOf("poll", "ask", "timer", "discussion_start", "quiz_prompt")
            if (kinds.none { it in interactive }) {
                valid.add(
                    when (scene.type) {
                        SceneType.QUIZ -> "quiz_prompt:先独立作答，提交后再看解析"
                        SceneType.SIM -> "timer:20:先预测，再拖动滑杆验证"
                        SceneType.GAME -> "ask:哪一对你最有把握？先配它"
                        SceneType.PBL -> "discussion_start:先讨论：我们要做出什么？"
                        else -> "ask:这一页最关键的一步是哪一步？"
                    },
                )
            }
            if (isLast && "summary_card" !in kinds) {
                val summary = bullets.firstOrNull()?.substringAfter("：")?.take(28)
                    ?: scene.title
                valid.add("summary_card:$summary")
            }
        }
        return valid.take(12)
    }

    /** 动作里指向要点的序号（highlight:2 / annotate:1:批注 / zoom:0@1.8）。 */
    private fun bulletIndexOf(line: String): Int? {
        val kind = line.substringBefore(':').substringBefore('：').trim().lowercase()
        if (kind !in setOf("highlight", "underline", "circle", "spotlight", "annotate", "zoom")) {
            return null
        }
        val rest = line.substringAfter(':').substringAfter('：').trim()
        val head = rest.substringBefore(':').substringBefore('@').substringBefore(',').trim()
        return head.toIntOrNull()
    }

    // ---------------------------------------------------------------- 题目

    /**
     * 题目结构修复：选项去重、题型与答案自洽、解析不为空，
     * 并把正确答案位置打散——模型出题答案扎堆在 A 是常见毛病，
     * 学生摸到规律后测验就失去了检测作用。打散用题干做种子，
     * 同一题每次修复结果一致，不会保存一次变一次。
     */
    fun repairQuestions(questions: List<QuizQuestion>, sceneTitle: String): List<QuizQuestion> {
        val repaired = questions.mapNotNull { q ->
            val kind = q.kind.uppercase().ifBlank { "SINGLE" }
            val prompt = q.prompt.trim()
            if (prompt.isBlank()) return@mapNotNull null
            when (kind) {
                "FILL" -> {
                    if (q.fillAnswer.isBlank()) return@mapNotNull null
                    q.copy(
                        kind = kind,
                        prompt = prompt,
                        options = emptyList(),
                        answer = emptyList(),
                        fillAnswer = q.fillAnswer.trim(),
                        explanation = q.explanation.trim().ifBlank {
                            "答案是「${q.fillAnswer.trim()}」。填空题先想它在定义里的位置，" +
                                "再检查单位与格式是否对上。"
                        },
                    )
                }
                "JUDGE" -> {
                    // 先看模型给的正确选项文本，再统一成「正确/错误」顺序，
                    // 不能假设模型一定把「正确」放在第一位。
                    val correctText = q.answer.firstOrNull()
                        ?.let { q.options.getOrNull(it) }?.trim().orEmpty()
                    val correctIsTrue = when {
                        correctText.contains("不正确") || correctText.contains("不对") ||
                            correctText.contains("错误") -> false
                        correctText.contains("正确") || correctText == "对" -> true
                        correctText.contains("错") -> false
                        else -> q.answer.firstOrNull() == 0
                    }
                    q.copy(
                        kind = kind,
                        prompt = prompt,
                        options = listOf("正确", "错误"),
                        answer = listOf(if (correctIsTrue) 0 else 1),
                        explanation = q.explanation.trim().ifBlank {
                            if (correctIsTrue) {
                                "这句话是对的。判断题要逐词核对：条件、范围、程度词都对上才算正确。"
                            } else {
                                "这句话错在把条件或结论说反了。判断题先圈出程度词和否定词，再对照定义。"
                            }
                        },
                    )
                }
                else -> {
                    val options = q.options.map { it.trim() }
                        .filter { it.isNotEmpty() }.distinct()
                    if (options.size < 2) return@mapNotNull null
                    val correctTexts = q.answer.distinct()
                        .mapNotNull { options.getOrNull(it) }.toSet()
                    if (correctTexts.isEmpty()) return@mapNotNull null
                    // MULTI 却只有一个正确答案时降级为单选，避免学生无所适从。
                    val fixedKind = if (kind == "MULTI" && correctTexts.size >= 2) {
                        "MULTI"
                    } else {
                        "SINGLE"
                    }
                    val keptCorrect = if (fixedKind == "SINGLE") {
                        setOf(correctTexts.first())
                    } else {
                        correctTexts
                    }
                    val shuffled = options.shuffled(Random(prompt.hashCode()))
                    q.copy(
                        kind = fixedKind,
                        prompt = prompt,
                        options = shuffled,
                        answer = shuffled.indices.filter { shuffled[it] in keptCorrect },
                        explanation = q.explanation.trim().ifBlank {
                            "正确选项是「${keptCorrect.joinToString("、")}」。" +
                                "选错多半是把相近概念混在了一起，回到定义逐项对照就能排除。"
                        },
                    )
                }
            }
        }
        if (repaired.isNotEmpty()) return repaired.take(6)
        // 一道可用题都没有时，用场景标题兜底一道自检题，好过空白测验页。
        return listOf(
            QuizQuestion(
                kind = "JUDGE",
                prompt = "判断：学完「$sceneTitle」，只要能看懂讲解就算掌握了。",
                options = listOf("正确", "错误"),
                answer = listOf(1),
                explanation = "看懂是识别，掌握是能独立复述并用到新情境里。" +
                    "记住：合上书能讲出来，才算真懂。",
            ),
        )
    }

    // ---------------------------------------------------------------- 游戏/项目/导图

    private fun repairGamePairs(
        pairs: List<String>,
        bullets: List<String>,
        sceneTitle: String,
    ): List<String> {
        val seenLeft = mutableSetOf<String>()
        val seenRight = mutableSetOf<String>()
        val cleaned = pairs.mapNotNull { pair ->
            val left = pair.substringBefore('=').trim()
            val right = pair.substringAfter('=', "").trim()
            if (left.isBlank() || right.isBlank() || left == right) return@mapNotNull null
            if (!seenLeft.add(left) || !seenRight.add(right)) return@mapNotNull null
            "$left=$right"
        }.toMutableList()
        // 不足 4 组时用本页要点补：左是要点关键词，右是要点本身。
        if (cleaned.size < 4) {
            for (bullet in bullets) {
                if (cleaned.size >= 5) break
                val left = bullet.substringBefore("：").trim().take(10)
                val right = bullet.substringAfter("：", bullet).trim()
                if (left.isNotBlank() && right.isNotBlank() && left != right &&
                    seenLeft.add(left) && seenRight.add(right)
                ) {
                    cleaned.add("$left=$right")
                }
            }
        }
        if (cleaned.size < 4) {
            val generic = listOf(
                "核心概念=本节最关键的定义",
                "关键方法=解决问题的步骤",
                "典型例子=把概念落到具体情境",
                "常见误区=最容易混淆的地方",
                "实际应用=在生活中用出来",
            )
            for (pair in generic) {
                if (cleaned.size >= 5) break
                val left = pair.substringBefore('=')
                val right = pair.substringAfter('=')
                if (seenLeft.add(left) && seenRight.add(right)) cleaned.add(pair)
            }
        }
        return cleaned.take(6)
    }

    private fun repairMilestones(milestones: List<Milestone>): List<Milestone> {
        val stages = listOf("讨论", "计划", "动手", "复盘")
        val defaults = listOf(
            "讨论：定目标" to "一句话写清要做出什么、给谁看；产出：目标句与疑问清单",
            "计划：搭骨架" to "列出主要部分、先后顺序与分工；产出：可勾选的步骤清单",
            "动手：做出来" to "完成最小可用版本，边做边记录问题；验收：能当场演示",
            "复盘：讲给别人听" to "三分钟讲清原理与取舍；产出：改进点清单",
        )
        return stages.mapIndexed { i, stage ->
            val existing = milestones.getOrNull(i)
            when {
                existing == null -> Milestone(
                    title = defaults[i].first,
                    detail = defaults[i].second,
                )
                existing.title.contains(stage) -> existing.copy(
                    detail = existing.detail.trim().ifBlank { defaults[i].second },
                )
                else -> existing.copy(
                    title = "$stage：${existing.title.trim().ifBlank { defaults[i].first.substringAfter("：") }}",
                    detail = existing.detail.trim().ifBlank { defaults[i].second },
                )
            }
        }
    }

    private fun repairMindNodes(
        nodes: List<String>,
        centerFallback: String,
        bullets: List<String>,
    ): List<String> {
        val cleaned = nodes.map { it.trim().take(14) }
            .filter { it.isNotEmpty() }.distinct().toMutableList()
        if (cleaned.isEmpty()) {
            cleaned.add(centerFallback.take(12).ifBlank { "本节主题" })
        }
        if (cleaned.size < 5) {
            val fromBullets = bullets.map {
                it.substringBefore("：").trim().take(10)
            }.filter { it.length >= 2 }
            val generic = listOf("核心概念", "关键方法", "典型例子", "常见误区", "实际应用")
            for (candidate in fromBullets + generic) {
                if (cleaned.size >= 6) break
                if (candidate !in cleaned) cleaned.add(candidate)
            }
        }
        return cleaned.take(7)
    }

    // ---------------------------------------------------------------- 讨论

    private val classmateNames = listOf("小满", "阿澈", "团团")

    /**
     * 讨论脚本规范化：名字对齐三位同学、去重、限长、限轮数。
     * 模型只给一两句时用本地脚本补齐到至少三轮，避免讨论冷场。
     */
    fun repairDiscussion(
        lines: List<Pair<String, String>>,
        scene: Scene,
    ): List<Pair<String, String>> {
        val cleaned = mutableListOf<Pair<String, String>>()
        for ((name, text) in lines) {
            val who = classmateNames.firstOrNull { name.contains(it) } ?: continue
            val line = text.trim().trim('「', '」', '"')
            if (line.isBlank()) continue
            val capped = if (line.length > 80) line.take(79) + "…" else line
            if (cleaned.lastOrNull() == who to capped) continue
            cleaned.add(who to capped)
            if (cleaned.size >= 8) break
        }
        if (cleaned.size >= 3) return cleaned
        val local = LocalCourse.localDiscussion(scene)
        for (line in local) {
            if (cleaned.size >= 4) break
            if (line !in cleaned) cleaned.add(line)
        }
        return cleaned
    }
}
