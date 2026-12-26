package com.cognara.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONObject

/** Course / outline JSON codec. Tolerant decoding: missing fields get defaults. */
object CourseJson {
    /** Import/model payloads beyond this are truncated, not OOM bait. */
    const val MAX_SCENES = 60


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
        root.put("profileId", ProfileLogic.normalizeId(course.profileId))
        root.put("materialDocIds", JSONArray(course.materialDocIds))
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
            val seenIds = mutableSetOf<String>()
            for (i in 0 until minOf(scenesArr.length(), MAX_SCENES)) {
                val obj = scenesArr.optJSONObject(i) ?: continue
                val scene = decodeScene(obj)
                // Model/import payloads may repeat scene ids; edit/delete
                // address scenes by id, so duplicates would act on several
                // pages at once. Re-issue fresh ids for repeats/blanks.
                scenes.add(
                    if (scene.id.isBlank() || !seenIds.add(scene.id)) {
                        val fresh = newId()
                        seenIds.add(fresh)
                        scene.copy(id = fresh)
                    } else {
                        scene
                    },
                )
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
                // Old exports have no profileId: they belong to the
                // default profile until the importer re-stamps them.
                profileId = ProfileLogic.normalizeId(root.optString("profileId")),
                materialDocIds = root.optJSONArray("materialDocIds")?.let { arr ->
                    (0 until arr.length()).mapNotNull { arr.optString(it).ifBlank { null } }
                } ?: emptyList(),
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

/**
 * 课堂分享码：a whole course packed into copyable text (or a .txt file).
 *
 * Format (no server, no sync — the code itself carries the course):
 * ```
 * COGNARA 课堂分享码 v1
 * 标题：…（N 个场景）
 * COGNARA-SHARE-v1.<base64url(gzip(course-json))>.<crc32-hex>
 * ```
 * Decoding verifies the CRC32 before gunzipping, so a truncated paste
 * fails honestly instead of importing a half course.
 */
object CourseShareCode {
    const val PREFIX: String = "COGNARA-SHARE-v1."
    private const val MAX_CODE_CHARS: Int = 2_000_000
    private const val MAX_JSON_BYTES: Int = 8 * 1024 * 1024

    fun isShareCode(text: String): Boolean = text.contains(PREFIX)

    fun encode(course: Course): String {
        val json = CourseJson.encodeCourse(course).toByteArray(Charsets.UTF_8)
        val gzipped = ByteArrayOutputStream().use { buffer ->
            GZIPOutputStream(buffer).use { it.write(json) }
            buffer.toByteArray()
        }
        val payload = Base64.getUrlEncoder().withoutPadding().encodeToString(gzipped)
        val crc = CRC32().apply { update(gzipped) }.value
        return buildString {
            appendLine("COGNARA 课堂分享码 v1")
            appendLine("标题：${course.title}（${course.scenes.size} 个场景）")
            appendLine("在 COGNARA「我的 → 本地档案 → 导入分享码 / 备份」粘贴即可导入到当前档案。")
            appendLine("这是离线分享码；导入后是独立副本，互不影响。")
            append(PREFIX).append(payload).append('.')
            append(crc.toString(16).padStart(8, '0'))
        }
    }

    /** Null when the text holds no intact share code. */
    fun decode(text: String): Course? {
        if (text.length > MAX_CODE_CHARS) return null
        val match = Regex(
            Regex.escape(PREFIX) + "([A-Za-z0-9_-]+)\\.([0-9a-fA-F]{8})",
        ).find(text) ?: return null
        return runCatching {
            val gzipped = Base64.getUrlDecoder().decode(match.groupValues[1])
            val expectedCrc = match.groupValues[2].toLong(16)
            val actualCrc = CRC32().apply { update(gzipped) }.value
            if (actualCrc != expectedCrc) return null
            val jsonBytes = GZIPInputStream(ByteArrayInputStream(gzipped)).use { input ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    out.write(chunk, 0, read)
                    if (out.size() > MAX_JSON_BYTES) return null
                }
                out.toByteArray()
            }
            CourseJson.decodeCourse(String(jsonBytes, Charsets.UTF_8))
        }.getOrNull()
    }

    /**
     * The imported copy: fresh id, owned by [targetProfileId], learning
     * progress reset (the sender's progress/mastery do not transfer).
     */
    fun prepareImported(
        course: Course,
        targetProfileId: String,
        newCourseId: String = newId(),
    ): Course = course.copy(
        id = newCourseId,
        profileId = ProfileLogic.normalizeId(targetProfileId),
        source = "分享码导入",
        progressScene = 0,
        mastery = 0,
        studySeconds = 0,
        completed = false,
        createdAt = System.currentTimeMillis(),
        updatedAt = System.currentTimeMillis(),
    )
}

/**
 * 档案级备份：one profile's courses + attempts + knowledge docs in a
 * single JSON document (the existing per-course format, plus profile
 * metadata). Importing always creates a NEW profile with remapped ids,
 * so a backup can never overwrite another profile's rows on this device.
 */
object ProfileBackupCodec {
    const val FORMAT: String = "cognara-profile-backup-v1"

