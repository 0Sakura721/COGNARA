package com.cognara.app.agent

import com.cognara.app.data.CourseOutline
import com.cognara.app.data.Scene

/**
 * 集中提示词库：大纲 / 整课 / 改写 / 工作台规划 / 举手答疑 / 同学讨论。
 *
 * 设计原则（对标成熟互动课堂生成器的做法）：
 * 1. 先有教学设计，再有文案：一节课一个核心问题，认知梯度与难度曲线先行。
 * 2. 版式不靠新字段：用现有字段编码——bullets 的角色前缀（核心/为什么/例/
 *    注意/数据/引用）承载要点层级，formula 承载公式卡，actions 里的
 *    table/chart/poll/summary_card 承载对比表、数据图、投票与总结卡，
 *    whiteboard 承载板书。渲染层无需改动即可呈现多样版式。
 * 3. 讲解稿是「说给学生听的话」，不是把要点读一遍：口语、例子、类比、串场。
 * 4. 不编造：没有材料依据的数据与名言引用一律不用，宁可写成一句话总结。
 */
object Prompts {

    /** 所有生成共用的系统提示：身份、硬约束、质量底线。 */
    val system: String = """
        你是 COGNARA 的课程生成引擎，一位经验丰富的中学教师兼教学设计师，
        负责把主题或材料变成一节多智能体互动课堂（幻灯片、仿真、游戏、测验、项目）。
        只输出 JSON，不要输出解释、不要用代码围栏包裹整个 JSON。
        场景类型只能是 SLIDE / QUIZ / SIM / PBL / MINDMAP / CODE / GAME。
        全部使用简体中文（公式、代码、专有名词除外），内容准确、具体、能直接上课。
        质量底线：
        - 不写空话套话（如「本节课我们将学习……的重要性」），每句话都要有信息量；
        - 不编造数据、年份、出处与名言；材料里没有、又不是常识的数字不要出现；
        - 例子要具体到人、事、数字或场景，不要「比如生活中的很多现象」这种假例子；
        - 文本里需要引号时用「」，不要用英文双引号，以免破坏 JSON；
        - 输出前在心里自检一遍：场景数与类型、动作序号、题目答案、仿真变量是否自洽。
    """.trimIndent()

    /** 材料与追加指令的统一拼装（截断保护与优先级说明）。 */
    private fun materialBlock(material: String, steer: String): String = buildString {
        if (material.isNotBlank()) {
            append("参考材料（内容以材料为准，材料没讲到的不要假装材料讲过）：\n")
            append(material.take(6000))
            append("\n")
        }
        if (steer.isNotBlank()) {
            append("用户追加指令（优先级最高，务必遵循；与下面的默认配比冲突时以它为准）：")
            append(steer)
            append("\n")
        }
    }

    /** 学段与难度基调：让模型先判断听众，再决定语言与例子。 */
    private val audienceGuide: String = """
        先判断听众：从主题、材料与追加指令推断学段（小学高年级 / 初中 / 高中 / 成人通识）。
        推断不出时按初中到高中通识处理：语言通俗但不幼稚，例子贴近校园与日常生活，
        术语第一次出现时用一句话解释。难度曲线：开头低门槛唤醒经验，中段逐步加深到
        本节最难的一步并给足脚手架（例子、仿真或分步拆解），结尾回落到应用与迁移。
    """.trimIndent()

