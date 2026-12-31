package com.cognara.app.agent

import com.cognara.app.data.AppSettings
import com.cognara.app.data.Course
import com.cognara.app.data.CourseJson
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.Scene
import com.cognara.app.data.WorkbenchMessage
import com.cognara.app.net.ChatClient
import com.cognara.app.net.ChatTurn
import com.cognara.app.net.ReasoningParams
import org.json.JSONArray
import org.json.JSONObject

/**
 * Two-stage generation: outline first (editable),
 * then scene-by-scene content. All model output is strict JSON parsed
 * tolerantly by [CourseJson]. Per-step model routing: settings.outlineModel /
 * sceneModel / discussionModel override the main model when non-blank.
 */
object Generation {

    private val systemPrompt = """
        你是 COGNARA 的课程生成引擎，负责把主题或材料变成一节多智能体互动课堂。
        只输出 JSON，不要输出解释、不要用代码围栏。
        场景类型只能是 SLIDE / QUIZ / SIM / PBL / MINDMAP / CODE / GAME。
        全部使用简体中文，内容准确、具体、适合课堂讲授。
    """.trimIndent()

    private fun outlineModelOf(settings: AppSettings): String =
        settings.outlineModel.ifBlank { settings.model }

    private fun sceneModelOf(settings: AppSettings): String =
        settings.sceneModel.ifBlank { settings.model }

    private fun discussionModelOf(settings: AppSettings): String =
        settings.discussionModel.ifBlank { settings.model }

    private fun reasoningFor(settings: AppSettings, model: String): Map<String, Any> =
        ReasoningParams.fields(
            settings.reasoningEffort, settings.reasoningDialect, settings.baseUrl, model,
        )

    fun outlinePrompt(topic: String, material: String, steer: String = ""): String = """
        为主题「$topic」规划一节互动课堂大纲。
        ${if (material.isNotBlank()) "参考材料：\n${material.take(6000)}\n" else ""}
        ${if (steer.isNotBlank()) "用户追加指令（务必遵循）：$steer\n" else ""}
        输出 JSON：
        {"title":"课程标题","summary":"一句话简介","items":[
          {"type":"SLIDE","title":"场景标题","goal":"本场景教学目标"}
        ]}
        要求：8-10 个场景；以 SLIDE 导入；包含至少一个 SIM、一个 QUIZ、一个 GAME（互动游戏）、
        一个 PBL、一个 MINDMAP；PBL 场景在 goal 里写清四阶段（讨论→计划→动手→复盘）；
        顺序符合教学逻辑：导入→概念→结构→仿真→游戏→测验→项目→总结。
        涉及空间几何、分子结构或地形地貌时，SIM 场景在 goal 里注明用 3D 仿真
        （cube3d 几何体 / molecule3d 分子 / terrain3d 地形，可拖动旋转）。
    """.trimIndent()

