package com.cognara.app.agent

import com.cognara.app.data.Course
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.Milestone
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.engine.SimDsl

data class Classmate(val name: String, val persona: String, val initial: String)

object Classmates {
    val all: List<Classmate> = listOf(
        Classmate("小满", "好奇心强，爱追问为什么", "满"),
        Classmate("阿澈", "逻辑严谨，爱举反例", "澈"),
        Classmate("团团", "联系生活，爱举日常例子", "团"),
    )
}

/**
 * Honest offline fallback: structured template course built locally.
 * It is always labelled 本地模板, never presented as model output.
 */
object LocalCourse {

    fun outline(topic: String, material: String, steer: String = ""): CourseOutline {
        val t = topic.ifBlank { "未命名主题" }
        return CourseOutline(
            title = t,
            summary = "围绕「$t」的一节互动课堂：导入、核心概念、仿真探究、互动游戏、测验与项目实践。" +
                if (steer.isNotBlank()) "（附加指令：$steer；本地模板仅记录，接入模型后会真正遵循）" else "",
            items = listOf(
                OutlineItem(type = SceneType.SLIDE, title = "导入：为什么学「$t」", goal = "建立学习动机与问题情境"),
                OutlineItem(type = SceneType.SLIDE, title = "核心概念", goal = "拆解关键概念与关系"),
                OutlineItem(type = SceneType.MINDMAP, title = "知识结构图", goal = "把概念连成网络"),
                OutlineItem(type = SceneType.SIM, title = "动手仿真", goal = "调参数观察变化"),
                OutlineItem(type = SceneType.GAME, title = "互动游戏：概念配对", goal = "在配对中巩固概念对应关系"),
                OutlineItem(type = SceneType.QUIZ, title = "随堂测验", goal = "即时检测理解"),
                OutlineItem(
                    type = SceneType.PBL, title = "项目实践",
                    goal = "四阶段推进：讨论→计划→动手→复盘，把知识用出来",
                ),
                OutlineItem(type = SceneType.SLIDE, title = "总结与迁移", goal = "收束并迁移到新情境"),
            ),
        )
    }

