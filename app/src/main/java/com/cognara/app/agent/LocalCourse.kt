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
 *
 * 模板按真课的结构施工：导入唤醒 → 概念建构 → 导图连网 → 仿真探究 →
 * 例证应用 → 游戏巩固 → 测验检测 → 项目迁移 → 总结收束；
 * 有材料时把材料里的关键句与术语织进幻灯片、导图与配对游戏，
 * 没有材料时用学习方法层面的真内容填充，绝不假装讲了主题知识。
 */
object LocalCourse {

    fun outline(topic: String, material: String, steer: String = ""): CourseOutline {
        val t = topic.ifBlank { "未命名主题" }
        return CourseOutline(
            title = t,
            summary = "围绕「$t」的一节互动课堂：先用问题唤醒经验，再建构核心概念，" +
                "动手仿真验证，游戏与测验巩固，最后用项目把知识用出来。" +
                if (steer.isNotBlank()) {
                    "（附加指令：$steer；本地模板仅记录，接入模型后会真正遵循）"
                } else {
                    ""
                },
            items = listOf(
                OutlineItem(
                    type = SceneType.SLIDE, title = "导入：为什么学「$t」",
                    goal = "目标：能说出一个与「$t」有关的生活问题；活动：先预测再表决；" +
                        "衔接：用悬念引出核心概念；版式：例证；难度：入门",
                ),
                OutlineItem(
                    type = SceneType.SLIDE, title = "核心概念：先抓主干",
                    goal = "目标：能用自己的话说清「$t」的核心；活动：跟随讲解圈出关键词；" +
                        "衔接：承接导入的问题，为导图做准备；版式：概念定义；难度：进阶",
                ),
                OutlineItem(
                    type = SceneType.MINDMAP, title = "知识结构图",
                    goal = "目标：能说清任意两个分支之间的关系；活动：读图并指出联系；" +
                        "衔接：把概念连成网，再去仿真里验证；难度：进阶",
                ),
                OutlineItem(
                    type = SceneType.SIM, title = "动手仿真：调参数看变化",
                    goal = "目标：能通过调参数观察变化规律；活动：先预测、再拖动、后解释；" +
                        "衔接：把抽象概念变成可观察现象；难度：进阶",
                ),
                OutlineItem(
                    type = SceneType.SLIDE, title = "例子与应用：落到实处",
                    goal = "目标：能把「$t」用到一个新情境；活动：对照例子逐条验证要点；" +
                        "衔接：承接仿真结论，为游戏与测验热身；版式：例证；难度：进阶",
                ),
                OutlineItem(
                    type = SceneType.GAME, title = "互动游戏：概念配对",
                    goal = "目标：能准确对应概念与含义；活动：配对并说明理由；" +
                        "衔接：在游戏中巩固，为测验做准备；难度：入门",
                ),
                OutlineItem(
                    type = SceneType.QUIZ, title = "随堂测验",
                    goal = "目标：能独立判断核心概念并说清错因；活动：先独立作答再看解析；" +
                        "衔接：检测理解，暴露误区；难度：挑战",
                ),
                OutlineItem(
                    type = SceneType.PBL, title = "项目实践：把知识用出来",
                    goal = "目标：能综合运用「$t」完成一个小作品；活动：讨论→计划→动手→复盘" +
                        "四阶段推进，每阶段有产出物；衔接：从学会到会用；难度：挑战",
                ),
                OutlineItem(
                    type = SceneType.SLIDE, title = "总结与迁移",
                    goal = "目标：能用一句话讲清本节核心并举新例子；活动：自检清单打勾；" +
                        "衔接：收束全课，指向课后项目；版式：误区；难度：入门",
                ),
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
        val keySentences = keySentences(material)
        val keyTerms = keyTerms(material, keySentences)
        val scenes = outline.items.mapIndexed { index, item ->
            val prevTitle = outline.items.getOrNull(index - 1)?.title.orEmpty()
            val nextTitle = outline.items.getOrNull(index + 1)?.title.orEmpty()
            when (item.type) {
                SceneType.QUIZ -> quizScene(t, item, keySentences)
                SceneType.SIM -> simScene(t, item)
                SceneType.GAME -> gameScene(t, item, keyTerms, keySentences)
                SceneType.PBL -> pblScene(t, item)
                SceneType.MINDMAP -> mindmapScene(t, item, keyTerms)
                SceneType.CODE -> codeScene(t, item)
                SceneType.SLIDE -> slideScene(
                    t, item, index, prevTitle, nextTitle, keySentences, material,
                )
            }
        }
        return Course(
            title = outline.title.ifBlank { t },
            topic = t,
            summary = outline.summary +
                if (steer.isNotBlank() && !outline.summary.contains(steer)) {
                    "（附加指令：$steer；本地模板仅记录，接入模型后会真正遵循）"
                } else {
                    ""
                },
            scenes = scenes,
            source = "本地模板",
            coverSeed = (t.hashCode() and 0x7fffffff) % 100000,
        )
    }

    // ------------------------------------------------------------ 材料织入

    /**
     * 从材料里挑关键句：优先含定义/因果/举例信号词的句子，
     * 保持原文顺序，至多 6 句。没有材料时返回空，模板走通用文案。
     */
    internal fun keySentences(material: String): List<String> {
        val signals = listOf(
            "是指", "指的是", "定义", "因为", "所以", "因此", "例如", "比如",
            "注意", "关键", "核心", "首先", "其次", "最后", "区别", "相同", "不同",
        )
        val sentences = material
            .split('。', '！', '？', '\n')
            .map { it.trim().trim('；', ';', ' ', '　') }
            .filter { it.length in 8..72 }
            .distinct()
        if (sentences.isEmpty()) return emptyList()
        val scored = sentences.mapIndexed { i, s ->
            i to (signals.count { s.contains(it) } * 2 +
                if (s.length in 14..48) 1 else 0)
        }
        val picked = scored.sortedByDescending { it.second }.take(6)
            .map { it.first }.toSet()
        return sentences.filterIndexed { i, _ -> i in picked }
    }

    /** 材料里的术语：优先引号内短语，其次关键句的主语。 */
    internal fun keyTerms(material: String, sentences: List<String>): List<String> {
        val quoted = Regex("[「《“]([^」》”]{2,8})[」》”]")
            .findAll(material).map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }.distinct().take(6).toList()
        if (quoted.size >= 3) return quoted
        val subjects = sentences.mapNotNull { s ->
            val head = s.substringBefore("是指").substringBefore("是")
                .substringBefore("，").trim()
            head.takeIf { it.length in 2..8 }
        }.distinct()
        return (quoted + subjects).distinct().take(6)
    }

    // ------------------------------------------------------------ 各页型

    private fun slideScene(
        topic: String,
        item: OutlineItem,
        index: Int,
        prevTitle: String,
        nextTitle: String,
        keySentences: List<String>,
        material: String,
    ): Scene {
        val role = when {
            item.title.contains("导入") -> "导入"
            item.title.contains("总结") -> "总结"
            item.title.contains("例子") || item.title.contains("应用") -> "应用"
            index == 0 -> "导入"
            else -> "概念"
        }
        val materialLine = keySentences.getOrNull(
            when (role) {
                "导入" -> 0
                "概念" -> 1
                "应用" -> 2
                else -> 3
            },
        ) ?: keySentences.firstOrNull()
        val body: String
        val bullets: List<String>
        val narration: String
        val actions: List<String>
        when (role) {
            "导入" -> {
                body = buildString {
                    append("先别急着记定义。想一个你见过的、和「").append(topic)
                    append("」有关的现象：它为什么会发生？如果条件变了，结果会不会跟着变？")
                    if (materialLine != null) {
                        append("\n材料里有一句关键的话：「").append(materialLine)
                        append("」。带着这句话往下看，验证它到底在说什么。")
                    } else {
                        append("\n这一节我们就追着这个问题走：先猜，再验证，最后能自己讲出来。")
                        append("（本地模板：接入模型后，这里会换成针对主题的情境故事。）")
                    }
                }
                bullets = listOf(
                    "核心：本节只回答一个问题——「$topic」到底是怎么回事",
                    "先预测：把你的猜想说出来，猜错没关系",
                    "注意：看懂讲解不等于掌握，能讲出来才算",
                )
                narration = "同学们好。先想一个和「$topic」有关的现象，你觉得它为什么会发生？" +
                    "把猜想先说出来，这一节我们就是来验证它的。猜错不可怕，可怕的是没有猜想就直接背结论。"
                actions = listOf(
                    "speak:先想一个和「$topic」有关的现象，它为什么会发生？",
                    "board:$topic",
                    "poll:先表决：你对「$topic」的了解程度？|能讲给别人听|大概知道|完全陌生",
                    "highlight:0",
                    "annotate:1:先有猜想，再验证",
                    "timer:20:想一想你的预测",
                    "ask:你的预测是什么？理由呢？",
                )
            }
            "总结" -> {
                body = buildString {
                    append("收束一下：这一节的主线是先提出问题、建构概念、动手验证、")
                    append("再把知识用出来。合上书，用一句话讲清「").append(topic)
                    append("」的核心，再举一个课上没讲过的新例子。")
                    if (materialLine != null) {
                        append("\n回到材料那句关键的话：「").append(materialLine)
                        append("」。现在你能解释它为什么成立了吗？")
                    }
                }
                bullets = listOf(
                    "核心：能用一句话讲清「$topic」",
                    "自检：能举一个新例子，并指出一个易错点",
                    "迁移：把方法用到下一个新问题上",
                )
                narration = "最后总结。抓住主线：问题、概念、验证、应用。" +
                    "课后把项目里程碑做完，下节课我们用三分钟互相讲给对方听。能讲出来，就是真懂了。"
                actions = listOf(
                    "speak:最后总结，抓住问题、概念、验证、应用这条主线。",
                    "highlight:0",
                    "underline:1",
                    "table:阶段|做了什么;导入|提出问题;概念|建构主干;仿真|动手验证;项目|把知识用出来",
                    "summary_card:能讲出来，才算真懂",
                    "discussion_start:这节课你最大的收获是什么？",
                )
            }
            "应用" -> {
                body = buildString {
                    append("把概念落到实处：换一个新情境，「").append(topic)
                    append("」还成立吗？判断时不要凭感觉，逐条对照上一页的要点验证。")
                    if (materialLine != null) {
                        append("\n材料中的说法是：「").append(materialLine)
                        append("」。它在这个新情境里对应哪一步？")
                    } else {
                        append("\n（本地模板：接入模型后，这里会生成针对主题的具体例题与变式。）")
                    }
                }
                bullets = listOf(
                    "例：先找情境里出现了哪个核心概念",
                    "对比：条件变了，结论哪部分跟着变",
                    "注意：别把例子里的巧合当成规律",
                )
                narration = "接着仿真的结论，我们把概念用到新情境里。先找核心概念出现在哪，" +
                    "再看条件变了之后结论怎么变。能迁移，才说明概念真的属于你了。"
                actions = listOf(
                    "speak:把概念用到新情境里，逐条对照验证。",
                    "board:迁移三步",
                    "highlight:0",
                    "arrow:0.12,0.35>0.55,0.55",
                    "annotate:2:巧合不是规律",
                    "ask:这个情境里，核心概念出现在哪一步？",
                )
            }
            else -> {
                body = buildString {
                    if (materialLine != null) {
                        append("材料里这样说：「").append(materialLine).append("」。")
                        append("\n拆开看：先圈出关键词，再问它为什么成立、条件是什么。")
                        append("把这句话用自己的话复述一遍，复述不出来的地方就是还没懂的地方。")
                    } else if (material.isNotBlank()) {
                        append(material.trim().take(420))
                        append("\n（以上为你提供的材料节选；接入模型后会改写成讲解式内容。）")
                    } else {
                        append("先抓主干，再补细节。学「").append(topic)
                        append("」时，先问三件事：它是什么、为什么成立、什么时候不成立。")
                        append("\n（本地模板：接入模型后，这里会生成针对主题的定义、例子与辨析。）")
                    }
                }
                bullets = listOf(
                    "核心：先用一句话说清「$topic」是什么",
                    "为什么：它成立的原因和条件",
                    "注意：最容易混淆或记反的地方",
                    "例：一个能立刻想到的具体例子",
                )
                narration = buildString {
                    if (prevTitle.isNotBlank()) {
                        append("接着上一页「").append(prevTitle).append("」，")
                    }
                    append("我们来抓主干。先用一句话说清它是什么，再追问为什么成立、")
                    append("什么时候不成立。三个问题答顺了，细节自然有地方放。")
                    if (nextTitle.isNotBlank()) {
                        append("下一页「").append(nextTitle).append("」会把这些概念连起来。")
                    }
                }
                actions = listOf(
                    "speak:先抓主干：它是什么、为什么成立、什么时候不成立。",
                    "board:${item.title.take(12)}",
                    "highlight:0",
                    "underline:1",
                    "zoom:0@1.8",
                    "annotate:2:这里最容易记反",
                    "spotlight:3",
                    "ask:用一句话说，它是什么？",
                )
            }
        }
        return Scene(
            type = item.type,
            title = item.title,
            body = body,
            bullets = bullets,
            narration = narration,
            whiteboard = listOf("text:${item.title.take(14)}", "shape:rect"),
            actions = actions,
        )
    }

    private fun quizScene(
        topic: String,
        item: OutlineItem,
        keySentences: List<String>,
    ): Scene {
        val materialQuestion = keySentences.firstOrNull()?.let { sentence ->
            QuizQuestion(
                kind = "JUDGE",
                prompt = "判断：材料中关于「$topic」的这句说法是准确的——「$sentence」。",
                options = listOf("正确", "错误"),
                answer = listOf(0),
                explanation = "这句来自你提供的材料原文。判断题先核对出处与条件，" +
                    "再看程度词有没有被偷换；记住：原文对照是最稳的判据。",
            )
        }
        val questions = listOfNotNull(
            QuizQuestion(
                kind = "SINGLE",
                prompt = "学习「$topic」时，最有效的第一步是？",
                options = listOf(
                    "直接背诵所有结论",
                    "先建立整体结构再填细节",
                    "跳过不懂的地方往后看",
                    "只看例题的答案",
                ),
                answer = listOf(1),
                explanation = "选「直接背结论」的同学多半觉得背下来就是学会了；" +
                    "但没有结构，细节无处安放，很快就会忘。正确思路是先有主干再补细节；" +
                    "记住：结构先行，细节随后。",
            ),
            QuizQuestion(
                kind = "MULTI",
                prompt = "关于「掌握了「$topic」」，下列哪些说法成立？（多选）",
                options = listOf(
                    "能合上书用自己的话讲出来",
                    "能举一个课上没讲过的新例子",
                    "看讲解时觉得都懂了",
                    "能指出一个常见误区并说明错因",
                ),
                answer = listOf(0, 1, 3),
                explanation = "逐项看：能复述、能举新例、能辨误区，都是真掌握的证据；" +
                    "「看时都懂」只是识别，合上书往往讲不出来。记住：输出检验输入。",
            ),
            materialQuestion ?: QuizQuestion(
                kind = "JUDGE",
                prompt = "判断：只要看懂讲解，就等于掌握了「$topic」。",
                options = listOf("正确", "错误"),
                answer = listOf(1),
                explanation = "错在把「看懂」等同于「掌握」。看懂是识别，掌握需要能独立" +
                    "复述与应用；记住：合上书能讲出来，才算真懂。",
            ),
            QuizQuestion(
                kind = "FILL",
                prompt = "填空：把所学用到新情境中解决问题的能力，叫做____。",
                fillAnswer = "迁移",
                explanation = "答案是「迁移」。填空先想它在学习链条中的位置：理解之后是应用，" +
                    "应用到新情境就是迁移；记住：会迁移，才算学会。",
            ),
        )
        return Scene(
            type = item.type,
            title = item.title,
            body = "先独立作答，再看解析。解析会讲清每个错项错在哪——" +
                "错因比分数更重要。（题目由本地模板生成，接入模型后会按主题出题。）",
            bullets = listOf(
                "基础题先稳住，挑战题留到最后",
                "拿不准时先排除明显错误的选项",
            ),
            narration = "来做个小测验。先独立想，提交之后我们一起看解析。" +
                "错在哪里、为什么错，比对了几道更重要。",
            actions = listOf(
                "speak:来做个小测验，先独立想，再提交看解析。",
                "poll:先表决一下：你觉得自己掌握了吗？|掌握了|有点模糊|还没懂",
                "timer:30:先独立思考，再作答",
                "quiz_prompt:四道题，由易到难，混合单选、多选、判断与填空",
                "pause:2",
                "ask:先独立想一想，你的答案是什么？",
            ),
            questions = questions,
        )
    }

    private fun simScene(topic: String, item: OutlineItem): Scene {
        val kind = localSimKind(topic)
        val guidance = when (kind) {
            "projectile" -> "改变初速度与角度，观察射程与最高点。先预测哪个角度射程最大，再拖动验证。"
            "probability" -> "改变概率参数，观察分布形状如何变化。先预测峰值会往哪边移，再拖动验证。"
            "pendulum" -> "改变摆长与摆角，观察周期如何变化。先预测摆长变长时周期变长还是变短，再验证。"
            "wave" -> "改变振幅与波长，观察波形如何变化。先预测振幅变大时波形哪里变、哪里不变。"
            "circuit" -> "改变电压与电阻，观察电流如何变化。先预测电阻加倍时电流会怎样，再拖动验证。"
            "energy" -> "改变高度与速度，观察动能与势能如何转化。先预测最高点时哪种能量最大。"
            "cube3d" -> "拖动旋转几何体，观察每个面的朝向与明暗。先预测转到背面时哪个面会消失。"
            "molecule3d" -> "拖动旋转分子，观察球棍模型的空间排布。先预测从背面看时原子位置如何变化。"
            "terrain3d" -> "拖动旋转地形，观察高低起伏与坡面朝向。先预测哪一侧坡度更陡，再旋转验证。"
            else -> "拖动滑杆改变参数，观察曲线如何变化。先预测，再验证，猜错了正好看看为什么。"
        }
        return Scene(
            type = item.type,
            title = item.title,
            body = if (kind == "function") {
                SimDsl.embed(guidance, SimDsl.quadraticJson())
            } else {
                guidance
            },
            bullets = listOf(
                "预测：动手前先说出你猜的结果和理由",
                "观察：一次只改一个参数，盯住变化",
                "解释：结果和预测一致吗？不一致说明什么",
            ),
            narration = "我们来动手试一试。先猜一猜参数变大时会发生什么，把预测说出来，" +
                "再拖动滑杆验证。一次只改一个参数，不然分不清是谁的功劳。",
            simKind = if (kind == "function") SimDsl.KIND else kind,
            whiteboard = listOf("text:先预测，再验证", "shape:arrow"),
            actions = listOf(
                "speak:我们来动手试一试，先猜再验证。",
                "board:先预测，再验证",
                "poll:先表决：参数变大时，结果会？|变大|变小|不变",
                "timer:20:先预测，再拖动滑杆验证",
                "highlight:1",
                "ask:你预测对了吗？和结果差在哪？",
            ),
        )
    }

    private fun gameScene(
        topic: String,
        item: OutlineItem,
        keyTerms: List<String>,
        keySentences: List<String>,
    ): Scene {
        // 有材料术语时，配对来自材料本身；否则用学习概念配对兜底。
        val fromMaterial = keyTerms.mapNotNull { term ->
            val sentence = keySentences.firstOrNull { it.contains(term) && it != term }
                ?: return@mapNotNull null
            val right = sentence.replace(term, "它").take(26)
            if (right.isBlank() || right == term) null else "$term=$right"
        }.distinctBy { it.substringBefore('=') }
            .distinctBy { it.substringAfter('=') }
        val generic = listOf(
            "核心概念=本节最关键的定义",
            "关键方法=解决问题的步骤",
            "典型例子=把概念落到具体情境",
            "常见误区=最容易混淆的地方",
            "实际应用=在生活中用出来",
        )
        val pairs = (fromMaterial + generic)
            .distinctBy { it.substringBefore('=') }
            .distinctBy { it.substringAfter('=') }
            .take(5)
        return Scene(
            type = item.type,
            title = item.title,
            body = "把左边和右边一一配对。先配最有把握的一对，剩下的用排除法；" +
                "全部配对成功才算过关。" +
                if (fromMaterial.isEmpty()) {
                    "（配对由本地模板生成，接入模型后会按「$topic」的概念出题。）"
                } else {
                    "配对来自你提供的材料。"
                },
            bullets = listOf(
                "先配最有把握的，再排除",
                "配完想一想：每一对为什么能对上",
            ),
            narration = "来玩个配对游戏。先找最有把握的一对，再逐个排除。" +
                "配对不是猜，配完要能说出为什么它们是一对。",
            gamePairs = pairs,
            actions = listOf(
                "speak:来玩个配对游戏，把左右两边对上号。",
                "pause:2",
                "ask:哪一对你最有把握？先配它。",
                "discussion_start:哪一对最难配？为什么？",
            ),
        )
    }

    private fun pblScene(topic: String, item: OutlineItem): Scene = Scene(
        type = item.type,
        title = item.title,
        body = "用一个小项目把「$topic」用出来：做一个能展示给别人看的作品" +
            "（讲解卡、演示、模型或小程序都可以），按讨论→计划→动手→复盘四阶段推进。" +
            "评价标准：别人看完能说清核心概念，你能讲清自己的取舍。",
        bullets = listOf(
            "产出物：一个能当场展示的作品",
            "约束：先做最小可用版本，再迭代",
            "验收：别人能复述，你能讲清取舍",
        ),
        narration = "最后做个小项目。先讨论定目标，再计划搭骨架，动手做出来，最后复盘讲给别人听。" +
            "不要追求完美，先做出能展示的版本。",
        pblStage = 0,
        milestones = listOf(
            Milestone(
                title = "讨论：定目标",
                detail = "一句话写清要做出什么、给谁看，列出疑问；产出：目标句与疑问清单",
            ),
            Milestone(
                title = "计划：搭骨架",
                detail = "列出主要部分、先后顺序与分工；产出：可勾选的步骤清单",
            ),
            Milestone(
                title = "动手：做出来",
                detail = "完成最小可用版本，边做边记录问题；验收：能当场演示一遍",
            ),
            Milestone(
                title = "复盘：讲给别人听",
                detail = "用三分钟讲清原理与取舍；产出：改进点清单与一句总结",
            ),
        ),
        actions = listOf(
            "speak:最后做个小项目，按四阶段推进。",
            "board:讨论 → 计划 → 动手 → 复盘",
            "table:阶段|产出物;讨论|目标句;计划|步骤清单;动手|可演示版本;复盘|改进点清单",
            "discussion_start:先讨论：我们要做出什么？给谁看？",
            "timer:60:讨论一分钟，定下目标句",
        ),
    )

    private fun mindmapScene(
        topic: String,
        item: OutlineItem,
        keyTerms: List<String>,
    ): Scene {
        val branches = (keyTerms.map { it.take(10) } +
            listOf("核心概念", "关键方法", "典型例子", "常见误区", "实际应用"))
            .distinct().filter { it != topic }.take(6)
        return Scene(
            type = item.type,
            title = item.title,
            body = "中心是「$topic」，四周是关键分支。读图任务：任意挑两个分支，" +
                "说出它们之间的关系——是组成、因果，还是应用？说不出的关系就是还没连上的地方。",
            bullets = listOf(
                "任务：挑两个分支，说清它们的关系",
                "注意：孤立的点容易忘，关系能帮你推回来",
            ),
            narration = "把刚才的概念连成一张网。孤立的点容易忘，记住关系之后，" +
                "忘了细节也能推回来。试着说出任意两个分支之间的关系。",
            mindNodes = listOf(topic.take(12)) + branches,
            actions = listOf(
                "speak:把刚才的概念连成一张网。",
                "board:${topic.take(12)}",
                "shape:circle",
                "highlight:0",
                "ask:任意两个分支之间有什么关系？",
                "discussion_start:哪个分支和中心关系最紧？为什么？",
            ),
        )
    }

    private fun codeScene(topic: String, item: OutlineItem): Scene = Scene(
        type = item.type,
        title = item.title,
        body = "先预测输出，再运行验证。阅读代码时先看输入输出，再看中间步骤；" +
            "预测和实际不一样的地方，就是最值得看的地方。",
        bullets = listOf(
            "先预测：运行前写下你猜的输出",
            "再对照：不一样的地方逐行找原因",
            "改一改：换个参数，结果如何变",
        ),
        narration = "我们逐行看这段代码。运行之前先猜输出，猜完再运行对照。" +
            "注意每一步在解决什么问题，而不是背下每一行。",
        code = "# 把学习「${pythonComment(topic)}」拆成步骤\n" +
            "steps = [\"提出问题\", \"建构概念\", \"动手验证\", \"迁移应用\"]\n" +
            "for i in range(len(steps)):\n" +
            "    print(f\"第{i + 1}步：{steps[i]}\")\n" +
            "print(f\"共{len(steps)}步，缺一步都不完整\")",
        codeLanguage = "python",
        actions = listOf(
            "speak:我们逐行看这段代码，先猜输出再运行。",
            "board:先看输入输出，再看中间步骤",
            "code_highlight:2",
            "code_highlight:3",
            "timer:15:先预测输出是什么",
            "ask:运行前先猜一猜，输出是什么？",
        ),
    )

    /** Escape [text] for embedding inside a Python comment line. */
    private fun pythonComment(text: String): String =
        text.replace("\n", " ").replace("\r", " ").take(24)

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
     * clearly labelled. Understands 精简/详细/例子/误区/串场 style instructions;
     * anything else is recorded as a note rather than faked.
     */
    fun localRewrite(scene: Scene, instruction: String): Scene {
        val note = "（本地改写：未接入模型，按「$instruction」做了结构化调整）"
        val core = scene.bullets.firstOrNull()?.substringAfter("：")?.trim()
            ?.ifBlank { null } ?: scene.title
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
            instruction.contains("误区") || instruction.contains("易错") ||
                instruction.contains("反例") -> scene.copy(
                bullets = (scene.bullets +
                    "注意：把「$core」说反或漏掉条件，是最常见的错法").distinct().take(6),
                actions = scene.actions +
                    "poll:先表决：把结论反过来说，还成立吗？|成立|不成立|看条件",
                narration = scene.narration +
                    "这里最容易错：把结论说反，或者漏掉成立的条件。我们用一个反例来检验。" + note,
            )
            instruction.contains("串场") || instruction.contains("过渡") ||
                instruction.contains("衔接") -> scene.copy(
                narration = "接着上一页的认识，我们来看「${scene.title}」。" +
                    scene.narration + "带着这一页的结论，我们进入下一页。" + note,
            )
            instruction.contains("提问") || instruction.contains("互动") ||
                instruction.contains("讨论") -> scene.copy(
                actions = scene.actions + listOf(
                    "poll:先表决：这一页你跟上了吗？|跟上了|有点模糊|没跟上",
                    "discussion_start:「${scene.title}」里最关键的一步是哪一步？为什么？",
                ),
                narration = scene.narration + "先停一下，和同桌讨论：最关键的一步是哪一步？" + note,
            )
            instruction.contains("详细") || instruction.contains("展开") ||
                instruction.contains("多讲") -> scene.copy(
                bullets = (scene.bullets + listOf(
                    "为什么：这个结论成立的前提是什么",
                    "对比：如果条件变了，结果会怎样变",
                )).distinct().take(6),
                body = scene.body +
                    "\n再往深想一层：结论成立靠的是什么条件？条件变了，结论哪部分跟着变、哪部分不变？",
                narration = scene.narration +
                    "我们再展开讲一讲背后的原因：先看前提，再看条件变化时会发生什么。" + note,
            )
            instruction.contains("例子") || instruction.contains("举例") -> scene.copy(
                bullets = (scene.bullets +
                    "例：把「$core」放到日常情境里，先找它出现在哪一步").distinct().take(6),
                body = scene.body +
                    "\n举个例子：找一个你见过的日常情境，逐条对照上面的要点，" +
                    "看核心概念出现在哪一步、条件变了会怎样。",
                narration = scene.narration +
                    "举个生活中的例子来体会一下：先找核心概念出现在哪一步，再对照要点验证。" + note,
            )
            // 简单先于难：「改简单点，不要太难」contains 难 but asks for easier.
            instruction.contains("简单") || instruction.contains("易懂") ||
                instruction.contains("通俗") -> scene.copy(
                body = SimDsl.extractJson(scene.body)?.let { json ->
                    SimDsl.embed("用一句话说：$core", json)
                } ?: "用一句话说：$core。先记住这一句，细节慢慢补。",
                bullets = scene.bullets.take(3),
                narration = "我们放慢一点，用最简单的话再讲一遍：$core。" + note,
            )
            instruction.contains("难") || instruction.contains("挑战") -> scene.copy(
                bullets = (scene.bullets +
                    "挑战：自己推导一遍，并想想有没有反例").distinct().take(6),
                actions = scene.actions + "timer:60:挑战：独立推导一遍",
                narration = scene.narration +
                    "加一个挑战：合上书自己推导一遍，再想想有没有反例能推翻它。" + note,
            )
            else -> scene.copy(
                body = (scene.body + "\n" + note).trim(),
                narration = scene.narration + note,
            )
        }
    }

