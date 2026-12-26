package com.cognara.app

import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.CourseJson
import com.cognara.app.data.CourseShareCode
import com.cognara.app.data.DEFAULT_PROFILE_ID
import com.cognara.app.data.GenStepState
import com.cognara.app.data.GenerationChecklist
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.ProfileBackupCodec
import com.cognara.app.data.ProfileLogic
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.data.TtsVoicePresets
import com.cognara.app.data.WorkbenchContext
import com.cognara.app.data.WorkbenchMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * v0.4.0 分工 C：本地多档案过滤、分享码编解码、档案备份、上下文压缩
 * 阈值、@引用、生成清单与音色预设的纯逻辑测试。
 */
@RunWith(RobolectricTestRunner::class)
class CognaraV4ProfileTest {

    private fun course(
        id: String,
        profileId: String,
        title: String = "课程$id",
    ): Course = Course(
        id = id,
        title = title,
        topic = "主题",
        summary = "简介",
        scenes = listOf(
            Scene(type = SceneType.SLIDE, title = "第一页", body = "内容", bullets = listOf("要点")),
            Scene(
                type = SceneType.QUIZ, title = "测验",
                questions = listOf(
                    com.cognara.app.data.QuizQuestion(
                        prompt = "1+1=?", options = listOf("1", "2"), answer = listOf(1),
                    ),
                ),
            ),
        ),
        profileId = profileId,
    )

    @Test
    fun profileFilterIsolatesCoursesAttemptsAndDocs() {
        val courses = listOf(
            course("a", "p1"), course("b", "p2"), course("c", DEFAULT_PROFILE_ID),
        )
        assertEquals(
            listOf("a"),
            ProfileLogic.filterByProfile(courses, "p1") { it.profileId }.map { it.id },
        )
        val attempts = listOf(
            AttemptRecord(id = "1", courseId = "a", profileId = "p1"),
            AttemptRecord(id = "2", courseId = "b", profileId = "p2"),
        )
        assertEquals(
            listOf("2"),
            ProfileLogic.filterByProfile(attempts, "p2") { it.profileId }.map { it.id },
        )
        val docs = listOf(
            KnowledgeDoc(id = "d1", title = "甲", profileId = "p1"),
            KnowledgeDoc(id = "d2", title = "乙", profileId = "p2"),
        )
        assertEquals(
            listOf("d1"),
            ProfileLogic.filterByProfile(docs, "p1") { it.profileId }.map { it.id },
        )
    }

    @Test
    fun blankAndLegacyProfileIdsBelongToDefaultProfile() {
        assertEquals(DEFAULT_PROFILE_ID, ProfileLogic.normalizeId(null))
        assertEquals(DEFAULT_PROFILE_ID, ProfileLogic.normalizeId(""))
        assertEquals(DEFAULT_PROFILE_ID, ProfileLogic.normalizeId("  "))
        assertTrue(ProfileLogic.belongsTo("", DEFAULT_PROFILE_ID))
        assertTrue(ProfileLogic.belongsTo(null, null))
        assertFalse(ProfileLogic.belongsTo("p1", DEFAULT_PROFILE_ID))
        // Old course JSON without profileId decodes into the default profile.
        val legacyJson = CourseJson.encodeCourse(course("x", "p9"))
            .replace(Regex("\"profileId\":\\s*\"p9\",?"), "")
        val decoded = CourseJson.decodeCourse(legacyJson)
        assertNotNull(decoded)
        assertEquals(DEFAULT_PROFILE_ID, decoded!!.profileId)
    }

    @Test
    fun deleteRulesProtectLastProfileAndPickFallback() {
        val only = listOf(LearnerProfile(id = "p1", name = "甲", createdAt = 1))
        assertFalse(ProfileLogic.canDelete(only, "p1"))
        val two = only + LearnerProfile(id = "p2", name = "乙", createdAt = 2)
        assertTrue(ProfileLogic.canDelete(two, "p1"))
        assertFalse(ProfileLogic.canDelete(two, "missing"))
        assertEquals("p2", ProfileLogic.fallbackAfterDelete(two, "p1")?.id)
        assertEquals("p1", ProfileLogic.fallbackAfterDelete(two, "p2")?.id)
        assertNull(ProfileLogic.fallbackAfterDelete(only, "p1"))
    }

