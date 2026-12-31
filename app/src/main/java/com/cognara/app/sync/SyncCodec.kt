package com.cognara.app.sync

import com.cognara.app.data.AppSettings
import com.cognara.app.data.Course
import com.cognara.app.data.CourseJson
import com.cognara.app.data.DEFAULT_PROFILE_ID
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.ProfileLogic
import org.json.JSONArray
import org.json.JSONObject

/**
 * 同步载荷编解码：清单 JSON、每实体一个 JSON 文件、同步日志 JSON。
 *
 * 载荷先做键排序的规范化再算哈希与上传，保证同一内容在任何设备上
 * 哈希一致（org.json 的键序不作为依据）。设置载荷是字段白名单：
 * API Key 与同步密码根本不在 AppSettings 里、当前档案是设备本地
 * 偏好、接口地址 baseUrl/providerId 是设备本地连接配置（远程改它
 * 等于劫持本机请求去向），这些都不会进入同步内容；解码旧载荷时
 * 即使带有 baseUrl/providerId 也忽略，保留本机值。
 */
object SyncCodec {
    const val MANIFEST_FORMAT: String = "cognara-sync-manifest-v2"

    /** v1 清单只读兼容：哈希口径不同，迁移见 SyncManifestMigration。 */
    const val LEGACY_MANIFEST_FORMAT: String = "cognara-sync-manifest-v1"
    const val ENTITY_FORMAT: String = "cognara-sync-entity-v1"

    /* ---------------- manifest ---------------- */

    fun encodeManifest(manifest: SyncManifest): String {
        val root = JSONObject()
        root.put("format", MANIFEST_FORMAT)
        root.put("generatedAt", manifest.generatedAt)
        val entries = JSONArray()
        manifest.entries.sortedBy { it.key }.forEach { entry ->
            entries.put(
                JSONObject()
                    .put("kind", entry.kind.name)
                    .put("id", entry.id)
                    .put("updatedAt", entry.updatedAt)
                    .put("hash", entry.hash)
                    .put("deleted", entry.deleted),
            )
        }
        root.put("entries", entries)
        return canonical(root)
    }