    fun coursePrompt(
        topic: String,
        material: String,
        outline: CourseOutline,
        steer: String = "",
    ): String {
        val outlineJson = CourseJson.encodeOutline(outline)
        return """
            按下面大纲为主题「$topic」生成完整课堂内容。
            大纲：$outlineJson
            ${if (material.isNotBlank()) "参考材料：\n${material.take(6000)}\n" else ""}
            ${if (steer.isNotBlank()) "用户追加指令（务必遵循）：$steer\n" else ""}
            输出 JSON：
            {"title":"${outline.title}","summary":"${outline.summary}","scenes":[
              {"type":"SLIDE","title":"标题","body":"正文段落","bullets":["要点1","要点2"],
               "formula":"公式文本，可空","narration":"老师口头讲解稿，2-4句",
               "whiteboard":["text:板书文字","shape:circle","chart:1,3,5"],
               "actions":["speak:老师开场白","board:板书文字","highlight:0","underline:1","circle:0","arrow:0.1,0.3>0.5,0.5","table:项目|说明;要点|含义","spotlight:0","laser:0.5,0.4","pause:2","zoom:0@1.8","annotate:0:注意这里","poll:你同意吗？|同意|不同意|再想想","timer:30:先独立思考","quiz_prompt:先想一想再作答","discussion_start:和同学讨论这个话题","summary_card:本页一句话总结","ask:向学生提的问题"],
               "gamePairs":["左=右","概念=定义"],
               "pblStage":0,
               "simKind":"SIM场景填 function/projectile/probability/pendulum/wave/circuit/energy/cube3d/molecule3d/terrain3d/dsl，其余空",
               "code":"CODE场景的Python代码（可在App内真运行），其余空","codeLanguage":"python",
               "mindNodes":["MINDMAP场景节点，第一个是中心"],
               "questions":[{"kind":"SINGLE","prompt":"题干","options":["A项","B项","C项","D项"],
                 "answer":[0],"fillAnswer":"","explanation":"解析"}],
               "milestones":[{"title":"里程碑","detail":"说明"}]}
            ]}
            要求：场景数量与大纲一致、类型一致；QUIZ 场景出 3-4 题，混合 SINGLE/MULTI/JUDGE/FILL，
            answer 是正确选项下标数组（FILL 题填 fillAnswer）；
            GAME 场景给 4-6 组 gamePairs（每组「左=右」，左右一一对应、不要重复）；
            PBL 场景给 4 个里程碑，依次对应讨论/计划/动手/复盘四阶段，pblStage 填当前阶段 0-3；
            每个场景都要有 narration 讲解稿，并给 4-8 行 actions 动作编排（共 21 类可选）：
            speak:开场、board:板书、shape:circle|rect|arrow|line|triangle、
            chart:1,2,3、spotlight:要点序号、laser:横坐标,纵坐标（0-1）、pause:秒数、ask:提问、
            highlight:要点序号（高亮）、underline:要点序号（下划线）、circle:要点序号（圈选）、
            arrow:0.1,0.3>0.5,0.5（舞台箭头，坐标0-1）、table:表头|表头;单元格|单元格（表格卡）、
            code_highlight:行号（CODE场景高亮代码行，从1数）、quiz_prompt:测验提示、
            discussion_start:讨论话题、summary_card:一句话总结卡、
            zoom:要点序号@倍率（放大镜聚焦，如 zoom:0@1.8，也可 zoom:0.5,0.4@2）、
            annotate:要点序号:批注文字（手写批注笔画，如 annotate:1:注意符号）、
            poll:问题|选项A|选项B|选项C（即时投票卡）、timer:秒数:标签（思考倒计时，如 timer:30:先独立思考）。
            SIM 场景按主题选 simKind：函数 function、抛体 projectile、概率 probability、
            单摆 pendulum、波形 wave、电路 circuit、能量 energy；空间几何/立体图形用 cube3d、
            分子/原子/化学结构用 molecule3d、地形/地貌用 terrain3d（三者是可拖动旋转的 3D 仿真）。
            当主题能用参数曲线/点集表达时，优先用自由仿真 DSL：simKind 填 dsl，并在 body 末尾
            附一个 simdsl 代码块（body 前面仍写给学生看的说明文字），格式：
            ```simdsl
            {"title":"仿真标题","note":"先预测再拖动验证","xRange":[-5,5],"yRange":[-6,10],"vars":[{"name":"a","label":"系数 a","min":-3,"max":3,"value":1}],"curves":[{"label":"y = a·x²","expr":"a*x^2"}],"particles":{"count":80,"x":"-5+10*t","y":"sin(2*pi*t+a)"},"points":[{"label":"顶点","x":"0","y":"0"}]}
            ```
            DSL 规则：vars 是滑杆变量（1-4 个，name 用英文字母，不要用 x/i/n/t/pi/e）；
            curves 是 y 关于 x 与变量的表达式（最多 4 条）；particles 是点集，表达式可用
            i（序号）、n（总数）、t（0到1），y 还可用 x（该粒子横坐标）；points 是标记点；表达式只用 + - * / ^ %、
            sin/cos/tan/sqrt/abs/log/exp、pi/e 与括号；xRange/yRange 给坐标轴范围。
            CODE 场景用 Python 子集写可真运行的代码（codeLanguage 填 python）：支持
            if/elif/else、for range 与列表遍历、while、def 函数与 return/递归、列表/字典、
            len/range/str/int/float/abs/min/max/sum、字符串方法、f-string、print 多参数；
            代码要短（15 行内）并有 print 输出，不要 import。
        """.trimIndent()
    }

