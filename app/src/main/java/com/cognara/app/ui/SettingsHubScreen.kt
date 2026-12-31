package com.cognara.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.ProfileLogic
import com.cognara.app.data.Providers
import com.cognara.app.data.TtsVoicePresets
import com.cognara.app.engine.Exporter
import com.cognara.app.net.ModelConfigValidator
import kotlinx.coroutines.launch

/**
 * 「我的」设置中心（工作台式）：顶部品牌栏 + 分类胶囊切换，
 * 概览（档案 + 外观）/ 模型（BYOK + 路由 + 用量）/ 课堂与语音 / 档案与同步 / 数据。
 */
@Composable
fun SettingsScreen(viewModel: CognaraViewModel) {
    val t = cognaraTokens()
    val settings by viewModel.settings.collectAsState()
    val hasKey by viewModel.hasKey.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val usage by viewModel.usage.collectAsState()
    val connectionTest by viewModel.connectionTest.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    var classroomZipTarget by remember { mutableStateOf<Course?>(null) }
    var category by rememberSaveable { mutableStateOf("概览") }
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
        if (uri != null) viewModel.importCourseFromUri(uri)
    }
    var showClearConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = WorkbenchGutter).padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WorkbenchTopBar(
            title = "我的",
            subtitle = "${activeProfile?.name ?: "默认档案"} · ${courses.size} 门课程 · ${docs.size} 份资料",
        ) {
            ProfileAvatar(
                name = activeProfile?.name ?: "默认档案",
                colorSeed = activeProfile?.colorSeed ?: 0,
                size = 42.dp,
            )
        }

        // 分类胶囊（图标 + 标签，固定一行横向滚动，不换行不跳动）
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                "概览" to "grid",
                "模型" to "spark",
                "课堂" to "classroom",
                "档案与同步" to "users",
                "数据" to "data",
            ).forEach { (cat, icon) ->
                WorkbenchChip(label = cat, icon = icon, selected = category == cat) { category = cat }
            }
        }

        when (category) {
            "概览" -> {
                // 学习档案概览卡
                PaperCard(containerColor = t.accentSoft) {
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CognaraBrandMark(size = 48.dp, onDark = t.dark)
                            Spacer(Modifier.width(12.dp))
                            ProfileAvatar(
                                name = activeProfile?.name ?: "默认档案",
                                colorSeed = activeProfile?.colorSeed ?: 0,
                                size = 52.dp,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    activeProfile?.name ?: "默认档案",
                                    style = AtelierTheme.text.titleLarge,
                                    color = t.onAccentSoft,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "本地加密存储 · 可开启 WebDAV 多端同步",
                                    style = AtelierTheme.text.bodySmall,
                                    color = t.onAccentSoft.copy(alpha = 0.8f),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TintPill("${courses.size} 门课程", icon = "courses")
                            TintPill("${docs.size} 份资料", icon = "folder")
                            TintPill("${profiles.size} 个档案", icon = "users")
                            TintPill(if (hasKey) "模型已配置" else "本地模板模式", icon = "spark")
                        }
                    }
                }

                SettingsSection("外观", "settings") {
                    Text("明暗模式", style = AtelierTheme.text.titleSmall, color = t.ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("SYSTEM" to "跟随系统", "LIGHT" to "浅色", "DARK" to "深色").forEach { (mode, label) ->
                            AtelierSecondaryButton(
                                text = label,
                                onClick = { viewModel.updateSettings { it.copy(themeMode = mode) } },
                                active = settings.themeMode == mode,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    val systemDark = isSystemInDarkTheme()
                    val previewDark = when (settings.themeMode) {
                        "LIGHT" -> false
                        "DARK" -> true
                        else -> systemDark
                    }
                    Text("主题配色（含浅色与深色双版）", style = AtelierTheme.text.titleSmall, color = t.ink)
                    ThemePresets.all.chunked(2).forEach { rowPresets ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

                SettingsSection("课堂与语音速览", "voice") {
                    SwitchRow("老师朗读（TTS）", "播放时朗读讲解稿", settings.ttsEnabled) { value ->
                        viewModel.updateSettings { it.copy(ttsEnabled = value) }
                    }
                    SwitchRow("AI 同学讨论", "小满、阿澈、团团参与课堂", settings.classmatesEnabled) { value ->
                        viewModel.updateSettings { it.copy(classmatesEnabled = value) }
                    }
                    SwitchRow("老师字幕", "舞台下方显示讲解字幕条", settings.subtitleEnabled) { value ->
                        viewModel.updateSettings { it.copy(subtitleEnabled = value) }
                    }
                }

                SettingsSection("关于 COGNARA", "compass") {
                    Text("COGNARA · 星环 Atelier 界面", style = AtelierTheme.text.titleMedium, color = t.ink)
                    Text(
                        "Cognitive Orchestrated Guidance, Navigation & Adaptive Reasoning Agent。" +
                            "把一句话或一份材料变成互动课堂：幻灯片、仿真、白板、配对游戏与同学讨论全部由 Jetpack Compose 原生渲染。",
                        style = AtelierTheme.text.bodyMedium,
                        color = t.softInk,
                    )
                }
            }

            "模型" -> {
                SettingsSection("模型（BYOK）", "spark", subtitle = "API Key 使用 Android Keystore 加密保存在本机") {
                    Providers.all.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { preset ->
                                val selected = settings.providerId == preset.id
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) t.accentSoft else t.paper)
                                        .border(if (selected) 2.dp else 1.dp, if (selected) t.accent else t.hairline, RoundedCornerShape(14.dp))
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
                                        .padding(12.dp)
                                        .semantics {
                                            contentDescription = "选择服务商 ${preset.name}"
                                            role = Role.Button
                                            this.selected = selected
                                        },
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            preset.name.substringBefore("（"),
                                            style = AtelierTheme.text.titleSmall,
                                            color = t.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (selected) {
                                            Spacer(Modifier.weight(1f))
                                            CognaraIcon("check", size = 16.dp, tint = t.accent)
                                        }
                                    }
                                    Text(
                                        preset.defaultModel.ifBlank { "自定义模型" },
                                        style = AtelierTheme.text.bodySmall,
                                        color = t.softInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }

                    val baseUrlError = ModelConfigValidator.validateBaseUrl(baseUrl)
                    val modelError = ModelConfigValidator.validateModel(model)
                    AtelierTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = "接口地址 Base URL",
                        placeholder = "https://api.deepseek.com",
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        isError = baseUrlError != null && (showValidation || baseUrl.isNotBlank()),
                    )
                    if (baseUrlError != null && (showValidation || baseUrl.isNotBlank())) {
                        Text(baseUrlError, style = AtelierTheme.text.bodySmall, color = AtelierTheme.colors.error)
                    }
                    AtelierTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = "主模型名称",
                        placeholder = "deepseek-chat",
                        isError = modelError != null && (showValidation || model.isNotBlank()),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AtelierPrimaryButton(
                            text = "保存配置",
                            icon = "check",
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
                        )
                        AtelierSecondaryButton(
                            text = if (connectionTest.testing) "测试中…" else "测试连接",
                            icon = "link",
                            enabled = !connectionTest.testing,
                            onClick = {
                                showValidation = true
                                viewModel.testModelConnection(baseUrl, model, apiKeyInput)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    connectionTest.result?.let { result ->
                        Text(
                            result.message,
                            style = AtelierTheme.text.bodyMedium,
                            color = if (result.ok) t.accent else AtelierTheme.colors.error,
                        )
                    }
                    androidx.compose.material3.OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(if (hasKey) "API Key（已保存，填新值可更换）" else "API Key") },
                        placeholder = { Text("sk-…") },
                        leadingIcon = { CognaraIcon("key", size = 20.dp, tint = t.softInk) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(16.dp),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = t.card,
                            unfocusedContainerColor = t.card,
                            focusedTextColor = t.ink,
                            unfocusedTextColor = t.ink,
                            focusedBorderColor = t.accent,
                            unfocusedBorderColor = t.hairline,
                            focusedLabelColor = t.accent,
                            unfocusedLabelColor = t.softInk,
                            cursorColor = t.accent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AtelierPrimaryButton(
                            text = "加密保存 Key",
                            onClick = {
                                viewModel.setApiKey(apiKeyInput.trim())
                                apiKeyInput = ""
                            },
                            enabled = apiKeyInput.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                        if (hasKey) {
                            AtelierSecondaryButton(
                                text = "清除 Key",
                                onClick = { viewModel.setApiKey("") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                ReasoningSettingsSection(settings) { transform ->
                    viewModel.updateSettings(transform)
                }

                SettingsSection("模型按步骤路由", "target") {
                    Text("大纲、场景、讨论可各指定模型，留空则用主模型。", style = AtelierTheme.text.bodySmall, color = t.softInk)
                    AtelierTextField(outlineModel, { outlineModel = it }, settings.model, label = "大纲模型")
                    AtelierTextField(sceneModel, { sceneModel = it }, settings.model, label = "场景生成模型")
                    AtelierTextField(discussionModel, { discussionModel = it }, settings.model, label = "讨论模型")
                    AtelierPrimaryButton(
                        text = "保存路由设置",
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
                    )
                }

                SettingsSection("模型用量（估算）", "review") {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard("请求次数", "${usage.requests}", Modifier.weight(1f))
                        StatCard("输入 token", "${usage.inputTokens}", Modifier.weight(1f))
                        StatCard("输出 token", "${usage.outputTokens}", Modifier.weight(1f))
                    }
                    Text("合计约 ${usage.totalTokens} token（按字符粗估，仅供参考）", style = AtelierTheme.text.bodySmall, color = t.softInk)
                    AtelierSecondaryButton(
                        text = "清零用量统计",
                        onClick = { viewModel.clearUsage() },
                        enabled = usage.requests > 0,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            "课堂" -> {
                SettingsSection("课堂互动", "classroom") {
                    AtelierTextField(teacherName, { teacherName = it }, "林老师", label = "AI 老师名字", singleLine = true)
                    AtelierSecondaryButton(
                        text = "保存老师名字",
                        onClick = {
                            viewModel.updateSettings { it.copy(teacherName = teacherName.trim().ifBlank { "林老师" }) }
                            viewModel.showMessage("老师名字已保存")
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                    Text("默认播放倍速", style = AtelierTheme.text.titleSmall, color = t.ink)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                            AtelierSecondaryButton(
                                text = "${speed}x",
                                onClick = { viewModel.updateSettings { it.copy(playbackSpeed = speed) } },
                                active = settings.playbackSpeed == speed,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                SettingsSection("语音", "voice") {
                    SwitchRow("老师朗读（TTS）", "播放时朗读讲解稿", settings.ttsEnabled) { value ->
                        viewModel.updateSettings { it.copy(ttsEnabled = value) }
                    }
                    Text("音色预设", style = AtelierTheme.text.titleSmall, color = t.ink)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TtsVoicePresets.all.forEach { preset ->
                            AtelierSecondaryButton(
                                text = preset.label,
                                active = settings.ttsVoicePreset == preset.id,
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
                            )
                        }
                    }
                    Text("语速 ${"%.1f".format(ttsRate)}x", style = AtelierTheme.text.bodyMedium, color = t.ink)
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
                    Text("音高 ${"%.1f".format(ttsPitch)}", style = AtelierTheme.text.bodyMedium, color = t.ink)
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
                }
            }

            "档案与同步" -> {
                ProfileManagerSection(viewModel)
                SyncSettingsSection(viewModel)
            }

            "数据" -> {
                SettingsSection("数据导入与备份", "download") {
                    Text(
                        "数据保存在本机当前档案。离线 HTML 可在浏览器打开，MP4 带语音讲解，课堂 ZIP 含材料与作答记录。",
                        style = AtelierTheme.text.bodySmall,
                        color = t.softInk,
                    )
                    AtelierSecondaryButton(
                        text = "导入 ZIP 课程包",
                        icon = "upload",
                        onClick = { importZipLauncher.launch(arrayOf("application/zip", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    courses.forEach { course ->
                        PaperCard(containerColor = t.paper) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(course.title, style = AtelierTheme.text.titleSmall, color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${course.scenes.size} 个场景", style = AtelierTheme.text.bodySmall, color = t.softInk)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { exportCourseZip(context, scope, viewModel, course) }) { Text("ZIP") }
                                    TextButton(onClick = { exportCoursePptx(context, scope, viewModel, course) }) { Text("PPTX") }
                                    TextButton(onClick = { viewModel.exportHtml(context, course) }) { Text("HTML") }
                                    TextButton(onClick = { viewModel.exportVideo(context, course) }) { Text("MP4") }
                                    TextButton(onClick = { classroomZipTarget = course }) { Text("课堂包") }
                                }
                            }
                        }
                    }
                    AtelierSecondaryButton(
                        text = "备份当前档案全部课程 JSON（${courses.size} 门）",
                        icon = "download",
                        onClick = {
                            viewModel.exportBytes(
                                context,
                                "全部课程备份",
                                "COGNARA全部课程备份.json",
                                "application/json",
                            ) {
                                courses.joinToString("\n") { Exporter.toJson(it) }
                                    .ifBlank { "暂无课程" }
                                    .toByteArray(Charsets.UTF_8)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    AtelierSecondaryButton(
                        text = "清空当前档案作答记录",
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空作答记录") },
            text = {
                Text(
                    "确定清空当前档案的全部作答记录吗？" +
                        "错题本和正确率统计会一起清掉，此操作不可恢复。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showClearConfirm = false
                    viewModel.clearAttempts()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
        )
    }

    classroomZipTarget?.let { course ->
        AlertDialog(
            onDismissRequest = { classroomZipTarget = null },
            title = { Text("导出课堂 ZIP") },
            text = {
                Text(
                    "完整包会包含课程内容、本课作答记录，以及本课引用的 " +
                        "${course.materialDocIds.size} 份知识库材料（不是全部 ${docs.size} 份资料）。" +
                        "分享前请确认材料和记录里没有不想外发的内容。",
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

@Composable
internal fun ProfileManagerSection(viewModel: CognaraViewModel) {
    val t = cognaraTokens()
    val profiles by viewModel.profiles.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val counts by viewModel.profileCounts.collectAsState()
    val context = LocalContext.current
    var newProfileName by rememberSaveable { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<LearnerProfile?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<LearnerProfile?>(null) }
    var importText by rememberSaveable { mutableStateOf("") }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importCourseFromUri(uri)
    }

    SettingsSection("本地档案", "users", subtitle = "不同档案的课程、作答与知识库互相隔离") {
        profiles.forEach { profile ->
            key(profile.id) {
                val isActive = profile.id == activeProfile?.id
                PaperCard(
                    containerColor = if (isActive) t.accentSoft else t.paper,
                    onClick = if (!isActive) ({ viewModel.switchProfile(profile.id) }) else null,
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ProfileAvatar(profile.name, profile.colorSeed, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(profile.name, style = AtelierTheme.text.titleSmall, color = t.ink)
                                    if (isActive) {
                                        Spacer(Modifier.width(8.dp))
                                        SourceTag("当前档案")
                                    }
                                }
                                val pc = counts[profile.id]
                                Text(
                                    "${pc?.courses ?: 0} 门课 · ${pc?.attempts ?: 0} 次作答 · ${pc?.docs ?: 0} 份资料",
                                    style = AtelierTheme.text.bodySmall,
                                    color = t.softInk,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isActive) {
                                TextButton(onClick = { viewModel.switchProfile(profile.id) }) { Text("切换") }
                            }
                            TextButton(onClick = {
                                renameTarget = profile
                                renameText = profile.name
                            }) { Text("改名") }
                            TextButton(
                                onClick = { deleteTarget = profile },
                                enabled = ProfileLogic.canDelete(profiles, profile.id),
                            ) {
                                Text("删除", color = if (ProfileLogic.canDelete(profiles, profile.id)) {
                                    AtelierTheme.colors.error
                                } else t.softInk)
                            }
                        }
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AtelierTextField(
                value = newProfileName,
                onValueChange = { newProfileName = it },
                placeholder = "新档案昵称",
                modifier = Modifier.weight(1f),
            )
            AtelierPrimaryButton(
                text = "新建",
                enabled = newProfileName.isNotBlank(),
                onClick = {
                    viewModel.createProfile(newProfileName)
                    newProfileName = ""
                },
            )
        }
        AtelierSecondaryButton(
            text = "导出当前档案备份（课程 + 作答 + 知识库）",
            icon = "download",
            onClick = {
                val profileName = activeProfile?.name ?: "默认档案"
                viewModel.exportBytes(
                    context,
                    "档案备份",
                    "COGNARA档案备份-" + safeFileName(profileName) + ".json",
                    "application/json",
                ) {
                    viewModel.activeProfileBackupText().toByteArray(Charsets.UTF_8)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        AtelierTextField(
            value = importText,
            onValueChange = { importText = it },
            label = "粘贴课堂分享码或档案备份",
            placeholder = "COGNARA-SHARE-v1.…",
            minLines = 2,
            maxLines = 5,
            singleLine = false,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AtelierPrimaryButton(
                text = "粘贴导入",
                onClick = {
                    viewModel.importCourseJson(importText)
                    importText = ""
                },
                enabled = importText.isNotBlank(),
                modifier = Modifier.weight(1f),
            )
            AtelierSecondaryButton(
                text = "从文件导入",
                icon = "upload",
                onClick = { importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                modifier = Modifier.weight(1f),
            )
        }
    }

    renameTarget?.let { profile ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("档案改名") },
            text = {
                OutlinedTextFieldForDialog(renameText, { renameText = it })
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameProfile(profile.id, renameText)
                    renameTarget = null
                }, enabled = renameText.isNotBlank()) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } },
        )
    }

    deleteTarget?.let { profile ->
        val pc = counts[profile.id]
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除档案「${profile.name}」") },
            text = {
                Text("将连带删除 ${pc?.courses ?: 0} 门课程、${pc?.attempts ?: 0} 条作答和 ${pc?.docs ?: 0} 份资料，不可恢复。")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteProfile(profile.id)
                    deleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun OutlinedTextFieldForDialog(value: String, onChange: (String) -> Unit) {
    androidx.compose.material3.OutlinedTextField(value = value, onValueChange = onChange, singleLine = true)
}

@Composable
internal fun SettingsSection(
    title: String,
    icon: String,
    subtitle: String = "",
    content: @Composable () -> Unit,
) {
    val t = cognaraTokens()
    PaperCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AtelierIconTile(icon, size = 34.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(title, style = AtelierTheme.text.titleMedium, color = t.ink, maxLines = 1)
                }
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = AtelierTheme.text.bodySmall, color = t.softInk)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.hairline))
            content()
        }
    }
}

@Composable
internal fun ThemePresetCard(
    preset: ThemePreset,
    dark: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = cognaraTokens()
    val palette = if (dark) preset.dark else preset.light
    val tokens = palette.tokens
    Column(
        modifier = modifier
            .fillMaxHeight()
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) t.accent else t.hairline,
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
        Box(
            modifier = Modifier.fillMaxWidth().height(74.dp).background(tokens.paper).padding(10.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.width(48.dp).height(7.dp).clip(RoundedCornerShape(4.dp)).background(tokens.ink.copy(alpha = 0.75f)))
                Box(
                    Modifier.fillMaxWidth(0.88f).height(22.dp).clip(RoundedCornerShape(6.dp))
                        .background(tokens.card).border(1.dp, tokens.hairline, RoundedCornerShape(6.dp)),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.weight(1f).height(20.dp).clip(RoundedCornerShape(6.dp))
                            .background(Brush.horizontalGradient(listOf(tokens.accent, tokens.brandViolet))),
                    )
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier.size(20.dp).clip(CircleShape).background(tokens.warm.copy(alpha = 0.85f)),
                    )
                }
            }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    preset.label,
                    style = AtelierTheme.text.titleSmall,
                    color = palette.scheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                if (selected) {
                    CognaraIcon("check", size = 16.dp, tint = t.accent)
                }
            }
            Text(
                preset.description,
                style = AtelierTheme.text.bodySmall,
                color = palette.scheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    AtelierSwitchRow(title, subtitle, checked, onChange)
}