    /** Null when the text is not a readable manifest (corrupt / foreign). */
    fun decodeManifest(text: String): SyncManifest? {
        if (text.isBlank()) return null
        return try {
            val root = JSONObject(text)
            val formatVersion = when (root.optString("format")) {
                MANIFEST_FORMAT -> SyncManifest.CURRENT_FORMAT_VERSION
                LEGACY_MANIFEST_FORMAT -> 1
                else -> return null
            }
            val arr = root.optJSONArray("entries") ?: JSONArray()
            val entries = mutableListOf<SyncManifestEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val kind = SyncEntityKind.fromName(obj.optString("kind")) ?: continue
                val id = obj.optString("id")
                // id 会拼进远程文件名：字符集不合规的条目直接跳过，
                // 防远程清单用 ../ 之类 id 做路径穿越。
                if (!SyncIdValidation.isValid(id)) continue
                entries.add(
                    SyncManifestEntry(
                        kind = kind,
                        id = id,
                        updatedAt = obj.optLong("updatedAt", 0L),
                        hash = obj.optString("hash"),
                        deleted = obj.optBoolean("deleted", false),
                    ),
                )
            }
            SyncManifest(entries, root.optLong("generatedAt", 0L), formatVersion)
        } catch (e: Exception) {
            null
        }
    }

    /* ---------------- entity payloads ---------------- */

    /** One local entity ready to compare/upload: manifest entry + payload. */
    data class LocalEntity(
        val entry: SyncManifestEntry,
        val payload: String,
    )

    private fun localEntity(
        kind: SyncEntityKind,
        id: String,
        updatedAt: Long,
        data: JSONObject,
    ): LocalEntity {
        val wrapper = JSONObject()
        wrapper.put("format", ENTITY_FORMAT)
        wrapper.put("kind", kind.name)
        wrapper.put("id", id)
        // updatedAt lives only in the manifest entry, not the payload:
        // including it in the hash would make identical settings /
        // default profiles on two devices look like a conflict.
        wrapper.put("data", data)
        val payload = canonical(wrapper)
        return LocalEntity(
            entry = SyncManifestEntry(kind, id, updatedAt, SyncHash.of(payload)),
            payload = payload,
        )
    }

    fun courseEntity(course: Course): LocalEntity = localEntity(
        SyncEntityKind.COURSE,
        course.id,
        course.updatedAt,
        // updatedAt 只进清单条目、不进载荷哈希（与档案/设置同一口径）：
        // 否则仅保存时间不同、内容相同的课程在两台设备上也判冲突。
        // 解码时用清单条目的 updatedAt 还原。
        JSONObject(CourseJson.encodeCourse(course)).apply { remove("updatedAt") },
    )

    fun docEntity(doc: KnowledgeDoc): LocalEntity = localEntity(
        SyncEntityKind.DOC,
        doc.id,
        doc.updatedAt,
        JSONObject()
            .put("id", doc.id)
            .put("title", doc.title)
            .put("folder", doc.folder)
            .put("content", doc.content)
            .put("source", doc.source)
            .put("createdAt", doc.createdAt)
            // updatedAt 同课程：只进清单条目，不进载荷哈希。
            .put("profileId", ProfileLogic.normalizeId(doc.profileId)),
    )

    fun profileEntity(profile: LearnerProfile): LocalEntity = localEntity(
        SyncEntityKind.PROFILE,
        profile.id,
        if (profile.updatedAt > 0) profile.updatedAt else profile.createdAt,
        // Timestamps excluded from the payload (see localEntity):
        // every device creates the default profile at a different
        // time, and that must not read as a content conflict.
        JSONObject()
            .put("id", profile.id)
            .put("name", profile.name)
            .put("colorSeed", profile.colorSeed),
    )

    fun settingsEntity(settings: AppSettings, updatedAt: Long): LocalEntity =
        localEntity(
            SyncEntityKind.SETTINGS,
            SYNC_SETTINGS_ID,
            updatedAt,
            encodeSettingsData(settings),
        )

    /**
     * Settings whitelist. Deliberately absent: API key and sync
     * password (stored separately, never synced), activeProfileId
     * (device-local preference) and providerId/baseUrl (device-local
     * connection config); applying remote settings keeps all of them.
     */
    fun encodeSettingsData(settings: AppSettings): JSONObject = JSONObject()
        .put("themeMode", settings.themeMode)
        .put("themePresetId", settings.themePresetId)
        // providerId / baseUrl 是设备本地连接配置，不同步：远程设置
        // 能改本机接口地址等于能把带 Key 的请求劫持到任意服务器。
        .put("model", settings.model)
        .put("ttsEnabled", settings.ttsEnabled)
        .put("ttsRate", settings.ttsRate.toDouble())
        .put("classmatesEnabled", settings.classmatesEnabled)
        .put("autoPlay", settings.autoPlay)
        .put("spotlightEnabled", settings.spotlightEnabled)
        .put("laserEnabled", settings.laserEnabled)
        .put("teacherName", settings.teacherName)
        .put("outlineModel", settings.outlineModel)
        .put("sceneModel", settings.sceneModel)
        .put("discussionModel", settings.discussionModel)
        .put("subtitleEnabled", settings.subtitleEnabled)
        .put("playbackSpeed", settings.playbackSpeed.toDouble())
        .put("ttsPitch", settings.ttsPitch.toDouble())
        .put("immersive", settings.immersive)
        .put("ttsVoicePreset", settings.ttsVoicePreset)
        .put("transcribeModel", settings.transcribeModel)
        .put("reasoningEffort", settings.reasoningEffort)
        .put("reasoningDialect", settings.reasoningDialect)

    fun decodeSettingsData(data: JSONObject): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = data.optString("themeMode").ifBlank { defaults.themeMode },
            themePresetId = data.optString("themePresetId")
                .ifBlank { defaults.themePresetId },
            // 旧版载荷可能带 providerId/baseUrl：一律忽略（不读），
            // 这里只是占位，applySyncedSettings 会换成本机值。
            providerId = defaults.providerId,
            baseUrl = defaults.baseUrl,
            model = data.optString("model").ifBlank { defaults.model },
            ttsEnabled = data.optBoolean("ttsEnabled", defaults.ttsEnabled),
            ttsRate = data.optDouble("ttsRate", defaults.ttsRate.toDouble()).toFloat(),
            classmatesEnabled = data.optBoolean(
                "classmatesEnabled", defaults.classmatesEnabled,
            ),
            autoPlay = data.optBoolean("autoPlay", defaults.autoPlay),
            spotlightEnabled = data.optBoolean(
                "spotlightEnabled", defaults.spotlightEnabled,
            ),
            laserEnabled = data.optBoolean("laserEnabled", defaults.laserEnabled),
            teacherName = data.optString("teacherName").ifBlank { defaults.teacherName },
            outlineModel = data.optString("outlineModel"),
            sceneModel = data.optString("sceneModel"),
            discussionModel = data.optString("discussionModel"),
            subtitleEnabled = data.optBoolean(
                "subtitleEnabled", defaults.subtitleEnabled,
            ),
            playbackSpeed = data.optDouble(
                "playbackSpeed", defaults.playbackSpeed.toDouble(),
            ).toFloat(),
            ttsPitch = data.optDouble("ttsPitch", defaults.ttsPitch.toDouble()).toFloat(),
            immersive = data.optBoolean("immersive", defaults.immersive),
            // Device-local; applySyncedSettings overwrites with the local value.
            activeProfileId = DEFAULT_PROFILE_ID,
            ttsVoicePreset = data.optString("ttsVoicePreset")
                .ifBlank { defaults.ttsVoicePreset },
            transcribeModel = data.optString("transcribeModel")
                .ifBlank { defaults.transcribeModel },
            reasoningEffort = data.optString("reasoningEffort")
                .ifBlank { defaults.reasoningEffort },
            reasoningDialect = data.optString("reasoningDialect")
                .ifBlank { defaults.reasoningDialect },
        )
    }

    /** A downloaded entity, decoded back to domain objects. */
    sealed interface DecodedEntity {
        val entry: SyncManifestEntry

        data class CourseEntity(
            override val entry: SyncManifestEntry,
            val course: Course,
        ) : DecodedEntity

        data class DocEntity(
            override val entry: SyncManifestEntry,
            val doc: KnowledgeDoc,
        ) : DecodedEntity

        data class ProfileEntity(
            override val entry: SyncManifestEntry,
            val profile: LearnerProfile,
        ) : DecodedEntity

        data class SettingsEntity(
            override val entry: SyncManifestEntry,
            val settings: AppSettings,
        ) : DecodedEntity
    }

    /**
     * Decode a downloaded payload. Null when unreadable or when the
     * payload hash does not match the manifest entry (corrupt upload
     * or a concurrent writer) — the caller reports it honestly
     * instead of applying half data.
     */
    fun decodeEntity(payload: String, expected: SyncManifestEntry): DecodedEntity? {
        if (SyncHash.of(payload) != expected.hash) return null
        return try {
            val root = JSONObject(payload)
            if (root.optString("format") != ENTITY_FORMAT) return null
            // 载荷自报的 kind/id 必须与清单条目一致，防张冠李戴覆盖。
            if (root.optString("kind") != expected.kind.name) return null
            if (root.optString("id") != expected.id) return null
            val data = root.optJSONObject("data") ?: return null
            when (expected.kind) {
                SyncEntityKind.COURSE -> {
                    // 同步下载是数据库口径，不做导入/模型的场景截断。
                    val decoded = CourseJson.decodeCourse(
                        data.toString(), truncateScenes = false,
                    ) ?: return null
                    if (decoded.id != expected.id) return null
                    // 载荷不带 updatedAt（v2 起）：用清单条目的还原，
                    // 旧载荷带的 updatedAt 也以清单为准保持一致。
                    val course = decoded.copy(updatedAt = expected.updatedAt)
                    DecodedEntity.CourseEntity(expected, course)
                }
                SyncEntityKind.DOC -> {
                    if (data.optString("id") != expected.id) return null
                    DecodedEntity.DocEntity(
                    expected,
                    KnowledgeDoc(
                        id = expected.id,
                        title = data.optString("title"),
                        folder = data.optString("folder"),
                        content = data.optString("content"),
                        source = data.optString("source"),
                        createdAt = data.optLong("createdAt", expected.updatedAt),
                        // 载荷不带 updatedAt（v2 起），以清单条目为准。
                        updatedAt = expected.updatedAt,
                        profileId = ProfileLogic.normalizeId(
                            data.optString("profileId"),
                        ),
                    ),
                    )
                }
                SyncEntityKind.PROFILE -> {
                    if (data.optString("id") != expected.id) return null
                    DecodedEntity.ProfileEntity(
                    expected,
                    LearnerProfile(
                        id = expected.id,
                        name = ProfileLogic.normalizeName(data.optString("name"))
                            .ifBlank { "未命名档案" },
                        colorSeed = data.optInt("colorSeed", 0),
                        // Payload carries no timestamps; the manifest
                        // entry's updatedAt is the best available stamp.
                        createdAt = expected.updatedAt,
                        updatedAt = expected.updatedAt,
                    ),
                    )
                }
                SyncEntityKind.SETTINGS -> DecodedEntity.SettingsEntity(
                    expected,
                    decodeSettingsData(data),
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    /* ---------------- sync log ---------------- */

    fun encodeLog(entries: List<SyncLogEntry>): String {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject()
                    .put("at", entry.at)
                    .put("success", entry.success)
                    .put("message", entry.message),
            )
        }
        return arr.toString()
    }

    fun decodeLog(text: String): List<SyncLogEntry> {
        if (text.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(text)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        SyncLogEntry(
                            at = obj.optLong("at", 0L),
                            success = obj.optBoolean("success", false),
                            message = obj.optString("message"),
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /* ---------------- canonical JSON ---------------- */

    /**
     * Key-sorted canonical JSON: same content -> same string -> same
     * hash on every device, regardless of org.json map ordering.
     */
    fun canonical(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "null"
        is JSONObject -> {
            val keys = mutableListOf<String>()
            val iterator = value.keys()
            while (iterator.hasNext()) keys.add(iterator.next())
            keys.sorted().joinToString(",", "{", "}") { key ->
                JSONObject.quote(key) + ":" + canonical(value.opt(key))
            }
        }
        is JSONArray -> (0 until value.length())
            .joinToString(",", "[", "]") { canonical(value.opt(it)) }
        is String -> JSONObject.quote(value)
        is Boolean -> value.toString()
        is Number -> canonicalNumber(value)
        else -> JSONObject.quote(value.toString())
    }

    private fun canonicalNumber(value: Number): String {
        val asDouble = value.toDouble()
        return if (asDouble == asDouble.toLong().toDouble() &&
            value !is Double && value !is Float
        ) {
            value.toLong().toString()
        } else {
            // Floats/doubles keep a stable decimal spelling (1.0, 0.95).
            asDouble.toString()
        }
    }
}
