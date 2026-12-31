package com.cognara.app.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cognara.app.agent.WorkbenchCommands
import com.cognara.app.agent.WorkbenchEditCommand
import com.cognara.app.agent.WorkbenchEditKind
import com.cognara.app.data.Course
import com.cognara.app.data.GenStepState
import com.cognara.app.data.GenerationStep
import com.cognara.app.data.WorkbenchContext
import com.cognara.app.data.WorkbenchMessage
import com.cognara.app.net.ReasoningEffort
import java.text.SimpleDateFormat
import kotlinx.coroutines.delay
import java.util.Date
import java.util.Locale

/** One row of the generation / edit plan checklist. */
private data class PlanStep(val label: String, val done: Boolean, val active: Boolean = false)

/**
 * Agent 工作台（编辑器式对话）：
 * 与规划智能体聊出大纲，也能多轮改已有课程。整页不再套卡片：
 * 上方是对话流，底部固定一个宽输入台（语音 / 思考强度 / 发送），
 * 操作记录与计划复选框按需展开，给内容留出呼吸空间。
 */
@Composable
fun WorkbenchPanel(
    viewModel: CognaraViewModel,
    materialProvider: () -> String,
    onUseTopic: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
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
    val settings by viewModel.settings.collectAsState()

    var input by rememberSaveable { mutableStateOf("") }
    var referencedDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    var editSteps by remember { mutableStateOf<List<PlanStep>>(emptyList()) }
    var toolLog by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingEdit by remember { mutableStateOf<String?>(null) }
    var pendingStarted by remember { mutableStateOf(false) }
    var showLog by rememberSaveable { mutableStateOf(false) }
    var showReasoning by rememberSaveable { mutableStateOf(false) }

    val editCourse = remember(courses, selectedCourseId) {
        courses.firstOrNull { it.id == selectedCourseId }
            ?: courses.maxByOrNull { it.updatedAt }
    }
    val listState = rememberLazyListState()

    fun log(tool: String, text: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())
        val line = "$time [$tool] $text"
        if (toolLog.lastOrNull() != line) {
            toolLog = (toolLog + line).takeLast(14)
        }
    }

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
        // While a generation is running the VM would drop the message;
        // refuse here too so the typed text is never cleared into the
        // void (callers clear the input right after send()).
        if (clean.isEmpty() || busy || generating) return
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

    // 新消息进来时滚到末尾；不等动画完成，也不阻塞任何点击。
    LaunchedEffect(messages.size, busy, editSteps.size, vmSteps.size, toolLog.size) {
        // 等新条目完成一次布局再滚到底，否则拿到的是上一帧的条目总数。
        withFrameNanos { }
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }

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
    val mentionQuery = remember(input) { WorkbenchContext.mentionQuery(input) }
    val effort = ReasoningEffort.byId(settings.reasoningEffort)
    val activeModel = settings.outlineModel.ifBlank { settings.model }

    Column(modifier = modifier.fillMaxSize()) {
        // —— 简短状态条，不再用大标题占满上半屏 ——
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AtelierSpace.gutter),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "Agent 工作台",
                    style = AtelierTheme.text.titleMedium,
                    color = t.ink,
                )
                Text(
                    if (hasKey) {
                        "$activeModel · 思考 ${effort.label} · 可直接说「把第 3 页改简单点」"
                    } else {
                        "本地脚本规划 · 填入 API Key 后由模型实时共创"
                    },
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                    maxLines = 2,
                )
            }
            if (messages.isNotEmpty()) {
                AtelierSecondaryButton(
                    text = "清空",
                    icon = "trash",
                    onClick = { viewModel.clearWorkbench() },
                    shape = AtelierButtonShape.Plain,
                    compact = true,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = AtelierSpace.gutter,
                end = AtelierSpace.gutter,
                top = 20.dp,
                bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            if (courses.isNotEmpty()) {
                item(key = "course-picker") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "要改的课程",
                            style = AtelierTheme.text.labelMedium,
                            color = t.softInk,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            courses.sortedByDescending { it.updatedAt }.take(8).forEach { course ->
                                key(course.id) {
                                    AtelierSecondaryButton(
                                        text = "${course.title} · ${course.scenes.size} 页",
                                        onClick = { selectedCourseId = course.id },
                                        active = editCourse?.id == course.id,
                                        compact = true,
                                        shape = AtelierButtonShape.Pill,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (messages.isEmpty()) {
                item(key = "welcome") {
                    WorkbenchWelcome(onPick = { if (!busy && !generating) send(it) })
                }
            }

            items(messages, key = { it.id }) { message ->
                val mine = message.role.equals("user", ignoreCase = true)
                WorkbenchMessageItem(message = message, mine = mine)
            }

            if (busy) {
                item(key = "thinking") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AgentMark(size = 28.dp)
                        CircularProgressIndicator(
                            Modifier.size(14.dp),
                            color = t.accent,
                            strokeWidth = 2.dp,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                if (effort == ReasoningEffort.AUTO) {
                                    "规划智能体正在思考：先定核心问题，再排认知梯度…"
                                } else {
                                    "规划智能体正在思考（${effort.label}）：先定核心问题，再排认知梯度…"
                                },
                                style = AtelierTheme.text.bodyMedium,
                                color = t.softInk,
                            )
                            val fragment = writingFragment(streamPreview)
                            if (fragment.isNotBlank()) {
                                Text(
                                    "正在写：「$fragment」",
                                    style = AtelierTheme.text.bodySmall,
                                    color = t.accent,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }

            if (editSteps.isNotEmpty() || vmSteps.isNotEmpty()) {
                item(key = "plan") {
                    WorkbenchPlan(editSteps = editSteps, vmSteps = vmSteps)
                }
            }

            if (toolLog.isNotEmpty()) {
                item(key = "log") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics {
                                    contentDescription =
                                        if (showLog) "收起工作记录" else "展开工作记录"
                                    role = Role.Button
                                    selected = showLog
                                }
                                .clickable { showLog = !showLog },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CognaraIcon("list", size = 15.dp, tint = t.softInk)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (showLog) "收起工作记录" else "工作记录（${toolLog.size}）",
                                style = AtelierTheme.text.labelMedium,
                                color = t.softInk,
                                modifier = Modifier.weight(1f),
                            )
                            CognaraIcon(if (showLog) "up" else "down", size = 15.dp, tint = t.softInk)
                        }
                        if (showLog) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(t.card)
                                    .border(1.dp, t.hairline, RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                toolLog.forEach { line ->
                                    Text(
                                        line,
                                        style = AtelierTheme.text.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 19.sp,
                                        ),
                                        color = t.softInk,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (messages.isNotEmpty()) {
                val lastUser = messages.lastOrNull {
                    it.role.equals("user", ignoreCase = true)
                }?.content.orEmpty()
                item(key = "use-topic") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50))
                            .background(t.card)
                            .border(1.dp, t.hairline, RoundedCornerShape(50))
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription = "用上面的需求去经典模式生成大纲"
                                role = Role.Button
                            }
                            .clickable(enabled = !busy && !generating) {
                                onUseTopic(lastUser)
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CognaraIcon("wand", size = 17.dp, tint = t.accent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "用上面的需求去经典模式生成大纲",
                            style = AtelierTheme.text.labelLarge,
                            color = t.ink,
                        )
                    }
                }
            }
        }

        // —— 对话历史超过阈值时的提示条 ——
        if (contextTooLong) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AtelierSpace.gutter)
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CognaraIcon("clock", size = 15.dp, tint = t.warm)
                Text(
                    "上下文约 $contextTokens token，偏长了，建议压缩",
                    style = AtelierTheme.text.bodySmall,
                    color = t.warm,
                    modifier = Modifier.weight(1f),
                )
                AtelierSecondaryButton(
                    text = "摘要压缩",
                    icon = "compress",
                    onClick = { viewModel.compressWorkbenchContext() },
                    enabled = !busy && !generating,
                    compact = true,
                    shape = AtelierButtonShape.Pill,
                )
            }
        }

        // —— 底部固定输入台 ——
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AtelierSpace.gutter),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 已引用资料 / 正在 @ 选资料
            if (referencedDocs.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    referencedDocs.forEach { doc ->
                        val shape = RoundedCornerShape(50)
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(shape)
                                .background(t.accentSoft)
                                .semantics {
                                    contentDescription =
                                        "已引用资料：${doc.title}，点按取消引用"
                                    role = Role.Button
                                    selected = true
                                }
                                .clickable {
                                    referencedDocIds = referencedDocIds - doc.id
                                    input = input.replace("@《${doc.title}》", "")
                                        .replace(Regex(" {2,}"), " ")
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CognaraIcon("file", size = 13.dp, tint = t.onAccentSoft)
                            Spacer(Modifier.width(5.dp))
                            Text(
                                doc.title,
                                style = AtelierTheme.text.labelMedium,
                                color = t.onAccentSoft,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(6.dp))
                            CognaraIcon("close", size = 12.dp, tint = t.onAccentSoft)
                        }
                    }
                }
            }
            if (mentionQuery != null) {
                MentionPicker(
                    query = mentionQuery,
                    docs = docs,
                    onPick = { doc ->
                        input = WorkbenchContext.insertMention(input, doc.title)
                        referencedDocIds = referencedDocIds + doc.id
                    },
                )
            }

            // 输入台上方的小工具行：上下文估算 + 思考强度
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CognaraIcon(
                    "list",
                    size = 14.dp,
                    tint = if (contextTooLong) t.warm else t.softInk,
                )
                Text(
                    "上下文约 $contextTokens token",
                    style = AtelierTheme.text.bodySmall,
                    color = if (contextTooLong) t.warm else t.softInk,
                    modifier = Modifier.weight(1f),
                )
                if (messages.size > WorkbenchContext.KEEP_RECENT_MESSAGES + 1) {
                    Text(
                        "压缩",
                        style = AtelierTheme.text.labelMedium,
                        color = t.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .heightIn(min = 48.dp)
                            .semantics {
                                contentDescription = "压缩上下文"
                                role = Role.Button
                            }
                            .clickable(enabled = !busy && !generating) {
                                viewModel.compressWorkbenchContext()
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                ReasoningPill(settings = settings, onClick = { showReasoning = true })
            }

            // 宽输入台：整行输入，不再被拆成窄窄一条
            val composerShape = RoundedCornerShape(22.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(composerShape)
                    .background(t.card)
                    .border(1.dp, t.hairline, composerShape)
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    if (input.isEmpty()) {
                        Text(
                            "想学什么、想怎么改？\n输入 @ 可引用知识库资料…",
                            style = AtelierTheme.text.bodyLarge.copy(color = t.softInk),
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = "工作台对话输入"
                        },
                        textStyle = AtelierTheme.text.bodyLarge.copy(color = t.ink),
                        cursorBrush = SolidColor(t.accent),
                        maxLines = 6,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VoiceInputButton(
                        onText = { input = if (input.isBlank()) it else "$input $it" },
                        onError = { viewModel.showMessage(it) },
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        when {
                            busy -> "这一轮结束前不能发送"
                            generating -> "正在生成中，等这一轮完成再发送（输入不会丢）"
                            else -> "换行自由，想好再发"
                        },
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                        modifier = Modifier.weight(1f),
                    )
                    val sendEnabled = input.isNotBlank() && !busy && !generating
                    AtelierIconButton(
                        icon = "send",
                        label = "发送",
                        onClick = {
                            if (sendEnabled) {
                                send(input)
                                input = ""
                            }
                        },
                        enabled = sendEnabled,
                        containerColor = if (sendEnabled) t.accent else t.paper,
                        contentColor = if (sendEnabled) t.onAccent else t.softInk,
                    )
                }
            }

            // 快捷指令：三条短句各占一列，字号与留白足够，不折行不截断。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    "第2页改简单点" to "把第 2 页改简单点",
                    "第3页加个例子" to "给第 3 页加个例子",
                    "末页换成测验" to "把最后一页换成测验",
                ).forEach { (label, suggestion) ->
                    AtelierSecondaryButton(
                        text = label,
                        onClick = { if (!busy && !generating) send(suggestion) },
                        enabled = !busy && !generating,
                        compact = true,
                        shape = AtelierButtonShape.Pill,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (generating) {
            Box(Modifier.padding(horizontal = AtelierSpace.gutter)) {
                GenerationControls(viewModel)
            }
            Spacer(Modifier.height(10.dp))
        }
        GenerationFailureCard(viewModel)
        Spacer(Modifier.height(10.dp))
    }

    if (showReasoning) {
        ReasoningEffortDialog(
            settings = settings,
            onPick = { id ->
                viewModel.updateSettings { it.copy(reasoningEffort = id) }
                viewModel.showMessage("思考强度已切到「${ReasoningEffort.byId(id).label}」，下一轮生效")
            },
            onDismiss = { showReasoning = false },
        )
    }
}

/** 智能体头像：墨蓝底 + 四芒星，矢量绘制。 */
@Composable
private fun AgentMark(size: androidx.compose.ui.unit.Dp) {
    val t = cognaraTokens()
    Box(
        Modifier.size(size).clip(CircleShape).background(t.accent),
        contentAlignment = Alignment.Center,
    ) {
        CognaraIcon("spark", size = size * 0.56f, tint = t.onAccent)
    }
}

@Composable
private fun WorkbenchWelcome(onPick: (String) -> Unit) {
    val t = cognaraTokens()
    val examples = listOf(
        "给初中生讲光合作用，要有实验仿真和测验，控制在 8 个场景",
        "给高中生讲导数与单调性：从生活例子引入，配一个滑块仿真",
        "把《陋室铭》讲成一节互动课，加入配对游戏和讨论",
        "零基础学 Python 递归，要有能直接运行的代码演示",
    )
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AgentMark(size = 30.dp)
            Spacer(Modifier.width(10.dp))
            Text("规划智能体", style = AtelierTheme.text.titleSmall, color = t.accent)
        }
        Text(
            "想学什么，\n从一句话开始。",
            style = AtelierTheme.text.displaySmall,
            color = t.ink,
        )
        Text(
            "我会先和你把大纲聊清楚，再交给课堂工坊生成逐页内容。" +
                "已有课程也能直接说改哪一页——改完就自动保存。",
            style = AtelierTheme.text.bodyMedium,
            color = t.softInk,
        )
        Column(Modifier.fillMaxWidth()) {
            Text(
                "试着这样说",
                style = AtelierTheme.text.labelMedium,
                color = t.softInk,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            examples.forEach { example ->
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(example) }
                            .padding(vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            example,
                            style = AtelierTheme.text.bodyLarge,
                            color = t.ink,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        CognaraIcon("arrow_up_right", size = 18.dp, tint = t.accent)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
                }
            }
        }
    }
}

