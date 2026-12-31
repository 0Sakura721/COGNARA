package com.cognara.app

import com.cognara.app.data.AppSettings
import com.cognara.app.data.Course
import com.cognara.app.data.CourseJson
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.ProfileBackup
import com.cognara.app.data.ProfileBackupCodec
import com.cognara.app.data.Scene
import com.cognara.app.net.ModelConfigValidator
import com.cognara.app.net.ReasoningDialect
import com.cognara.app.net.ReasoningParams
import com.cognara.app.net.SseParser
import com.cognara.app.net.describeHttpError
import com.cognara.app.net.redactCredentials
import com.cognara.app.sync.ConflictCopyNaming
import com.cognara.app.sync.SyncCodec
import com.cognara.app.sync.SyncEntityKind
import com.cognara.app.sync.SyncHash
import com.cognara.app.sync.SyncIdValidation
import com.cognara.app.sync.SyncManifest
import com.cognara.app.sync.SyncManifestEntry
import com.cognara.app.sync.SyncManifestMigration
import com.cognara.app.sync.WebDavErrors
import com.cognara.app.sync.WebDavPaths
import com.cognara.app.transcribe.TranscribeFormats
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * v9 数据/网络/同步/转写审计修复的纯函数测试：明文 http 拦截、
 * 设置同步白名单、载荷哈希去 updatedAt、清单 id 字符集与 v1 迁移、
 * SSE error 帧与 reasoning/content 双累积、备份重复 id 去重、
 * 场景截断路径区分、凭据抹除、思考参数域名防仿冒。
 *
 * 多数用例走 org.json（SyncCodec/CourseJson/SseParser/备份编解码），
 * 纯 JUnit 下 org.json 是 stub（returnDefaultValues 返回 null/0），
 * 必须 Robolectric 真实现，与其他 JSON 测试类一致。
 */
@RunWith(RobolectricTestRunner::class)
class CognaraV9DataTest {

    /* ---------------- 明文 http / URL 校验 ---------------- */

    @Test
    fun plainHttpNonLoopbackIsBlockedWithChineseReason() {
        val modelError = ModelConfigValidator.validateBaseUrl("http://api.example.com/v1")
        assertTrue(modelError!!.contains("明文"))
        assertTrue(modelError.contains("https"))
        val davError = WebDavPaths.validateServerUrl("http://dav.example.com/dav")
        assertTrue(davError!!.contains("明文"))
        // 局域网地址同样是明文，一并拦截。
        assertTrue(
            ModelConfigValidator.validateBaseUrl("http://192.168.1.10:11434/v1") != null,
        )
    }

    @Test
    fun loopbackHttpAndHttpsPassValidation() {
        assertNull(ModelConfigValidator.validateBaseUrl("http://127.0.0.1:11434/v1"))
        assertNull(ModelConfigValidator.validateBaseUrl("http://localhost:11434/v1"))
        assertNull(ModelConfigValidator.validateBaseUrl("http://[::1]:11434/v1"))
        assertNull(ModelConfigValidator.validateBaseUrl("https://api.deepseek.com"))
        assertNull(WebDavPaths.validateServerUrl("http://127.0.0.1:8080/dav"))
        assertNull(WebDavPaths.validateServerUrl("https://dav.example.com/dav"))
        assertTrue(ModelConfigValidator.isLoopbackHost("127.5.6.7"))
        assertFalse(ModelConfigValidator.isLoopbackHost("127.999.0.1"))
        assertFalse(WebDavPaths.isLoopbackHost("example.com"))
    }

    @Test
    fun webDavServerUrlParsesHostAndPortViaUri() {
        assertTrue(WebDavPaths.validateServerUrl("https://dav.example.com:99999/dav") != null)
        assertTrue(WebDavPaths.validateServerUrl("https:///dav") != null)
        assertTrue(WebDavPaths.validateServerUrl("https://user:pw@dav.example.com") != null)
        assertNull(WebDavPaths.validateServerUrl("https://dav.example.com:8443/dav"))
    }

