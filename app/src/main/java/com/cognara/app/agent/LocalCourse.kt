package com.cognara.app.agent

import com.cognara.app.data.Course
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.Milestone
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType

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

    fun outline(topic: String, material: String): CourseOutline {
        val t = topic.ifBlank { "未命名主题" }
        return CourseOutline(
            title = t,
            summary = "围绕「$t」的一节互动课堂：导入、核心概念、仿真探究、测验与项目实践。",
            items = listOf(
                OutlineItem(type = SceneType.SLIDE, title = "导入：为什么学「$t」", goal = "建立学习动机与问题情境"),
                OutlineItem(type = SceneType.SLIDE, title = "核心概念", goal = "拆解关键概念与关系"),
                OutlineItem(type = SceneType.MINDMAP, title = "知识结构图", goal = "把概念连成网络"),
                OutlineItem(type = SceneType.SIM, title = "动手仿真", goal = "调参数观察变化"),
                OutlineItem(type = SceneType.QUIZ, title = "随堂测验", goal = "即时检测理解"),
                OutlineItem(type = SceneType.PBL, title = "项目实践", goal = "把知识用出来"),
                OutlineItem(type = SceneType.SLIDE, title = "总结与迁移", goal = "收束并迁移到新情境"),
            ),
        )
    }

    fun course(topic: String, material: String, outline: CourseOutline): Course {
        val t = topic.ifBlank { outline.title }
        val materialNote = material.trim().take(600)
        val scenes = outline.items.map { item ->
            when (item.type) {
                SceneType.QUIZ -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "先独立作答，再看解析。题目由本地模板生成，接入模型后会按主题出题。",
                    narration = "来做个小测验，看看刚才的概念有没有真正理解。",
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
                    body = "拖动滑杆改变参数，观察曲线如何变化，并试着先预测再验证。",
                    narration = "我们来动手试一试。先猜一猜参数变大时会发生什么，再拖动验证。",
                    simKind = "function",
                    whiteboard = listOf("text:先预测，再验证", "shape:arrow"),
                )
                SceneType.PBL -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "用一个小项目把「$t」用出来，按里程碑推进，每完成一步就勾选。",
                    narration = "最后做一个小项目。不要追求完美，先做出能运行的版本。",
                    milestones = listOf(
                        Milestone(title = "定目标", detail = "一句话写清要做出什么、给谁看"),
                        Milestone(title = "搭骨架", detail = "列出主要部分与先后顺序"),
                        Milestone(title = "做出来", detail = "完成最小可用版本"),
                        Milestone(title = "讲给别人听", detail = "用三分钟讲清原理与取舍"),
                    ),
                )
                SceneType.MINDMAP -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "中心是主题，四周是关键分支。试着说出任意两个分支之间的关系。",
                    narration = "把刚才的概念连成一张网，关系比孤立的点更重要。",
                    mindNodes = listOf(t, "核心概念", "关键方法", "典型例子", "常见误区", "实际应用"),
                )
                SceneType.CODE -> Scene(
                    type = item.type,
                    title = item.title,
                    body = "阅读代码时先看输入输出，再看中间步骤。",
                    narration = "我们逐行看这段代码，注意每一步在解决什么问题。",
                    code = "fun main() {\n    val topic = \"$t\"\n    println(\"开始学习：\" + topic)\n}",
                    codeLanguage = "kotlin",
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
                )
            }
        }
        return Course(
            title = outline.title.ifBlank { t },
            topic = t,
            summary = outline.summary,
            scenes = scenes,
            source = "本地模板",
        )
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
        summary = "一节完整的示例课：幻灯片、思维导图、函数仿真、测验、代码与项目，全部原生渲染。",
        source = "示例课",
        scenes = listOf(
            Scene(
                type = SceneType.SLIDE,
                title = "导入：一颗球的轨迹",
                body = "把球抛向空中，它的高度随时间变化的轨迹是一条抛物线。今天我们用二次函数精确描述它，并找到最高点。",
                bullets = listOf("抛物线是二次函数的图像", "最高点对应函数的最大值", "系数决定开口方向与宽窄"),
                formula = "y = ax² + bx + c (a ≠ 0)",
                narration = "同学们好。把一颗球抛出去，它先上升、到最高点、再落下。这条轨迹，就是我们今天的主角——抛物线。",
                whiteboard = listOf("text:y = ax² + bx + c", "shape:arrow", "chart:1,3,5,3,1"),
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
                body = "拖动滑杆改变系数，观察抛物线开口、位置如何变化。先预测，再验证。",
                narration = "现在动手。先猜：a 变大，抛物线会变宽还是变窄？猜完再拖动滑杆验证。",
                simKind = "function",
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
                type = SceneType.QUIZ,
                title = "随堂测验",
                body = "独立作答后提交，查看解析。",
                narration = "小测验时间。先独立想，再提交看解析。",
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
                code = "fun vertex(a: Double, b: Double, c: Double): Pair<Double, Double> {\n    require(a != 0.0) { \"a 不能为 0\" }\n    val h = -b / (2 * a)\n    val k = a * h * h + b * h + c\n    return h to k\n}\n\nfun main() {\n    println(vertex(1.0, -4.0, 3.0)) // (2.0, -1.0)\n}",
                codeLanguage = "kotlin",
            ),
            Scene(
                type = SceneType.PBL,
                title = "项目：设计一次投篮分析",
                body = "用二次函数分析一次投篮：记录出手高度、角度与命中情况，建立模型并汇报。",
                narration = "最后做项目。把今天的函数用在真实投篮上，按里程碑一步步推进。",
                milestones = listOf(
                    Milestone(title = "采集数据", detail = "记录出手点与最高点的大致坐标"),
                    Milestone(title = "建立模型", detail = "用三点确定抛物线方程"),
                    Milestone(title = "预测验证", detail = "预测落点并与实际比较"),
                    Milestone(title = "汇报", detail = "三分钟讲清模型与误差来源"),
                ),
            ),
            Scene(
                type = SceneType.SLIDE,
                title = "总结与迁移",
                body = "二次函数的核心是顶点：式子、图像、应用都围绕它展开。下次遇到最值问题，先想顶点。",
                bullets = listOf("顶点式直接读最值", "对称轴 x = -b/(2a)", "仿真验证猜想，测验检验理解"),
                narration = "总结一句：抓住顶点，就抓住了二次函数。下课后完成项目里程碑，我们下节课见。",
                whiteboard = listOf("text:抓住顶点", "shape:rect"),
            ),
        ),
    )
}
