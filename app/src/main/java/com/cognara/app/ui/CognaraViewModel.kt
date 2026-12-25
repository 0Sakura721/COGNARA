package com.cognara.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cognara.app.agent.Generation
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.AppSettings
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.CourseOutline
import com.cognara.app.data.CourseRepository
import com.cognara.app.data.Scene
import com.cognara.app.data.SettingsStore
import com.cognara.app.engine.Exporter
import com.cognara.app.net.ChatClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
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

    private val _hasKey = MutableStateFlow(false)
    val hasKey: StateFlow<Boolean> = _hasKey.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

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

    fun setOutline(outline: CourseOutline?) { _outline.value = outline }

    fun generateOutline(topic: String, material: String) {
        if (_busy.value != null) return
        val cleanTopic = topic.trim()
        if (cleanTopic.isEmpty() && material.isBlank()) {
            _message.value = "先输入一个主题，或粘贴学习材料"
            return
        }
        val effectiveTopic = cleanTopic.ifBlank { "材料精讲" }
        _busy.value = "正在规划大纲…"
        _streamPreview.value = ""
        viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    val result = Generation.modelOutline(client, current, apiKey, effectiveTopic, material) { delta ->
                        _streamPreview.value = (_streamPreview.value + delta).takeLast(600)
                    }
                    _outline.value = result
                    _outlineFromModel.value = true
                    _message.value = "大纲已生成，可以编辑后再生成课堂"
                } else {
                    _outline.value = LocalCourse.outline(effectiveTopic, material)
                    _outlineFromModel.value = false
                    _message.value = "未配置 API Key，已用本地模板生成大纲（未使用模型）"
                }
            } catch (e: Exception) {
                _outline.value = LocalCourse.outline(effectiveTopic, material)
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
        _busy.value = "正在逐场景生成课堂…"
        _streamPreview.value = ""
        viewModelScope.launch {
            try {
                val apiKey = withContext(Dispatchers.IO) { settingsStore.apiKey() }
                val current = settings.value
                val course = if (apiKey.isNotBlank() && current.baseUrl.isNotBlank() && current.model.isNotBlank()) {
                    try {
                        Generation.modelCourse(client, current, apiKey, effectiveTopic, material, outline) { delta ->
                            _streamPreview.value = (_streamPreview.value + delta).takeLast(600)
                        }
                    } catch (e: Exception) {
                        _message.value = "模型生成失败（${e.message ?: "未知错误"}），已回退本地模板课堂"
                        LocalCourse.course(effectiveTopic, material, outline)
                    }
                } else {
                    _message.value = "未配置 API Key，已用本地模板生成课堂（未使用模型）"
                    LocalCourse.course(effectiveTopic, material, outline)
                }
                withContext(Dispatchers.IO) { repository.save(course) }
                _message.value = _message.value ?: "课堂「${course.title}」已生成"
                onDone(course)
            } catch (e: Exception) {
                _message.value = "生成失败：${e.message ?: "未知错误"}"
            } finally {
                _busy.value = null
                _streamPreview.value = ""
            }
        }
    }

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