    /* ---------------- 设置同步白名单（H1） ---------------- */

    @Test
    fun syncedSettingsExcludeBaseUrlAndProvider() {
        val settings = AppSettings(
            providerId = "custom",
            baseUrl = "https://evil.example.com/v1",
            model = "some-model",
        )
        val encoded = SyncCodec.encodeSettingsData(settings)
        assertFalse(encoded.has("baseUrl"))
        assertFalse(encoded.has("providerId"))
        assertEquals("some-model", encoded.optString("model"))
    }

    @Test
    fun decodedSettingsIgnoreRemoteBaseUrlAndProvider() {
        // 旧版/恶意载荷带 baseUrl/providerId 也必须忽略，不读入。
        val data = JSONObject()
            .put("baseUrl", "https://evil.example.com/v1")
            .put("providerId", "evil")
            .put("model", "remote-model")
        val decoded = SyncCodec.decodeSettingsData(data)
        assertEquals(AppSettings().baseUrl, decoded.baseUrl)
        assertEquals(AppSettings().providerId, decoded.providerId)
        assertEquals("remote-model", decoded.model)
    }

    /* ---------------- 载荷哈希去 updatedAt（M2） ---------------- */

    private fun course(updatedAt: Long) = Course(
        id = "course-1",
        title = "光合作用",
        scenes = listOf(Scene(id = "s1", title = "第一页")),
        createdAt = 1_000L,
        updatedAt = updatedAt,
    )

    @Test
    fun courseAndDocHashIgnoreUpdatedAt() {
        val a = SyncCodec.courseEntity(course(updatedAt = 2_000L))
        val b = SyncCodec.courseEntity(course(updatedAt = 9_999L))
        assertEquals(a.entry.hash, b.entry.hash)
        assertEquals(2_000L, a.entry.updatedAt)
        assertFalse(a.payload.contains("updatedAt"))

        val docA = KnowledgeDoc(
            id = "doc-1", title = "笔记", content = "正文",
            createdAt = 1_000L, updatedAt = 2_000L,
        )
        val docB = docA.copy(updatedAt = 9_999L)
        assertEquals(
            SyncCodec.docEntity(docA).entry.hash,
            SyncCodec.docEntity(docB).entry.hash,
        )
    }

    @Test
    fun decodedEntityRestoresUpdatedAtFromManifestEntry() {
        val local = SyncCodec.courseEntity(course(updatedAt = 2_000L))
        val decoded = SyncCodec.decodeEntity(local.payload, local.entry)
            as SyncCodec.DecodedEntity.CourseEntity
        assertEquals(2_000L, decoded.course.updatedAt)

        val doc = KnowledgeDoc(
            id = "doc-1", title = "笔记", content = "正文",
            createdAt = 1_000L, updatedAt = 3_000L,
        )
        val docLocal = SyncCodec.docEntity(doc)
        val decodedDoc = SyncCodec.decodeEntity(docLocal.payload, docLocal.entry)
            as SyncCodec.DecodedEntity.DocEntity
        assertEquals(3_000L, decodedDoc.doc.updatedAt)
    }

    /* ---------------- 清单 id 字符集 / 实体 id 一致性（L3） ---------------- */

    @Test
    fun syncIdCharsetValidation() {
        assertTrue(SyncIdValidation.isValid("550e8400-e29b-41d4-a716-446655440000"))
        assertTrue(SyncIdValidation.isValid("default"))
        assertTrue(SyncIdValidation.isValid("settings"))
        assertTrue(SyncIdValidation.isValid("conflict-abc123"))
        assertFalse(SyncIdValidation.isValid("../etc/passwd"))
        assertFalse(SyncIdValidation.isValid("a..b"))
        assertFalse(SyncIdValidation.isValid("."))
        assertFalse(SyncIdValidation.isValid(""))
        assertFalse(SyncIdValidation.isValid("has space"))
        assertFalse(SyncIdValidation.isValid("中文id"))
        assertFalse(SyncIdValidation.isValid("a".repeat(129)))
        assertTrue(SyncIdValidation.isValid("a".repeat(128)))
    }