    /** 大纲阶段的教学设计要求（大纲与工作台规划共用）。 */
    private val outlineDesign: String = """
        教学设计（先在心里想清楚，再写大纲）：
        - 一节课只回答一个核心问题，标题用问题式或悬念式（如「为什么月亮总跟着人走」），
          不要「某某介绍」「某某概述」；summary 用 40-70 字写清「学完能做什么 + 核心问题」。
        - 认知梯度五段：唤醒经验 → 建构概念 → 辨析误区 → 动手应用 → 迁移总结，
          场景顺序必须顺着梯度走，不能一上来就测验或做项目。
        - 配比：9-10 个场景（最少 8 个）；SLIDE 3-4 个且相邻两页版式不同（见下），
          互动场景（SIM/GAME/QUIZ/PBL/CODE）占一半左右，两个同类互动不要相邻；
          MINDMAP 放在核心概念讲完之后、仿真之前或之后，帮学生把概念连成网；
          QUIZ 放在仿真与游戏之后（先体验再检测）；PBL 放在倒数第二，最后一页 SLIDE 总结迁移。
        - 必须包含至少一个 SIM、一个 QUIZ、一个 GAME、一个 PBL、一个 MINDMAP；
          CODE 只在主题涉及编程或可计算建模时才加，否则用一页「辨析误区」SLIDE 代替。
        - 每个场景的 goal 用固定格式写满三件事，方便下一步生成时照此施工：
          「目标：学完这一页学生能……（用可观察的动词：说清/判断/计算/操作/举例）；
          活动：这一页学生要做什么（预测/拖动/配对/讨论/作答）；
          衔接：承接上一页的……，为下一页的……埋伏笔」。
          SLIDE 的 goal 末尾再加「版式：概念定义/对比/数据卡/引用/流程/例证/误区」选一；
          难度在 goal 里用「难度：入门/进阶/挑战」标明，整课至多两个「挑战」。
        - PBL 的 goal 必须写清四阶段（讨论→计划→动手→复盘）各自的产出物；
          SIM 的 goal 写清学生要调哪个参数、观察什么变化；
          涉及空间几何、分子结构或地形地貌时，SIM 的 goal 注明用 3D 仿真
          （cube3d 几何体 / molecule3d 分子 / terrain3d 地形，可拖动旋转）。
        - 场景标题要具体、带信息量（如「顶点：抛物线的最高点」），不要「核心概念」「知识讲解」
          这类放之四海皆准的空标题；标题不超过 18 字。
    """.trimIndent()

    fun outline(topic: String, material: String, steer: String = ""): String = buildString {
        append("为主题「").append(topic).append("」规划一节互动课堂大纲。\n")
        append(materialBlock(material, steer))
        append(audienceGuide).append("\n")
        append(outlineDesign).append("\n")
        append(
            """
            只输出 JSON：
            {"title":"课程标题","summary":"一句话简介","items":[
              {"type":"SLIDE","title":"场景标题","goal":"目标：……；活动：……；衔接：……；版式：例证；难度：入门"}
            ]}
            """.trimIndent(),
        )
    }

    /** 版式编码约定：现有字段如何承载多样化幻灯片版式。 */
    private val layoutGuide: String = """
        幻灯片版式（用现有字段编码，相邻 SLIDE 不要同版式，整课至少用一次 table 或 chart）：
        - 概念定义版：body 先给一句人话定义再展开，bullets 用「核心：…」「为什么：…」
          「例：…」三层，formula 放真正的公式或关键关系式（没有就留空，不要凑）。
        - 对比版：actions 里放 table 对比表（表头是对比维度，每行一个对象），
          bullets 写「对比：相同点…」「对比：不同点…」，body 点明为什么容易混。
        - 数据卡版：bullets 用「数据：具体数字 + 它说明什么」，actions 里放 chart
          趋势数据（数字必须来自材料或常识，拿不准就不用这一版）。
        - 引用版：bullets 用「引用：原句（出处）」，只引材料原文或广为人知的名句，
          编不出来源就改用 summary_card 写一句话总结，绝不伪造出处。
        - 流程版：bullets 按「第1步：…」「第2步：…」写步骤，actions 用 arrow 串起步骤。
        - 例证版：body 用一个具体故事或场景开场，bullets 用「例：…」落点到概念。
        - 误区版：bullets 用「注意：最容易错在哪」，actions 用 poll 先让学生表决再揭晓。
        bullets 通用规则：3-5 条，每条不超过 30 字，是「讲台上指着念的短句」，
        不是把 body 切碎；角色前缀（核心/为什么/例/注意/数据/引用/对比）每页至多两种，
        其余条目直接写内容。body 120-220 字、两段：第一段导语或情境，第二段例子/类比/数据，
        不要与 bullets 重复同一句话。
    """.trimIndent()

