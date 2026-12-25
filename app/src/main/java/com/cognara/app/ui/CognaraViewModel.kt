package com.cognara.app.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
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
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.Milestone
import com.cognara.app.data.ModelUsage
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.data.SettingsStore
import com.cognara.app.data.WorkbenchMessage
import com.cognara.app.engine.ExportFiles
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.VideoExport
import com.cognara.app.engine.ZipExporter
import com.cognara.app.net.ChatClient
import com.cognara.app.net.ConnectionTestResult
import com.cognara.app.net.ModelConfigValidator
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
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

    val courses: StateFlow<List<Course>> = repository.courses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val attempts: StateFlow<List<AttemptRecord>> = repository.attempts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val docs: StateFlow<List<KnowledgeDoc>> = repository.docs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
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

    /** What the last web-research step did (source / downgrade), for the UI. */
    private val _researchNote = MutableStateFlow<String?>(null)
    val researchNote: StateFlow<String?> = _researchNote.asStateFlow()

    private var generationJob: Job? = null
    private var workbenchJob: Job? = null
    private var askJob: Job? = null
    private var discussionJob: Job? = null
    private var exportJob: Job? = null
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
        val usageHook: (Int, Int) -> Unit = { input, output ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { settingsStore.recordUsage(input, output) }
            }
        }
        listOf(client, workbenchClient, askClient, discussionClient)
            .forEach { it.usageListener = usageHook }
        viewModelScope.launch(Dispatchers.IO) {
            _hasKey.value = settingsStore.hasApiKey()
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
        courses.value.firstOrNull { it.id == course.id } ?: course

    fun clearMessage() { _message.value = null }
    fun showMessage(text: String) { _message.value = text }

    fun saveCourse(course: Course) {
        launchSave { repository.save(course) }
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
                ),
            )
            val base = latestCourse(course)
            val mastery = if (allTotal > 0) allCorrect * 100 / allTotal else base.mastery
            repository.save(base.copy(mastery = mastery.coerceIn(0, 100)))
        }
    }

    fun clearAttempts() {
        launchSave { repository.clearAttempts() }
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
                val result = client.testConnection(baseUrl.trim(), apiKey, model.trim())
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

    /** Parsing runs off the main thread; result arrives via [message]. */
    fun importCourseJson(text: String): Boolean {
        viewModelScope.launch(Dispatchers.Default) {
            val course = Exporter.fromJson(text)
            if (course == null) {
                _message.value = "导入失败：不是有效的 COGNARA 课程 JSON"
            } else {
                saveCourse(course.copy(source = "导入"))
                _message.value = "已导入课程「${course.title}」"
            }
        }
        return true
    }

    fun importCourseZip(bytes: ByteArray): Boolean {
        viewModelScope.launch(Dispatchers.Default) {
            val course = ZipExporter.import(bytes)
            if (course == null) {
                _message.value = "导入失败：压缩包里没有有效的 course.json"
            } else {
                saveCourse(course.copy(source = "导入"))
                _message.value = "已导入课程「${course.title}」"
            }
        }
        return true
    }

    /* ---------------- knowledge base ---------------- */

    fun saveDoc(doc: KnowledgeDoc) {
        launchSave { repository.saveDoc(doc) }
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
    fun importMaterial(name: String, bytes: ByteArray, folder: String, notify: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val text = MaterialImport.extractText(name, bytes)
            if (text.isBlank()) {
                if (notify) {
                    _message.value =
                        "没能从「$name」抽到文本（扫描版或特殊编码的 PDF 暂时抽不出来），换 txt/md 试试"
                }
                return@launch
            }
            val title = name.substringBeforeLast('.').ifBlank { name }
            repository.saveDoc(
                KnowledgeDoc(title = title, folder = folder, content = text, source = name),
            )
            if (notify) _message.value = "已存入知识库「$title」"
        }
    }

    fun importUrl(url: String, folder: String) {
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
                        ),
                    )
                }
                _message.value = "已把网页存入知识库「$title」"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "网页导入失败：${e.message ?: "未知错误"}"
            }
        }
    }

    /* ---------------- export: HTML / MP4 / classroom ZIP ---------------- */

    fun exportHtml(context: Context, course: Course) {
        launchExport(context, course, "离线 HTML", "text/html") { appContext, _ ->
            ExportFiles.saveHtml(appContext, course)
        }
    }

    fun exportVideo(context: Context, course: Course) {
        launchExport(context, course, "MP4 视频（无声）", "video/mp4") { appContext, onProgress ->
            VideoExport.export(appContext, course, onProgress)
        }
    }

    /** Classroom ZIP including knowledge-base materials and attempt records. */
    fun exportClassroomZip(context: Context, course: Course) {
        val courseAttempts = attempts.value.filter { it.courseId == course.id }
        val materials = docs.value
        launchExport(context, course, "课堂 ZIP（含材料与记录）", "application/zip") { appContext, _ ->
            ExportFiles.saveFullZip(appContext, course, courseAttempts, materials)
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        _exportProgress.value = null
        _message.value = "已取消导出"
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
        produce: suspend (Context, (Float) -> Unit) -> File?,
    ) {
        if (_exportProgress.value != null) {
            _message.value = "正在导出，请等当前导出完成"
            return
        }
        val appContext = context.applicationContext
        _exportProgress.value = "正在导出$label：${course.title}…"
        exportJob = viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.Default) {
                    produce(appContext) { fraction ->
                        val percent = (fraction.coerceIn(0f, 1f) * 100).toInt()
                        _exportProgress.value = "正在导出$label：${course.title}（$percent%）"
                    }
                }
                when {
                    file == null || !file.exists() || file.length() == 0L ->
                        _message.value = "导出$label 失败：没有生成有效文件"
                    shareExportedFile(context, file, mimeType) ->
                        _message.value = "已导出$label「${course.title}」，请选择分享方式"
                    else ->
                        _message.value = "已导出$label，但打开分享失败，文件在 ${file.absolutePath}"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _message.value = "导出$label 失败：${e.message ?: "未知错误"}"
            } finally {
                _exportProgress.value = null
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
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "导出 ${file.name}").apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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
        if (_busy.value != null) return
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
                        Generation.rewriteScene(
                            client, current, apiKey, course.title, scene, instruction,
                        ) { delta ->
                            _streamPreview.value = (_streamPreview.value + delta).takeLast(600)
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
        _message.value = "已取消生成"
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

    fun setOutline(outline: CourseOutline?) { _outline.value = outline }

    fun generateOutline(topic: String, material: String, useResearch: Boolean = false) {
        if (_busy.value != null) return
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() && material.isBlank()) {
            _message.value = "先输入一个主题，或粘贴学习材料"
            return
        }
        val effectiveTopic = cleanTopic.ifBlank { "材料精讲" }
        val steer = _steerInstruction.value
        _busy.value = "正在规划大纲…"
        _streamPreview.value = ""
        if (!useResearch) _researchNote.value = null
        val token = ++generationToken
        generationJob = viewModelScope.launch {
            try {
                val effectiveMaterial =
                    if (useResearch) enrichWithResearch(cleanTopic, material) else material
                _busy.value = "正在规划大纲…"
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val result = Generation.modelOutline(
                        client, current, apiKey, effectiveTopic, effectiveMaterial,
                        { delta -> _streamPreview.value = (_streamPreview.value + delta).takeLast(600) },
                        steer,
                    )
                    _outline.value = result
                    _outlineFromModel.value = true
                    _message.value = "大纲已生成，可以编辑后再生成课堂"
                } else {
                    _outline.value = LocalCourse.outline(effectiveTopic, effectiveMaterial, steer)
                    _outlineFromModel.value = false
                    _message.value = "未配置 API Key，已用本地模板生成大纲（未使用模型）"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _outline.value = LocalCourse.outline(effectiveTopic, effectiveMaterial, steer)
                _outlineFromModel.value = false
                _message.value = "模型生成失败（${e.message ?: "未知错误"}），已回退本地模板大纲"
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
    ) {
        if (_busy.value != null) return
        val effectiveTopic = topic.trim().ifBlank { outline.title }
        val steer = _steerInstruction.value
        _message.value = null
        _busy.value = "正在逐场景生成课堂…"
        _streamPreview.value = ""
        if (!useResearch) _researchNote.value = null
        val token = ++generationToken
        generationJob = viewModelScope.launch {
            try {
                val effectiveMaterial =
                    if (useResearch) enrichWithResearch(topic.trim(), material) else material
                _busy.value = "正在逐场景生成课堂…"
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                val course = if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    try {
                        Generation.modelCourse(
                            client, current, apiKey, effectiveTopic, effectiveMaterial, outline,
                            { delta ->
                                _streamPreview.value = (_streamPreview.value + delta).takeLast(600)
                            },
                            steer,
                        )
                    } catch (e: Exception) {
                        if (e is CancellationException || !isActive) throw CancellationException()
                        _message.value = "模型生成失败（${e.message ?: "未知错误"}），已回退本地模板课堂"
                        LocalCourse.course(effectiveTopic, effectiveMaterial, outline, steer)
                    }
                } else {
                    _message.value = "未配置 API Key，已用本地模板生成课堂（未使用模型）"
                    LocalCourse.course(effectiveTopic, effectiveMaterial, outline, steer)
                }
                withContext(Dispatchers.IO) { repository.save(course) }
                _steerInstruction.value = ""
                _message.value = _message.value ?: "课堂「${course.title}」已生成"
                if (token == generationToken) onDone(course)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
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

    fun sendWorkbench(text: String, material: String) {
        val clean = text.trim()
        if (clean.isEmpty() || _workbenchBusy.value) return
        val history = _workbench.value
        _workbench.value = history + WorkbenchMessage(role = "user", content = clean)
        _workbenchBusy.value = true
        val token = ++workbenchToken
        workbenchJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val (reply, outline) = Generation.workbenchOutline(
                        workbenchClient, current, apiKey, clean, material, history,
                    )
                    if (token != workbenchToken) return@launch
                    if (outline != null) {
                        _outline.value = outline
                        _outlineFromModel.value = true
                    }
                    _workbench.value = _workbench.value +
                        WorkbenchMessage(role = "assistant", content = reply)
                } else {
                    val outline = LocalCourse.outline(clean.take(30), material)
                    _outline.value = outline
                    _outlineFromModel.value = false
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
                _workbench.value = _workbench.value + WorkbenchMessage(
                    role = "assistant",
                    content = "模型规划失败（${e.message ?: "未知错误"}），已用本地模板排了一版大纲并写入编辑区。",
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
}
