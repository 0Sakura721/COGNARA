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
 * tolerantly by [CourseJson], then passed through [SceneQuality] so
 *漏字段、答案扎堆、越界动作、坏仿真这类毛病不会原样进课堂。
 * Prompt text lives in [Prompts]; per-step model routing:
 * settings.outlineModel / sceneModel / discussionModel override the
 * main model when non-blank.
 */
object Generation {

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

    fun outlinePrompt(topic: String, material: String, steer: String = ""): String =
        Prompts.outline(topic, material, steer)

    fun coursePrompt(
        topic: String,
        material: String,
        outline: CourseOutline,
        steer: String = "",
    ): String = Prompts.course(
        topic = topic,
        material = material,
        outline = outline,
        steer = steer,
        outlineJson = CourseJson.encodeOutline(outline),
    )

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
                ChatTurn("system", Prompts.system),
                ChatTurn("user", outlinePrompt(topic, material, steer)),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val parsed = CourseJson.decodeOutline(text, topic)
            ?: throw IllegalStateException("模型返回的大纲无法解析，请重试或换一个模型")
        return SceneQuality.repairOutline(parsed, topic)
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
                ChatTurn("system", Prompts.system),
                ChatTurn("user", coursePrompt(topic, material, outline, steer)),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val parsed = CourseJson.decodeCourse(text)
            ?: throw IllegalStateException("模型返回的课堂内容无法解析，请重试或换一个模型")
        // 对齐用户确认过的大纲并逐页修复，再盖上课程级字段。
        val repaired = SceneQuality.repairCourse(parsed, topic, outline)
        return repaired.copy(
            title = outline.title.ifBlank { repaired.title },
            topic = topic,
            summary = outline.summary.ifBlank { repaired.summary },
            // 模型少给了场景时缺页由本地模板补位，来源如实标注。
            source = if (parsed.scenes.size < outline.items.size) {
                "模型生成 · 本地补位"
            } else {
                "模型生成"
            },
            progressScene = 0,
            mastery = 0,
            coverSeed = if (repaired.coverSeed != 0) repaired.coverSeed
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
            .put("whiteboard", JSONArray(scene.whiteboard))
            .put("actions", JSONArray(scene.actions))
            .put("gamePairs", JSONArray(scene.gamePairs))
            .put("pblStage", scene.pblStage)
            .put("simKind", scene.simKind)
            .put("code", scene.code.take(800))
            .put("codeLanguage", scene.codeLanguage)
            .put("mindNodes", JSONArray(scene.mindNodes))
            .toString()
        val model = sceneModelOf(settings)
        val text = client.stream(
            settings.baseUrl, apiKey, model,
            listOf(
                ChatTurn("system", Prompts.system),
                ChatTurn(
                    "user",
                    Prompts.rewrite(courseTitle, scene, instruction, sceneJson),
                ),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val parsed = CourseJson.decodeSceneJson(text)
            ?: throw IllegalStateException("模型返回的改写场景无法解析")
        // Keep identity/type; keep original structured parts the model omitted,
        // then run the same quality repair as fresh generation.
        val merged = parsed.copy(
            id = scene.id,
            type = scene.type,
            questions = parsed.questions.ifEmpty { scene.questions },
            milestones = parsed.milestones.ifEmpty { scene.milestones },
            gamePairs = parsed.gamePairs.ifEmpty { scene.gamePairs },
            actions = parsed.actions.ifEmpty { scene.actions },
            mindNodes = parsed.mindNodes.ifEmpty { scene.mindNodes },
            code = parsed.code.ifBlank { scene.code },
            simKind = parsed.simKind.ifBlank { scene.simKind },
            formula = parsed.formula.ifBlank { scene.formula },
        )
        return SceneQuality.repairScene(merged, topic = courseTitle)
            .copy(id = scene.id, type = scene.type)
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
        val model = outlineModelOf(settings)
        val text = client.stream(
            settings.baseUrl, apiKey, model,
            listOf(
                ChatTurn("system", Prompts.system),
                ChatTurn("user", Prompts.workbench(request, material, historyText)),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        )
        val reply = CourseJson.extractJson(text)?.let { json ->
            runCatching { JSONObject(json).optString("reply") }.getOrDefault("")
        } ?: ""
        val outline = CourseJson.decodeOutline(text, request.take(30))
            ?.let { SceneQuality.repairOutline(it, request.take(30)) }
        return reply.ifBlank {
            if (outline != null) {
                "已按你的需求规划好大纲「${outline.title}」，共 ${outline.items.size} 个场景。" +
                    "梯度是先唤醒经验、再建构概念、动手验证后测验与做项目；" +
                    "可以先改标题和顺序，确认后再生成整节课堂。"
            } else {
                "我还没有规划出大纲，补充一下主题和学段我再试试。"
            }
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
        val model = discussionModelOf(settings)
        return client.stream(
            settings.baseUrl, apiKey, model,
            listOf(
                ChatTurn(
                    "user",
                    Prompts.askTeacher(settings.teacherName, courseTitle, scene, question),
                ),
            ),
            onDelta,
            reasoning = reasoningFor(settings, model),
        ).trim()
    }

    /** Classmate discussion generated by the model, a short multi-turn script. */
    suspend fun modelDiscussion(
        client: ChatClient,
        settings: AppSettings,
        apiKey: String,
        scene: Scene,
    ): List<Pair<String, String>> {
        val model = discussionModelOf(settings)
        val text = client.complete(
            settings.baseUrl, apiKey, model,
            listOf(ChatTurn("user", Prompts.discussion(scene))),
            reasoning = reasoningFor(settings, model),
        )
        val parsed = parseDiscussion(text)
        return if (parsed.isEmpty()) {
            LocalCourse.localDiscussion(scene)
        } else {
            SceneQuality.repairDiscussion(parsed, scene)
        }
    }

    fun parseDiscussion(text: String): List<Pair<String, String>> {
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        return runCatching {
            val arr = JSONArray(text.substring(start, end + 1))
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