    /** 讲解稿与老师串场词要求。 */
    private val narrationGuide: String = """
        narration 讲解稿（每个场景都要有，这是老师真正说出口的话）：
        - 90-160 字、4-6 句口语：有停顿感和语气词（「你看」「想一想」「关键来了」），
          但不要油腻；至少包含一个具体例子或类比，把抽象概念落到看得见的东西上。
        - 第一句串场：承接上一页（点名上一页讲了什么或留了什么悬念），
          最后一句抛问题或预告下一页，让整节课像一条线而不是拼盘。
        - 不要照读 bullets：讲解稿讲「为什么」和「怎么想」，要点负责「记住什么」。
        - SIM 页讲清「先预测、再动手」；QUIZ 页只讲作答要求不剧透答案；
          GAME 页讲清规则与策略（先配最有把握的）；PBL 页讲清四阶段与产出物。
    """.trimIndent()

    /** 动作编排要求：21 类动作如何排成一堂课的舞台调度。 */
    private val actionsGuide: String = """
        actions 动作编排（每场景 6-10 行，共 21 类可选，序号从 0 数、必须指向真实存在的要点）：
        speak:开场白（与 narration 首句一致或呼应）、board:板书关键词（不超过 12 字）、
        shape:circle|rect|arrow|line|triangle、chart:1,2,3（数据趋势）、
        spotlight:要点序号、laser:横坐标,纵坐标（0-1）、pause:秒数、ask:提问、
        highlight:要点序号（高亮）、underline:要点序号（下划线）、circle:要点序号（圈选）、
        arrow:0.1,0.3>0.5,0.5（舞台箭头，坐标0-1）、table:表头|表头;单元格|单元格（对比表）、
        code_highlight:行号（CODE场景高亮代码行，从1数）、quiz_prompt:测验提示、
        discussion_start:讨论话题、summary_card:一句话总结卡、
        zoom:要点序号@倍率（放大镜聚焦，如 zoom:0@1.8）、
        annotate:要点序号:批注文字（手写批注，如 annotate:1:注意符号）、
        poll:问题|选项A|选项B|选项C（即时投票）、timer:秒数:标签（思考倒计时）。
        编排节奏：一页只讲一个主线——speak 开场 → board 写关键词 → highlight/spotlight
        逐条推进要点 → annotate 标易错处 → poll/ask/timer 让学生动脑 →
        summary_card 或 discussion_start 收束。不要把 21 类堆满一页，
        也不要连续三行都是 highlight；互动动作（poll/ask/timer/discussion_start）每页至少一个。
    """.trimIndent()

    /** 题目质量要求。 */
    private val quizGuide: String = """
        QUIZ 题目质量（出 4 题；大纲只留了很小篇幅时至少 3 题）：
        - 难度分布：基础 2 题（直接考核心概念）、进阶 1 题（换个情境应用）、
          挑战 1 题（辨析误区或两步推理），顺序由易到难。
        - 题型混合 SINGLE/MULTI/JUDGE/FILL，至少三种；answer 是正确选项下标数组
          （FILL 填 fillAnswer，答案要唯一、简短，题干里给出单位或格式提示）。
        - 题干尽量带具体情境或数字，不要「下列说法正确的是」裸考定义；
          干扰项必须来自真实误解：符号弄反、概念混淆、漏掉条件、计算步骤错，
          每个干扰项都要「看起来像对的」，不要凑数式的明显错误项；
          选项长度与句式尽量一致，不用「以上都对/都不对」；正确答案位置要分散，不要全是 A。
        - explanation 解析 60-110 字，讲清错因而不是只报答案，固定三段：
          「选错的同学多半……（点名最常见的误解）；正确思路是……；记住：……（一句话口诀或判据）」。
          JUDGE 题解析要指出错在哪个词；MULTI 题要逐项说明为什么选或不选。
    """.trimIndent()