    /**
     * Scripted classmate discussion, labelled as local script in the UI.
     * Six turns with a misconception and a peer correction, anchored to
     * the scene's own title and first bullet; wording rotates by scene
     * so consecutive pages do not sound identical.
     */
    fun localDiscussion(scene: Scene): List<Pair<String, String>> {
        val core = scene.bullets.firstOrNull()?.substringAfter("：")?.trim()
            ?.take(24)?.ifBlank { null } ?: scene.title
        val variant = (scene.id.hashCode() and 0x7fffffff) % 3
        val openers = listOf(
            "老师，「${scene.title}」里最关键的一步是哪一步呀？",
            "我有点好奇，「${scene.title}」为什么要这样讲？",
            "这一页我最想弄清的是：核心到底是哪一句？",
        )
        val lifeLines = listOf(
            "这个好像能联系到生活里的例子，我想到一个！",
            "我平时就见过类似的情况，原来是这个道理。",
            "把它想成日常小事，一下子就好懂了。",
        )
        val misconceptions = listOf(
            "等等，把结论反过来说是不是也成立？",
            "我先记下结论，但总觉得漏了什么条件。",
            "如果条件变了，这个结论还靠得住吗？",
        )
        val corrections = listOf(
            "反过来就不成立啦，关键在「$core」这个条件。",
            "漏的是前提——先看「$core」成立的条件。",
            "条件变了结论会跟着变，所以要盯住「$core」。",
        )
        val transfers = listOf(
            "那换个新情境，我也能用同样的方法判断了。",
            "下次遇到类似问题，我先找核心再验证。",
            "我能用这个方法给同桌讲一遍了。",
        )
        val closers = listOf(
            "归纳一下：先抓核心，再看条件。还有个疑问留到测验验证。",
            "所以顺序是预测、验证、解释。我先这样记，测验见分晓。",
            "结论记下了，反例也想过了。剩下的问题做项目时再试。",
        )
        return listOf(
            "小满" to openers[variant],
            "团团" to lifeLines[variant],
            "阿澈" to misconceptions[variant],
            "小满" to corrections[variant],
            "团团" to transfers[variant],
            "阿澈" to closers[variant],
        )
    }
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
                body = "把球抛向空中，它的高度随时间变化的轨迹是一条抛物线。" +
                    "今天我们用二次函数精确描述它，并找到最高点。\n" +
                    "先猜一猜：球在最高点时，速度是变快、变慢，还是恰好为零？",
                bullets = listOf(
                    "核心：抛物线是二次函数的图像",
                    "例：最高点对应函数的最大值",
                    "注意：系数决定开口方向与宽窄",
                ),
                formula = "y = ax² + bx + c (a ≠ 0)",
                narration = "同学们好。把一颗球抛出去，它先上升、到最高点、再落下。" +
                    "这条轨迹，就是我们今天的主角——抛物线。先猜一猜，最高点出现在哪里？",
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
                body = "配方可以把一般式化为顶点式，顶点坐标和对称轴一目了然。\n" +
                    "就像把散乱的账目整理成一张表：式子一变，最值的位置自己就跳出来了。",
                bullets = listOf(
                    "核心：对称轴 x = -b/(2a)",
                    "为什么：顶点纵坐标就是最值",
                    "对比：a > 0 开口向上，有最小值",
                    "对比：a < 0 开口向下，有最大值",
                ),
                formula = "y = a(x - h)² + k，顶点 (h, k)",
                narration = "接着导入里那颗球，最高点到底在哪？关键一步是配方。" +
                    "化成顶点式之后，最高点或最低点的位置直接写在式子里，不用再猜。",
                whiteboard = listOf("text:顶点 (h, k)", "shape:circle"),
                actions = listOf(
                    "speak:关键一步是配方，顶点的位置直接写在式子里。",
                    "board:顶点 (h, k)",
                    "highlight:0",
                    "circle:1",
                    "table:形式|直接读出什么;一般式|对称轴 x = -b/(2a);顶点式|顶点与最值",
                    "annotate:2:先看 a 的符号",
                    "ask:a 为负时，顶点是最高点还是最低点？",
                ),
            ),
            Scene(
                type = SceneType.MINDMAP,
                title = "知识结构图",
                body = "二次函数的知识网络：表达式、图像、性质与应用互相印证。" +
                    "挑两个分支，说说它们之间的关系。",
                bullets = listOf(
                    "任务：挑两个分支，说清它们的关系",
                    "注意：式子决定图像，图像读出性质",
                ),
                narration = "把概念连成网：式子决定图像，图像读出性质，性质解决应用问题。" +
                    "接下来去仿真里亲手验证这张网。",
                mindNodes = listOf("二次函数", "一般式与顶点式", "抛物线图像", "对称轴与顶点", "最值问题", "实际应用"),
                actions = listOf(
                    "speak:把概念连成网，关系比孤立的点更重要。",
                    "board:二次函数",
                    "shape:circle",
                    "highlight:0",
                    "ask:表达式和图像之间是什么关系？",
                ),
            ),
            Scene(
                type = SceneType.SIM,
                title = "仿真：调一调 a、b、c",
                body = SimDsl.embed(
                    "拖动滑杆改变系数，观察抛物线开口、位置如何变化。先预测，再验证。",
                    SimDsl.quadraticJson(),
                ),
                bullets = listOf(
                    "预测：a 变大时开口变宽还是变窄",
                    "观察：一次只改一个系数",
                    "解释：顶点标记跟着谁移动",
                ),
                narration = "现在动手。先猜：a 变大，抛物线会变宽还是变窄？猜完再拖动滑杆验证。" +
                    "一次只改一个系数，不然分不清是谁的功劳。",
                simKind = SimDsl.KIND,
                actions = listOf(
                    "speak:现在动手，先猜再验证。",
                    "poll:先表决：a 变大时开口会？|变宽|变窄|不变",
                    "timer:20:先预测 a 变大时开口如何变",
                    "highlight:1",
                    "ask:你预测对了吗？",
                ),
                whiteboard = listOf("text:先预测，再验证"),
            ),
            Scene(
                type = SceneType.SIM,
                title = "仿真：抛体运动",
                body = "改变初速度与角度，观察射程与最高点。角度 45° 时射程最大，想想为什么。",
                bullets = listOf(
                    "预测：哪个角度射程最大",
                    "观察：最高点与射程如何此消彼长",
                    "解释：轨迹为什么是抛物线",
                ),
                narration = "把函数放回物理：初速度和角度共同决定轨迹。" +
                    "试着找到射程最大的角度，再想想它为什么不是 60°。",
                simKind = "projectile",
                actions = listOf(
                    "speak:把函数放回物理，找一找射程最大的角度。",
                    "timer:20:先预测射程最大的角度",
                    "highlight:1",
                    "ask:为什么不是角度越大射程越远？",
                ),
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
                body = "把左边的式子或概念和右边的含义一一配对，全部配对成功才算过关。" +
                    "先配最有把握的一对，再用排除法。",
                bullets = listOf(
                    "先配最有把握的，再排除",
                    "注意：顶点式与一般式不要混",
                ),
                narration = "来玩个配对游戏。先找最有把握的一对，再逐个排除。" +
                    "配完想一想，每一对为什么能对上。",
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
                    "discussion_start:哪一对最容易配错？为什么？",
                ),
            ),
            Scene(
                type = SceneType.QUIZ,
                title = "随堂测验",
                body = "独立作答后提交，查看解析。解析会讲清每个错项错在哪。",
                bullets = listOf(
                    "基础题先稳住，挑战题留到最后",
                    "拿不准时先排除明显错误的选项",
                ),
                narration = "小测验时间。先独立想，再提交看解析。错在哪里比对了几道更重要。",
                actions = listOf(
                    "speak:小测验时间，先独立想，再提交看解析。",
                    "quiz_prompt:四道题，混合单选、多选、判断与填空",
                    "timer:60:独立作答，挑战题留到最后",
                    "pause:2",
                ),
                questions = listOf(
                    QuizQuestion(
                        kind = "SINGLE",
                        prompt = "抛物线 y = 2(x - 1)² + 3 的顶点是？",
                        options = listOf("(-1, 3)", "(1, -3)", "(1, 3)", "(2, 3)"),
                        answer = listOf(2),
                        explanation = "选 (-1, 3) 的同学多半把 h 的符号看反了；" +
                            "顶点式 y = a(x-h)²+k 的顶点是 (h, k)，这里 h=1、k=3。" +
                            "记住：括号里减几，横坐标就是几。",
                    ),
                    QuizQuestion(
                        kind = "MULTI",
                        prompt = "关于 y = -x² + 2x，下列说法正确的有？（多选）",
                        options = listOf("开口向下", "对称轴 x = 1", "最大值是 1", "与 x 轴无交点"),
                        answer = listOf(0, 1, 2),
                        explanation = "逐项看：a<0 开口向下；对称轴 x=1；顶点 (1,1) 最大值 1；" +
                            "与 x 轴交于 0 和 2，所以「无交点」错。记住：多选逐项验算，不靠感觉。",
                    ),
                    QuizQuestion(
                        kind = "JUDGE",
                        prompt = "判断：a 的绝对值越大，抛物线开口越宽。",
                        options = listOf("正确", "错误"),
                        answer = listOf(1),
                        explanation = "错在「越宽」。|a| 越大，相同 x 下 y 变化越快，开口越窄。" +
                            "记住：a 管陡峭程度，绝对值越大越陡、越窄。",
                    ),
                    QuizQuestion(
                        kind = "FILL",
                        prompt = "填空：y = x² - 4x + 3 的对称轴是 x = ____。",
                        fillAnswer = "2",
                        explanation = "x = -b/(2a) = 4/2 = 2。填空先写公式再代入，" +
                            "注意 b 是 -4，负负得正；记住：先公式，后数字。",
                    ),
                ),
            ),
            Scene(
                type = SceneType.CODE,
                title = "代码：求顶点",
                body = "把公式写成函数，输入系数输出顶点坐标。先预测输出，再运行验证。",
                bullets = listOf(
                    "先预测：vertex(1, -4, 3) 输出什么",
                    "注意：a 不能为零这个前提",
                    "改一改：换一组系数再验证",
                ),
                narration = "把数学公式翻译成代码，注意 a 不能为零这个前提。" +
                    "运行之前先猜输出，猜完再对照。",
                code = "def vertex(a, b, c):\n    h = -b / (2 * a)\n    k = a * h * h + b * h + c\n    return [h, k]\n\nprint(vertex(1, -4, 3))\nfor a in [1, 2, -1]:\n    print(a, vertex(a, -4, 3))",
                codeLanguage = "python",
                actions = listOf(
                    "speak:我们逐行看这段代码，注意 a 不能为零。",
                    "code_highlight:2",
                    "code_highlight:3",
                    "timer:15:先预测输出是什么",
                    "ask:运行前先猜一猜，输出是什么？",
                ),
            ),
            Scene(
                type = SceneType.PBL,
                title = "项目：设计一次投篮分析",
                body = "用二次函数分析一次投篮：记录出手高度、角度与命中情况，建立模型并汇报。" +
                    "按讨论→计划→动手→复盘四阶段推进。评价标准：模型能预测落点，汇报能讲清误差来源。",
                bullets = listOf(
                    "产出物：一个能预测落点的抛物线模型",
                    "约束：数据来自真实记录，不编造",
                    "验收：预测与实际对照，误差有解释",
                ),
                narration = "最后做项目。把今天的函数用在真实投篮上，按讨论、计划、动手、复盘四阶段一步步推进。",
                pblStage = 0,
                milestones = listOf(
                    Milestone(title = "讨论：采集什么数据", detail = "商量记录出手点与最高点的大致坐标；产出：数据记录表"),
                    Milestone(title = "计划：建立模型", detail = "用三点确定抛物线方程，定好分工；产出：模型方程草稿"),
                    Milestone(title = "动手：预测验证", detail = "预测落点并与实际比较；验收：误差有记录有解释"),
                    Milestone(title = "复盘：汇报", detail = "三分钟讲清模型与误差来源；产出：改进点清单"),
                ),
                actions = listOf(
                    "speak:最后做项目，按四阶段推进。",
                    "board:讨论 → 计划 → 动手 → 复盘",
                    "table:阶段|产出物;讨论|数据记录表;计划|模型方程;动手|预测对照;复盘|改进点清单",
                    "discussion_start:先讨论：我们要记录哪些数据？",
                ),
            ),
            Scene(
                type = SceneType.SLIDE,
                title = "总结与迁移",
                body = "二次函数的核心是顶点：式子、图像、应用都围绕它展开。下次遇到最值问题，先想顶点。",
                bullets = listOf(
                    "核心：顶点式直接读最值",
                    "为什么：对称轴 x = -b/(2a)",
                    "迁移：仿真验证猜想，测验检验理解",
                ),
                narration = "总结一句：抓住顶点，就抓住了二次函数。" +
                    "下课后完成项目里程碑，我们下节课见。",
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
