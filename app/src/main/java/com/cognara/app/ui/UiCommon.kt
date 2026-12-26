package com.cognara.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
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

/** HH:mm label for a chat timestamp. */
fun formatChatTime(at: Long): String =
    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(at))

/**
 * Telegram-style chat bubble used by the discussion panel and the agent
 * workbench: themed in/out colours, coloured sender name inside the
 * bubble for other people (own messages show no name, group-chat style),
 * a small tail corner on the avatar side, and an optional HH:mm stamp
 * right-aligned under the text inside the same bubble.
 */
@Composable
fun ChatBubble(
    name: String,
    text: String,
    mine: Boolean,
    modifier: Modifier = Modifier,
    icon: String? = null,
    timeLabel: String? = null,
) {
    val tokens = cognaraTokens()
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!mine) {
            AvatarBadge(name, 34.dp, icon)
            Spacer(Modifier.width(8.dp))
        }
        Box(
            Modifier
                .weight(1f, fill = false)
                .widthIn(max = 320.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (mine) 18.dp else 4.dp,
                        bottomEnd = if (mine) 4.dp else 18.dp,
                    ),
                )
                .background(if (mine) tokens.bubbleOut else tokens.bubbleIn)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Column {
                if (!mine) {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = tokens.nameAccent,
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (mine) tokens.onBubbleOut else tokens.onBubbleIn,
                )
                if (!timeLabel.isNullOrBlank()) {
                    Text(
                        timeLabel,
                        fontSize = 11.sp,
                        color = if (mine) tokens.bubbleMetaOut else tokens.bubbleMetaIn,
                        modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                    )
                }
            }
        }
        if (mine) {
            Spacer(Modifier.width(8.dp))
            AvatarBadge(name, 34.dp, icon)
        }
    }
}

/**
 * Flat-card outline: 1dp theme divider, no shadow. Corner ladder used
 * across the app: cards 16dp, controls 12dp, bubbles 18dp, pills 24dp.
 */
@Composable
fun Modifier.flatCardBorder(shape: RoundedCornerShape = RoundedCornerShape(16.dp)): Modifier =
    border(1.dp, cognaraTokens().divider, shape)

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
    Card(
        colors = CardDefaults.cardColors(containerColor = cognaraTokens().card),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.flatCardBorder(),
    ) {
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

/**
 * Procedural course cover: seed palette gradient + a deterministic
 * geometric pattern (one of four families by seed) drawn on Canvas —
 * concentric arcs, dot field, diagonal weave, or orbiting nodes — so
 * every course gets distinct art with no image assets. Pattern points
 * are remembered per seed; drawing itself is a handful of primitives.
 * Decorative: cleared from semantics (the card describes the course).
 */
@Composable
fun CourseCover(course: Course, height: Dp = 92.dp) {
    val seed = course.coverSeed
    // Deterministic pseudo-random layout per seed (stable across recompositions).
    val pattern = remember(seed) {
        val random = Random(seed.toLong() * 2654435761L)
        CoverPattern(
            family = (seed and 0x7fffffff) % 4,
            dots = List(26) { random.nextFloat() to random.nextFloat() },
            phase = random.nextFloat() * (PI.toFloat() * 2f),
            ringCount = 3 + random.nextInt(3),
        )
    }
    Box(
        Modifier.fillMaxWidth().height(height)
            .background(coverBrush(seed))
            .clearAndSetSemantics { },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            val white = Color.White
            when (pattern.family) {
                0 -> {
                    // Concentric arcs from the bottom-right corner.
                    val center = Offset(w * 0.92f, h * 1.05f)
                    for (i in 0 until pattern.ringCount) {
                        val radius = h * (0.45f + i * 0.34f)
                        drawCircle(
                            color = white.copy(alpha = 0.16f - i * 0.025f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = h * 0.045f),
                        )
                    }
                    drawCircle(white.copy(alpha = 0.20f), h * 0.16f, center)
                }
                1 -> {
                    // Dot field, denser/brighter toward the top-right.
                    pattern.dots.forEachIndexed { index, (fx, fy) ->
                        val radius = h * (0.018f + (index % 4) * 0.008f)
                        drawCircle(
                            color = white.copy(alpha = 0.10f + fx * 0.22f),
                            radius = radius,
                            center = Offset(w * fx, h * fy),
                        )
                    }
                    drawCircle(
                        white.copy(alpha = 0.14f), h * 0.52f,
                        Offset(w * 1.02f, h * -0.08f),
                    )
                }
                2 -> {
                    // Diagonal weave lines.
                    val spacing = h * 0.30f
                    var x = -h
                    var i = 0
                    while (x < w + h) {
                        drawLine(
                            color = white.copy(alpha = if (i % 2 == 0) 0.15f else 0.07f),
                            start = Offset(x, h),
                            end = Offset(x + h * 0.85f, 0f),
                            strokeWidth = h * 0.05f,
                        )
                        x += spacing
                        i++
                    }
                    drawCircle(
                        white.copy(alpha = 0.18f), h * 0.30f,
                        Offset(w * 0.86f, h * 0.30f),
                    )
                }
                else -> {
                    // Orbiting nodes around a hub (mind-map feel).
                    val hub = Offset(w * 0.80f, h * 0.46f)
                    val orbit = h * 0.62f
                    drawCircle(
                        white.copy(alpha = 0.18f), orbit, hub,
                        style = Stroke(width = h * 0.03f),
                    )
                    for (i in 0 until 6) {
                        val angle = pattern.phase + i * (PI.toFloat() * 2f / 6f)
                        val node = Offset(
                            hub.x + cos(angle) * orbit,
                            hub.y + sin(angle) * orbit * 0.72f,
                        )
                        drawLine(
                            white.copy(alpha = 0.22f), hub, node,
                            strokeWidth = h * 0.025f,
                        )
                        drawCircle(
                            white.copy(alpha = 0.30f),
                            h * (0.045f + (i % 3) * 0.02f), node,
                        )
                    }
                    drawCircle(white.copy(alpha = 0.34f), h * 0.10f, hub)
                }
            }
            // Soft highlight sweep, top-left.
            val sweep = Path().apply {
                moveTo(0f, 0f)
                lineTo(w * 0.55f, 0f)
                lineTo(w * 0.30f, h)
                lineTo(0f, h)
                close()
            }
            drawPath(sweep, white.copy(alpha = 0.06f))
            drawRect(
                white.copy(alpha = 0.10f),
                topLeft = Offset(0f, h - h * 0.035f),
                size = Size(w, h * 0.035f),
            )
        }
        // Scrim over the cover art so white cover text keeps contrast
        // on light seed palettes.
        Box(
            Modifier.matchParentSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.16f)),
        )
        Column(
            Modifier.align(Alignment.BottomStart).padding(16.dp),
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
                CognaraIcon("check", size = 13.dp, tint = coverAccent(seed))
                Spacer(Modifier.width(4.dp))
                Text(
                    "已完成",
                    style = MaterialTheme.typography.bodySmall,
                    color = coverAccent(seed),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private data class CoverPattern(
    val family: Int,
    val dots: List<Pair<Float, Float>>,
    val phase: Float,
    val ringCount: Int,
)

/** Avatar colour block for a local profile (initial + seed gradient). */
@Composable
fun ProfileAvatar(name: String, colorSeed: Int, size: Dp = 44.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(coverBrush(colorSeed)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).ifBlank { "档" },
            color = Color.White,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium,
        )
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