    fun course(
        topic: String,
        material: String,
        outline: CourseOutline,
        steer: String = "",
    ): Course {
        val t = topic.ifBlank { outline.title }
        val materialNote = material.trim().take(600)
        val scenes = outline.items.map { item ->
            when (item.type) {
                SceneType.QUIZ -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "先独立作答，再看解析。题目由本地模板生成，接入模型后会按主题出题。",
                    narration = "来做个小测验，看看刚才的概念有没有真正理解。",
                    actions = listOf(
                        "speak:来做个小测验，看看刚才的概念有没有真正理解。",
                        "poll:先表决一下：你觉得自己掌握了吗？|掌握了|有点模糊|还没懂",
                        "timer:30:先独立思考，再作答",
                        "quiz_prompt:先独立作答，提交后再看解析",
                        "pause:2",
                        "ask:先独立想一想，你的答案是什么？",
                    ),
                    questions = listOf(
                        QuizQuestion(
                            kind = "SINGLE",
                            prompt = "学习「$t」时，最有效的第一步是？",
                            options = listOf("先建立整体结构再填细节", "直接背诵所有结论", "跳过不懂的地方", "只看例题答案"),
                            answer = listOf(0),
                            explanation = "先有结构，细节才有地方安放。",
                        ),
                        QuizQuestion(
                            kind = "JUDGE",
                            prompt = "判断：只要看懂讲解，就等于掌握了「$t」。",
                            options = listOf("正确", "错误"),
                            answer = listOf(1),
                            explanation = "看懂是识别，掌握需要能独立复述与应用。",
                        ),
                        QuizQuestion(
                            kind = "FILL",
                            prompt = "填空：把新知识和已有经验连接起来的过程叫____。",
                            fillAnswer = "迁移",
                            explanation = "迁移是把所学用到新情境的能力。",
                        ),
                    ),
                )
                SceneType.SIM -> Scene(
                    type = item.type,
                    title = item.title,
                    // Generic topics get the free-form DSL sim (quadratic
                    // sliders); specialised topics keep their template.
                    body = if (localSimKind(t) == "function") {
                        SimDsl.embed(
                            "拖动滑杆改变参数，观察曲线如何变化，并试着先预测再验证。",
                            SimDsl.quadraticJson(),
                        )
                    } else {
                        "拖动滑杆改变参数，观察曲线如何变化，并试着先预测再验证。"
                    },
                    narration = "我们来动手试一试。先猜一猜参数变大时会发生什么，再拖动验证。",
                    simKind = if (localSimKind(t) == "function") SimDsl.KIND else localSimKind(t),
                    whiteboard = listOf("text:先预测，再验证", "shape:arrow"),
                    actions = listOf(
                        "speak:我们来动手试一试。先猜一猜，再拖动验证。",
                        "board:先预测，再验证",
                        "shape:arrow",
                        "arrow:0.12,0.35>0.55,0.55",
                        "laser:0.5,0.45",
                        "timer:20:先预测，再拖动滑杆验证",
                        "ask:参数变大时，你预测会发生什么？",
                    ),
                )
                SceneType.GAME -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "把左边和右边一一配对。配对由本地模板生成，接入模型后会按「$t」的概念出题。",
                    narration = "来玩个配对游戏，看看概念和它的含义能不能对上号。",
                    gamePairs = listOf(
                        "核心概念=本节最关键的定义",
                        "关键方法=解决问题的步骤",
                        "典型例子=把概念落到具体情境",
                        "常见误区=最容易混淆的地方",
                        "实际应用=在生活中用出来",
                    ),
                    actions = listOf(
                        "speak:来玩个配对游戏，把左右两边对上号。",
                        "pause:2",
                        "ask:哪一对你最有把握？先配它。",
                    ),
                )
                SceneType.PBL -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "用一个小项目把「$t」用出来，按讨论→计划→动手→复盘四阶段推进，每完成一步就勾选。",
                    narration = "最后做一个小项目。先讨论，再计划，动手做出来，最后复盘。不要追求完美，先做出能运行的版本。",
                    pblStage = 0,
                    milestones = listOf(
                        Milestone(title = "讨论：定目标", detail = "一句话写清要做出什么、给谁看，列出疑问"),
                        Milestone(title = "计划：搭骨架", detail = "列出主要部分、先后顺序与分工"),
                        Milestone(title = "动手：做出来", detail = "完成最小可用版本，边做边记录问题"),
                        Milestone(title = "复盘：讲给别人听", detail = "用三分钟讲清原理与取舍，总结改进点"),
                    ),
                    actions = listOf(
                        "speak:最后做一个小项目，按四阶段推进。",
                        "board:讨论 → 计划 → 动手 → 复盘",
                        "table:阶段|要做的事;讨论|定目标;计划|搭骨架;动手|做出来;复盘|讲给别人听",
                        "discussion_start:先讨论：我们要做出什么？",
                    ),
                )
                SceneType.MINDMAP -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "中心是主题，四周是关键分支。试着说出任意两个分支之间的关系。",
                    narration = "把刚才的概念连成一张网，关系比孤立的点更重要。",
                    mindNodes = listOf(t, "核心概念", "关键方法", "典型例子", "常见误区", "实际应用"),
                    actions = listOf(
                        "speak:把刚才的概念连成一张网。",
                        "board:$t",
                        "shape:circle",
                        "circle:0",
                        "ask:任意两个分支之间有什么关系？",
                    ),
                )
                SceneType.CODE -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "阅读代码时先看输入输出，再看中间步骤。",
                    narration = "我们逐行看这段代码，注意每一步在解决什么问题。",
                    code = "topic = \"${pythonString(t)}\"\nfor i in range(1, 4):\n    print(f\"第{i}步：学习{topic}\")",
                    codeLanguage = "python",
                    actions = listOf(
                        "speak:我们逐行看这段代码。",
                        "board:先看输入输出，再看中间步骤",
                        "code_highlight:1",
                        "code_highlight:2",
                        "ask:运行前先猜一猜，输出是什么？",
                    ),
                )
                SceneType.SLIDE -> Scene(
                    type = item.type,
                    title = item.title,
                    body = if (materialNote.isNotBlank()) materialNote
                    else "本节目标：${item.goal}。接入模型后，这里会生成针对「$t」的完整讲解内容。",
                    bullets = listOf(
                        "目标：${item.goal}",
                        "先想一想：你已经知道什么？",
                        "带着问题往下看，边看边验证",
                    ),
                    narration = "这一页我们讲「${item.title}」。${item.goal}，请先想想你已有的认识。",
                    whiteboard = listOf("text:${item.title}", "shape:rect"),
                    actions = listOf(
                        "speak:这一页我们讲「${item.title}」。",
                        "board:${item.title}",
                        "highlight:0",
                        "underline:1",
                        "zoom:0@1.8",
                        "annotate:1:带着问题看",
                        "spotlight:0",
                        "spotlight:1",
                    ) + (if (item.title.contains("总结")) {
                        listOf("summary_card:${item.goal}", "discussion_start:这节课你最大的收获是什么？")
                    } else {
                        listOf("ask:关于这一页，你已经知道什么？")
                    }),
                )
            }
        }
        return Course(
            title = outline.title.ifBlank { t },
            topic = t,
            summary = outline.summary +
                if (steer.isNotBlank() && !outline.summary.contains(steer)) {
                    "（附加指令：$steer；本地模板仅记录，接入模型后会真正遵循）"
                } else "",
            scenes = scenes,
            source = "本地模板",
            coverSeed = (t.hashCode() and 0x7fffffff) % 100000,
        )
    }

    /** Escape [text] for embedding inside a Python double-quoted string. */
    private fun pythonString(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code >= 0x20) append(c)
            }
        }
    }

    /** Pick a simulation template from topic keywords (3D when spatial). */
    fun localSimKind(topic: String): String = when {
        topic.contains("分子") || topic.contains("原子") || topic.contains("化学") ||
            topic.contains("化合物") -> "molecule3d"
        topic.contains("地形") || topic.contains("地貌") || topic.contains("地理") ||
            topic.contains("等高线") -> "terrain3d"
        topic.contains("立方体") || topic.contains("几何体") || topic.contains("立体") ||
            topic.contains("空间") || topic.contains("三维") -> "cube3d"
        topic.contains("抛") || topic.contains("投篮") -> "projectile"
        topic.contains("概率") || topic.contains("分布") -> "probability"
        topic.contains("摆") -> "pendulum"
        topic.contains("波") -> "wave"
        topic.contains("电路") || topic.contains("电流") || topic.contains("电压") -> "circuit"
        topic.contains("能量") || topic.contains("动能") || topic.contains("势能") -> "energy"
        else -> "function"
    }

    /**
     * Honest local rewrite fallback (no model): structural adjustments only,
     * clearly labelled. Understands 精简/详细/例子 style instructions;
     * anything else is recorded as a note rather than faked.
     */
    fun localRewrite(scene: Scene, instruction: String): Scene {
        val note = "（本地改写：未接入模型，按「$instruction」做了结构化调整）"
        return when {
            instruction.contains("换成测验") || instruction.contains("改成测验") ->
                WorkbenchCommands.convertToQuiz(scene)
            instruction.contains("3d") || instruction.contains("3D") ||
                instruction.contains("三维") || instruction.contains("立体") ->
                WorkbenchCommands.convertToSim3D(
                    scene,
                    when {
                        instruction.contains("分子") || instruction.contains("化学") -> "molecule3d"
                        instruction.contains("地形") || instruction.contains("地理") -> "terrain3d"
                        else -> "cube3d"
                    },
                )
            instruction.contains("精简") || instruction.contains("简短") ||
                instruction.contains("短一点") -> scene.copy(
                // Prose shrinks, but a simdsl block stays whole: truncating
                // it would silently break the simulation.
                body = SimDsl.extractJson(scene.body)?.let { json ->
                    SimDsl.embed(SimDsl.stripFromBody(scene.body).take(120), json)
                } ?: scene.body.take(120),
                bullets = scene.bullets.take(2),
                narration = scene.narration.take(80) + note,
            )
            instruction.contains("详细") || instruction.contains("展开") ||
                instruction.contains("多讲") -> scene.copy(
                bullets = scene.bullets + listOf(
                    "再想一层：这个结论成立的前提是什么？",
                    "换个角度：如果条件变了，结果会怎样？",
                ),
                narration = scene.narration + "我们再展开讲一讲背后的原因。" + note,
            )
            instruction.contains("例子") || instruction.contains("举例") -> scene.copy(
                bullets = scene.bullets + "生活例子：把「${scene.title}」放到日常情境里想一想，会发生什么？",
                narration = scene.narration + "举个生活中的例子来体会一下。" + note,
            )
            // 简单先于难：「改简单点，不要太难」contains 难 but asks for easier.
            instruction.contains("简单") || instruction.contains("易懂") -> scene.copy(
                body = SimDsl.extractJson(scene.body)?.let { json ->
                    SimDsl.embed(
                        "用一句话说：${scene.bullets.firstOrNull() ?: SimDsl.stripFromBody(scene.body).take(60)}",
                        json,
                    )
                } ?: "用一句话说：${scene.bullets.firstOrNull() ?: scene.body.take(60)}",
                narration = "我们放慢一点，用最简单的话再讲一遍。" + note,
            )
            instruction.contains("难") -> scene.copy(
                bullets = scene.bullets + "挑战：试着自己推导一遍，并想想有没有反例。",
                narration = scene.narration + note,
            )
            else -> scene.copy(
                body = (scene.body + "\n" + note).trim(),
                narration = scene.narration + note,
            )
        }
    }

    /** Scripted classmate discussion, labelled as local script in the UI. */
    fun localDiscussion(scene: Scene): List<Pair<String, String>> = listOf(
        "小满" to "老师，「${scene.title}」里最关键的一步是哪一步呀？",
        "阿澈" to "我先记下结论，再想想有没有反例能推翻它。",
        "团团" to "这个好像能联系到生活里的例子，我想到一个！",
    )
}

