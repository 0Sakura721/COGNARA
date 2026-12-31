package com.cognara.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cognara.app.agent.Generation
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.MaterialImport
import com.cognara.app.agent.SampleCourse
import com.cognara.app.agent.WebResearch
import com.cognara.app.data.AppSettings
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.CourseRepository
import com.cognara.app.data.CourseShareCode
import com.cognara.app.data.DEFAULT_PROFILE_ID
import com.cognara.app.data.GenerationChecklist
import com.cognara.app.data.GenerationStep
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.newId
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.ProfileBackupCodec
import com.cognara.app.data.ProfileLogic
import com.cognara.app.data.WorkbenchContext
import com.cognara.app.data.Milestone
import com.cognara.app.data.ModelUsage
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.data.SettingsStore
import com.cognara.app.data.WorkbenchMessage
import com.cognara.app.engine.ExportFiles
import com.cognara.app.engine.OcrEngine
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.VideoExport
import com.cognara.app.engine.ZipExporter
import com.cognara.app.net.ChatClient
import com.cognara.app.net.ConnectionTestResult
import com.cognara.app.net.ModelConfigValidator
import com.cognara.app.sync.SyncCodec
import com.cognara.app.sync.SyncConfig
import com.cognara.app.sync.SyncEngine
import com.cognara.app.sync.SyncLogEntry
import com.cognara.app.sync.SyncLogLogic
import com.cognara.app.sync.SyncStatus
import com.cognara.app.sync.SyncThrottle
import com.cognara.app.sync.WebDavPaths
import com.cognara.app.transcribe.TranscribeEngine
import com.cognara.app.transcribe.TranscribeOutcome
import com.cognara.app.transcribe.TranscribeProgress
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings-page connection probe state. */
data class ConnectionTestState(
    val testing: Boolean = false,
    val result: ConnectionTestResult? = null,
)

/** Per-profile row counts, for the profile manager / delete confirm. */
data class ProfileCounts(
    val courses: Int = 0,
    val attempts: Int = 0,
    val docs: Int = 0,
)

/**
 * A generation that failed on the model (after one automatic retry) and
 * fell back locally. The UI offers manual retry, optionally with a
 * different model for that one attempt.
 */
data class GenerationFailure(
    val label: String,
    val message: String,
    val modelUsed: String,
)

class CognaraViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = CourseRepository(app)
    private val settingsStore = SettingsStore(app)
    // One client per purpose: cancelling generation must not kill a
    // classroom question/discussion, and clearing a question must not kill
    // generation. (A single shared client made cancelCurrent hit whichever
    // request happened to be latest.)
    private val client = ChatClient()
    private val workbenchClient = ChatClient()
    private val askClient = ChatClient()
    private val discussionClient = ChatClient()

    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    // False until the first persisted settings emission lands. The UI
    // shows a neutral placeholder meanwhile so a cold start does not
    // flash the default theme before the user's theme arrives.
    private val _settingsLoaded = MutableStateFlow(false)
    val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

    // Unfiltered rows; everything the UI sees is scoped to the active
    // profile below, so profiles are fully isolated from each other.
    private val allCourses: StateFlow<List<Course>> = repository.courses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val allAttempts: StateFlow<List<AttemptRecord>> = repository.attempts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val allDocs: StateFlow<List<KnowledgeDoc>> = repository.docs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val profiles: StateFlow<List<LearnerProfile>> = repository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeProfile: StateFlow<LearnerProfile?> =
        combine(profiles, settings) { list, current ->
            list.firstOrNull { it.id == ProfileLogic.normalizeId(current.activeProfileId) }
                ?: list.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val courses: StateFlow<List<Course>> =
        combine(allCourses, settings) { list, current ->
            ProfileLogic.filterByProfile(list, current.activeProfileId) { it.profileId }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val attempts: StateFlow<List<AttemptRecord>> =
        combine(allAttempts, settings) { list, current ->
            ProfileLogic.filterByProfile(list, current.activeProfileId) { it.profileId }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val docs: StateFlow<List<KnowledgeDoc>> =
        combine(allDocs, settings) { list, current ->
            ProfileLogic.filterByProfile(list, current.activeProfileId) { it.profileId }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val profileCounts: StateFlow<Map<String, ProfileCounts>> =
        combine(allCourses, allAttempts, allDocs) { courseList, attemptList, docList ->
            val ids = (courseList.map { it.profileId } + attemptList.map { it.profileId } +
                docList.map { it.profileId }).map { ProfileLogic.normalizeId(it) }.toSet()
            ids.associateWith { id ->
                ProfileCounts(
                    courses = courseList.count { ProfileLogic.belongsTo(it.profileId, id) },
                    attempts = attemptList.count { ProfileLogic.belongsTo(it.profileId, id) },
                    docs = docList.count { ProfileLogic.belongsTo(it.profileId, id) },
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Cumulative estimated model usage, persisted in DataStore. */
    val usage: StateFlow<ModelUsage> = settingsStore.usage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelUsage())

    private val _hasKey = MutableStateFlow(false)
    val hasKey: StateFlow<Boolean> = _hasKey.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** True while any generation/rewrite job is running (derived from [busy]). */
    val generating: StateFlow<Boolean> = _busy.map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _streamPreview = MutableStateFlow("")
    val streamPreview: StateFlow<String> = _streamPreview.asStateFlow()

    private val _outline = MutableStateFlow<CourseOutline?>(null)
    val outline: StateFlow<CourseOutline?> = _outline.asStateFlow()

    private val _outlineFromModel = MutableStateFlow(false)
    val outlineFromModel: StateFlow<Boolean> = _outlineFromModel.asStateFlow()

    private val _askAnswer = MutableStateFlow("")
    val askAnswer: StateFlow<String> = _askAnswer.asStateFlow()
    private val _askBusy = MutableStateFlow(false)
    val askBusy: StateFlow<Boolean> = _askBusy.asStateFlow()

    private val _discussion = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val discussion: StateFlow<List<Pair<String, String>>> = _discussion.asStateFlow()
    private val _discussionFromModel = MutableStateFlow(false)
    val discussionFromModel: StateFlow<Boolean> = _discussionFromModel.asStateFlow()
    private val _discussionBusy = MutableStateFlow(false)
    val discussionBusy: StateFlow<Boolean> = _discussionBusy.asStateFlow()

    private val _workbench = MutableStateFlow<List<WorkbenchMessage>>(emptyList())
    val workbench: StateFlow<List<WorkbenchMessage>> = _workbench.asStateFlow()
    private val _workbenchBusy = MutableStateFlow(false)
    val workbenchBusy: StateFlow<Boolean> = _workbenchBusy.asStateFlow()

    private val _steerInstruction = MutableStateFlow("")
    /** Pending extra instruction applied to the next generation. */
    val steerInstruction: StateFlow<String> = _steerInstruction.asStateFlow()

    private val _connectionTest = MutableStateFlow(ConnectionTestState())
    val connectionTest: StateFlow<ConnectionTestState> = _connectionTest.asStateFlow()

    /** Export progress label (HTML / MP4 / classroom ZIP), null when idle. */
    private val _exportProgress = MutableStateFlow<String?>(null)
    val exportProgress: StateFlow<String?> = _exportProgress.asStateFlow()

    private val _generationSteps = MutableStateFlow<List<GenerationStep>>(emptyList())
    /** 规划→大纲→逐场景→完成 checklist for the current/last generation. */
    val generationSteps: StateFlow<List<GenerationStep>> = _generationSteps.asStateFlow()

    private val _generationFailure = MutableStateFlow<GenerationFailure?>(null)
    val generationFailure: StateFlow<GenerationFailure?> = _generationFailure.asStateFlow()

    /** Parameters of the last failed generation, for manual retry. */
    private var pendingRetry: RetryRequest? = null

    private sealed interface RetryRequest {
        data class Outline(
            val topic: String, val material: String, val useResearch: Boolean,
        ) : RetryRequest

        data class CourseGen(
            val topic: String,
            val material: String,
            val outline: CourseOutline,
            val useResearch: Boolean,
            val onDone: (Course) -> Unit,
        ) : RetryRequest

        data class Workbench(
            val text: String,
            val material: String,
            val history: List<WorkbenchMessage>,
        ) : RetryRequest
    }

    /** What the last web-research step did (source / downgrade), for the UI. */
    private val _researchNote = MutableStateFlow<String?>(null)
    val researchNote: StateFlow<String?> = _researchNote.asStateFlow()

    private var generationJob: Job? = null
    private var workbenchJob: Job? = null
    private var askJob: Job? = null
    private var discussionJob: Job? = null
    private var exportJob: Job? = null
    private var exportToken = 0
    // In-flight import / OCR keys: the same file, link or image must not
    // be imported twice by a double tap, and the work runs in
    // viewModelScope so switching tabs does not lose it.
    private val importInFlight = mutableSetOf<String>()
    private val ocrInFlight = mutableSetOf<String>()

    private fun beginImport(key: String): Boolean {
        synchronized(importInFlight) {
            if (!importInFlight.add(key)) {
                _message.value = "正在导入中，等它完成再试"
                return false
            }
        }
        return true
    }

    private fun endImport(key: String) {
        synchronized(importInFlight) { importInFlight.remove(key) }
    }
    private var connectionJob: Job? = null

    // Monotonic tokens: a cancelled job unwinding late must not clear the
    // busy/preview state (or overwrite the message) of the job that replaced it.
    private var generationToken = 0
    private var workbenchToken = 0
    private var askToken = 0
    private var discussionToken = 0
    private var discussionSceneId: String? = null

    // Serializes course/record writes so rapid edits cannot land out of order.
    private val saveMutex = Mutex()

    // Last successful research block, reused between outline and course
    // generation for the same topic instead of searching twice.
    private var researchCacheTopic: String = ""
    private var researchCacheBlock: String = ""


    init {
        viewModelScope.launch {
            runCatching { settingsStore.settings.first() }
            _settingsLoaded.value = true
        }
        val usageHook: (Int, Int) -> Unit = { input, output ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { settingsStore.recordUsage(input, output) }
            }
        }
        listOf(client, workbenchClient, askClient, discussionClient)
            .forEach { it.usageListener = usageHook }
        viewModelScope.launch(Dispatchers.IO) {
            _hasKey.value = settingsStore.hasApiKey()
            // Local profiles: fresh installs get the default profile row;
            // if the stored active id no longer exists (profile deleted),
            // fall back to the oldest remaining profile.
            runCatching {
                repository.ensureDefaultProfile()
                val list = repository.profiles.first()
                val stored = settingsStore.settings.first()
                if (list.none { it.id == ProfileLogic.normalizeId(stored.activeProfileId) }) {
                    val fallback = list.minByOrNull { it.createdAt }?.id ?: DEFAULT_PROFILE_ID
                    settingsStore.update { it.copy(activeProfileId = fallback) }
                }
            }
            // Seed the sample course only on first launch. Seeding whenever
            // the library is empty resurrected it after the user deleted
            // every course.
            if (!settingsStore.isSampleSeeded()) {
                if (repository.courses.first().isEmpty()) {
                    repository.save(SampleCourse.create())
                }
                settingsStore.markSampleSeeded()
            }
        }
    }

    private fun launchSave(block: suspend () -> Unit) {
        viewModelScope.launch {
            saveMutex.withLock { withContext(Dispatchers.IO) { block() } }
        }
    }

    /** Freshest copy of [course] from the flow, so stale snapshots cannot
     *  revert edits/progress made since the caller captured it. */
    private fun latestCourse(course: Course): Course =
        allCourses.value.firstOrNull { it.id == course.id } ?: course

    private fun activeProfileId(): String =
        ProfileLogic.normalizeId(settings.value.activeProfileId)

    /**
     * A profile captured at the start of an async operation may have been
     * deleted meanwhile; saving into it would orphan the row (invisible
     * in every profile). Fall back to the active profile in that case.
     */
    private fun existingProfileOrActive(profileId: String): String {
        val list = profiles.value
        return if (list.isEmpty() || list.any { it.id == profileId }) {
            ProfileLogic.normalizeId(profileId)
        } else {
            activeProfileId()
        }
    }

    fun clearMessage() { _message.value = null }
    fun showMessage(text: String) { _message.value = text }

    /**
     * Existing courses keep their owning profile (edits/progress); brand
     * new courses (generated / imported) belong to the active profile,
     * whatever placeholder profileId they were constructed with.
     */
    fun saveCourse(course: Course) {
        // Read-merge-write inside the save mutex: capturing a snapshot
        // before queueing let two rapid saves (edit + progress) revert
        // each other. Progress/mastery/study time only move forward.
        launchSave {
            val existing = allCourses.value.firstOrNull { it.id == course.id }
            val merged = if (existing == null) {
                course.copy(profileId = activeProfileId())
            } else {
                course.copy(
                    profileId = existing.profileId,
                    progressScene = maxOf(course.progressScene, existing.progressScene),
                    mastery = maxOf(course.mastery, existing.mastery),
                    studySeconds = maxOf(course.studySeconds, existing.studySeconds),
                    completed = course.completed || existing.completed,
                    materialDocIds = (existing.materialDocIds + course.materialDocIds).distinct(),
                    updatedAt = maxOf(course.updatedAt, existing.updatedAt),
                )
            }
            repository.save(merged)
        }
    }

    /* ---------------- local profiles ---------------- */

    fun createProfile(name: String) {
        val clean = ProfileLogic.normalizeName(name)
        if (clean.isEmpty()) {
            _message.value = "先给档案起个昵称"
            return
        }
        if (ProfileLogic.isNameTaken(profiles.value, clean)) {
            _message.value = "已经有叫「$clean」的档案了，换个昵称"
            return
        }
        val profile = LearnerProfile(
            name = clean,
            colorSeed = ProfileLogic.colorSeedFor(clean),
        )
        launchSave {
            repository.saveProfile(profile)
            settingsStore.update { it.copy(activeProfileId = profile.id) }
            clearProfileScopedState()
            _message.value = "已新建并切换到档案「$clean」，课程与记录与其它档案互不干扰"
        }
    }

    fun renameProfile(id: String, name: String) {
        val clean = ProfileLogic.normalizeName(name)
        val profile = profiles.value.firstOrNull { it.id == id } ?: return
        if (clean.isEmpty()) {
            _message.value = "昵称不能为空"
            return
        }
        if (ProfileLogic.isNameTaken(profiles.value, clean, exceptId = id)) {
            _message.value = "已经有叫「$clean」的档案了，换个昵称"
            return
        }
        launchSave {
            repository.saveProfile(profile.copy(name = clean))
            _message.value = "档案已改名为「$clean」"
        }
    }

    fun switchProfile(id: String) {
        val profile = profiles.value.firstOrNull { it.id == id } ?: return
        if (id == activeProfileId()) return
        // Serialized with create/delete (launchSave): a bare launch could
        // land after a delete of the same profile and leave
        // activeProfileId pointing at a deleted profile.
        launchSave {
            settingsStore.update { it.copy(activeProfileId = id) }
            clearProfileScopedState()
            _message.value = "已切换到档案「${profile.name}」"
        }
    }

    /**
     * Delete a profile together with its courses/attempts/docs. The UI
     * confirms first (with counts); the last profile cannot be deleted.
     */
    fun deleteProfile(id: String) {
        val list = profiles.value
        val profile = list.firstOrNull { it.id == id } ?: return
        if (!ProfileLogic.canDelete(list, id)) {
            _message.value = "至少保留一个档案，不能删除最后一个"
            return
        }
        val fallback = ProfileLogic.fallbackAfterDelete(list, id)
        launchSave {
            if (id == activeProfileId() && fallback != null) {
                settingsStore.update { it.copy(activeProfileId = fallback.id) }
                clearProfileScopedState()
            }
            repository.deleteProfileCascade(id)
            _message.value = "档案「${profile.name}」及其课程、作答记录和知识库资料已删除"
        }
    }

    /** Conversation/outline state must not leak across profiles. */
    private fun clearProfileScopedState() {
        // Cancel in-flight generation as well: otherwise the old profile's
        // outline/course completion leaks into the new profile (token bump
        // makes late callbacks no-ops).
        generationToken++
        client.cancelCurrent()
        generationJob?.cancel()
        _busy.value = null
        _streamPreview.value = ""
        _generationFailure.value = null
        _generationSteps.value = emptyList()
        pendingRetry = null
        _steerInstruction.value = ""
        workbenchToken++
        workbenchClient.cancelCurrent()
        workbenchJob?.cancel()
        _workbenchBusy.value = false
        _workbench.value = emptyList()
        _outline.value = null
        _outlineFromModel.value = false
        clearAsk()
        clearDiscussion()
        researchCacheTopic = ""
        researchCacheBlock = ""
    }

    fun deleteCourse(id: String) {
        launchSave {
            repository.delete(id)
            _message.value = "课程已删除"
        }
    }

    fun recordAttempt(course: Course, scene: Scene, correct: Int, total: Int) {
        // Mastery is the course-wide accuracy including this attempt, not
        // just the latest scene's score overwriting everything before it.
        val prior = attempts.value.filter { it.courseId == course.id && it.total > 0 }
        val allCorrect = prior.sumOf { it.correct } + correct.coerceIn(0, total.coerceAtLeast(0))
        val allTotal = prior.sumOf { it.total } + total.coerceAtLeast(0)
        launchSave {
            repository.recordAttempt(
                AttemptRecord(
                    courseId = course.id,
                    courseTitle = course.title,
                    sceneTitle = scene.title,
                    correct = correct,
                    total = total,
                    profileId = ProfileLogic.normalizeId(course.profileId),
                ),
            )
            val base = latestCourse(course)
            val mastery = if (allTotal > 0) allCorrect * 100 / allTotal else base.mastery
            repository.save(base.copy(mastery = mastery.coerceIn(0, 100)))
        }
    }

    /** Only the active profile's records are cleared. */
    fun clearAttempts() {
        val profileId = activeProfileId()
        launchSave {
            repository.clearAttempts(profileId)
            _message.value = "当前档案的作答记录已清空"
        }
    }

    /** Resume point + accumulated study time; completion is sticky. */
    fun recordStudy(course: Course, seconds: Long, sceneIndex: Int, completed: Boolean) {
        launchSave {
            val base = latestCourse(course)
            repository.save(
                base.copy(
                    studySeconds = base.studySeconds + seconds.coerceAtLeast(0),
                    progressScene = sceneIndex.coerceIn(0, (base.scenes.size - 1).coerceAtLeast(0)),
                    completed = completed || base.completed,
                ),
            )
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        // Launched on Main in call order; DataStore serializes the edits.
        // Launching each on the parallel IO dispatcher could apply rapid
        // toggles out of order.
        viewModelScope.launch { settingsStore.update(transform) }
    }

    fun clearUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsStore.clearUsage()
            _message.value = "用量统计已清零"
        }
    }

    /**
     * Probe the endpoint currently shown in settings (unsaved edits included).
     * [apiKeyOverride] is the just-typed key when present, else the saved key.
     */
    fun testModelConnection(baseUrl: String, model: String, apiKeyOverride: String) {
        if (_connectionTest.value.testing) return
        ModelConfigValidator.validate(baseUrl, model)?.let {
            _connectionTest.value = ConnectionTestState(result = ConnectionTestResult(false, it))
            return
        }
        _connectionTest.value = ConnectionTestState(testing = true)
        connectionJob = viewModelScope.launch {
            try {
                val apiKey = apiKeyOverride.trim().ifBlank {
                    withContext(Dispatchers.IO) { settingsStore.apiKey() }
                }
                val current = settings.value
                val reasoning = com.cognara.app.net.ReasoningParams.fields(
                    current.reasoningEffort, current.reasoningDialect, baseUrl.trim(), model.trim(),
                )
                val result = client.testConnection(
                    baseUrl.trim(), apiKey, model.trim(), reasoning,
                )
                _connectionTest.value = ConnectionTestState(result = result)
            } catch (e: CancellationException) {
                _connectionTest.value = ConnectionTestState(
                    result = ConnectionTestResult(false, "已取消连接测试"),
                )
                throw e
            } catch (e: Exception) {
                _connectionTest.value = ConnectionTestState(
                    result = ConnectionTestResult(false, "连接测试失败：${e.message ?: "未知错误"}"),
                )
            }
        }
    }

    fun setApiKey(plain: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsStore.setApiKey(plain)
            _hasKey.value = settingsStore.hasApiKey()
            _message.value = if (plain.isBlank()) "API Key 已清除" else "API Key 已加密保存"
        }
    }

    /**
     * Import pasted/file text into the ACTIVE profile. Accepts a course
     * JSON, a 课堂分享码， or a whole-profile backup (which instead creates
     * a new profile). Parsing runs off the main thread.
     */
    fun importCourseJson(text: String): Boolean {
        val key = "json:" + text.hashCode()
        if (!beginImport(key)) return false
        when {
            CourseShareCode.isShareCode(text) -> {
                endImport(key)
                importShareCode(text)
            }
            ProfileBackupCodec.isProfileBackup(text) -> {
                endImport(key)
                importProfileBackup(text)
            }
            else -> viewModelScope.launch(Dispatchers.Default) {
                try {
                val course = Exporter.fromJson(text)
                if (course == null) {
                    _message.value = "导入失败：不是有效的 COGNARA 课程 JSON / 分享码 / 档案备份"
                } else {
                    // Fresh id: re-importing must not overwrite the
                    // original (possibly in another profile).
                    saveCourse(
                        course.copy(
                            id = com.cognara.app.data.newId(),
                            source = "导入",
                            progressScene = 0,
                            mastery = 0,
                            studySeconds = 0,
                            completed = false,
                        ),
                    )
                    _message.value = "已导入课程「${course.title}」到当前档案"
                }
                } finally {
                    endImport(key)
                }
            }
        }
        return true
    }

    /** Import a 课堂分享码 as an independent copy in the active profile. */
    fun importShareCode(text: String) {
        val key = "share:" + text.hashCode()
        if (!beginImport(key)) return
        val targetProfileId = activeProfileId()
        viewModelScope.launch(Dispatchers.Default) {
            try {
            val decoded = CourseShareCode.decode(text)
            if (decoded == null) {
                _message.value = "分享码无效或已损坏（可能粘贴时被截断），请重新复制完整分享码"
            } else {
                val imported = CourseShareCode.prepareImported(
                    decoded, existingProfileOrActive(targetProfileId),
                )
                withContext(Dispatchers.IO) { repository.save(imported) }
                _message.value = "已通过分享码导入课程「${imported.title}」到当前档案"
            }
            } finally {
                endImport(key)
            }
        }
    }

    /**
     * Import a profile backup as a NEW profile (ids remapped, nothing
     * overwritten), then switch to it.
     */
    fun importProfileBackup(text: String) {
        val key = "backup:" + text.hashCode()
        if (!beginImport(key)) return
        viewModelScope.launch(Dispatchers.Default) {
            try {
            val backup = ProfileBackupCodec.decode(text)
            if (backup == null) {
                _message.value = "档案备份无效：不是有效的 COGNARA 档案备份文件"
                return@launch
            }
            val baseName = backup.profileName
            var name = ProfileLogic.normalizeName(baseName).ifBlank { baseName }
            var suffix = 1
            while (ProfileLogic.isNameTaken(profiles.value, name)) {
                suffix++
                // Keep the suffix inside the 16-char cap so the loop
                // always makes progress even for long backup names.
                val tag = "（导入$suffix）"
                name = baseName.take(16 - tag.length) + tag
            }
            val profile = LearnerProfile(
                name = ProfileLogic.normalizeName(name).ifBlank { baseName },
                colorSeed = if (backup.colorSeed != 0) {
                    backup.colorSeed
                } else {
                    ProfileLogic.colorSeedFor(name)
                },
            )
            val remapped = ProfileBackupCodec.remapForImport(backup, profile.id)
            withContext(Dispatchers.IO) {
                saveMutex.withLock {
                    repository.saveProfile(profile)
                    remapped.courses.forEach { repository.save(it) }
                    remapped.attempts.forEach { repository.recordAttempt(it) }
                    remapped.docs.forEach { repository.saveDoc(it) }
                    settingsStore.update { it.copy(activeProfileId = profile.id) }
                }
            }
            clearProfileScopedState()
            _message.value = "已导入档案「${profile.name}」：" +
                "${remapped.courses.size} 门课程、${remapped.attempts.size} 条作答、" +
                "${remapped.docs.size} 份资料，并已切换过去"
            } finally {
                endImport(key)
            }
        }
    }

    /**
     * Backup text for the active profile. Call off the main thread for
     * large libraries; the UI shares it as a file / text.
     */
    fun activeProfileBackupText(): String {
        val profile = activeProfile.value ?: LearnerProfile(
            id = activeProfileId(),
            name = com.cognara.app.data.DEFAULT_PROFILE_NAME,
        )
        return ProfileBackupCodec.encode(
            profile = profile,
            courses = courses.value,
            attempts = attempts.value,
            docs = docs.value,
        )
    }

    fun importCourseZip(bytes: ByteArray): Boolean {
        val key = "zip:" + bytes.size + ":" + bytes.contentHashCode()
        if (!beginImport(key)) return false
        viewModelScope.launch(Dispatchers.Default) {
            try {
            val course = ZipExporter.import(bytes)
            if (course == null) {
                _message.value = "导入失败：压缩包里没有有效的 course.json"
            } else {
                saveCourse(
                    course.copy(
                        id = com.cognara.app.data.newId(),
                        source = "导入",
                        progressScene = 0,
                        mastery = 0,
                        studySeconds = 0,
                        completed = false,
                    ),
                )
                _message.value = "已导入课程「${course.title}」到当前档案"
            }
            } finally {
                endImport(key)
            }
        }
        return true
    }

    /** Read a picked course file (zip / json / share code) in the VM so
     *  switching tabs mid-read does not lose the import. */
    fun importCourseFromUri(uri: Uri) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val name = readUriName(appContext, uri)
            val bytes = readUriBytes(appContext, uri)
            when {
                bytes == null -> _message.value = "导入失败：读不到文件内容"
                name.endsWith(".zip", ignoreCase = true) -> importCourseZip(bytes)
                else -> {
                    val text = runCatching { bytes.decodeToString() }.getOrNull()
                    if (text != null) importCourseJson(text)
                    else _message.value = "导入失败：不是有效的课程文件"
                }
            }
        }
    }

    /* ---------------- knowledge base ---------------- */

    fun saveDoc(doc: KnowledgeDoc) {
        val existing = allDocs.value.firstOrNull { it.id == doc.id }
        val stamped = doc.copy(profileId = existing?.profileId ?: activeProfileId())
        launchSave { repository.saveDoc(stamped) }
    }

    fun deleteDoc(id: String) {
        launchSave {
            repository.deleteDoc(id)
            _message.value = "知识库文档已删除"
        }
    }

    /**
     * [notify] false when the caller already reports the outcome itself
     * (create page), so this async message cannot overwrite the caller's.
     */
    fun importMaterial(
        name: String,
        bytes: ByteArray,
        folder: String,
        notify: Boolean = true,
        onResult: ((Boolean) -> Unit)? = null,
    ) {
        val key = "material:$name:" + bytes.size + ":" + bytes.contentHashCode()
        if (!beginImport(key)) {
            onResult?.invoke(false)
            return
        }
        val targetProfileId = activeProfileId()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val text = MaterialImport.extractText(name, bytes)
                if (text.isBlank()) {
                    if (notify) {
                        _message.value =
                            "没能从「${name}」抽到文本（扫描版或特殊编码的 PDF 暂时抽不出来），换 txt/md 试试"
                    }
                    onResult?.invoke(false)
                    return@launch
                }
                val title = name.substringBeforeLast('.').ifBlank { name }
                repository.saveDoc(
                    KnowledgeDoc(
                        title = title, folder = folder, content = text, source = name,
                        profileId = targetProfileId,
                    ),
                )
                if (notify) _message.value = "已存入知识库「${title}」"
                onResult?.invoke(true)
            } finally {
                endImport(key)
            }
        }
    }

    fun importUrl(url: String, folder: String) {
        val key = "url:" + url.trim()
        if (!beginImport(key)) return
        val targetProfileId = activeProfileId()
        viewModelScope.launch {
            try {
                val text = MaterialImport.fetchUrl(url)
                val title = url.trim()
                    .removePrefix("https://").removePrefix("http://")
                    .trimEnd('/').take(48).ifBlank { "网页材料" }
                withContext(Dispatchers.IO) {
                    repository.saveDoc(
                        KnowledgeDoc(
                            title = title, folder = folder, content = text, source = url.trim(),
                            profileId = targetProfileId,
                        ),
                    )
                }
                _message.value = "已把网页存入知识库「$title」"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "网页导入失败：${e.message ?: "未知错误"}"
            } finally {
                endImport(key)
            }
        }
    }

    /**
     * Archive a picked media file into app storage and the knowledge
     * base (images then go through on-device OCR). Runs in
     * viewModelScope: switching tabs or rotating mid-copy / mid-OCR
     * does not lose the import.
     */
    fun archiveMedia(
        uri: Uri,
        folder: String,
        fallback: MaterialImport.MediaKind,
    ) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val name = readUriName(appContext, uri)
            val kind = MaterialImport.mediaKind(name) ?: fallback
            val id = newId()
            val ext = name.substringAfterLast('.', "")
                .lowercase().filter { it.isLetterOrDigit() }
                .ifBlank {
                    when (kind) {
                        MaterialImport.MediaKind.IMAGE -> "jpg"
                        MaterialImport.MediaKind.AUDIO -> "mp3"
                        MaterialImport.MediaKind.VIDEO -> "mp4"
                    }
                }
            val relativePath = "materials/$id.$ext"
            val target = File(appContext.filesDir, relativePath)
            val copied = copyUriToFile(appContext, uri, target, MaterialImport.MAX_MEDIA_BYTES)
            if (!copied) {
                _message.value = "导入失败：读不到文件，或文件超过 256MB 上限"
                return@launch
            }
            val doc = KnowledgeDoc(
                id = id,
                title = name.substringBeforeLast('.').ifBlank { name },
                folder = folder.trim().ifBlank { "默认文件夹" },
                content = "",
                source = MaterialImport.mediaSource(kind, name, relativePath),
                profileId = activeProfileId(),
            )
            if (kind == MaterialImport.MediaKind.IMAGE) {
                saveImageDocWithOcr(doc, target, name, relativePath)
            } else {
                saveDoc(doc)
                _message.value = "${kind.label}已存入知识库，点开可播放记笔记"
            }
        }
    }

    /** Save an image doc, then OCR it in the VM (deduplicated per doc). */
    fun saveImageDocWithOcr(doc: KnowledgeDoc, file: File, fileName: String, relativePath: String) {
        saveDoc(doc)
        synchronized(ocrInFlight) {
            if (!ocrInFlight.add(doc.id)) return
        }
        _message.value = "图片已存入资料室，正在离线 OCR 识别…"
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            try {
                val outcome = OcrEngine.recognizeFile(appContext, file)
                if (outcome.succeeded) {
                    val current = docs.value.firstOrNull { it.id == doc.id }
                    if (current != null && current.content.isNotBlank()) {
                        _message.value = "图片 OCR 已完成，但资料里已有手动转录，未覆盖"
                    } else {
                        saveDoc(
                            doc.copy(
                                content = outcome.text,
                                source = MaterialImport.ocrMediaSource(fileName, relativePath),
                                updatedAt = System.currentTimeMillis(),
                            ),
                        )
                        _message.value = "图片 OCR 完成：识别到 ${outcome.text.length} 字"
                    }
                } else {
                    _message.value =
                        "图片已存入。${outcome.error ?: "OCR 没识别到文字"}；点开可手动转录"
                }
            } finally {
                synchronized(ocrInFlight) { ocrInFlight.remove(doc.id) }
            }
        }
    }

    // Text extracted from a file picked on the create page, waiting for
    // that page to fold it into the material field. Held in the VM so
    // the read/import survives tab switches; the page consumes and
    // clears it.
    private val _pendingMaterialText = MutableStateFlow<Pair<String, String>?>(null)
    val pendingMaterialText: StateFlow<Pair<String, String>?> =
        _pendingMaterialText.asStateFlow()

    fun clearPendingMaterialText() { _pendingMaterialText.value = null }

    /**
     * Create-page file import, end to end in the VM: read the picked
     * file, fold readable text into the material field (via
     * [pendingMaterialText]) and store it in the knowledge base,
     * reporting the real outcome of each part.
     */
    fun importCreateMaterial(uri: Uri) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val name = readUriName(appContext, uri)
            val bytes = readUriBytes(appContext, uri)
            if (bytes == null) {
                _message.value = "导入失败：读不到文件内容"
                return@launch
            }
            val text = withContext(Dispatchers.Default) {
                runCatching { bytes.decodeToString() }.getOrNull()
            }
            val looksText = text != null && withContext(Dispatchers.Default) {
                text.count { it.code < 32 && it !in "\n\r\t" } < text.length / 20 + 1
            }
            val filled = looksText && !text.isNullOrBlank()
            if (filled && text != null) {
                _pendingMaterialText.value = name to text.take(12000)
            }
            importMaterial(name, bytes, "创建导入", notify = false) { saved ->
                _message.value = when {
                    filled && saved ->
                        "已导入「${name}」，内容已填入学习材料并存入知识库"
                    filled && !saved ->
                        "「${name}」内容已填入学习材料，但没能存入知识库（抽不到可存的文本）"
                    !filled && saved ->
                        "「${name}」已存入知识库，可点击「引用资料」勾选"
                    else ->
                        "「${name}」没能导入：抽不到文本，也没有存入知识库"
                }
            }
        }
    }

    /** Knowledge-base file import (media archiving / OCR included). */
    fun importKnowledgeFile(uri: Uri, folder: String) {
        val appContext = getApplication<Application>().applicationContext
        viewModelScope.launch {
            val name = readUriName(appContext, uri)
            val kind = MaterialImport.mediaKind(name)
            if (kind != null) {
                archiveMedia(uri, folder, kind)
                return@launch
            }
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in setOf("doc", "ppt", "xls")) {
                _message.value = "旧版 .doc/.ppt/.xls 请另存为 docx/pptx/xlsx 后再导入"
                return@launch
            }
            val size = readUriSize(appContext, uri)
            if (size != null && size > MaterialImport.MAX_FILE_BYTES) {
                _message.value = "文件超过 64MB 上限"
                return@launch
            }
            val bytes = readUriBytes(appContext, uri)
            when {
                bytes == null -> _message.value = "导入失败：读不到文件内容"
                bytes.size > MaterialImport.MAX_FILE_BYTES ->
                    _message.value = "文件超过 64MB 上限"
                else -> importMaterial(
                    name, bytes, folder.trim().ifBlank { "默认文件夹" },
                )
            }
        }
    }

    /* ---------------- export: HTML / MP4 / classroom ZIP ---------------- */

    fun exportHtml(context: Context, course: Course) {
        launchExport(context, course, "离线 HTML", "text/html") { appContext, _ ->
            ExportFiles.saveHtml(appContext, course) to null
        }
    }

    fun exportVideo(context: Context, course: Course) {
        launchExport(context, course, "MP4 视频（语音讲解）", "video/mp4") { appContext, onProgress ->
            val result = VideoExport.exportWithAudio(appContext, course, onProgress)
            result.file to result.audioNote
        }
    }

    /** Classroom ZIP including knowledge-base materials and attempt records. */
    fun exportClassroomZip(context: Context, course: Course) {
        val courseAttempts = attempts.value.filter { it.courseId == course.id }
        // Only this course's materials, not the whole profile library.
        val materials = docs.value.filter { it.id in course.materialDocIds }
        launchExport(context, course, "课堂 ZIP（含材料与记录）", "application/zip") { appContext, _ ->
            ExportFiles.saveFullZip(appContext, course, courseAttempts, materials) to null
        }
    }

    /**
     * Byte-array exports (course ZIP / PPTX / Markdown / JSON / report
     * image) through the same one-at-a-time guard and progress state as
     * HTML / MP4 / classroom ZIP, so a double tap cannot race two
     * exports and switching tabs does not cancel the work.
     */
    fun exportBytes(
        context: Context,
        label: String,
        fileName: String,
        mimeType: String,
        produce: suspend () -> ByteArray?,
    ) {
        if (_exportProgress.value != null) {
            _message.value = "正在导出，请等当前导出完成"
            return
        }
        val appContext = context.applicationContext
        val token = ++exportToken
        _exportProgress.value = "正在导出$label…"
        exportJob = viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.Default) { produce() }
                if (bytes == null || bytes.isEmpty()) {
                    _message.value = "导出$label 失败"
                    return@launch
                }
                val file = withContext(Dispatchers.IO) {
                    runCatching {
                        val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                        File(dir, fileName).apply { writeBytes(bytes) }
                    }.getOrNull()
                }
                if (file == null || !shareExportedFile(appContext, file, mimeType)) {
                    _message.value = "导出$label 失败：打开分享失败"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _message.value = "导出$label 失败：${e.message ?: "未知错误"}"
            } finally {
                if (token == exportToken) _exportProgress.value = null
            }
        }
    }

    fun cancelExport() {
        // Do not clear progress here: blocking encode/write segments take
        // a moment to observe cancellation, and clearing early would let
        // a second export race the first on the same output paths. The
        // job's finally clears progress when it truly ends.
        exportJob?.cancel()
        _message.value = "正在取消导出…"
    }

    /**
     * One export at a time, heavy work off the main thread, progress in
     * [exportProgress], honest failure messages, sharing via FileProvider
     * (same authority/chooser pattern as UiCommon.shareExportFile).
     */
    private fun launchExport(
        context: Context,
        course: Course,
        label: String,
        mimeType: String,
        produce: suspend (Context, (Float) -> Unit) -> Pair<File?, String?>,
    ) {
        if (_exportProgress.value != null) {
            _message.value = "正在导出，请等当前导出完成"
            return
        }
        val appContext = context.applicationContext
        val token = ++exportToken
        _exportProgress.value = "正在导出$label：${course.title}…"
        exportJob = viewModelScope.launch {
            try {
                val (file, note) = withContext(Dispatchers.Default) {
                    produce(appContext) { fraction ->
                        if (token == exportToken) {
                            val percent = (fraction.coerceIn(0f, 1f) * 100).toInt()
                            _exportProgress.value = "正在导出$label：${course.title}（$percent%）"
                        }
                    }
                }
                when {
                    file == null || !file.exists() || file.length() == 0L ->
                        _message.value = "导出$label 失败：没有生成有效文件"
                    shareExportedFile(appContext, file, mimeType) ->
                        _message.value = "已导出$label「${course.title}」，请选择分享方式" +
                            (note?.let { "。$it" } ?: "")
                    else ->
                        _message.value = "已导出$label，但打开分享失败，文件在 ${file.absolutePath}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _message.value = "导出$label 失败：${e.message ?: "未知错误"}"
            } finally {
                if (token == exportToken) _exportProgress.value = null
            }
        }
    }

    private fun shareExportedFile(context: Context, file: File, mimeType: String): Boolean =
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                context.packageName + ".fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // Callers pass the application context (the activity may
                // be gone by the time a long export finishes), so the
                // chooser always needs its own task flag.
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "导出 ${file.name}").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            true
        }.getOrDefault(false)

    /* ---------------- web research (opt-in) ---------------- */

    /**
     * Append web-research material for [topic] when the create-page toggle is
     * on. Empty/failed research downgrades honestly to the user's material
     * alone and says so in [researchNote]; it never blocks generation.
     */
    private suspend fun enrichWithResearch(topic: String, material: String): String {
        if (topic.isBlank()) {
            _researchNote.value = "联网调研需要先填主题，本次已跳过，仅用你的材料生成"
            return material
        }
        if (researchCacheTopic == topic && researchCacheBlock.isNotEmpty()) {
            _researchNote.value = "已复用刚才的联网调研资料（来源：联网搜索），没有重复搜索"
            return researchCacheBlock + materialSuffix(material)
        }
        _busy.value = "正在联网调研「$topic」…"
        val result = try {
            WebResearch.research(topic)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ""
        }
        currentCoroutineContext().ensureActive()
        val clean = result.trim()
        if (clean.isEmpty()) {
            _researchNote.value =
                "联网调研没有拿到结果（可能无网络或搜索失败），已降级为仅用你的材料生成"
            return material
        }
        // Research goes first and is capped: generation prompts truncate
        // material at 6000 chars, so appending research after a long user
        // material would silently drop it while claiming it was cited.
        val block = "【联网调研资料（来源：联网搜索）】\n" + clean.take(3500)
        researchCacheTopic = topic
        researchCacheBlock = block
        _researchNote.value =
            "已加入联网调研资料（约 ${clean.length} 字，来源：联网搜索），生成会引用它"
        return block + materialSuffix(material)
    }

    private fun materialSuffix(material: String): String =
        if (material.isBlank()) "" else "\n\n【你的学习材料】\n" + material

    /* ---------------- scene editing ---------------- */

    fun updateScene(course: Course, scene: Scene) {
        if (course.scenes.none { it.id == scene.id }) {
            _message.value = "没找到这个场景，可能已被删除"
            return
        }
        saveCourse(course.copy(scenes = course.scenes.map { if (it.id == scene.id) scene else it }))
    }

    fun deleteScene(course: Course, sceneId: String) {
        if (course.scenes.size <= 1) {
            _message.value = "一节课至少保留一个场景"
            return
        }
        saveCourse(course.copy(scenes = course.scenes.filterNot { it.id == sceneId }))
        _message.value = "场景已删除"
    }

    fun addScene(course: Course, type: SceneType) {
        val scene = Scene(
            type = type,
            title = "新${type.label}",
            body = "在这里编辑这一页的内容。",
            bullets = listOf("要点一", "要点二"),
            narration = "这一页我们讲一个新的内容。",
            questions = if (type == SceneType.QUIZ) listOf(
                QuizQuestion(
                    kind = "SINGLE", prompt = "新题目？",
                    options = listOf("选项 A", "选项 B"), answer = listOf(0),
                ),
            ) else emptyList(),
            milestones = if (type == SceneType.PBL) listOf(
                Milestone(title = "讨论", detail = "商量目标与分工"),
                Milestone(title = "计划", detail = "列出步骤与顺序"),
                Milestone(title = "动手", detail = "做出最小可用版本"),
                Milestone(title = "复盘", detail = "总结收获与改进点"),
            ) else emptyList(),
            simKind = if (type == SceneType.SIM) "function" else "",
            code = if (type == SceneType.CODE) "print(1 + 2)" else "",
            mindNodes = if (type == SceneType.MINDMAP) {
                listOf(course.title.ifBlank { "主题" }, "分支一", "分支二", "分支三")
            } else emptyList(),
            gamePairs = if (type == SceneType.GAME) {
                listOf("概念一=含义一", "概念二=含义二", "概念三=含义三")
            } else emptyList(),
            actions = listOf("speak:这一页我们讲一个新的内容。", "board:新${type.label}"),
        )
        saveCourse(course.copy(scenes = course.scenes + scene))
        _message.value = "已添加${type.label}场景"
    }

    fun moveScene(course: Course, sceneId: String, delta: Int) {
        val index = course.scenes.indexOfFirst { it.id == sceneId }
        if (index < 0) return
        val target = (index + delta).coerceIn(0, course.scenes.size - 1)
        if (target == index) return
        val scenes = course.scenes.toMutableList()
        val scene = scenes.removeAt(index)
        scenes.add(target, scene)
        saveCourse(course.copy(scenes = scenes))
    }

    fun rewriteScene(course: Course, scene: Scene, instruction: String) {
        if (_busy.value != null || _workbenchBusy.value) return
        if (instruction.isBlank()) {
            _message.value = "先写一句改写指令，比如「多举个生活例子」"
            return
        }
        _busy.value = "正在改写场景…"
        _streamPreview.value = ""
        val token = ++generationToken
        generationJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                val rewritten = if (
                    apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()
                ) {
                    try {
                        withAutoRetry(
                            onRetry = { _busy.value = "改写失败，自动重试一次…" },
                        ) {
                            Generation.rewriteScene(
                                client, current, apiKey, course.title, scene, instruction,
                            ) { delta ->
                                _streamPreview.value =
                                    (_streamPreview.value + delta).takeLast(600)
                            }
                        }.also { _message.value = "场景「${scene.title}」已按指令改写" }
                    } catch (e: Exception) {
                        if (e is CancellationException || !isActive) throw CancellationException()
                        _message.value =
                            "模型改写失败（${e.message ?: "未知错误"}），已用本地结构化改写兜底"
                        LocalCourse.localRewrite(scene, instruction)
                    }
                } else {
                    _message.value = "未配置 API Key，已用本地结构化改写（未使用模型）"
                    LocalCourse.localRewrite(scene, instruction)
                }
                // Save onto the freshest course copy: the snapshot captured
                // before a long rewrite would revert edits/progress made
                // in the meantime. If the scene was deleted meanwhile, the
                // map simply changes nothing.
                val base = latestCourse(course)
                withContext(Dispatchers.IO) {
                    repository.save(
                        base.copy(
                            scenes = base.scenes.map {
                                if (it.id == scene.id) rewritten else it
                            },
                        ),
                    )
                }
            } catch (e: CancellationException) {
                if (token == generationToken) _message.value = "已取消改写"
                throw e
            } finally {
                if (token == generationToken) {
                    _busy.value = null
                    _streamPreview.value = ""
                }
            }
        }
    }

    /* ---------------- generation control ---------------- */

    fun cancelGeneration() {
        // Bump tokens first so the unwinding jobs cannot clear state or
        // overwrite the message of whatever starts next. Ask/discussion
        // clients are deliberately untouched.
        generationToken++
        workbenchToken++
        client.cancelCurrent()
        workbenchClient.cancelCurrent()
        generationJob?.cancel()
        workbenchJob?.cancel()
        _busy.value = null
        _workbenchBusy.value = false
        _streamPreview.value = ""
        _generationSteps.value = emptyList()
        _generationFailure.value = null
        pendingRetry = null
        _message.value = "已取消生成"
    }

    /** Settings for one generation, optionally with a one-off model. */
    private fun effectiveSettings(modelOverride: String?): AppSettings {
        val current = settings.value
        val model = modelOverride?.trim().orEmpty()
        return if (model.isEmpty()) {
            current
        } else {
            // One-off retry model: step routing is bypassed for this
            // attempt only; saved settings are not modified.
            current.copy(model = model, outlineModel = "", sceneModel = "", discussionModel = "")
        }
    }

    /**
     * Run a model call, retrying exactly once on failure (never on
     * cancellation). The second failure propagates to the caller's
     * local-fallback handling, which records a [GenerationFailure] so
     * the user can retry manually, optionally with another model.
     */
    private suspend fun <T> withAutoRetry(
        onRetry: () -> Unit,
        block: suspend () -> T,
    ): T {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!currentCoroutineContext().isActive) throw CancellationException()
            onRetry()
            _streamPreview.value = ""
            return block()
        }
    }

    /** Manual retry of the last failed generation, optionally re-modelled. */
    fun retryGeneration(alternateModel: String? = null) {
        val request = pendingRetry ?: return
        if (_busy.value != null || _workbenchBusy.value) return
        pendingRetry = null
        _generationFailure.value = null
        when (request) {
            is RetryRequest.Outline -> generateOutline(
                request.topic, request.material, request.useResearch, alternateModel,
            )
            is RetryRequest.CourseGen -> generateCourse(
                request.topic, request.material, request.outline,
                request.useResearch, request.onDone, alternateModel,
            )
            is RetryRequest.Workbench -> sendWorkbench(
                request.text, request.material, alternateModel, request.history,
            )
        }
        val model = alternateModel?.trim().orEmpty()
        if (model.isNotEmpty()) {
            _message.value = "本次重试使用模型「$model」（未修改设置里的模型）"
        }
    }

    fun dismissGenerationFailure() {
        _generationFailure.value = null
        pendingRetry = null
    }

    /** One-click local summary compression of the workbench conversation. */
    fun compressWorkbenchContext() {
        if (_workbenchBusy.value) {
            _message.value = "规划智能体正在思考，等这一轮结束再压缩"
            return
        }
        val before = _workbench.value
        val after = WorkbenchContext.compress(before)
        if (after.size >= before.size) {
            _message.value = "对话还不长，暂时不用压缩"
        } else {
            _workbench.value = after
            _message.value = "已本地摘要压缩对话：${before.size} 条 → ${after.size} 条" +
                "（本地摘要，未使用模型；最近 ${WorkbenchContext.KEEP_RECENT_MESSAGES} 条原文保留）"
        }
    }

    /** Record an extra instruction for the next generation (prompt/local template). */
    fun steerGeneration(instruction: String) {
        _steerInstruction.value = instruction.trim()
        _message.value = if (instruction.isBlank()) {
            "已清除追加指令"
        } else {
            "已记录追加指令，下一次生成时会带上：「${instruction.trim()}」"
        }
    }

    fun setOutline(outline: CourseOutline?) {
        // Editing the outline mid-generation would race the generator
        // (it captured the outline it is building from).
        if (_busy.value != null || _workbenchBusy.value) {
            _message.value = "正在生成中，大纲暂时不能编辑，等这一轮完成"
            return
        }
        _outline.value = outline
    }

    fun generateOutline(
        topic: String,
        material: String,
        useResearch: Boolean = false,
        modelOverride: String? = null,
    ) {
        if (_busy.value != null || _workbenchBusy.value) return
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() && material.isBlank()) {
            _message.value = "先输入一个主题，或粘贴学习材料"
            return
        }
        val effectiveTopic = cleanTopic.ifBlank { "材料精讲" }
        val steer = _steerInstruction.value
        _busy.value = "正在规划大纲…"
        _streamPreview.value = ""
        _generationFailure.value = null
        _generationSteps.value = GenerationChecklist.activate(GenerationChecklist.STEP_PLAN)
        if (!useResearch) _researchNote.value = null
        val token = ++generationToken
        generationJob = viewModelScope.launch {
            // Declared before try so the fallback in catch can use the
            // research-enriched material too.
            var effectiveMaterial = material
            try {
                effectiveMaterial =
                    if (useResearch) enrichWithResearch(cleanTopic, material) else material
                _generationSteps.value =
                    GenerationChecklist.activate(GenerationChecklist.STEP_OUTLINE)
                _busy.value = "正在规划大纲…"
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = effectiveSettings(modelOverride)
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val result = withAutoRetry(
                        onRetry = { _busy.value = "大纲生成失败，自动重试一次…" },
                    ) {
                        Generation.modelOutline(
                            client, current, apiKey, effectiveTopic, effectiveMaterial,
                            { delta ->
                                _streamPreview.value =
                                    (_streamPreview.value + delta).takeLast(600)
                            },
                            steer,
                        )
                    }
                    _outline.value = result
                    _outlineFromModel.value = true
                    _generationSteps.value = GenerationChecklist.outlineDone()
                    _message.value = "大纲已生成，可以编辑后再生成课堂"
                } else {
                    _outline.value = LocalCourse.outline(effectiveTopic, effectiveMaterial, steer)
                    _outlineFromModel.value = false
                    _generationSteps.value = GenerationChecklist.outlineDone()
                    _message.value = "未配置 API Key，已用本地模板生成大纲（未使用模型）"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _outline.value = LocalCourse.outline(effectiveTopic, effectiveMaterial, steer)
                _outlineFromModel.value = false
                _generationSteps.value = GenerationChecklist.fail(_generationSteps.value)
                pendingRetry = RetryRequest.Outline(topic, material, useResearch)
                _generationFailure.value = GenerationFailure(
                    label = "大纲生成",
                    message = e.message ?: "未知错误",
                    modelUsed = effectiveSettings(modelOverride).model,
                )
                _message.value =
                    "模型生成失败（自动重试后仍失败：${e.message ?: "未知错误"}），已回退本地模板大纲，可换模型重试"
            } finally {
                if (token == generationToken) {
                    _busy.value = null
                    _streamPreview.value = ""
                }
            }
        }
    }

    fun generateCourse(
        topic: String,
        material: String,
        outline: CourseOutline,
        useResearch: Boolean = false,
        onDone: (Course) -> Unit,
        modelOverride: String? = null,
    ) {
        if (_busy.value != null || _workbenchBusy.value) return
        val effectiveTopic = topic.trim().ifBlank { outline.title }
        val steer = _steerInstruction.value
        // The course belongs to the profile that started the generation,
        // even if the user switches profiles while it runs.
        val targetProfileId = activeProfileId()
        _message.value = null
        _busy.value = "正在逐场景生成课堂…"
        _streamPreview.value = ""
        _generationFailure.value = null
        _generationSteps.value = GenerationChecklist.activate(GenerationChecklist.STEP_SCENES)
        if (!useResearch) _researchNote.value = null
        val token = ++generationToken
        generationJob = viewModelScope.launch {
            var effectiveMaterial = material
            try {
                effectiveMaterial =
                    if (useResearch) enrichWithResearch(topic.trim(), material) else material
                _generationSteps.value =
                    GenerationChecklist.activate(GenerationChecklist.STEP_SCENES)
                _busy.value = "正在逐场景生成课堂…"
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = effectiveSettings(modelOverride)
                var modelFailed = false
                val generated = if (
                    apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()
                ) {
                    try {
                        withAutoRetry(
                            onRetry = { _busy.value = "课堂生成失败，自动重试一次…" },
                        ) {
                            Generation.modelCourse(
                                client, current, apiKey, effectiveTopic, effectiveMaterial, outline,
                                { delta ->
                                    _streamPreview.value =
                                        (_streamPreview.value + delta).takeLast(600)
                                },
                                steer,
                            )
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException || !isActive) throw CancellationException()
                        modelFailed = true
                        _generationSteps.value =
                            GenerationChecklist.fail(_generationSteps.value)
                        pendingRetry = RetryRequest.CourseGen(
                            topic, material, outline, useResearch, onDone,
                        )
                        _generationFailure.value = GenerationFailure(
                            label = "课堂生成",
                            message = e.message ?: "未知错误",
                            modelUsed = current.model,
                        )
                        _message.value =
                            "模型生成失败（自动重试后仍失败：${e.message ?: "未知错误"}），已回退本地模板课堂，可换模型重试"
                        LocalCourse.course(effectiveTopic, effectiveMaterial, outline, steer)
                    }
                } else {
                    _message.value = "未配置 API Key，已用本地模板生成课堂（未使用模型）"
                    LocalCourse.course(effectiveTopic, effectiveMaterial, outline, steer)
                }
                val course = generated.copy(
                    profileId = existingProfileOrActive(targetProfileId),
                )
                if (!modelFailed) {
                    _generationSteps.value =
                        GenerationChecklist.activate(GenerationChecklist.STEP_DONE)
                }
                withContext(Dispatchers.IO) { repository.save(course) }
                if (!modelFailed) {
                    _generationSteps.value = GenerationChecklist.complete()
                }
                _steerInstruction.value = ""
                _message.value = _message.value ?: "课堂「${course.title}」已生成"
                if (token == generationToken) onDone(course)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _generationSteps.value = GenerationChecklist.fail(_generationSteps.value)
                _message.value = "生成失败：${e.message ?: "未知错误"}"
            } finally {
                if (token == generationToken) {
                    _busy.value = null
                    _streamPreview.value = ""
                }
            }
        }
    }

    /* ---------------- workbench planning chat ---------------- */

    fun sendWorkbench(
        text: String,
        material: String,
        modelOverride: String? = null,
        retryHistory: List<WorkbenchMessage>? = null,
    ) {
        val clean = text.trim()
        if (clean.isEmpty() || _workbenchBusy.value || _busy.value != null) return
        // On manual retry the user message is already in the conversation;
        // appending it again would duplicate the request.
        val history = retryHistory ?: _workbench.value
        if (retryHistory == null) {
            _workbench.value = history + WorkbenchMessage(role = "user", content = clean)
        }
        _workbenchBusy.value = true
        _generationFailure.value = null
        _generationSteps.value = GenerationChecklist.activate(GenerationChecklist.STEP_PLAN)
        val token = ++workbenchToken
        workbenchJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = effectiveSettings(modelOverride)
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    _generationSteps.value =
                        GenerationChecklist.activate(GenerationChecklist.STEP_OUTLINE)
                    val (reply, outline) = withAutoRetry(
                        onRetry = { _message.value = "规划失败，自动重试一次…" },
                    ) {
                        Generation.workbenchOutline(
                            workbenchClient, current, apiKey, clean, material, history,
                        )
                    }
                    if (token != workbenchToken) return@launch
                    if (outline != null) {
                        _outline.value = outline
                        _outlineFromModel.value = true
                    }
                    _generationSteps.value = GenerationChecklist.outlineDone()
                    _workbench.value = _workbench.value +
                        WorkbenchMessage(role = "assistant", content = reply)
                } else {
                    val outline = LocalCourse.outline(clean.take(30), material)
                    _outline.value = outline
                    _outlineFromModel.value = false
                    _generationSteps.value = GenerationChecklist.outlineDone()
                    _workbench.value = _workbench.value + WorkbenchMessage(
                        role = "assistant",
                        content = "（本地脚本，未使用模型）我先按「${outline.title}」排了一版大纲：" +
                            outline.items.joinToString(" → ") { it.title } +
                            "。大纲已写入编辑区，可以改完再生成课堂；填 API Key 后我能按你的学段和材料真正规划。",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                val outline = LocalCourse.outline(clean.take(30), material)
                _outline.value = outline
                _outlineFromModel.value = false
                _generationSteps.value = GenerationChecklist.fail(_generationSteps.value)
                pendingRetry = RetryRequest.Workbench(clean, material, history)
                _generationFailure.value = GenerationFailure(
                    label = "工作台规划",
                    message = e.message ?: "未知错误",
                    modelUsed = effectiveSettings(modelOverride).model,
                )
                _workbench.value = _workbench.value + WorkbenchMessage(
                    role = "assistant",
                    content = "模型规划失败（自动重试后仍失败：${e.message ?: "未知错误"}），" +
                        "已用本地模板排了一版大纲并写入编辑区；可以点下方「换模型重试」再试。",
                )
            } finally {
                if (token == workbenchToken) _workbenchBusy.value = false
            }
        }
    }

    fun clearWorkbench() {
        // Actually stop the in-flight planning request; merely emptying the
        // list let its reply reappear in the cleared conversation.
        workbenchToken++
        workbenchClient.cancelCurrent()
        workbenchJob?.cancel()
        _workbenchBusy.value = false
        _workbench.value = emptyList()
        _generationSteps.value = emptyList()
        _generationFailure.value = null
        pendingRetry = null
    }

    /* ---------------- classroom interaction ---------------- */

    fun askTeacher(course: Course, scene: Scene, question: String) {
        if (question.isBlank() || _askBusy.value) return
        _askBusy.value = true
        _askAnswer.value = ""
        val token = ++askToken
        askJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    Generation.askTeacher(askClient, current, apiKey, course.title, scene, question) { delta ->
                        if (token == askToken) _askAnswer.value += delta
                    }
                } else {
                    _askAnswer.value =
                        "好问题。关于「${scene.title}」，先抓住这一页的核心：${scene.bullets.firstOrNull() ?: scene.body.take(60)}。" +
                            "（当前未配置 API Key，这是本地脚本回答；填 Key 后老师会用模型实时答疑。）我们回到课堂继续。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive || token != askToken) throw CancellationException()
                _askAnswer.value = "老师暂时没法回答（${e.message ?: "网络错误"}），我们先继续课堂，课后可以再问。"
            } finally {
                if (token == askToken) _askBusy.value = false
            }
        }
    }

    fun clearAsk() {
        // Stop the request too: clearing only the text let the old answer
        // keep streaming into the next question.
        askToken++
        askClient.cancelCurrent()
        askJob?.cancel()
        _askAnswer.value = ""
        _askBusy.value = false
    }

    fun loadDiscussion(scene: Scene) {
        if (_discussionBusy.value && discussionSceneId == scene.id) return
        // A different scene supersedes the in-flight load instead of being
        // ignored and then overwritten by the previous scene's discussion.
        discussionClient.cancelCurrent()
        discussionJob?.cancel()
        discussionSceneId = scene.id
        _discussionBusy.value = true
        val token = ++discussionToken
        discussionJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val result = Generation.modelDiscussion(discussionClient, current, apiKey, scene)
                    if (token != discussionToken) return@launch
                    _discussion.value = result
                    _discussionFromModel.value = true
                } else {
                    if (token != discussionToken) return@launch
                    _discussion.value = LocalCourse.localDiscussion(scene)
                    _discussionFromModel.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive || token != discussionToken) throw CancellationException()
                _discussion.value = LocalCourse.localDiscussion(scene)
                _discussionFromModel.value = false
            } finally {
                if (token == discussionToken) _discussionBusy.value = false
            }
        }
    }

    fun clearDiscussion() {
        discussionToken++
        discussionSceneId = null
        discussionClient.cancelCurrent()
        discussionJob?.cancel()
        _discussionBusy.value = false
        _discussion.value = emptyList()
    }

    /* ---------------- WebDAV 同步（v0.7.0） ---------------- */

    private val syncEngine = SyncEngine(repository, settingsStore)
    private var syncJob: Job? = null
    private var syncTestJob: Job? = null

    val syncConfig: StateFlow<SyncConfig> = settingsStore.syncConfig
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncConfig())
    val syncStatus: StateFlow<SyncStatus> = settingsStore.syncStatus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncStatus())
    val syncLog: StateFlow<List<SyncLogEntry>> = settingsStore.syncLogJson
        .map { SyncCodec.decodeLog(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _hasSyncPassword = MutableStateFlow(false)
    val hasSyncPassword: StateFlow<Boolean> = _hasSyncPassword.asStateFlow()

    /** Non-null while syncing: progress label for the settings page. */
    private val _syncProgress = MutableStateFlow<String?>(null)
    val syncProgress: StateFlow<String?> = _syncProgress.asStateFlow()

    private val _syncTestResult = MutableStateFlow<ConnectionTestResult?>(null)
    val syncTestResult: StateFlow<ConnectionTestResult?> = _syncTestResult.asStateFlow()
    private val _syncTesting = MutableStateFlow(false)
    val syncTesting: StateFlow<Boolean> = _syncTesting.asStateFlow()

    init {
        // 打开 App 自动检查：有配置且距上次同步超过节流间隔才同步，
        // 静默执行、只记状态与日志，不弹消息打扰。
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                _hasSyncPassword.value = settingsStore.hasSyncPassword()
                val config = settingsStore.syncConfigOnce()
                val status = settingsStore.syncStatus.first()
                if (SyncThrottle.shouldAutoSync(
                        config,
                        _hasSyncPassword.value,
                        status.lastSyncAt,
                        System.currentTimeMillis(),
                    )
                ) {
                    runSync(config, settingsStore.syncPassword(), automatic = true)
                }
            }
        }
    }

    /**
     * Save WebDAV config from the settings page. Blank [passwordInput]
     * keeps the stored password; changing server/dir invalidates the
     * three-way merge base (it describes the old remote).
     */
    fun saveSyncConfig(config: SyncConfig, passwordInput: String) {
        WebDavPaths.validateServerUrl(config.serverUrl)?.let {
            _message.value = "同步配置没保存：$it"
            return
        }
        WebDavPaths.validateRemoteDir(config.remoteDir)?.let {
            _message.value = "同步配置没保存：$it"
            return
        }
        if (config.username.isBlank()) {
            _message.value = "同步配置没保存：请填写 WebDAV 账号"
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val hasPassword = settingsStore.hasSyncPassword()
            if (passwordInput.isBlank() && !hasPassword) {
                _message.value = "同步配置没保存：请填写 WebDAV 密码"
                return@launch
            }
            val previous = settingsStore.syncConfigOnce()
            val endpointChanged =
                WebDavPaths.normalizeServer(previous.serverUrl) !=
                    WebDavPaths.normalizeServer(config.serverUrl) ||
                    WebDavPaths.sanitizeRemoteDir(previous.remoteDir) !=
                    WebDavPaths.sanitizeRemoteDir(config.remoteDir) ||
                    previous.username != config.username.trim()
            settingsStore.setSyncConfig(
                config.copy(
                    serverUrl = WebDavPaths.normalizeServer(config.serverUrl),
                    remoteDir = WebDavPaths.sanitizeRemoteDir(config.remoteDir),
                ),
                password = passwordInput.ifBlank { null },
            )
            if (endpointChanged) settingsStore.setLastSyncManifestJson("")
            _hasSyncPassword.value = settingsStore.hasSyncPassword()
            _message.value = "WebDAV 同步配置已保存（密码加密存储）"
        }
    }

    /** Forget the sync account; data stays local, remote files untouched. */
    fun clearSyncConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsStore.clearSyncConfig()
            _hasSyncPassword.value = false
            _syncTestResult.value = null
            _message.value = "已退出 WebDAV 同步，回到本地模式（远程文件未删除）"
        }
    }

    /** Probe the values currently shown in settings (unsaved included). */
    fun testSyncConnection(config: SyncConfig, passwordInput: String) {
        if (_syncTesting.value) return
        _syncTesting.value = true
        _syncTestResult.value = null
        syncTestJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val password = passwordInput.ifBlank { settingsStore.syncPassword() }
                val message = syncEngine.testConnection(config, password)
                _syncTestResult.value = ConnectionTestResult(true, message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _syncTestResult.value = ConnectionTestResult(
                    false,
                    e.message ?: "连接测试失败",
                )
            } finally {
                _syncTesting.value = false
            }
        }
    }

    fun syncNow() {
        if (_syncProgress.value != null) return
        viewModelScope.launch(Dispatchers.IO) {
            val config = settingsStore.syncConfigOnce()
            if (!config.isConfigured) {
                _message.value = "还没有配置 WebDAV 同步，先在上方填服务器地址和账号"
                return@launch
            }
            runSync(config, settingsStore.syncPassword(), automatic = false)
        }
    }

    fun cancelSync() {
        syncEngine.cancel()
        syncJob?.cancel()
    }

    private suspend fun runSync(
        config: SyncConfig,
        password: String,
        automatic: Boolean,
    ) {
        if (_syncProgress.value != null) return
        _syncProgress.value = if (automatic) "正在自动同步…" else "正在同步…"
        val job = currentCoroutineContext()[Job]
        syncJob = job
        try {
            val report = syncEngine.sync(config, password) { progress ->
                _syncProgress.value = progress
            }
            recordSyncOutcome(success = true, message = report.message)
            if (!automatic) _message.value = report.message
        } catch (e: CancellationException) {
            // Recording the outcome must survive the cancellation.
            withContext(NonCancellable) {
                recordSyncOutcome(success = false, message = "同步已取消")
            }
            if (!automatic) _message.value = "同步已取消，远程清单未更新，可重新同步"
            throw e
        } catch (e: Exception) {
            val message = e.message ?: "同步失败"
            recordSyncOutcome(success = false, message = message)
            if (!automatic) _message.value = message
        } finally {
            _syncProgress.value = null
            if (syncJob == job) syncJob = null
        }
    }

    private suspend fun recordSyncOutcome(success: Boolean, message: String) {
        val now = System.currentTimeMillis()
        settingsStore.recordSyncStatus(
            SyncStatus(lastSyncAt = now, lastResult = message, lastSuccess = success),
        )
        val existing = SyncCodec.decodeLog(settingsStore.syncLogJson.first())
        settingsStore.setSyncLogJson(
            SyncCodec.encodeLog(
                SyncLogLogic.append(
                    existing,
                    SyncLogEntry(at = now, success = success, message = message),
                ),
            ),
        )
    }

    /* ---------------- 音视频文件转写（v0.7.0） ---------------- */

    private val transcribeEngine = TranscribeEngine(getApplication())
    private var transcribeJob: Job? = null

    private val _transcribeProgress = MutableStateFlow<TranscribeProgress?>(null)
    val transcribeProgress: StateFlow<TranscribeProgress?> =
        _transcribeProgress.asStateFlow()

    private val _transcribeOutcome = MutableStateFlow<TranscribeOutcome?>(null)
    val transcribeOutcome: StateFlow<TranscribeOutcome?> =
        _transcribeOutcome.asStateFlow()

    fun dismissTranscribeOutcome() {
        _transcribeOutcome.value = null
    }

    /**
     * Transcribe a picked audio/video file into the knowledge base.
     * With a BYOK key it calls the Whisper-compatible endpoint;
     * otherwise (or on failure) a timestamped skeleton doc is saved
     * and the outcome says plainly that nothing was transcribed.
     */
    fun transcribeMediaFile(uri: Uri, folder: String) {
        if (_transcribeProgress.value != null) {
            _message.value = "正在转写上一个文件，等它完成或先取消"
            return
        }
        val targetProfileId = activeProfileId()
        _transcribeOutcome.value = null
        _transcribeProgress.value = TranscribeProgress("正在准备…", 0.02f)
        transcribeJob = viewModelScope.launch {
            try {
                val current = settings.value
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val outcome = transcribeEngine.transcribe(
                    uri = uri,
                    baseUrl = current.baseUrl,
                    apiKey = apiKey,
                    model = current.transcribeModel,
                    onProgress = { _transcribeProgress.value = it },
                )
                withContext(Dispatchers.IO) {
                    repository.saveDocPreserving(
                        KnowledgeDoc(
                            title = outcome.docTitle,
                            folder = folder.ifBlank { "默认文件夹" },
                            content = outcome.docContent,
                            source = outcome.sourceLabel,
                            profileId = existingProfileOrActive(targetProfileId),
                        ),
                    )
                }
                _transcribeOutcome.value = outcome
                _message.value = outcome.message
            } catch (e: CancellationException) {
                _message.value = "转写已取消，没有存入知识库"
                throw e
            } catch (e: Exception) {
                _message.value = if (e.message == "转写已取消") {
                    "转写已取消，没有存入知识库"
                } else {
                    "转写失败：${e.message ?: "未知错误"}"
                }
            } finally {
                _transcribeProgress.value = null
                transcribeJob = null
            }
        }
    }

    fun cancelTranscribe() {
        transcribeEngine.cancel()
        transcribeJob?.cancel()
    }
}
