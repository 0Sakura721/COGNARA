package com.cognara.app.data

import org.json.JSONArray
import org.json.JSONObject

/** Course / outline JSON codec. Tolerant decoding: missing fields get defaults. */
object CourseJson {

    fun encodeCourse(course: Course): String {
        val root = JSONObject()
        root.put("format", "cognara-course-v1")
        root.put("id", course.id)
        root.put("title", course.title)
        root.put("topic", course.topic)
        root.put("summary", course.summary)
        root.put("source", course.source)
        root.put("createdAt", course.createdAt)
        root.put("updatedAt", course.updatedAt)
        root.put("progressScene", course.progressScene)
        root.put("mastery", course.mastery)
        root.put("coverSeed", course.coverSeed)
        root.put("studySeconds", course.studySeconds)
        root.put("completed", course.completed)
        val scenes = JSONArray()
        course.scenes.forEach { scenes.put(encodeScene(it)) }
        root.put("scenes", scenes)
        return root.toString(2)
    }

    fun decodeCourse(text: String): Course? {
        val json = extractJson(text) ?: return null
        return try {
            val root = JSONObject(json)
            val scenesArr = root.optJSONArray("scenes") ?: JSONArray()
            val scenes = mutableListOf<Scene>()
            for (i in 0 until scenesArr.length()) {
                val obj = scenesArr.optJSONObject(i) ?: continue
                scenes.add(decodeScene(obj))
            }
            if (scenes.isEmpty()) return null
            Course(
                id = root.optString("id").ifBlank { newId() },
                title = root.optString("title").ifBlank { "未命名课堂" },
                topic = root.optString("topic"),
                summary = root.optString("summary"),
                scenes = scenes,
                createdAt = root.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = root.optLong("updatedAt", System.currentTimeMillis()),
                source = root.optString("source").ifBlank { "导入" },
                progressScene = root.optInt("progressScene", 0),
                mastery = root.optInt("mastery", 0),
                coverSeed = root.optInt("coverSeed", 0),
                studySeconds = root.optLong("studySeconds", 0L),
                completed = root.optBoolean("completed", false),
            )
        } catch (e: Exception) {
            null
        }
    }

    fun encodeOutline(outline: CourseOutline): String {
        val root = JSONObject()
        root.put("title", outline.title)
        root.put("summary", outline.summary)
        val items = JSONArray()
        outline.items.forEach { item ->
            val obj = JSONObject()
            obj.put("type", item.type.name)
            obj.put("title", item.title)
            obj.put("goal", item.goal)
            items.put(obj)
        }
        root.put("items", items)
        return root.toString(2)
    }

