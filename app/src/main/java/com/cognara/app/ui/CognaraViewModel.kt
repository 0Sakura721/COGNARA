package com.cognara.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cognara.app.agent.Generation
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.MaterialImport
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.AppSettings
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.CourseRepository
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.Milestone
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.data.SettingsStore
import com.cognara.app.data.WorkbenchMessage
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.ZipExporter
import com.cognara.app.net.ChatClient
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CognaraViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = CourseRepository(app)
    private val settingsStore = SettingsStore(app)
    private val client = ChatClient()

    val courses: StateFlow<List<Course>> = repository.courses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val attempts: StateFlow<List<AttemptRecord>> = repository.attempts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings: StateFlow<AppSettings> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val docs: StateFlow<List<KnowledgeDoc>> = repository.docs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    private var generationJob: Job? = null
    private var workbenchJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _hasKey.value = settingsStore.hasApiKey()
            val existing = repository.courses.first()
            if (existing.isEmpty()) {
                repository.save(SampleCourse.create())
            }
        }
    }

    fun clearMessage() { _message.value = null }
    fun showMessage(text: String) { _message.value = text }

    fun saveCourse(course: Course) {
        viewModelScope.launch(Dispatchers.IO) { repository.save(course) }
    }

    fun deleteCourse(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.delete(id)
            _message.value = "课程已删除"
        }
    }

    fun recordAttempt(course: Course, scene: Scene, correct: Int, total: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.recordAttempt(
                AttemptRecord(
                    courseId = course.id,
                    courseTitle = course.title,
                    sceneTitle = scene.title,
                    correct = correct,
                    total = total,
                ),
            )
            val mastery = if (total > 0) correct * 100 / total else course.mastery
            repository.save(course.copy(mastery = mastery))
        }
    }

    fun clearAttempts() {
        viewModelScope.launch(Dispatchers.IO) { repository.clearAttempts() }
    }

    /** Resume point + accumulated study time; completion is sticky. */
    fun recordStudy(course: Course, seconds: Long, sceneIndex: Int, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.save(
                course.copy(
                    studySeconds = course.studySeconds + seconds.coerceAtLeast(0),
                    progressScene = sceneIndex.coerceIn(0, (course.scenes.size - 1).coerceAtLeast(0)),
                    completed = completed || course.completed,
                ),
            )
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch(Dispatchers.IO) { settingsStore.update(transform) }
    }

    fun setApiKey(plain: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsStore.setApiKey(plain)
            _hasKey.value = settingsStore.hasApiKey()
            _message.value = if (plain.isBlank()) "API Key 已清除" else "API Key 已加密保存"
        }
    }

    fun importCourseJson(text: String): Boolean {
        val course = Exporter.fromJson(text)
        if (course == null) {
            _message.value = "导入失败：不是有效的 COGNARA 课程 JSON"
            return false
        }
        saveCourse(course.copy(source = "导入"))
        _message.value = "已导入课程「${course.title}」"
        return true
    }

    fun importCourseZip(bytes: ByteArray): Boolean {
        val course = ZipExporter.import(bytes)
        if (course == null) {
            _message.value = "导入失败：压缩包里没有有效的 course.json"
            return false
        }
        saveCourse(course.copy(source = "导入"))
        _message.value = "已导入课程「${course.title}」"
        return true
    }

    /* ---------------- knowledge base ---------------- */

    fun saveDoc(doc: KnowledgeDoc) {
        viewModelScope.launch(Dispatchers.IO) { repository.saveDoc(doc) }
    }

    fun deleteDoc(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteDoc(id)
            _message.value = "知识库文档已删除"
        }
    }

    fun importMaterial(name: String, bytes: ByteArray, folder: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val text = MaterialImport.extractText(name, bytes)
            if (text.isBlank()) {
                _message.value =
                    "没能从「$name」抽到文本（扫描版或特殊编码的 PDF 暂时抽不出来），换 txt/md 试试"
                return@launch
            }
            val title = name.substringBeforeLast('.').ifBlank { name }
            repository.saveDoc(
                KnowledgeDoc(title = title, folder = folder, content = text, source = name),
            )
            _message.value = "已存入知识库「$title」"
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
                withContext(Dispatchers.IO) {
                    repository.save(
                        course.copy(
                            scenes = course.scenes.map {
                                if (it.id == scene.id) rewritten else it
                            },
                        ),
                    )
                }
            } catch (e: CancellationException) {
                _message.value = "已取消改写"
                throw e
            } finally {
                _busy.value = null
                _streamPreview.value = ""
            }
        }
    }

    /* ---------------- generation control ---------------- */

    fun cancelGeneration() {
        client.cancelCurrent()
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

    fun generateOutline(topic: String, material: String) {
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
        generationJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val result = Generation.modelOutline(
                        client, current, apiKey, effectiveTopic, material,
                        { delta -> _streamPreview.value = (_streamPreview.value + delta).takeLast(600) },
                        steer,
                    )
                    _outline.value = result
                    _outlineFromModel.value = true
                    _message.value = "大纲已生成，可以编辑后再生成课堂"
                } else {
                    _outline.value = LocalCourse.outline(effectiveTopic, material, steer)
                    _outlineFromModel.value = false
                    _message.value = "未配置 API Key，已用本地模板生成大纲（未使用模型）"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _outline.value = LocalCourse.outline(effectiveTopic, material, steer)
                _outlineFromModel.value = false
                _message.value = "模型生成失败（${e.message ?: "未知错误"}），已回退本地模板大纲"
            } finally {
                _busy.value = null
                _streamPreview.value = ""
            }
        }
    }

    fun generateCourse(topic: String, material: String, outline: CourseOutline, onDone: (Course) -> Unit) {
        if (_busy.value != null) return
        val effectiveTopic = topic.trim().ifBlank { outline.title }
        val steer = _steerInstruction.value
        _busy.value = "正在逐场景生成课堂…"
        _streamPreview.value = ""
        generationJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                val course = if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    try {
                        Generation.modelCourse(
                            client, current, apiKey, effectiveTopic, material, outline,
                            { delta ->
                                _streamPreview.value = (_streamPreview.value + delta).takeLast(600)
                            },
                            steer,
                        )
                    } catch (e: Exception) {
                        if (e is CancellationException || !isActive) throw CancellationException()
                        _message.value = "模型生成失败（${e.message ?: "未知错误"}），已回退本地模板课堂"
                        LocalCourse.course(effectiveTopic, material, outline, steer)
                    }
                } else {
                    _message.value = "未配置 API Key，已用本地模板生成课堂（未使用模型）"
                    LocalCourse.course(effectiveTopic, material, outline, steer)
                }
                withContext(Dispatchers.IO) { repository.save(course) }
                _steerInstruction.value = ""
                _message.value = _message.value ?: "课堂「${course.title}」已生成"
                onDone(course)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isActive) throw CancellationException()
                _message.value = "生成失败：${e.message ?: "未知错误"}"
            } finally {
                _busy.value = null
                _streamPreview.value = ""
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
        workbenchJob = viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val (reply, outline) = Generation.workbenchOutline(
                        client, current, apiKey, clean, material, history,
                    )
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
                _workbenchBusy.value = false
            }
        }
    }

    fun clearWorkbench() {
        _workbench.value = emptyList()
    }

    /* ---------------- classroom interaction ---------------- */

    fun askTeacher(course: Course, scene: Scene, question: String) {
        if (question.isBlank() || _askBusy.value) return
        _askBusy.value = true
        _askAnswer.value = ""
        viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    Generation.askTeacher(client, current, apiKey, course.title, scene, question) { delta ->
                        _askAnswer.value += delta
                    }
                } else {
                    _askAnswer.value =
                        "好问题。关于「${scene.title}」，先抓住这一页的核心：${scene.bullets.firstOrNull() ?: scene.body.take(60)}。" +
                            "（当前未配置 API Key，这是本地脚本回答；填 Key 后老师会用模型实时答疑。）我们回到课堂继续。"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _askAnswer.value = "老师暂时没法回答（${e.message ?: "网络错误"}），我们先继续课堂，课后可以再问。"
            } finally {
                _askBusy.value = false
            }
        }
    }

    fun clearAsk() {
        _askAnswer.value = ""
        _askBusy.value = false
    }

    fun loadDiscussion(scene: Scene) {
        if (_discussionBusy.value) return
        _discussionBusy.value = true
        viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    _discussion.value = Generation.modelDiscussion(client, current, apiKey, scene)
                    _discussionFromModel.value = true
                } else {
                    _discussion.value = LocalCourse.localDiscussion(scene)
                    _discussionFromModel.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _discussion.value = LocalCourse.localDiscussion(scene)
                _discussionFromModel.value = false
            } finally {
                _discussionBusy.value = false
            }
        }
    }

    fun clearDiscussion() {
        _discussion.value = emptyList()
    }
}