/** Built-in complete sample lesson: works with no API key at all. */
object SampleCourse {
    fun create(): Course = Course(
        id = "sample-quadratic",
        title = "二次函数：从抛物线到最值",
        topic = "二次函数",
        summary = "一节完整的示例课：幻灯片、思维导图、函数仿真、互动游戏、测验、代码与项目，全部原生渲染。",
        source = "示例课",
        coverSeed = 20261225,
        scenes = listOf(
            Scene(
                type = SceneType.SLIDE,
                title = "导入：一颗球的轨迹",
                body = "把球抛向空中，它的高度随时间变化的轨迹是一条抛物线。今天我们用二次函数精确描述它，并找到最高点。",
                bullets = listOf("抛物线是二次函数的图像", "最高点对应函数的最大值", "系数决定开口方向与宽窄"),
                formula = "y = ax² + bx + c (a ≠ 0)",
                narration = "同学们好。把一颗球抛出去，它先上升、到最高点、再落下。这条轨迹，就是我们今天的主角——抛物线。",
                whiteboard = listOf("text:y = ax² + bx + c", "shape:arrow", "chart:1,3,5,3,1"),
                actions = listOf(
                    "speak:同学们好。把一颗球抛出去，它先上升、到最高点、再落下。",
                    "board:y = ax² + bx + c",
                    "chart:1,3,5,3,1",
                    "highlight:0",
                    "underline:1",
                    "arrow:0.12,0.32>0.52,0.52",
                    "spotlight:0",
                    "laser:0.5,0.35",
                    "zoom:1@1.8",
                    "annotate:1:最高点就是最大值",
                    "poll:先表决：a 变大时抛物线变宽还是变窄？|变宽|变窄|不变",
                    "ask:最高点出现在哪里？先猜一猜。",
                ),
            ),
            Scene(
                type = SceneType.SLIDE,
                title = "核心概念：顶点与对称轴",
                body = "配方可以把一般式化为顶点式，顶点坐标和对称轴一目了然。",
                bullets = listOf("对称轴 x = -b/(2a)", "顶点纵坐标是最值", "a > 0 开口向上，有最小值", "a < 0 开口向下，有最大值"),
                formula = "y = a(x - h)² + k，顶点 (h, k)",
                narration = "关键一步是配方。化成顶点式之后，最高点或最低点的位置直接写在式子里。",
                whiteboard = listOf("text:顶点 (h, k)", "shape:circle"),
            ),
            Scene(
                type = SceneType.MINDMAP,
                title = "知识结构图",
                body = "二次函数的知识网络：表达式、图像、性质与应用互相印证。",
                narration = "把概念连成网：式子决定图像，图像读出性质，性质解决应用问题。",
                mindNodes = listOf("二次函数", "一般式与顶点式", "抛物线图像", "对称轴与顶点", "最值问题", "实际应用"),
            ),
            Scene(
                type = SceneType.SIM,
                title = "仿真：调一调 a、b、c",
                body = SimDsl.embed(
                    "拖动滑杆改变系数，观察抛物线开口、位置如何变化。先预测，再验证。",
                    SimDsl.quadraticJson(),
                ),
                narration = "现在动手。先猜：a 变大，抛物线会变宽还是变窄？猜完再拖动滑杆验证。",
                simKind = SimDsl.KIND,
                actions = listOf(
                    "speak:现在动手，先猜再验证。",
                    "timer:20:先预测 a 变大时开口如何变",
                    "ask:你预测对了吗？",
                ),
                whiteboard = listOf("text:先预测，再验证"),
            ),
            Scene(
                type = SceneType.SIM,
                title = "仿真：抛体运动",
                body = "改变初速度与角度，观察射程与最高点。角度 45° 时射程最大，想想为什么。",
                narration = "把函数放回物理：初速度和角度共同决定轨迹。试着找到射程最大的角度。",
                simKind = "projectile",
            ),
            Scene(
                type = SceneType.SIM,
                title = "3D 仿真：旋转的立方体",
                body = "拖动旋转立方体，双指或滑杆缩放。观察每个面的朝向变化：正对我们的面最亮，背对的面被遮挡。",
                bullets = listOf("拖动旋转，观察六个面", "面越正对光源越亮", "背面的面会被前面遮挡"),
                narration = "把抛物线的平面想象扩展到空间：拖动旋转这个立方体，看看每个面什么时候出现、什么时候消失。",
                simKind = "cube3d",
                actions = listOf(
                    "speak:拖动旋转这个立方体，观察六个面的变化。",
                    "highlight:0",
                    "circle:1",
                    "ask:转到背面时，哪个面消失了？",
                ),
            ),
            Scene(
                type = SceneType.GAME,
                title = "互动游戏：式子配对",
                body = "把左边的式子或概念和右边的含义一一配对，全部配对成功才算过关。",
                narration = "来玩个配对游戏。先找最有把握的一对，再逐个排除。",
                gamePairs = listOf(
                    "y = a(x-h)²+k=顶点式",
                    "x = -b/(2a)=对称轴",
                    "a > 0=开口向上",
                    "a < 0=开口向下",
                    "(h, k)=顶点坐标",
                ),
                actions = listOf(
                    "speak:来玩个配对游戏，把式子和含义对上号。",
                    "pause:2",
                    "ask:哪一对你最有把握？",
                ),
            ),
            Scene(
                type = SceneType.QUIZ,
                title = "随堂测验",
                body = "独立作答后提交，查看解析。",
                narration = "小测验时间。先独立想，再提交看解析。",
                actions = listOf(
                    "speak:小测验时间，先独立想，再提交看解析。",
                    "quiz_prompt:四道题，混合单选、多选、判断与填空",
                    "pause:2",
                ),
                questions = listOf(
                    QuizQuestion(
                        kind = "SINGLE",
                        prompt = "抛物线 y = 2(x - 1)² + 3 的顶点是？",
                        options = listOf("(1, 3)", "(-1, 3)", "(1, -3)", "(2, 3)"),
                        answer = listOf(0),
                        explanation = "顶点式 y = a(x-h)²+k 的顶点是 (h, k)。",
                    ),
                    QuizQuestion(
                        kind = "MULTI",
                        prompt = "关于 y = -x² + 2x，下列说法正确的有？（多选）",
                        options = listOf("开口向下", "对称轴 x = 1", "最大值是 1", "与 x 轴无交点"),
                        answer = listOf(0, 1, 2),
                        explanation = "a<0 开口向下；对称轴 x=1；顶点 (1,1) 最大值 1；与 x 轴交于 0 和 2。",
                    ),
                    QuizQuestion(
                        kind = "JUDGE",
                        prompt = "判断：a 的绝对值越大，抛物线开口越宽。",
                        options = listOf("正确", "错误"),
                        answer = listOf(1),
                        explanation = "|a| 越大开口越窄。",
                    ),
                    QuizQuestion(
                        kind = "FILL",
                        prompt = "填空：y = x² - 4x + 3 的对称轴是 x = ____。",
                        fillAnswer = "2",
                        explanation = "x = -b/(2a) = 4/2 = 2。",
                    ),
                ),
            ),
            Scene(
                type = SceneType.CODE,
                title = "代码：求顶点",
                body = "把公式写成函数，输入系数输出顶点坐标。",
                narration = "把数学公式翻译成代码，注意 a 不能为零这个前提。",
                code = "def vertex(a, b, c):\n    h = -b / (2 * a)\n    k = a * h * h + b * h + c\n    return [h, k]\n\nprint(vertex(1, -4, 3))\nfor a in [1, 2, -1]:\n    print(a, vertex(a, -4, 3))",
                codeLanguage = "python",
                actions = listOf(
                    "speak:我们逐行看这段代码，注意 a 不能为零。",
                    "code_highlight:2",
                    "code_highlight:3",
                    "ask:运行前先猜一猜，输出是什么？",
                ),
            ),
            Scene(
                type = SceneType.PBL,
                title = "项目：设计一次投篮分析",
                body = "用二次函数分析一次投篮：记录出手高度、角度与命中情况，建立模型并汇报。按讨论→计划→动手→复盘四阶段推进。",
                narration = "最后做项目。把今天的函数用在真实投篮上，按讨论、计划、动手、复盘四阶段一步步推进。",
                pblStage = 0,
                milestones = listOf(
                    Milestone(title = "讨论：采集什么数据", detail = "商量记录出手点与最高点的大致坐标"),
                    Milestone(title = "计划：建立模型", detail = "用三点确定抛物线方程，定好分工"),
                    Milestone(title = "动手：预测验证", detail = "预测落点并与实际比较"),
                    Milestone(title = "复盘：汇报", detail = "三分钟讲清模型与误差来源"),
                ),
                actions = listOf(
                    "speak:最后做项目，按四阶段推进。",
                    "board:讨论 → 计划 → 动手 → 复盘",
                    "ask:先讨论：我们要记录哪些数据？",
                ),
            ),
            Scene(
                type = SceneType.SLIDE,
                title = "总结与迁移",
                body = "二次函数的核心是顶点：式子、图像、应用都围绕它展开。下次遇到最值问题，先想顶点。",
                bullets = listOf("顶点式直接读最值", "对称轴 x = -b/(2a)", "仿真验证猜想，测验检验理解"),
                narration = "总结一句：抓住顶点，就抓住了二次函数。下课后完成项目里程碑，我们下节课见。",
                whiteboard = listOf("text:抓住顶点", "shape:rect"),
                actions = listOf(
                    "speak:总结一句：抓住顶点，就抓住了二次函数。",
                    "highlight:0",
                    "table:形式|读出什么;顶点式|顶点与最值;一般式|对称轴 x = -b/(2a)",
                    "summary_card:抓住顶点，就抓住了二次函数",
                    "discussion_start:这节课你最大的收获是什么？",
                ),
            ),
        ),
    )
}
