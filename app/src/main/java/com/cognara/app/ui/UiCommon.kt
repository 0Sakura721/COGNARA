package com.cognara.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.cognara.app.data.Course
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shared small building blocks for the v0.2 interface. */

/** Round avatar with a deterministic color per name (teacher / classmates / agent). */
@Composable
fun AvatarBadge(name: String, size: Dp = 38.dp, icon: String? = null) {
    val seed = name.fold(0) { acc, c -> acc * 31 + c.code }
    Box(
        Modifier.size(size).clip(CircleShape).background(coverBrush(seed)),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            CognaraIcon(icon, size = size * 0.55f, tint = Color.White)
        } else {
            Text(
                name.take(1).ifBlank { "C" },
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Chat-style bubble used by the discussion panel and the agent workbench. */
@Composable
fun ChatBubble(
    name: String,
    text: String,
    mine: Boolean,
    modifier: Modifier = Modifier,
    icon: String? = null,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!mine) {
            AvatarBadge(name, 34.dp, icon)
            Spacer(Modifier.width(8.dp))
        }
        Column(
            Modifier.weight(1f, fill = false),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            Text(
                name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                Modifier
                    .clip(
                        RoundedCornerShape(
                            topStart = if (mine) 16.dp else 4.dp,
                            topEnd = if (mine) 4.dp else 16.dp,
                            bottomStart = 16.dp,
                            bottomEnd = 16.dp,
                        ),
                    )
                    .background(
                        if (mine) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (mine) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        if (mine) {
            Spacer(Modifier.width(8.dp))
            AvatarBadge(name, 34.dp, icon)
        }
    }
}

@Composable
fun SectionHeader(title: String, icon: String, trailing: @Composable (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        CognaraIcon(icon, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
fun EmptyHint(icon: String, title: String, body: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CognaraIcon(icon, size = 40.dp, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Gradient course cover: seed palette + big scene-type glyph + title initial. */
@Composable
fun CourseCover(course: Course, height: Dp = 92.dp) {
    Box(
        Modifier.fillMaxWidth().height(height).background(coverBrush(course.coverSeed)),
    ) {
        // Decorative flat circles, bottom-right.
        Box(
            Modifier.align(Alignment.BottomEnd).size(height * 1.15f)
                .clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
        )
        Box(
            Modifier.align(Alignment.TopEnd).size(height * 0.55f)
                .clip(CircleShape).background(Color.White.copy(alpha = 0.12f)),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            CognaraIcon(
                when (course.scenes.firstOrNull()?.type?.name) {
                    "QUIZ" -> "quiz"
                    "SIM" -> "sim"
                    "PBL" -> "pbl"
                    "MINDMAP" -> "mind"
                    "CODE" -> "code"
                    "GAME" -> "game"
                    else -> "classroom"
                },
                size = 26.dp,
                tint = Color.White,
            )
            Text(
                course.topic.ifBlank { course.title }.take(18),
                color = Color.White.copy(alpha = 0.92f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
        if (course.completed) {
            Row(
                Modifier.align(Alignment.TopStart).padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.9f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CognaraIcon("check", size = 13.dp, tint = coverAccent(course.coverSeed))
                Spacer(Modifier.width(4.dp))
                Text(
                    "已完成",
                    style = MaterialTheme.typography.bodySmall,
                    color = coverAccent(course.coverSeed),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

fun formatStudyDuration(seconds: Long): String = when {
    seconds < 60 -> "${seconds} 秒"
    seconds < 3600 -> "${seconds / 60} 分钟"
    else -> "${seconds / 3600} 小时 ${(seconds % 3600) / 60} 分"
}

/** Read a picked document's bytes off the main thread. */
suspend fun readUriBytes(context: Context, uri: Uri): ByteArray? =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
    }

suspend fun readUriName(context: Context, uri: Uri): String =
    withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "导入文件"
    }

/**
 * Write export bytes into cache/exports (covered by file_paths.xml) and
 * share through FileProvider. Returns false when writing/sharing failed.
 */
suspend fun shareExportFile(
    context: Context,
    fileName: String,
    bytes: ByteArray,
    mimeType: String,
): Boolean {
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(dir, fileName).apply { writeBytes(bytes) }
        }.getOrNull()
    } ?: return false
    return runCatching {
        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "导出 $fileName"))
        true
    }.getOrDefault(false)
}

fun safeFileName(title: String): String =
    title.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").ifBlank { "cognara-course" }.take(48)
