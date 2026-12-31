package com.cognara.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.cognara.app.agent.Classmates
import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.engine.ActionEngine
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.engine.Playback
import com.cognara.app.engine.PlaybackRhythm
import com.cognara.app.engine.PlaybackState
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun ClassroomScreen(
    course: Course,
    viewModel: CognaraViewModel,
    onBack: () -> Unit,
    initialSceneIndex: Int = -1,
) {
    val settings by viewModel.settings.collectAsState()
    val discussion by viewModel.discussion.collectAsState()
    val discussionFromModel by viewModel.discussionFromModel.collectAsState()
    val discussionBusy by viewModel.discussionBusy.collectAsState()
    val askAnswer by viewModel.askAnswer.collectAsState()
    val askBusy by viewModel.askBusy.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentCourse by remember(course.id) { mutableStateOf(course) }
    LaunchedEffect(course) { currentCourse = course }
    // Scene index survives rotation via saveable mirror; playback itself
    // is a plain data class (not saveable without a custom saver).
    var savedSceneIndex by rememberSaveable(course.id) {
        // A wrong-question retry opens straight at that scene; normal
        // entry resumes at the saved progress point.
        val start = if (initialSceneIndex >= 0) initialSceneIndex else course.progressScene
        mutableIntStateOf(start.coerceIn(0, maxOf(course.scenes.size - 1, 0)))
    }
    var playback by remember(course.id) {
        mutableStateOf(PlaybackState(sceneIndex = savedSceneIndex))
    }
    var anchorSceneId by remember(course.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(playback.sceneIndex) { savedSceneIndex = playback.sceneIndex }
    LaunchedEffect(currentCourse.scenes.map { it.id }) {
        val anchor = anchorSceneId ?: return@LaunchedEffect
        anchorSceneId = null
        if (playback.finished) return@LaunchedEffect
        val index = currentCourse.scenes.indexOfFirst { it.id == anchor }
        val target = if (index >= 0) {
            index
        } else {
            // The anchored (current) scene itself was deleted: stay at
            // the same position, clamped to the new last scene.
            playback.sceneIndex.coerceIn(0, maxOf(currentCourse.scenes.size - 1, 0))
        }
        if (target != playback.sceneIndex) {
            playback = playback.copy(sceneIndex = target)
        }
    }
    var showBoard by remember(course.id) { mutableStateOf(false) }
    var showAsk by rememberSaveable { mutableStateOf(false) }
    var askText by rememberSaveable { mutableStateOf("") }
    var teacherQuestion by rememberSaveable { mutableStateOf<String?>(null) }
    // Voice/hand interrupt: whether playback was running when the ask
    // dialog opened, so closing it (after the teacher answers) resumes
    // exactly where the learner interrupted. Scene + actionIndex are
    // untouched while the dialog is open, so state is fully restored.
    var resumeAfterAsk by rememberSaveable { mutableStateOf(false) }
    var voiceAskHint by rememberSaveable { mutableStateOf(false) }
    var lastSpokenAnswer by rememberSaveable { mutableStateOf("") }
    var showEditor by remember { mutableStateOf(false) }
    var deleteSceneTarget by remember { mutableStateOf<Scene?>(null) }
    var showZipConfirm by remember { mutableStateOf(false) }
    var showClassSettings by remember { mutableStateOf(false) }
    // Original-classroom-style chrome state: discussion panel expand/collapse and
    // the landscape scene rail. Plain booleans, saveable across rotation.
    var panelExpanded by rememberSaveable { mutableStateOf(true) }
    var railVisible by rememberSaveable { mutableStateOf(true) }
    // anchorSceneId (declared above) captures the current scene before
    // a directory delete/move so playback re-anchors to the same scene
    // id afterwards instead of drifting to the old index.
    var quizSummary by remember(course.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var speedOverride by remember(course.id) { mutableStateOf<Float?>(null) }
    var subtitleOverride by remember(course.id) { mutableStateOf<Boolean?>(null) }
    var immersiveOverride by remember(course.id) { mutableStateOf<Boolean?>(null) }
    val speed = speedOverride ?: settings.playbackSpeed
    val subtitleOn = subtitleOverride ?: settings.subtitleEnabled
    val immersive = immersiveOverride ?: settings.immersive

    val tts = rememberTeacherTts(settings.ttsRate * speed, settings.ttsPitch)
    val ttsSpeaking by tts.speaking.collectAsState()
    val ttsChineseAvailable by tts.chineseVoiceAvailable.collectAsState()
    val scene = currentCourse.scenes.getOrNull(playback.sceneIndex)
    val actions = remember(scene?.id, scene?.actions, scene?.narration, scene?.whiteboard, scene?.bullets) {
        scene?.let { ActionEngine.actionsFor(it) } ?: emptyList()
    }
    var actionIndex by rememberSaveable(scene?.id) { mutableIntStateOf(0) }
    var subtitleText by remember(scene?.id) { mutableStateOf(scene?.narration ?: "") }
    var laserPos by remember(scene?.id) { mutableStateOf<Pair<Float, Float>?>(null) }
    val boardActionCount = actions.count { ActionEngine.isBoardAction(it) }
    val boardReveal = if (actionIndex == 0 && !playback.playing) {
        boardActionCount
    } else {
        actions.take(actionIndex + 1).count { ActionEngine.isBoardAction(it) }
    }
    // Marks/cards from actions already executed (all of them when idle at
    // the start, mirroring the whiteboard reveal rule above).
    val visibleActions = if (actionIndex == 0 && !playback.playing) {
        actions
    } else {
        actions.take(actionIndex + 1)
    }
    fun markIndices(select: (ClassroomAction) -> Pair<Int, String>?): Set<Int> {
        val bullets = scene?.bullets.orEmpty()
        return visibleActions.mapNotNull { action ->
            val (index, text) = select(action) ?: return@mapNotNull null
            when {
                index in bullets.indices -> index
                text.isNotBlank() -> bullets.indexOfFirst { it.contains(text) || text.contains(it) }
                    .takeIf { it >= 0 }
                else -> null
            }
        }.toSet()
    }
    val highlightIndices = markIndices {
        (it as? ClassroomAction.Highlight)?.let { a -> a.bulletIndex to a.text }
    }
    val underlineIndices = markIndices {
        (it as? ClassroomAction.Underline)?.let { a -> a.bulletIndex to a.text }
    }
    val circleIndices = markIndices {
        (it as? ClassroomAction.CircleMark)?.let { a -> a.bulletIndex to a.text }
    }
    val stageArrows = visibleActions.filterIsInstance<ClassroomAction.Arrow>()
    // Cards appear only once their action has actually executed, so the
    // summary/table do not spoil the scene before playback starts.
    val executedActions = actions.take(
        if (playback.playing) actionIndex + 1 else actionIndex,
    )
    val stageTable = executedActions.filterIsInstance<ClassroomAction.Table>().lastOrNull()
    val codeHighlightLine = executedActions
        .filterIsInstance<ClassroomAction.CodeHighlight>().lastOrNull()?.lineIndex ?: -1
    val quizPromptText = executedActions
        .filterIsInstance<ClassroomAction.QuizPrompt>().lastOrNull()?.text
    val summaryCardText = executedActions
        .filterIsInstance<ClassroomAction.SummaryCard>().lastOrNull()?.text
    val discussionTopic = executedActions
        .filterIsInstance<ClassroomAction.DiscussionStart>().lastOrNull()?.topic
    val stageZoom = executedActions.filterIsInstance<ClassroomAction.Zoom>().lastOrNull()
    val stageAnnotate = executedActions.filterIsInstance<ClassroomAction.Annotate>().lastOrNull()
    val stagePoll = executedActions.filterIsInstance<ClassroomAction.Poll>().lastOrNull()
    val stageTimer = executedActions.filterIsInstance<ClassroomAction.Timer>().lastOrNull()

    // Study-time bookkeeping: record on scene change, finish and exit.
    var sceneEnteredAt by remember(course.id) { mutableLongStateOf(System.currentTimeMillis()) }
    val latestCourse by rememberUpdatedState(currentCourse)
    val latestIndex by rememberUpdatedState(playback.sceneIndex)
    val latestFinished by rememberUpdatedState(playback.finished)
    fun flushStudy(completed: Boolean) {
        val seconds = (System.currentTimeMillis() - sceneEnteredAt) / 1000
        sceneEnteredAt = System.currentTimeMillis()
        // Always persist the resume point, even on a fast page flip;
        // study seconds still batch (recordStudy adds them as given).
        viewModel.recordStudy(latestCourse, seconds, latestIndex, completed)
    }
    val hostActivity = context as? Activity
    DisposableEffect(course.id) {
        onDispose {
            val seconds = (System.currentTimeMillis() - sceneEnteredAt) / 1000
            viewModel.recordStudy(latestCourse, seconds, latestIndex, latestFinished)
            // Discussion/ask state is VM-global; do not leak it into the
            // next course's classroom. A configuration change (rotation)
            // also disposes this composition, though: the learner is
            // still in the same classroom, so an in-flight question or
            // discussion must survive it. Only clear on a real exit.
            if (hostActivity?.isChangingConfigurations != true) {
                viewModel.clearDiscussion()
                viewModel.clearAsk()
            }
        }
    }

    // Immersive mode: hide system bars, always restore on exit.
    val view = LocalView.current
    DisposableEffect(immersive) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (immersive) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val w = (view.context as? Activity)?.window
            if (w != null) {
                WindowCompat.getInsetsController(w, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    fun goNext() {
        tts.stop()
        val next = Playback.next(playback, currentCourse.scenes.size)
        if (next.finished && !playback.finished) {
            // Single record: elapsed time + completion together, so two
            // whole-course saves cannot overwrite each other's seconds.
            val seconds = (System.currentTimeMillis() - sceneEnteredAt) / 1000
            sceneEnteredAt = System.currentTimeMillis()
            viewModel.recordStudy(
                currentCourse,
                seconds,
                maxOf(currentCourse.scenes.size - 1, 0),
                true,
            )
        } else {
            flushStudy(completed = false)
        }
        playback = next
        viewModel.clearDiscussion()
    }

    fun goPrev() {
        tts.stop()
        flushStudy(completed = false)
        playback = Playback.prev(playback)
        viewModel.clearDiscussion()
    }

    fun jumpTo(index: Int) {
        tts.stop()
        flushStudy(completed = false)
        playback = Playback.jumpTo(playback, index, currentCourse.scenes.size)
        viewModel.clearDiscussion()
    }

    fun togglePlay() {
        if (playback.finished) {
            actionIndex = 0
            playback = PlaybackState(sceneIndex = 0, playing = true)
            sceneEnteredAt = System.currentTimeMillis()
            viewModel.recordStudy(currentCourse, 0L, 0, false)
            return
        }
        if (!playback.playing && actionIndex >= actions.size && actions.isNotEmpty()) {
            actionIndex = 0 // replay this scene's action sequence
        }
        val wasPlaying = playback.playing
        playback = playback.copy(playing = !wasPlaying)
        // Pausing silences the teacher immediately; resuming re-speaks
        // the current action through the sequencer.
        if (wasPlaying) tts.stop()
    }

    /**
     * Open the ask dialog as an interrupt: pause playback + TTS now,
     * remember to resume on close. [voice] shows the tap-to-talk hint.
     */
    fun openAsk(voice: Boolean) {
        resumeAfterAsk = playback.playing && !playback.finished
        voiceAskHint = voice
        playback = playback.copy(playing = false)
        tts.stop()
        teacherQuestion = null
        showAsk = true
    }

    /** Opening the scene editor pauses playback and silences TTS. */
    fun openEditor() {
        if (scene == null) return
        playback = playback.copy(playing = false)
        tts.stop()
        showEditor = true
    }

    fun setSpeed(value: Float) {
        speedOverride = value
        viewModel.updateSettings { it.copy(playbackSpeed = value) }
    }

    fun cycleSpeed() {
        val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        setSpeed(speeds.firstOrNull { it > speed + 0.01f } ?: speeds.first())
    }

    // Action sequencer: speak / board / spotlight / laser / pause / ask,
    // executed in ActionEngine order. Pausing or skipping cancels the
    // current delay because the effect keys change.
    // Speed is deliberately not an effect key: changing it mid-action
    // must not restart (and re-speak) the current action. The new
    // speed is picked up from the next action onward.
    LaunchedEffect(playback.playing, playback.sceneIndex, actionIndex, scene?.id) {
        if (!playback.playing || scene == null || playback.finished) return@LaunchedEffect
        val action = actions.getOrNull(actionIndex)
        if (action == null) {
            if (settings.autoPlay) {
                goNext()
            } else {
                playback = playback.copy(playing = false)
            }
            return@LaunchedEffect
        }
        // Pacing comes from PlaybackRhythm: each action holds the
        // stage for its own duration plus a breath before the next,
        // so board strokes land, highlights register, and the teacher
        // pauses between sentences like a person talking.
        suspend fun hold(current: ClassroomAction) {
            val total = PlaybackRhythm.actionMillis(current) +
                PlaybackRhythm.breathMillis(current, actions.getOrNull(actionIndex + 1))
            delay((total / speed).toLong().coerceAtLeast(250L))
        }
        when (action) {
            is ClassroomAction.Speak -> {
                subtitleText = action.text
                if (settings.ttsEnabled) tts.speak(action.text)
                hold(action)
            }
            is ClassroomAction.BoardText,
            is ClassroomAction.BoardShape,
            is ClassroomAction.BoardChart,
            -> {
                showBoard = true
                hold(action)
            }
            is ClassroomAction.Spotlight -> {
                if (settings.spotlightEnabled) {
                    playback = playback.copy(spotlightIndex = action.bulletIndex)
                }
                hold(action)
            }
            is ClassroomAction.Laser -> {
                laserPos = action.xFraction to action.yFraction
                showBoard = true
                hold(action)
            }
            is ClassroomAction.Pause -> {
                subtitleText = "（停顿 ${action.seconds.toInt().coerceAtLeast(1)} 秒，想一想刚才的内容）"
                hold(action)
            }
            is ClassroomAction.Ask -> {
                resumeAfterAsk = true
                voiceAskHint = false
                playback = playback.copy(playing = false)
                teacherQuestion = action.question
                askText = ""
                showAsk = true
                return@LaunchedEffect // wait for the learner; dialog advances
            }
            is ClassroomAction.Highlight,
            is ClassroomAction.Underline,
            is ClassroomAction.CircleMark,
            is ClassroomAction.Arrow,
            -> hold(action)
            is ClassroomAction.Table -> {
                showBoard = true
                hold(action)
            }
            is ClassroomAction.CodeHighlight -> {
                subtitleText = "看代码第 ${action.lineIndex + 1} 行"
                hold(action)
            }
            is ClassroomAction.QuizPrompt -> {
                subtitleText = action.text
                if (settings.ttsEnabled) tts.speak(action.text)
                hold(action)
            }
            is ClassroomAction.DiscussionStart -> {
                subtitleText = "讨论：${action.topic}"
                if (settings.classmatesEnabled) viewModel.loadDiscussion(scene)
                hold(action)
            }
            is ClassroomAction.SummaryCard -> {
                subtitleText = action.text
                if (settings.ttsEnabled) tts.speak(action.text)
                hold(action)
            }
            // v0.4 action kinds (engine-owned): compatible playback here —
            // spotlight/subtitle/delay — without new action classes.
            is ClassroomAction.Zoom -> {
                if (settings.spotlightEnabled && action.bulletIndex >= 0) {
                    playback = playback.copy(spotlightIndex = action.bulletIndex)
                }
                if (action.text.isNotBlank()) subtitleText = action.text
                hold(action)
            }
            is ClassroomAction.Annotate -> {
                if (action.text.isNotBlank()) subtitleText = action.text
                hold(action)
            }
            is ClassroomAction.Poll -> {
                subtitleText = "投票：${action.question}" +
                    if (action.options.isNotEmpty()) {
                        "（${action.options.joinToString(" / ")}）"
                    } else {
                        ""
                    }
                hold(action)
            }
            is ClassroomAction.Timer -> {
                val seconds = action.seconds.coerceIn(1, 120)
                subtitleText = "${action.label}：$seconds 秒"
                hold(action)
            }
        }
        actionIndex++
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            // Scene directory drawer (portrait): thumbnail list like the
            // original left rail, plus scene management actions.
            ModalDrawerSheet(Modifier.width(324.dp)) {
                Column(
                    Modifier.fillMaxHeight().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("list", size = 20.dp, tint = AtelierTheme.colors.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "场景目录",
                            style = AtelierTheme.text.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                        IconAction("close", "关闭目录") {
                            scope.launch { drawerState.close() }
                        }
                    }
                    Text(
                        currentCourse.title,
                        style = AtelierTheme.text.bodyMedium,
                        color = AtelierTheme.colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SmoothClassProgress(
                        fraction = PlaybackRhythm.smoothProgress(
                            sceneIndex = playback.sceneIndex,
                            actionIndex = actionIndex,
                            actionCount = actions.size,
                            sceneCount = currentCourse.scenes.size,
                            finished = playback.finished,
                        ),
                        sceneCount = currentCourse.scenes.size,
                    )
                    Text(
                        if (playback.finished) {
                            "本课已完成，共 ${currentCourse.scenes.size} 个场景"
                        } else {
                            "正在第 ${playback.sceneIndex + 1} / ${currentCourse.scenes.size} 个场景"
                        },
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                    LazyColumn(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(
                            currentCourse.scenes,
                            key = { _, item -> item.id },
                        ) { index, item ->
                            val isCurrent = index == playback.sceneIndex && !playback.finished
                            val isDone = playback.finished || index < playback.sceneIndex ||
                                currentCourse.completed
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                SceneThumbnail(
                                    scene = item,
                                    index = index,
                                    isCurrent = isCurrent,
                                    isDone = isDone,
                                    playing = isCurrent && playback.playing,
                                    compact = true,
                                    onClick = {
                                        jumpTo(index)
                                        scope.launch { drawerState.close() }
                                    },
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconAction("edit", "编辑场景") {
                                        jumpTo(index)
                                        openEditor()
                                        scope.launch { drawerState.close() }
                                    }
                                    if (index > 0) {
                                        IconAction("up", "上移场景") {
                                            anchorSceneId = scene?.id
                                            viewModel.moveScene(currentCourse, item.id, -1)
                                        }
                                    }
                                    if (index < currentCourse.scenes.size - 1) {
                                        IconAction("down", "下移场景") {
                                            anchorSceneId = scene?.id
                                            viewModel.moveScene(currentCourse, item.id, 1)
                                        }
                                    }
                                    IconAction("trash", "删除场景") {
                                        deleteSceneTarget = item
                                    }
                                }
                            }
                        }
                    }
                    Text("添加场景", style = AtelierTheme.text.titleMedium)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SceneType.entries.forEach { type ->
                            OutlinedButton(onClick = { viewModel.addScene(currentCourse, type) }) {
                                CognaraIcon(sceneTypeIcon(type), size = 15.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(type.label)
                            }
                        }
                    }
                }
            }
        },
    ) {
        // Original-classroom-style classroom chrome: top bar, scene rail (landscape)
        // or directory drawer (portrait), 16:9 stage in the middle,
        // discussion panel on the right / below, playback bar at the
        // bottom. All playback, ask and discussion logic is unchanged.
        BoxWithConstraints(Modifier.fillMaxSize().background(cognaraTokens().paper)) {
            val landscape = maxWidth > maxHeight && maxWidth >= 640.dp
            val wide = maxWidth >= 1024.dp
            Column(Modifier.fillMaxSize()) {
                ClassroomTopBar(
                    courseTitle = currentCourse.title,
                    sceneTitle = when {
                        playback.finished -> "课堂完成"
                        scene != null -> scene.title
                        else -> "还没有场景"
                    },
                    sceneIndex = playback.sceneIndex,
                    sceneCount = currentCourse.scenes.size,
                    completed = currentCourse.completed,
                    immersive = immersive,
                    landscape = landscape,
                    railVisible = railVisible,
                    onBack = {
                        tts.stop()
                        flushStudy(completed = playback.finished)
                        onBack()
                    },
                    onDirectory = {
                        if (landscape) {
                            railVisible = !railVisible
                        } else {
                            scope.launch { drawerState.open() }
                        }
                    },
                    onEdit = { openEditor() },
                    onSettings = { showClassSettings = true },
                    onToggleFullscreen = { immersiveOverride = !immersive },
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        playback.finished -> {
                            Box(
                                Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Column(
                                    Modifier.widthIn(max = 760.dp).fillMaxHeight()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    FinishedSummary(
                                        course = currentCourse,
                                        quizSummary = quizSummary,
                                        onRestart = {
                                            actionIndex = 0
                                            playback = PlaybackState(playing = true)
                                            sceneEnteredAt = System.currentTimeMillis()
                                        },
                                        onBack = onBack,
                                    )
                                }
                            }
                        }
                        scene == null -> {
                            Column(
                                Modifier.fillMaxSize().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                CognaraIcon(
                                    "classroom", size = 44.dp,
                                    tint = cognaraTokens().accent,
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "这节课还没有场景",
                                    style = AtelierTheme.text.titleLarge,
                                    color = cognaraTokens().ink,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "打开场景目录，添加第一个场景开始上课。",
                                    style = AtelierTheme.text.bodyMedium,
                                    color = cognaraTokens().softInk,
                                )
                                Spacer(Modifier.height(16.dp))
                                AtelierPrimaryButton("打开场景目录", "list", onClick = {
                                    scope.launch { drawerState.open() }
                                })
                            }
                        }
                        else -> {
                            val activeScene = scene
                            // Subtitle placement: portrait gets its own strip
                            // below the stage so it never covers slide content;
                            // landscape keeps a compact translucent overlay.
                            val subtitleStrip: @Composable (Modifier, Boolean) -> Unit =
                                { stripModifier, overlay ->
                                    if (subtitleOn && subtitleText.isNotBlank()) {
                                        val spokenRange by tts.spokenRange.collectAsState()
                                        SubtitleBar(
                                            teacherName = settings.teacherName,
                                            text = subtitleText,
                                            playing = playback.playing,
                                            speaking = ttsSpeaking,
                                            overlay = overlay,
                                            durationMillis = (
                                                PlaybackRhythm.speakMillis(subtitleText) / speed
                                                ).toLong().coerceAtLeast(900L),
                                            spokenFraction = spokenRange
                                                ?.takeIf { subtitleText.isNotEmpty() }
                                                ?.let {
                                                    (it.last.toFloat() / subtitleText.length)
                                                        .coerceIn(0f, 1f)
                                                },
                                            modifier = stripModifier,
                                        )
                                    }
                                }
                            val stage: @Composable (Modifier) -> Unit = { stageModifier ->
                                Box(stageModifier) {
                                    // Scene transition: direction-aware slide
                                    // with a soft fade; the incoming stage is
                                    // clickable immediately (no gating).
                                    AnimatedContent(
                                        targetState = activeScene.id,
                                        transitionSpec = {
                                            val fromIndex = currentCourse.scenes
                                                .indexOfFirst { it.id == initialState }
                                            val toIndex = currentCourse.scenes
                                                .indexOfFirst { it.id == targetState }
                                            val forward = toIndex >= fromIndex
                                            (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                                                slideInHorizontally(
                                                    tween(320, easing = FastOutSlowInEasing),
                                                ) { if (forward) it / 9 else -it / 9 })
                                                .togetherWith(
                                                    fadeOut(tween(180)) +
                                                        slideOutHorizontally(
                                                            tween(240, easing = FastOutSlowInEasing),
                                                        ) { if (forward) -it / 14 else it / 14 },
                                                )
                                        },
                                        label = "sceneTransition",
                                        modifier = Modifier.fillMaxSize(),
                                    ) { sceneId ->
                                        val stageScene = currentCourse.scenes
                                            .firstOrNull { it.id == sceneId } ?: activeScene
                                        StageCard(
                                            course = currentCourse,
                                            scene = stageScene,
                                            playback = playback,
                                            settingsSpotlight = settings.spotlightEnabled,
                                            showBoard = showBoard,
                                            boardReveal = boardReveal,
                                            laserEnabled = settings.laserEnabled &&
                                                playback.playing,
                                            laserPos = laserPos,
                                            highlightIndices = highlightIndices,
                                            underlineIndices = underlineIndices,
                                            circleIndices = circleIndices,
                                            arrows = stageArrows,
                                            table = stageTable,
                                            codeHighlightLine = codeHighlightLine,
                                            quizPrompt = quizPromptText,
                                            summaryCard = summaryCardText,
                                            discussionTopic = discussionTopic,
                                            onQuizSubmit = { correct, total ->
                                                quizSummary = correct to total
                                                viewModel.recordAttempt(
                                                    currentCourse, stageScene, correct, total,
                                                )
                                            },
                                            subtitleOverlay = landscape,
                                            onToggleMilestone = { milestoneIndex ->
                                                val updatedScene = stageScene.copy(
                                                    milestones = stageScene.milestones
                                                        .mapIndexed { mi, m ->
                                                            if (mi == milestoneIndex) {
                                                                m.copy(done = !m.done)
                                                            } else {
                                                                m
                                                            }
                                                        },
                                                )
                                                viewModel.updateScene(currentCourse, updatedScene)
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    // Landscape only: compact translucent subtitle
                                    // over the stage bottom edge. Portrait renders
                                    // subtitleStrip below the stage instead.
                                    if (landscape) {
                                        subtitleStrip(
                                            Modifier.align(Alignment.BottomCenter)
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            true,
                                        )
                                    }
                                }
                            }
                            val discussionPanel: @Composable (Modifier) -> Unit = { panelModifier ->
                                DiscussionSidePanel(
                                    teacherName = settings.teacherName,
                                    narration = activeScene.narration,
                                    playing = playback.playing,
                                    speaking = ttsSpeaking,
                                    ttsEnabled = settings.ttsEnabled,
                                    onSpeak = { tts.speak(activeScene.narration) },
                                    zoom = stageZoom,
                                    zoomFocusText = stageZoom?.let { zoom ->
                                        activeScene.bullets.getOrNull(zoom.bulletIndex) ?: zoom.text
                                    } ?: "",
                                    annotate = stageAnnotate,
                                    poll = stagePoll,
                                    timer = stageTimer,
                                    classmatesEnabled = settings.classmatesEnabled,
                                    discussion = discussion,
                                    discussionFromModel = discussionFromModel,
                                    discussionBusy = discussionBusy,
                                    onLoadDiscussion = { viewModel.loadDiscussion(activeScene) },
                                    sceneTitle = activeScene.title,
                                    expanded = panelExpanded,
                                    onToggleExpanded = { panelExpanded = !panelExpanded },
                                    onAsk = { openAsk(voice = false) },
                                    onVoiceAsk = { openAsk(voice = true) },
                                    modifier = panelModifier,
                                )
                            }
                            if (landscape) {
                                Row(Modifier.fillMaxSize()) {
                                    if (railVisible) {
                                        SceneRail(
                                            course = currentCourse,
                                            currentIndex = playback.sceneIndex,
                                            playing = playback.playing,
                                            finished = playback.finished,
                                            onJump = { jumpTo(it) },
                                            onEditCurrent = { openEditor() },
                                            onAddScene = {
                                                scope.launch { drawerState.open() }
                                            },
                                            modifier = Modifier
                                                .width(if (wide) 188.dp else 156.dp)
                                                .fillMaxHeight(),
                                        )
                                        Box(
                                            Modifier.width(1.dp).fillMaxHeight()
                                                .background(cognaraTokens().hairline),
                                        )
                                    }
                                    Box(
                                        Modifier.weight(1f).fillMaxHeight()
                                            .padding(12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (activeScene.type == SceneType.SLIDE) {
                                            BoxWithConstraints(
                                                Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                val stageWidth = minOf(
                                                    maxWidth, maxHeight * 16f / 9f,
                                                )
                                                stage(
                                                    Modifier.width(stageWidth)
                                                        .aspectRatio(16f / 9f),
                                                )
                                            }
                                        } else {
                                            stage(Modifier.fillMaxSize())
                                        }
                                    }
                                    Box(
                                        Modifier.width(1.dp).fillMaxHeight()
                                            .background(cognaraTokens().hairline),
                                    )
                                    if (panelExpanded) {
                                        discussionPanel(
                                            Modifier.width(if (wide) 324.dp else 288.dp)
                                                .fillMaxHeight(),
                                        )
                                    } else {
                                        SlimParticipantColumn(
                                            teacherName = settings.teacherName,
                                            speaking = ttsSpeaking || playback.playing,
                                            classmatesEnabled = settings.classmatesEnabled,
                                            onExpand = { panelExpanded = true },
                                            onAsk = { openAsk(voice = false) },
                                            modifier = Modifier.width(64.dp).fillMaxHeight(),
                                        )
                                    }
                                }
                            } else {
                                Column(Modifier.fillMaxSize()) {
                                    Box(
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        if (activeScene.type == SceneType.SLIDE) {
                                            stage(
                                                Modifier.fillMaxWidth()
                                                    .aspectRatio(16f / 9f),
                                            )
                                        } else {
                                            stage(
                                                Modifier.fillMaxWidth().height(
                                                    if (panelExpanded) 440.dp else 520.dp,
                                                ),
                                            )
                                        }
                                    }
                                    subtitleStrip(
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 12.dp)
                                            .padding(bottom = 10.dp),
                                        false,
                                    )
                                    discussionPanel(
                                        Modifier.weight(1f).fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }
                if (settings.ttsEnabled && ttsChineseAvailable == false) {
                    Text(
                        "这台设备没有可用的中文语音，老师朗读已降级为只看字幕；" +
                            "可在系统设置里安装中文语音包后重试。",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                PlaybackBar(
                    playing = playback.playing,
                    speed = speed,
                    subtitleOn = subtitleOn,
                    showBoard = showBoard,
                    statusText = if (playback.finished) {
                        "本课已完成"
                    } else {
                        "动作 ${minOf(actionIndex + 1, maxOf(actions.size, 1))} / ${actions.size}" +
                            (actions.getOrNull(actionIndex)?.let { " · ${actionLabel(it)}" } ?: "") +
                            if (playback.playing) " · 播放中" else " · 已暂停，点播放继续"
                    },
                    progressFraction = PlaybackRhythm.smoothProgress(
                        sceneIndex = playback.sceneIndex,
                        actionIndex = actionIndex,
                        actionCount = actions.size,
                        sceneCount = currentCourse.scenes.size,
                        finished = playback.finished,
                    ),
                    sceneIndex = playback.sceneIndex,
                    sceneCount = currentCourse.scenes.size,
                    immersive = immersive,
                    onPrev = { goPrev() },
                    onTogglePlay = { togglePlay() },
                    onNext = { goNext() },
                    onSkip = {
                        tts.stop()
                        if (actionIndex < actions.size) actionIndex++
                    },
                    onSpeed = { cycleSpeed() },
                    onToggleSubtitle = { subtitleOverride = !subtitleOn },
                    onToggleBoard = { showBoard = !showBoard },
                    onAsk = { openAsk(voice = false) },
                    onVoiceAsk = { openAsk(voice = true) },
                    onSeekScene = { jumpTo(it) },
                    onToggleFullscreen = { immersiveOverride = !immersive },
                    modifier = Modifier.navigationBarsPadding(),
                )
            }
        }
    }
    deleteSceneTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteSceneTarget = null },
            title = { Text("删除场景") },
            text = {
                Text(
                    "确定删除场景「${target.title}」吗？删除后不能恢复，" +
                        "课堂会停留在当前场景（删的正是当前场景时停在同一位置）。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    anchorSceneId = scene?.id
                    viewModel.deleteScene(currentCourse, target.id)
                    deleteSceneTarget = null
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteSceneTarget = null }) { Text("取消") }
            },
        )
    }

    if (showZipConfirm) {
        AlertDialog(
            onDismissRequest = { showZipConfirm = false },
            title = { Text("导出 ZIP 课程包") },
            text = {
                Text(
                    "课程包只包含本课内容（场景、要点与讲解稿），" +
                        "不包含知识库材料和作答记录。分享前请确认课程内容可以外发；" +
                        "要带材料与记录请用「课堂 ZIP」。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showZipConfirm = false
                    exportCourseZip(context, scope, viewModel, currentCourse)
                }) { Text("导出") }
            },
            dismissButton = {
                TextButton(onClick = { showZipConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showClassSettings) {
        // Classroom settings from the top bar, like the original:
        // subtitle / whiteboard / spotlight / laser / classmates /
        // narration / autoplay / fullscreen, plus speed and export.
        AlertDialog(
            onDismissRequest = { showClassSettings = false },
            title = { Text("课堂设置") },
            text = {
                Column(
                    Modifier.heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AtelierSwitchRow("字幕", "舞台下方显示老师字幕", subtitleOn) {
                        subtitleOverride = it
                    }
                    AtelierSwitchRow("老师白板", "在舞台上叠加白板板书", showBoard) {
                        showBoard = it
                    }
                    AtelierSwitchRow(
                        "聚光灯", "讲解时聚焦当前要点", settings.spotlightEnabled,
                    ) { value ->
                        viewModel.updateSettings { it.copy(spotlightEnabled = value) }
                    }
                    AtelierSwitchRow(
                        "激光笔", "老师讲解时显示激光指示", settings.laserEnabled,
                    ) { value ->
                        viewModel.updateSettings { it.copy(laserEnabled = value) }
                    }
                    AtelierSwitchRow(
                        "AI 同学讨论", "小满、阿澈、团团陪你一起想",
                        settings.classmatesEnabled,
                    ) { value ->
                        viewModel.updateSettings { it.copy(classmatesEnabled = value) }
                    }
                    AtelierSwitchRow(
                        "老师朗读", "用语音朗读讲解稿", settings.ttsEnabled,
                    ) { value ->
                        viewModel.updateSettings { it.copy(ttsEnabled = value) }
                    }
                    AtelierSwitchRow(
                        "自动连播", "一个场景讲完自动进入下一个", settings.autoPlay,
                    ) { value ->
                        viewModel.updateSettings { it.copy(autoPlay = value) }
                    }
                    AtelierSwitchRow("沉浸全屏", "隐藏系统栏专注上课", immersive) {
                        immersiveOverride = it
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "播放速度",
                        style = AtelierTheme.text.labelLarge,
                        color = cognaraTokens().ink,
                    )
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                            val selected = kotlin.math.abs(speed - value) < 0.01f
                            val tokens = cognaraTokens()
                            Row(
                                Modifier.height(44.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        if (selected) tokens.accentSoft else tokens.card,
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) tokens.accent else tokens.hairline,
                                        RoundedCornerShape(22.dp),
                                    )
                                    .semantics {
                                        contentDescription = "播放速度 ${value} 倍"
                                        role = Role.Button
                                        this.selected = selected
                                    }
                                    .clickable { setSpeed(value) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${value}x",
                                    style = AtelierTheme.text.labelLarge,
                                    color = if (selected) tokens.accent else tokens.ink,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AtelierSecondaryButton(
                            "编辑当前场景", "edit",
                            onClick = {
                                showClassSettings = false
                                openEditor()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        AtelierSecondaryButton(
                            "导出课程包", "share",
                            onClick = {
                                showClassSettings = false
                                showZipConfirm = true
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showClassSettings = false }) { Text("完成") }
            },
        )
    }

    if (showEditor && scene != null) {
        SceneEditorDialog(
            course = currentCourse,
            scene = scene,
            viewModel = viewModel,
            onDismiss = { showEditor = false },
        )
    }

    // Speak the teacher's answer once it finishes streaming (voice preset
    // rate/pitch already applied through rememberTeacherTts parameters).
    LaunchedEffect(askBusy, askAnswer, showAsk) {
        if (showAsk && !askBusy && askAnswer.isNotBlank() &&
            askAnswer != lastSpokenAnswer && settings.ttsEnabled
        ) {
            lastSpokenAnswer = askAnswer
            tts.speak(askAnswer)
        }
    }

    if (showAsk && scene != null) {
        fun closeAsk(advancePastAsk: Boolean) {
            showAsk = false
            askText = ""
            teacherQuestion = null
            voiceAskHint = false
            lastSpokenAnswer = ""
            tts.stop()
            viewModel.clearAsk()
            if (advancePastAsk &&
                actions.getOrNull(actionIndex) is ClassroomAction.Ask
            ) {
                actionIndex++
            }
            // Restore the interrupted playback state.
            if (resumeAfterAsk && !playback.finished) {
                playback = playback.copy(playing = true)
            }
            resumeAfterAsk = false
        }
        fun submitAsk() {
            val question = teacherQuestion
            val text = if (question != null) {
                "老师刚才问：「$question」我的回答是：${askText.trim()}。请点评并继续讲解。"
            } else {
                askText.trim()
            }
            if (text.isNotBlank() && !askBusy) {
                // Clear immediately so a second tap cannot resubmit the
                // same question while the teacher is answering.
                askText = ""
                viewModel.askTeacher(currentCourse, scene, text)
            }
        }
        AlertDialog(
            onDismissRequest = { closeAsk(advancePastAsk = true) },
            title = {
                Text(if (teacherQuestion != null) "${settings.teacherName}提问" else "举手提问")
            },
            text = {
                val tokens = cognaraTokens()
                Column(
                    Modifier.heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PersonaAvatar("我", 34.dp, raisedHand = true)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (teacherQuestion != null) "老师点到你了" else "你举手了",
                                style = AtelierTheme.text.titleSmall,
                                color = tokens.ink,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "课堂暂停中，老师停下来听你说",
                                style = AtelierTheme.text.bodySmall,
                                color = tokens.softInk,
                            )
                        }
                        TintPill("举手中", icon = "hand")
                    }
                    teacherQuestion?.let { question ->
                        StageSpeechBubble(
                            name = settings.teacherName,
                            text = question,
                            teacher = true,
                        )
                    }
                    if (resumeAfterAsk) {
                        Text(
                            "课堂已暂停，老师回答完点「回到课堂」会从刚才的地方继续播放。",
                            style = AtelierTheme.text.bodySmall,
                            color = AtelierTheme.colors.onSurfaceVariant,
                        )
                    }
                    if (voiceAskHint) {
                        Text(
                            "点右侧麦克风说话，说完会自动向${settings.teacherName}提问。",
                            style = AtelierTheme.text.bodySmall,
                            color = AtelierTheme.colors.primary,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = askText,
                            onValueChange = { askText = it },
                            label = {
                                Text(
                                    if (teacherQuestion != null) {
                                        "你的回答 / 追问"
                                    } else {
                                        "想问${settings.teacherName}什么？"
                                    },
                                )
                            },
                            modifier = Modifier.weight(1f),
                            minLines = 2,
                            shape = RoundedCornerShape(24.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = tokens.inputContainer,
                                unfocusedContainerColor = tokens.inputContainer,
                                disabledContainerColor = tokens.inputContainer,
                                focusedTextColor = tokens.onInputContainer,
                                unfocusedTextColor = tokens.onInputContainer,
                                disabledTextColor = tokens.onInputContainer,
                                focusedPlaceholderColor = tokens.inputPlaceholder,
                                unfocusedPlaceholderColor = tokens.inputPlaceholder,
                                focusedLabelColor = tokens.inputPlaceholder,
                                unfocusedLabelColor = tokens.inputPlaceholder,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = tokens.divider,
                                disabledBorderColor = tokens.divider,
                                cursorColor = tokens.sendButton,
                            ),
                        )
                        VoiceInputButton(
                            onText = { spoken ->
                                val combined =
                                    if (askText.isBlank()) spoken else "$askText $spoken"
                                askText = combined
                                // Voice question: submit as soon as it is
                                // recognised; playback stays paused until
                                // the answer is done and dialog closes.
                                if (voiceAskHint) {
                                    val question = teacherQuestion
                                    val text = if (question != null) {
                                        "老师刚才问：「$question」我的回答是：$combined。请点评并继续讲解。"
                                    } else {
                                        combined
                                    }
                                    askText = ""
                                    viewModel.askTeacher(currentCourse, scene, text)
                                }
                            },
                            onError = { viewModel.showMessage(it) },
                        )
                    }
                    if (askBusy && askAnswer.isEmpty()) {
                        StageSpeechBubble(
                            name = settings.teacherName,
                            text = "",
                            teacher = true,
                            speaking = true,
                        )
                    }
                    if (askAnswer.isNotBlank()) {
                        StageSpeechBubble(
                            name = settings.teacherName,
                            text = askAnswer,
                            teacher = true,
                            speaking = askBusy || ttsSpeaking,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { submitAsk() },
                    enabled = askText.isNotBlank() && !askBusy,
                ) { Text(if (teacherQuestion != null) "回答" else "提问") }
            },
            dismissButton = {
                TextButton(onClick = { closeAsk(advancePastAsk = true) }) {
                    Text(if (resumeAfterAsk) "回到课堂继续播放" else "回到课堂")
                }
            },
        )
    }
}


/**
 * Classroom top bar, original layout: back, scene-directory button,
 * course name with the current scene under it, then edit / settings /
 * fullscreen on the right. Flat card surface with a hairline below.
 */
@Composable
private fun ClassroomTopBar(
    courseTitle: String,
    sceneTitle: String,
    sceneIndex: Int,
    sceneCount: Int,
    completed: Boolean,
    immersive: Boolean,
    landscape: Boolean,
    railVisible: Boolean,
    onBack: () -> Unit,
    onDirectory: () -> Unit,
    onEdit: () -> Unit,
    onSettings: () -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val t = cognaraTokens()
    Column(Modifier.fillMaxWidth().background(t.card)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction("back", "返回") { onBack() }
            Row(
                Modifier.height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (landscape && railVisible) t.accentSoft else t.paper)
                    .border(1.dp, t.hairline, RoundedCornerShape(22.dp))
                    .semantics {
                        contentDescription = if (landscape) {
                            if (railVisible) "收起场景目录" else "展开场景目录"
                        } else {
                            "打开场景目录"
                        }
                        role = Role.Button
                        this.selected = landscape && railVisible
                    }
                    .clickable { onDirectory() }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CognaraIcon("list", size = 17.dp, tint = t.accent)
                Spacer(Modifier.width(5.dp))
                Text(
                    "目录",
                    style = AtelierTheme.text.labelLarge,
                    color = t.ink,
                    maxLines = 1,
                    softWrap = false,
                )
                if (sceneCount > 0) {
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "${sceneIndex + 1}/$sceneCount",
                        style = AtelierTheme.text.labelMedium,
                        color = t.softInk,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    courseTitle,
                    style = AtelierTheme.text.titleMedium,
                    color = t.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    sceneTitle + if (completed) " · 已完成" else "",
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconAction("edit", "编辑当前场景") { onEdit() }
            IconAction("settings", "课堂设置") { onSettings() }
            IconAction(
                if (immersive) "compress" else "expand",
                if (immersive) "退出沉浸全屏" else "沉浸全屏",
                active = immersive,
            ) { onToggleFullscreen() }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
    }
}

/**
 * One scene thumbnail, original left-rail style: a 16:9 mini slide
 * with the type tag, page number, scene title and first point.
 * [compact] is the wider, shorter drawer variant.
 */
@Composable
private fun SceneThumbnail(
    scene: Scene,
    index: Int,
    isCurrent: Boolean,
    isDone: Boolean,
    playing: Boolean,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(10.dp)
    val bg by androidx.compose.animation.animateColorAsState(
        when {
            isCurrent -> t.accentSoft
            isDone -> t.accentSoft.copy(alpha = 0.35f)
            else -> t.card
        },
        tween(260),
        label = "thumbnailBg",
    )
    Box(
        Modifier.fillMaxWidth()
            .then(if (compact) Modifier.height(88.dp) else Modifier.aspectRatio(16f / 9f))
            .clip(shape)
            .background(bg)
            .border(
                if (isCurrent) 2.dp else 1.dp,
                if (isCurrent) t.accent else t.hairline,
                shape,
            )
            .semantics {
                contentDescription =
                    "第 ${index + 1} 个场景：${scene.title}（${scene.type.label}）" +
                        when {
                            isCurrent -> "，当前场景"
                            isDone -> "，已完成"
                            else -> "，未开始"
                        }
                role = Role.Button
                this.selected = isCurrent
            }
            .clickable { onClick() },
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                t.accent.copy(alpha = 0.08f), size.minDimension * 0.52f,
                Offset(size.width * 0.96f, -size.height * 0.22f),
            )
            drawCircle(
                t.warm.copy(alpha = 0.10f), size.minDimension * 0.26f,
                Offset(size.width * 0.82f, size.height * 1.08f),
            )
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon(sceneTypeIcon(scene.type), size = 14.dp, tint = t.accent)
                Spacer(Modifier.width(4.dp))
                Text(
                    scene.type.label,
                    style = AtelierTheme.text.labelSmall,
                    color = t.accent,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                if (isDone && !isCurrent) {
                    Box(
                        Modifier.size(18.dp).clip(CircleShape)
                            .background(t.accent.copy(alpha = 0.8f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon("check", size = 11.dp, tint = t.onAccent)
                    }
                } else {
                    Text(
                        "${index + 1}",
                        style = AtelierTheme.text.labelMedium,
                        color = if (isCurrent) t.accent else t.softInk,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    scene.title,
                    style = AtelierTheme.text.labelLarge,
                    color = if (isDone && !isCurrent) t.softInk else t.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val preview = scene.bullets.firstOrNull { it.isNotBlank() }
                    ?: scene.body.lineSequence().firstOrNull { it.isNotBlank() }
                if (!preview.isNullOrBlank()) {
                    Text(
                        preview,
                        style = AtelierTheme.text.labelSmall,
                        color = t.softInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isCurrent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (playing) {
                            TypingDots(t.accent)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "正在讲",
                                style = AtelierTheme.text.labelSmall,
                                color = t.accent,
                            )
                        } else {
                            CognaraIcon("play", size = 12.dp, tint = t.accent)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "当前场景",
                                style = AtelierTheme.text.labelSmall,
                                color = t.accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Landscape left rail: scene thumbnail list that follows playback,
 * with edit / add-scene actions pinned at the bottom.
 */
@Composable
private fun SceneRail(
    course: Course,
    currentIndex: Int,
    playing: Boolean,
    finished: Boolean,
    onJump: (Int) -> Unit,
    onEditCurrent: () -> Unit,
    onAddScene: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val listState = rememberLazyListState()
    LaunchedEffect(currentIndex) {
        if (course.scenes.isNotEmpty()) {
            listState.animateScrollToItem(
                currentIndex.coerceIn(0, course.scenes.size - 1),
            )
        }
    }
    Column(modifier.background(t.card).padding(horizontal = 10.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("list", size = 16.dp, tint = t.accent)
            Spacer(Modifier.width(6.dp))
            Text(
                "场景目录",
                style = AtelierTheme.text.labelLarge,
                color = t.ink,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text(
                "${course.scenes.size}",
                style = AtelierTheme.text.labelMedium,
                color = t.softInk,
            )
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(course.scenes, key = { _, item -> item.id }) { index, item ->
                SceneThumbnail(
                    scene = item,
                    index = index,
                    isCurrent = index == currentIndex && !finished,
                    isDone = finished || index < currentIndex || course.completed,
                    playing = index == currentIndex && playing && !finished,
                    onClick = { onJump(index) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AtelierSecondaryButton(
                "编辑", "edit", onClick = onEditCurrent,
                modifier = Modifier.weight(1f), compact = true,
            )
            AtelierSecondaryButton(
                "添加", "plus", onClick = onAddScene,
                modifier = Modifier.weight(1f), compact = true,
            )
        }
    }
}

/**
 * Raise-hand input bar pinned at the discussion panel bottom, like the
 * original: hand button, question field look, voice button. Tapping
 * opens the ask dialog (playback pauses there), so the keyboard only
 * ever opens inside that one dialog and never flickers here.
 */
@Composable
private fun AskInputBar(
    teacherName: String,
    onAsk: () -> Unit,
    onVoiceAsk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    Row(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f).height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(t.inputContainer)
                .border(1.dp, t.hairline, RoundedCornerShape(24.dp))
                .semantics {
                    contentDescription = "举手提问"
                    role = Role.Button
                }
                .clickable { onAsk() }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(t.accentSoft),
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon("hand", size = 18.dp, tint = t.onAccentSoft)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "举手问${teacherName}…",
                style = AtelierTheme.text.bodyMedium,
                color = t.inputPlaceholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AtelierIconButton("mic", "语音提问", onVoiceAsk)
    }
}

/**
 * Discussion panel: header with the participant avatar stack and an
 * expand/collapse chevron, teacher card, action cards, classmate
 * discussion bubbles, and the raise-hand input pinned at the bottom.
 * Portrait places it under the stage; landscape on the right.
 */
@Composable
private fun DiscussionSidePanel(
    teacherName: String,
    narration: String,
    playing: Boolean,
    speaking: Boolean,
    ttsEnabled: Boolean,
    onSpeak: () -> Unit,
    zoom: ClassroomAction.Zoom?,
    zoomFocusText: String,
    annotate: ClassroomAction.Annotate?,
    poll: ClassroomAction.Poll?,
    timer: ClassroomAction.Timer?,
    classmatesEnabled: Boolean,
    discussion: List<Pair<String, String>>,
    discussionFromModel: Boolean,
    discussionBusy: Boolean,
    onLoadDiscussion: () -> Unit,
    sceneTitle: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onAsk: () -> Unit,
    onVoiceAsk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val scrollState = rememberScrollState()
    LaunchedEffect(discussion.size, discussionBusy) {
        if (expanded && discussion.isNotEmpty() &&
            scrollState.maxValue != Int.MAX_VALUE
        ) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }
    Column(modifier.background(t.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
        Row(
            Modifier.fillMaxWidth()
                .semantics {
                    contentDescription = if (expanded) "收起讨论面板" else "展开讨论面板"
                    role = Role.Button
                    this.selected = expanded
                }
                .clickable { onToggleExpanded() }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Participant avatar stack: teacher first, then classmates.
            Box {
                PersonaAvatar(
                    teacherName, 34.dp,
                    speaking = speaking || playing, teacher = true,
                )
                if (classmatesEnabled) {
                    Classmates.all.forEachIndexed { index, mate ->
                        PersonaAvatar(
                            mate.name, 30.dp,
                            modifier = Modifier.offset(x = (26 + index * 22).dp, y = 2.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(if (classmatesEnabled) 78.dp else 10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "课堂讨论",
                    style = AtelierTheme.text.titleSmall,
                    color = t.ink,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    when {
                        speaking -> "${teacherName}正在讲解"
                        discussionBusy -> "同学们正在想…"
                        discussion.isNotEmpty() -> "同学讨论进行中"
                        playing -> "讲解中，随时举手提问"
                        else -> "已暂停，随时举手提问"
                    },
                    style = AtelierTheme.text.labelSmall,
                    color = t.softInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (speaking || discussionBusy) {
                TypingDots(t.accent)
                Spacer(Modifier.width(8.dp))
            }
            CognaraIcon(
                if (expanded) "down" else "up", size = 20.dp, tint = t.softInk,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
        if (expanded) {
            Column(
                Modifier.weight(1f).verticalScroll(scrollState)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TeacherCard(
                    teacherName = teacherName,
                    narration = narration,
                    playing = speaking,
                    onSpeak = onSpeak,
                    ttsEnabled = ttsEnabled,
                )
                zoom?.let { ActionZoomCard(it, zoomFocusText) }
                annotate?.let { ActionAnnotateCard(it) }
                poll?.let { ActionPollCard(it) }
                timer?.let { ActionTimerCard(it) }
                if (classmatesEnabled) {
                    DiscussionPanel(
                        discussion = discussion,
                        fromModel = discussionFromModel,
                        busy = discussionBusy,
                        onLoad = onLoadDiscussion,
                        sceneTitle = sceneTitle,
                    )
                } else {
                    Text(
                        "AI 同学讨论已在课堂设置里关闭，打开后小满、阿澈、团团会陪你一起想。",
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                    )
                }
            }
        } else {
            // Collapsed: keep the latest line visible as a preview.
            val preview = discussion.lastOrNull()
            Column(
                Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (preview != null) {
                    StageSpeechBubble(
                        name = preview.first,
                        text = preview.second.take(160),
                    )
                } else if (narration.isNotBlank()) {
                    StageSpeechBubble(
                        name = teacherName, text = narration.take(160), teacher = true,
                        speaking = speaking || playing,
                    )
                }
                Text(
                    "点上方标题展开老师讲解与同学讨论。",
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
        AskInputBar(
            teacherName = teacherName,
            onAsk = onAsk,
            onVoiceAsk = onVoiceAsk,
        )
    }
}

/**
 * Collapsed landscape discussion panel: a slim participant avatar
 * column with expand and raise-hand actions, original-style.
 */
@Composable
private fun SlimParticipantColumn(
    teacherName: String,
    speaking: Boolean,
    classmatesEnabled: Boolean,
    onExpand: () -> Unit,
    onAsk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    Column(
        modifier.background(t.card).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AtelierIconButton("chat", "展开讨论面板", onExpand, active = true)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PersonaAvatar(teacherName, 40.dp, speaking = speaking, teacher = true)
            Spacer(Modifier.height(3.dp))
            Text(
                teacherName,
                style = AtelierTheme.text.labelSmall,
                color = t.ink,
                maxLines = 1,
            )
        }
        if (classmatesEnabled) {
            Classmates.all.forEach { mate ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PersonaAvatar(mate.name, 38.dp)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        mate.name,
                        style = AtelierTheme.text.labelSmall,
                        color = t.softInk,
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(t.accentSoft)
                .semantics {
                    contentDescription = "举手提问"
                    role = Role.Button
                }
                .clickable { onAsk() },
            contentAlignment = Alignment.Center,
        ) {
            CognaraIcon("hand", size = 22.dp, tint = t.onAccentSoft)
        }
    }
}

/**
 * Teacher subtitle: portrait renders it as a standalone strip below
 * the stage (never covering slide content); landscape passes
 * [overlay] for a compact translucent bar on the stage bottom edge.
 * Teacher avatar plus a themed bubble with karaoke pacing.
 * Progress prefers the real TTS word range ([spokenFraction]) and
 * falls back to the rhythm estimate; pausing freezes the fill.
 */
@Composable
internal fun SubtitleBar(
    teacherName: String,
    text: String,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    speaking: Boolean = false,
    durationMillis: Long = 3_000L,
    spokenFraction: Float? = null,
    overlay: Boolean = false,
) {
    val t = cognaraTokens()
    var progress by remember(text) { mutableStateOf(0f) }
    LaunchedEffect(text, playing, durationMillis) {
        if (!playing) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (progress < 1f) {
            val now = withFrameMillis { it }
            val dt = (now - last).coerceIn(0L, 64L)
            last = now
            progress = (progress + dt.toFloat() / durationMillis.coerceAtLeast(300L))
                .coerceAtMost(1f)
        }
    }
    // Real voice position wins when the engine reports it; never let
    // the highlight run backwards within one line.
    val shownProgress = if (playing) {
        maxOf(progress, spokenFraction ?: 0f)
    } else if (progress == 0f && spokenFraction == null) {
        1f
    } else {
        maxOf(progress, spokenFraction ?: 0f)
    }
    val enter = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        enter.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
    }
    Row(
        modifier = modifier.fillMaxWidth()
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 14f
            }
            .clip(RoundedCornerShape(16.dp))
            .background(t.card.copy(alpha = if (overlay) 0.78f else 0.96f))
            .border(1.dp, t.hairline, RoundedCornerShape(16.dp))
            .padding(
                horizontal = if (overlay) 10.dp else 12.dp,
                vertical = if (overlay) 6.dp else 8.dp,
            ),
        verticalAlignment = Alignment.Top,
    ) {
        PersonaAvatar(
            teacherName, if (overlay) 26.dp else 34.dp,
            speaking = speaking || playing,
            teacher = true,
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    teacherName,
                    style = AtelierTheme.text.labelMedium,
                    color = t.accent,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    when {
                        speaking -> "正在讲解"
                        playing -> "讲解中"
                        else -> "已暂停"
                    },
                    style = AtelierTheme.text.labelSmall,
                    color = t.softInk,
                    maxLines = 1,
                )
                if (speaking || playing) {
                    Spacer(Modifier.width(7.dp))
                    TypingDots(t.accent)
                }
            }
            KaraokeText(
                text = text,
                progress = shownProgress,
                style = if (overlay) {
                    AtelierTheme.text.bodySmall
                } else {
                    AtelierTheme.text.bodyMedium
                },
                spokenColor = t.ink,
                currentColor = t.accent,
                upcomingColor = t.softInk,
            )
            Box(
                Modifier.fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(t.hairline.copy(alpha = 0.55f)),
            ) {
                Box(
                    Modifier.fillMaxWidth(shownProgress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(t.accent),
                )
            }
        }
    }
}

/**
 * Slim slide header inside the stage frame: type tag, scene title on
 * one line, page pill on the right, hairline underneath. Keeps the
 * 16:9 stage mostly for the slide itself.
 */
@Composable
internal fun SceneStageHeader(scene: Scene, courseTitle: String, pageLabel: String) {
    val t = cognaraTokens()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SceneTypeTag(scene)
            Spacer(Modifier.width(10.dp))
            Text(
                scene.title,
                style = AtelierTheme.text.titleMedium,
                color = t.ink,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                courseTitle.take(10),
                style = AtelierTheme.text.labelSmall,
                color = t.softInk,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            TintPill(pageLabel, icon = "classroom")
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
    }
}

/**
 * Bottom playback bar, original arrangement: a seekable progress
 * track on the top edge, then previous scene / play-pause / next
 * scene / skip action, scene position and status, speed, subtitle,
 * whiteboard, voice ask, fullscreen and raise hand. Narrow portrait
 * folds the tool icons onto a second row instead of hiding them.
 * Every target is at least 44dp and responds immediately.
 */
@Composable
internal fun PlaybackBar(
    playing: Boolean,
    speed: Float,
    subtitleOn: Boolean,
    showBoard: Boolean,
    statusText: String,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onSpeed: () -> Unit,
    onToggleSubtitle: () -> Unit,
    onToggleBoard: () -> Unit,
    onAsk: () -> Unit,
    onVoiceAsk: () -> Unit,
    modifier: Modifier = Modifier,
    progressFraction: Float = 0f,
    sceneIndex: Int = 0,
    sceneCount: Int = 0,
    immersive: Boolean = false,
    onSeekScene: (Int) -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
) {
    val t = cognaraTokens()
    Column(Modifier.fillMaxWidth().background(t.card).then(modifier)) {
        // Seekable whole-course progress on the bar top edge; tapping
        // jumps to the scene at that position.
        val animatedProgress by animateFloatAsState(
            targetValue = progressFraction.coerceIn(0f, 1f),
            animationSpec = tween(650, easing = FastOutSlowInEasing),
            label = "playbackProgress",
        )
        Box(
            Modifier.fillMaxWidth().height(20.dp)
                .semantics {
                    contentDescription =
                        "课堂进度，场景 ${sceneIndex + 1} / $sceneCount，点按跳转场景"
                    role = Role.Button
                }
                .pointerInput(sceneCount) {
                    detectTapGestures { offset ->
                        if (sceneCount > 0 && size.width > 0) {
                            val target = (offset.x / size.width * sceneCount)
                                .toInt().coerceIn(0, sceneCount - 1)
                            onSeekScene(target)
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier.fillMaxWidth().height(4.dp)
                    .background(t.hairline.copy(alpha = 0.7f)),
            )
            Box(
                Modifier.fillMaxWidth(animatedProgress).height(4.dp)
                    .background(t.accent),
            )
            if (sceneCount > 1) {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    for (i in 1 until sceneCount) {
                        val x = size.width * i / sceneCount
                        drawLine(
                            t.card, Offset(x, 0f), Offset(x, size.height),
                            strokeWidth = 2f,
                        )
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.offset(
                        x = (maxWidth * animatedProgress - 7.dp)
                            .coerceIn(0.dp, maxOf(maxWidth - 14.dp, 0.dp)),
                    )
                        .size(14.dp).clip(CircleShape)
                        .background(t.accent)
                        .border(2.dp, t.card, CircleShape),
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 600.dp
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AtelierIconButton("prev", "上一场景", onPrev)
                    val playPop = remember(playing) { Animatable(0.88f) }
                    LaunchedEffect(playing) {
                        playPop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
                    }
                    Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                        if (playing) {
                            val transition = rememberInfiniteTransition(label = "playHalo")
                            val halo by transition.animateFloat(
                                initialValue = 0f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    tween(1600, easing = LinearEasing),
                                    RepeatMode.Restart,
                                ),
                                label = "playHaloPhase",
                            )
                            Box(
                                Modifier.size((50f + 14f * halo).dp).clip(CircleShape)
                                    .background(t.accent.copy(alpha = 0.18f * (1f - halo))),
                            )
                        }
                        Box(
                            Modifier.size(50.dp)
                                .graphicsLayer {
                                    scaleX = playPop.value
                                    scaleY = playPop.value
                                }
                                .clip(CircleShape).background(t.accent)
                                .semantics {
                                    contentDescription = if (playing) "暂停播放" else "播放"
                                    role = Role.Button
                                    this.selected = playing
                                }
                                .clickable { onTogglePlay() },
                            contentAlignment = Alignment.Center,
                        ) {
                            CognaraIcon(
                                if (playing) "pause" else "play",
                                size = 21.dp, tint = t.onAccent,
                            )
                        }
                    }
                    AtelierIconButton("next", "下一场景", onNext)
                    AtelierIconButton("skip", "跳过当前动作", onSkip)
                    if (!compact) {
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (sceneCount > 0) {
                                    "场景 ${sceneIndex + 1} / $sceneCount"
                                } else {
                                    "课堂"
                                },
                                style = AtelierTheme.text.labelLarge,
                                color = t.ink,
                                maxLines = 1,
                            )
                            Text(
                                statusText,
                                style = AtelierTheme.text.labelSmall,
                                color = t.softInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Row(
                        Modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
                            .background(t.paper)
                            .border(1.dp, t.hairline, RoundedCornerShape(22.dp))
                            .semantics {
                                contentDescription = "播放速度，当前 ${speed} 倍，点按切换"
                                role = Role.Button
                            }
                            .clickable { onSpeed() }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CognaraIcon("speed", size = 15.dp, tint = t.accent)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${speed}x",
                            style = AtelierTheme.text.labelLarge,
                            color = t.ink,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (!compact) {
                        AtelierIconButton(
                            "subtitle",
                            if (subtitleOn) "关闭字幕" else "打开字幕",
                            onToggleSubtitle, active = subtitleOn,
                        )
                        AtelierIconButton(
                            "board",
                            if (showBoard) "关闭白板" else "打开白板",
                            onToggleBoard, active = showBoard,
                        )
                        AtelierIconButton("mic", "语音提问", onVoiceAsk)
                        AtelierIconButton(
                            if (immersive) "compress" else "expand",
                            if (immersive) "退出沉浸全屏" else "沉浸全屏",
                            onToggleFullscreen, active = immersive,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Row(
                        Modifier.height(44.dp).clip(RoundedCornerShape(22.dp))
                            .background(t.accentSoft)
                            .semantics {
                                contentDescription = "举手提问"
                                role = Role.Button
                            }
                            .clickable { onAsk() }
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CognaraIcon("hand", size = 17.dp, tint = t.onAccentSoft)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "举手",
                            style = AtelierTheme.text.labelLarge,
                            color = t.onAccentSoft,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (compact) {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (playing) {
                            val transition =
                                rememberInfiniteTransition(label = "statusDot")
                            val pulse by transition.animateFloat(
                                initialValue = 0.35f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(
                                    tween(900, easing = FastOutSlowInEasing),
                                    RepeatMode.Reverse,
                                ),
                                label = "statusDotAlpha",
                            )
                            Box(
                                Modifier.size(8.dp).clip(CircleShape)
                                    .background(t.accent.copy(alpha = pulse)),
                            )
                        } else {
                            Box(
                                Modifier.size(8.dp).clip(CircleShape)
                                    .background(t.softInk.copy(alpha = 0.5f)),
                            )
                        }
                        Spacer(Modifier.width(7.dp))
                        Text(
                            statusText,
                            style = AtelierTheme.text.labelMedium,
                            color = t.softInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        AtelierIconButton(
                            "subtitle",
                            if (subtitleOn) "关闭字幕" else "打开字幕",
                            onToggleSubtitle, active = subtitleOn,
                        )
                        AtelierIconButton(
                            "board",
                            if (showBoard) "关闭白板" else "打开白板",
                            onToggleBoard, active = showBoard,
                        )
                        AtelierIconButton("mic", "语音提问", onVoiceAsk)
                        AtelierIconButton(
                            if (immersive) "compress" else "expand",
                            if (immersive) "退出沉浸全屏" else "沉浸全屏",
                            onToggleFullscreen, active = immersive,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The central stage: a framed slide surface (16:9 for slides, full
 * height for interactive scenes) with the slim scene header, the
 * scene renderer scrolling inside, arrow marks, the whiteboard
 * overlay rising from the bottom, a spotlight indicator and the
 * teacher laser dot gliding over the slide.
 */
@Composable
private fun StageCard(
    course: Course,
    scene: Scene,
    playback: PlaybackState,
    settingsSpotlight: Boolean,
    showBoard: Boolean,
    boardReveal: Int,
    laserEnabled: Boolean,
    laserPos: Pair<Float, Float>?,
    highlightIndices: Set<Int> = emptySet(),
    underlineIndices: Set<Int> = emptySet(),
    circleIndices: Set<Int> = emptySet(),
    arrows: List<ClassroomAction.Arrow> = emptyList(),
    table: ClassroomAction.Table? = null,
    codeHighlightLine: Int = -1,
    quizPrompt: String? = null,
    summaryCard: String? = null,
    discussionTopic: String? = null,
    subtitleOverlay: Boolean = false,
    onQuizSubmit: (Int, Int) -> Unit,
    onToggleMilestone: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val spotlightOn = settingsSpotlight && playback.spotlightIndex >= 0
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.clip(shape)
            .background(t.card)
            .border(
                if (spotlightOn) 2.dp else 1.dp,
                if (spotlightOn) t.accent.copy(alpha = 0.65f) else t.hairline,
                shape,
            ),
    ) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val stageMaxWidth = maxWidth
                val stageMaxHeight = maxHeight
                val boardHeight = (stageMaxHeight * 0.68f).coerceIn(118.dp, 216.dp)
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CompositionLocalProvider(
                        LocalSlideFooter provides SlideFooterInfo(
                            course.title,
                            "第 ${playback.sceneIndex + 1} 页",
                        ),
                    ) {
                    when (scene.type) {
                        SceneType.SLIDE -> SlideScene(
                            scene, playback.spotlightIndex, settingsSpotlight,
                            highlightIndices = highlightIndices,
                            underlineIndices = underlineIndices,
                            circleIndices = circleIndices,
                        )
                        SceneType.QUIZ -> QuizScene(scene, onQuizSubmit)
                        SceneType.SIM -> SimScene(scene)
                        SceneType.PBL -> PblScene(scene, onToggleMilestone)
                        SceneType.MINDMAP -> MindmapScene(scene)
                        SceneType.CODE -> CodeScene(scene, highlightLine = codeHighlightLine)
                        SceneType.GAME -> GameScene(scene, onQuizSubmit)
                    }
                    }
                    quizPrompt?.let {
                        StageEnter(key = "quiz-$it") {
                            ActionCard(icon = "quiz", title = "测验提示", text = it)
                        }
                    }
                    discussionTopic?.let {
                        StageEnter(key = "disc-$it", staggerMillis = 60) {
                            ActionCard(icon = "chat", title = "同学讨论", text = it)
                        }
                    }
                    table?.let {
                        StageEnter(key = "table-${it.rows.hashCode()}", staggerMillis = 90) {
                            ActionTableCard(it)
                        }
                    }
                    summaryCard?.let {
                        StageEnter(key = "summary-$it", staggerMillis = 120) {
                            ActionCard(icon = "sparkles", title = "本页总结", text = it)
                        }
                    }
                    // Room for the landscape subtitle overlay only; in
                    // portrait the subtitle lives below the stage, so the
                    // slide keeps its full height.
                    if (subtitleOverlay) {
                        Spacer(Modifier.height(52.dp))
                    }
                }
                if (arrows.isNotEmpty()) {
                    val arrowColor = AtelierTheme.colors.error
                    val drawProgress = remember(scene.id, arrows.size) { Animatable(0f) }
                    LaunchedEffect(scene.id, arrows.size) {
                        drawProgress.snapTo(0f)
                        drawProgress.animateTo(
                            1f, tween(620, easing = FastOutSlowInEasing),
                        )
                    }
                    Canvas(Modifier.matchParentSize()) {
                        arrows.forEach { arrow ->
                            val from = Offset(size.width * arrow.x1, size.height * arrow.y1)
                            val fullTo = Offset(size.width * arrow.x2, size.height * arrow.y2)
                            val to = Offset(
                                from.x + (fullTo.x - from.x) * drawProgress.value,
                                from.y + (fullTo.y - from.y) * drawProgress.value,
                            )
                            drawLine(
                                arrowColor.copy(alpha = 0.18f), from, to,
                                strokeWidth = 15f, cap = StrokeCap.Round,
                            )
                            drawLine(
                                arrowColor, from, to,
                                strokeWidth = 6f, cap = StrokeCap.Round,
                            )
                            drawCircle(arrowColor, 7f, from)
                            if (drawProgress.value > 0.85f) {
                                val angle = kotlin.math.atan2(
                                    fullTo.y - from.y, fullTo.x - from.x,
                                )
                                listOf(2.65f, -2.65f).forEach { spread ->
                                    drawLine(
                                        arrowColor, fullTo,
                                        Offset(
                                            fullTo.x + 26f * kotlin.math.cos(angle + spread),
                                            fullTo.y + 26f * kotlin.math.sin(angle + spread),
                                        ),
                                        strokeWidth = 6f, cap = StrokeCap.Round,
                                    )
                                }
                                drawCircle(arrowColor.copy(alpha = 0.2f), 18f, fullTo)
                            }
                        }
                    }
                }
                // Whiteboard overlay rising over the slide bottom.
                androidx.compose.animation.AnimatedVisibility(
                    visible = showBoard,
                    enter = slideInVertically(tween(360, easing = FastOutSlowInEasing)) {
                        it / 3
                    } + fadeIn(tween(280)),
                    exit = slideOutHorizontally(tween(220)) { it / 6 } + fadeOut(tween(180)),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Box(Modifier.fillMaxWidth().padding(12.dp)) {
                        Whiteboard(
                            scene = scene,
                            laserEnabled = laserEnabled,
                            revealCount = boardReveal,
                            laserPos = laserPos,
                            boardHeight = boardHeight,
                        )
                    }
                }
                if (spotlightOn) {
                    Row(
                        Modifier.align(Alignment.TopEnd)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(50))
                            .background(t.accentSoft.copy(alpha = 0.92f))
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CognaraIcon("eye", size = 13.dp, tint = t.onAccentSoft)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "聚光灯",
                            style = AtelierTheme.text.labelSmall,
                            color = t.onAccentSoft,
                        )
                    }
                }
                // Laser dot gliding over the slide itself.
                if (laserEnabled && laserPos != null) {
                    val laserX by animateFloatAsState(
                        laserPos.first.coerceIn(0f, 1f),
                        tween(520, easing = FastOutSlowInEasing),
                        label = "stageLaserX",
                    )
                    val laserY by animateFloatAsState(
                        laserPos.second.coerceIn(0f, 1f),
                        tween(520, easing = FastOutSlowInEasing),
                        label = "stageLaserY",
                    )
                    val transition = rememberInfiniteTransition(label = "stageLaser")
                    val pulse by transition.animateFloat(
                        initialValue = 0.55f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            tween(700, easing = FastOutSlowInEasing),
                            RepeatMode.Reverse,
                        ),
                        label = "stageLaserPulse",
                    )
                    Box(
                        Modifier.offset(
                            x = stageMaxWidth * laserX - 13.dp,
                            y = stageMaxHeight * laserY - 13.dp,
                        )
                            .size(26.dp).clip(CircleShape)
                            .background(
                                AtelierTheme.colors.error.copy(alpha = 0.16f * pulse),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(11.dp).clip(CircleShape)
                                .background(
                                    AtelierTheme.colors.error.copy(alpha = 0.4f),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(6.dp).clip(CircleShape)
                                    .background(AtelierTheme.colors.error),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Card rendered for quiz_prompt / discussion_start / summary_card actions. */
@Composable
internal fun ActionCard(icon: String, title: String, text: String) {
    val t = cognaraTokens()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.accentSoft).padding(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(t.card.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            CognaraIcon(icon, size = 18.dp, tint = t.accent)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = AtelierTheme.text.labelMedium, color = t.accent, fontWeight = FontWeight.Bold)
            Text(text, style = AtelierTheme.text.bodyMedium, color = t.onAccentSoft)
        }
    }
}

/** Table card rendered for the table action; first row is the header. */
@Composable
internal fun ActionTableCard(table: ClassroomAction.Table) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AtelierTheme.colors.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("list", size = 18.dp, tint = AtelierTheme.colors.primary)
                Spacer(Modifier.width(8.dp))
                Text("老师表格", style = AtelierTheme.text.labelLarge)
            }
            table.rows.forEachIndexed { rowIndex, row ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (rowIndex == 0) {
                                AtelierTheme.colors.primaryContainer
                            } else if (rowIndex % 2 == 0) {
                                AtelierTheme.colors.surfaceVariant.copy(alpha = 0.5f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { cell ->
                        Text(
                            cell,
                            style = AtelierTheme.text.bodyMedium,
                            fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (rowIndex == 0) {
                                AtelierTheme.colors.onPrimaryContainer
                            } else {
                                AtelierTheme.colors.onSurface
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TeacherCard(
    teacherName: String,
    narration: String,
    playing: Boolean,
    onSpeak: () -> Unit,
    ttsEnabled: Boolean,
) {
    if (narration.isBlank()) return
    // [playing] is the real TTS speaking state (utterance callbacks),
    // not a timed guess after a tap.
    val speaking = playing
    val t = cognaraTokens()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PersonaAvatar(teacherName, 46.dp, speaking = speaking, teacher = true)
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        teacherName,
                        style = AtelierTheme.text.titleSmall,
                        color = t.ink,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    TintPill(if (speaking) "正在讲解" else "AI 老师", icon = "voice")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (speaking) "跟着字幕一起听" else "讲解稿 · 点喇叭朗读",
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                        maxLines = 1,
                    )
                    if (speaking) {
                        Spacer(Modifier.width(8.dp))
                        TypingDots(t.accent)
                    }
                }
            }
            if (ttsEnabled) IconAction("voice", "朗读讲解") { onSpeak() }
        }
        // Narration as the teacher speech bubble in the panel.
        Box(
            Modifier.fillMaxWidth()
                .clip(
                    RoundedCornerShape(
                        topStart = 4.dp, topEnd = 16.dp,
                        bottomStart = 16.dp, bottomEnd = 16.dp,
                    ),
                )
                .background(t.bubbleIn)
                .border(
                    1.dp, t.hairline,
                    RoundedCornerShape(
                        topStart = 4.dp, topEnd = 16.dp,
                        bottomStart = 16.dp, bottomEnd = 16.dp,
                    ),
                )
                .padding(horizontal = 14.dp, vertical = 11.dp),
        ) {
            Text(narration, style = AtelierTheme.text.bodyLarge, color = t.onBubbleIn)
        }
    }
}

@Composable
fun IconAction(
    kind: String,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    AtelierIconButton(icon = kind, label = description, active = active, onClick = onClick)
}

@Composable
internal fun Whiteboard(
    scene: Scene,
    laserEnabled: Boolean,
    revealCount: Int = -1,
    laserPos: Pair<Float, Float>? = null,
    boardHeight: Dp = 176.dp,
) {
    val actions = remember(scene.id, scene.actions, scene.whiteboard) {
        ActionEngine.actionsFor(scene)
    }
    var started by remember(scene.id) { mutableStateOf(false) }
    LaunchedEffect(scene.id) { started = true }
    val sequencerDriven = revealCount >= 0
    val progress by animateFloatAsState(
        targetValue = if (started || sequencerDriven) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (sequencerDriven) 1 else 1100,
            easing = LinearEasing,
        ),
        label = "board",
    )
    // The newest board stroke draws itself in over ~0.65s; earlier
    // strokes are already inked. Keyed by revealCount so each board
    // action gets its own draw-in.
    val strokeProgress = remember(scene.id) { Animatable(1f) }
    LaunchedEffect(scene.id, revealCount) {
        if (sequencerDriven && revealCount > 0) {
            strokeProgress.snapTo(0f)
            strokeProgress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        }
    }
    val t = cognaraTokens()
    val ink = t.ink
    val accent = t.warm
    val primary = t.accent

    // The infinite laser animation only runs while the laser is on;
    // otherwise it would keep the frame clock busy for nothing.
    val laserPhase = if (laserEnabled) {
        val transition = rememberInfiniteTransition(label = "laser")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(2600, easing = LinearEasing),
                RepeatMode.Restart,
            ),
            label = "laserPhase",
        )
        phase
    } else {
        0f
    }
    // Laser glides to its target instead of teleporting.
    val laserTargetX = laserPos?.first ?: (0.15f + 0.7f * laserPhase)
    val laserTargetY = laserPos?.second ?: (0.42f + 0.2f * sin(laserPhase * 6.28f))
    val laserX by animateFloatAsState(
        laserTargetX, tween(520, easing = FastOutSlowInEasing), label = "laserX",
    )
    val laserY by animateFloatAsState(
        laserTargetY, tween(520, easing = FastOutSlowInEasing), label = "laserY",
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = t.card),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.border(1.dp, t.hairline, RoundedCornerShape(16.dp)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(t.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("board", size = 17.dp, tint = primary)
                }
                Spacer(Modifier.width(8.dp))
                Text("老师白板", style = AtelierTheme.text.labelLarge, color = t.ink, fontWeight = FontWeight.Bold)
                if (sequencerDriven) {
                    val total = actions.count { ActionEngine.isBoardAction(it) }
                    Spacer(Modifier.width(8.dp))
                    TintPill("${minOf(revealCount, total)} / $total", icon = "edit")
                }
                Spacer(Modifier.weight(1f))
                if (laserEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape)
                                .background(AtelierTheme.colors.error),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            "激光笔",
                            style = AtelierTheme.text.labelSmall,
                            color = AtelierTheme.colors.error,
                        )
                    }
                }
            }
            BoxWithConstraints(
                Modifier.fillMaxWidth().height(boardHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .background(t.paper)
                    .border(1.dp, t.hairline.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
            ) {
                val boardWidth = maxWidth
                Canvas(Modifier.fillMaxSize()) {
                    // Faint dotted grid, like a real whiteboard film.
                    var gx = 22f
                    while (gx < size.width) {
                        var gy = 22f
                        while (gy < size.height) {
                            drawCircle(t.hairline.copy(alpha = 0.45f), 2f, Offset(gx, gy))
                            gy += 40f
                        }
                        gx += 40f
                    }
                    val boardActions = actions.filter { ActionEngine.isBoardAction(it) }
                    val visibleCount = if (sequencerDriven) {
                        revealCount.coerceIn(0, boardActions.size)
                    } else {
                        (boardActions.size * progress).toInt().coerceAtLeast(
                            if (boardActions.isEmpty()) 0 else 1,
                        )
                    }
                    fun paintFor(color: Color, textSize: Float) =
                        android.graphics.Paint().apply {
                            this.color = android.graphics.Color.rgb(
                                (color.red * 255).toInt(),
                                (color.green * 255).toInt(),
                                (color.blue * 255).toInt(),
                            )
                            this.textSize = textSize
                            isFakeBoldText = true
                            isAntiAlias = true
                        }
                    var textY = 46f
                    boardActions.take(visibleCount).forEachIndexed { actionIndex, action ->
                        val isLatest = sequencerDriven && actionIndex == visibleCount - 1
                        val drawFraction = if (isLatest) strokeProgress.value else 1f
                        when (action) {
                            is ClassroomAction.BoardText -> {
                                val paint = paintFor(ink, 40f)
                                val fullWidth = paint.measureText(action.text)
                                // Handwritten feel: a hair of tilt, and
                                // the newest line is underlined as the
                                // marker travels across it.
                                with(drawContext.canvas.nativeCanvas) {
                                    save()
                                    rotate(-0.5f, 24f, textY)
                                    drawText(action.text, 24f, textY, paint)
                                    restore()
                                }
                                val underlineWidth = fullWidth * drawFraction
                                if (underlineWidth > 4f) {
                                    drawLine(
                                        accent.copy(alpha = 0.85f),
                                        Offset(24f, textY + 12f),
                                        Offset(24f + underlineWidth, textY + 12f),
                                        strokeWidth = 5f,
                                        cap = StrokeCap.Round,
                                    )
                                }
                                textY += 58f
                            }
                            is ClassroomAction.BoardShape -> {
                                val shapeColor = primary
                                when (action.shape.lowercase()) {
                                    "circle" -> {
                                        drawArc(
                                            shapeColor.copy(alpha = 0.16f),
                                            startAngle = -90f, sweepAngle = 360f * drawFraction,
                                            useCenter = false,
                                            topLeft = Offset(size.width - 162f, 26f),
                                            size = androidx.compose.ui.geometry.Size(104f, 104f),
                                            style = Stroke(width = 13f, cap = StrokeCap.Round),
                                        )
                                        drawArc(
                                            shapeColor,
                                            startAngle = -90f, sweepAngle = 360f * drawFraction,
                                            useCenter = false,
                                            topLeft = Offset(size.width - 162f, 26f),
                                            size = androidx.compose.ui.geometry.Size(104f, 104f),
                                            style = Stroke(width = 5f, cap = StrokeCap.Round),
                                        )
                                    }
                                    "rect" -> {
                                        val left = size.width - 190f
                                        val top = 30f
                                        val w = 150f
                                        val h = 92f
                                        val perimeter = 2f * (w + h)
                                        var remaining = perimeter * drawFraction
                                        val corners = listOf(
                                            Offset(left, top) to Offset(left + w, top),
                                            Offset(left + w, top) to Offset(left + w, top + h),
                                            Offset(left + w, top + h) to Offset(left, top + h),
                                            Offset(left, top + h) to Offset(left, top),
                                        )
                                        for ((from, to) in corners) {
                                            if (remaining <= 0f) break
                                            val segment = kotlin.math.hypot(to.x - from.x, to.y - from.y)
                                            val take = minOf(remaining, segment)
                                            val end = Offset(
                                                from.x + (to.x - from.x) * take / segment,
                                                from.y + (to.y - from.y) * take / segment,
                                            )
                                            drawLine(
                                                shapeColor, from, end,
                                                strokeWidth = 5f, cap = StrokeCap.Round,
                                            )
                                            remaining -= take
                                        }
                                    }
                                    "triangle" -> {
                                        val apex = Offset(size.width - 115f, 26f)
                                        val bl = Offset(size.width - 185f, 122f)
                                        val br = Offset(size.width - 45f, 122f)
                                        val points = listOf(apex, br, bl, apex)
                                        var remaining = 3f * drawFraction
                                        for (i in 0 until 3) {
                                            if (remaining <= 0f) break
                                            val from = points[i]
                                            val to = points[i + 1]
                                            val take = minOf(remaining, 1f)
                                            drawLine(
                                                shapeColor, from,
                                                Offset(
                                                    from.x + (to.x - from.x) * take,
                                                    from.y + (to.y - from.y) * take,
                                                ),
                                                strokeWidth = 5f, cap = StrokeCap.Round,
                                            )
                                            remaining -= take
                                        }
                                    }
                                    "line" -> {
                                        drawLine(
                                            shapeColor,
                                            Offset(size.width - 210f, 76f),
                                            Offset(size.width - 210f + 160f * drawFraction, 76f),
                                            strokeWidth = 6f, cap = StrokeCap.Round,
                                        )
                                    }
                                    else -> {
                                        // arrow: shaft grows, head lands last
                                        val from = Offset(size.width - 210f, 120f)
                                        val to = Offset(size.width - 50f, 110f)
                                        val control = Offset(size.width - 130f, 10f)
                                        val path = Path()
                                        path.moveTo(from.x, from.y)
                                        val steps = 24
                                        val upto = (steps * drawFraction).toInt().coerceAtLeast(1)
                                        for (i in 1..upto) {
                                            val tt = i.toFloat() / steps
                                            val x = (1 - tt) * (1 - tt) * from.x +
                                                2 * (1 - tt) * tt * control.x + tt * tt * to.x
                                            val y = (1 - tt) * (1 - tt) * from.y +
                                                2 * (1 - tt) * tt * control.y + tt * tt * to.y
                                            path.lineTo(x, y)
                                        }
                                        drawPath(
                                            path, accent,
                                            style = Stroke(width = 6f, cap = StrokeCap.Round),
                                        )
                                        if (drawFraction > 0.9f) {
                                            drawLine(
                                                accent, to,
                                                Offset(size.width - 84f, 104f),
                                                6f, cap = StrokeCap.Round,
                                            )
                                            drawLine(
                                                accent, to,
                                                Offset(size.width - 58f, 76f),
                                                6f, cap = StrokeCap.Round,
                                            )
                                        }
                                    }
                                }
                            }
                            is ClassroomAction.BoardChart -> {
                                val max = action.values.maxOrNull()?.takeIf { it > 0f } ?: 1f
                                val slot = 230f / maxOf(action.values.size, 1)
                                action.values.forEachIndexed { i, value ->
                                    val grow = if (isLatest) {
                                        (drawFraction * 1.4f - i * 0.08f).coerceIn(0f, 1f)
                                    } else {
                                        progress
                                    }
                                    val barHeight = value / max * 92f * grow
                                    val barLeft = 24f + i * slot
                                    drawRoundRect(
                                        primary.copy(alpha = 0.88f),
                                        topLeft = Offset(barLeft, size.height - 34f - barHeight),
                                        size = androidx.compose.ui.geometry.Size(slot * 0.6f, barHeight),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(7f, 7f),
                                    )
                                    if (grow > 0.6f) {
                                        val label = if (value == value.toInt().toFloat()) {
                                            value.toInt().toString()
                                        } else {
                                            "%.1f".format(value)
                                        }
                                        drawContext.canvas.nativeCanvas.drawText(
                                            label,
                                            barLeft,
                                            size.height - 42f - barHeight,
                                            paintFor(primary, 28f),
                                        )
                                    }
                                }
                                drawLine(
                                    t.hairline,
                                    Offset(18f, size.height - 32f),
                                    Offset(260f, size.height - 32f),
                                    strokeWidth = 3f, cap = StrokeCap.Round,
                                )
                            }
                            is ClassroomAction.Table -> {
                                val header = action.rows.firstOrNull()?.joinToString(" | ").orEmpty()
                                if (header.isNotEmpty()) {
                                    drawContext.canvas.nativeCanvas.drawText(
                                        header,
                                        24f,
                                        textY,
                                        paintFor(ink, 36f),
                                    )
                                    val paint = paintFor(ink, 36f)
                                    val underlineWidth = paint.measureText(header) * drawFraction
                                    if (underlineWidth > 4f) {
                                        drawLine(
                                            accent.copy(alpha = 0.85f),
                                            Offset(24f, textY + 11f),
                                            Offset(24f + underlineWidth, textY + 11f),
                                            strokeWidth = 5f, cap = StrokeCap.Round,
                                        )
                                    }
                                    textY += 52f
                                }
                            }
                            else -> Unit
                        }
                    }
                    // Marker tray line along the bottom edge.
                    drawLine(
                        accent.copy(alpha = 0.7f),
                        Offset(24f, size.height - 12f),
                        Offset(24f + (size.width - 48f) * progress, size.height - 12f),
                        strokeWidth = 5f, cap = StrokeCap.Round,
                    )
                }
                if (laserEnabled) {
                    val pulse = 0.5f + 0.5f * sin(laserPhase * 6.28f * 2f)
                    Box(
                        Modifier
                            .offset(
                                x = boardWidth * laserX.coerceIn(0f, 0.94f),
                                y = boardHeight * laserY.coerceIn(0f, 0.90f),
                            )
                            .size((26f + 8f * pulse).dp)
                            .clip(CircleShape)
                            .background(AtelierTheme.colors.error.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.size(13.dp)
                                .clip(CircleShape)
                                .background(AtelierTheme.colors.error.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(7.dp)
                                    .clip(CircleShape)
                                    .background(AtelierTheme.colors.error),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscussionPanel(
    discussion: List<Pair<String, String>>,
    fromModel: Boolean,
    busy: Boolean,
    onLoad: () -> Unit,
    sceneTitle: String = "",
    randomHandsEnabled: Boolean = true,
) {
    val t = cognaraTokens()
    var handsOn by remember { mutableStateOf(randomHandsEnabled) }
    var raisedHand by remember(sceneTitle) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(handsOn, sceneTitle) {
        raisedHand = null
        if (!handsOn) return@LaunchedEffect
        while (true) {
            delay(Random.nextLong(20_000L, 40_000L))
            val mate = Classmates.all.random()
            raisedHand = mate.name to listOf(
                "老师，这一页最关键的一步是什么？",
                "我想到一个反例，可以说说吗？",
                "这个和生活里的例子好像！",
                "这里我没跟上，能再讲一遍吗？",
            ).random()
            delay(9_000L)
            raisedHand = null
            delay(Random.nextLong(15_000L, 30_000L))
        }
    }
    val lastSpeaker = discussion.lastOrNull()?.first
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AI 同学讨论", style = AtelierTheme.text.titleMedium, color = t.ink, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        busy -> "同学们正在想…"
                        raisedHand != null -> "${raisedHand!!.first}举手了，等老师点名"
                        discussion.isNotEmpty() -> "讨论进行中"
                        else -> "三位同学陪你一起想"
                    },
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                )
            }
            AtelierSecondaryButton(if (discussion.isEmpty()) "开始讨论" else "换一轮", "chat", onLoad, enabled = !busy)
        }
        // Classmate presence row: who is speaking / raising a hand.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            Classmates.all.forEach { mate ->
                val isRaised = raisedHand?.first == mate.name
                val isSpeaking = busy && discussion.isEmpty() && mate.name == "小满" ||
                    (!busy && lastSpeaker == mate.name && raisedHand == null)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    PersonaAvatar(
                        mate.name, 52.dp,
                        speaking = isSpeaking,
                        raisedHand = isRaised,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        mate.name,
                        style = AtelierTheme.text.labelMedium,
                        color = t.ink,
                        fontWeight = if (isRaised || isSpeaking) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                    )
                    Text(
                        when {
                            isRaised -> "举手中"
                            isSpeaking -> "发言中"
                            else -> mate.persona.take(6)
                        },
                        style = AtelierTheme.text.labelSmall,
                        color = if (isRaised) t.warm else t.softInk,
                    )
                }
            }
        }
        // Turn-taking queue while a hand is up.
        AnimatedVisibility(
            visible = raisedHand != null,
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) +
                fadeIn(tween(240)),
            exit = shrinkVertically(tween(220)) + fadeOut(tween(160)),
        ) {
            val queue = listOfNotNull(raisedHand?.first) +
                Classmates.all.map { it.name }.filter { it != raisedHand?.first }
            HandQueueRow(queue)
        }
        raisedHand?.let { (name, line) ->
            StageSpeechBubble(name = name, text = line, raisedHand = true)
        }
        AtelierSwitchRow("同学随机举手", "讨论时同学会随机提问互动", handsOn) { handsOn = it }
        if (busy) {
            // Someone is composing the next line.
            val thinker = Classmates.all[
                discussion.size % Classmates.all.size
            ].name
            StageSpeechBubble(name = thinker, text = "", speaking = true)
        }
        if (discussion.isEmpty() && !busy) {
            Text("小满爱追问、阿澈爱举反例、团团爱联系生活。点「开始讨论」听听他们的想法。", style = AtelierTheme.text.bodySmall, color = t.softInk)
        } else if (discussion.isNotEmpty()) {
            discussion.forEachIndexed { index, (name, text) ->
                StageSpeechBubble(
                    name = name,
                    text = text,
                    speaking = index == discussion.lastIndex && !busy,
                    staggerMillis = minOf(index * 90, 360),
                )
            }
            Text(if (fromModel) "由模型实时生成" else "本地脚本讨论", style = AtelierTheme.text.labelSmall, color = t.softInk)
        }
    }
}

@Composable
internal fun FinishedSummary(
    course: Course,
    quizSummary: Pair<Int, Int>?,
    onRestart: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val t = cognaraTokens()
    val quizFraction = quizSummary
        ?.takeIf { it.second > 0 }
        ?.let { it.first.toFloat() / it.second }
    val ringFraction = quizFraction
        ?: if (course.mastery > 0) course.mastery / 100f else 1f
    val ringCenter = quizSummary?.let { "${it.first}/${it.second}" }
        ?: if (course.mastery > 0) "${course.mastery}%" else "100%"
    val ringSub = if (quizSummary != null) "测验答对" else "本课完成"
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box {
            PaperCard(containerColor = t.accentSoft) {
                Column(
                    Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        ScoreRing(
                            fraction = ringFraction,
                            centerText = ringCenter,
                            subText = ringSub,
                            size = 124.dp,
                        )
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CognaraIcon("sparkles", size = 22.dp, tint = t.accent)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "课堂完成",
                                    style = AtelierTheme.text.headlineMedium,
                                    color = t.onAccentSoft,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                "「${course.title}」共 ${course.scenes.size} 个场景。" +
                                    (quizSummary?.let { "本次测验 ${it.first} / ${it.second}。" } ?: "") +
                                    if (course.mastery > 0) "当前掌握度 ${course.mastery}%。" else "",
                                style = AtelierTheme.text.bodyLarge,
                                color = t.onAccentSoft,
                            )
                            if (course.studySeconds > 0) {
                                TintPill(
                                    "本课累计学习 ${formatStudyDuration(course.studySeconds)}",
                                    icon = "clock",
                                )
                            }
                        }
                    }
                    // Achievement badges for this run.
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        AchievementBadge(
                            icon = "target", label = "完成本课", earned = true,
                            staggerMillis = 150,
                        )
                        AchievementBadge(
                            icon = "quiz",
                            label = when {
                                quizSummary != null && quizSummary.second > 0 &&
                                    quizSummary.first == quizSummary.second -> "测验全对"
                                quizSummary != null -> "完成测验"
                                else -> "测验全对"
                            },
                            earned = quizSummary != null,
                            staggerMillis = 320,
                        )
                        AchievementBadge(
                            icon = "flame", label = "坚持学习",
                            earned = course.studySeconds >= 300,
                            staggerMillis = 490,
                        )
                        AchievementBadge(
                            icon = "compass", label = "探索者",
                            earned = course.scenes.size >= 5,
                            staggerMillis = 660,
                        )
                    }
                }
            }
            ConfettiBurst(
                trigger = "finished-${course.id}-${quizSummary?.first}",
                modifier = Modifier.matchParentSize(),
            )
        }
        StageSpeechBubble(
            name = "老师",
            text = when {
                quizFraction != null && quizFraction >= 1f ->
                    "全对收官！这一课你已经吃透了，去挑战下一课吧。"
                quizFraction != null && quizFraction >= 0.6f ->
                    "学得不错。把错题解析再看一遍，这一课就稳了。"
                else ->
                    "走完一整课就是进步。课后小结在下面，挑一页再学一遍也很好。"
            },
            teacher = true,
            staggerMillis = 200,
        )
        Text("课后小结", style = AtelierTheme.text.titleLarge, color = t.ink)
        course.scenes.forEachIndexed { index, scene ->
            StageEnter(
                key = course.id to index,
                staggerMillis = minOf(index * 65, 390),
            ) {
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(t.paper)
                        .border(1.dp, t.hairline.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(t.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon("check", size = 16.dp, tint = t.onAccent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                scene.title,
                                style = AtelierTheme.text.titleMedium,
                                color = t.ink,
                                modifier = Modifier.weight(1f),
                            )
                            TintPill(scene.type.label, icon = sceneTypeIcon(scene.type))
                        }
                        val point = scene.bullets.firstOrNull() ?: scene.body.take(60)
                        if (point.isNotBlank()) {
                            Text(point, style = AtelierTheme.text.bodySmall, color = t.softInk)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AtelierPrimaryButton("再学一遍", "refresh", onRestart, Modifier.weight(1f))
            AtelierSecondaryButton("导出小结", "share", onClick = {
                shareText(context, course.title, com.cognara.app.engine.Exporter.toMarkdown(course))
            }, modifier = Modifier.weight(1f))
        }
        AtelierSecondaryButton("回到课程书房", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}

fun shareText(context: android.content.Context, title: String, text: String) {
    // Large text in EXTRA_TEXT can exceed the binder transaction limit
    // and crash with TransactionTooLargeException; share it as a file
    // instead. Everything is runCatching-guarded with a truncated-text
    // fallback so sharing never takes the app down.
    val appContext = context.applicationContext
    val sharedAsFile = if (text.length > 50_000) {
        runCatching {
            val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, safeFileName(title) + ".txt")
            file.writeText(text)
            val uri = FileProvider.getUriForFile(
                appContext,
                appContext.packageName + ".fileprovider",
                file,
            )
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, title)
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(
                android.content.Intent.createChooser(intent, "分享").apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            true
        }.getOrDefault(false)
    } else {
        false
    }
    if (!sharedAsFile) {
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, title)
                putExtra(android.content.Intent.EXTRA_TEXT, text.take(50_000))
                if (context !is Activity) {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(
                android.content.Intent.createChooser(intent, "分享").apply {
                    if (context !is Activity) {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                },
            )
        }
    }
}


/** Chinese label for the current classroom action (21 kinds). */
internal fun actionLabel(action: ClassroomAction): String = when (action) {
    is ClassroomAction.Speak -> "老师讲解"
    is ClassroomAction.BoardText -> "白板板书"
    is ClassroomAction.BoardShape -> "白板图形"
    is ClassroomAction.BoardChart -> "白板图表"
    is ClassroomAction.Spotlight -> "聚光灯"
    is ClassroomAction.Laser -> "激光笔"
    is ClassroomAction.Pause -> "停顿思考"
    is ClassroomAction.Ask -> "老师提问"
    is ClassroomAction.Highlight -> "高亮要点"
    is ClassroomAction.Underline -> "下划线"
    is ClassroomAction.CircleMark -> "圈选要点"
    is ClassroomAction.Arrow -> "箭头指示"
    is ClassroomAction.Table -> "表格卡"
    is ClassroomAction.CodeHighlight -> "代码行高亮"
    is ClassroomAction.QuizPrompt -> "测验提示"
    is ClassroomAction.DiscussionStart -> "同学讨论"
    is ClassroomAction.SummaryCard -> "总结卡"
    is ClassroomAction.Zoom -> "放大聚焦"
    is ClassroomAction.Annotate -> "手写批注"
    is ClassroomAction.Poll -> "投票"
    is ClassroomAction.Timer -> "思考计时"
}
