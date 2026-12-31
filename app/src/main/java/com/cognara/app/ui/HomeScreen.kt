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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import com.cognara.app.data.CourseShareCode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 首页「今日工作台」：向 OpenMAIC 工作台靠拢的原创布局。
 * 顶部品牌栏 + 一句话生成面板 + 创建入口 + 课程双列网格（封面/标题/场景数）。
 * 保留星环品牌色、档案切换、导入与全部课程操作。
 */

/** 工作台统一页边距：五页共用，密度高于旧编辑部留白。 */
internal val WorkbenchGutter: Dp = 16.dp

/** 工作台顶栏：星环标记 + COGNARA 字标 + 页面标题/副标题 + 右侧操作。 */
@Composable
internal fun WorkbenchTopBar(
    title: String,
    subtitle: String = "",
    trailing: @Composable (() -> Unit)? = null,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape).background(t.card)
            .border(1.dp, t.hairline, shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CognaraBrandMark(size = 40.dp, onDark = t.dark)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("COGNARA", style = AtelierTheme.text.eyebrow, color = t.accent, maxLines = 1)
                Text(" · 工作台", style = AtelierTheme.text.labelMedium, color = t.softInk, maxLines = 1)
            }
            Text(title, style = AtelierTheme.text.titleLarge, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) {
                Text(subtitle, style = AtelierTheme.text.bodySmall, color = t.softInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            trailing()
        }
    }
}

/** 工作台分类头：渐变竖条 + 标题 + 计数胶囊 + 右侧说明/操作。 */
@Composable
internal fun WorkbenchSectionHeader(
    title: String,
    count: Int? = null,
    trailingText: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val t = cognaraTokens()
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(4.dp).height(18.dp).clip(RoundedCornerShape(50))
                .background(Brush.verticalGradient(listOf(t.accent, t.brandViolet))),
        )
        Spacer(Modifier.width(9.dp))
        Text(title, style = AtelierTheme.text.titleMedium, color = t.ink, maxLines = 1)
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(t.accentSoft)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("${count}", style = AtelierTheme.text.labelMedium, color = t.onAccentSoft, maxLines = 1)
            }
        }
        Spacer(Modifier.weight(1f))
        if (!trailingText.isNullOrBlank()) {
            Text(trailingText, style = AtelierTheme.text.bodySmall, color = t.softInk, maxLines = 1)
        }
        trailing?.invoke()
    }
}

/** 工作台胶囊按钮：选中态实色星环蓝，未选白卡细线，五页统一。 */
@Composable
internal fun WorkbenchChip(
    label: String,
    icon: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val t = cognaraTokens()
    val shape = RoundedCornerShape(50)
    val fg = when {
        !enabled -> t.softInk.copy(alpha = 0.55f)
        selected -> t.onAccent
        else -> t.ink
    }
    Row(
        modifier = Modifier.heightIn(min = 48.dp).clip(shape)
            .background(if (selected) t.accent else t.card)
            .border(1.dp, if (selected) t.accent else t.hairline, shape)
            .semantics {
                contentDescription = label
                role = Role.Button
                this.selected = selected
            }
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            CognaraIcon(icon, size = 15.dp, tint = fg)
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = AtelierTheme.text.labelLarge, color = fg, maxLines = 1, softWrap = false)
    }
}

