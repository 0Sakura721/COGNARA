package com.cognara.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.CourseShareCode
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.ProfileLogic
import com.cognara.app.data.Providers
import com.cognara.app.data.SceneType
import com.cognara.app.data.TtsVoicePresets
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.PptxExporter
import com.cognara.app.engine.ReportImage
import com.cognara.app.engine.ZipExporter
import com.cognara.app.net.ModelConfigValidator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ---------------- 首页 / 工作台 ---------------- */

@Composable
fun CoursesScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onCreate: () -> Unit,
    onCreateWithTopic: (String) -> Unit = {},
    onCreateEntry: (String) -> Unit = {},
    onOpenProfiles: () -> Unit = {},
) {
    val courses by viewModel.courses.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var deleteTarget by remember { mutableStateOf<Course?>(null) }
    var classroomZipTarget by remember { mutableStateOf<Course?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var heroTopic by rememberSaveable { mutableStateOf("") }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val name = readUriName(context, uri)
                val bytes = readUriBytes(context, uri)
                when {
                    bytes == null -> viewModel.showMessage("导入失败：读不到文件内容")
                    name.endsWith(".zip", ignoreCase = true) -> viewModel.importCourseZip(bytes)
                    else -> {
                        val text = runCatching { bytes.decodeToString() }.getOrNull()
                        if (text != null) viewModel.importCourseJson(text)
                        else viewModel.showMessage("导入失败：不是有效的课程文件")
                    }
                }
            }
        }
    }

    // Filtering/sorting remembered: recomposition alone must not redo it.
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
    val resumeCourse = remember(courses) {
        courses
            .filter { !it.completed && it.progressScene > 0 && it.scenes.isNotEmpty() }
            .maxByOrNull { it.updatedAt }
    }

    fun copyShareCode(course: Course) {
        scope.launch {
            val code = withContext(Dispatchers.Default) { CourseShareCode.encode(course) }
            clipboard.setText(AnnotatedString(code))
            viewModel.showMessage(
                "课堂分享码已复制：粘贴到另一档案（或另一台设备）的" +
                    "「我的 → 本地档案 → 导入分享码 / 备份」即可导入。离线分享，也可开 WebDAV 同步",
            )
        }
    }

    fun exportShareCodeFile(course: Course) {
        scope.launch {
            val bytes = withContext(Dispatchers.Default) {
                CourseShareCode.encode(course).toByteArray(Charsets.UTF_8)
            }
            val ok = shareExportFile(
                context, safeFileName(course.title) + "-分享码.txt", bytes, "text/plain",
            )
            if (!ok) viewModel.showMessage("导出分享码文件失败")
        }
    }

    val headerBlock: @Composable () -> Unit = {
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(cognaraHeroBrush()),
                    contentAlignment = Alignment.Center,
                ) {
                    CognaraIcon("spark", size = 26.dp, tint = cognaraTokens().onHero)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("COGNARA", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "多智能体互动课堂 · 全原生渲染",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = {
                        importLauncher.launch(
                            arrayOf("application/zip", "application/json", "text/plain", "*/*"),
                        )
                    },
                ) {
                    CognaraIcon("upload", size = 16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("导入")
                }
            }
            // Current local profile: tap to switch / manage in 我的.
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .semantics {
                        contentDescription =
                            "当前档案 ${activeProfile?.name ?: "默认档案"}，点按切换或管理档案"
                        role = Role.Button
                    }
                    .clickable { onOpenProfiles() }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(
                    name = activeProfile?.name ?: "默认档案",
                    colorSeed = activeProfile?.colorSeed ?: 0,
                    size = 38.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "当前档案：${activeProfile?.name ?: "默认档案"}",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                    )
                    Text(
                        "${courses.size} 门课程 · 本地档案，点按切换",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CognaraIcon("users", size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(4.dp))
                CognaraIcon(
                    "next", size = 18.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索课程…") },
                leadingIcon = { CognaraIcon("search", size = 20.dp) },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val heroBlock: @Composable () -> Unit = {
        val tokens = cognaraTokens()
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(
                Modifier.background(cognaraHeroBrush()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "一句话生成一节课",
                        style = MaterialTheme.typography.headlineSmall,
                        color = tokens.onHero,
                    )
                    Text(
                        "老师讲解、AI 同学讨论、仿真、游戏与测验，一节课里全都有",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.onHero.copy(alpha = 0.88f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = heroTopic,
                        onValueChange = { heroTopic = it },
                        placeholder = { Text("想学什么？例如：光合作用") },
                        singleLine = true,
                        shape = RoundedCornerShape(50),
                        colors = OutlinedTextFieldDefaults.colors(
                            // Input tokens keep the field readable on the
                            // hero gradient in every preset, light or dark.
                            focusedContainerColor = tokens.inputContainer,
                            unfocusedContainerColor = tokens.inputContainer,
                            focusedTextColor = tokens.onInputContainer,
                            unfocusedTextColor = tokens.onInputContainer,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedPlaceholderColor = tokens.inputPlaceholder,
                            unfocusedPlaceholderColor = tokens.inputPlaceholder,
                            cursorColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (heroTopic.isNotBlank()) onCreateWithTopic(heroTopic.trim())
                            else onCreate()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.inputContainer,
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        CognaraIcon(
                            "spark",
                            size = 16.dp,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "生成课堂",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        Triple("file", "粘贴材料", "material"),
                        Triple("upload", "导入文件", "file"),
                        Triple("link", "导入链接", "link"),
                        Triple("at", "引用知识库", "knowledge"),
                        Triple("chat", "Agent 工作台", "workbench"),
                    ).forEach { (icon, label, entry) ->
                        Row(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(tokens.onHero.copy(alpha = 0.18f))
                                .semantics {
                                    contentDescription = label
                                    role = Role.Button
                                }
                                .clickable { onCreateEntry(entry) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CognaraIcon(icon, size = 16.dp, tint = tokens.onHero)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                label,
                                color = tokens.onHero,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }

    val resumeBlock: @Composable () -> Unit = {
        if (resumeCourse != null && query.isBlank()) {
            Card(
                border = BorderStroke(1.dp, cognaraTokens().divider),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier.fillMaxWidth()
                    .semantics {
                        contentDescription = "继续上课：${resumeCourse.title}"
                        role = Role.Button
                    }
                    .clickable { onOpenCourse(resumeCourse) },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon("play", size = 24.dp, tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "继续上课：${resumeCourse.title}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                        )
                        Text(
                            "断点续播 · 第 ${resumeCourse.progressScene + 1} / ${resumeCourse.scenes.size} 个场景" +
                                if (resumeCourse.studySeconds > 0) {
                                    " · 已学 ${formatStudyDuration(resumeCourse.studySeconds)}"
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    CognaraIcon("next", size = 20.dp, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }

    val courseGridItems: LazyGridScope.() -> Unit = {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (query.isBlank()) "我的课程" else "搜索结果",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${visible.size} 门",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (visible.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyHint(
                    "courses",
                    if (courses.isEmpty()) "还没有课程" else "没有找到匹配的课程",
                    if (courses.isEmpty()) {
                        "当前档案还没有课程。在上方输入一句话主题，或导入分享码 / 课程 ZIP / JSON。"
                    } else {
                        "换个关键词试试。"
                    },
                )
            }
        }
        gridItems(visible, key = { it.id }) { course ->
            CourseCard(
                course = course,
                onOpen = { onOpenCourse(course) },
                onDelete = { deleteTarget = course },
                onExportMarkdown = {
                    exportCourseText(context, scope, viewModel, course, markdown = true)
                },
                onExportJson = {
                    exportCourseText(context, scope, viewModel, course, markdown = false)
                },
                onExportZip = { exportCourseZip(context, scope, viewModel, course) },
                onExportPptx = { exportCoursePptx(context, scope, viewModel, course) },
                onExportHtml = { viewModel.exportHtml(context, course) },
                onExportVideo = { viewModel.exportVideo(context, course) },
                onExportClassroomZip = { classroomZipTarget = course },
                onCopyShareCode = { copyShareCode(course) },
                onExportShareCode = { exportShareCodeFile(course) },
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(16.dp)) }
    }

    // Wide screens (tablet / landscape > 840dp): two panes — intro and
    // resume on the left, the course grid on the right.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > 840.dp) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    headerBlock()
                    heroBlock()
                    resumeBlock()
                    Spacer(Modifier.height(16.dp))
                }
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 220.dp),
                    modifier = Modifier.weight(1.35f).fillMaxHeight()
                        .padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    courseGridItems()
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 168.dp),
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) { headerBlock() }
                item(span = { GridItemSpan(maxLineSpan) }) { heroBlock() }
                if (resumeCourse != null && query.isBlank()) {
                    item(span = { GridItemSpan(maxLineSpan) }) { resumeBlock() }
                }
                courseGridItems()
            }
        }
    }

    classroomZipTarget?.let { course ->
        AlertDialog(
            onDismissRequest = { classroomZipTarget = null },
            title = { Text("导出课堂 ZIP") },
            text = {
                Text(
                    "完整包会包含课程内容、本课作答记录，以及当前档案知识库里的全部 " +
                        "${docs.size} 份材料。分享前请确认材料里没有不想外发的内容。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.exportClassroomZip(context, course)
                    classroomZipTarget = null
                }) { Text("导出") }
            },
            dismissButton = {
                TextButton(onClick = { classroomZipTarget = null }) { Text("取消") }
            },
        )
    }

    deleteTarget?.let { course ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除课程") },
            text = { Text("确定删除「${course.title}」吗？此操作不可恢复。") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteCourse(course.id)
                    deleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }
}

/** Export helpers shared by the home grid and settings. */
fun exportCourseZip(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
) {
    scope.launch {
        val bytes = withContext(Dispatchers.Default) {
            runCatching { ZipExporter.export(course) }.getOrNull()
        }
        val ok = bytes != null && shareExportFile(
            context, safeFileName(course.title) + ".zip", bytes, "application/zip",
        )
        if (!ok) viewModel.showMessage("导出 ZIP 失败")
    }
}

fun exportCoursePptx(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
) {
    scope.launch {
        val bytes = withContext(Dispatchers.Default) {
            runCatching { PptxExporter.export(course) }.getOrNull()
        }
        val ok = bytes != null && shareExportFile(
            context,
            safeFileName(course.title) + ".pptx",
            bytes,
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        )
        if (!ok) viewModel.showMessage("导出 PPTX 失败")
    }
}

/** Markdown/JSON serialization off the main thread (large courses janked). */
fun exportCourseText(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
    markdown: Boolean,
) {
    scope.launch {
        val text = withContext(Dispatchers.Default) {
            runCatching {
                if (markdown) Exporter.toMarkdown(course) else Exporter.toJson(course)
            }.getOrNull()
        }
        if (text.isNullOrBlank()) {
            viewModel.showMessage(if (markdown) "导出 Markdown 失败" else "导出 JSON 失败")
        } else {
            shareText(context, course.title, text)
        }
    }
}

/** Render + share the after-class report PNG off the main thread. */
fun shareReportImage(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
    attempts: List<AttemptRecord>,
) {
    scope.launch {
        val data = ReportImage.buildData(course, attempts)
        val bytes = withContext(Dispatchers.Default) {
            runCatching { ReportImage.renderPng(data) }.getOrNull()
        }
        val ok = bytes != null && bytes.isNotEmpty() && shareExportFile(
            context, ReportImage.fileName(data), bytes, "image/png",
        )
        if (!ok) viewModel.showMessage("生成课后报告图失败")
    }
}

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
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        border = BorderStroke(1.dp, cognaraTokens().divider),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = CardDefaults.cardColors(containerColor = cognaraTokens().card),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "打开课程「${course.title}」，${course.scenes.size} 个场景" +
                if (course.completed) "，已完成" else ""
        },
    ) {
        Column {
            CourseCover(course, height = 86.dp)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        course.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                    )
                    Box {
                        IconAction("list", "更多") { menuOpen = true }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("复制课堂分享码") },
                                onClick = { menuOpen = false; onCopyShareCode() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出分享码文件") },
                                onClick = { menuOpen = false; onExportShareCode() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出离线 HTML") },
                                onClick = { menuOpen = false; onExportHtml() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 MP4 视频（语音讲解）") },
                                onClick = { menuOpen = false; onExportVideo() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出课堂 ZIP（含材料与记录）") },
                                onClick = { menuOpen = false; onExportClassroomZip() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 ZIP 课程包") },
                                onClick = { menuOpen = false; onExportZip() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 PPTX 幻灯片") },
                                onClick = { menuOpen = false; onExportPptx() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 Markdown") },
                                onClick = { menuOpen = false; onExportMarkdown() },
                            )
                            DropdownMenuItem(
                                text = { Text("导出 JSON") },
                                onClick = { menuOpen = false; onExportJson() },
                            )
                            DropdownMenuItem(
                                text = { Text("删除课程") },
                                onClick = { menuOpen = false; onDelete() },
                            )
                        }
                    }
                }
                if (course.summary.isNotBlank()) {
                    Text(
                        course.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SourceTag(course.source)
                    Text(
                        "${course.scenes.size} 个场景",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (course.mastery > 0) {
                        Text(
                            "掌握 ${course.mastery}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (course.scenes.isNotEmpty()) {
                    val progress = if (course.completed) {
                        1f
                    } else {
                        (course.progressScene + 1).toFloat() / course.scenes.size
                    }
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text(
                        when {
                            course.completed -> "已学完 · 点卡片复习"
                            course.progressScene > 0 ->
                                "学到第 ${course.progressScene + 1} / ${course.scenes.size} 个场景"
                            else -> "点卡片开始上课"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun SourceTag(source: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            source,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/* ---------------- 创建课堂（经典一键 / Agent 工作台） ---------------- */

@Composable
fun CreateScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onGoSettings: () -> Unit,
    initialTopic: String = "",
    initialEntry: String = "",
    prefillKey: Int = 0,
) {
    val outline by viewModel.outline.collectAsState()
    val outlineFromModel by viewModel.outlineFromModel.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val generating by viewModel.generating.collectAsState()
    val streamPreview by viewModel.streamPreview.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val researchNote by viewModel.researchNote.collectAsState()
    val generationSteps by viewModel.generationSteps.collectAsState()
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
    // Opt-in web research before generation; off by default.
    var useResearch by rememberSaveable { mutableStateOf(false) }
    var showKnowledgeScreen by remember { mutableStateOf(false) }
    var selectedDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val materialFocus = remember { FocusRequester() }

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
                        viewModel.showMessage("已导入「$name」，内容已填入学习材料并存入知识库")
                    } else {
                        viewModel.showMessage(
                            "已把「$name」存入知识库。二进制/图片文件无法直接当材料文本，" +
                                "图片可在知识库离线 OCR 识别，也可粘贴文字材料",
                        )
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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("创建课堂", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
            Text(
                "两种方式：经典一键两段式生成，或在 Agent 工作台里聊出大纲。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(0 to ("spark" to "经典一键"), 1 to ("chat" to "Agent 工作台")).forEach { (value, pair) ->
                val selected = mode == value
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        )
                        .clickable { mode = value }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CognaraIcon(
                        pair.first,
                        size = 17.dp,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        pair.second,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        if (!hasKey) {
            Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "尚未配置 API Key",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        "现在生成会使用本地模板（结构完整，但不是模型内容）。填入 DeepSeek 等模型的 Key 后，课堂由模型按主题实时生成。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    OutlinedButton(onClick = onGoSettings) { Text("去设置模型") }
                }
            }
        }

        if (mode == 1) {
            WorkbenchPanel(
                viewModel = viewModel,
                materialProvider = { effectiveMaterial },
                onUseTopic = { text ->
                    if (text.isNotBlank()) topic = text.take(120)
                    mode = 0
                },
            )
        }

        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it },
            label = { Text("一句话主题") },
            placeholder = { Text("例如：光合作用的原理与影响因素") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("二次函数", "光合作用", "牛顿第二定律", "文言文《陋室铭》", "英语过去时").forEach { example ->
                FilterChip(
                        selected = topic == example,
                        onClick = { topic = example },
                        label = { Text(example, maxLines = 1, softWrap = false) },
                    )
            }
        }

        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { fileLauncher.launch(arrayOf("*/*")) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                CognaraIcon("upload", size = 16.dp)
                Spacer(Modifier.width(4.dp))
                Text("导入文件", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { showLinkRow = !showLinkRow },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                CognaraIcon("link", size = 16.dp)
                Spacer(Modifier.width(4.dp))
                Text("导入链接", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { showKnowledge = !showKnowledge },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                CognaraIcon("at", size = 16.dp)
                Spacer(Modifier.width(4.dp))
                Text("引用资料", maxLines = 1, softWrap = false)
            }
        }

        if (showLinkRow) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = linkUrl,
                    onValueChange = { linkUrl = it },
                    label = { Text("网页链接 https://…") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        viewModel.importUrl(linkUrl.trim(), "创建导入")
                        linkUrl = ""
                        showKnowledge = true
                        viewModel.showMessage("链接已提交导入，完成后在下方 @引用它")
                    },
                    enabled = linkUrl.isNotBlank(),
                ) { Text("导入") }
            }
        }

        if (showKnowledge) {
            Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Box(Modifier.padding(16.dp)) {
                    KnowledgePicker(
                        docs = docs,
                        selectedIds = selectedDocIds,
                        onToggle = { id ->
                            selectedDocIds = if (id in selectedDocIds) {
                                selectedDocIds - id
                            } else {
                                selectedDocIds + id
                            }
                        },
                        onOpenKnowledge = { showKnowledgeScreen = true },
                    )
                }
            }
        }

        Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchRow(
                    "联网调研",
                    "生成前先联网搜索主题，资料会拼入学习材料并标注来源；搜不到时自动降级为仅用你的材料",
                    useResearch,
                ) { value -> useResearch = value }
                if (useResearch && topic.isBlank()) {
                    Text(
                        "先填上方主题，联网调研才会搜索；主题为空时本次会跳过调研。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                researchNote?.let { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        OutlinedTextField(
            value = material,
            onValueChange = { material = it },
            label = { Text("学习材料（可选，粘贴课文/笔记）") },
            placeholder = { Text("把材料粘贴进来，生成会围绕材料展开") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth().focusRequester(materialFocus),
        )

        Button(
            onClick = { viewModel.generateOutline(topic, effectiveMaterial, useResearch) },
            enabled = busy == null && !generating,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy != null || generating) {
                CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
            } else {
                CognaraIcon("spark", size = 18.dp, tint = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
            }
            Text(busy ?: "第一步：生成大纲")
        }

        if (busy != null || generating) {
            GenerationControls(viewModel)
        }

        GenerationChecklistCard(generationSteps)
        GenerationFailureCard(viewModel)

        if (streamPreview.isNotBlank()) {
            Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon("wand", size = 16.dp, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("生成流预览", style = MaterialTheme.typography.labelLarge)
                    }
                    Text(
                        streamPreview,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 6,
                    )
                }
            }
        }

        outline?.let { current ->
            Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(current.title, style = MaterialTheme.typography.titleLarge)
                        if (current.summary.isNotBlank()) {
                            Text(
                                current.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SourceTag(if (outlineFromModel) "模型大纲" else "本地模板大纲")
                    }
                    Text(
                        "场景卡片可改标题、点类型徽标切换类型、排序或删除；生成时已在生成流中出现的场景会点亮。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    current.items.forEachIndexed { index, item ->
                        val lit = streamPreview.isNotBlank() &&
                            item.title.length >= 2 &&
                            streamPreview.contains(item.title.take(6))
                        val generatingThis = (busy != null || generating) && !lit &&
                            current.items.take(index).all {
                                streamPreview.contains(it.title.take(6))
                            }
                        Box(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(
                                    when {
                                        lit -> MaterialTheme.colorScheme.primaryContainer
                                        generatingThis -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                )
                                .padding(8.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${index + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(Modifier.weight(1f)) {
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
                                    when {
                                        lit -> CognaraIcon(
                                            "check",
                                            size = 20.dp,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                        generatingThis -> CircularProgressIndicator(Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    Text("添加场景（选择类型）", style = MaterialTheme.typography.labelLarge)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SceneType.entries.forEach { type ->
                            OutlinedButton(
                                onClick = {
                                    val items = current.items + OutlineItem(
                                        type = type,
                                        title = "新${type.label}",
                                        goal = "补充讲解",
                                    )
                                    viewModel.setOutline(current.copy(items = items))
                                },
                            ) {
                                CognaraIcon(sceneTypeIcon(type), size = 16.dp)
                                Spacer(Modifier.width(4.dp))
                                Text(type.label, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.generateCourse(
                                topic, effectiveMaterial, current, useResearch,
                                onDone = { course -> onOpenCourse(course) },
                            )
                        },
                        enabled = busy == null && !generating && current.items.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CognaraIcon("classroom", size = 18.dp, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("第二步：生成整节课堂（${current.items.size} 个场景）")
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

fun sceneTypeIcon(type: SceneType): String = when (type.name) {
    "QUIZ" -> "quiz"
    "SIM" -> "sim"
    "PBL" -> "pbl"
    "MINDMAP" -> "mind"
    "CODE" -> "code"
    "GAME" -> "game"
    else -> "classroom"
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
    var title by remember(item.id) { mutableStateOf(item.title) }
    var typeMenuOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Row 1: scene type + reorder/delete. Row 2: the title field gets
        // the full width, so titles never crush into single characters.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable(enabled = onTypeChange != null) { typeMenuOpen = true }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CognaraIcon(
                        sceneTypeIcon(item.type),
                        size = 16.dp,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        item.type.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                    if (onTypeChange != null) {
                        CognaraIcon(
                            "down",
                            size = 12.dp,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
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
            if (canUp) IconAction("up", "上移") { onMove(-1) }
            if (canDown) IconAction("down", "下移") { onMove(1) }
            IconAction("trash", "删除场景") { onDelete() }
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it; onTitleChange(it) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        if (item.goal.isNotBlank()) {
            Text(
                item.goal,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/* ---------------- 复习 ---------------- */

/** Consecutive study days ending today (or yesterday), from attempt dates. */
fun studyStreakDays(attemptTimes: List<Long>): Int {
    if (attemptTimes.isEmpty()) return 0
    fun dayKey(time: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = time
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
    val days = attemptTimes.map { dayKey(it) }.toSet()
    // Step by calendar days, not fixed 24h: across a DST transition a fixed
    // step lands at 23:00/01:00 and the day key stops matching.
    val cursor = Calendar.getInstance()
    cursor.timeInMillis = dayKey(System.currentTimeMillis())
    if (cursor.timeInMillis !in days) {
        cursor.add(Calendar.DAY_OF_YEAR, -1)
        if (cursor.timeInMillis !in days) return 0
    }
    var streak = 0
    while (cursor.timeInMillis in days) {
        streak++
        cursor.add(Calendar.DAY_OF_YEAR, -1)
    }
    return streak
}

@Composable
fun ReviewScreen(viewModel: CognaraViewModel, onOpenCourse: (Course) -> Unit) {
    val attempts by viewModel.attempts.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showKnowledge by remember { mutableStateOf(false) }

    if (showKnowledge) {
        KnowledgeScreen(viewModel = viewModel, onBack = { showKnowledge = false })
        return
    }

    // Aggregates remembered: recomposition (scroll, dialogs) must not
    // re-scan the full attempt history every frame.
    val totalQuestions = remember(attempts) { attempts.sumOf { it.total } }
    val totalCorrect = remember(attempts) { attempts.sumOf { it.correct } }
    val accuracy = if (totalQuestions > 0) totalCorrect * 100 / totalQuestions else 0
    val totalStudySeconds = remember(courses) { courses.sumOf { it.studySeconds } }
    val streak = remember(attempts) { studyStreakDays(attempts.map { it.at }) }
    var visibleAttempts by remember { mutableStateOf(50) }
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    // Wrong-question book: latest imperfect attempt per course+scene.
    // Remembered so scrolling/recomposition does not regroup every time.
    val wrongBook = remember(attempts) {
        attempts
            .filter { it.total > 0 && it.correct < it.total }
            .groupBy { it.courseId + "|" + it.sceneTitle }
            .map { (_, group) -> group.maxByOrNull { it.at }!! }
            .sortedByDescending { it.at }
    }
    val reportCourse = remember(courses) {
        courses
            .filter { it.completed }
            .maxByOrNull { it.updatedAt }
            ?: courses.maxByOrNull { it.updatedAt }
    }
    val latestAttempt = remember(attempts) { attempts.maxByOrNull { it.at } }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("复习", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "错题本、掌握度、学习时长与课后报告都在这里。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("连续学习", "$streak 天", Modifier.weight(1f))
                StatCard("总正确率", "$accuracy%", Modifier.weight(1f))
                StatCard("累计时长", formatStudyDuration(totalStudySeconds), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("作答次数", "${attempts.size}", Modifier.weight(1f))
                StatCard("累计题数", "$totalQuestions", Modifier.weight(1f))
                StatCard("完成课程", "${courses.count { it.completed }} 门", Modifier.weight(1f))
            }
        }

        item {
            Card(
                border = BorderStroke(1.dp, cognaraTokens().divider),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(16.dp),
                onClick = { showKnowledge = true },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "打开知识库，当前档案 ${docs.size} 份资料"
                },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                            .background(cognaraHeroBrush()),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon("library", size = 26.dp, tint = cognaraTokens().onHero)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("知识库", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (docs.isEmpty()) {
                                "导入课文、笔记、链接，创建课堂时 @引用"
                            } else {
                                "${docs.size} 份资料 · ${docs.map { it.folder }.distinct().size} 个文件夹"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    CognaraIcon("next", size = 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (reportCourse != null) {
            item { SectionHeader("课后报告", "target") }
            item {
                Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column {
                        CourseCover(reportCourse, height = 76.dp)
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    reportCourse.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                )
                                SourceTag(if (reportCourse.completed) "已完成" else "进行中")
                            }
                            Text(
                                "场景 ${reportCourse.scenes.size} 个 · 学到第 " +
                                    "${(reportCourse.progressScene + 1).coerceAtMost(maxOf(reportCourse.scenes.size, 1))} 个 · " +
                                    "本课时长 ${formatStudyDuration(reportCourse.studySeconds)}" +
                                    if (reportCourse.mastery > 0) " · 掌握度 ${reportCourse.mastery}%" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (latestAttempt != null) {
                                Text(
                                    "最近一次测验：「${latestAttempt.sceneTitle}」" +
                                        "${latestAttempt.correct} / ${latestAttempt.total}，" +
                                        dateFormat.format(Date(latestAttempt.at)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { onOpenCourse(reportCourse) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    CognaraIcon("play", size = 16.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (reportCourse.completed) "再学一遍" else "继续这节课")
                                }
                                Button(
                                    onClick = {
                                        shareReportImage(
                                            context, scope, viewModel, reportCourse, attempts,
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    CognaraIcon(
                                        "upload", size = 16.dp,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("分享报告图")
                                }
                            }
                        }
                    }
                }
            }
        }

        item { SectionHeader("错题本", "quiz") }
        if (wrongBook.isEmpty()) {
            item {
                Text(
                    if (attempts.isEmpty()) {
                        "还没有作答记录。完成课堂测验或游戏后，答错的场景会出现在这里。"
                    } else {
                        "太棒了，暂时没有错题。保持这个状态！"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(wrongBook, key = { "wrong-" + it.id }) { attempt ->
            val course = courses.firstOrNull { it.id == attempt.courseId }
            Card(
                border = BorderStroke(1.dp, cognaraTokens().divider),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(16.dp),
                onClick = { course?.let(onOpenCourse) },
                enabled = course != null,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "错题：${attempt.sceneTitle}，答对 ${attempt.correct} / ${attempt.total}" +
                        if (course != null) "，点按去重练" else ""
                },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon("quiz", size = 22.dp, tint = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(attempt.sceneTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(
                            "${attempt.courseTitle} · 答对 ${attempt.correct} / ${attempt.total}，" +
                                "还差 ${attempt.total - attempt.correct} 题 · ${dateFormat.format(Date(attempt.at))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (course != null) {
                        Text(
                            "去重练",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        item { Text("课程掌握度", style = MaterialTheme.typography.titleLarge) }
        items(courses, key = { "mastery-" + it.id }) { course ->
            Card(
                border = BorderStroke(1.dp, cognaraTokens().divider),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                shape = RoundedCornerShape(16.dp),
                onClick = { onOpenCourse(course) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "打开课程「${course.title}」" +
                        if (course.mastery > 0) "，掌握度 ${course.mastery}%" else "，未测验"
                },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(14.dp).clip(CircleShape)
                                .background(coverBrush(course.coverSeed)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(course.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(
                            if (course.mastery > 0) "${course.mastery}%" else "未测验",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { course.mastery / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "学习时长 ${formatStudyDuration(course.studySeconds)}" +
                                if (course.completed) " · 已完成" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                shareReportImage(context, scope, viewModel, course, attempts)
                            },
                        ) { Text("分享报告图") }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("作答记录", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (attempts.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearAttempts() }) { Text("清空记录") }
                }
            }
        }
        if (attempts.isEmpty()) {
            item {
                Text(
                    "还没有作答记录。进入任意课堂完成测验，这里会出现成绩与解析线索。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(attempts.take(visibleAttempts), key = { it.id }) { attempt ->
            Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(
                                if (attempt.total > 0 && attempt.correct == attempt.total) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon(
                            if (attempt.total > 0 && attempt.correct == attempt.total) "check" else "quiz",
                            size = 22.dp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(attempt.courseTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        Text(
                            "${attempt.sceneTitle} · ${dateFormat.format(Date(attempt.at))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "${attempt.correct} / ${attempt.total}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (attempts.size > visibleAttempts) {
            item {
                OutlinedButton(
                    onClick = { visibleAttempts += 50 },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("加载更多作答记录（已显示 $visibleAttempts / ${attempts.size}）") }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
internal fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        border = BorderStroke(1.dp, cognaraTokens().divider),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

/* ---------------- 我的 / 设置 ---------------- */

@Composable
fun SettingsScreen(viewModel: CognaraViewModel) {
    val settings by viewModel.settings.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val usage by viewModel.usage.collectAsState()
    val connectionTest by viewModel.connectionTest.collectAsState()
    val docs by viewModel.docs.collectAsState()
    var classroomZipTarget by remember { mutableStateOf<Course?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var baseUrl by remember(settings.providerId) { mutableStateOf(settings.baseUrl) }
    var model by remember(settings.providerId) { mutableStateOf(settings.model) }
    var outlineModel by remember(settings.outlineModel) { mutableStateOf(settings.outlineModel) }
    var sceneModel by remember(settings.sceneModel) { mutableStateOf(settings.sceneModel) }
    var discussionModel by remember(settings.discussionModel) { mutableStateOf(settings.discussionModel) }
    var apiKeyInput by remember { mutableStateOf("") }
    var showValidation by remember { mutableStateOf(false) }
    var teacherName by remember(settings.teacherName) { mutableStateOf(settings.teacherName) }
    var ttsRate by remember(settings.ttsRate) { mutableStateOf(settings.ttsRate) }
    var ttsPitch by remember(settings.ttsPitch) { mutableStateOf(settings.ttsPitch) }

    val importZipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = readUriBytes(context, uri)
                if (bytes != null) viewModel.importCourseZip(bytes)
                else viewModel.showMessage("导入失败：读不到文件内容")
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("我的", style = MaterialTheme.typography.headlineMedium)
            Text(
                "模型、课堂、语音、外观与数据，分类设置。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ProfileManagerSection(viewModel)

        SyncSettingsSection(viewModel)

        SettingsSection("模型（BYOK）", "spark") {
            Text(
                "选择服务商预设，或填任意 OpenAI 兼容接口。API Key 用 Android Keystore 加密保存在本机。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Providers.all.forEach { preset ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (settings.providerId == preset.id) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            },
                        )
                        .semantics {
                            contentDescription = "选择服务商 ${preset.name}" +
                                if (settings.providerId == preset.id) "，当前已选" else ""
                            role = Role.Button
                            selected = settings.providerId == preset.id
                        }
                        .clickable {
                            baseUrl = preset.baseUrl
                            model = preset.defaultModel
                            viewModel.updateSettings {
                                it.copy(
                                    providerId = preset.id,
                                    baseUrl = preset.baseUrl,
                                    model = preset.defaultModel,
                                )
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            preset.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (settings.providerId == preset.id) {
                        CognaraIcon("check", size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            val baseUrlError = ModelConfigValidator.validateBaseUrl(baseUrl)
            val modelError = ModelConfigValidator.validateModel(model)
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("接口地址 Base URL") },
                singleLine = true,
                isError = baseUrlError != null && (showValidation || baseUrl.isNotBlank()),
                supportingText = {
                    if (baseUrlError != null && (showValidation || baseUrl.isNotBlank())) {
                        Text(baseUrlError)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("主模型名称") },
                singleLine = true,
                isError = modelError != null && (showValidation || model.isNotBlank()),
                supportingText = {
                    if (modelError != null && (showValidation || model.isNotBlank())) {
                        Text(modelError)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        showValidation = true
                        val error = ModelConfigValidator.validate(baseUrl, model)
                        if (error != null) {
                            viewModel.showMessage("模型配置没保存：$error")
                        } else {
                            viewModel.updateSettings {
                                it.copy(baseUrl = baseUrl.trim(), model = model.trim())
                            }
                            viewModel.showMessage("模型配置已保存")
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("保存模型配置") }
                OutlinedButton(
                    onClick = {
                        showValidation = true
                        viewModel.testModelConnection(baseUrl, model, apiKeyInput)
                    },
                    enabled = !connectionTest.testing,
                    modifier = Modifier.weight(1f),
                ) {
                    if (connectionTest.testing) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("测试中…")
                    } else {
                        CognaraIcon("check", size = 16.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("测试连接")
                    }
                }
            }
            connectionTest.result?.let { result ->
                Text(
                    result.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (result.ok) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            Text(
                "测试连接会用上方地址、模型和 Key（刚填未保存的也算）发一个最小请求，" +
                    "只测可用性，不生成课堂内容。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text(if (hasKey) "API Key（已保存，填新值可更换）" else "API Key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        viewModel.setApiKey(apiKeyInput.trim())
                        apiKeyInput = ""
                    },
                    enabled = apiKeyInput.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text("加密保存 Key") }
                if (hasKey) {
                    OutlinedButton(
                        onClick = { viewModel.setApiKey("") },
                        modifier = Modifier.weight(1f),
                    ) { Text("清除 Key") }
                }
            }
        }

        SettingsSection("模型用量（估算）", "target") {
            Text(
                "请求次数为实际计数；token 按字符数粗估（中文约 1 字 1 token、" +
                    "英文约 4 字符 1 token），与服务商账单会有出入，仅供参考。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("请求次数", "${usage.requests}", Modifier.weight(1f))
                StatCard("输入 token（估）", "${usage.inputTokens}", Modifier.weight(1f))
                StatCard("输出 token（估）", "${usage.outputTokens}", Modifier.weight(1f))
            }
            Text(
                "合计约 ${usage.totalTokens} token（估算）",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                onClick = { viewModel.clearUsage() },
                enabled = usage.requests > 0,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("清零用量统计") }
        }

        SettingsSection("模型按步骤路由", "target") {
            Text(
                "大纲规划、场景生成、同学讨论可以各用一个模型（同一服务商下填模型名）。留空则用上面的主模型。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = outlineModel,
                onValueChange = { outlineModel = it },
                label = { Text("大纲模型（留空用主模型）") },
                placeholder = { Text(settings.model) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = sceneModel,
                onValueChange = { sceneModel = it },
                label = { Text("场景生成模型（留空用主模型）") },
                placeholder = { Text(settings.model) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = discussionModel,
                onValueChange = { discussionModel = it },
                label = { Text("讨论模型（留空用主模型）") },
                placeholder = { Text(settings.model) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    viewModel.updateSettings {
                        it.copy(
                            outlineModel = outlineModel.trim(),
                            sceneModel = sceneModel.trim(),
                            discussionModel = discussionModel.trim(),
                        )
                    }
                    viewModel.showMessage("步骤模型路由已保存")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存路由设置") }
        }

        SettingsSection("课堂", "classroom") {
            OutlinedTextField(
                value = teacherName,
                onValueChange = { teacherName = it },
                label = { Text("AI 老师名字") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    viewModel.updateSettings {
                        it.copy(teacherName = teacherName.trim().ifBlank { "林老师" })
                    }
                    viewModel.showMessage("老师名字已保存")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存老师名字") }
            SwitchRow("AI 同学讨论", "小满、阿澈、团团参与课堂", settings.classmatesEnabled) { value ->
                viewModel.updateSettings { it.copy(classmatesEnabled = value) }
            }
            SwitchRow("老师字幕", "舞台下方显示讲解字幕条", settings.subtitleEnabled) { value ->
                viewModel.updateSettings { it.copy(subtitleEnabled = value) }
            }
            SwitchRow("沉浸全屏", "上课时隐藏系统状态栏与导航栏", settings.immersive) { value ->
                viewModel.updateSettings { it.copy(immersive = value) }
            }
            SwitchRow("聚光灯高亮", "播放时依次高亮要点", settings.spotlightEnabled) { value ->
                viewModel.updateSettings { it.copy(spotlightEnabled = value) }
            }
            SwitchRow("激光笔指示", "白板上的红色指示点", settings.laserEnabled) { value ->
                viewModel.updateSettings { it.copy(laserEnabled = value) }
            }
            SwitchRow("自动播放", "讲解完自动进入下一场景", settings.autoPlay) { value ->
                viewModel.updateSettings { it.copy(autoPlay = value) }
            }
            Text("默认播放倍速", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                    FilterChip(
                        selected = settings.playbackSpeed == speed,
                        onClick = { viewModel.updateSettings { it.copy(playbackSpeed = speed) } },
                        label = { Text("${speed}x") },
                    )
                }
            }
        }

        SettingsSection("语音", "voice") {
            SwitchRow("老师朗读（TTS）", "播放时朗读讲解稿", settings.ttsEnabled) { value ->
                viewModel.updateSettings { it.copy(ttsEnabled = value) }
            }
            Text("音色预设", style = MaterialTheme.typography.titleMedium)
            Text(
                "预设是音高 + 语速组合，应用到老师朗读与举手答疑；手动拖滑杆会切回「自定义」。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TtsVoicePresets.all.forEach { preset ->
                    FilterChip(
                        selected = settings.ttsVoicePreset == preset.id,
                        onClick = {
                            viewModel.updateSettings {
                                it.copy(
                                    ttsVoicePreset = preset.id,
                                    ttsRate = preset.rate,
                                    ttsPitch = preset.pitch,
                                )
                            }
                            viewModel.showMessage("已应用音色预设「${preset.label}」")
                        },
                        label = { Text(preset.label) },
                    )
                }
                FilterChip(
                    selected = settings.ttsVoicePreset == TtsVoicePresets.CUSTOM_ID,
                    onClick = {
                        viewModel.updateSettings {
                            it.copy(ttsVoicePreset = TtsVoicePresets.CUSTOM_ID)
                        }
                    },
                    label = { Text("自定义") },
                )
            }
            TtsVoicePresets.byId(settings.ttsVoicePreset)?.let { preset ->
                Text(
                    "${preset.label}：${preset.description}（语速 ${preset.rate}x · 音高 ${preset.pitch}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("语速 ${"%.1f".format(ttsRate)}x", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = ttsRate,
                onValueChange = { ttsRate = it },
                onValueChangeFinished = {
                    viewModel.updateSettings {
                        it.copy(ttsRate = ttsRate, ttsVoicePreset = TtsVoicePresets.CUSTOM_ID)
                    }
                },
                valueRange = 0.6f..1.6f,
                steps = 9,
            )
            Text("音高 ${"%.1f".format(ttsPitch)}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = ttsPitch,
                onValueChange = { ttsPitch = it },
                onValueChangeFinished = {
                    viewModel.updateSettings {
                        it.copy(ttsPitch = ttsPitch, ttsVoicePreset = TtsVoicePresets.CUSTOM_ID)
                    }
                },
                valueRange = 0.5f..2f,
                steps = 14,
            )
            Text(
                "语音提问使用系统语音识别，需要麦克风权限；无权限时课堂里会给出提示。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsSection("外观", "settings") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("SYSTEM" to "跟随系统", "LIGHT" to "浅色", "DARK" to "深色").forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.updateSettings { it.copy(themeMode = mode) } },
                        label = { Text(label, maxLines = 1, softWrap = false) },
                    )
                }
            }
            Text(
                "每套主题都含浅色与深色两版，上方开关决定用哪一版；" +
                    "状态栏图标按顶栏颜色自动切换明暗。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val systemDark = isSystemInDarkTheme()
            val previewDark = when (settings.themeMode) {
                "LIGHT" -> false
                "DARK" -> true
                else -> systemDark
            }
            ThemePresets.all.chunked(2).forEach { rowPresets ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowPresets.forEach { preset ->
                        ThemePresetCard(
                            preset = preset,
                            dark = previewDark,
                            selected = ThemePresets.byId(settings.themePresetId).id == preset.id,
                            onSelect = {
                                viewModel.updateSettings { it.copy(themePresetId = preset.id) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowPresets.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        SettingsSection("数据", "download") {
            Text(
                "以下导出只含当前档案的课程与记录，数据保存在本机，开 WebDAV 后可同步。" +
                    "离线 HTML 可在浏览器打开，MP4 带语音讲解（合成失败会降级无声并明说），课堂 ZIP 含材料与作答记录，PPTX 可在电脑上放映。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = { importZipLauncher.launch(arrayOf("application/zip", "*/*")) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                CognaraIcon("upload", size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("导入 ZIP 课程包")
            }
            if (courses.isNotEmpty()) {
                Text("导出单门课程", style = MaterialTheme.typography.titleMedium)
                courses.forEach { course ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(12.dp).clip(CircleShape)
                                .background(coverBrush(course.coverSeed)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            course.title,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        TextButton(onClick = { exportCourseZip(context, scope, viewModel, course) }) {
                            Text("ZIP")
                        }
                        TextButton(onClick = { exportCoursePptx(context, scope, viewModel, course) }) {
                            Text("PPTX")
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextButton(onClick = { viewModel.exportHtml(context, course) }) {
                            Text("离线 HTML")
                        }
                        TextButton(onClick = { viewModel.exportVideo(context, course) }) {
                            Text("MP4 视频（语音讲解）")
                        }
                        TextButton(onClick = { classroomZipTarget = course }) {
                            Text("课堂 ZIP（含材料与记录）")
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    // Serialize off the main thread; all courses can be large.
                    scope.launch {
                        val all = withContext(Dispatchers.Default) {
                            courses.joinToString("\n") { Exporter.toJson(it) }
                        }
                        shareText(context, "COGNARA 全部课程备份", all.ifBlank { "暂无课程" })
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                CognaraIcon("download", size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("备份导出当前档案课程 JSON（${courses.size} 门）")
            }
            OutlinedButton(
                onClick = { viewModel.clearAttempts() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("清空当前档案作答记录") }
        }

        SettingsSection("关于 COGNARA", "courses") {
            Text("COGNARA v0.7.0", style = MaterialTheme.typography.titleMedium)
            Text(
                "Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent。词根 cogn- 是「认知」。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "受清华大学 THU-MAIC 团队 OpenMAIC 多智能体互动课堂启发，界面与功能约七成相似、品牌与配色为 COGNARA 自有；" +
                    "幻灯片、测验、仿真、游戏、白板、讨论全部用 Jetpack Compose 原生渲染，不使用网页视图容器。" +
                    "OpenMAIC 以 MIT 协议开源，本项目同样 MIT。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
    }

    classroomZipTarget?.let { course ->
        AlertDialog(
            onDismissRequest = { classroomZipTarget = null },
            title = { Text("导出课堂 ZIP") },
            text = {
                Text(
                    "完整包会包含课程内容、本课作答记录，以及当前档案知识库里的全部 " +
                        "${docs.size} 份材料。分享前请确认材料里没有不想外发的内容。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.exportClassroomZip(context, course)
                    classroomZipTarget = null
                }) { Text("导出") }
            },
            dismissButton = {
                TextButton(onClick = { classroomZipTarget = null }) { Text("取消") }
            },
        )
    }
}

/**
 * 本地多档案管理：新建 / 切换 / 改名 / 删除（连带其课程、作答、知识库，
 * 删除前确认并显示数量）、档案级备份导出/导入、课堂分享码导入。
 * 全部在本机完成，没有服务端同步；备份/分享码导入都是独立副本。
 */
@Composable
internal fun ProfileManagerSection(viewModel: CognaraViewModel) {
    val profiles by viewModel.profiles.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val counts by viewModel.profileCounts.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var newProfileName by rememberSaveable { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<LearnerProfile?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<LearnerProfile?>(null) }
    var importText by rememberSaveable { mutableStateOf("") }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = readUriBytes(context, uri)
                val text = bytes?.let { runCatching { it.decodeToString() }.getOrNull() }
                if (text.isNullOrBlank()) {
                    viewModel.showMessage("导入失败：读不到文件内容")
                } else {
                    viewModel.importCourseJson(text)
                }
            }
        }
    }

    SettingsSection("本地档案", "users") {
        Text(
            "每个档案的课程、作答记录与知识库互相隔离，只保存在这台设备上，" +
                "没有账号；默认只存本机，可在下方开启 WebDAV 同步。" +
                "换设备或给别人也可用分享码 / 档案备份导入。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        profiles.forEach { profile ->
          key(profile.id) {
            val isActive = profile.id == activeProfile?.id
            val profileCounts = counts[profile.id]
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                    )
                    .semantics {
                        contentDescription = "档案 ${profile.name}" +
                            if (isActive) "，当前档案" else "，点按切换"
                        role = Role.Button
                        selected = isActive
                    }
                    .clickable(enabled = !isActive) { viewModel.switchProfile(profile.id) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ProfileAvatar(profile.name, profile.colorSeed, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                        if (isActive) {
                            Spacer(Modifier.width(8.dp))
                            SourceTag("当前档案")
                        }
                    }
                    Text(
                        "${profileCounts?.courses ?: 0} 门课程 · " +
                            "${profileCounts?.attempts ?: 0} 条作答 · " +
                            "${profileCounts?.docs ?: 0} 份知识库资料",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!isActive) {
                    TextButton(onClick = { viewModel.switchProfile(profile.id) }) {
                        Text("切换")
                    }
                }
                TextButton(onClick = {
                    renameTarget = profile
                    renameText = profile.name
                }) { Text("改名") }
                TextButton(
                    onClick = { deleteTarget = profile },
                    enabled = ProfileLogic.canDelete(profiles, profile.id),
                ) {
                    Text(
                        "删除",
                        color = if (ProfileLogic.canDelete(profiles, profile.id)) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
          }
        }
        if (profiles.size <= 1) {
            Text(
                "至少保留一个档案；新建第二个档案后才能删除旧的。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = newProfileName,
                onValueChange = { newProfileName = it },
                label = { Text("新档案昵称") },
                placeholder = { Text("如：小明 / 妈妈 / 备考") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    viewModel.createProfile(newProfileName)
                    newProfileName = ""
                },
                enabled = newProfileName.isNotBlank(),
            ) {
                CognaraIcon("create", size = 16.dp, tint = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text("新建并切换")
            }
        }
        OutlinedButton(
            onClick = {
                scope.launch {
                    val profileName = activeProfile?.name ?: "默认档案"
                    val bytes = withContext(Dispatchers.Default) {
                        viewModel.activeProfileBackupText().toByteArray(Charsets.UTF_8)
                    }
                    val ok = shareExportFile(
                        context,
                        "COGNARA档案备份-" + safeFileName(profileName) + ".json",
                        bytes,
                        "application/json",
                    )
                    if (!ok) viewModel.showMessage("导出档案备份失败")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            CognaraIcon("download", size = 18.dp)
            Spacer(Modifier.width(8.dp))
            Text("导出当前档案备份（课程 + 作答 + 知识库）")
        }
        Text(
            "导入分享码 / 备份",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "分享码会导入到当前档案；档案备份会新建一个档案（不覆盖现有数据）。" +
                "在首页课程卡菜单里可以复制某门课的分享码。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = importText,
            onValueChange = { importText = it },
            label = { Text("粘贴课堂分享码或档案备份") },
            placeholder = { Text("COGNARA-SHARE-v1.…") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    viewModel.importCourseJson(importText)
                    importText = ""
                },
                enabled = importText.isNotBlank(),
                modifier = Modifier.weight(1f),
            ) { Text("粘贴导入") }
            OutlinedButton(
                onClick = {
                    importFileLauncher.launch(
                        arrayOf("application/json", "text/plain", "*/*"),
                    )
                },
                modifier = Modifier.weight(1f),
            ) {
                CognaraIcon("upload", size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text("从文件导入")
            }
        }
    }

    renameTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("档案改名") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("昵称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameProfile(profile.id, renameText)
                        renameTarget = null
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            },
        )
    }

    deleteTarget?.let { profile ->
        val profileCounts = counts[profile.id]
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除档案「${profile.name}」") },
            text = {
                Text(
                    "将连带删除该档案的 ${profileCounts?.courses ?: 0} 门课程、" +
                        "${profileCounts?.attempts ?: 0} 条作答记录和 " +
                        "${profileCounts?.docs ?: 0} 份知识库资料，此操作不可恢复。" +
                        if (profile.id == activeProfile?.id) {
                            "这是当前档案，删除后会自动切换到其它档案。"
                        } else {
                            ""
                        },
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteProfile(profile.id)
                    deleteTarget = null
                }) { Text("删除档案及其数据") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
internal fun SettingsSection(title: String, icon: String, content: @Composable () -> Unit) {
    Card(
            border = BorderStroke(1.dp, cognaraTokens().divider),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon(icon, size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}

/**
 * One theme swatch: miniature chat preview (top bar strip, chat
 * background, in/out bubbles) in the preset's current brightness,
 * name + description below. Radio semantics; tap applies instantly.
 */
@Composable
internal fun ThemePresetCard(
    preset: ThemePreset,
    dark: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = if (dark) preset.dark else preset.light
    val tokens = palette.tokens
    Column(
        modifier
            .fillMaxHeight()
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    tokens.divider
                },
                shape = RoundedCornerShape(16.dp),
            )
            .background(tokens.card)
            .semantics {
                contentDescription = "主题 ${preset.label}：${preset.description}"
                role = Role.RadioButton
                this.selected = selected
            }
            .clickable { onSelect() },
    ) {
        // Top bar strip.
        Row(
            Modifier.fillMaxWidth().background(tokens.topBar)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(tokens.sendButton))
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.width(40.dp).height(8.dp).clip(RoundedCornerShape(4.dp))
                    .background(tokens.onTopBar.copy(alpha = 0.55f)),
            )
            Spacer(Modifier.weight(1f))
            if (selected) {
                CognaraIcon(
                    "check",
                    size = 18.dp,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // Chat preview with in/out bubbles.
        Column(
            Modifier.fillMaxWidth().background(tokens.chatBackground)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.width(64.dp).height(16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.bubbleIn),
            )
            Box(
                Modifier.align(Alignment.End).width(52.dp).height(16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.bubbleOut),
            )
        }
        Column(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                preset.label,
                style = MaterialTheme.typography.titleMedium,
                color = palette.scheme.onSurface,
                maxLines = 1,
            )
            Text(
                preset.description,
                style = MaterialTheme.typography.bodySmall,
                color = palette.scheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}
