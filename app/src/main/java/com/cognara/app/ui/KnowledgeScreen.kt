package com.cognara.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.cognara.app.agent.MaterialImport
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.engine.OcrEngine
import com.cognara.app.data.newId
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Knowledge base: imported files / links / notes grouped by folder.
 * Creating a course can @-reference selected docs (see [KnowledgePicker]).
 *
 * Images and audio/video are archived as files under filesDir/materials
 * (path rides in the doc source, see [MaterialImport.mediaSource]) with
 * preview / playback in [MediaDocDialog]. Imported or photographed
 * images are OCR'd on-device (ML Kit bundled Chinese model) and the
 * recognized text lands in the doc content labelled 图片 OCR; failure
 * or an empty result falls back to manual transcription, and the copy
 * says so. Live speech can be recorded into a doc from the 录音转写
 * panel; audio/video files can be transcribed via the BYOK Whisper
 * compatible endpoint （音视频转写）, honestly degrading to a
 * timestamped skeleton doc without a key / on failure.
 */
@Composable
fun KnowledgeScreen(viewModel: CognaraViewModel, onBack: () -> Unit) {
    val t = cognaraTokens()
    val docs by viewModel.docs.collectAsState()
    val transcribeProgress by viewModel.transcribeProgress.collectAsState()
    val transcribeOutcome by viewModel.transcribeOutcome.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var folderFilter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<KnowledgeDoc?>(null) }
    var mediaDoc by remember { mutableStateOf<KnowledgeDoc?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<KnowledgeDoc?>(null) }
    var linkUrl by remember { mutableStateOf("") }
    var importFolder by remember { mutableStateOf("默认文件夹") }
    var showImportPanel by remember { mutableStateOf(false) }
    var showTranscription by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // Saveable: the camera app may recreate this activity while the
    // photo is being taken, and the pending id/path must survive or
    // the returned photo has nowhere to land.
    // Encoded as a plain String state (no custom saver): "" = null,
    // otherwise "id\u0001relativePath".
    var pendingCameraEncoded by rememberSaveable { mutableStateOf("") }
    fun encodePendingCamera(value: Pair<String, String>?): String =
        value?.let { pair -> pair.first + "\u0001" + pair.second } ?: ""
    val pendingCamera: Pair<String, String>? =
        if (pendingCameraEncoded.isEmpty()) null
        else pendingCameraEncoded.substringBefore("\u0001") to
            pendingCameraEncoded.substringAfter("\u0001", "")
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        // Read / archive / OCR run in the ViewModel so switching tabs
        // mid-import does not lose the file.
        if (uri != null) {
            viewModel.importKnowledgeFile(
                uri, importFolder.trim().ifBlank { "默认文件夹" },
            )
        }
    }
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            viewModel.archiveMedia(
                uri,
                importFolder.trim().ifBlank { "默认文件夹" },
                MaterialImport.MediaKind.IMAGE,
            )
        }
    }
    val mediaLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.archiveMedia(
                uri,
                importFolder.trim().ifBlank { "默认文件夹" },
                MaterialImport.MediaKind.AUDIO,
            )
        }
    }
    val transcribeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.transcribeMediaFile(uri, importFolder.trim().ifBlank { "默认文件夹" })
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val pending = pendingCamera
        pendingCameraEncoded = encodePendingCamera(null)
        if (pending != null) {
            val (id, relativePath) = pending
            val file = File(context.filesDir, relativePath)
            if (success && file.exists() && file.length() > 0) {
                val name = "拍照-${dateFormat.format(Date())}.jpg"
                viewModel.saveImageDocWithOcr(
                    KnowledgeDoc(
                        id = id,
                        title = name.substringBeforeLast('.'),
                        folder = importFolder.trim().ifBlank { "默认文件夹" },
                        content = "",
                        source = MaterialImport.mediaSource(MaterialImport.MediaKind.IMAGE, name, relativePath),
                    ),
                    file, name, relativePath,
                )
            } else {
                scope.launch(Dispatchers.IO) { runCatching { file.delete() } }
                if (success) viewModel.showMessage("拍照失败：没有拿到照片")
            }
        }
    }

    fun launchCamera() {
        val id = newId()
        val relativePath = "materials/$id.jpg"
        val file = File(context.filesDir, relativePath)
        runCatching { file.parentFile?.mkdirs() }
        val uri = runCatching {
            FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            viewModel.showMessage("无法启动相机")
            return
        }
        pendingCameraEncoded = encodePendingCamera(id to relativePath)
        runCatching { cameraLauncher.launch(uri) }.onFailure {
            pendingCameraEncoded = encodePendingCamera(null)
            viewModel.showMessage("这台设备没有可用的相机应用")
        }
    }

    val folders = remember(docs) {
        docs.map { it.folder.ifBlank { "默认文件夹" } }.distinct().sorted()
    }
    val visible = remember(docs, folderFilter, query) {
        docs.filter {
            (folderFilter == null || it.folder.ifBlank { "默认文件夹" } == folderFilter) &&
                (query.isBlank() || it.title.contains(query, ignoreCase = true) ||
                    it.content.contains(query, ignoreCase = true))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AtelierIconButton("back", "返回", onBack)
                Box(Modifier.weight(1f)) {
                    AtelierHeader(
                        eyebrow = "LIBRARY · 资料室",
                        title = "知识库",
                        subtitle = "${docs.size} 份素材，生成课堂时 @引用。",
                    )
                }
                AtelierIconButton("create", "新建笔记", { creating = true }, active = true)
            }
        }

        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AtelierTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索资料标题或正文…",
                    leadingIcon = "search",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AtelierPrimaryButton(
                        text = "导入素材",
                        icon = "upload",
                        onClick = { showImportPanel = !showImportPanel },
                        modifier = Modifier.weight(1f),
                    )
                    AtelierSecondaryButton(
                        text = "拍照 OCR",
                        icon = "image",
                        onClick = { launchCamera() },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (showImportPanel) {
                    PaperCard {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader("收纳新素材", "upload")
                            AtelierTextField(
                                value = importFolder,
                                onValueChange = { importFolder = it },
                                label = "存入文件夹",
                                placeholder = "默认文件夹",
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AtelierSecondaryButton("文件", "file", { fileLauncher.launch(materialMimeTypes) }, Modifier.weight(1f), compact = true)
                                AtelierSecondaryButton("图片", "image", { imageLauncher.launch("image/*") }, Modifier.weight(1f), compact = true)
                                AtelierSecondaryButton("音视频", "play", { mediaLauncher.launch(arrayOf("audio/*", "video/*")) }, Modifier.weight(1f), compact = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AtelierSecondaryButton(
                                    if (showTranscription) "收起转写" else "录音转写",
                                    "mic",
                                    { showTranscription = !showTranscription },
                                    Modifier.weight(1f),
                                    active = showTranscription,
                                )
                                AtelierSecondaryButton(
                                    "音视频转写",
                                    "wave",
                                    { transcribeLauncher.launch(arrayOf("audio/*", "video/*")) },
                                    Modifier.weight(1f),
                                    enabled = transcribeProgress == null,
                                )
                            }
                            transcribeProgress?.let { progress ->
                                TranscribeProgressCard(progress = progress, onCancel = { viewModel.cancelTranscribe() })
                            }
                            if (transcribeProgress == null) {
                                transcribeOutcome?.let { outcome ->
                                    TranscribeOutcomeCard(outcome = outcome, onDismiss = { viewModel.dismissTranscribeOutcome() })
                                }
                            }
                            if (showTranscription) {
                                TranscriptionPanel(
                                    onSave = { text ->
                                        viewModel.saveDoc(
                                            KnowledgeDoc(
                                                title = "录音转写 ${dateFormat.format(Date())}",
                                                folder = importFolder.trim().ifBlank { "默认文件夹" },
                                                content = text,
                                                source = MaterialImport.TRANSCRIPT_SOURCE_LABEL,
                                            ),
                                        )
                                        viewModel.showMessage("录音转写已存入知识库（${text.length} 字）")
                                    },
                                    onError = { viewModel.showMessage(it) },
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AtelierTextField(
                                    value = linkUrl,
                                    onValueChange = { linkUrl = it },
                                    placeholder = "网页链接 https://…",
                                    modifier = Modifier.weight(1f),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done,
                                    ),
                                )
                                AtelierSecondaryButton(
                                    "抓取",
                                    "link",
                                    onClick = {
                                        viewModel.importUrl(linkUrl.trim(), importFolder.trim().ifBlank { "默认文件夹" })
                                        linkUrl = ""
                                    },
                                    enabled = linkUrl.isNotBlank(),
                                )
                            }
                            Text(
                                "支持 PDF / Word / PPT / Excel / EPUB / 文本；图片自动离线 OCR；音视频可用 Whisper 接口转写。",
                                style = AtelierTheme.text.bodySmall,
                                color = t.softInk,
                            )
                        }
                    }
                }
            }
        }

        if (folders.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf<Pair<String?, String>>(null to "全部 ${docs.size}") + folders.map {
                        it to "$it ${docs.count { d -> d.folder.ifBlank { "默认文件夹" } == it }}"
                    }.forEach { (key, label) ->
                        val active = folderFilter == key
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (active) t.accent else t.card)
                                .semantics {
                                    contentDescription = "文件夹：$label"
                                    role = Role.Tab
                                    selected = active
                                }
                                .clickable { folderFilter = key }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, style = AtelierTheme.text.labelMedium, color = if (active) t.onAccent else t.ink)
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    EmptyHint(
                        "library",
                        if (docs.isEmpty()) "资料室还是空的" else "没有匹配的资料",
                        "导入课文、笔记或网页链接，创建课堂时 @引用它们。",
                    )
                }
            }
        }

        items(visible, key = { it.id }) { doc ->
            val mediaKind = MaterialImport.mediaKindFromSource(doc.source)
            Box(Modifier.padding(horizontal = 20.dp)) {
                PaperCard(
                    onClick = { if (mediaKind != null) mediaDoc = doc else editing = doc },
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (mediaKind == MaterialImport.MediaKind.IMAGE) {
                            MediaThumbnail(doc, height = 140)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(t.accentSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                CognaraIcon(
                                    when (mediaKind) {
                                        MaterialImport.MediaKind.IMAGE -> "image"
                                        MaterialImport.MediaKind.AUDIO -> "voice"
                                        MaterialImport.MediaKind.VIDEO -> "play"
                                        null -> if (doc.source.contains("链接") || doc.source.contains("http")) "link" else "file"
                                    },
                                    size = 18.dp,
                                    tint = t.accent,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    doc.title.ifBlank { "未命名资料" },
                                    style = AtelierTheme.text.titleMedium,
                                    color = t.ink,
                                    maxLines = 1,
                                )
                                Text(
                                    "${MaterialImport.displaySource(doc.source)} · ${dateFormat.format(Date(doc.updatedAt))}",
                                    style = AtelierTheme.text.bodySmall,
                                    color = t.softInk,
                                    maxLines = 1,
                                )
                            }
                            IconAction("edit", "编辑") { editing = doc }
                            IconAction("trash", "删除") { deleteTarget = doc }
                        }
                        if (doc.content.isNotBlank()) {
                            Text(
                                doc.content,
                                style = AtelierTheme.text.bodyMedium,
                                color = t.softInk,
                                maxLines = 2,
                            )
                        }
                        SourceTag(doc.folder.ifBlank { "默认文件夹" })
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (creating) {
        DocEditorDialog(
            initial = null,
            onDismiss = { creating = false },
            onSave = { doc ->
                viewModel.saveDoc(doc)
                creating = false
            },
        )
    }
    editing?.let { doc ->
        DocEditorDialog(
            initial = doc,
            onDismiss = { editing = null },
            onSave = { updated ->
                viewModel.saveDoc(updated)
                editing = null
            },
        )
    }
    mediaDoc?.let { doc ->
        MediaDocDialog(
            doc = doc,
            onDismiss = { mediaDoc = null },
            onSave = { updated ->
                viewModel.saveDoc(updated)
                mediaDoc = updated
            },
        )
    }
    deleteTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除资料") },
            text = { Text("确定删除「${doc.title}」吗？") },
            confirmButton = {
                Button(onClick = {
                    MaterialImport.mediaPathFromSource(doc.source)?.let { path ->
                        scope.launch(Dispatchers.IO) {
                            runCatching { File(context.filesDir, path).delete() }
                        }
                    }
                    viewModel.deleteDoc(doc.id)
                    deleteTarget = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun DocEditorDialog(
    initial: KnowledgeDoc?,
    onDismiss: () -> Unit,
    onSave: (KnowledgeDoc) -> Unit,
) {
    var title by remember(initial?.id) { mutableStateOf(initial?.title ?: "") }
    var folder by remember(initial?.id) { mutableStateOf(initial?.folder ?: "默认文件夹") }
    var content by remember(initial?.id) { mutableStateOf(initial?.content ?: "") }
    val mediaKind = initial?.let { MaterialImport.mediaKindFromSource(it.source) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新建笔记" else "编辑资料") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = folder,
                    onValueChange = { folder = it },
                    label = { Text("文件夹") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = {
                        Text(
                            when (mediaKind) {
                                MaterialImport.MediaKind.IMAGE -> "图中文字（OCR 或手动转录）"
                                MaterialImport.MediaKind.AUDIO,
                                MaterialImport.MediaKind.VIDEO -> "笔记（可带时间戳）"
                                null -> "内容"
                            },
                        )
                    },
                    minLines = 5,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mediaKind == MaterialImport.MediaKind.IMAGE) {
                    Text(
                        "上方是 OCR 识别或手动转录的图中文字，可直接修正；@引用时这段文本会进入生成材料。",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                }
                if (initial != null && initial.source.isNotBlank()) {
                    Text(
                        "来源：${MaterialImport.displaySource(initial.source)}",
                        style = AtelierTheme.text.bodySmall,
                        color = AtelierTheme.colors.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val now = System.currentTimeMillis()
                    onSave(
                        KnowledgeDoc(
                            id = initial?.id ?: newId(),
                            title = title.trim().ifBlank { "未命名资料" },
                            folder = folder.trim().ifBlank { "默认文件夹" },
                            content = content,
                            source = initial?.source ?: "手动笔记",
                            createdAt = initial?.createdAt ?: now,
                            updatedAt = now,
                        ),
                    )
                },
                enabled = title.isNotBlank() || content.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * @-reference picker used on the create page: tick docs to fold their
 * content into the generation material.
 */
@Composable
fun KnowledgePicker(
    docs: List<KnowledgeDoc>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onOpenKnowledge: () -> Unit,
) {
    val t = cognaraTokens()
    var pickerQuery by remember { mutableStateOf("") }
    val filtered = remember(docs, pickerQuery, selectedIds) {
        val matched = if (pickerQuery.isBlank()) {
            docs
        } else {
            docs.filter {
                it.title.contains(pickerQuery, ignoreCase = true) ||
                    it.folder.contains(pickerQuery, ignoreCase = true) ||
                    it.content.contains(pickerQuery, ignoreCase = true)
            }
        }
        // Selected docs stay visible at the top even when searching.
        matched.sortedByDescending { it.id in selectedIds }
    }
    val shown = filtered.take(50)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "引用资料（已选 ${selectedIds.size}）",
                style = AtelierTheme.text.titleSmall,
                color = t.ink,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenKnowledge) { Text("管理资料室") }
        }
        if (docs.isEmpty()) {
            Text("资料室还没有资料，先去导入课文或笔记。", style = AtelierTheme.text.bodySmall, color = t.softInk)
        } else {
            AtelierTextField(
                value = pickerQuery,
                onValueChange = { pickerQuery = it },
                placeholder = "搜索资料标题、文件夹或正文…",
                leadingIcon = "search",
            )
            if (filtered.isEmpty()) {
                Text(
                    "没有匹配「${pickerQuery}」的资料，换个关键词试试。",
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                )
            }
            shown.forEach { doc ->
                val selected = doc.id in selectedIds
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) t.accentSoft else t.card)
                        .semantics {
                            contentDescription =
                                "引用资料：${doc.title.ifBlank { "未命名资料" }}"
                            role = Role.Checkbox
                            this.selected = selected
                        }
                        .clickable { onToggle(doc.id) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = selected, onCheckedChange = null)
                    Column(Modifier.weight(1f)) {
                        Text(doc.title.ifBlank { "未命名资料" }, style = AtelierTheme.text.bodyMedium, color = t.ink, maxLines = 1)
                        Text("${doc.folder.ifBlank { "默认文件夹" }} · ${doc.content.length} 字", style = AtelierTheme.text.bodySmall, color = t.softInk)
                    }
                }
            }
            if (filtered.size > shown.size) {
                Text(
                    "共 ${filtered.size} 份匹配资料，先显示前 ${shown.size} 份；" +
                        "用上方搜索可以找到其余资料。",
                    style = AtelierTheme.text.bodySmall,
                    color = t.softInk,
                )
            }
        }
    }
}

/** Fold selected docs into a material string for generation. */
fun materialWithDocs(base: String, docs: List<KnowledgeDoc>, selectedIds: Set<String>): String {
    val picked = docs.filter { it.id in selectedIds && it.content.isNotBlank() }
    if (picked.isEmpty()) return base
    val sb = StringBuilder(base.trim())
    picked.forEach { doc ->
        if (sb.isNotEmpty()) sb.append("\n\n")
        sb.append("【知识库资料：").append(doc.title).append("】\n").append(doc.content.take(6000))
    }
    return sb.toString()
}

/** File-picker types for material import (office / epub / media included). */
private val materialMimeTypes = arrayOf(
    "text/*",
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/epub+zip",
    "application/zip",
    "application/json",
    "image/*",
    "audio/*",
    "video/*",
)

private fun mediaFile(context: Context, doc: KnowledgeDoc): File? =
    MaterialImport.mediaPathFromSource(doc.source)?.let { File(context.filesDir, it) }

/** Stream-copy a picked media file into app storage with a hard size cap. */
internal suspend fun copyUriToFile(
    context: Context,
    uri: Uri,
    target: File,
    maxBytes: Long,
): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        target.parentFile?.mkdirs()
        val input = context.contentResolver.openInputStream(uri) ?: return@runCatching false
        var total = 0L
        input.use { stream ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return@runCatching false
                    output.write(buffer, 0, read)
                }
            }
        }
        true
    }.getOrDefault(false).also { ok ->
        if (!ok) runCatching { target.delete() }
    }
}

