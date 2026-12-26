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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
    var showTranscription by remember { mutableStateOf(false) }
    // Camera capture target (doc id to relative path), set before launch.
    var pendingCamera by remember { mutableStateOf<Pair<String, String>?>(null) }
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    /**
     * Save an archived image doc, then OCR it in the background: recognized
     * text fills the doc content and the source gains the 图片 OCR label.
     * Empty/failed OCR leaves the doc as-is for manual transcription.
     */
    fun saveImageDocWithOcr(
        doc: KnowledgeDoc,
        file: File,
        fileName: String,
        relativePath: String,
    ) {
        viewModel.saveDoc(doc)
        viewModel.showMessage("图片已存入知识库，正在离线识别图中文字（OCR）…")
        scope.launch {
            val outcome = OcrEngine.recognizeFile(context, file)
            if (outcome.succeeded) {
                val current = viewModel.docs.value.firstOrNull { it.id == doc.id }
                if (current != null && current.content.isNotBlank()) {
                    // The user already typed a transcription meanwhile;
                    // never overwrite their words with OCR output.
                    viewModel.showMessage("图片 OCR 已完成，但资料里已有手动转录，未覆盖")
                } else {
                    viewModel.saveDoc(
                        doc.copy(
                            content = outcome.text,
                            source = MaterialImport.ocrMediaSource(fileName, relativePath),
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                    viewModel.showMessage(
                        "图片 OCR 完成：识别到 ${outcome.text.length} 字，已存入资料内容，" +
                            "@引用时会进入生成材料",
                    )
                }
            } else {
                viewModel.showMessage(
                    "图片已存入。${outcome.error ?: "OCR 没识别到文字"}；点开图片可手动转录",
                )
            }
        }
    }

    // Archive an image/audio/video file itself (streamed copy, size-capped).
    // Images then go through OCR; audio/video docs hold timestamped notes.
    fun archiveMedia(uri: Uri, fallback: MaterialImport.MediaKind) {
        scope.launch {
            val name = readUriName(context, uri)
            val kind = MaterialImport.mediaKind(name) ?: fallback
            val id = newId()
            val ext = name.substringAfterLast('.', "")
                .lowercase().filter { it.isLetterOrDigit() }
                .ifBlank {
                    when (kind) {
                        MaterialImport.MediaKind.IMAGE -> "jpg"
                        MaterialImport.MediaKind.AUDIO -> "mp3"
                        MaterialImport.MediaKind.VIDEO -> "mp4"
                    }
                }
            val relativePath = "materials/$id.$ext"
            val target = File(context.filesDir, relativePath)
            val copied = copyUriToFile(context, uri, target, MaterialImport.MAX_MEDIA_BYTES)
            if (!copied) {
                viewModel.showMessage("导入失败：读不到文件，或文件超过 256MB 上限")
                return@launch
            }
            val doc = KnowledgeDoc(
                id = id,
                title = name.substringBeforeLast('.').ifBlank { name },
                folder = importFolder.trim().ifBlank { "默认文件夹" },
                content = "",
                source = MaterialImport.mediaSource(kind, name, relativePath),
            )
            if (kind == MaterialImport.MediaKind.IMAGE) {
                saveImageDocWithOcr(doc, target, name, relativePath)
            } else {
                viewModel.saveDoc(doc)
                viewModel.showMessage(
                    "${kind.label}已存入知识库。点开可播放并添加带时间戳的笔记；" +
                        "想转成文字用「音视频转写」重新选这个文件",
                )
            }
        }
    }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val name = readUriName(context, uri)
                val kind = MaterialImport.mediaKind(name)
                if (kind != null) {
                    archiveMedia(uri, kind)
                    return@launch
                }
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext in setOf("doc", "ppt", "xls")) {
                    viewModel.showMessage("旧版 .doc/.ppt/.xls 暂不支持，请另存为 docx/pptx/xlsx 后再导入")
                    return@launch
                }
                val size = readUriSize(context, uri)
                if (size != null && size > MaterialImport.MAX_FILE_BYTES) {
                    viewModel.showMessage("文件超过 64MB 上限，暂不能导入")
                    return@launch
                }
                val bytes = readUriBytes(context, uri)
                when {
                    bytes == null -> viewModel.showMessage("导入失败：读不到文件内容")
                    bytes.size > MaterialImport.MAX_FILE_BYTES ->
                        viewModel.showMessage("文件超过 64MB 上限，暂不能导入")
                    else -> viewModel.importMaterial(
                        name, bytes, importFolder.trim().ifBlank { "默认文件夹" },
                    )
                }
            }
        }
    }
    val imageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) archiveMedia(uri, MaterialImport.MediaKind.IMAGE)
    }
    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) archiveMedia(uri, MaterialImport.MediaKind.AUDIO)
    }
    // 音视频文件转写：BYOK Whisper 兼容接口，或诚实降级笔记骨架。
    val transcribeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.transcribeMediaFile(
                uri,
                importFolder.trim().ifBlank { "默认文件夹" },
            )
        }
    }
    // Full-resolution capture straight into materials/ via FileProvider
    // (files-path covers it); no CAMERA permission needed for the intent.
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val pending = pendingCamera
        pendingCamera = null
        if (pending != null) {
            val (id, relativePath) = pending
            val file = File(context.filesDir, relativePath)
            if (success && file.exists() && file.length() > 0) {
                val name = "拍照-${dateFormat.format(Date())}.jpg"
                saveImageDocWithOcr(
                    KnowledgeDoc(
                        id = id,
                        title = name.substringBeforeLast('.'),
                        folder = importFolder.trim().ifBlank { "默认文件夹" },
                        content = "",
                        source = MaterialImport.mediaSource(
                            MaterialImport.MediaKind.IMAGE, name, relativePath,
                        ),
                    ),
                    file, name, relativePath,
                )
            } else {
                // Cancelled or the camera wrote nothing: clean up quietly.
                scope.launch(Dispatchers.IO) { runCatching { file.delete() } }
                if (success) viewModel.showMessage("拍照失败：没有拿到照片，可以导入图片识别")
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
            viewModel.showMessage("无法启动相机，可以导入图片识别")
            return
        }
        pendingCamera = id to relativePath
        runCatching { cameraLauncher.launch(uri) }.onFailure {
            pendingCamera = null
            viewModel.showMessage("这台设备没有可用的相机应用，可以导入图片识别")
        }
    }

    val folders = docs.map { it.folder.ifBlank { "默认文件夹" } }.distinct().sorted()
    val visible = docs.filter {
        folderFilter == null || it.folder.ifBlank { "默认文件夹" } == folderFilter
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction("back", "返回") { onBack() }
                Column(Modifier.weight(1f)) {
                    Text("知识库", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "资料按文件夹整理，创建课堂时可 @引用",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(onClick = { creating = true }) {
                    CognaraIcon("create", size = 16.dp, tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("新建笔记")
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("导入资料", "upload")
                    OutlinedTextField(
                        value = importFolder,
                        onValueChange = { importFolder = it },
                        label = { Text("存入文件夹") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { fileLauncher.launch(materialMimeTypes) },
                            modifier = Modifier.weight(1f),
                        ) {
                            CognaraIcon("file", size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("导入文件", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { imageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f),
                        ) {
                            CognaraIcon("image", size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("导入图片", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { mediaLauncher.launch(arrayOf("audio/*", "video/*")) },
                            modifier = Modifier.weight(1f),
                        ) {
                            CognaraIcon("play", size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("音视频", maxLines = 1)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { launchCamera() },
                            modifier = Modifier.weight(1f),
                        ) {
                            CognaraIcon("image", size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("拍照识别", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showTranscription = !showTranscription },
                            modifier = Modifier.weight(1f),
                        ) {
                            CognaraIcon("mic", size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(if (showTranscription) "收起转写" else "录音转写", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                transcribeLauncher.launch(arrayOf("audio/*", "video/*"))
                            },
                            enabled = transcribeProgress == null,
                            modifier = Modifier.weight(1f),
                        ) {
                            CognaraIcon("wave", size = 17.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("音视频转写", maxLines = 1)
                        }
                    }
                    transcribeProgress?.let { progress ->
                        TranscribeProgressCard(
                            progress = progress,
                            onCancel = { viewModel.cancelTranscribe() },
                        )
                    }
                    if (transcribeProgress == null) {
                        transcribeOutcome?.let { outcome ->
                            TranscribeOutcomeCard(
                                outcome = outcome,
                                onDismiss = { viewModel.dismissTranscribeOutcome() },
                            )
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
                                viewModel.showMessage(
                                    "录音转写已存入知识库（${text.length} 字），@引用时会进入生成材料",
                                )
                            },
                            onError = { viewModel.showMessage(it) },
                        )
                    }
                    Text(
                        "支持文本 / Markdown / PDF / Word(docx) / PPT(pptx) / Excel(xlsx) / EPUB。" +
                            "图片导入或拍照后自动离线 OCR 识别图中文字（识别不到可手动转录）；" +
                            "音视频可存档播放记时间戳笔记，也可用「音视频转写」" +
                            "经 Whisper 兼容接口转成带时间戳的文字稿（需配 API Key）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                viewModel.importUrl(
                                    linkUrl.trim(),
                                    importFolder.trim().ifBlank { "默认文件夹" },
                                )
                                linkUrl = ""
                            },
                            enabled = linkUrl.isNotBlank(),
                        ) {
                            CognaraIcon("link", size = 16.dp, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("导入")
                        }
                    }
                }
            }
        }
        if (folders.isNotEmpty()) {
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = folderFilter == null,
                        onClick = { folderFilter = null },
                        label = { Text("全部 ${docs.size}") },
                    )
                    folders.forEach { folder ->
                        FilterChip(
                            selected = folderFilter == folder,
                            onClick = { folderFilter = folder },
                            label = {
                                Text("$folder ${docs.count { it.folder.ifBlank { "默认文件夹" } == folder }}")
                            },
                        )
                    }
                }
            }
        }
        if (visible.isEmpty()) {
            item {
                EmptyHint(
                    "library",
                    if (docs.isEmpty()) "知识库还是空的" else "这个文件夹里没有资料",
                    "导入课文、笔记或网页链接，创建课堂时 @引用它们，生成会围绕你的资料展开。",
                )
            }
        }
        items(visible, key = { it.id }) { doc ->
            val mediaKind = MaterialImport.mediaKindFromSource(doc.source)
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth().clickable {
                    if (mediaKind != null) mediaDoc = doc else editing = doc
                },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (mediaKind == MaterialImport.MediaKind.IMAGE) {
                        MediaThumbnail(doc, height = 140)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CognaraIcon(
                            when (mediaKind) {
                                MaterialImport.MediaKind.IMAGE -> "image"
                                MaterialImport.MediaKind.AUDIO -> "voice"
                                MaterialImport.MediaKind.VIDEO -> "play"
                                null -> if (
                                    doc.source.contains("链接") || doc.source.contains("http")
                                ) "link" else "file"
                            },
                            size = 20.dp,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            doc.title.ifBlank { "未命名资料" },
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        IconAction("edit", "编辑") { editing = doc }
                        IconAction("trash", "删除") { deleteTarget = doc }
                    }
                    if (doc.content.isNotBlank()) {
                        Text(
                            doc.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                        )
                    } else if (mediaKind != null) {
                        Text(
                            when (mediaKind) {
                                MaterialImport.MediaKind.IMAGE ->
                                    "还没有识别文本，点开图片可重新 OCR 或手动转录"
                                else -> "文件本身不转写，点开播放并记时间戳笔记"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SourceTag(doc.folder.ifBlank { "默认文件夹" })
                        Text(
                            "${MaterialImport.displaySource(doc.source)} · 更新于 ${dateFormat.format(Date(doc.updatedAt))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (initial != null && initial.source.isNotBlank()) {
                    Text(
                        "来源：${MaterialImport.displaySource(initial.source)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CognaraIcon("at", size = 18.dp, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                "引用知识库资料（已选 ${selectedIds.size}）",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenKnowledge) { Text("管理知识库") }
        }
        if (docs.isEmpty()) {
            Text(
                "知识库还没有资料。先去导入课文/笔记/链接，生成时就能 @引用。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            docs.take(30).forEach { doc ->
                val selected = doc.id in selectedIds
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        )
                        .clickable { onToggle(doc.id) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = selected, onCheckedChange = { onToggle(doc.id) })
                    Column(Modifier.weight(1f)) {
                        Text(
                            doc.title.ifBlank { "未命名资料" },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                        )
                        Text(
                            "${doc.folder.ifBlank { "默认文件夹" }} · ${doc.content.length} 字",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected) {
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            Text(
                                "@引用中",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
            if (docs.size > 30) {
                Text(
                    "仅显示前 30 份资料，其余在知识库里管理。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private suspend fun copyUriToFile(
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
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            CognaraIcon("image", size = 32.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
    LaunchedEffect(playing) {
        while (playing) {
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                when (kind) {
                    MaterialImport.MediaKind.IMAGE -> {
                        MediaThumbnail(doc, height = 280, fit = true)
                        Text(
                            "下方是 OCR 识别或手动转录的图中文字，可直接修正；" +
                                "@引用这份资料时这段文本会进入生成材料。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                val target = file
                                if (target != null && target.exists()) {
                                    ocrBusy = true
                                    ocrNote = null
                                    dialogScope.launch {
                                        val outcome =
                                            OcrEngine.recognizeFile(context, target)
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
                                } else {
                                    ocrNote = "存档图片已丢失，无法 OCR"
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
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                        }
                                        setOnCompletionListener { playing = false }
                                        videoView = this
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(210.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(onClick = { togglePlay() }) {
                                CognaraIcon(
                                    if (playing) "pause" else "play",
                                    size = 16.dp,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (playing) "暂停" else "播放")
                            }
                            Text(
                                "${formatTimestamp(positionMs)} / ${formatTimestamp(durationMs)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                positionMs = (fraction * durationMs).toInt()
                            },
                            onValueChangeFinished = { seekTo(positionMs) },
                            enabled = durationMs > 0,
                        )
                        Text(
                            "边听边把要点记成带时间戳的笔记；想自动转文字，回到导入区用「音视频转写」。" +
                                "@引用这份资料时笔记会进入生成材料。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (content.isNotBlank()) {
                            Text(
                                content,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
private suspend fun readUriSize(context: Context, uri: Uri): Long? =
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