    /** 仿真参数合理性要求。 */
    private val simGuide: String = """
        SIM 仿真（先预测、再拖动、后解释，body 与 bullets 按这个顺序写）：
        - body 写清观察任务：调哪个参数、盯着什么变化、什么结果算「验证了预测」；
          bullets 用「预测：…」「观察：…」「解释：…」三条脚手架。
        - simKind 按主题选：函数 function、抛体 projectile、概率 probability、
          单摆 pendulum、波形 wave、电路 circuit、能量 energy；空间几何/立体图形用 cube3d、
          分子/原子/化学结构用 molecule3d、地形/地貌用 terrain3d（三者可拖动旋转）。
        - 主题能用参数曲线/点集表达时优先自由仿真 DSL：simKind 填 dsl，body 前面写给学生看的
          说明，末尾附 simdsl 代码块，格式：
          ```simdsl
          {"title":"仿真标题","note":"先预测：系数变大时曲线会怎样？再拖动验证","xRange":[-5,5],"yRange":[-6,10],"vars":[{"name":"a","label":"系数 a","min":-3,"max":3,"value":1}],"curves":[{"label":"y = a·x²","expr":"a*x^2"}],"particles":{"count":80,"x":"-5+10*t","y":"sin(2*pi*t+a)"},"points":[{"label":"顶点","x":"0","y":"0"}]}
          ```
          DSL 规则：vars 是滑杆变量（2-3 个为宜，name 用英文字母，不要用 x/i/n/t/pi/e）；
          参数范围要贴合真实量级、默认值取中间偏典型值（不要一打开就极端或贴边），
          范围要包含「现象发生转折」的关键值（如正负号变化、临界点）；
          curves 是 y 关于 x 与变量的表达式（最多 4 条），默认参数下曲线必须落在
          yRange 可见范围内；particles 是点集，表达式可用 i（序号）、n（总数）、
          t（0到1），y 还可用 x（该粒子横坐标）；points 是带标签的标记点（顶点、交点等）；
          表达式只用 + - * / ^ %、sin/cos/tan/sqrt/abs/log/exp、pi/e 与括号；
          xRange/yRange 给坐标轴范围，note 写成一句预测问题。
    """.trimIndent()

    /** 游戏 / 项目 / 导图 / 代码场景要求。 */
    private val activityGuide: String = """
        GAME 配对：5-6 组 gamePairs（每组「左=右」），左是术语/式子/现象（不超过 10 字），
        右是它的定义/例子/结果，右边不要原样包含左边的词（否则不用懂也能配）；
        难度递进：前两组送分、中间辨析易混概念、最后一组要动脑；左右各自不重复、无歧义配法。
        PBL 项目：body 写真实情境 + 约束条件 + 评价标准（做成什么样算好）；
        milestones 恰好 4 个，依次对应讨论/计划/动手/复盘，title 以「讨论：」「计划：」
        「动手：」「复盘：」开头，detail 写清产出物与验收方式（如「产出一张数据表，
        验收：能用它回答……」），pblStage 填 0。
        MINDMAP 导图：mindNodes 第一个是中心主题，其余 5-6 个分支（每条不超过 8 字，
        是关键词不是句子），分支之间要有逻辑关系（组成/原因/应用/误区），
        body 用两三句话讲清任意两个分支之间的关系，bullets 给出读图任务。
        CODE 代码：codeLanguage 填 python，写可在 App 内真运行的 Python 子集
        （if/elif/else、for range 与列表遍历、while、def 函数与 return/递归、列表/字典、
        len/range/str/int/float/abs/min/max/sum、字符串方法、f-string、print 多参数；
        不要 import）；10-16 行，带中文注释，必有 print 输出且结果可预测；
        body 先让学生预测输出再运行，bullets 逐段讲代码在解决什么问题，
        actions 用 code_highlight 按讲解顺序逐行高亮。
    """.trimIndent()

