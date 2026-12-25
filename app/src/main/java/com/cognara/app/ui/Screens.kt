package com.cognara.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import com.cognara.app.data.OutlineItem
import com.cognara.app.data.Providers
import com.cognara.app.data.SceneType
import com.cognara.app.engine.Exporter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ---------------- 课程库 ---------------- */

@Composable
fun CoursesScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onCreate: () -> Unit,
) {
    val courses by viewModel.courses.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deleteTarget by remember { mutableStateOf<Course?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
                    }.getOrNull()
                }
                if (text != null) viewModel.importCourseJson(text)
                else viewModel.showMessage("导入失败：读不到文件内容")
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("COGNARA", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "一句话生成一整节多智能体互动课堂，全部原生渲染。",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onCreate, modifier = Modifier.weight(1f)) {
                    CognaraIcon("spark", size = 18.dp, tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("新建课堂")
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.weight(1f),
                ) {
                    CognaraIcon("upload", size = 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("导入 JSON")
                }
            }
        }
        if (courses.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("还没有课程", style = MaterialTheme.typography.titleLarge)
                        Text("点「新建课堂」，输入一句话主题即可生成；或先体验内置示例课。")
                    }
                }
            }
        }
        items(courses, key = { it.id }) { course ->
            CourseCard(
                course = course,
                onOpen = { onOpenCourse(course) },
                onDelete = { deleteTarget = course },
                onExportMarkdown = { shareText(context, course.title, Exporter.toMarkdown(course)) },
                onExportJson = { shareText(context, course.title, Exporter.toJson(course)) },
            )
        }
        item { Spacer(Modifier.height(12.dp)) }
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