@Composable
private fun WorkbenchMessageItem(message: WorkbenchMessage, mine: Boolean) {
    val t = cognaraTokens()
    val time = remember(message.at) {
        SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(message.at))
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxBubbleWidth = maxWidth * 0.86f
        if (mine) {
            Column(
                modifier = Modifier.align(Alignment.CenterEnd).widthIn(max = maxBubbleWidth),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(
                            RoundedCornerShape(
                                topStart = 20.dp, topEnd = 20.dp,
                                bottomStart = 20.dp, bottomEnd = 6.dp,
                            ),
                        )
                        .background(t.accent)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        message.content,
                        style = AtelierTheme.text.bodyLarge,
                        color = t.onAccent,
                    )
                }
                Text(time, style = AtelierTheme.text.labelSmall, color = t.softInk)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                AgentMark(size = 28.dp)
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "规划智能体",
                            style = AtelierTheme.text.labelLarge,
                            color = t.accent,
                            modifier = Modifier.weight(1f),
                        )
                        Text(time, style = AtelierTheme.text.labelSmall, color = t.softInk)
                    }
                    Text(
                        message.content,
                        style = AtelierTheme.text.bodyLarge,
                        color = t.ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkbenchPlan(editSteps: List<PlanStep>, vmSteps: List<GenerationStep>) {
    val t = cognaraTokens()
    val steps: List<PlanStep> = if (editSteps.isNotEmpty()) {
        editSteps
    } else {
        vmSteps.map { step ->
            PlanStep(
                label = step.label,
                done = step.state == GenStepState.DONE,
                active = step.state == GenStepState.ACTIVE,
            )
        }
    }
    val failed = editSteps.isEmpty() && vmSteps.any { it.state == GenStepState.FAILED }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(t.card)
            .border(1.dp, t.hairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (editSteps.isNotEmpty()) "改课计划" else "生成计划",
                style = AtelierTheme.text.labelLarge,
                color = t.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${steps.count { it.done }} / ${steps.size}",
                style = AtelierTheme.text.labelMedium,
                color = t.softInk,
            )
        }
        steps.forEach { step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    step.active && !step.done -> CircularProgressIndicator(
                        Modifier.size(14.dp), color = t.accent, strokeWidth = 2.dp,
                    )
                    failed && !step.done -> CognaraIcon("close", size = 15.dp, tint = t.warm)
                    step.done -> CognaraIcon("check", size = 15.dp, tint = t.accent)
                    else -> CognaraIcon("clock", size = 15.dp, tint = t.softInk)
                }
                Spacer(Modifier.width(9.dp))
                Text(
                    step.label,
                    style = AtelierTheme.text.bodyMedium,
                    color = if (step.done || step.active) t.ink else t.softInk,
                )
            }
        }
    }
}