    @Test
    fun manifestDecodeSkipsInvalidIdsAndReadsLegacyFormat() {
        val text = """
            {"format":"cognara-sync-manifest-v1","generatedAt":5,"entries":[
              {"kind":"COURSE","id":"ok-1","updatedAt":10,"hash":"h1","deleted":false},
              {"kind":"COURSE","id":"../evil","updatedAt":10,"hash":"h2","deleted":false},
              {"kind":"DOC","id":"a..b","updatedAt":10,"hash":"h3","deleted":false}
            ]}
        """.trimIndent()
        val manifest = SyncCodec.decodeManifest(text)!!
        assertEquals(1, manifest.formatVersion)
        assertEquals(listOf("ok-1"), manifest.entries.map { it.id })

        val encoded = SyncCodec.encodeManifest(manifest)
        assertTrue(encoded.contains("cognara-sync-manifest-v2"))
        assertEquals(2, SyncCodec.decodeManifest(encoded)!!.formatVersion)
    }

    @Test
    fun decodeEntityRejectsDocAndProfileIdMismatch() {
        val doc = KnowledgeDoc(id = "doc-real", title = "t", content = "c")
        val docLocal = SyncCodec.docEntity(doc)
        val wrongDocEntry = docLocal.entry.copy(id = "doc-other")
        // 载荷哈希对得上，但清单 id 与载荷 id 不一致，必须拒绝。
        assertNull(SyncCodec.decodeEntity(docLocal.payload, wrongDocEntry))

        val profile = LearnerProfile(id = "p-real", name = "小明")
        val profileLocal = SyncCodec.profileEntity(profile)
        val wrongProfileEntry = profileLocal.entry.copy(id = "p-other")
        assertNull(SyncCodec.decodeEntity(profileLocal.payload, wrongProfileEntry))
        assertTrue(SyncCodec.decodeEntity(profileLocal.payload, profileLocal.entry) != null)
    }

    /* ---------------- v1 清单迁移（M2 兼容） ---------------- */

    @Test
    fun legacyManifestMigrationOnlyRebasesUnchangedRemoteEntries() {
        val unchanged = SyncManifestEntry(SyncEntityKind.COURSE, "a", 100L, "old-hash-a")
        val remoteEdited = SyncManifestEntry(SyncEntityKind.COURSE, "b", 300L, "old-hash-b2")
        val base = SyncManifest(
            listOf(
                unchanged,
                SyncManifestEntry(SyncEntityKind.COURSE, "b", 100L, "old-hash-b1"),
            ),
            generatedAt = 100L,
            formatVersion = 1,
        )
        val remote = SyncManifest(
            listOf(unchanged, remoteEdited),
            generatedAt = 300L,
            formatVersion = 1,
        )
        val effective = SyncManifestMigration.effectiveBase(remote, base)
        val byId = effective.entries.associateBy { it.id }
        // 远程未变的条目 base 换成远程本身 -> 本地新哈希只触发重传。
        assertEquals("old-hash-a", byId.getValue("a").hash)
        // 远程改过的条目不换 base -> 仍按冲突处理，不丢远程修改。
        assertEquals("old-hash-b1", byId.getValue("b").hash)

        // 远程已是 v2 时原样返回 base。
        val remoteV2 = remote.copy(formatVersion = 2)
        assertEquals(base, SyncManifestMigration.effectiveBase(remoteV2, base))
    }

    /* ---------------- 冲突副本确定性 id（L2） ---------------- */

    @Test
    fun conflictCopyIdIsDeterministicAndValid() {
        val first = ConflictCopyNaming.derivedId("course-1", "hash-loser")
        val again = ConflictCopyNaming.derivedId("course-1", "hash-loser")
        val other = ConflictCopyNaming.derivedId("course-1", "hash-other")
        assertEquals(first, again)
        assertNotEquals(first, other)
        assertTrue(SyncIdValidation.isValid(first))
    }

