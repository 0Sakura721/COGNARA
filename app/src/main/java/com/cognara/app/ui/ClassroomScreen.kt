package com.cognara.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.Classmates
import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import com.cognara.app.engine.ActionEngine
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.engine.Playback
import com.cognara.app.engine.PlaybackState
import kotlinx.coroutines.delay
import kotlin.math.sin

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

    var currentCourse by remember(course.id) { mutableStateOf(course) }
    var playback by remember(course.id) {
        mutableStateOf(
            PlaybackState(
                sceneIndex = course.progressScene.coerceIn(0, maxOf(course.scenes.size - 1, 0)),
            ),
        )
    }
    var showBoard by remember { mutableStateOf(true) }
    var showCatalog by remember { mutableStateOf(false) }
    var showAsk by remember { mutableStateOf(false) }
    var askText by remember { mutableStateOf("") }
    var quizSummary by remember(course.id) { mutableStateOf<Pair<Int, Int>?>(null) }

    val tts = rememberTeacherTts(settings.ttsRate)
    val scene = currentCourse.scenes.getOrNull(playback.sceneIndex)

    fun persistProgress(index: Int) {
        val updated = currentCourse.copy(progressScene = index)
        currentCourse = updated
        viewModel.saveCourse(updated)
    }

    fun goNext() {
        val next = Playback.next(playback, currentCourse.scenes.size)
        playback = next
        if (!next.finished) persistProgress(next.sceneIndex)
        viewModel.clearDiscussion()
    }

    fun goPrev() {
        playback = Playback.prev(playback)
        persistProgress(playback.sceneIndex)
        viewModel.clearDiscussion()
    }

    // Spotlight walks the bullets while playing.
    LaunchedEffect(playback.playing, playback.sceneIndex, settings.spotlightEnabled) {
        if (!playback.playing || !settings.spotlightEnabled || scene == null) return@LaunchedEffect
        var index = 0
        while (true) {
            playback = playback.copy(spotlightIndex = if (scene.bullets.isEmpty()) -1 else index % scene.bullets.size)
            delay(2600)
            index++
        }
    }

    // Teacher narration on scene entry while playing.
    LaunchedEffect(playback.playing, playback.sceneIndex, settings.ttsEnabled) {
        if (playback.playing && settings.ttsEnabled && scene != null && scene.narration.isNotBlank()) {
            tts.speak(scene.narration)
        }
        if (!playback.playing) tts.stop()
    }

    // Auto-play pacing.
    LaunchedEffect(playback.playing, playback.sceneIndex, settings.autoPlay) {
        if (!playback.playing || !settings.autoPlay || playback.finished) return@LaunchedEffect
        delay(9000)
        goNext()
    }

    Column(Modifier.fillMaxSize()) {
        // Top bar
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAction("back", "返回") { tts.stop(); onBack() }
            Column(Modifier.weight(1f)) {
                Text(currentCourse.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    "场景 ${playback.sceneIndex + 1} / ${currentCourse.scenes.size} · ${currentCourse.source}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconAction("list", "目录") { showCatalog = true }
            IconAction("board", "白板") { showBoard = !showBoard }
            IconAction("share", "导出") { /* handled by share in courses; hint here */ viewModel.showMessage("在「课程」页可导出本课 Markdown / JSON") }
        }
        LinearProgressIndicator(
            progress = { Playback.progress(playback, currentCourse.scenes.size) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (playback.finished) {
                FinishedSummary(
                    course = currentCourse,
                    quizSummary = quizSummary,
                    onRestart = {
                        playback = PlaybackState(playing = true)
                        persistProgress(0)
                    },
                    onBack = onBack,
                )
            } else if (scene != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SceneTypeTag(scene)
                    Spacer(Modifier.width(10.dp))
                    Text(scene.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                }

                if (showBoard && scene.whiteboard.isNotEmpty()) {
                    Whiteboard(scene = scene, laserEnabled = settings.laserEnabled && playback.playing)
                }

                Box {
                    when (scene.type) {
                        SceneType.SLIDE -> SlideScene(scene, playback.spotlightIndex, settings.spotlightEnabled)
                        SceneType.QUIZ -> QuizScene(scene) { correct, total ->
                            quizSummary = correct to total
                            viewModel.recordAttempt(currentCourse, scene, correct, total)
                        }
                        SceneType.SIM -> SimScene(scene)
                        SceneType.PBL -> PblScene(scene) { milestoneIndex ->
                            val newScenes = currentCourse.scenes.mapIndexed { si, s ->
                                if (si != playback.sceneIndex) s
                                else s.copy(
                                    milestones = s.milestones.mapIndexed { mi, m ->
                                        if (mi == milestoneIndex) m.copy(done = !m.done) else m
                                    },
                                )
                            }
                            val updated = currentCourse.copy(scenes = newScenes)
                            currentCourse = updated
                            viewModel.saveCourse(updated)
                        }
                        SceneType.MINDMAP -> MindmapScene(scene)
                        SceneType.CODE -> CodeScene(scene)
                    }
                }

                // Teacher subtitle
                if (scene.narration.isNotBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                CognaraIcon("voice", size = 22.dp, tint = MaterialTheme.colorScheme.onPrimary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    settings.teacherName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    scene.narration,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                            if (settings.ttsEnabled) {
                                IconAction("play", "朗读") { tts.speak(scene.narration) }
                            }
                        }
                    }
                }

                // Classmate discussion
                if (settings.classmatesEnabled) {
                    DiscussionPanel(
                        discussion = discussion,
                        fromModel = discussionFromModel,
                        busy = discussionBusy,
                        onLoad = { viewModel.loadDiscussion(scene) },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // Playback controls
        Row(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconAction("prev", "上一页") { goPrev() }
            Button(
                onClick = {
                    playback = Playback.togglePlay(playback)
                    if (!playback.playing) tts.stop()
                },
            ) {
                CognaraIcon(if (playback.playing) "pause" else "play", size = 20.dp, tint = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text(if (playback.playing) "暂停" else "开始上课")
            }
            OutlinedButton(onClick = { showAsk = true }) {
                CognaraIcon("hand", size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text("举手")
            }
            IconAction("next", "下一页") { goNext() }
        }
    }

    if (showCatalog) {
        AlertDialog(
            onDismissRequest = { showCatalog = false },
            title = { Text("课堂目录") },
            text = {
                Column(
                    Modifier.height(380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    currentCourse.scenes.forEachIndexed { index, s ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (index == playback.sceneIndex) MaterialTheme.colorScheme.primaryContainer
                                    else Color.Transparent,
                                )
                                .clickable {
                                    playback = Playback.jumpTo(playback, index, currentCourse.scenes.size)
                                    persistProgress(index)
                                    viewModel.clearDiscussion()
                                    showCatalog = false
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${index + 1}.", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.title, style = MaterialTheme.typography.bodyLarge)
                                Text(s.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (index == playback.sceneIndex) {
                                CognaraIcon("play", size = 18.dp, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCatalog = false }) { Text("关闭") } },
        )
    }

    if (showAsk && scene != null) {
        AlertDialog(
            onDismissRequest = { showAsk = false },
            title = { Text("举手提问") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = askText,
                        onValueChange = { askText = it },
                        label = { Text("想问${settings.teacherName}什么？") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                    if (askBusy && askAnswer.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("${settings.teacherName}正在思考…")
                        }
                    }
                    if (askAnswer.isNotBlank()) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Text(
                                askAnswer,
                                modifier = Modifier.padding(14.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.askTeacher(currentCourse, scene, askText.trim()) },
                    enabled = askText.isNotBlank() && !askBusy,
                ) { Text("提问") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAsk = false
                    askText = ""
                    viewModel.clearAsk()
                }) { Text("回到课堂") }
            },
        )
    }
}

@Composable
fun IconAction(kind: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        CognaraIcon(kind, size = 24.dp)
    }
}

@Composable
internal fun Whiteboard(scene: Scene, laserEnabled: Boolean) {
    val actions = remember(scene.id) { ActionEngine.actionsFor(scene) }
    var started by remember(scene.id) { mutableStateOf(false) }
    LaunchedEffect(scene.id) { started = true }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 1100, easing = LinearEasing),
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
            }
            Box(Modifier.fillMaxWidth().height(170.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val boardActions = actions.filter { it !is ClassroomAction.Speak && it !is ClassroomAction.Spotlight }
                    val visibleCount = (boardActions.size * progress).toInt().coerceAtLeast(
                        if (boardActions.isEmpty()) 0 else 1,
                    )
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
                                            (ink.red * 255).toInt(), (ink.green * 255).toInt(), (ink.blue * 255).toInt(),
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
                            else -> Unit
                        }
                    }
                    // chalk underline
                    drawLine(
                        accent,
                        Offset(24f, size.height - 12f),
                        Offset(24f + (size.width - 48f) * progress, size.height - 12f),
                        5f,
                    )
                }
                if (laserEnabled) {
                    val xFraction = 0.15f + 0.7f * laserPhase
                    val yOffset = (sin(laserPhase * 6.28f) * 34).dp
                    Box(
                        Modifier
                            .offset(x = (320 * xFraction).dp, y = 70.dp + yOffset)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE53935)),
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
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI 同学讨论", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onLoad, enabled = !busy) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (discussion.isEmpty()) "开始讨论" else "换一轮")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Classmates.all.forEach { mate ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                mate.initial,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(mate.name, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (discussion.isEmpty()) {
                Text(
                    "小满爱追问、阿澈爱举反例、团团爱联系生活。点「开始讨论」听听他们的想法。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                discussion.forEach { (name, text) ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                name.take(1),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name, style = MaterialTheme.typography.labelLarge)
                            Text(text, style = MaterialTheme.typography.bodyLarge)
                        }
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
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                if (course.summary.isNotBlank()) {
                    Text(course.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        Text("课后小结", style = MaterialTheme.typography.titleLarge)
        course.scenes.forEachIndexed { index, scene ->
            Row(verticalAlignment = Alignment.Top) {
                Text("${index + 1}.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(scene.title, style = MaterialTheme.typography.titleMedium)
                    val point = scene.bullets.firstOrNull() ?: scene.body.take(60)
                    if (point.isNotBlank()) {
                        Text(point, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onRestart, modifier = Modifier.weight(1f)) { Text("再学一遍") }
            OutlinedButton(
                onClick = { shareText(context, course.title, com.cognara.app.engine.Exporter.toMarkdown(course)) },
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