@Composable
private fun MentionPicker(
    query: String,
    docs: List<com.cognara.app.data.KnowledgeDoc>,
    onPick: (com.cognara.app.data.KnowledgeDoc) -> Unit,
) {
    val t = cognaraTokens()
    val candidates = remember(docs, query) {
        docs.filter { doc ->
            query.isBlank() ||
                doc.title.contains(query, ignoreCase = true) ||
                doc.folder.contains(query, ignoreCase = true)
        }.take(6)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(t.card)
            .border(1.dp, t.hairline, RoundedCornerShape(16.dp))
            .padding(vertical = 6.dp),
    ) {
        Text(
            "引用知识库资料",
            style = AtelierTheme.text.labelMedium,
            color = t.softInk,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
        if (candidates.isEmpty()) {
            Text(
                if (docs.isEmpty()) {
                    "当前档案还没有资料，可到「资料」页导入"
                } else {
                    "没有匹配「$query」的资料"
                },
                style = AtelierTheme.text.bodySmall,
                color = t.softInk,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        candidates.forEach { doc ->
            key(doc.id) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(doc) }
                        .semantics {
                            contentDescription = "引用资料 ${doc.title}"
                            role = Role.Button
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CognaraIcon("file", size = 17.dp, tint = t.accent)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            doc.title,
                            style = AtelierTheme.text.titleSmall,
                            color = t.ink,
                            maxLines = 1,
                        )
                        Text(
                            listOf(doc.folder, doc.source)
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            style = AtelierTheme.text.bodySmall,
                            color = t.softInk,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 从流式 JSON 预览里捞一句人话（讲解稿或标题片段），
 * 让等待时看到的是「正在写什么」，而不是一串原始 JSON。
 */
private fun writingFragment(preview: String): String {
    if (preview.isBlank()) return ""
    val narration = Regex("\"narration\"\\s*:\\s*\"([^\"]{4,80})")
        .findAll(preview).lastOrNull()?.groupValues?.get(1)
    if (!narration.isNullOrBlank()) return narration.take(42)
    val title = Regex("\"title\"\\s*:\\s*\"([^\"]{2,40})")
        .findAll(preview).lastOrNull()?.groupValues?.get(1)
    return title?.take(42).orEmpty()
}

/** 已用时格式化：45秒 / 1分20秒。 */
private fun formatElapsed(seconds: Long): String =
    if (seconds < 60) "${seconds}秒" else "${seconds / 60}分${seconds % 60}秒"

/**
 * While a generation is running: progress narrative (stage, which scene
 * is being written, elapsed and rough remaining time), cancel, or record
 * an extra instruction for the NEXT generation (it does not change the
 * round already running). Shared by the classic flow and the workbench.
 */
@Composable
fun GenerationControls(viewModel: CognaraViewModel) {
    val t = cognaraTokens()
    var steerText by remember { mutableStateOf("") }
    val busyText by viewModel.busy.collectAsState()
    val streamPreview by viewModel.streamPreview.collectAsState()
    val outline by viewModel.outline.collectAsState()

    // 已用时：每秒刷新一次，只驱动文案，不阻塞任何点击。
    var elapsedSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        val startedAt = System.currentTimeMillis()
        while (true) {
            elapsedSeconds = (System.currentTimeMillis() - startedAt) / 1000
            delay(1000)
        }
    }

    val items = outline?.items.orEmpty()
    val isCourse = busyText?.contains("课堂") == true || busyText?.contains("场景") == true
    // 流式预览只保留尾部，靠大纲标题在预览中出现的位置估算写到第几页。
    val writingIndex = if (isCourse && streamPreview.isNotBlank()) {
        items.indices.lastOrNull { i ->
            items[i].title.length >= 2 && streamPreview.contains(items[i].title.take(6))
        } ?: -1
    } else {
        -1
    }
    val stageLine = when {
        busyText?.contains("重试") == true ->
            "刚才那一轮没成功，正在自动重试一次——大纲和你的设置都还在，不用重新填。"
        busyText?.contains("大纲") == true ->
            "正在规划大纲：先定核心问题，再排认知梯度与场景配比。"
        busyText?.contains("改写") == true ->
            "正在改写这一页：落实你的指令，同时守住讲解质量。"
        isCourse && writingIndex >= 0 ->
            "正在写第 ${writingIndex + 1} / ${items.size} 个场景「${items[writingIndex].title}」，" +
                "前面的场景已经写好。"
        isCourse ->
            "正在逐场景生成课堂：讲解稿、要点、互动动作一页页写。"
        else -> busyText ?: "正在生成…"
    }
    val microcopy = listOf(
        "讲解稿会带例子和类比，不是把要点读一遍。",
        "题目干扰项按真实误解来出，解析会讲清错因。",
        "仿真参数会落在能观察到变化的范围里。",
        "每一页都有串场词，整节课像一条线。",
        "生成后会自动校验：动作序号、答案位置、仿真可用性。",
    )
    val tip = microcopy[((elapsedSeconds / 9) % microcopy.size).toInt()]
    val estimatedTotal = when {
        busyText?.contains("大纲") == true -> 35L
        isCourse -> 20L + items.size.coerceAtLeast(8) * 14L
        else -> 30L
    }
    val remaining = estimatedTotal - elapsedSeconds
    val fragment = writingFragment(streamPreview)

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(t.card)
            .border(1.dp, t.hairline, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(15.dp), color = t.accent, strokeWidth = 2.dp)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stageLine, style = AtelierTheme.text.bodyMedium, color = t.ink)
                Text(
                    "已用时 ${formatElapsed(elapsedSeconds)} · " +
                        if (remaining > 5) {
                            "预计还需约 ${formatElapsed(remaining)}（估算）"
                        } else {
                            "比预计久一点，模型还在写，请稍等"
                        },
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                )
            }
        }
        if (fragment.isNotBlank()) {
            Text(
                "正在写：「$fragment」",
                style = AtelierTheme.text.bodySmall,
                color = t.accent,
                maxLines = 2,
            )
        }
        if (isCourse && items.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEachIndexed { index, item ->
                    val done = writingIndex >= 0 && index < writingIndex
                    val current = index == writingIndex
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (current) t.accentSoft else t.paper)
                            .border(1.dp, t.hairline, RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (done) {
                            CognaraIcon("check", size = 12.dp, tint = t.accent)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            "${index + 1} ${item.title.take(10)}",
                            style = AtelierTheme.text.labelSmall,
                            color = if (done || current) t.ink else t.softInk,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Text(tip, style = AtelierTheme.text.bodySmall, color = t.softInk)
        Text(
            "追加的指令不会改变这一轮，会在下一次生成时带上；也可以取消重来。",
            style = AtelierTheme.text.bodySmall,
            color = t.softInk,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AtelierTextField(
                value = steerText,
                onValueChange = { steerText = it },
                placeholder = "给下一次生成的指令，如：多加生活例子",
                modifier = Modifier.weight(1f),
            )
            AtelierSecondaryButton(
                text = "记录指令",
                onClick = {
                    if (steerText.isNotBlank()) {
                        viewModel.steerGeneration(steerText.trim())
                        steerText = ""
                    }
                },
                enabled = steerText.isNotBlank(),
            )
        }
        AtelierSecondaryButton(
            text = "取消生成",
            icon = "stop",
            onClick = { viewModel.cancelGeneration() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 规划 → 大纲 → 逐场景生成 → 完成 checklist with live step states.
 * Shared by the classic create flow.
 */
@Composable
fun GenerationChecklistCard(
    steps: List<GenerationStep>,
    title: String = "生成进度",
) {
    val t = cognaraTokens()
    if (steps.isEmpty()) return
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(t.card)
            .border(1.dp, t.hairline, RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("list", size = 17.dp, tint = t.accent)
            Spacer(Modifier.width(8.dp))
            Text(
                title,
                style = AtelierTheme.text.titleSmall,
                color = t.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${steps.count { it.state == GenStepState.DONE }} / ${steps.size}",
                style = AtelierTheme.text.labelMedium,
                color = t.softInk,
            )
        }
        val activeLabel = steps.firstOrNull { it.state == GenStepState.ACTIVE }?.label
        val narrative = when {
            steps.any { it.state == GenStepState.FAILED } ->
                "这一轮没成功，已用本地模板兜底；可以在下方原样重试或换个模型。"
            activeLabel?.contains("规划") == true -> "先想清楚核心问题与梯度，再动手写。"
            activeLabel?.contains("大纲") == true -> "大纲决定整节课的骨架，写好后可以先编辑再生成。"
            activeLabel?.contains("场景") == true -> "逐页写讲解稿、要点与互动动作，写好的场景会逐个亮起。"
            activeLabel?.contains("完成") == true -> "最后校验并保存：题目、动作与仿真都会过一遍检查。"
            steps.all { it.state == GenStepState.DONE } -> "生成完成，可以进课堂了。"
            else -> ""
        }
        if (narrative.isNotBlank()) {
            Text(narrative, style = AtelierTheme.text.bodySmall, color = t.softInk)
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
                        GenStepState.ACTIVE -> CircularProgressIndicator(
                            Modifier.size(14.dp), color = t.accent, strokeWidth = 2.dp,
                        )
                        GenStepState.DONE -> CognaraIcon("check", size = 15.dp, tint = t.accent)
                        GenStepState.FAILED -> CognaraIcon("close", size = 15.dp, tint = AtelierTheme.colors.error)
                        GenStepState.PENDING -> CognaraIcon("clock", size = 15.dp, tint = t.softInk)
                    }
                    Spacer(Modifier.width(9.dp))
                    Text(
                        step.label,
                        style = AtelierTheme.text.bodyMedium,
                        color = when (step.state) {
                            GenStepState.FAILED -> AtelierTheme.colors.error
                            GenStepState.PENDING -> t.softInk
                            else -> t.ink
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stateLabel,
                        style = AtelierTheme.text.labelSmall,
                        color = t.softInk,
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
    val t = cognaraTokens()
    val failure by viewModel.generationFailure.collectAsState()
    val generating by viewModel.generating.collectAsState()
    val workbenchBusy by viewModel.workbenchBusy.collectAsState()
    var alternateModel by remember(failure) { mutableStateOf("") }
    val current = failure ?: return
    val busyNow = generating || workbenchBusy
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(t.card)
            .border(1.dp, AtelierTheme.colors.error.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("close", size = 16.dp, tint = AtelierTheme.colors.error)
            Spacer(Modifier.width(8.dp))
            Text(
                "${current.label}失败（已自动重试一次）",
                style = AtelierTheme.text.titleSmall,
                color = AtelierTheme.colors.error,
                modifier = Modifier.weight(1f),
            )
            AtelierSecondaryButton(
                text = "忽略",
                onClick = { viewModel.dismissGenerationFailure() },
                shape = AtelierButtonShape.Plain,
                compact = true,
            )
        }
        Text(
            "模型「${current.modelUsed}」返回：${current.message}。当前结果是本地模板兜底，未冒充模型生成。",
            style = AtelierTheme.text.bodySmall,
            color = t.softInk,
        )
        val advice = when {
            current.message.contains("401") || current.message.contains("403") ||
                current.message.contains("unauthorized", ignoreCase = true) ||
                current.message.contains("api key", ignoreCase = true) ->
                "看起来是鉴权问题：先到设置里核对 API Key 与接口地址，改好后原样重试即可，大纲不用重填。"
            current.message.contains("429") ||
                current.message.contains("rate", ignoreCase = true) ||
                current.message.contains("限流") ->
                "看起来是限流：稍等一分钟再原样重试，或换一个模型试试。"
            current.message.contains("无法解析") || current.message.contains("解析") ->
                "模型返回的内容没能解析成课堂：换一个模型重试通常更有效；本地模板课堂已经能先上课。"
            current.message.contains("timeout", ignoreCase = true) ||
                current.message.contains("超时") || current.message.contains("timed out", ignoreCase = true) ->
                "看起来是超时：网络恢复后原样重试；材料很长时可以先精简材料再试。"
            else ->
                "可以原样重试一次；若反复失败，换一个模型或检查网络与接口地址。本地模板结果已经保存，不会丢。"
        }
        Text(advice, style = AtelierTheme.text.bodySmall, color = t.ink)
        AtelierTextField(
            value = alternateModel,
            onValueChange = { alternateModel = it },
            label = "换个模型重试（仅本次，不改设置）",
            placeholder = "填模型名，如 deepseek-chat",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AtelierSecondaryButton(
                text = "原模型重试",
                icon = "refresh",
                onClick = { viewModel.retryGeneration(null) },
                enabled = !busyNow,
                modifier = Modifier.weight(1f),
            )
            AtelierPrimaryButton(
                text = "换模型重试",
                onClick = { viewModel.retryGeneration(alternateModel.trim()) },
                enabled = !busyNow && alternateModel.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}
