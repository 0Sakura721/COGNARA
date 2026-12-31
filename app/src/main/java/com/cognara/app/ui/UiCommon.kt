package com.cognara.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.cognara.app.data.Course
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 圆形头像：纯色块 + 首字（真实角色名首字或矢量图标，非占位字符） */
@Composable
fun AvatarBadge(name: String, size: Dp = 38.dp, icon: String? = null) {
    val t = cognaraTokens()
    val palette = listOf(
        Color(0xFF235C48) to Color(0xFFF5F2EA),
        Color(0xFFB94F2B) to Color(0xFFFFF6F0),
        Color(0xFF1F4FE0) to Color(0xFFF2F5FF),
        Color(0xFF6E4C9E) to Color(0xFFF8F2FF),
    )
    val pair = palette[((name.hashCode() % palette.size) + palette.size) % palette.size]
    Box(
        modifier = Modifier.size(size).clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        if (t.dark) pair.first.copy(red = (pair.first.red * 1.4f).coerceAtMost(1f)) else pair.first,
                        t.brandViolet,
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = if (t.dark) 0.22f else 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            CognaraIcon(icon, size = size * 0.52f, tint = pair.second)
        } else {
            Text(
                name.take(1).ifBlank { "师" },
                color = pair.second,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.38f).sp,
            )
        }
    }
}

fun formatChatTime(at: Long): String =
    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(at))

@Composable
fun ChatBubble(
    name: String,
    text: String,
    mine: Boolean,
    modifier: Modifier = Modifier,
    icon: String? = null,
    timeLabel: String? = null,
) {
    val t = cognaraTokens()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top,
    ) {
        if (!mine) {
            AvatarBadge(name, 32.dp, icon)
            Spacer(Modifier.width(10.dp))
        }
        Column(
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 290.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    style = AtelierTheme.text.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (mine) t.softInk else t.accent,
                )
                if (!timeLabel.isNullOrBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(timeLabel, fontSize = 11.sp, color = t.softInk)
                }
            }
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .clip(
                        RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (mine) 16.dp else 4.dp,
                            bottomEnd = if (mine) 4.dp else 16.dp,
                        ),
                    )
                    .background(if (mine) t.bubbleOut else t.bubbleIn)
                    .border(1.dp, if (mine) Color.Transparent else t.hairline, RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text,
                    style = AtelierTheme.text.bodyLarge,
                    color = if (mine) t.onBubbleOut else t.onBubbleIn,
                )
            }
        }
    }
}

@Composable
fun Modifier.flatCardBorder(shape: RoundedCornerShape = RoundedCornerShape(20.dp)): Modifier =
    border(1.dp, cognaraTokens().hairline, shape)

@Composable
fun SectionHeader(title: String, icon: String, trailing: @Composable (() -> Unit)? = null) {
    val t = cognaraTokens()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AtelierIconTile(icon, size = 34.dp)
        Text(title, style = AtelierTheme.text.titleLarge, color = t.ink)
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(t.hairline, Color.Transparent))),
        )
        trailing?.invoke()
    }
}

@Composable
fun EmptyHint(icon: String, title: String, body: String) {
    AtelierEmptyState(icon = icon, title = title, body = body)
}

@Composable
fun EmptyHint(
    icon: String,
    title: String,
    body: String,
    actionLabel: String,
    actionIcon: String? = null,
    onAction: () -> Unit,
) {
    AtelierEmptyState(
        icon = icon,
        title = title,
        body = body,
        actionLabel = actionLabel,
        actionIcon = actionIcon,
        onAction = onAction,
    )
}

@Composable
fun CourseCover(course: Course, height: Dp = 92.dp) {
    Box(
        Modifier.fillMaxWidth().height(height).clearAndSetSemantics { },
    ) {
        AtelierCoverArt(
            seed = course.coverSeed,
            typeLabel = course.scenes.firstOrNull()?.type?.label ?: "课堂",
            modifier = Modifier.fillMaxWidth().height(height),
        )
    }
}

@Composable
fun ProfileAvatar(name: String, colorSeed: Int, size: Dp = 44.dp) {
    val t = cognaraTokens()
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(coverBrush(colorSeed))
            .border(1.5.dp, t.star.copy(alpha = 0.65f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).ifBlank { "档" },
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = AtelierTheme.text.titleMedium,
        )
    }
}

fun formatStudyDuration(seconds: Long): String = when {
    seconds < 60 -> "${seconds} 秒"
    seconds < 3600 -> "${seconds / 60} 分钟"
    else -> "${seconds / 3600} 小时 ${(seconds % 3600) / 60} 分"
}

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