private suspend fun loadBitmap(file: File, maxDimension: Int): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDimension ||
                bounds.outHeight / (sample * 2) >= maxDimension
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
        }.getOrNull()
    }

/** Archived-image preview (thumbnail in cards, larger in the dialog). */
@Composable
private fun MediaThumbnail(doc: KnowledgeDoc, height: Int, fit: Boolean = false) {
    val context = LocalContext.current
    val file = remember(doc.id, doc.source) { mediaFile(context, doc) }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, file?.absolutePath) {
        value = file?.takeIf { it.exists() }?.let { loadBitmap(it, if (fit) 1280 else 512) }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = doc.title,
            contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
            modifier = Modifier.fillMaxWidth()
                .heightIn(max = height.dp)
                .clip(RoundedCornerShape(14.dp)),
        )
    } else {
        Box(
            Modifier.fillMaxWidth().height(height.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AtelierTheme.colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            CognaraIcon("image", size = 32.dp, tint = AtelierTheme.colors.onSurfaceVariant)
        }
    }
}

private fun formatTimestamp(ms: Int): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

/**
 * Archived media viewer: image preview + OCR text (re-runnable here,
 * editable by hand), audio/video playback + timestamped notes (the
 * file itself is not transcribed). The text/notes live in the doc
 * content, so @-referencing the doc folds them into generation
 * material like any other note.
 */
