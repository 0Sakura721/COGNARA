package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.WorkbenchCommands
import com.cognara.app.data.GenStepState
import com.cognara.app.data.GenerationStep
import com.cognara.app.data.WorkbenchContext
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
    val tokens = cognaraTokens()
    val messages by viewModel.workbench.collectAsState()
    val busy by viewModel.workbenchBusy.collectAsState()
    val generating by viewModel.generating.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val outline by viewModel.outline.collectAsState()
    val outlineFromModel by viewModel.outlineFromModel.collectAsState()
    val busyText by viewModel.busy.collectAsState()
    val streamPreview by viewModel.streamPreview.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val vmSteps by viewModel.generationSteps.collectAsState()
    var input by rememberSaveable { mutableStateOf("") }
    // Knowledge docs picked via @mention for the next message.
    var referencedDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scrollState = rememberScrollState()

    var selectedCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    val editCourse = remember(courses, selectedCourseId) {
        courses.firstOrNull { it.id == selectedCourseId }
            ?: courses.maxByOrNull { it.updatedAt }
    }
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
            val referenced = WorkbenchContext.referencedDocs(clean, docs, referencedDocIds)
            val baseMaterial = materialProvider()
            val referencedBlock = WorkbenchContext.referencedMaterial(referenced)
            val material = listOf(baseMaterial, referencedBlock)
                .filter { it.isNotBlank() }.joinToString("\n\n")
            if (referenced.isNotEmpty()) {
                log("引用", "@引用 ${referenced.size} 份知识库资料拼入上下文")
            }
            log("规划", "发送规划需求：${clean.take(40)}")
            viewModel.sendWorkbench(clean, material)
            referencedDocIds = emptySet()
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
                    .background(tokens.chatBackground)
                    .border(1.dp, tokens.divider, RoundedCornerShape(16.dp))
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
                    key(message.id) {
                        val mine = message.role.equals("user", ignoreCase = true)
                        ChatBubble(
                            name = if (mine) "我" else "规划智能体",
                            text = message.content,
                            mine = mine,
                            icon = if (mine) "me" else "spark",
                            timeLabel = formatChatTime(message.at),
                        )
                    }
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

            // Context size estimate + one-click local compression.
            val referencedDocs = remember(input, docs, referencedDocIds) {
                WorkbenchContext.referencedDocs(input, docs, referencedDocIds)
            }
            val contextTokens = remember(messages, input, referencedDocs) {
                WorkbenchContext.estimateTokens(messages) +
                    WorkbenchContext.estimateTokens(input) +
                    referencedDocs.sumOf {
                        WorkbenchContext.estimateTokens(it.content.take(3000))
                    }
            }
            val contextTooLong = WorkbenchContext.needsCompression(contextTokens)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CognaraIcon(
                    if (contextTooLong) "clock" else "list",
                    size = 16.dp,
                    tint = if (contextTooLong) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(
                    "对话上下文约 $contextTokens token（估算）" +
                        if (contextTooLong) {
                            "，已超过 ${WorkbenchContext.COMPRESSION_THRESHOLD_TOKENS}，建议压缩"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (contextTooLong) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
                if (contextTooLong ||
                    messages.size > WorkbenchContext.KEEP_RECENT_MESSAGES + 1
                ) {
                    TextButton(
                        onClick = { viewModel.compressWorkbenchContext() },
                        enabled = !busy,
                    ) { Text("一键摘要压缩") }
                }
            }
            if (referencedDocs.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "已引用：",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    referencedDocs.forEach { doc ->
                        FilterChip(
                            selected = true,
                            onClick = {
                                referencedDocIds = referencedDocIds - doc.id
                                // Also drop the @《标题》 mention, or the
                                // title match would re-reference the doc.
                                input = input.replace("@《${doc.title}》", "")
                                    .replace(Regex(" {2,}"), " ")
                            },
                            label = { Text("@${doc.title} ✕", maxLines = 1) },
                        )
                    }
                }
            }
            val mentionQuery = remember(input) { WorkbenchContext.mentionQuery(input) }
            if (mentionQuery != null) {
                val candidates = remember(docs, mentionQuery) { docs.filter { doc ->
                    mentionQuery.isBlank() ||
                        doc.title.contains(mentionQuery, ignoreCase = true) ||
                        doc.folder.contains(mentionQuery, ignoreCase = true)
                }.take(6) }
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "引用知识库资料（当前档案）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (candidates.isEmpty()) {
                        Text(
                            if (docs.isEmpty()) {
                                "当前档案的知识库还没有资料，先到「复习 → 知识库」导入"
                            } else {
                                "没有匹配「$mentionQuery」的资料"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    candidates.forEach { doc ->
                        key(doc.id) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .semantics {
                                        contentDescription = "引用资料 ${doc.title}"
                                        role = Role.Button
                                    }
                                    .clickable {
                                        input = WorkbenchContext.insertMention(input, doc.title)
                                        referencedDocIds = referencedDocIds + doc.id
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CognaraIcon(
                                    "file", size = 18.dp,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        doc.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                    )
                                    Text(
                                        listOf(doc.folder, doc.source)
                                            .filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                CognaraIcon(
                                    "at", size = 16.dp,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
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
                    placeholder = { Text("描述课堂；输入 @ 引用知识库资料…") },
                    minLines = 1,
                    maxLines = 4,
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
                        disabledPlaceholderColor = tokens.inputPlaceholder,
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = tokens.divider,
                        disabledBorderColor = tokens.divider,
                        cursorColor = tokens.sendButton,
                    ),
                    modifier = Modifier.weight(1f),
                )
                val sendEnabled = input.isNotBlank() && !busy
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(
                            if (sendEnabled) {
                                tokens.sendButton
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        )
                        .semantics {
                            contentDescription = "发送"
                            role = Role.Button
                        }
                        .clickable {
                            if (sendEnabled) {
                                send(input)
                                input = ""
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon(
                        "send",
                        size = 24.dp,
                        tint = if (sendEnabled) {
                            tokens.onSendButton
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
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
            if (editSteps.isEmpty() && vmSteps.isNotEmpty()) {
                GenerationChecklistCard(vmSteps)
                if (toolLog.isNotEmpty()) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            "工具日志",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        toolLog.forEach { line ->
                            key(line) {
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
            }
            GenerationFailureCard(viewModel)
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
            if (editSteps.isNotEmpty() ||
                (vmSteps.isEmpty() && (outline != null || generating || busy))
            ) {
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

/**
 * 规划 → 大纲 → 逐场景生成 → 完成 checklist with live step states.
 * Shared by the workbench and the classic create flow.
 */
@Composable
fun GenerationChecklistCard(
    steps: List<GenerationStep>,
    title: String = "生成进度",
) {
    if (steps.isEmpty()) return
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
                title,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${steps.count { it.state == GenStepState.DONE }} / ${steps.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        steps.forEach { step ->
            key(step.label) {
                val stateLabel = when (step.state) {
                    GenStepState.DONE -> "已完成"
                    GenStepState.ACTIVE -> "进行中"
                    GenStepState.FAILED -> "失败"
                    GenStepState.PENDING -> "等待中"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = "步骤 ${step.label}：$stateLabel"
                    },
                ) {
                    when (step.state) {
                        GenStepState.ACTIVE -> CircularProgressIndicator(Modifier.size(16.dp))
                        GenStepState.DONE -> CognaraIcon(
                            "check", size = 16.dp, tint = MaterialTheme.colorScheme.primary,
                        )
                        GenStepState.FAILED -> CognaraIcon(
                            "close", size = 16.dp, tint = MaterialTheme.colorScheme.error,
                        )
                        GenStepState.PENDING -> CognaraIcon(
                            "clock", size = 16.dp,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        step.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (step.state) {
                            GenStepState.FAILED -> MaterialTheme.colorScheme.error
                            GenStepState.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stateLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Shown after a model generation failed twice (initial + automatic
 * retry) and fell back locally: retry as-is, or with a different model
 * for that one attempt (saved settings stay untouched).
 */
@Composable
fun GenerationFailureCard(viewModel: CognaraViewModel) {
    val failure by viewModel.generationFailure.collectAsState()
    val generating by viewModel.generating.collectAsState()
    val workbenchBusy by viewModel.workbenchBusy.collectAsState()
    var alternateModel by remember(failure) { mutableStateOf("") }
    val current = failure ?: return
    val busyNow = generating || workbenchBusy
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("close", size = 18.dp, tint = MaterialTheme.colorScheme.error)
            Spacer(Modifier.width(8.dp))
            Text(
                "${current.label}失败（已自动重试一次）",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { viewModel.dismissGenerationFailure() }) {
                Text("忽略")
            }
        }
        Text(
            "模型「${current.modelUsed}」返回：${current.message}。当前结果是本地模板兜底，未冒充模型生成。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
        )
        OutlinedTextField(
            value = alternateModel,
            onValueChange = { alternateModel = it },
            label = { Text("换个模型重试（仅本次，不改设置）") },
            placeholder = { Text("填模型名，如 deepseek-chat") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { viewModel.retryGeneration(null) },
                enabled = !busyNow,
                modifier = Modifier.weight(1f),
            ) {
                CognaraIcon("refresh", size = 16.dp)
                Spacer(Modifier.width(6.dp))
                Text("用原模型重试")
            }
            Button(
                onClick = { viewModel.retryGeneration(alternateModel.trim()) },
                enabled = !busyNow && alternateModel.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text("换模型重试") }
        }
    }
}
