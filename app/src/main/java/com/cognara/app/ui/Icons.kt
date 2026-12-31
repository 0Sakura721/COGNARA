package com.cognara.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 矢量线性图标集（24x24 网格，Lucide 路径数据）。
 * 解析后的 [Path] 按路径字符串缓存，单次绘制只做矩阵缩放与描边。
 */
private data class IconSpec(
    val strokePaths: List<String> = emptyList(),
    val fillPaths: List<String> = emptyList(),
)

private val iconSpecs: Map<String, IconSpec> = mapOf(
    "courses" to IconSpec(strokePaths = listOf(
        "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1 0-5H20",
    )),
    "home" to IconSpec(strokePaths = listOf("M3 10.5 12 3l9 7.5", "M5 9.5V21h14V9.5", "M9 21v-6h6v6")),
    "classroom" to IconSpec(strokePaths = listOf(
        "M2 3h20", "M4 3v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V3",
        "M12 16v3", "M8 21l4-2 4 2",
    ), fillPaths = listOf("M10 8l4 2-4 2V8z")),
    "create" to IconSpec(strokePaths = listOf("M12 5v14", "M5 12h14")),
    "plus" to IconSpec(strokePaths = listOf("M12 5v14", "M5 12h14")),
    "review" to IconSpec(strokePaths = listOf(
        "M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8",
        "M3 3v5h5", "M12 7v5l4 2",
    )),
    "me" to IconSpec(strokePaths = listOf("M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2", "M12 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8z")),
    "settings" to IconSpec(strokePaths = listOf(
        "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
        "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z",
    )),
    "play" to IconSpec(fillPaths = listOf("M6 3.5v17a1 1 0 0 0 1.54.84l13-8.5a1 1 0 0 0 0-1.68l-13-8.5A1 1 0 0 0 6 3.5z")),
    "pause" to IconSpec(fillPaths = listOf("M6 4h4v16H6z", "M14 4h4v16h-4z")),
    "next" to IconSpec(fillPaths = listOf("M5 4.5v15a.8.8 0 0 0 1.23.67L17 13.5V20h2V4h-2v6.5L6.23 3.83A.8.8 0 0 0 5 4.5z")),
    "prev" to IconSpec(fillPaths = listOf("M19 4.5v15a.8.8 0 0 1-1.23.67L7 13.5V20H5V4h2v6.5l10.77-6.67A.8.8 0 0 1 19 4.5z")),
    "skip" to IconSpec(strokePaths = listOf("M5 5v14", "M20 5v14"), fillPaths = listOf("M8 5.5v13l10-6.5-10-6.5z")),
    "hand" to IconSpec(strokePaths = listOf(
        "M18 11V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2",
        "M14 10V4a2 2 0 0 0-2-2a2 2 0 0 0-2 2v2",
        "M10 10.5V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2v8",
        "M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
    )),
    "share" to IconSpec(strokePaths = listOf("M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-8", "M16 6l-4-4-4 4", "M12 2v13")),
    "upload" to IconSpec(strokePaths = listOf("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "M17 8l-5-5-5 5", "M12 3v12")),
    "download" to IconSpec(strokePaths = listOf("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "M7 10l5 5 5-5", "M12 15V3")),
    "trash" to IconSpec(strokePaths = listOf("M3 6h18", "M8 6V4h8v2", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M10 11v6", "M14 11v6")),
    "check" to IconSpec(strokePaths = listOf("M20 6 9 17l-5-5")),
    "close" to IconSpec(strokePaths = listOf("M18 6 6 18", "M6 6l12 12")),
    "send" to IconSpec(strokePaths = listOf("M22 2 11 13", "M22 2 15 22l-4-9-9-4 20-7z")),
    "spark" to IconSpec(fillPaths = listOf("M12 2.5l2.4 6.6 6.6 2.4-6.6 2.4L12 21l-2.4-7.1L3 11.5l6.6-2.4L12 2.5z"), strokePaths = listOf("M19 3v4", "M17 5h4")),
    "sparkles" to IconSpec(strokePaths = listOf(
        "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9L12 3z",
        "M19 15l.9 2.1L22 18l-2.1.9L19 21l-.9-2.1L16 18l2.1-.9L19 15z",
        "M5 3l.7 1.8L7.5 5.5l-1.8.7L5 8l-.7-1.8L2.5 5.5l1.8-.7L5 3z",
    )),
    "refresh" to IconSpec(strokePaths = listOf("M21 12a9 9 0 0 1-15.5 6.3L3 16", "M3 21v-5h5", "M3 12a9 9 0 0 1 15.5-6.3L21 8", "M21 3v5h-5")),
    "board" to IconSpec(strokePaths = listOf("M2 3h20", "M4 3v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V3", "M12 16v5", "M8 21h8", "M7 8h6", "M7 11h4")),
    "list" to IconSpec(strokePaths = listOf("M8 6h13", "M8 12h13", "M8 18h13"), fillPaths = listOf("M3.5 5.5h1v1h-1z", "M3.5 11.5h1v1h-1z", "M3.5 17.5h1v1h-1z")),
    "voice" to IconSpec(strokePaths = listOf("M11 5 6 9H2v6h4l5 4V5z", "M15.5 8.5a5 5 0 0 1 0 7", "M19 5a10 10 0 0 1 0 14")),
    "back" to IconSpec(strokePaths = listOf("M19 12H5", "M12 19l-7-7 7-7")),
    "arrow_right" to IconSpec(strokePaths = listOf("M5 12h14", "M12 5l7 7-7 7")),
    "arrow_up_right" to IconSpec(strokePaths = listOf("M7 17 17 7", "M7 7h10v10")),
    "up" to IconSpec(strokePaths = listOf("M18 15l-6-6-6 6")),
    "down" to IconSpec(strokePaths = listOf("M6 9l6 6 6-6")),
    "more" to IconSpec(fillPaths = listOf("M5 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z", "M12 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z", "M19 10.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z")),
    "quiz" to IconSpec(strokePaths = listOf("M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3", "M12 17h.01", "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z")),
    "sim" to IconSpec(strokePaths = listOf("M3 3v18h18", "M7 15c2 0 3-8 5-8s3 5 5 5 2-3 3-3")),
    "pbl" to IconSpec(strokePaths = listOf("M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "M9 12l2 2 4-4")),
    "mind" to IconSpec(strokePaths = listOf(
        "M12 12m-3 0a3 3 0 1 0 6 0a3 3 0 1 0-6 0",
        "M5 5m-2 0a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        "M19 5m-2 0a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        "M5 19m-2 0a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        "M19 19m-2 0a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        "M9.8 9.8 6.5 6.5", "M14.2 9.8l3.3-3.3", "M9.8 14.2l-3.3 3.3", "M14.2 14.2l3.3 3.3",
    )),
    "code" to IconSpec(strokePaths = listOf("M16 18l6-6-6-6", "M8 6l-6 6 6 6")),
    "search" to IconSpec(strokePaths = listOf("M21 21l-4.35-4.35", "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16z")),
    "mic" to IconSpec(strokePaths = listOf("M12 2a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3z", "M19 10v1a7 7 0 0 1-14 0v-1", "M12 18v4", "M8 22h8")),
    "folder" to IconSpec(strokePaths = listOf("M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z")),
    "link" to IconSpec(strokePaths = listOf("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71", "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71")),
    "file" to IconSpec(strokePaths = listOf("M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z", "M14 2v6h6", "M8 13h8", "M8 17h5")),
    "image" to IconSpec(strokePaths = listOf("M19 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2z", "M8.5 8.5m-1.5 0a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0", "M21 15l-5-5L5 21")),
    "game" to IconSpec(strokePaths = listOf("M6 12h4", "M8 10v4", "M15 11h.01", "M18 13h.01", "M17.32 5H6.68a4 4 0 0 0-3.98 3.6L2 15.5A2.5 2.5 0 0 0 6.3 17l1.7-2h8l1.7 2a2.5 2.5 0 0 0 4.3-1.5l-.7-6.9A4 4 0 0 0 17.32 5z")),
    "edit" to IconSpec(strokePaths = listOf("M12 20h9", "M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z")),
    "expand" to IconSpec(strokePaths = listOf("M8 3H5a2 2 0 0 0-2 2v3", "M21 8V5a2 2 0 0 0-2-2h-3", "M3 16v3a2 2 0 0 0 2 2h3", "M16 21h3a2 2 0 0 0 2-2v-3")),
    "subtitle" to IconSpec(strokePaths = listOf("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z", "M7 9h6", "M7 12h10")),
    "speed" to IconSpec(strokePaths = listOf("M12 14l4-4", "M3.34 19a10 10 0 1 1 17.32 0")),
    "library" to IconSpec(strokePaths = listOf("M4 19.5A2.5 2.5 0 0 1 6.5 17H20", "M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z", "M8 7h8")),
    "clock" to IconSpec(strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M12 6v6l4 2")),
    "flame" to IconSpec(strokePaths = listOf("M8.5 14.5A2.5 2.5 0 0 0 11 12c0-1.38-.5-2-1-3-1.07-2.14-.22-4.05 2-6 .5 2.5 2 4.9 4 6.5 2 1.6 3 3.5 3 5.5a7 7 0 1 1-14 0c0-1.15.43-2.29 1-3a2.5 2.5 0 0 0 2.5 2.5z")),
    "target" to IconSpec(strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M12 6a6 6 0 1 0 0 12 6 6 0 0 0 0-12z"), fillPaths = listOf("M12 10a2 2 0 1 0 0 4 2 2 0 0 0 0-4z")),
    "stop" to IconSpec(fillPaths = listOf("M6 6h12v12H6z")),
    "chat" to IconSpec(strokePaths = listOf("M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z")),
    "wand" to IconSpec(strokePaths = listOf("M15 4V2", "M15 16v-2", "M8 9h2", "M20 9h2", "M17.8 11.8 19 13", "M15 9h0", "M17.8 6.2 19 5", "M3 21l9-9", "M12.2 6.2 11 5")),
    "at" to IconSpec(strokePaths = listOf("M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", "M16 8v1a4 4 0 0 0 8 0v-1a8 8 0 1 0-3 6.24")),
    "copy" to IconSpec(strokePaths = listOf("M9 9h11a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1V10a1 1 0 0 1 1-1z", "M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1")),
    "users" to IconSpec(strokePaths = listOf("M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2", "M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z", "M22 21v-2a4 4 0 0 0-3-3.87", "M16 3.13a4 4 0 0 1 0 7.75")),
    "key" to IconSpec(strokePaths = listOf("M21 2l-2 2m-7.61 7.61a5.5 5.5 0 1 1-7.778 7.778 5.5 5.5 0 0 1 7.777-7.777zm0 0L15.5 7.5m0 0l3 3L22 7l-3-3m-3.5 3.5L19 4")),
    "compress" to IconSpec(strokePaths = listOf("M4 14h6v6", "M20 10h-6V4", "M14 10l7-7", "M3 21l7-7")),
    "cloud" to IconSpec(strokePaths = listOf("M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9z")),
    "wave" to IconSpec(strokePaths = listOf("M2 12h2", "M6 8v8", "M10 4v16", "M14 7v10", "M18 10v4", "M22 12h0")),
    "bell" to IconSpec(strokePaths = listOf("M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9", "M10.3 21a1.94 1.94 0 0 0 3.4 0")),
    "compass" to IconSpec(strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M16.24 7.76l-2.12 6.36-6.36 2.12 2.12-6.36 6.36-2.12z")),
    "compass_badge" to IconSpec(strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z"), fillPaths = listOf("M16.5 7.5l-2.2 6.8-6.8 2.2 2.2-6.8 6.8-2.2z")),
    "book_open" to IconSpec(strokePaths = listOf("M2 3h6a4 4 0 0 1 4 4v14a3 3 0 0 0-3-3H2z", "M22 3h-6a4 4 0 0 0-4 4v14a3 3 0 0 1 3-3h7z")),
    "chevron_right" to IconSpec(strokePaths = listOf("M9 18l6-6-6-6")),
    "sliders" to IconSpec(strokePaths = listOf("M4 21v-7", "M4 10V3", "M12 21v-9", "M12 8V3", "M20 21v-5", "M20 12V3", "M1 14h6", "M9 8h6", "M17 16h6")),
    "calendar" to IconSpec(strokePaths = listOf("M8 2v4", "M16 2v4", "M3 10h18", "M19 4H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2z")),
    "sun" to IconSpec(strokePaths = listOf("M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z", "M12 2v2", "M12 20v2", "M4.93 4.93l1.41 1.41", "M17.66 17.66l1.41 1.41", "M2 12h2", "M20 12h2", "M6.34 17.66l-1.41 1.41", "M19.07 4.93l-1.41 1.41")),
    "moon" to IconSpec(strokePaths = listOf("M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z")),
    "orbit" to IconSpec(strokePaths = listOf("M12 12m-3 0a3 3 0 1 0 6 0a3 3 0 1 0-6 0", "M20.2 6.8a9 9 0 1 0 1.4 4.2", "M19 3v4", "M17 5h4")),
    "layers" to IconSpec(strokePaths = listOf("M12 2 2 7l10 5 10-5-10-5z", "M2 17l10 5 10-5", "M2 12l10 5 10-5")),
    "chart" to IconSpec(strokePaths = listOf("M3 3v18h18", "M7 15v3", "M12 10v8", "M17 6v12")),
    "trophy" to IconSpec(strokePaths = listOf("M8 21h8", "M12 17v4", "M7 4h10v6a5 5 0 0 1-10 0V4z", "M7 6H4a1 1 0 0 0-1 1c0 2.2 1.8 4 4 4", "M17 6h3a1 1 0 0 1 1 1c0 2.2-1.8 4-4 4")),
    "bookmark" to IconSpec(strokePaths = listOf("M19 21l-7-4-7 4V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2v16z")),
    "bolt" to IconSpec(strokePaths = listOf("M13 2 4.5 13.5H11L9.5 22 19 10h-6.5L13 2z")),
    "globe" to IconSpec(strokePaths = listOf("M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z", "M2 12h20", "M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z")),
    "grid" to IconSpec(strokePaths = listOf("M4 4h7v7H4z", "M13 4h7v7h-7z", "M4 13h7v7H4z", "M13 13h7v7h-7z")),
    "bulb" to IconSpec(strokePaths = listOf("M9 18h6", "M10 22h4", "M12 2a7 7 0 0 0-4 12.7c.6.5 1 1.4 1 2.3h6c0-.9.4-1.8 1-2.3A7 7 0 0 0 12 2z")),
    "route" to IconSpec(strokePaths = listOf("M6 19a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M18 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6z", "M6 16v-1a3 3 0 0 1 3-3h6a3 3 0 0 0 3-3")),
    "shield" to IconSpec(strokePaths = listOf("M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z")),
    "pen" to IconSpec(strokePaths = listOf("M17 3a2.85 2.83 0 1 1 4 4L7.5 20.5 2 22l1.5-5.5L17 3z")),
    "award" to IconSpec(strokePaths = listOf("M12 15a6 6 0 1 0 0-12 6 6 0 0 0 0 12z", "M8.5 14 7 22l5-3 5 3-1.5-8")),
    "presentation" to IconSpec(strokePaths = listOf("M2 3h20", "M4 3v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V3", "M12 17v4", "M8 21h8", "M7 8l3 3 3-4 4 5")),
    "quote" to IconSpec(fillPaths = listOf("M10 8c-3 1-5 3.5-5 7v1h5v-6H7.5C8 9 9 8.5 10 8.2V8z", "M20 8c-3 1-5 3.5-5 7v1h5v-6h-2.5c.5-1 1.5-1.5 2.5-1.8V8z")),
    "steps" to IconSpec(strokePaths = listOf("M4 20h4v-5h4v-5h4V5h4")),
    "data" to IconSpec(strokePaths = listOf("M12 3a7 3 0 1 0 0 6 7 3 0 0 0 0-6z", "M5 6v12c0 1.7 3.1 3 7 3s7-1.3 7-3V6", "M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3")),
    "star" to IconSpec(strokePaths = listOf("M12 2.5l2.9 6 6.6.9-4.8 4.6 1.2 6.5L12 17.4l-5.9 3.1 1.2-6.5L2.5 9.4l6.6-.9L12 2.5z")),
    "heart" to IconSpec(strokePaths = listOf("M19.8 4.6a5 5 0 0 0-7.1 0l-.7.7-.7-.7a5 5 0 1 0-7.1 7.1l7.8 7.8 7.8-7.8a5 5 0 0 0 0-7.1z")),
    "eye" to IconSpec(strokePaths = listOf("M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7-10-7-10-7z", "M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z")),
    "lock" to IconSpec(strokePaths = listOf("M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2z", "M8 11V7a4 4 0 0 1 8 0v4")),
)

private val parsedPathCache = HashMap<String, Path>()
private val strokeStyle = Stroke(
    width = 1f,
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
)

private fun cachedPath(data: String): Path =
    parsedPathCache.getOrPut(data) {
        PathParser().parsePathString(data).toPath()
    }

@Composable
fun CognaraIcon(
    kind: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = null,
) {
    val spec = iconSpecs[kind] ?: iconSpecs["compass"]!!
    val paths = remember(spec) {
        Pair(
            spec.strokePaths.map(::cachedPath),
            spec.fillPaths.map(::cachedPath),
        )
    }
    Canvas(
        modifier = modifier.size(size).then(
            if (contentDescription != null) {
                Modifier.semantics { this.contentDescription = contentDescription }
            } else {
                Modifier
            },
        ),
    ) {
        val unit = this.size.minDimension / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            val strokePx = Stroke(width = 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            paths.first.forEach { drawPath(it, tint, style = strokePx) }
            paths.second.forEach { drawPath(it, tint) }
        }
    }
}

/**
 * COGNARA 品牌星环标记：深蓝圆底 + 蓝紫倾斜星环 + 星光点。
 * 纯 Canvas 矢量绘制，任意尺寸清晰；[onDark] 时圆底改为半透明描边版。
 */
@Composable
fun CognaraBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    onDark: Boolean = false,
) {
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension / 2f
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        if (onDark) {
            drawCircle(Color.White.copy(alpha = 0.10f), r, c)
            drawCircle(Color.White.copy(alpha = 0.35f), r, c, style = DrawStroke(width = r * 0.045f))
        } else {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(CognaraBrand.deepSoft, CognaraBrand.deep),
                    center = Offset(c.x - r * 0.35f, c.y - r * 0.4f),
                    radius = r * 1.5f,
                ),
                radius = r,
                center = c,
            )
        }
        // 倾斜星环：椭圆描边渐变 + 环上星点
        rotate(degrees = -22f, pivot = c) {
            drawOval(
                brush = Brush.linearGradient(
                    colors = listOf(CognaraBrand.blue, CognaraBrand.violet, CognaraBrand.lavender),
                ),
                topLeft = Offset(c.x - r * 0.82f, c.y - r * 0.34f),
                size = androidx.compose.ui.geometry.Size(r * 1.64f, r * 0.68f),
                style = DrawStroke(width = r * 0.10f, cap = StrokeCap.Round),
            )
        }
        // 中央星核与星光
        drawCircle(CognaraBrand.star, r * 0.16f, c)
        drawCircle(Color.White, r * 0.07f, c)
        val sparkles = listOf(
            Offset(c.x + r * 0.52f, c.y - r * 0.55f) to r * 0.075f,
            Offset(c.x - r * 0.58f, c.y - r * 0.30f) to r * 0.055f,
            Offset(c.x + r * 0.30f, c.y + r * 0.62f) to r * 0.05f,
        )
        sparkles.forEach { (pos, rad) ->
            drawCircle(CognaraBrand.starSoft, rad, pos)
            drawLine(CognaraBrand.star.copy(alpha = 0.8f), Offset(pos.x - rad * 2.2f, pos.y), Offset(pos.x + rad * 2.2f, pos.y), rad * 0.55f, cap = StrokeCap.Round)
            drawLine(CognaraBrand.star.copy(alpha = 0.8f), Offset(pos.x, pos.y - rad * 2.2f), Offset(pos.x, pos.y + rad * 2.2f), rad * 0.55f, cap = StrokeCap.Round)
        }
    }
}