    fun course(
        topic: String,
        material: String,
        outline: CourseOutline,
        steer: String = "",
        outlineJson: String,
    ): String = buildString {
        append("按下面大纲为主题「").append(topic).append("」生成完整课堂内容。\n")
        append("大纲（共 ").append(outline.items.size)
            .append(" 个场景，数量、顺序、类型、标题必须与大纲完全一致，goal 是施工图，逐条落实）：\n")
        append(outlineJson).append("\n")
        append(materialBlock(material, steer))
        append(audienceGuide).append("\n")
        append(layoutGuide).append("\n")
        append(narrationGuide).append("\n")
        append(actionsGuide).append("\n")
        append(quizGuide).append("\n")
        append(simGuide).append("\n")
        append(activityGuide).append("\n")
        append(
            """
            只输出 JSON（字段齐全，不适用的字段给空字符串或空数组，不要省略字段）：
            {"title":"课程标题","summary":"一句话简介","scenes":[
              {"type":"SLIDE","title":"标题","body":"正文两段","bullets":["核心：要点","例：例子"],
               "formula":"公式文本，可空","narration":"老师口头讲解稿",
               "whiteboard":["text:板书关键词","shape:circle","chart:1,3,5"],
               "actions":["speak:老师开场白","board:板书关键词","highlight:0","annotate:1:注意这里","poll:你同意吗？|同意|不同意|再想想","summary_card:本页一句话总结"],
               "gamePairs":["左=右","概念=定义"],
               "pblStage":0,
               "simKind":"SIM场景填 function/projectile/probability/pendulum/wave/circuit/energy/cube3d/molecule3d/terrain3d/dsl，其余空",
               "code":"CODE场景的Python代码，其余空","codeLanguage":"python",
               "mindNodes":["MINDMAP场景节点，第一个是中心"],
               "questions":[{"kind":"SINGLE","prompt":"题干","options":["A项","B项","C项","D项"],
                 "answer":[0],"fillAnswer":"","explanation":"解析"}],
               "milestones":[{"title":"讨论：里程碑","detail":"产出物与验收方式"}]}
            ]}
            输出前自检：场景数与大纲一致；每页 narration 有串场与例子；actions 序号不越界；
            QUIZ 答案位置分散、解析讲了错因；SIM 默认参数下画面可见；JSON 无尾逗号。
            """.trimIndent(),
        )
    }

    /** 单场景改写：落实指令 + 同等质量标准，不许把好内容改薄。 */
    fun rewrite(courseTitle: String, scene: Scene, instruction: String, sceneJson: String): String =
        buildString {
            append("课程「").append(courseTitle).append("」有一个 ")
            append(scene.type.name).append(" 场景需要按指令改写。\n")
            append("原场景 JSON：\n").append(sceneJson).append("\n")
            append("改写指令：").append(instruction).append("\n")
            append(
                """
                要求：只输出改写后的单个场景 JSON 对象，字段与原场景一致
                （可补充 questions / milestones），type 保持不变。
                落实指令的同时守住质量：事实不能改错，原有的好例子与结构不要无故删掉；
                指令含糊时默认往「更具体」改——补例子或类比、点出易错点、讲解稿更口语。
                """.trimIndent(),
            ).append("\n")
            append(layoutGuide).append("\n")
            append(narrationGuide).append("\n")
            append(actionsGuide).append("\n")
            append(quizGuide).append("\n")
            append(simGuide).append("\n")
            append(activityGuide)
        }