    fun decodeOutline(text: String, fallbackTopic: String): CourseOutline? {
        val json = extractJson(text) ?: return null
        return try {
            val root = JSONObject(json)
            val arr = root.optJSONArray("items") ?: root.optJSONArray("scenes") ?: JSONArray()
            val items = mutableListOf<OutlineItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title")
                if (title.isBlank()) continue
                items.add(
                    OutlineItem(
                        type = SceneType.fromName(obj.optString("type")),
                        title = title,
                        goal = obj.optString("goal").ifBlank { obj.optString("body") },
                    ),
                )
            }
            if (items.isEmpty()) return null
            CourseOutline(
                title = root.optString("title").ifBlank { fallbackTopic },
                summary = root.optString("summary"),
                items = items,
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Pull the first balanced JSON object out of model output (fences, prose). */
    fun extractJson(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        val start = trimmed.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until trimmed.length) {
            val c = trimmed[i]
            if (inString) {
                if (escaped) escaped = false
                else if (c == '\\') escaped = true
                else if (c == '"') inString = false
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return trimmed.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }

    private fun encodeScene(scene: Scene): JSONObject {
        val obj = JSONObject()
        obj.put("id", scene.id)
        obj.put("type", scene.type.name)
        obj.put("title", scene.title)
        obj.put("body", scene.body)
        obj.put("bullets", JSONArray(scene.bullets))
        obj.put("formula", scene.formula)
        obj.put("narration", scene.narration)
        obj.put("simKind", scene.simKind)
        obj.put("code", scene.code)
        obj.put("codeLanguage", scene.codeLanguage)
        obj.put("mindNodes", JSONArray(scene.mindNodes))
        obj.put("whiteboard", JSONArray(scene.whiteboard))
        obj.put("actions", JSONArray(scene.actions))
        obj.put("gamePairs", JSONArray(scene.gamePairs))
        obj.put("pblStage", scene.pblStage)
        val questions = JSONArray()
        scene.questions.forEach { q ->
            val qo = JSONObject()
            qo.put("id", q.id)
            qo.put("kind", q.kind)
            qo.put("prompt", q.prompt)
            qo.put("options", JSONArray(q.options))
            qo.put("answer", JSONArray(q.answer))
            qo.put("fillAnswer", q.fillAnswer)
            qo.put("explanation", q.explanation)
            questions.put(qo)
        }
        obj.put("questions", questions)
        val milestones = JSONArray()
        scene.milestones.forEach { m ->
            val mo = JSONObject()
            mo.put("id", m.id)
            mo.put("title", m.title)
            mo.put("detail", m.detail)
            mo.put("done", m.done)
            milestones.put(mo)
        }
        obj.put("milestones", milestones)
        return obj
    }

    private fun decodeScene(obj: JSONObject): Scene {
        val questions = mutableListOf<QuizQuestion>()
        val qArr = obj.optJSONArray("questions") ?: JSONArray()
        for (i in 0 until qArr.length()) {
            val qo = qArr.optJSONObject(i) ?: continue
            questions.add(
                QuizQuestion(
                    id = qo.optString("id").ifBlank { newId() },
                    kind = qo.optString("kind").ifBlank { "SINGLE" }.uppercase(),
                    prompt = qo.optString("prompt"),
                    options = stringList(qo.optJSONArray("options")),
                    answer = intList(qo.optJSONArray("answer")),
                    fillAnswer = qo.optString("fillAnswer"),
                    explanation = qo.optString("explanation"),
                ),
            )
        }
        val milestones = mutableListOf<Milestone>()
        val mArr = obj.optJSONArray("milestones") ?: JSONArray()
        for (i in 0 until mArr.length()) {
            val mo = mArr.optJSONObject(i) ?: continue
            milestones.add(
                Milestone(
                    id = mo.optString("id").ifBlank { newId() },
                    title = mo.optString("title"),
                    detail = mo.optString("detail"),
                    done = mo.optBoolean("done", false),
                ),
            )
        }
        return Scene(
            id = obj.optString("id").ifBlank { newId() },
            type = SceneType.fromName(obj.optString("type")),
            title = obj.optString("title").ifBlank { "未命名场景" },
            body = obj.optString("body"),
            bullets = flexibleStringList(obj, "bullets"),
            formula = obj.optString("formula"),
            narration = obj.optString("narration"),
            questions = questions,
            milestones = milestones,
            simKind = SimKinds.normalize(obj.optString("simKind")),
            code = obj.optString("code"),
            codeLanguage = obj.optString("codeLanguage").ifBlank { "kotlin" },
            mindNodes = flexibleStringList(obj, "mindNodes"),
            whiteboard = flexibleStringList(obj, "whiteboard"),
            actions = decodeActions(obj),
            gamePairs = stringList(obj.optJSONArray("gamePairs")),
            pblStage = obj.optInt("pblStage", 0).coerceIn(0, 3),
        )
    }

    /** Decode a single scene from model output (used by scene rewrite). */
    fun decodeSceneJson(text: String): Scene? {
        val json = extractJson(text) ?: return null
        return try {
            val root = JSONObject(json)
            // Tolerate a wrapper object: {"scene": {...}} or {"scenes": [{...}]}
            val sceneObj = root.optJSONObject("scene")
                ?: root.optJSONArray("scenes")?.optJSONObject(0)
                ?: root
            decodeScene(sceneObj)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Tolerant action decoding for old/model data. Accepts the current
     * string array, a single newline-joined string, or an array of objects
     * like {"kind":"highlight","text":"0"} / {"type":"speak","value":"…"}.
     * Unknown kinds are kept verbatim; ActionEngine skips what it cannot
     * parse, so old courses with only the original 8 kinds still play.
     */
    fun decodeActions(obj: JSONObject): List<String> {
        val raw = obj.opt("actions") ?: return emptyList()
        return when (raw) {
            is JSONArray -> {
                val out = mutableListOf<String>()
                for (i in 0 until raw.length()) {
                    when (val item = raw.opt(i)) {
                        is String -> item.lines().map { it.trim() }
                            .filter { it.isNotEmpty() }.forEach { out.add(it) }
                        is JSONObject -> {
                            val kind = item.optString("kind")
                                .ifBlank { item.optString("type") }
                                .ifBlank { item.optString("action") }
                                .trim().lowercase()
                            val value = item.optString("text")
                                .ifBlank { item.optString("value") }
                                .ifBlank { item.optString("content") }
                                .ifBlank {
                                    val idx = item.optInt("index", -1)
                                    if (idx >= 0) idx.toString() else ""
                                }
                                .trim()
                            if (kind.isNotEmpty() && value.isNotEmpty()) {
                                out.add("$kind:$value")
                            }
                        }
                        else -> Unit
                    }
                }
                out
            }
            is String -> raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    /** String array, or a single newline/；-joined string from old data. */
    private fun flexibleStringList(obj: JSONObject, key: String): List<String> {
        val arr = obj.optJSONArray(key)
        if (arr != null) return stringList(arr)
        val text = obj.optString(key)
        if (text.isBlank()) return emptyList()
        return text.split("\n", "；").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun stringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val v = arr.optString(i)
            if (v.isNotBlank()) out.add(v)
        }
        return out
    }

    private fun intList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        val out = mutableListOf<Int>()
        for (i in 0 until arr.length()) out.add(arr.optInt(i, -1))
        return out.filter { it >= 0 }
    }
}
