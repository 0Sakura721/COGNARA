package com.cognara.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.SceneType
import com.cognara.app.net.ReasoningEffort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 全新「工坊」创建页：不再是表单堆叠，而是「灵感 → 剧本 → 开演」三幕工作台。
 * 支持经典两段式与 Agent 共创，完整保留大纲编辑、材料导入、联网调研、知识库引用。
 */
@Composable
fun CreateScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onGoSettings: () -> Unit,
    initialTopic: String = "",
    initialEntry: String = "",
    prefillKey: Int = 0,
) {
    val t = cognaraTokens()
    val outline by viewModel.outline.collectAsState()
    val outlineFromModel by viewModel.outlineFromModel.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val generating by viewModel.generating.collectAsState()
    val streamPreview by viewModel.streamPreview.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val researchNote by viewModel.researchNote.collectAsState()
    val generationSteps by viewModel.generationSteps.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by rememberSaveable(prefillKey) {
        mutableStateOf(if (initialEntry == "workbench") 1 else 0)
    }
    var topic by rememberSaveable(prefillKey) { mutableStateOf(initialTopic) }
    var material by rememberSaveable(prefillKey) { mutableStateOf("") }
    var linkUrl by rememberSaveable(prefillKey) { mutableStateOf("") }
    var showLinkRow by rememberSaveable(prefillKey) { mutableStateOf(initialEntry == "link") }
    var showKnowledge by rememberSaveable(prefillKey) { mutableStateOf(initialEntry == "knowledge") }
    var showMaterial by rememberSaveable(prefillKey) { mutableStateOf(initialEntry == "material") }
    var useResearch by rememberSaveable { mutableStateOf(false) }
    var showKnowledgeScreen by remember { mutableStateOf(false) }
    var selectedDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val materialFocus = remember { FocusRequester() }
    var showReasoning by rememberSaveable { mutableStateOf(false) }

    val effectiveMaterial = remember(material, docs, selectedDocIds) {
        materialWithDocs(material, docs, selectedDocIds)
    }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val name = readUriName(context, uri)
                val bytes = readUriBytes(context, uri)
                if (bytes == null) {
                    viewModel.showMessage("导入失败：读不到文件内容")
                } else {
                    viewModel.importMaterial(name, bytes, "创建导入", notify = false)
                    val text = withContext(Dispatchers.Default) {
                        runCatching { bytes.decodeToString() }.getOrNull()
                    }
                    val looksText = text != null && withContext(Dispatchers.Default) {
                        text.count { it.code < 32 && it !in "\n\r\t" } < text.length / 20 + 1
                    }
                    if (looksText && !text.isNullOrBlank()) {
                        material = (material.trim() + "\n\n【文件：$name】\n" + text.take(12000)).trim()
                        showMaterial = true
                        viewModel.showMessage("已导入「$name」，内容已填入学习材料并存入知识库")
                    } else {
                        viewModel.showMessage("「$name」已存入知识库，可点击「引用资料」勾选")
                    }
                }
            }
        }
    }

    LaunchedEffect(prefillKey) {
        when (initialEntry) {
            "file" -> fileLauncher.launch(arrayOf("*/*"))
            "material" -> runCatching { materialFocus.requestFocus() }
        }
    }

    if (showKnowledgeScreen) {
        KnowledgeScreen(viewModel = viewModel, onBack = { showKnowledgeScreen = false })
        return
    }

    // Agent 共创是完整的对话工作区：不再塞进首页卡片里和表单抢高度，
    // 只留顶部模式切换，其余空间全给消息流与固定输入台。
    if (mode == 1) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(horizontal = AtelierSpace.gutter).padding(top = 12.dp)) {
                StudioModeToggle(mode = mode, onSelect = { mode = it })
            }
            Spacer(Modifier.height(10.dp))
            WorkbenchPanel(
                viewModel = viewModel,
                materialProvider = { effectiveMaterial },
                onUseTopic = { text ->
                    if (text.isNotBlank()) topic = text.take(120)
                    mode = 0
                },
                modifier = Modifier.weight(1f),
            )
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = AtelierSpace.gutter),
        verticalArrangement = Arrangement.spacedBy(AtelierSpace.section),
    ) {
        AtelierHeader(
            eyebrow = "STUDIO · 课堂工坊",
            title = "把灵感排成一堂课",
            subtitle = "一句话开讲，或与规划 Agent 一起打磨剧本。",
        )

        // 双模式胶囊切换
        Row(
            modifier = Modifier.fillMaxWidth(),
        ) {
            StudioModeToggle(mode = mode, onSelect = { mode = it })
        }

        if (!hasKey) {
            PaperCard(containerColor = t.accentSoft) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("当前为本地模板模式", style = AtelierTheme.text.titleSmall, color = t.onAccentSoft)
                        Text(
                            "未配置 API Key，先生成结构完整的示例课堂；配好模型 Key 后由 AI 实时创作内容。",
                            style = AtelierTheme.text.bodySmall,
                            color = t.onAccentSoft,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    AtelierSecondaryButton("配模型", onClick = onGoSettings)
                }
            }
        }

        // 第一幕：主题与材料
        PaperCard {
            Column(Modifier.padding(AtelierSpace.card), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TintPill("第一幕", icon = "compass")
                    Spacer(Modifier.width(8.dp))
                    Text("定主题与素材", style = AtelierTheme.text.titleMedium, color = t.ink)
                }

                AtelierTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = "课程主题",
                    placeholder = "例如：二次函数的顶点与最值",
                    leadingIcon = "spark",
                    singleLine = true,
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("二次函数", "光合作用", "牛顿第二定律", "陋室铭", "英语过去时").forEach { example ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (topic == example) t.accentSoft else t.paper)
                                .clickable { topic = example }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                example,
                                style = AtelierTheme.text.labelMedium,
                                color = if (topic == example) t.onAccentSoft else t.softInk,
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AtelierSecondaryButton(
                        text = "传文件",
                        icon = "upload",
                        onClick = { fileLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f),
                        compact = true,
                    )
                    AtelierSecondaryButton(
                        text = "网页链",
                        icon = "link",
                        active = showLinkRow,
                        onClick = { showLinkRow = !showLinkRow },
                        modifier = Modifier.weight(1f),
                        compact = true,
                    )
                    AtelierSecondaryButton(
                        text = "引资料",
                        icon = "at",
                        active = showKnowledge || selectedDocIds.isNotEmpty(),
                        onClick = { showKnowledge = !showKnowledge },
                        modifier = Modifier.weight(1f),
                        compact = true,
                    )
                }

                if (showLinkRow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AtelierTextField(
                            value = linkUrl,
                            onValueChange = { linkUrl = it },
                            placeholder = "https://…",
                            modifier = Modifier.weight(1f),
                        )
                        AtelierSecondaryButton(
                            text = "抓取",
                            onClick = {
                                viewModel.importUrl(linkUrl.trim(), "创建导入")
                                linkUrl = ""
                                showKnowledge = true
                                viewModel.showMessage("链接已提交导入，完成后可勾选引用")
                            },
                            enabled = linkUrl.isNotBlank(),
                        )
                    }
                }

                if (showKnowledge) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(t.paper)
                            .padding(12.dp),
                    ) {
                        KnowledgePicker(
                            docs = docs,
                            selectedIds = selectedDocIds,
                            onToggle = { id ->
                                selectedDocIds = if (id in selectedDocIds) selectedDocIds - id else selectedDocIds + id
                            },
                            onOpenKnowledge = { showKnowledgeScreen = true },
                        )
                    }
                }

                AtelierSecondaryButton(
                    text = if (showMaterial) "收起学习材料输入" else "粘贴课文 / 笔记材料（可选）",
                    icon = "edit",
                    onClick = { showMaterial = !showMaterial },
                    active = showMaterial,
                )

                if (showMaterial) {
                    AtelierTextField(
                        value = material,
                        onValueChange = { material = it },
                        placeholder = "把课文、讲义或笔记粘贴进来，课堂会围绕材料展开…",
                        minLines = 4,
                        maxLines = 8,
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth().focusRequester(materialFocus),
                    )
                }

                AtelierSwitchRow(
                    title = "生成前联网调研",
                    subtitle = "自动检索公开资料并入材料；不可用时自动只用已有材料",
                    checked = useResearch,
                    onChange = { useResearch = it },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("模型思考强度", style = AtelierTheme.text.titleSmall, color = t.ink)
                        Text(
                            "调高更稳、更慢；默认跟随服务商",
                            style = AtelierTheme.text.bodySmall,
                            color = t.softInk,
                        )
                    }
                    ReasoningPill(settings = settings, onClick = { showReasoning = true })
                }
                if (useResearch && topic.isBlank()) {
                    Text("先填主题，联网调研才会启动。", style = AtelierTheme.text.bodySmall, color = t.warm)
                }
                researchNote?.let { note ->
                    Text(note, style = AtelierTheme.text.bodySmall, color = t.accent)
                }

                AtelierPrimaryButton(
                    text = when {
                        busy != null -> busy ?: "正在生成…"
                        outline != null -> "重新生成大纲"
                        else -> "规划课堂大纲"
                    },
                    icon = if (busy == null) "sparkles" else null,
                    loading = busy != null || generating,
                    enabled = busy == null && !generating,
                    onClick = { viewModel.generateOutline(topic, effectiveMaterial, useResearch) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (busy != null || generating) {
            GenerationControls(viewModel)
        }
        GenerationChecklistCard(generationSteps)
        GenerationFailureCard(viewModel)

        if (streamPreview.isNotBlank()) {
            PaperCard(containerColor = t.paper) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("wand", size = 16.dp, tint = t.accent)
                        Spacer(Modifier.width(8.dp))
                        Text("模型正在书写…", style = AtelierTheme.text.labelLarge, color = t.accent)
                    }
                    Text(
                        streamPreview,
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                        maxLines = 6,
                    )
                }
            }
        }

        // 第二幕：大纲剧本
        outline?.let { current ->
            PaperCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TintPill("第二幕", icon = "list")
                            Spacer(Modifier.width(8.dp))
                            SourceTag(if (outlineFromModel) "模型大纲" else "本地模板大纲")
                        }
                        Text(current.title, style = AtelierTheme.text.headlineSmall, color = t.ink)
                        if (current.summary.isNotBlank()) {
                            Text(current.summary, style = AtelierTheme.text.bodyMedium, color = t.softInk)
                        }
                        Text(
                            "点类型徽标换场景类型，可改标题、调顺序、增删场景。",
                            style = AtelierTheme.text.bodySmall,
                            color = t.softInk,
                        )
                    }

                    current.items.forEachIndexed { index, item ->
                        val lit = streamPreview.isNotBlank() &&
                            item.title.length >= 2 &&
                            streamPreview.contains(item.title.take(6))
                        val generatingThis = (busy != null || generating) && !lit &&
                            current.items.take(index).all {
                                streamPreview.contains(it.title.take(6))
                            }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    when {
                                        lit -> t.accentSoft
                                        generatingThis -> t.paper
                                        else -> t.paper
                                    },
                                )
                                .border(1.dp, t.hairline, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(Modifier.weight(1f)) {
                                    OutlineRow(
                                        item = item,
                                        canUp = index > 0,
                                        canDown = index < current.items.size - 1,
                                        onTitleChange = { newTitle ->
                                            val items = current.items.toMutableList()
                                            items[index] = item.copy(title = newTitle)
                                            viewModel.setOutline(current.copy(items = items))
                                        },
                                        onDelete = {
                                            val items = current.items.toMutableList()
                                            items.removeAt(index)
                                            viewModel.setOutline(current.copy(items = items))
                                        },
                                        onMove = { delta ->
                                            val items = current.items.toMutableList()
                                            val target = index + delta
                                            if (target in items.indices) {
                                                val tmp = items[index]
                                                items[index] = items[target]
                                                items[target] = tmp
                                                viewModel.setOutline(current.copy(items = items))
                                            }
                                        },
                                        onTypeChange = { type ->
                                            val items = current.items.toMutableList()
                                            items[index] = item.copy(type = type)
                                            viewModel.setOutline(current.copy(items = items))
                                        },
                                    )
                                }
                                if (lit) {
                                    CognaraIcon("check", size = 20.dp, tint = t.accent)
                                } else if (generatingThis) {
                                    CircularProgressIndicator(Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    Text("插入新场景", style = AtelierTheme.text.labelLarge, color = t.softInk)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SceneType.entries.forEach { type ->
                            AtelierSecondaryButton(
                                text = type.label,
                                icon = sceneTypeIcon(type),
                                onClick = {
                                    val items = current.items + OutlineItem(
                                        type = type,
                                        title = "新${type.label}",
                                        goal = "补充讲解",
                                    )
                                    viewModel.setOutline(current.copy(items = items))
                                },
                            )
                        }
                    }

                    AtelierPrimaryButton(
                        text = "生成整节课堂（${current.items.size} 个场景）",
                        icon = "play",
                        enabled = busy == null && !generating && current.items.isNotEmpty(),
                        onClick = {
                            viewModel.generateCourse(
                                topic, effectiveMaterial, current, useResearch,
                                onDone = { course -> onOpenCourse(course) },
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(40.dp))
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

/** 经典一键 / Agent 共创 的共用顶部切换。 */
@Composable
private fun StudioModeToggle(mode: Int, onSelect: (Int) -> Unit) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(t.card)
            .border(1.dp, t.hairline, shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(0 to ("wand" to "经典一键"), 1 to ("sparkles" to "Agent 共创")).forEach { (value, pair) ->
            val selected = mode == value
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) t.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { onSelect(value) }
                    .semantics {
                        contentDescription = pair.second
                        role = Role.Button
                        this.selected = selected
                    }
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CognaraIcon(
                    pair.first,
                    size = 16.dp,
                    tint = if (selected) t.onAccentSoft else t.softInk,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    pair.second,
                    maxLines = 1,
                    softWrap = false,
                    style = AtelierTheme.text.labelLarge,
                    color = if (selected) t.onAccentSoft else t.softInk,
                )
            }
        }
    }
}

@Composable
internal fun OutlineRow(
    item: OutlineItem,
    canUp: Boolean,
    canDown: Boolean,
    onTitleChange: (String) -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
    onTypeChange: ((SceneType) -> Unit)? = null,
) {
    val t = cognaraTokens()
    var title by remember(item.id) { mutableStateOf(item.title) }
    var typeMenuOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(t.accentSoft)
                        .clickable(enabled = onTypeChange != null) { typeMenuOpen = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CognaraIcon(sceneTypeIcon(item.type), size = 14.dp, tint = t.onAccentSoft)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        item.type.label,
                        style = AtelierTheme.text.labelMedium,
                        color = t.onAccentSoft,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (onTypeChange != null) {
                        Spacer(Modifier.width(2.dp))
                        CognaraIcon("down", size = 12.dp, tint = t.onAccentSoft)
                    }
                }
                DropdownMenu(expanded = typeMenuOpen, onDismissRequest = { typeMenuOpen = false }) {
                    SceneType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.label, maxLines = 1, softWrap = false) },
                            onClick = {
                                typeMenuOpen = false
                                onTypeChange?.invoke(type)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (canUp) AtelierIconButton("up", "上移", { onMove(-1) })
            if (canDown) AtelierIconButton("down", "下移", { onMove(1) })
            AtelierIconButton("trash", "删除场景", onDelete)
        }
        AtelierTextField(
            value = title,
            onValueChange = { title = it; onTitleChange(it) },
            placeholder = "场景标题",
            singleLine = true,
        )
        if (item.goal.isNotBlank()) {
            Text(
                item.goal,
                style = AtelierTheme.text.bodySmall,
                color = t.softInk,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