    /** 工作台规划对话：回复讲清设计理由，大纲同等标准。 */
    fun workbench(
        request: String,
        material: String,
        historyText: String,
    ): String = buildString {
        append("你是 COGNARA 的课程规划助手，和用户对话规划一节互动课堂。\n")
        if (historyText.isNotBlank()) {
            append("对话历史：\n").append(historyText).append("\n")
        }
        append("用户本轮需求：").append(request).append("\n")
        append(materialBlock(material, ""))
        append(audienceGuide).append("\n")
        append(outlineDesign).append("\n")
        append(
            """
            只输出 JSON：
            {"reply":"给用户的一段回复（120-200字）：先说这节课的核心问题与梯度安排，
             再说场景配比的理由，最后至多追问一个关键问题（学段/时长/侧重）；
             不要复述大纲清单，不要说「好的，我来帮你规划」这类空话",
             "title":"课程标题","summary":"一句话简介",
             "items":[{"type":"SLIDE","title":"场景标题","goal":"目标：……；活动：……；衔接：……"}]}
            只要能判断出主题就直接给出完整大纲，追问不阻塞出大纲；
            只有完全看不出主题时 items 才为空数组，reply 里引导补充主题与学段。
            """.trimIndent(),
        )
    }

    /** 举手答疑：老师口吻、苏格拉底式、带回正题。 */
    fun askTeacher(
        teacherName: String,
        courseTitle: String,
        scene: Scene,
        question: String,
    ): String = buildString {
        append("你是课堂上的").append(teacherName)
        append("，正在讲授课程「").append(courseTitle)
        append("」的场景「").append(scene.title).append("」。\n")
        append("场景内容：").append(scene.body.take(800)).append("\n")
        append("要点：").append(scene.bullets.joinToString("；")).append("\n")
        if (scene.formula.isNotBlank()) {
            append("公式：").append(scene.formula).append("\n")
        }
        append("学生举手提问：").append(question).append("\n")
        append(
            """
            用老师口吻回答，180 字以内，口语化：
            先具体肯定这个问题问到了哪一点（不要泛泛夸「好问题」），
            再用本页的例子或一个生活类比讲清关键一步，
            然后反问学生一个小问题检验他是否跟上，
            最后一句把课堂带回本页主线。不要直接报结论了事，
            也不要扯到与本页无关的知识点；学生问错前提时温和指出错在哪。
            """.trimIndent(),
        )
    }

    /** 同学讨论脚本：多轮、人设分明、有误解与纠正。 */
    fun discussion(scene: Scene): String = buildString {
        append("课堂场景「").append(scene.title).append("」：")
        append(scene.body.take(500)).append("\n")
        if (scene.bullets.isNotEmpty()) {
            append("要点：").append(scene.bullets.joinToString("；")).append("\n")
        }
        if (scene.formula.isNotBlank()) {
            append("公式：").append(scene.formula).append("\n")
        }
        append(
            """
            写一段三名 AI 同学的讨论脚本，共 6 轮，像真实课堂里你一言我一语：
            小满（好奇心强，爱追问为什么，语气活泼）、
            阿澈（逻辑严谨，爱举反例和挑条件，语气冷静）、
            团团（爱联系生活，举日常例子，语气亲切）。
            节奏参考：小满追问关键一步 → 团团举生活例子 → 阿澈提出一个似是而非的误解或反例 →
            小满或团团用本页内容纠正它 → 团团把概念迁移到新情境 → 阿澈归纳并留一个真疑问。
            要求：每句不超过 45 字、口语化，必须扣住本页的具体要点/公式/例子，
            后一句要接得上前一句（回应、反驳或补充），不要三个人各说各的；
            不要复述讲解稿，不要出现老师，不要喊口号。
            只输出 JSON 数组：
            [{"name":"小满","text":"..."},{"name":"团团","text":"..."},{"name":"阿澈","text":"..."}]
            """.trimIndent(),
        )
    }
}
