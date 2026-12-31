package com.cognara.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cognara.app.net.ConnectionTestResult
import com.cognara.app.sync.SyncConfig
import com.cognara.app.sync.SyncLogEntry
import com.cognara.app.sync.SyncStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 设置页「WebDAV 同步」+「音视频转写」区块（v0.7.0）。
 * 内容组件与 ViewModel 分离，Preview 可用假数据直接渲染。
 */
@Composable
fun SyncSettingsSection(viewModel: CognaraViewModel) {
    val config by viewModel.syncConfig.collectAsState()
    val status by viewModel.syncStatus.collectAsState()
    val log by viewModel.syncLog.collectAsState()
    val hasPassword by viewModel.hasSyncPassword.collectAsState()
    val syncProgress by viewModel.syncProgress.collectAsState()
    val testing by viewModel.syncTesting.collectAsState()
    val testResult by viewModel.syncTestResult.collectAsState()
    val settings by viewModel.settings.collectAsState()

    SyncSettingsContent(
        config = config,
        hasPassword = hasPassword,
        status = status,
        log = log,
        syncProgress = syncProgress,
        testing = testing,
        testResult = testResult,
        transcribeModel = settings.transcribeModel,
        onSave = { edited, password -> viewModel.saveSyncConfig(edited, password) },
        onTest = { edited, password -> viewModel.testSyncConnection(edited, password) },
        onSyncNow = { viewModel.syncNow() },
        onCancelSync = { viewModel.cancelSync() },
        onClear = { viewModel.clearSyncConfig() },
        onTranscribeModelSave = { model ->
            viewModel.updateSettings { it.copy(transcribeModel = model) }
            viewModel.showMessage("转写模型已保存")
        },
    )
}