@Composable
private fun MediaDocDialog(
    doc: KnowledgeDoc,
    onDismiss: () -> Unit,
    onSave: (KnowledgeDoc) -> Unit,
) {
    val context = LocalContext.current
    // Callers only open this for media docs; default keeps hooks unconditional.
    val kind = MaterialImport.mediaKindFromSource(doc.source)
        ?: MaterialImport.MediaKind.IMAGE
    val file = remember(doc.id, doc.source) { mediaFile(context, doc) }
    var content by remember(doc.id) { mutableStateOf(doc.content) }
    var note by remember(doc.id) { mutableStateOf("") }
    var playing by remember(doc.id) { mutableStateOf(false) }
    var positionMs by remember(doc.id) { mutableIntStateOf(0) }
    var durationMs by remember(doc.id) { mutableIntStateOf(0) }
    var videoView by remember(doc.id) { mutableStateOf<VideoView?>(null) }
    var prepared by remember(doc.id) { mutableStateOf(false) }
    var scrubbing by remember(doc.id) { mutableStateOf(false) }
    var showOcrConfirm by remember(doc.id) { mutableStateOf(false) }
    var ocrBusy by remember(doc.id) { mutableStateOf(false) }
    var ocrNote by remember(doc.id) { mutableStateOf<String?>(null) }
    var ocrApplied by remember(doc.id) { mutableStateOf(false) }
    val dialogScope = rememberCoroutineScope()

    val audioPlayer = remember(doc.id) {
        if (kind == MaterialImport.MediaKind.AUDIO && file?.exists() == true) {
            runCatching {
                MediaPlayer().apply {
                    setDataSource(file.absolutePath)
                    setOnPreparedListener { player ->
                        durationMs = player.duration.coerceAtLeast(0)
                        prepared = true
                    }
                    setOnCompletionListener { playing = false }
                    prepareAsync()
                }
            }.getOrNull()
        } else {
            null
        }
    }
    DisposableEffect(audioPlayer) {
        onDispose { runCatching { audioPlayer?.release() } }
    }
    LaunchedEffect(playing, scrubbing) {
        // Pause position polling while the user drags the slider, or
        // the poll would fight the drag thumb back to the old spot.
        while (playing && !scrubbing) {
            delay(500)
            positionMs = when (kind) {
                MaterialImport.MediaKind.AUDIO ->
                    runCatching { audioPlayer?.currentPosition }.getOrNull() ?: positionMs
                MaterialImport.MediaKind.VIDEO ->
                    runCatching { videoView?.currentPosition }.getOrNull() ?: positionMs
                MaterialImport.MediaKind.IMAGE -> 0
            }
            if (kind == MaterialImport.MediaKind.AUDIO &&
                audioPlayer?.isPlaying != true
            ) {
                playing = false
            }
        }
    }

    fun currentPositionMs(): Int = when (kind) {
        MaterialImport.MediaKind.AUDIO ->
            runCatching { audioPlayer?.currentPosition }.getOrNull() ?: positionMs
        MaterialImport.MediaKind.VIDEO ->
            runCatching { videoView?.currentPosition }.getOrNull() ?: positionMs
        MaterialImport.MediaKind.IMAGE -> 0
    }

    fun togglePlay() {
        runCatching {
            when (kind) {
                MaterialImport.MediaKind.AUDIO -> {
                    val player = audioPlayer ?: return
                    if (playing) {
                        player.pause()
                        playing = false
                    } else {
                        if (durationMs > 0 && player.currentPosition >= durationMs - 300) {
                            player.seekTo(0)
                        }
                        player.start()
                        playing = true
                    }
                }
                MaterialImport.MediaKind.VIDEO -> {
                    val view = videoView ?: return
                    if (playing) {
                        view.pause()
                        playing = false
                    } else {
                        if (durationMs > 0 && view.currentPosition >= durationMs - 300) {
                            view.seekTo(0)
                        }
                        view.start()
                        playing = true
                    }
                }
                MaterialImport.MediaKind.IMAGE -> Unit
            }
        }
    }

    fun seekTo(ms: Int) {
        positionMs = ms
        runCatching {
            when (kind) {
                MaterialImport.MediaKind.AUDIO -> audioPlayer?.seekTo(ms)
                MaterialImport.MediaKind.VIDEO -> videoView?.seekTo(ms)
                MaterialImport.MediaKind.IMAGE -> Unit
            }
        }
    }

    fun runReOcr() {
        val target = file
        if (target == null || !target.exists()) {
            ocrNote = "存档图片已丢失，无法 OCR"
            return
        }
        if (ocrBusy) return
        ocrBusy = true
        ocrNote = null
        dialogScope.launch {
            val outcome = OcrEngine.recognizeFile(context, target)
            ocrBusy = false
            if (outcome.succeeded) {
                content = outcome.text
                ocrApplied = true
                ocrNote = "OCR 完成：识别到 ${outcome.text.length} 字，" +
                    "检查无误后点「保存转录」"
            } else {
                ocrNote = outcome.error ?: "OCR 没识别到文字"
            }
        }
    }

    if (showOcrConfirm) {
        AlertDialog(
            onDismissRequest = { showOcrConfirm = false },
            title = { Text("重新 OCR 识别") },
            text = {
                Text(
                    "下方已有转录文字（可能包含你的修改），重新 OCR 会覆盖它。" +
                        "确定继续吗？",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showOcrConfirm = false
                    runReOcr()
                }) { Text("覆盖并识别") }
            },
            dismissButton = {
                TextButton(onClick = { showOcrConfirm = false }) { Text("取消") }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(doc.title.ifBlank { kind.label }, maxLines = 2) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (file?.exists() != true) {
                    Text(
                        "存档文件已丢失（可能被清理），转录/笔记仍保留在下方。",
                        style = AtelierTheme.text.bodyMedium,
                        color = AtelierTheme.colors.error,
                    )
                }
                when (kind) {
                    MaterialImport.MediaKind.IMAGE -> {
                        MediaThumbnail(doc, height = 280, fit = true)
                        Text(
                            "下方是 OCR 识别或手动转录的图中文字，可直接修正；" +
                                "@引用这份资料时这段文本会进入生成材料。",
                            style = AtelierTheme.text.bodySmall,
                            color = AtelierTheme.colors.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                // Re-OCR replaces the text below; if the
                                // user already edited/transcribed it,
                                // confirm before overwriting.
                                if (content.isNotBlank()) {
                                    showOcrConfirm = true
                                } else {
                                    runReOcr()
                                }
                            },
                            enabled = !ocrBusy,
                        ) {
                            CognaraIcon("refresh", size = 16.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(if (ocrBusy) "正在识别…" else "重新 OCR 识别")
                        }
                        ocrNote?.let { noteText ->
                            Text(
                                noteText,
                                style = AtelierTheme.text.bodySmall,
                                color = AtelierTheme.colors.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = content,
                            onValueChange = { content = it },
                            label = { Text("图中文字（OCR 或手动转录）") },
                            minLines = 4,
                            maxLines = 10,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    MaterialImport.MediaKind.AUDIO,
                    MaterialImport.MediaKind.VIDEO -> {
                        if (kind == MaterialImport.MediaKind.VIDEO && file?.exists() == true) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        setVideoPath(file.absolutePath)
                                        setOnPreparedListener { player ->
                                            durationMs = player.duration.coerceAtLeast(0)
                                            prepared = true
                                        }
                                        setOnCompletionListener { playing = false }
                                        videoView = this
                                    }
                                },
                                onRelease = { view ->
                                    runCatching { view.stopPlayback() }
                                    if (videoView == view) videoView = null
                                    playing = false
                                },
                                modifier = Modifier.fillMaxWidth().height(210.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(AtelierTheme.colors.surfaceVariant),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { togglePlay() },
                                enabled = prepared && file?.exists() == true,
                            ) {
                                CognaraIcon(
                                    if (playing) "pause" else "play",
                                    size = 16.dp,
                                    tint = AtelierTheme.colors.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (playing) "暂停" else "播放")
                            }
                            Text(
                                if (prepared) {
                                    "${formatTimestamp(positionMs)} / ${formatTimestamp(durationMs)}"
                                } else {
                                    "正在加载媒体…"
                                },
                                style = AtelierTheme.text.bodyMedium,
                                color = AtelierTheme.colors.onSurfaceVariant,
                            )
                            if (kind == MaterialImport.MediaKind.VIDEO && file?.exists() == true) {
                                TextButton(
                                    onClick = {
                                        runCatching {
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                context.packageName + ".fileprovider",
                                                file,
                                            )
                                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(uri, "video/*")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(intent)
                                        }
                                    },
                                ) { Text("系统播放器") }
                            }
                        }
                        Slider(
                            value = if (durationMs > 0) {
                                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            } else {
                                0f
                            },
                            onValueChange = { fraction ->
                                scrubbing = true
                                positionMs = (fraction * durationMs).toInt()
                            },
                            onValueChangeFinished = {
                                scrubbing = false
                                seekTo(positionMs)
                            },
                            enabled = prepared && durationMs > 0,
                        )
                        Text(
                            "边听边把要点记成带时间戳的笔记；想自动转文字，回到导入区用「音视频转写」。" +
                                "@引用这份资料时笔记会进入生成材料。",
                            style = AtelierTheme.text.bodySmall,
                            color = AtelierTheme.colors.onSurfaceVariant,
                        )
                        if (content.isNotBlank()) {
                            Text(
                                content,
                                style = AtelierTheme.text.bodyMedium,
                                color = AtelierTheme.colors.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text("笔记内容") },
                            supportingText = {
                                Text("追加时自动带上当前时间 ${formatTimestamp(positionMs)}")
                            },
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (kind == MaterialImport.MediaKind.IMAGE) {
                Button(
                    onClick = {
                        onSave(
                            doc.copy(
                                content = content,
                                source = if (ocrApplied) {
                                    MaterialImport.withOcrLabel(doc.source)
                                } else {
                                    doc.source
                                },
                                updatedAt = System.currentTimeMillis(),
                            ),
                        )
                        onDismiss()
                    },
                ) { Text("保存转录") }
            } else {
                Button(
                    onClick = {
                        val text = note.trim()
                        if (text.isNotEmpty()) {
                            val line = "[${formatTimestamp(currentPositionMs())}] $text"
                            val updated = if (content.isBlank()) line else "$content\n$line"
                            content = updated
                            note = ""
                            onSave(
                                doc.copy(
                                    content = updated,
                                    updatedAt = System.currentTimeMillis(),
                                ),
                            )
                        }
                    },
                    enabled = note.isNotBlank(),
                ) { Text("追加笔记") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/** Picked document size in bytes when the provider reports it. */
internal suspend fun readUriSize(context: Context, uri: Uri): Long? =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) {
                    cursor.getLong(index)
                } else {
                    null
                }
            }
        }.getOrNull()
    }