/** 工作台步骤头：渐变序号块 + 标题，用于创建流程分类。 */
@Composable
internal fun WorkbenchStepHeader(
    step: String,
    title: String,
    trailing: @Composable (() -> Unit)? = null,
) {
    val t = cognaraTokens()
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).clip(RoundedCornerShape(9.dp))
                .background(Brush.linearGradient(listOf(t.accent, t.brandViolet))),
            contentAlignment = Alignment.Center,
        ) {
            Text(step, style = AtelierTheme.text.labelLarge, color = t.onAccent, maxLines = 1)
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = AtelierTheme.text.titleMedium, color = t.ink, modifier = Modifier.weight(1f), maxLines = 1)
        trailing?.invoke()
    }
}
@Composable
fun CoursesScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onCreate: () -> Unit,
    onCreateWithTopic: (String) -> Unit = {},
    onCreateEntry: (String) -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenKnowledge: () -> Unit = {},
) {
    val t = cognaraTokens()
    val courses by viewModel.courses.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var deleteTarget by remember { mutableStateOf<Course?>(null) }
    var classroomZipTarget by remember { mutableStateOf<Course?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var askDraft by rememberSaveable { mutableStateOf("") }

    val importLauncher = rememberCourseImportLauncher(context, scope, viewModel)
    val todayLabel = remember { SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date()) }

    val visible = remember(courses, query) {
        val needle = query.trim()
        courses
            .filter {
                needle.isBlank() ||
                    it.title.contains(needle, ignoreCase = true) ||
                    it.topic.contains(needle, ignoreCase = true) ||
                    it.summary.contains(needle, ignoreCase = true)
            }
            .sortedByDescending { it.updatedAt }
    }

    fun copyShareCode(course: Course) {
        scope.launch {
            val code = withContext(Dispatchers.Default) { CourseShareCode.encode(course) }
            clipboard.setText(AnnotatedString(code))
            viewModel.showMessage("课堂分享码已复制：可粘贴到另一档案或设备导入")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = WorkbenchGutter).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 顶部品牌栏 + 档案切换胶囊
                WorkbenchTopBar(
                    title = "今日工作台",
                    subtitle = todayLabel + if (courses.isEmpty()) " · 第一节课，从一个问题开始" else " · ${courses.size} 门课在你的工作台",
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .background(t.paper)
                        .border(1.dp, t.hairline, RoundedCornerShape(50))
                        .clickable { onOpenProfiles() }
                        .semantics {
                            contentDescription = "切换学习档案，当前 ${activeProfile?.name ?: "默认档案"}"
                            role = Role.Button
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProfileAvatar(
                        name = activeProfile?.name ?: "默认档案",
                        colorSeed = activeProfile?.colorSeed ?: 0,
                        size = 30.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        activeProfile?.name ?: "默认档案",
                        style = AtelierTheme.text.labelLarge,
                        color = t.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(6.dp))
                    }
                }

                // 一句话生成面板：大输入框 + 右下生成按钮（工作台式）
                PaperCard(containerColor = t.card) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AtelierIconTile("sparkles", size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("一句话生成课堂", style = AtelierTheme.text.titleMedium, color = t.ink)
                                Text("今天想弄懂什么？", style = AtelierTheme.text.bodySmall, color = t.softInk)
                            }
                            TintPill("AI 互动课堂", icon = "orbit")
                        }
                        AtelierTextField(
                            value = askDraft,
                            onValueChange = { askDraft = it },
                            placeholder = "输入任意主题，如「黑洞为什么会蒸发」，生成幻灯片、仿真与测验…",
                            minLines = 2,
                            maxLines = 4,
                            singleLine = false,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AtelierSecondaryButton(
                                text = "导入课程",
                                icon = "upload",
                                onClick = {
                                    importLauncher.launch(
                                        arrayOf("application/zip", "application/json", "text/plain", "*/*"),
                                    )
                                },
                            )
                            Spacer(Modifier.weight(1f))
                            AtelierPrimaryButton(
                                text = "生成课堂",
                                icon = "sparkles",
                                onClick = {
                                    val topic = askDraft.trim()
                                    if (topic.isBlank()) onCreate() else onCreateWithTopic(topic)
                                    askDraft = ""
                                },
                            )
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("二次函数", "光合作用", "相对论入门", "宋词格律", "Python 递归").forEach { idea ->
                                WorkbenchChip(label = idea, icon = "spark") { onCreateWithTopic(idea) }
                            }
                        }
                    }
                }

                // 创建入口网格：材料 / 文件 / 网页 / Agent 共创
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        listOf("book_open", "学材料", "material", "课文笔记"),
                        listOf("file", "传文件", "file", "导入文档"),
                        listOf("link", "读网页", "link", "链接抓取"),
                        listOf("compass", "Agent 共创", "workbench", "对话规划"),
                    ).forEach { (icon, label, entry, desc) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(t.card)
                                .border(1.dp, t.hairline, RoundedCornerShape(14.dp))
                                .semantics {
                                    contentDescription = label
                                    role = Role.Button
                                }
                                .clickable { onCreateEntry(entry) }
                                .padding(vertical = 11.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AtelierIconTile(icon, size = 36.dp)
                            Text(label, style = AtelierTheme.text.labelMedium, color = t.ink, maxLines = 1, softWrap = false)
                            Text(desc, style = AtelierTheme.text.labelSmall, color = t.softInk, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // 搜索与知识库工具行
        item {
            Column(Modifier.padding(horizontal = WorkbenchGutter), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AtelierTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索课程标题、主题或简介…",
                    leadingIcon = "search",
                    singleLine = true,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(t.card)
                        .border(1.dp, t.hairline, RoundedCornerShape(14.dp))
                        .clickable { onOpenKnowledge() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AtelierIconTile("folder", size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("知识库资料", style = AtelierTheme.text.titleSmall, color = t.ink)
                    Spacer(Modifier.width(6.dp))
                    Text("${docs.size} 份素材可随时 @引用", style = AtelierTheme.text.bodySmall, color = t.softInk)
                    Spacer(Modifier.weight(1f))
                    CognaraIcon("chevron_right", size = 16.dp, tint = t.softInk)
                }
            }
        }

        item {
            Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                WorkbenchSectionHeader("我的课程", count = visible.size, trailingText = "按最近学习排序")
            }
        }

        if (visible.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    EmptyHint(
                        icon = "library",
                        title = if (courses.isEmpty()) "工作台还没有课程" else "没有找到匹配的课程",
                        body = if (courses.isEmpty()) {
                            "在上方写下今天想弄懂的主题，或从示例主题开始。"
                        } else {
                            "换个关键词试试，或新建一堂课。"
                        },
                        actionLabel = "新建一堂课",
                        actionIcon = "sparkles",
                        onAction = onCreate,
                    )
                }
            }
        }

        // 课程网格：双列卡片（封面 + 标题 + 场景数），弱化旧单列卡片流
        itemsIndexed(visible.chunked(2), key = { _, row -> row.first().id }) { index, rowCourses ->
            Row(
                modifier = Modifier.padding(horizontal = WorkbenchGutter),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowCourses.forEach { course ->
                    Box(Modifier.weight(1f).enterFade(index)) {
                        CourseCard(
                            course = course,
                            onOpen = { onOpenCourse(course) },
                            onDelete = { deleteTarget = course },
                            onExportMarkdown = { exportCourseText(context, scope, viewModel, course, true) },
                            onExportJson = { exportCourseText(context, scope, viewModel, course, false) },
                            onExportZip = { exportCourseZip(context, scope, viewModel, course) },
                            onExportPptx = { exportCoursePptx(context, scope, viewModel, course) },
                            onExportHtml = { viewModel.exportHtml(context, course) },
                            onExportVideo = { viewModel.exportVideo(context, course) },
                            onExportClassroomZip = { classroomZipTarget = course },
                            onCopyShareCode = { copyShareCode(course) },
                            onExportShareCode = {
                                viewModel.exportBytes(
                                    context,
                                    "课堂分享码",
                                    safeFileName(course.title) + "-分享码.txt",
                                    "text/plain",
                                ) {
                                    CourseShareCode.encode(course).toByteArray(Charsets.UTF_8)
                                }
                            },
                        )
                    }
                }
                if (rowCourses.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除课程") },
            text = { Text("确定删除「${target.title}」吗？此操作不可恢复。") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteCourse(target.id)
                    deleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }

    classroomZipTarget?.let { course ->
        AlertDialog(
            onDismissRequest = { classroomZipTarget = null },
            title = { Text("导出课堂 ZIP") },
            text = {
                Text(
                    "完整包会包含课程内容、本课作答记录，以及本课引用的 " +
                        "${course.materialDocIds.size} 份知识库材料（不是全部资料）。" +
                        "分享前请确认材料和记录里没有不想外发的内容。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    classroomZipTarget = null
                    viewModel.exportClassroomZip(context, course)
                }) { Text("导出") }
            },
            dismissButton = {
                TextButton(onClick = { classroomZipTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun rememberCourseImportLauncher(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    viewModel: CognaraViewModel,
) = androidx.activity.compose.rememberLauncherForActivityResult(
    androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
) { uri ->
    // Reading and importing run in the ViewModel: switching tabs
    // mid-read cannot lose the import.
    if (uri != null) viewModel.importCourseFromUri(uri)
}

/** 工作台课程网格卡：封面（场景数徽标）+ 标题 + 简介 + 来源/掌握度 + 进度线。 */
@Composable
fun CourseCard(
    course: Course,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportJson: () -> Unit,
    onExportZip: () -> Unit = {},
    onExportPptx: () -> Unit = {},
    onExportHtml: () -> Unit = {},
    onExportVideo: () -> Unit = {},
    onExportClassroomZip: () -> Unit = {},
    onCopyShareCode: () -> Unit = {},
    onExportShareCode: () -> Unit = {},
) {
    val t = cognaraTokens()
    var menuOpen by remember { mutableStateOf(false) }
    val progress = when {
        course.completed -> 1f
        course.scenes.isNotEmpty() -> (course.progressScene + 1).toFloat() / course.scenes.size
        else -> 0f
    }
    PaperCard(onClick = onOpen) {
        Column {
            Box(Modifier.fillMaxWidth().height(88.dp)) {
                AtelierCoverArt(
                    seed = course.coverSeed,
                    typeLabel = if (course.completed) "已结业" else "${course.scenes.size} 个场景",
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                    AtelierIconButton(
                        icon = "more",
                        label = "更多",
                        onClick = { menuOpen = true },
                        containerColor = t.card,
                        contentColor = t.ink,
                    )
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        listOf(
                            "复制课堂分享码" to onCopyShareCode,
                            "导出分享码文件" to onExportShareCode,
                            "导出离线 HTML" to onExportHtml,
                            "导出 MP4 视频" to onExportVideo,
                            "导出课堂 ZIP（含材料与记录）" to onExportClassroomZip,
                            "导出 ZIP 课程包" to onExportZip,
                            "导出 PPTX 幻灯片" to onExportPptx,
                            "导出 Markdown" to onExportMarkdown,
                            "导出 JSON" to onExportJson,
                            "删除课程" to onDelete,
                        ).forEach { (label, action) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = { menuOpen = false; action() },
                            )
                        }
                    }
                }
            }
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    course.title,
                    style = AtelierTheme.text.titleMedium,
                    color = t.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (course.summary.isNotBlank()) {
                    Text(
                        course.summary,
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceTag(course.source)
                    Spacer(Modifier.weight(1f))
                    if (course.mastery > 0) {
                        Text(
                            "掌握 ${course.mastery}%",
                            style = AtelierTheme.text.labelMedium,
                            color = t.accent,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    when {
                        course.completed -> "${course.scenes.size} 个场景 · 已完成，可复习"
                        course.progressScene > 0 -> "${course.scenes.size} 个场景 · 进度 ${course.progressScene + 1}/${course.scenes.size}"
                        else -> "${course.scenes.size} 个场景 · 未开始"
                    },
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AtelierProgressBar(progress = progress, height = 4.dp)
            }
        }
    }
}

@Composable
fun SourceTag(source: String) {
    TintPill(source.ifBlank { "本地模板" })
}