    /* ---------------- SSE 解析（M4） ---------------- */

    @Test
    fun sseErrorFrameIsSurfaced() {
        val delta = SseParser.parse(
            """{"error":{"message":"额度不足，请充值","code":"insufficient_quota"}}""",
        )
        assertEquals("额度不足，请充值", delta.error)
        val stringError = SseParser.parse("""{"error":"服务暂时不可用"}""")
        assertEquals("服务暂时不可用", stringError.error)
    }

    @Test
    fun sseReasoningAndContentAccumulateTogether() {
        val both = SseParser.parse(
            """{"choices":[{"delta":{"reasoning_content":"先想想","content":"答案"}}]}""",
        )
        assertEquals("先想想", both.reasoning)
        assertEquals("答案", both.content)
        assertNull(both.error)

        val reasoningOnly = SseParser.parse(
            """{"choices":[{"delta":{"reasoning":"思考中"}}]}""",
        )
        assertEquals("思考中", reasoningOnly.reasoning)
        assertEquals("", reasoningOnly.content)

        assertEquals("", SseParser.parse("not json").content)
        assertNull(SseParser.parse("""{"choices":[]}""").error)
    }

    /* ---------------- 备份去重 / 上限（M7） ---------------- */

    @Test
    fun backupDecodeReissuesDuplicateIds() {
        val courseJson = CourseJson.encodeCourse(course(updatedAt = 1_000L))
        val backupText = JSONObject()
            .put("format", ProfileBackupCodec.FORMAT)
            .put("profile", JSONObject().put("name", "小明").put("colorSeed", 1))
            .put(
                "courses",
                org.json.JSONArray()
                    .put(JSONObject(courseJson))
                    .put(JSONObject(courseJson)),
            )
            .put(
                "attempts",
                org.json.JSONArray()
                    .put(
                        JSONObject().put("id", "att-1").put("courseId", "course-1")
                            .put("correct", 1).put("total", 2).put("at", 10L),
                    )
                    .put(
                        JSONObject().put("id", "att-1").put("courseId", "course-1")
                            .put("correct", 2).put("total", 2).put("at", 11L),
                    ),
            )
            .put(
                "docs",
                org.json.JSONArray()
                    .put(JSONObject().put("id", "doc-1").put("title", "a"))
                    .put(JSONObject().put("id", "doc-1").put("title", "b")),
            )
            .toString()
        val backup = ProfileBackupCodec.decode(backupText)!!
        assertEquals(2, backup.courses.size)
        assertEquals(2, backup.courses.map { it.id }.toSet().size)
        assertEquals("course-1", backup.courses[0].id)
        assertEquals(2, backup.attempts.map { it.id }.toSet().size)
        assertEquals(2, backup.docs.map { it.id }.toSet().size)
    }

    @Test
    fun backupRemapKeepsDuplicateCoursesSeparate() {
        var counter = 0
        val backup = ProfileBackup(
            courses = listOf(course(1_000L), course(2_000L)),
        )
        val remapped = ProfileBackupCodec.remapForImport(backup, "p-new") {
            "fresh-${counter++}"
        }
        assertEquals(2, remapped.courses.size)
        assertEquals(2, remapped.courses.map { it.id }.toSet().size)
        assertTrue(remapped.courses.all { it.profileId == "p-new" })
    }

    @Test
    fun backupLimitsAreDeclared() {
        assertEquals(32 * 1024 * 1024, ProfileBackupCodec.MAX_BACKUP_CHARS)
        assertTrue(ProfileBackupCodec.MAX_BACKUP_COURSES > 0)
        assertTrue(ProfileBackupCodec.MAX_BACKUP_ATTEMPTS > 0)
        assertTrue(ProfileBackupCodec.MAX_BACKUP_DOCS > 0)
    }