    fun isProfileBackup(text: String): Boolean = text.contains(FORMAT)

    fun encode(
        profile: LearnerProfile,
        courses: List<Course>,
        attempts: List<AttemptRecord>,
        docs: List<KnowledgeDoc>,
    ): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("note", "COGNARA 本地档案备份；导入会新建一个档案，不覆盖现有数据。")
        root.put(
            "profile",
            JSONObject()
                .put("name", profile.name)
                .put("colorSeed", profile.colorSeed),
        )
        val courseArr = JSONArray()
        courses.forEach { courseArr.put(JSONObject(CourseJson.encodeCourse(it))) }
        root.put("courses", courseArr)
        val attemptArr = JSONArray()
        attempts.forEach { a ->
            attemptArr.put(
                JSONObject()
                    .put("id", a.id).put("courseId", a.courseId)
                    .put("courseTitle", a.courseTitle).put("sceneTitle", a.sceneTitle)
                    .put("correct", a.correct).put("total", a.total).put("at", a.at),
            )
        }
        root.put("attempts", attemptArr)
        val docArr = JSONArray()
        docs.forEach { d ->
            docArr.put(
                JSONObject()
                    .put("id", d.id).put("title", d.title).put("folder", d.folder)
                    .put("content", d.content).put("source", d.source)
                    .put("createdAt", d.createdAt).put("updatedAt", d.updatedAt),
            )
        }
        root.put("docs", docArr)
        return root.toString(2)
    }

    fun decode(text: String): ProfileBackup? {
        val json = CourseJson.extractJson(text) ?: return null
        return try {
            val root = JSONObject(json)
            if (root.optString("format") != FORMAT) return null
            val profileObj = root.optJSONObject("profile")
            val courses = mutableListOf<Course>()
            val courseArr = root.optJSONArray("courses") ?: JSONArray()
            for (i in 0 until courseArr.length()) {
                val obj = courseArr.optJSONObject(i) ?: continue
                CourseJson.decodeCourse(obj.toString())?.let { courses.add(it) }
            }
            val attempts = mutableListOf<AttemptRecord>()
            val attemptArr = root.optJSONArray("attempts") ?: JSONArray()
            for (i in 0 until attemptArr.length()) {
                val obj = attemptArr.optJSONObject(i) ?: continue
                attempts.add(
                    AttemptRecord(
                        id = obj.optString("id").ifBlank { newId() },
                        courseId = obj.optString("courseId"),
                        courseTitle = obj.optString("courseTitle"),
                        sceneTitle = obj.optString("sceneTitle"),
                        correct = obj.optInt("correct", 0),
                        total = obj.optInt("total", 0),
                        at = obj.optLong("at", System.currentTimeMillis()),
                    ),
                )
            }
            val docs = mutableListOf<KnowledgeDoc>()
            val docArr = root.optJSONArray("docs") ?: JSONArray()
            for (i in 0 until docArr.length()) {
                val obj = docArr.optJSONObject(i) ?: continue
                docs.add(
                    KnowledgeDoc(
                        id = obj.optString("id").ifBlank { newId() },
                        title = obj.optString("title"),
                        folder = obj.optString("folder"),
                        content = obj.optString("content"),
                        source = obj.optString("source"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                    ),
                )
            }
            ProfileBackup(
                profileName = ProfileLogic.normalizeName(
                    profileObj?.optString("name").orEmpty(),
                ).ifBlank { DEFAULT_PROFILE_NAME },
                colorSeed = profileObj?.optInt("colorSeed", 0) ?: 0,
                courses = courses,
                attempts = attempts,
                docs = docs,
            )
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Remap every id for import into [newProfileId]: course ids are fresh
     * (attempts follow their course), doc/attempt ids are fresh, and all
     * rows belong to the new profile. Attempts whose course is not in the
     * backup are dropped rather than pointing at another profile's course.
     */
    fun remapForImport(
        backup: ProfileBackup,
        newProfileId: String,
        idGen: () -> String = { newId() },
    ): ProfileBackup {
        val profileId = ProfileLogic.normalizeId(newProfileId)
        val courseIdMap = backup.courses.associate { it.id to idGen() }
        return backup.copy(
            courses = backup.courses.map { course ->
                course.copy(id = courseIdMap.getValue(course.id), profileId = profileId)
            },
            attempts = backup.attempts.mapNotNull { attempt ->
                val mappedCourseId = courseIdMap[attempt.courseId] ?: return@mapNotNull null
                attempt.copy(id = idGen(), courseId = mappedCourseId, profileId = profileId)
            },
            docs = backup.docs.map { it.copy(id = idGen(), profileId = profileId) },
        )
    }
}