    @Test
    fun profileNameNormalizationAndDuplicateCheck() {
        assertEquals("小 明", ProfileLogic.normalizeName("  小   明  "))
        assertEquals("", ProfileLogic.normalizeName("   "))
        assertEquals(16, ProfileLogic.normalizeName("一二三四五六七八九十甲乙丙丁戊己庚辛").length)
        val profiles = listOf(LearnerProfile(id = "p1", name = "小明"))
        assertTrue(ProfileLogic.isNameTaken(profiles, " 小明 "))
        assertFalse(ProfileLogic.isNameTaken(profiles, "小明", exceptId = "p1"))
        assertFalse(ProfileLogic.isNameTaken(profiles, "小红"))
        // Avatar seed is stable for the same nickname.
        assertEquals(
            ProfileLogic.colorSeedFor("小明"),
            ProfileLogic.colorSeedFor(" 小明 "),
        )
    }

    @Test
    fun shareCodeRoundTripsCourse() {
        val original = course("orig", "p1", title = "光合作用").copy(
            progressScene = 1, mastery = 80, studySeconds = 600, completed = true,
        )
        val code = CourseShareCode.encode(original)
        assertTrue(CourseShareCode.isShareCode(code))
        assertTrue(code.contains("离线分享码"))
        val decoded = CourseShareCode.decode(code)
        assertNotNull(decoded)
        assertEquals("光合作用", decoded!!.title)
        assertEquals(2, decoded.scenes.size)
        assertEquals("1+1=?", decoded.scenes[1].questions.first().prompt)
    }

    @Test
    fun shareCodeRejectsTamperedOrTruncatedText() {
        val code = CourseShareCode.encode(course("orig", "p1"))
        assertNull(CourseShareCode.decode("随便一段文字"))
        assertNull(CourseShareCode.decode(""))
        // Truncated paste (payload cut) must not import a half course.
        assertNull(CourseShareCode.decode(code.dropLast(12)))
        // Flip a payload character: CRC no longer matches.
        val payloadStart = code.indexOf(CourseShareCode.PREFIX) + CourseShareCode.PREFIX.length
        val flipped = code.substring(0, payloadStart) +
            (if (code[payloadStart] == 'A') 'B' else 'A') +
            code.substring(payloadStart + 1)
        assertNull(CourseShareCode.decode(flipped))
    }

    @Test
    fun shareCodeImportResetsProgressAndReassignsProfile() {
        val original = course("orig", "p1").copy(
            progressScene = 1, mastery = 90, studySeconds = 999, completed = true,
        )
        val imported = CourseShareCode.prepareImported(original, "p2", newCourseId = "copy1")
        assertEquals("copy1", imported.id)
        assertEquals("p2", imported.profileId)
        assertEquals(0, imported.progressScene)
        assertEquals(0, imported.mastery)
        assertEquals(0L, imported.studySeconds)
        assertFalse(imported.completed)
        assertEquals("分享码导入", imported.source)
        assertEquals(original.scenes.size, imported.scenes.size)
    }