@Composable
fun CourseCard(
    course: Course,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportJson: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth().clickable { onOpen() },
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(course.title, style = MaterialTheme.typography.titleLarge)
                    if (course.summary.isNotBlank()) {
                        Text(
                            course.summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                }
                Box {
                    IconAction("list", "更多") { menuOpen = true }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("导出 Markdown") }, onClick = { menuOpen = false; onExportMarkdown() })
                        DropdownMenuItem(text = { Text("导出 JSON") }, onClick = { menuOpen = false; onExportJson() })
                        DropdownMenuItem(text = { Text("删除课程") }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceTag(course.source)
                Text(
                    "${course.scenes.size} 个场景",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (course.mastery > 0) {
                    Text(
                        "掌握度 ${course.mastery}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (course.scenes.isNotEmpty()) {
                val progress = (course.progressScene + 1).toFloat() / course.scenes.size
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Text(
                    "学到第 ${course.progressScene + 1} / ${course.scenes.size} 个场景，点卡片继续上课",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                course.scenes.map { it.type }.distinct().take(6).forEach { type ->
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(type.label, style = MaterialTheme.typography.bodySmall)
                    }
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
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(
            source,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/* ---------------- 创建课堂 ---------------- */

@Composable
fun CreateScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onGoSettings: () -> Unit,
) {
    val outline by viewModel.outline.collectAsState()
    val outlineFromModel by viewModel.outlineFromModel.collectAsState()
    val busy by viewModel.busy.collectAsState()
    val streamPreview by viewModel.streamPreview.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()

    var topic by remember { mutableStateOf("") }
    var material by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("创建课堂", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
            Text(
                "两段式生成：先出大纲（可编辑），再逐场景生成幻灯片、仿真、测验与项目。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!hasKey) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it },
            label = { Text("一句话主题") },
            placeholder = { Text("例如：光合作用的原理与影响因素") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("二次函数", "光合作用", "牛顿第二定律", "文言文《陋室铭》").forEach { example ->
                FilterChip(selected = topic == example, onClick = { topic = example }, label = { Text(example) })
            }
        }
        OutlinedTextField(
            value = material,
            onValueChange = { material = it },
            label = { Text("学习材料（可选，粘贴课文/笔记）") },
            placeholder = { Text("把材料粘贴进来，生成会围绕材料展开") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = { viewModel.generateOutline(topic, material) },
            enabled = busy == null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy != null) {
                CircularProgressIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(10.dp))
            }
            Text(busy ?: "第一步：生成大纲")
        }

        if (streamPreview.isNotBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Text(
                    streamPreview,
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 6,
                )
            }
        }

        outline?.let { current ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(current.title, style = MaterialTheme.typography.titleLarge)
                            if (current.summary.isNotBlank()) {
                                Text(current.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        SourceTag(if (outlineFromModel) "模型大纲" else "本地模板大纲")
                    }
                    current.items.forEachIndexed { index, item ->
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
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val items = current.items + OutlineItem(
                                type = SceneType.SLIDE, title = "新场景", goal = "补充讲解",
                            )
                            viewModel.setOutline(current.copy(items = items))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CognaraIcon("create", size = 18.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("添加场景")
                    }
                    Button(
                        onClick = {
                            viewModel.generateCourse(topic, material, current) { course ->
                                onOpenCourse(course)
                            }
                        },
                        enabled = busy == null && current.items.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        CognaraIcon("classroom", size = 18.dp, tint = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("第二步：生成整节课堂")
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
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
) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text(item.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it; onTitleChange(it) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        if (canUp) IconAction("up", "上移") { onMove(-1) }
        if (canDown) IconAction("down", "下移") { onMove(1) }
        IconAction("trash", "删除场景") { onDelete() }
    }
    if (item.goal.isNotBlank()) {
        Text(
            item.goal,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/* ---------------- 复习 ---------------- */

@Composable
fun ReviewScreen(viewModel: CognaraViewModel, onOpenCourse: (Course) -> Unit) {
    val attempts by viewModel.attempts.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val totalQuestions = attempts.sumOf { it.total }
    val totalCorrect = attempts.sumOf { it.correct }
    val accuracy = if (totalQuestions > 0) totalCorrect * 100 / totalQuestions else 0
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("复习", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "测验记录、掌握度与错题线索都在这里。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("作答次数", "${attempts.size}", Modifier.weight(1f))
                StatCard("总正确率", "$accuracy%", Modifier.weight(1f))
                StatCard("累计题数", "$totalQuestions", Modifier.weight(1f))
            }
        }
        item { Text("课程掌握度", style = MaterialTheme.typography.titleLarge) }
        items(courses, key = { "mastery-" + it.id }) { course ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().clickable { onOpenCourse(course) },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(course.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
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
        items(attempts, key = { it.id }) { attempt ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(46.dp).clip(CircleShape)
                            .background(
                                if (attempt.total > 0 && attempt.correct == attempt.total) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else MaterialTheme.colorScheme.secondaryContainer,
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
                        Text(attempt.courseTitle, style = MaterialTheme.typography.titleMedium)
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
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
internal fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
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
    val context = LocalContext.current

    var baseUrl by remember(settings.providerId) { mutableStateOf(settings.baseUrl) }
    var model by remember(settings.providerId) { mutableStateOf(settings.model) }
    var apiKeyInput by remember { mutableStateOf("") }
    var teacherName by remember(settings.teacherName) { mutableStateOf(settings.teacherName) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("我的", style = MaterialTheme.typography.headlineMedium)
            Text(
                "模型、课堂、语音、外观与数据，分类设置。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsSection("模型（BYOK）", "spark") {
            Text("选择服务商预设，或填任意 OpenAI 兼容接口。API Key 用 Android Keystore 加密保存在本机。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Providers.all.forEach { preset ->
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (settings.providerId == preset.id) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        )
                        .clickable {
                            baseUrl = preset.baseUrl
                            model = preset.defaultModel
                            viewModel.updateSettings {
                                it.copy(providerId = preset.id, baseUrl = preset.baseUrl, model = preset.defaultModel)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.name, style = MaterialTheme.typography.titleMedium)
                        Text(preset.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (settings.providerId == preset.id) {
                        CognaraIcon("check", size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("接口地址 Base URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("模型名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    viewModel.updateSettings { it.copy(baseUrl = baseUrl.trim(), model = model.trim()) }
                    viewModel.showMessage("模型配置已保存")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存模型配置") }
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
                    viewModel.updateSettings { it.copy(teacherName = teacherName.trim().ifBlank { "林老师" }) }
                    viewModel.showMessage("老师名字已保存")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存老师名字") }
            SwitchRow("AI 同学讨论", "小满、阿澈、团团参与课堂", settings.classmatesEnabled) { value ->
                viewModel.updateSettings { it.copy(classmatesEnabled = value) }
            }
            SwitchRow("聚光灯高亮", "播放时依次高亮要点", settings.spotlightEnabled) { value ->
                viewModel.updateSettings { it.copy(spotlightEnabled = value) }
            }
            SwitchRow("激光笔指示", "白板上的红色指示点", settings.laserEnabled) { value ->
                viewModel.updateSettings { it.copy(laserEnabled = value) }
            }
            SwitchRow("自动播放", "播放时每 9 秒自动下一页", settings.autoPlay) { value ->
                viewModel.updateSettings { it.copy(autoPlay = value) }
            }
        }

        SettingsSection("语音", "voice") {
            SwitchRow("老师朗读（TTS）", "播放时朗读讲解稿", settings.ttsEnabled) { value ->
                viewModel.updateSettings { it.copy(ttsEnabled = value) }
            }
            Text("语速 ${"%.1f".format(settings.ttsRate)}x", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = settings.ttsRate,
                onValueChange = { value -> viewModel.updateSettings { it.copy(ttsRate = value) } },
                valueRange = 0.6f..1.6f,
                steps = 9,
            )
        }

        SettingsSection("外观", "settings") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("SYSTEM" to "跟随系统", "LIGHT" to "浅色", "DARK" to "深色").forEach { (mode, label) ->
                    FilterChip(
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.updateSettings { it.copy(themeMode = mode) } },
                        label = { Text(label) },
                    )
                }
            }
            Text(
                "亮色与深色各自纯净，状态栏图标随主题切换。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingsSection("数据", "download") {
            Text(
                "课程与记录只保存在本机。导出 JSON 可备份或迁移，导入在「课程」页。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    val all = courses.joinToString("\n") { Exporter.toJson(it) }
                    shareText(context, "COGNARA 全部课程备份", all.ifBlank { "暂无课程" })
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                CognaraIcon("download", size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text("备份导出全部课程（${courses.size} 门）")
            }
            OutlinedButton(
                onClick = { viewModel.clearAttempts() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("清空作答记录") }
        }

        SettingsSection("关于 COGNARA", "courses") {
            Text("COGNARA v0.1.0", style = MaterialTheme.typography.titleMedium)
            Text(
                "Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent。词根 cogn- 是「认知」。",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "清华大学 THU-MAIC 团队 OpenMAIC 多智能体互动课堂的 Kotlin 全原生移植：幻灯片、测验、仿真、白板、讨论全部用 Jetpack Compose 原生渲染，不使用网页视图容器。OpenMAIC 以 MIT 协议开源，本项目同样 MIT。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
internal fun SettingsSection(title: String, icon: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon(icon, size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