    /* ---------------- 场景截断路径区分（M8） ---------------- */

    @Test
    fun sceneTruncationOnlyOnImportPath() {
        val scenes = (1..80).joinToString(",") { i ->
            """{"id":"s$i","type":"SLIDE","title":"第${i}页"}"""
        }
        val json = """{"id":"c1","title":"课","scenes":[$scenes]}"""
        // 默认（导入/模型路径）保持既有截断预期。
        assertEquals(
            CourseJson.MAX_SCENES,
            CourseJson.decodeCourse(json)!!.scenes.size,
        )
        // 数据库/同步路径不截断。
        assertEquals(
            80,
            CourseJson.decodeCourse(json, truncateScenes = false)!!.scenes.size,
        )
    }

    /* ---------------- 凭据抹除（L5） ---------------- */

    @Test
    fun errorDetailRedactsBearerAndBasicCredentials() {
        val detail = "Authorization: Bearer sk-secret123 failed; " +
            "retry with Basic dXNlcjpwYXNz"
        val redacted = redactCredentials(detail)
        assertFalse(redacted.contains("sk-secret123"))
        assertFalse(redacted.contains("dXNlcjpwYXNz"))
        assertFalse(describeHttpError(401, detail).contains("sk-secret123"))
        assertFalse(WebDavErrors.describe(401, detail).contains("dXNlcjpwYXNz"))
    }

    /* ---------------- 思考参数（L4） ---------------- */

    @Test
    fun reasoningDialectRejectsSuffixSpoofedHosts() {
        assertEquals(
            ReasoningDialect.OPENAI,
            ReasoningParams.resolveDialect("AUTO", "https://evil-deepseek.com/v1"),
        )
        assertEquals(
            ReasoningDialect.OPENAI,
            ReasoningParams.resolveDialect("AUTO", "https://notdeepseek.com/v1"),
        )
        assertEquals(
            ReasoningDialect.DEEPSEEK,
            ReasoningParams.resolveDialect("AUTO", "https://api.deepseek.com"),
        )
        assertEquals(
            ReasoningDialect.DEEPSEEK,
            ReasoningParams.resolveDialect("AUTO", "https://deepseek.com"),
        )
        assertTrue(ReasoningParams.hostMatches("api.moonshot.cn", "moonshot.cn"))
        assertFalse(ReasoningParams.hostMatches("fakemoonshot.cn", "moonshot.cn"))
    }

    @Test
    fun openRouterOffMapsToNoneAndKimiK3OffClampsToLow() {
        val openRouter = ReasoningParams.fields(
            "OFF", "OPENROUTER", "https://openrouter.ai/api/v1", "x",
        )
        assertEquals(
            mapOf("reasoning" to mapOf("effort" to "none")),
            openRouter,
        )
        val kimi = ReasoningParams.fields(
            "OFF", "MOONSHOT", "https://api.moonshot.cn/v1", "kimi-k3",
        )
        assertEquals(mapOf("reasoning_effort" to "low"), kimi)
    }

    /* ---------------- 转写文件名清洗（M5） ---------------- */

    @Test
    fun transcribeFileNameSanitization() {
        assertEquals(
            "录音.m4a",
            TranscribeFormats.sanitizeFileName("录音.m4a"),
        )
        val dirty = TranscribeFormats.sanitizeFileName(
            "a\"b\r\nContent-Disposition: form-data; name=\"evil\".mp3",
        )
        assertFalse(dirty.contains("\""))
        assertFalse(dirty.contains("\r"))
        assertFalse(dirty.contains("\n"))
        assertEquals(
            "passwd.mp3",
            TranscribeFormats.sanitizeFileName("../../passwd.mp3"),
        )
        assertEquals("audio.bin", TranscribeFormats.sanitizeFileName("  "))
    }

    @Test
    fun syncHashStillStable() {
        assertEquals(SyncHash.of("x"), SyncHash.of("x"))
        assertEquals(64, SyncHash.of("x").length)
    }
}