    @Test
    fun profileBackupRoundTripsAndRemapsIds() {
        val profile = LearnerProfile(id = "p1", name = "小明", colorSeed = 42)
        val courses = listOf(course("c1", "p1"), course("c2", "p1"))
        val attempts = listOf(
            AttemptRecord(
                id = "a1", courseId = "c1", courseTitle = "课程c1",
                sceneTitle = "测验", correct = 1, total = 2, profileId = "p1",
            ),
            // Attempt for a course outside the backup: dropped on remap.
            AttemptRecord(id = "a2", courseId = "ghost", profileId = "p1"),
        )
        val docs = listOf(
            KnowledgeDoc(id = "d1", title = "课文", content = "内容", profileId = "p1"),
        )
        val text = ProfileBackupCodec.encode(profile, courses, attempts, docs)
        assertTrue(ProfileBackupCodec.isProfileBackup(text))
        val decoded = ProfileBackupCodec.decode(text)
        assertNotNull(decoded)
        assertEquals("小明", decoded!!.profileName)
        assertEquals(42, decoded.colorSeed)
        assertEquals(2, decoded.courses.size)
        assertEquals(2, decoded.attempts.size)
        assertEquals(1, decoded.docs.size)

        var counter = 0
        val remapped = ProfileBackupCodec.remapForImport(decoded, "p-new") {
            "new-${counter++}"
        }
        assertTrue(remapped.courses.all { it.profileId == "p-new" })
        assertTrue(remapped.courses.none { it.id in setOf("c1", "c2") })
        assertEquals(1, remapped.attempts.size)
        assertEquals(remapped.courses[0].id, remapped.attempts[0].courseId)
        assertEquals("p-new", remapped.attempts[0].profileId)
        assertTrue(remapped.docs.all { it.profileId == "p-new" && it.id != "d1" })
        // Not a backup at all.
        assertNull(ProfileBackupCodec.decode("{\"format\":\"other\"}"))
        assertNull(ProfileBackupCodec.decode("not json"))
    }

    @Test
    fun contextTokenEstimateAndCompressionThreshold() {
        assertEquals(0, WorkbenchContext.estimateTokens(""))
        // CJK ~1 token per char.
        assertEquals(4, WorkbenchContext.estimateTokens("光合作用"))
        // ASCII ~4 chars per token, whitespace free.
        assertEquals(3, WorkbenchContext.estimateTokens("hello world"))
        assertFalse(
            WorkbenchContext.needsCompression(
                WorkbenchContext.COMPRESSION_THRESHOLD_TOKENS,
            ),
        )
        assertTrue(
            WorkbenchContext.needsCompression(
                WorkbenchContext.COMPRESSION_THRESHOLD_TOKENS + 1,
            ),
        )
        val longMessages = List(20) {
            WorkbenchMessage(role = "user", content = "光".repeat(400))
        }
        assertTrue(
            WorkbenchContext.needsCompression(
                WorkbenchContext.estimateTokens(longMessages),
            ),
        )
    }

    @Test
    fun contextCompressionKeepsRecentAndShrinks() {
        val messages = (1..12).map { i ->
            WorkbenchMessage(
                role = if (i % 2 == 0) "assistant" else "user",
                content = "第 $i 条消息，讲了很多很多内容。".repeat(10),
                at = i.toLong(),
            )
        }
        val compressed = WorkbenchContext.compress(messages)
        assertEquals(WorkbenchContext.KEEP_RECENT_MESSAGES + 1, compressed.size)
        assertTrue(compressed.first().content.contains("本地摘要压缩"))
        assertTrue(compressed.first().content.contains("未使用模型"))
        // Recent messages verbatim and in order.
        assertEquals(messages.takeLast(4).map { it.id }, compressed.takeLast(4).map { it.id })
        assertTrue(
            WorkbenchContext.estimateTokens(compressed) <
                WorkbenchContext.estimateTokens(messages),
        )
        // Already short: no-op.
        val short = messages.take(3)
        assertEquals(short, WorkbenchContext.compress(short))
    }

