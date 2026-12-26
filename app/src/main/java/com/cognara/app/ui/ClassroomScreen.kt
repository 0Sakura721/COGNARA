package com.cognara.app.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.cognara.app.engine.PlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun ClassroomScreen(
    course: Course,
    viewModel: CognaraViewModel,
    onBack: () -> Unit,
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
        mutableIntStateOf(course.progressScene.coerceIn(0, maxOf(course.scenes.size - 1, 0)))
    }
    var playback by remember(course.id) {
        mutableStateOf(PlaybackState(sceneIndex = savedSceneIndex))
    }
    LaunchedEffect(playback.sceneIndex) { savedSceneIndex = playback.sceneIndex }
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
    var quizSummary by remember(course.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var speedOverride by remember(course.id) { mutableStateOf<Float?>(null) }
    var subtitleOverride by remember(course.id) { mutableStateOf<Boolean?>(null) }
    var immersiveOverride by remember(course.id) { mutableStateOf<Boolean?>(null) }
    val speed = speedOverride ?: settings.playbackSpeed
    val subtitleOn = subtitleOverride ?: settings.subtitleEnabled
    val immersive = immersiveOverride ?: settings.immersive

    val tts = rememberTeacherTts(settings.ttsRate * speed, settings.ttsPitch)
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
    DisposableEffect(course.id) {
        onDispose {
            val seconds = (System.currentTimeMillis() - sceneEnteredAt) / 1000
            viewModel.recordStudy(latestCourse, seconds, latestIndex, latestFinished)
            // Discussion/ask state is VM-global; do not leak it into the
            // next course's classroom.
            viewModel.clearDiscussion()
            viewModel.clearAsk()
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

    // Action sequencer: speak / board / spotlight / laser / pause / ask,
    // executed in ActionEngine order. Pausing or skipping cancels the
    // current delay because the effect keys change.
    LaunchedEffect(playback.playing, playback.sceneIndex, actionIndex, speed, scene?.id) {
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
        when (action) {
            is ClassroomAction.Speak -> {
                subtitleText = action.text
                if (settings.ttsEnabled) tts.speak(action.text)
                val millis = (action.text.length * 190L).coerceIn(2200L, 12000L)
                delay((millis / speed).toLong().coerceAtLeast(600L))
            }
            is ClassroomAction.BoardText,
            is ClassroomAction.BoardShape,
            is ClassroomAction.BoardChart,
            -> {
                showBoard = true
                delay((950f / speed).toLong().coerceAtLeast(250L))
            }
            is ClassroomAction.Spotlight -> {
                if (settings.spotlightEnabled) {
                    playback = playback.copy(spotlightIndex = action.bulletIndex)
                }
                delay((1700f / speed).toLong().coerceAtLeast(400L))
            }
            is ClassroomAction.Laser -> {
                laserPos = action.xFraction to action.yFraction
                showBoard = true
                delay((1300f / speed).toLong().coerceAtLeast(300L))
            }
            is ClassroomAction.Pause -> {
                subtitleText = "（停顿 ${action.seconds.toInt().coerceAtLeast(1)} 秒，想一想刚才的内容）"
                delay((action.seconds * 1000f / speed).toLong().coerceAtLeast(300L))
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
            -> delay((1400f / speed).toLong().coerceAtLeast(350L))
            is ClassroomAction.Table -> {
                showBoard = true
                delay((2200f / speed).toLong().coerceAtLeast(500L))
            }
            is ClassroomAction.CodeHighlight -> {
                subtitleText = "看代码第 ${action.lineIndex + 1} 行"
                delay((1600f / speed).toLong().coerceAtLeast(400L))
            }
            is ClassroomAction.QuizPrompt -> {
                subtitleText = action.text
                if (settings.ttsEnabled) tts.speak(action.text)
                delay((2400f / speed).toLong().coerceAtLeast(600L))
            }
            is ClassroomAction.DiscussionStart -> {
                subtitleText = "讨论：${action.topic}"
                if (settings.classmatesEnabled) viewModel.loadDiscussion(scene)
                delay((2600f / speed).toLong().coerceAtLeast(600L))
            }
            is ClassroomAction.SummaryCard -> {
                subtitleText = action.text
                if (settings.ttsEnabled) tts.speak(action.text)
                delay((2800f / speed).toLong().coerceAtLeast(700L))
            }
            // v0.4 action kinds (engine-owned): compatible playback here —
            // spotlight/subtitle/delay — without new action classes.
            is ClassroomAction.Zoom -> {
                if (settings.spotlightEnabled && action.bulletIndex >= 0) {
                    playback = playback.copy(spotlightIndex = action.bulletIndex)
                }
                if (action.text.isNotBlank()) subtitleText = action.text
                delay((1800f / speed).toLong().coerceAtLeast(450L))
            }
            is ClassroomAction.Annotate -> {
                if (action.text.isNotBlank()) subtitleText = action.text
                delay((1600f / speed).toLong().coerceAtLeast(400L))
            }
            is ClassroomAction.Poll -> {
                subtitleText = "投票：${action.question}" +
                    if (action.options.isNotEmpty()) {
                        "（${action.options.joinToString(" / ")}）"
                    } else {
                        ""
                    }
                delay((3200f / speed).toLong().coerceAtLeast(800L))
            }
            is ClassroomAction.Timer -> {
                val seconds = action.seconds.coerceIn(1, 120)
                subtitleText = "${action.label}：$seconds 秒"
                delay((seconds * 1000f / speed).toLong().coerceIn(500L, 30_000L))
            }
        }
        actionIndex++
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                Column(
                    Modifier.fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("list", size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "课堂目录",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.weight(1f),
                        )
                        IconAction("close", "关闭目录") {
                            scope.launch { drawerState.close() }
                        }
                    }
                    Text(
                        currentCourse.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    currentCourse.scenes.forEachIndexed { index, s ->
                        val isCurrent = index == playback.sceneIndex && !playback.finished
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isCurrent) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                )
                                .semantics {
                                    contentDescription =
                                        "第 ${index + 1} 个场景：${s.title}（${s.type.label}）" +
                                            if (isCurrent) "，当前场景" else ""
                                    role = Role.Button
                                    selected = isCurrent
                                }
                                .clickable {
                                    jumpTo(index)
                                    scope.launch { drawerState.close() }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                            CognaraIcon(sceneTypeIcon(s.type), size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                Text(
                                    s.type.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isCurrent) {
                                CognaraIcon("play", size = 16.dp, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 36.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconAction("edit", "编辑场景") {
                                jumpTo(index)
                                showEditor = true
                                scope.launch { drawerState.close() }
                            }
                            if (index > 0) {
                                IconAction("up", "上移场景") {
                                    viewModel.moveScene(currentCourse, s.id, -1)
                                }
                            }
                            if (index < currentCourse.scenes.size - 1) {
                                IconAction("down", "下移场景") {
                                    viewModel.moveScene(currentCourse, s.id, 1)
                                }
                            }
                            IconAction("trash", "删除场景") {
                                viewModel.deleteScene(currentCourse, s.id)
                                if (playback.sceneIndex >= currentCourse.scenes.size - 1 &&
                                    playback.sceneIndex > 0
                                ) {
                                    playback = playback.copy(
                                        sceneIndex = playback.sceneIndex - 1,
                                    )
                                }
                            }
                        }
                    }
                    Text("添加场景", style = MaterialTheme.typography.titleMedium)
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
                    Spacer(Modifier.height(12.dp))
                }
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction("back", "返回") {
                    tts.stop()
                    flushStudy(completed = playback.finished)
                    onBack()
                }
                Column(Modifier.weight(1f)) {
                    Text(currentCourse.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(
                        "场景 ${playback.sceneIndex + 1} / ${currentCourse.scenes.size} · ${currentCourse.source}" +
                            if (currentCourse.completed) " · 已完成" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconAction("edit", "编辑当前场景") { if (scene != null) showEditor = true }
                IconAction("list", "目录") { scope.launch { drawerState.open() } }
                IconAction("expand", "沉浸全屏", active = immersive) {
                    immersiveOverride = !immersive
                }
                IconAction("share", "导出 ZIP 课程包") {
                    exportCourseZip(context, scope, viewModel, currentCourse)
                }
            }
            LinearProgressIndicator(
                progress = { Playback.progress(playback, currentCourse.scenes.size) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val landscape = maxWidth > 840.dp ||
                    (maxWidth > maxHeight && maxWidth > 700.dp)
                if (playback.finished) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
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
                } else if (scene != null) {
                    val stage: @Composable (Modifier) -> Unit = { stageModifier ->
                        // Scene transition: quick fade+rise, no stagger and
                        // the incoming stage is clickable immediately.
                        AnimatedContent(
                            targetState = scene.id,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 24 })
                                    .togetherWith(fadeOut(tween(120)))
                            },
                            label = "sceneTransition",
                            modifier = stageModifier,
                        ) { sceneId ->
                        // Render the scene for this animated state so the
                        // outgoing/incoming stages show their own content.
                        val stageScene = currentCourse.scenes
                            .firstOrNull { it.id == sceneId } ?: scene
                        StageCard(
                            course = currentCourse,
                            scene = stageScene,
                            playback = playback,
                            settingsSpotlight = settings.spotlightEnabled,
                            showBoard = showBoard,
                            boardReveal = boardReveal,
                            laserEnabled = settings.laserEnabled && playback.playing,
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
                                viewModel.recordAttempt(currentCourse, stageScene, correct, total)
                            },
                            onToggleMilestone = { milestoneIndex ->
                                val updatedScene = stageScene.copy(
                                    milestones = stageScene.milestones.mapIndexed { mi, m ->
                                        if (mi == milestoneIndex) m.copy(done = !m.done) else m
                                    },
                                )
                                viewModel.updateScene(currentCourse, updatedScene)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        }
                    }
                    val sidePanel: @Composable (Modifier) -> Unit = { panelModifier ->
                        Column(
                            panelModifier.verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            TeacherCard(
                                teacherName = settings.teacherName,
                                narration = scene.narration,
                                playing = playback.playing,
                                onSpeak = { tts.speak(scene.narration) },
                                ttsEnabled = settings.ttsEnabled,
                            )
                            stageZoom?.let { zoom ->
                                ActionZoomCard(
                                    zoom,
                                    scene.bullets.getOrNull(zoom.bulletIndex) ?: zoom.text,
                                )
                            }
                            stageAnnotate?.let { ActionAnnotateCard(it) }
                            stagePoll?.let { ActionPollCard(it) }
                            stageTimer?.let { ActionTimerCard(it) }
                            if (settings.classmatesEnabled) {
                                DiscussionPanel(
                                    discussion = discussion,
                                    fromModel = discussionFromModel,
                                    busy = discussionBusy,
                                    onLoad = { viewModel.loadDiscussion(scene) },
                                    sceneTitle = scene.title,
                                )
                            }
                        }
                    }
                    if (landscape) {
                        Row(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.weight(1.65f).fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                                    .padding(start = 16.dp, top = 14.dp, bottom = 14.dp),
                            ) {
                                stage(Modifier.fillMaxWidth())
                            }
                            sidePanel(Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            stage(Modifier.fillMaxWidth())
                            TeacherCard(
                                teacherName = settings.teacherName,
                                narration = scene.narration,
                                playing = playback.playing,
                                onSpeak = { tts.speak(scene.narration) },
                                ttsEnabled = settings.ttsEnabled,
                            )
                            if (settings.classmatesEnabled) {
                                DiscussionPanel(
                                    discussion = discussion,
                                    fromModel = discussionFromModel,
                                    busy = discussionBusy,
                                    onLoad = { viewModel.loadDiscussion(scene) },
                                    sceneTitle = scene.title,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }

            // Subtitle bar: soft themed bubble, not an inverted strip.
            if (subtitleOn && !playback.finished && subtitleText.isNotBlank()) {
                SubtitleBar(
                    teacherName = settings.teacherName,
                    text = subtitleText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            // Playback controls: grouped transport + folded tool row.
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
                onPrev = { goPrev() },
                onTogglePlay = { togglePlay() },
                onNext = { goNext() },
                onSkip = {
                    tts.stop()
                    if (actionIndex < actions.size) actionIndex++
                },
                onSpeed = {
                    val speeds = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)
                    val next = speeds.firstOrNull { it > speed + 0.01f } ?: speeds.first()
                    speedOverride = next
                    viewModel.updateSettings { it.copy(playbackSpeed = next) }
                },
                onToggleSubtitle = { subtitleOverride = !subtitleOn },
                onToggleBoard = { showBoard = !showBoard },
                onAsk = { openAsk(voice = false) },
                onVoiceAsk = { openAsk(voice = true) },
                modifier = Modifier.navigationBarsPadding(),
            )
        }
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    teacherQuestion?.let { question ->
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = tokens.bubbleOut,
                            ),
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = 18.dp,
                                bottomEnd = 4.dp,
                            ),
                        ) {
                            Text(
                                question,
                                modifier = Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyLarge,
                                color = tokens.onBubbleOut,
                            )
                        }
                    }
                    if (resumeAfterAsk) {
                        Text(
                            "课堂已暂停，老师回答完点「回到课堂」会从刚才的地方继续播放。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (voiceAskHint) {
                        Text(
                            "点右侧麦克风说话，说完会自动向${settings.teacherName}提问。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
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
                                    viewModel.askTeacher(currentCourse, scene, text)
                                }
                            },
                            onError = { viewModel.showMessage(it) },
                        )
                    }
                    if (askBusy && askAnswer.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("${settings.teacherName}正在思考…")
                        }
                    }
                    if (askAnswer.isNotBlank()) {
                        ChatBubble(
                            name = settings.teacherName,
                            text = askAnswer,
                            mine = false,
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
 * Teacher subtitle as a soft themed bubble (same in-bubble language as
 * the discussion panel) instead of an inverted black/white bar.
 */
@Composable
internal fun SubtitleBar(teacherName: String, text: String, modifier: Modifier = Modifier) {
    val tokens = cognaraTokens()
    val shape = RoundedCornerShape(
        topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp,
    )
    Row(
        modifier.fillMaxWidth().clip(shape)
            .background(tokens.bubbleIn.copy(alpha = 0.96f))
            .border(1.dp, tokens.divider, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AvatarBadge(teacherName, 32.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                teacherName,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = tokens.nameAccent,
            )
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.onBubbleIn,
            )
        }
    }
}

/**
 * Flat themed scene header: card surface + slim primary accent bar.
 * Gradients are reserved for the home hero and course covers.
 */
@Composable
internal fun SceneStageHeader(scene: Scene, courseTitle: String, pageLabel: String) {
    val tokens = cognaraTokens()
    Row(
        Modifier.fillMaxWidth().background(tokens.card)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(4.dp).height(44.dp).clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                scene.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "$courseTitle · $pageLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(8.dp))
        SceneTypeTag(scene)
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.divider))
}

/**
 * Playback bar, grouped: transport controls | speed | raise-hand, with
 * subtitle / whiteboard / voice-ask folded into an expandable tool row
 * so the main row breathes. Every target is at least 48dp.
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
) {
    val tokens = cognaraTokens()
    var toolsOpen by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().background(tokens.bottomBar).then(modifier),
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.divider))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction("prev", "上一页") { onPrev() }
            Box(
                Modifier.size(52.dp).clip(CircleShape)
                    .background(tokens.sendButton)
                    .semantics {
                        contentDescription = if (playing) "暂停播放" else "播放"
                        role = Role.Button
                    }
                    .clickable { onTogglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                CognaraIcon(
                    if (playing) "pause" else "play",
                    size = 24.dp,
                    tint = tokens.onSendButton,
                )
            }
            IconAction("next", "下一页") { onNext() }
            IconAction("skip", "跳过当前动作") { onSkip() }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
                    .background(tokens.inputContainer)
                    .border(1.dp, tokens.divider, RoundedCornerShape(24.dp))
                    .semantics {
                        contentDescription = "播放倍速 ${speed}x，点按切换"
                        role = Role.Button
                    }
                    .clickable { onSpeed() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("speed", size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                    Text("${speed}x", style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .semantics {
                        contentDescription = "举手提问（暂停播放，答完恢复）"
                        role = Role.Button
                    }
                    .clickable { onAsk() }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon(
                        "hand",
                        size = 20.dp,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "举手",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            IconAction(
                if (toolsOpen) "down" else "up",
                if (toolsOpen) "收起播放工具" else "更多播放工具",
                active = toolsOpen,
            ) { toolsOpen = !toolsOpen }
        }
        if (toolsOpen) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaybackToolChip(
                    icon = "subtitle",
                    label = if (subtitleOn) "字幕开" else "字幕关",
                    active = subtitleOn,
                    description = "字幕开关",
                ) { onToggleSubtitle() }
                PlaybackToolChip(
                    icon = "board",
                    label = if (showBoard) "白板开" else "白板关",
                    active = showBoard,
                    description = "白板开关",
                ) { onToggleBoard() }
                PlaybackToolChip(
                    icon = "mic",
                    label = "语音提问",
                    active = false,
                    description = "语音提问（暂停播放，答完恢复）",
                ) { onVoiceAsk() }
            }
        }
        Text(
            statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun PlaybackToolChip(
    icon: String,
    label: String,
    active: Boolean,
    description: String,
    onClick: () -> Unit,
) {
    val tokens = cognaraTokens()
    Box(
        Modifier.height(48.dp).clip(RoundedCornerShape(24.dp))
            .background(
                if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    tokens.inputContainer
                },
            )
            .border(1.dp, tokens.divider, RoundedCornerShape(24.dp))
            .semantics {
                contentDescription = description
                role = Role.Button
                selected = active
            }
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon(
                icon,
                size = 20.dp,
                tint = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.width(4.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/** The slide stage: flat themed header + scene content + board overlay. */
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
    onQuizSubmit: (Int, Int) -> Unit,
    onToggleMilestone: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = cognaraTokens().card),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.flatCardBorder(),
    ) {
        Column {
            SceneStageHeader(
                scene = scene,
                courseTitle = course.title,
                pageLabel = "第 ${playback.sceneIndex + 1} 页",
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 280.dp)) {
                Box(Modifier.fillMaxWidth().padding(16.dp)) {
                    when (scene.type) {
                        SceneType.SLIDE -> SlideScene(
                            scene,
                            playback.spotlightIndex,
                            settingsSpotlight,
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
                if (arrows.isNotEmpty()) {
                    val arrowColor = MaterialTheme.colorScheme.error
                    Canvas(Modifier.matchParentSize()) {
                        arrows.forEach { arrow ->
                            val from = Offset(size.width * arrow.x1, size.height * arrow.y1)
                            val to = Offset(size.width * arrow.x2, size.height * arrow.y2)
                            drawLine(arrowColor, from, to, strokeWidth = 7f)
                            val angle = kotlin.math.atan2(to.y - from.y, to.x - from.x)
                            val head = 30f
                            listOf(2.65f, -2.65f).forEach { spread ->
                                drawLine(
                                    arrowColor,
                                    to,
                                    Offset(
                                        to.x + head * kotlin.math.cos(angle + spread),
                                        to.y + head * kotlin.math.sin(angle + spread),
                                    ),
                                    strokeWidth = 7f,
                                )
                            }
                            drawCircle(arrowColor, 9f, from)
                        }
                    }
                }
                if (showBoard) {
                    Box(
                        Modifier.align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(12.dp),
                    ) {
                        Whiteboard(
                            scene = scene,
                            laserEnabled = laserEnabled,
                            revealCount = boardReveal,
                            laserPos = laserPos,
                        )
                    }
                }
            }
            // Action cards sit below the stage so they never cover
            // clickable scene content (quiz options, sim sliders).
            if (quizPrompt != null || discussionTopic != null ||
                table != null || summaryCard != null
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    quizPrompt?.let { prompt ->
                        ActionCard(icon = "quiz", title = "测验提示", text = prompt)
                    }
                    discussionTopic?.let { topic ->
                        ActionCard(icon = "chat", title = "同学讨论", text = topic)
                    }
                    table?.let { tableAction -> ActionTableCard(tableAction) }
                    summaryCard?.let { summary ->
                        ActionCard(icon = "check", title = "本页总结", text = summary)
                    }
                }
            }
        }
    }
}

/** Card rendered for quiz_prompt / discussion_start / summary_card actions. */
@Composable
internal fun ActionCard(icon: String, title: String, text: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            CognaraIcon(
                icon,
                size = 20.dp,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** Table card rendered for the table action; first row is the header. */
@Composable
internal fun ActionTableCard(table: ClassroomAction.Table) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("list", size = 18.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("老师表格", style = MaterialTheme.typography.labelLarge)
            }
            table.rows.forEachIndexed { rowIndex, row ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (rowIndex == 0) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else if (rowIndex % 2 == 0) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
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
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (rowIndex == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (rowIndex == 0) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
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
    var speakingTap by remember(teacherName, narration) { mutableStateOf(false) }
    LaunchedEffect(speakingTap) {
        if (speakingTap) {
            delay(4000)
            speakingTap = false
        }
    }
    val speaking = playing || speakingTap
    val transition = rememberInfiniteTransition(label = "teacherSpeaking")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(1400, easing = LinearEasing),
            RepeatMode.Restart,
        ),
        label = "teacherPulse",
    )
    val breath by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "teacherBreath",
    )
    val tokens = cognaraTokens()
    val teacherShape = RoundedCornerShape(
        topStart = 18.dp, topEnd = 18.dp, bottomStart = 4.dp, bottomEnd = 18.dp,
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.bubbleIn),
        shape = teacherShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.flatCardBorder(teacherShape),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(contentAlignment = Alignment.Center) {
                if (speaking) {
                    Box(
                        Modifier.size(42.dp)
                            .scale(1f + pulse * 0.55f)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.primary
                                    .copy(alpha = 0.28f * (1f - pulse)),
                            ),
                    )
                    Box(
                        Modifier.size(42.dp)
                            .scale(1f + ((pulse + 0.5f) % 1f) * 0.55f)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.primary
                                    .copy(alpha = 0.20f * (1f - ((pulse + 0.5f) % 1f))),
                            ),
                    )
                }
                Box(Modifier.scale(if (speaking) breath else 1f)) {
                    AvatarBadge(teacherName, 42.dp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        teacherName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.nameAccent,
                    )
                    if (speaking) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                "讲解中",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
                Text(
                    narration,
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.onBubbleIn,
                )
            }
            if (ttsEnabled) {
                IconAction("voice", "朗读讲解") {
                    speakingTap = true
                    onSpeak()
                }
            }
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
    Box(
        Modifier.size(48.dp).minimumInteractiveComponentSize().clip(CircleShape)
            .background(
                if (active) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                },
            )
            .semantics {
                contentDescription = description
                role = Role.Button
                selected = active
            }
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        CognaraIcon(
            kind,
            size = 24.dp,
            tint = if (active) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

@Composable
internal fun Whiteboard(
    scene: Scene,
    laserEnabled: Boolean,
    revealCount: Int = -1,
    laserPos: Pair<Float, Float>? = null,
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
    val boardBg = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.secondary
    val primary = MaterialTheme.colorScheme.primary

    val transition = rememberInfiniteTransition(label = "laser")
    val laserPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "laserPhase",
    )

    Card(colors = CardDefaults.cardColors(containerColor = boardBg)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("board", size = 18.dp, tint = primary)
                Spacer(Modifier.width(8.dp))
                Text("老师白板", style = MaterialTheme.typography.labelLarge)
                if (sequencerDriven) {
                    val total = actions.count { ActionEngine.isBoardAction(it) }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${minOf(revealCount, total)} / $total",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().height(170.dp)) {
                val boardWidth = maxWidth
                Canvas(Modifier.fillMaxSize()) {
                    val boardActions = actions.filter { ActionEngine.isBoardAction(it) }
                    val visibleCount = if (sequencerDriven) {
                        revealCount.coerceIn(0, boardActions.size)
                    } else {
                        (boardActions.size * progress).toInt().coerceAtLeast(
                            if (boardActions.isEmpty()) 0 else 1,
                        )
                    }
                    var textY = 44f
                    boardActions.take(visibleCount).forEach { action ->
                        when (action) {
                            is ClassroomAction.BoardText -> {
                                drawContext.canvas.nativeCanvas.drawText(
                                    action.text,
                                    24f,
                                    textY,
                                    android.graphics.Paint().apply {
                                        color = android.graphics.Color.rgb(
                                            (ink.red * 255).toInt(),
                                            (ink.green * 255).toInt(),
                                            (ink.blue * 255).toInt(),
                                        )
                                        textSize = 40f
                                        isFakeBoldText = true
                                        isAntiAlias = true
                                    },
                                )
                                textY += 56f
                            }
                            is ClassroomAction.BoardShape -> {
                                when (action.shape.lowercase()) {
                                    "circle" -> drawCircle(
                                        primary, 52f,
                                        Offset(size.width - 110f, 78f), style = Stroke(5f),
                                    )
                                    "rect" -> drawRoundRect(
                                        primary,
                                        topLeft = Offset(size.width - 190f, 30f),
                                        size = androidx.compose.ui.geometry.Size(150f, 92f),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f),
                                        style = Stroke(5f),
                                    )
                                    else -> {
                                        val path = Path()
                                        path.moveTo(size.width - 210f, 120f)
                                        path.quadraticBezierTo(size.width - 130f, 10f, size.width - 50f, 110f)
                                        drawPath(path, accent, style = Stroke(6f))
                                        drawLine(
                                            accent,
                                            Offset(size.width - 50f, 110f),
                                            Offset(size.width - 84f, 104f), 6f,
                                        )
                                        drawLine(
                                            accent,
                                            Offset(size.width - 50f, 110f),
                                            Offset(size.width - 58f, 76f), 6f,
                                        )
                                    }
                                }
                            }
                            is ClassroomAction.BoardChart -> {
                                val max = action.values.maxOrNull() ?: 1f
                                val slot = 220f / maxOf(action.values.size, 1)
                                action.values.forEachIndexed { i, value ->
                                    val barHeight = value / max * 90f * progress
                                    drawRect(
                                        primary,
                                        topLeft = Offset(24f + i * slot, size.height - 16f - barHeight),
                                        size = androidx.compose.ui.geometry.Size(slot * 0.62f, barHeight),
                                    )
                                }
                            }
                            is ClassroomAction.Table -> {
                                val header = action.rows.firstOrNull()?.joinToString(" | ").orEmpty()
                                if (header.isNotEmpty()) {
                                    drawContext.canvas.nativeCanvas.drawText(
                                        header,
                                        24f,
                                        textY,
                                        android.graphics.Paint().apply {
                                            color = android.graphics.Color.rgb(
                                                (ink.red * 255).toInt(),
                                                (ink.green * 255).toInt(),
                                                (ink.blue * 255).toInt(),
                                            )
                                            textSize = 36f
                                            isFakeBoldText = true
                                            isAntiAlias = true
                                        },
                                    )
                                    textY += 50f
                                }
                            }
                            else -> Unit
                        }
                    }
                    drawLine(
                        accent,
                        Offset(24f, size.height - 12f),
                        Offset(24f + (size.width - 48f) * progress, size.height - 12f),
                        5f,
                    )
                }
                if (laserEnabled) {
                    val xFraction = laserPos?.first ?: (0.15f + 0.7f * laserPhase)
                    val yFraction = laserPos?.second
                        ?: (0.42f + 0.2f * sin(laserPhase * 6.28f))
                    Box(
                        Modifier
                            .offset(
                                x = boardWidth * xFraction.coerceIn(0f, 0.96f),
                                y = 170.dp * yFraction.coerceIn(0f, 0.92f),
                            )
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error),
                    )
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
    val tokens = cognaraTokens()
    var handsOn by remember { mutableStateOf(randomHandsEnabled) }
    var raisedHand by remember(sceneTitle) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(handsOn, sceneTitle) {
        raisedHand = null
        if (!handsOn) return@LaunchedEffect
        while (true) {
            // Low frequency: first event after ~20-40s, then every ~35-70s.
            delay(Random.nextLong(20_000L, 40_000L))
            val mate = Classmates.all.random()
            val line = listOf(
                "老师，我有个问题：这一页最关键的一步是什么？",
                "我想到一个反例，可以说说吗？",
                "这个和生活里的例子好像，我能举一个吗？",
                "老师，这里我没跟上，能再讲一遍吗？",
            ).random()
            raisedHand = mate.name to line
            delay(9_000L)
            raisedHand = null
            delay(Random.nextLong(15_000L, 30_000L))
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = tokens.card),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.flatCardBorder(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon("chat", size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("AI 同学讨论", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onLoad, enabled = !busy) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (discussion.isEmpty()) "开始讨论" else "换一轮")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Classmates.all.forEach { mate ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            AvatarBadge(mate.name, 44.dp)
                            if (raisedHand?.first == mate.name) {
                                Box(
                                    Modifier.size(22.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CognaraIcon(
                                        "hand",
                                        size = 14.dp,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(mate.name, style = MaterialTheme.typography.bodySmall)
                        Text(
                            mate.persona,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            raisedHand?.let { (name, line) ->
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(tokens.chatBackground)
                        .padding(12.dp),
                ) {
                    ChatBubble(name = "$name 举手", text = line, mine = false)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "同学随机举手",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = handsOn, onCheckedChange = { handsOn = it })
            }
            if (discussion.isEmpty()) {
                Text(
                    "小满爱追问、阿澈爱举反例、团团爱联系生活。点「开始讨论」听听他们的想法。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(tokens.chatBackground)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    discussion.forEach { (name, text) ->
                        ChatBubble(name = name, text = text, mine = false)
                    }
                }
                Text(
                    if (fromModel) "由模型实时生成" else "本地脚本讨论（未配置 API Key）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
            ),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraIcon("check", size = 30.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "课堂完成",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(
                    "「${course.title}」共 ${course.scenes.size} 个场景。" +
                        (quizSummary?.let { "本次测验 ${it.first} / ${it.second}。" } ?: "") +
                        if (course.mastery > 0) "当前掌握度 ${course.mastery}%。" else "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (course.studySeconds > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("clock", size = 16.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "本课累计学习 ${formatStudyDuration(course.studySeconds)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                        )
                    }
                }
                if (course.summary.isNotBlank()) {
                    Text(
                        course.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                    )
                }
            }
        }
        Text("课后小结", style = MaterialTheme.typography.titleLarge)
        course.scenes.forEachIndexed { index, scene ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(26.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon(sceneTypeIcon(scene.type), size = 16.dp, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(scene.title, style = MaterialTheme.typography.titleMedium)
                    }
                    val point = scene.bullets.firstOrNull() ?: scene.body.take(60)
                    if (point.isNotBlank()) {
                        Text(
                            point,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onRestart, modifier = Modifier.weight(1f)) { Text("再学一遍") }
            OutlinedButton(
                onClick = {
                    shareText(
                        context,
                        course.title,
                        com.cognara.app.engine.Exporter.toMarkdown(course),
                    )
                },
                modifier = Modifier.weight(1f),
            ) {
                CognaraIcon("share", size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("导出小结")
            }
        }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("回到课程库") }
    }
}

fun shareText(context: android.content.Context, title: String, text: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, title)
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    context.startActivity(android.content.Intent.createChooser(intent, "分享"))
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
