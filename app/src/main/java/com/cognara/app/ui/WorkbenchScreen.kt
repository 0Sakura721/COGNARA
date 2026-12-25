package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.WorkbenchCommands
import com.cognara.app.agent.WorkbenchEditCommand
import com.cognara.app.agent.WorkbenchEditKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One row of the generation / edit plan checklist. */
private data class PlanStep(val label: String, val done: Boolean, val active: Boolean = false)

/**
 * Agent workbench: chat with the planning agent to shape a course outline
 * conversationally before generating, and edit an existing course in
 * multiple turns ("把第 3 页改简单点" / "给第二场景加个例子" /
 * "把最后一页换成测验"). Rewrite-like edits reuse the ViewModel's
 * rewriteScene (model when a key is configured, honest local structural
 * rewrite otherwise); type conversions and insertions are local structural
 * edits saved through updateScene / saveCourse. A plan checklist and a
 * tool-call style step log show progress as it happens.
 */
@Composable
fun WorkbenchPanel(
    viewModel: CognaraViewModel,
    materialProvider: () -> String,
    onUseTopic: (String) -> Unit,
) {
    val messages by viewModel.workbench.collectAsState()
    val busy by viewModel.workbenchBusy.collectAsState()
    val generating by viewModel.generating.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val outline by viewModel.outline.collectAsState()
    val outlineFromModel by viewModel.outlineFromModel.collectAsState()
    val busyText by viewModel.busy.collectAsState()
    val streamPreview by viewModel.streamPreview.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    val scrollState = rememberScrollState()

    var selectedCourseId by remember { mutableStateOf<String?>(null) }
    val editCourse = courses.firstOrNull { it.id == selectedCourseId }
        ?: courses.maxByOrNull { it.updatedAt }
    var editSteps by remember { mutableStateOf<List<PlanStep>>(emptyList()) }
    var toolLog by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingEdit by remember { mutableStateOf<String?>(null) }
    var pendingStarted by remember { mutableStateOf(false) }

    fun log(tool: String, text: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())
        val line = "$time [$tool] $text"
        if (toolLog.lastOrNull() != line) {
            toolLog = (toolLog + line).takeLast(14)
        }
    }

    // Generation observability: log state transitions from the ViewModel.
    LaunchedEffect(outline?.title, outline?.items?.size) {
        outline?.let {
            log(
                "规划",
                "大纲「${it.title}」共 ${it.items.size} 个场景" +
                    if (outlineFromModel) "（模型规划）" else "（本地模板，未使用模型）",
            )
        }
    }
    LaunchedEffect(busyText) {
        busyText?.let { log("生成", it) }
        if (pendingEdit != null && busyText != null) pendingStarted = true
        if (pendingEdit != null && pendingStarted && busyText == null) {
            log("完成", "「$pendingEdit」已完成并保存到课程")
            editSteps = editSteps.map { it.copy(done = true, active = false) }
            pendingEdit = null
            pendingStarted = false
        }
    }
    LaunchedEffect(streamPreview.isNotEmpty()) {
        if (streamPreview.isNotEmpty()) log("生成", "正在接收模型流式内容…")
    }

    fun executeEdit(command: WorkbenchEditCommand) {
        val course = editCourse ?: run {
            viewModel.showMessage("还没有可修改的课程，先生成一节课再来改")
            return
        }
        val index = if (command.sceneIndex >= 0) {
            command.sceneIndex
        } else {
            course.progressScene.coerceIn(0, maxOf(course.scenes.size - 1, 0))
        }
        val scene = course.scenes.getOrNull(index) ?: return
        log("解析", "指令「${command.instruction}」→ ${command.label}")
        log("定位", "课程「${course.title}」第 ${index + 1} 页「${scene.title}」")
        val baseSteps = listOf(
            PlanStep("解析指令：${command.label}", done = true),
            PlanStep("定位第 ${index + 1} 页「${scene.title}」", done = true),
        )
        when (command.kind) {
            WorkbenchEditKind.CONVERT_QUIZ -> {
                viewModel.updateScene(course, WorkbenchCommands.convertToQuiz(scene))
                log("改写", "本地结构化转换：要点生成测验题（接入模型后可再按主题出题）")
                log("保存", "已保存到「${course.title}」")
                editSteps = baseSteps + PlanStep("换成测验并保存", done = true)
                viewModel.showMessage("第 ${index + 1} 页已换成测验")
            }
            WorkbenchEditKind.CONVERT_SIM3D -> {
                viewModel.updateScene(
                    course,
                    WorkbenchCommands.convertToSim3D(scene, command.simKind),
                )
                log("改写", "本地结构化转换：${command.simKind} 3D 仿真模板")
                log("保存", "已保存到「${course.title}」")
                editSteps = baseSteps + PlanStep("换成 3D 仿真并保存", done = true)
                viewModel.showMessage("第 ${index + 1} 页已换成 3D 仿真")
            }
            WorkbenchEditKind.ADD_SCENE_AFTER -> {
                val inserted = WorkbenchCommands.buildInsertedScene(scene, command.instruction)
                val scenes = course.scenes.toMutableList()
                scenes.add(index + 1, inserted)
                viewModel.saveCourse(course.copy(scenes = scenes))
                log("改写", "在第 ${index + 1} 页后插入「${inserted.title}」（本地结构化生成）")
                log("保存", "已保存到「${course.title}」，共 ${scenes.size} 页")
                editSteps = baseSteps + PlanStep("插入新页并保存", done = true)
                viewModel.showMessage("已在第 ${index + 1} 页后新增一页")
            }
            WorkbenchEditKind.DELETE -> {
                viewModel.deleteScene(course, scene.id)
                log("保存", "已删除第 ${index + 1} 页")
                editSteps = baseSteps + PlanStep("删除场景", done = true)
            }
            WorkbenchEditKind.MOVE_UP, WorkbenchEditKind.MOVE_DOWN -> {
                viewModel.moveScene(
                    course,
                    scene.id,
                    if (command.kind == WorkbenchEditKind.MOVE_UP) -1 else 1,
                )
                log("保存", "场景顺序已调整")
                editSteps = baseSteps + PlanStep(command.label, done = true)
            }
            else -> {
                if (generating) {
                    viewModel.showMessage("正在生成中，等这一轮完成再改")
                    return
                }
                log(
                    "改写",
                    if (hasKey) "调用模型重写第 ${index + 1} 页…" else
                        "未配置 API Key，本地结构化改写（不冒充模型）",
                )
                editSteps = baseSteps + listOf(
                    PlanStep(
                        if (hasKey) "模型重写场景" else "本地结构化改写",
                        done = false,
                        active = true,
                    ),
                    PlanStep("保存到课程", done = false),
                )
                pendingEdit = command.label
                pendingStarted = false
                viewModel.rewriteScene(
                    course,
                    scene,
                    WorkbenchCommands.rewriteInstruction(command),
                )
            }
        }
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || busy) return
        val command = editCourse?.let { WorkbenchCommands.parse(clean, it.scenes.size) }
        if (command != null) {
            executeEdit(command)
        } else {
            log("规划", "发送规划需求：${clean.take(40)}")
            viewModel.sendWorkbench(clean, materialProvider())
        }
    }

    LaunchedEffect(messages.size, busy) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AvatarBadge("规划智能体", 36.dp, icon = "spark")
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Agent 工作台", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "聊出大纲再生成；也能多轮改已有课程，如「把第 3 页改简单点」",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (messages.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearWorkbench() }) {
                        Text("清空对话")
                    }
                }
            }

            if (courses.isNotEmpty()) {
                Text(
                    "要修改的课程（点选后用对话改页）",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    courses.sortedByDescending { it.updatedAt }.take(8).forEach { course ->
                        FilterChip(
                            selected = editCourse?.id == course.id,
                            onClick = { selectedCourseId = course.id },
                            label = { Text("${course.title} · ${course.scenes.size} 页", maxLines = 1) },
                        )
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 420.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .verticalScroll(scrollState)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (messages.isEmpty()) {
                    ChatBubble(
                        name = "规划智能体",
                        text = "告诉我想学什么、学到什么程度，我来帮你规划一节互动课堂的大纲。" +
                            "例如：「给初中生讲光合作用，要有实验仿真和测验，控制在 8 个场景」。" +
                            "已有课程也可以直接改：「把第 3 页改简单点」「给第二场景加个例子」「把最后一页换成测验」。",
                        mine = false,
                        icon = "spark",
                    )
                }
                messages.forEach { message ->
                    val mine = message.role.equals("user", ignoreCase = true)
                    ChatBubble(
                        name = if (mine) "我" else "规划智能体",
                        text = message.content,
                        mine = mine,
                        icon = if (mine) "me" else "spark",
                    )
                }
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "规划智能体正在思考…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VoiceInputButton(
                    onText = { input = if (input.isBlank()) it else "$input $it" },
                    onError = { viewModel.showMessage(it) },
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("描述课堂，或说「把第 3 页改简单点」…") },
                    minLines = 1,
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(
                            if (input.isNotBlank() && !busy) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    IconAction("send", "发送") {
                        if (input.isNotBlank() && !busy) {
                            send(input)
                            input = ""
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "把第 2 页改简单点",
                    "给第 3 页加个例子",
                    "把最后一页换成测验",
                ).forEach { suggestion ->
                    OutlinedButton(
                        onClick = { if (!busy) send(suggestion) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(suggestion, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                }
            }

            if (messages.isNotEmpty()) {
                OutlinedButton(
                    onClick = {
                        val lastUser = messages.lastOrNull {
                            it.role.equals("user", ignoreCase = true)
                        }?.content.orEmpty()
                        onUseTopic(lastUser)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CognaraIcon("wand", size = 17.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("用上面的需求去经典模式生成大纲")
                }
            }
            val savedCourse = outline?.let { current ->
                courses.firstOrNull { it.title == current.title }
            }
            val generationSteps = listOf(
                PlanStep(
                    "规划大纲" + (outline?.let { "「${it.title}」${it.items.size} 个场景" } ?: ""),
                    done = outline != null,
                    active = busy,
                ),
                PlanStep(
                    "逐场景生成内容",
                    done = savedCourse != null && !generating,
                    active = generating,
                ),
                PlanStep(
                    "校验并保存课程",
                    done = savedCourse != null && !generating,
                ),
            )
            val planSteps = editSteps.ifEmpty { generationSteps }
            if (editSteps.isNotEmpty() || outline != null || generating || busy) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("list", size = 18.dp, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (editSteps.isNotEmpty()) "改课计划" else "生成计划",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${planSteps.count { it.done }} / ${planSteps.size}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    planSteps.forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (step.active && !step.done) {
                                CircularProgressIndicator(Modifier.size(16.dp))
                            } else {
                                CognaraIcon(
                                    if (step.done) "check" else "clock",
                                    size = 16.dp,
                                    tint = if (step.done) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                step.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (step.done) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    if (toolLog.isNotEmpty()) {
                        Text(
                            "工具日志",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        toolLog.forEach { line ->
                            Text(
                                line,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (generating) {
                GenerationControls(viewModel)
            }
        }
    }
}

/**
 * While a generation is running: cancel it, or steer it with an extra
 * instruction. Shared by the classic flow and the workbench.
 */
@Composable
fun GenerationControls(viewModel: CognaraViewModel) {
    var steerText by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "正在生成，可以追加指令调整方向，或取消重来",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = steerText,
                onValueChange = { steerText = it },
                placeholder = { Text("追加指令，如：多加生活例子") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    if (steerText.isNotBlank()) {
                        viewModel.steerGeneration(steerText.trim())
                        steerText = ""
                    }
                },
                enabled = steerText.isNotBlank(),
            ) { Text("追加") }
        }
        OutlinedButton(
            onClick = { viewModel.cancelGeneration() },
            modifier = Modifier.fillMaxWidth(),
        ) {
            CognaraIcon("stop", size = 16.dp, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text("取消生成", color = MaterialTheme.colorScheme.error)
        }
    }
}