    @Test
    fun mentionQueryInsertAndResolve() {
        assertEquals("", WorkbenchContext.mentionQuery("帮我规划 @"))
        assertEquals("光合", WorkbenchContext.mentionQuery("参考 @光合"))
        assertEquals("课文", WorkbenchContext.mentionQuery("参考 @《课文"))
        assertNull(WorkbenchContext.mentionQuery("没有引用"))
        assertNull(WorkbenchContext.mentionQuery("@《课文》 之后继续写"))
        assertNull(WorkbenchContext.mentionQuery("@课文 之后"))

        val inserted = WorkbenchContext.insertMention("参考 @光合", "光合作用课文")
        assertEquals("参考 @《光合作用课文》 ", inserted)
        assertNull(WorkbenchContext.mentionQuery(inserted))

        val docs = listOf(
            KnowledgeDoc(id = "d1", title = "光合作用课文", content = "植物内容"),
            KnowledgeDoc(id = "d2", title = "牛顿定律", content = "力学内容"),
        )
        val referenced = WorkbenchContext.referencedDocs(inserted, docs)
        assertEquals(listOf("d1"), referenced.map { it.id })
        val picked = WorkbenchContext.referencedDocs("规划一下", docs, setOf("d2"))
        assertEquals(listOf("d2"), picked.map { it.id })
        val material = WorkbenchContext.referencedMaterial(referenced)
        assertTrue(material.contains("【引用资料：光合作用课文】"))
        assertTrue(material.contains("植物内容"))
        assertEquals("", WorkbenchContext.referencedMaterial(emptyList()))
    }

    @Test
    fun generationChecklistTransitions() {
        val plan = GenerationChecklist.activate(GenerationChecklist.STEP_PLAN)
        assertEquals(GenStepState.ACTIVE, plan[0].state)
        assertEquals(GenStepState.PENDING, plan[1].state)

        val outline = GenerationChecklist.outlineDone()
        assertEquals(GenStepState.DONE, outline[0].state)
        assertEquals(GenStepState.DONE, outline[1].state)
        assertEquals(GenStepState.PENDING, outline[2].state)

        val scenes = GenerationChecklist.activate(GenerationChecklist.STEP_SCENES)
        assertEquals(GenStepState.DONE, scenes[1].state)
        assertEquals(GenStepState.ACTIVE, scenes[2].state)

        val failed = GenerationChecklist.fail(scenes)
        assertEquals(GenStepState.FAILED, failed[2].state)
        assertEquals(GenStepState.DONE, failed[0].state)

        val done = GenerationChecklist.complete()
        assertTrue(done.all { it.state == GenStepState.DONE })
        assertEquals(
            listOf("规划", "大纲", "逐场景生成", "完成（校验并保存）"),
            done.map { it.label },
        )
    }

    @Test
    fun ttsVoicePresetsResolveAndStayInSafeRange() {
        val calm = TtsVoicePresets.byId("TEACHER_CALM")
        assertNotNull(calm)
        assertEquals("老师沉稳", calm!!.label)
        val lively = TtsVoicePresets.byId("CLASSMATE_LIVELY")
        assertNotNull(lively)
        assertTrue(lively!!.pitch > calm.pitch)
        assertTrue(lively.rate > calm.rate)
        assertNull(TtsVoicePresets.byId(TtsVoicePresets.CUSTOM_ID))
        assertNull(TtsVoicePresets.byId("UNKNOWN"))
        assertNull(TtsVoicePresets.byId(null))
        // TeacherTts clamps to 0.5..2.0; presets must already be inside.
        TtsVoicePresets.all.forEach { preset ->
            assertTrue(preset.rate in 0.5f..2.0f)
            assertTrue(preset.pitch in 0.5f..2.0f)
        }
    }

    @Test
    fun decodeCourseDedupesSceneIdsAndCapsScenes() {
        // v0.5.0: model/import payloads with repeated scene ids must not
        // make edit/delete act on several pages at once; oversized
        // payloads are truncated instead of exhausting memory.
        val scenes = (1..80).joinToString(",") { i ->
            "{\"id\":\"dup\",\"type\":\"SLIDE\",\"title\":\"第${i}页\"}"
        }
        val decoded = CourseJson.decodeCourse(
            "{\"id\":\"c1\",\"title\":\"课\",\"scenes\":[$scenes]}",
        )!!
        assertEquals(CourseJson.MAX_SCENES, decoded.scenes.size)
        assertEquals(decoded.scenes.size, decoded.scenes.map { it.id }.toSet().size)
    }

    @Test
    fun courseJsonCarriesProfileId() {
        val encoded = CourseJson.encodeCourse(course("c1", "p7"))
        assertTrue(encoded.contains("\"profileId\""))
        assertEquals("p7", CourseJson.decodeCourse(encoded)!!.profileId)
    }
}