    suspend fun modelOutline(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        topic: String,
        material: String,
        onDelta: (String) -> Unit = {},
        steer: String = "",
    ): CourseOutline {
        val model = outlineModelOf(settings)
        val text = client.stream(
            settings.baseUrl, apiKey, model,
            listOf(
                ChatTurn("system", systemPrompt),
                ChatTurn("user", outlinePrompt(topic, material, steer)),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        return CourseJson.decodeOutline(text, topic)
            ?: throw IllegalStateException("模型返回的大纲无法解析，请重试或换一个模型")
    }

    suspend fun modelCourse(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        topic: String,
        material: String,
        outline: CourseOutline,
        onDelta: (String) -> Unit = {},
        steer: String = "",
    ): Course {
        val model = sceneModelOf(settings)
        val text = client.stream(
            settings.baseUrl, apiKey, model,
            listOf(
                ChatTurn("system", systemPrompt),
                ChatTurn("user", coursePrompt(topic, material, outline, steer)),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val parsed = CourseJson.decodeCourse(text)
            ?: throw IllegalStateException("模型返回的课堂内容无法解析，请重试或换一个模型")
        return parsed.copy(
            title = outline.title.ifBlank { parsed.title },
            topic = topic,
            summary = outline.summary.ifBlank { parsed.summary },
            source = "模型生成",
            progressScene = 0,
            mastery = 0,
            coverSeed = if (parsed.coverSeed != 0) parsed.coverSeed
            else (topic.hashCode() and 0x7fffffff) % 100000,
        )
    }

    /**
     * Body text for a rewrite prompt: prose is capped, but a simdsl block
     * is never truncated — half a DSL JSON teaches the model to emit half
     * a DSL JSON back.
     */
    private fun bodyForRewrite(body: String): String {
        val fence = body.indexOf("```simdsl")
        if (fence < 0) return body.take(1200)
        val prose = body.substring(0, fence).trim().take(1200)
        val block = body.substring(fence)
        return if (prose.isEmpty()) block else prose + "\n" + block
    }

    /**
     * Rewrite one scene following [instruction]. Throws on model/parse
     * failure; the ViewModel falls back to [LocalCourse.localRewrite].
     */
    suspend fun rewriteScene(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        courseTitle: String,
        scene: Scene,
        instruction: String,
        onDelta: (String) -> Unit = {},
    ): Scene {
        // Built with JSONObject so quotes / newlines / backslashes in the
        // scene text cannot break the JSON the model is asked to mirror.
        val sceneJson = JSONObject()
            .put("type", scene.type.name)
            .put("title", scene.title)
            .put("body", bodyForRewrite(scene.body))
            .put("bullets", JSONArray(scene.bullets))
            .put("formula", scene.formula)
            .put("narration", scene.narration.take(600))
            .put("actions", JSONArray(scene.actions))
            .put("gamePairs", JSONArray(scene.gamePairs))
            .put("pblStage", scene.pblStage)
            .put("simKind", scene.simKind)
            .put("code", scene.code.take(800))
            .put("codeLanguage", scene.codeLanguage)
            .put("mindNodes", JSONArray(scene.mindNodes))
            .toString()
        val prompt = """
            课程「$courseTitle」有一个 ${scene.type.name} 场景需要按指令改写。
            原场景 JSON：
            $sceneJson
            改写指令：$instruction
            只输出改写后的单个场景 JSON 对象，字段与上面一致（可补充 questions / milestones），
            type 保持 ${scene.type.name} 不变；SIM 场景 simKind 可选 function/projectile/probability/
            pendulum/wave/circuit/energy/cube3d/molecule3d/terrain3d/dsl；actions 每行一条（21 类）：
            speak:/board:/shape:circle|rect|arrow|line|triangle/chart:1,2,3/spotlight:序号/
            laser:0.5,0.4/pause:秒/ask:问题/highlight:序号/underline:序号/circle:序号/
            arrow:0.1,0.3>0.5,0.5/table:表头|表头;单元格|单元格/code_highlight:行号/
            quiz_prompt:提示/discussion_start:话题/summary_card:总结/
            zoom:序号@倍率/annotate:序号:批注/poll:问题|选项A|选项B/timer:秒数:标签；
            SIM 若用 dsl，body 末尾附 simdsl 代码块：vars 滑杆变量、curves 的 expr 是
            y 关于 x 的表达式、particles 点集可用 i/n/t、xRange/yRange 坐标范围；
            CODE 场景写可在 App 内真运行的 Python 子集（if/for/while/def/列表/字典/print）；
            GAME 场景 gamePairs 每组「左=右」；全部简体中文。
        """.trimIndent()
        val model = sceneModelOf(settings)
        val text = client.stream(
            settings.baseUrl, apiKey, model,
            listOf(ChatTurn("system", systemPrompt), ChatTurn("user", prompt)),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val parsed = CourseJson.decodeSceneJson(text)
            ?: throw IllegalStateException("模型返回的改写场景无法解析")
        // Keep identity/type; keep original structured parts the model omitted.
        return parsed.copy(
            id = scene.id,
            type = scene.type,
            questions = parsed.questions.ifEmpty { scene.questions },
            milestones = parsed.milestones.ifEmpty { scene.milestones },
            gamePairs = parsed.gamePairs.ifEmpty { scene.gamePairs },
            actions = parsed.actions.ifEmpty { scene.actions },
            mindNodes = parsed.mindNodes.ifEmpty { scene.mindNodes },
            code = parsed.code.ifBlank { scene.code },
            simKind = parsed.simKind.ifBlank { scene.simKind },
        )
    }

    /**
     * Workbench planning conversation: given the chat history and optional
     * material, returns (assistant reply, planned outline or null).
     */
    suspend fun workbenchOutline(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        request: String,
        material: String,
        history: List<WorkbenchMessage> = emptyList(),
        onDelta: (String) -> Unit = {},
    ): Pair<String, CourseOutline?> {
        val historyText = history.takeLast(10).joinToString("\n") { msg ->
            (if (msg.role == "user") "用户：" else "助手：") + msg.content.take(400)
        }
        val prompt = """
            你是 COGNARA 的课程规划助手，和用户对话规划一节互动课堂。
            ${if (historyText.isNotBlank()) "对话历史：\n$historyText\n" else ""}
            用户本轮需求：$request
            ${if (material.isNotBlank()) "参考材料：\n${material.take(6000)}\n" else ""}
            只输出 JSON：
            {"reply":"给用户的一段回复：说明你的规划思路、场景安排理由，可追问一个关键问题",
             "title":"课程标题","summary":"一句话简介",
             "items":[{"type":"SLIDE","title":"场景标题","goal":"本场景教学目标"}]}
            要求：8-10 个场景；类型只能是 SLIDE/QUIZ/SIM/PBL/MINDMAP/CODE/GAME；
            包含至少一个 SIM、一个 QUIZ、一个 GAME、一个 PBL（goal 写清讨论→计划→动手→复盘）、一个 MINDMAP；
            若用户只是闲聊或信息不足，items 可为空数组，reply 里引导补充主题与学段。
        """.trimIndent()
        val model = outlineModelOf(settings)
        val text = client.stream(
            settings.baseUrl, apiKey, model,
            listOf(ChatTurn("system", systemPrompt), ChatTurn("user", prompt)),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val reply = CourseJson.extractJson(text)?.let { json ->
            runCatching { org.json.JSONObject(json).optString("reply") }.getOrDefault("")
        } ?: ""
        val outline = CourseJson.decodeOutline(text, request.take(30))
        return reply.ifBlank {
            if (outline != null) "已按你的需求规划好大纲「${outline.title}」，共 ${outline.items.size} 个场景，可以编辑后再生成课堂。"
            else "我还没有规划出大纲，补充一下主题和学段我再试试。"
        } to outline
    }

    /** Raise-hand Q&A: teacher answers in character, streaming. */
    suspend fun askTeacher(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        courseTitle: String,
        scene: Scene,
        question: String,
        onDelta: (String) -> Unit = {},
    ): String {
        val prompt = """
            你是课堂上的${settings.teacherName}，正在讲授课程「$courseTitle」的场景「${scene.title}」。
            场景内容：${scene.body.take(800)}
            要点：${scene.bullets.joinToString("；")}
            学生举手提问：$question
            请用老师口吻简洁回答（150字以内），先肯定问题，再讲清关键，最后用一句话把课堂带回正题。
        """.trimIndent()
        val model = discussionModelOf(settings)
        return client.stream(
            settings.baseUrl, apiKey, model,
            listOf(ChatTurn("user", prompt)),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
    }

    /** Classmate discussion generated by the model, one line per classmate. */
    suspend fun modelDiscussion(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        scene: Scene,
    ): List<Pair<String, String>> {
        val prompt = """
            课堂场景「${scene.title}」：${scene.body.take(500)}
            三名 AI 同学各说一句话参与讨论：小满（好奇爱追问）、阿澈（逻辑严谨爱举反例）、团团（爱联系生活）。
            只输出 JSON 数组：[{"name":"小满","text":"..."},{"name":"阿澈","text":"..."},{"name":"团团","text":"..."}]
            每句不超过 40 字。
        """.trimIndent()
        val model = discussionModelOf(settings)
        val text = client.complete(
            settings.baseUrl, apiKey, model,
            listOf(ChatTurn("user", prompt)),
            reasoning = reasoningFor(settings, model),
        )
        return parseDiscussion(text).ifEmpty { LocalCourse.localDiscussion(scene) }
    }

    fun parseDiscussion(text: String): List<Pair<String, String>> {
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(text.substring(start, end + 1))
            val out = mutableListOf<Pair<String, String>>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name")
                val line = obj.optString("text")
                if (name.isNotBlank() && line.isNotBlank()) out.add(name to line)
            }
            out
        }.getOrDefault(emptyList())
    }
}