@Composable
fun SyncSettingsContent(
    config: SyncConfig,
    hasPassword: Boolean,
    status: SyncStatus,
    log: List<SyncLogEntry>,
    syncProgress: String?,
    testing: Boolean,
    testResult: ConnectionTestResult?,
    transcribeModel: String,
    onSave: (SyncConfig, String) -> Unit,
    onTest: (SyncConfig, String) -> Unit,
    onSyncNow: () -> Unit,
    onCancelSync: () -> Unit,
    onClear: () -> Unit,
    onTranscribeModelSave: (String) -> Unit,
) {
    var serverUrl by remember(config.serverUrl) { mutableStateOf(config.serverUrl) }
    var username by remember(config.username) { mutableStateOf(config.username) }
    var remoteDir by remember(config.remoteDir) { mutableStateOf(config.remoteDir) }
    var autoSync by remember(config.autoSync) { mutableStateOf(config.autoSync) }
    var passwordInput by remember { mutableStateOf("") }
    var transcribeModelInput by remember(transcribeModel) {
        mutableStateOf(transcribeModel)
    }
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }
    val configured = config.isConfigured && hasPassword
    val syncing = syncProgress != null
    var showClearConfirm by remember { mutableStateOf(false) }
    // Unsaved edits: syncing now would silently use the old saved
    // config, not what is on screen. Block it until saved.
    val dirty = serverUrl.trim() != config.serverUrl ||
        username.trim() != config.username ||
        remoteDir.trim() != config.remoteDir ||
        autoSync != config.autoSync ||
        passwordInput.isNotEmpty()

    fun editedConfig(): SyncConfig = SyncConfig(
        serverUrl = serverUrl.trim(),
        username = username.trim(),
        remoteDir = remoteDir.trim(),
        autoSync = autoSync,
    )

    SettingsSection("WebDAV 同步", "cloud") {
        if (!configured) {
            Text(
                "当前是本地模式：课程、档案与知识库只保存在这台设备上。" +
                    "填好你自己的 WebDAV 服务器（坚果云、Nextcloud、群晖等均可）后，" +
                    "可在多台设备间增量同步课程、档案、知识库文档与设置；" +
                    "冲突时较新版本生效，落败版本保留为冲突副本，不会静默丢数据。",
                style = AtelierTheme.text.bodySmall,
                color = AtelierTheme.colors.onSurfaceVariant,
            )
        } else {
            Text(
                "已开启同步：只传变化的课程、档案、知识库文档与设置。" +
                    "API Key 与同步密码不进入同步内容，作答记录与音视频原文件不同步。",
                style = AtelierTheme.text.bodySmall,
                color = AtelierTheme.colors.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = serverUrl,
            onValueChange = { serverUrl = it },
            label = { Text("WebDAV 服务器地址") },
            placeholder = { Text("https://dav.example.com/dav") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("账号") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = passwordInput,
            onValueChange = { passwordInput = it },
            label = {
                Text(
                    if (hasPassword) {
                        "密码（已加密保存，填新值可更换）"
                    } else {
                        "密码（有些网盘要用应用专用密码）"
                    },
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next,
            ),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = remoteDir,
            onValueChange = { remoteDir = it },
            label = { Text("远程目录名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SwitchRow(
            title = "打开 App 自动同步",
            subtitle = "有配置时打开 App 自动检查，6 小时内不重复",
            checked = autoSync,
            onChange = { autoSync = it },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    onSave(editedConfig(), passwordInput)
                    passwordInput = ""
                },
                modifier = Modifier.weight(1f),
            ) { Text("保存同步配置") }
            OutlinedButton(
                onClick = { onTest(editedConfig(), passwordInput) },
                enabled = !testing && !syncing,
                modifier = Modifier.weight(1f),
            ) {
                if (testing) {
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
        testResult?.let { result ->
            Text(
                result.message,
                style = AtelierTheme.text.bodyMedium,
                color = if (result.ok) {
                    AtelierTheme.colors.primary
                } else {
                    AtelierTheme.colors.error
                },
            )
        }
        if (configured && dirty) {
            Text(
                "同步配置有未保存的修改：先点「保存同步配置」，再立即同步，" +
                    "否则同步用的还是旧配置。",
                style = AtelierTheme.text.bodySmall,
                color = AtelierTheme.colors.error,
            )
        }
        if (configured) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onSyncNow,
                    enabled = !syncing && !dirty,
                    modifier = Modifier.weight(1f),
                ) {
                    if (syncing) {
                        CircularProgressIndicator(
                            Modifier.size(16.dp),
                            color = AtelierTheme.colors.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(syncProgress ?: "同步中…", maxLines = 1)
                    } else {
                        CognaraIcon(
                            "refresh",
                            size = 16.dp,
                            tint = AtelierTheme.colors.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("立即同步")
                    }
                }
                if (syncing) {
                    OutlinedButton(
                        onClick = onCancelSync,
                        modifier = Modifier.weight(1f),
                    ) { Text("取消同步") }
                } else {
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.weight(1f),
                    ) { Text("退出同步") }
                }
            }
        }
        if (status.lastSyncAt > 0) {
            Text(
                "上次同步 ${dateFormat.format(Date(status.lastSyncAt))}：" +
                    status.lastResult,
                style = AtelierTheme.text.bodyMedium,
                color = if (status.lastSuccess) {
                    AtelierTheme.colors.onSurface
                } else {
                    AtelierTheme.colors.error
                },
            )
        }
        if (log.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("同步日志", style = AtelierTheme.text.titleMedium)
                log.take(8).forEach { entry ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CognaraIcon(
                            if (entry.success) "check" else "close",
                            size = 16.dp,
                            tint = if (entry.success) {
                                AtelierTheme.colors.primary
                            } else {
                                AtelierTheme.colors.error
                            },
                        )
                        Text(
                            "${dateFormat.format(Date(entry.at))} ${entry.message}",
                            style = AtelierTheme.text.bodySmall,
                            color = AtelierTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("退出 WebDAV 同步") },
            text = {
                Text(
                    "确定退出同步吗？本机课程、档案与知识库不会删除，" +
                        "远程服务器上的文件也不会删除；只是这台设备回到本地模式，" +
                        "之后的新改动不会再同步出去。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showClearConfirm = false
                    onClear()
                }) { Text("退出同步") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
        )
    }

    SettingsSection("音视频转写", "wave") {
        Text(
            "知识库「音视频转写」选音频/视频文件后，用上方模型配置的地址与 API Key " +
                "调用 Whisper 兼容转写接口（/audio/transcriptions），转写稿带时间戳分段" +
                "存入知识库。没有 Key、文件超过 25MB 或接口不支持时，只生成带音轨信息" +
                "与时间戳锚点的笔记骨架，并明说未转写原因。",
            style = AtelierTheme.text.bodySmall,
            color = AtelierTheme.colors.onSurfaceVariant,
        )
        OutlinedTextField(
            value = transcribeModelInput,
            onValueChange = { transcribeModelInput = it },
            label = { Text("转写模型名") },
            placeholder = { Text("whisper-1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                onTranscribeModelSave(
                    transcribeModelInput.trim().ifBlank { "whisper-1" },
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("保存转写模型") }
    }
}
