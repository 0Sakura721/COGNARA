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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
 * 全新首页「今日」：灵感编辑部风格。
 * 顶部学习档案胶囊 + 灵感输入大卡 + 继续学习横卡 + 课程书封列表 + 资料库入口。
 */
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
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.CHINA) }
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
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // 顶部品牌 + 档案切换胶囊
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CognaraBrandMark(size = 46.dp, onDark = t.dark)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "COGNARA · ATELIER",
                            style = AtelierTheme.text.eyebrow,
                            color = t.accent,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("今日", style = AtelierTheme.text.displaySmall, color = t.ink)
                        Text(todayLabel, style = AtelierTheme.text.bodySmall, color = t.softInk)
                    }
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(50))
                            .background(t.card)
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

                // 灵感提问大卡：一句话直达生成
                PaperCard(containerColor = t.card) {
                    Column(
                        Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TintPill("AI 互动课堂", icon = "orbit")
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (courses.isEmpty()) "第一节课，从一个问题开始" else "${courses.size} 门课在你的书房",
                                style = AtelierTheme.text.labelMedium,
                                color = t.softInk,
                            )
                        }
                        Text(
                            "今天想弄懂\n什么？",
                            style = AtelierTheme.text.displaySmall,
                            color = t.ink,
                        )
                        AtelierTextField(
                            value = askDraft,
                            onValueChange = { askDraft = it },
                            placeholder = "输入任意主题，如「黑洞为什么会蒸发」",
                            minLines = 2,
                            maxLines = 4,
                            singleLine = false,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            AtelierPrimaryButton(
                                text = "生成课堂",
                                icon = "arrow_right",
                                onClick = {
                                    val topic = askDraft.trim()
                                    if (topic.isBlank()) onCreate() else onCreateWithTopic(topic)
                                    askDraft = ""
                                },
                                modifier = Modifier.weight(1f),
                            )
                            AtelierIconButton(
                                icon = "upload",
                                label = "导入课程文件",
                                onClick = {
                                    importLauncher.launch(
                                        arrayOf("application/zip", "application/json", "text/plain", "*/*"),
                                    )
                                },
                                active = true,
                            )
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("二次函数", "光合作用", "相对论入门", "宋词格律", "Python 递归").forEach { idea ->
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(t.paper)
                                        .border(1.dp, t.hairline, RoundedCornerShape(50))
                                        .semantics {
                                            contentDescription = "示例主题：$idea"
                                            role = Role.Button
                                        }
                                        .clickable { onCreateWithTopic(idea) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(idea, style = AtelierTheme.text.labelMedium, color = t.softInk)
                                }
                            }
                        }
                    }
                }

                // 四个素材灵感入口：图标+短标签的极简导航带（扁平无竖排 chip）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple("book_open", "学材料", "material"),
                        Triple("file", "传文件", "file"),
                        Triple("link", "读网页", "link"),
                        Triple("compass", "Agent 共创", "workbench"),
                    ).forEach { (icon, label, entry) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(t.card)
                                .border(1.dp, t.hairline, RoundedCornerShape(16.dp))
                                .clickable { onCreateEntry(entry) }
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AtelierIconTile(icon, size = 40.dp)
                            Text(label, style = AtelierTheme.text.labelMedium, color = t.ink)
                        }
                    }
                }
            }
        }

        // 搜索与知识库工具行
        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AtelierTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "在书房里搜索课程…",
                    leadingIcon = "search",
                    singleLine = true,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(t.accentSoft)
                        .clickable { onOpenKnowledge() }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AtelierIconTile("folder", size = 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("知识库资料", style = AtelierTheme.text.titleSmall, color = t.onAccentSoft)
                    Spacer(Modifier.width(6.dp))
                    Text("${docs.size} 份素材可随时 @引用", style = AtelierTheme.text.bodySmall, color = t.softInk)
                    Spacer(Modifier.weight(1f))
                    CognaraIcon("chevron_right", size = 16.dp, tint = t.accent)
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("我的课程", style = AtelierTheme.text.titleLarge, color = t.ink)
                Spacer(Modifier.width(8.dp))
                Text("${visible.size}", style = AtelierTheme.text.labelLarge, color = t.softInk)
                Spacer(Modifier.weight(1f))
                Text("按最近学习排序", style = AtelierTheme.text.bodySmall, color = t.softInk)
            }
        }

        if (visible.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    EmptyHint(
                        icon = "library",
                        title = if (courses.isEmpty()) "书房还没有藏书" else "没有找到匹配的课程",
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

        itemsIndexed(visible, key = { _, it -> it.id }) { index, course ->
            Box(Modifier.padding(horizontal = 20.dp).enterFade(index)) {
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

/** 书封卡片：左侧书封插画 + 右侧信息层级与进度线，底部来源与掌握度 */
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
            Box(Modifier.fillMaxWidth().height(112.dp)) {
                AtelierCoverArt(
                    seed = course.coverSeed,
                    typeLabel = if (course.completed) "已结业" else "${course.scenes.size} 个场景",
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            course.title,
                            style = AtelierTheme.text.titleLarge,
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
                    }
                    Box {
                        AtelierIconButton(icon = "more", label = "更多", onClick = { menuOpen = true })
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            listOf(
                                Triple("复制课堂分享码", {}, onCopyShareCode),
                                Triple("导出分享码文件", {}, onExportShareCode),
                                Triple("导出离线 HTML", {}, onExportHtml),
                                Triple("导出 MP4 视频", {}, onExportVideo),
                                Triple("导出课堂 ZIP（含材料与记录）", {}, onExportClassroomZip),
                                Triple("导出 ZIP 课程包", {}, onExportZip),
                                Triple("导出 PPTX 幻灯片", {}, onExportPptx),
                                Triple("导出 Markdown", {}, onExportMarkdown),
                                Triple("导出 JSON", {}, onExportJson),
                                Triple("删除课程", {}, onDelete),
                            ).forEach { (label, _, action) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = { menuOpen = false; action() },
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SourceTag(course.source)
                    Text(
                        when {
                            course.completed -> "已完成 · 复习"
                            course.progressScene > 0 -> "进度 ${course.progressScene + 1}/${course.scenes.size}"
                            else -> "未开始"
                        },
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                    )
                    if (course.mastery > 0) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            "掌握 ${course.mastery}%",
                            style = AtelierTheme.text.labelMedium,
                            color = t.accent,
                        )
                    }
                }
                AtelierProgressBar(progress = progress, height = 5.dp)
            }
        }
    }
}

@Composable
fun SourceTag(source: String) {
    TintPill(source.ifBlank { "本地模板" })
}
