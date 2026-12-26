package com.cognara.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hand-drawn line icons (Canvas), so the app needs no icon-font dependency
 * and never falls back to single-character chips.
 */
@Composable
fun CognaraIcon(
    kind: String,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
    /**
     * Null (default) = decorative, skipped by screen readers because the
     * surrounding control/text already describes it. Pass a label only
     * when the icon itself carries the meaning.
     */
    contentDescription: String? = null,
) {
    Canvas(
        modifier = modifier.size(size).then(
            if (contentDescription != null) {
                Modifier.semantics { this.contentDescription = contentDescription }
            } else {
                Modifier
            },
        ),
    ) {
        val w = this.size.width
        val h = this.size.height
        val s = Stroke(width = w * 0.09f, cap = StrokeCap.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(w * x1, h * y1), Offset(w * x2, h * y2), strokeWidth = w * 0.09f, cap = StrokeCap.Round)
        fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) {
            if (filled) drawCircle(tint, w * r, Offset(w * cx, h * cy))
            else drawCircle(tint, w * r, Offset(w * cx, h * cy), style = s)
        }
        fun rect(x: Float, y: Float, rw: Float, rh: Float) =
            drawRoundRect(tint, Offset(w * x, h * y), Size(w * rw, h * rh), CornerRadius(w * 0.08f), style = s)
        fun poly(points: List<Pair<Float, Float>>, filled: Boolean = false) {
            val path = Path()
            points.forEachIndexed { i, p ->
                if (i == 0) path.moveTo(w * p.first, h * p.second)
                else path.lineTo(w * p.first, h * p.second)
            }
            path.close()
            if (filled) drawPath(path, tint) else drawPath(path, tint, style = s)
        }

        when (kind) {
            "classroom" -> { // board + play
                rect(0.12f, 0.14f, 0.76f, 0.56f)
                poly(listOf(0.44f to 0.30f, 0.44f to 0.54f, 0.64f to 0.42f), filled = true)
                line(0.50f, 0.70f, 0.50f, 0.84f); line(0.32f, 0.88f, 0.68f, 0.88f)
            }
            "courses" -> { // book
                rect(0.20f, 0.12f, 0.60f, 0.76f)
                line(0.34f, 0.12f, 0.34f, 0.88f)
                line(0.46f, 0.34f, 0.68f, 0.34f); line(0.46f, 0.50f, 0.68f, 0.50f)
            }
            "create" -> { circle(0.5f, 0.5f, 0.38f); line(0.5f, 0.32f, 0.5f, 0.68f); line(0.32f, 0.5f, 0.68f, 0.5f) }
            "review" -> { // bars
                line(0.16f, 0.86f, 0.86f, 0.86f)
                line(0.30f, 0.86f, 0.30f, 0.56f); line(0.50f, 0.86f, 0.50f, 0.34f); line(0.70f, 0.86f, 0.70f, 0.46f)
            }
            "me" -> { circle(0.5f, 0.34f, 0.18f); poly(listOf(0.22f to 0.88f, 0.30f to 0.64f, 0.70f to 0.64f, 0.78f to 0.88f)) }
            "settings" -> {
                circle(0.5f, 0.5f, 0.16f)
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    line(
                        0.5f + 0.26f * cos(a).toFloat(), 0.5f + 0.26f * sin(a).toFloat(),
                        0.5f + 0.38f * cos(a).toFloat(), 0.5f + 0.38f * sin(a).toFloat(),
                    )
                }
            }
            "play" -> poly(listOf(0.34f to 0.22f, 0.34f to 0.78f, 0.78f to 0.50f), filled = true)
            "pause" -> { line(0.38f, 0.24f, 0.38f, 0.76f); line(0.62f, 0.24f, 0.62f, 0.76f) }
            "next" -> { poly(listOf(0.24f to 0.24f, 0.24f to 0.76f, 0.62f to 0.50f), filled = true); line(0.74f, 0.24f, 0.74f, 0.76f) }
            "prev" -> { poly(listOf(0.76f to 0.24f, 0.76f to 0.76f, 0.38f to 0.50f), filled = true); line(0.26f, 0.24f, 0.26f, 0.76f) }
            "hand" -> { // raised hand, simplified
                line(0.36f, 0.88f, 0.36f, 0.44f); line(0.48f, 0.88f, 0.48f, 0.30f)
                line(0.60f, 0.88f, 0.60f, 0.36f); line(0.72f, 0.88f, 0.72f, 0.52f)
                line(0.36f, 0.88f, 0.72f, 0.88f)
            }
            "share" -> {
                circle(0.28f, 0.50f, 0.11f); circle(0.72f, 0.24f, 0.11f); circle(0.72f, 0.76f, 0.11f)
                line(0.38f, 0.44f, 0.62f, 0.30f); line(0.38f, 0.56f, 0.62f, 0.70f)
            }
            "trash" -> { rect(0.28f, 0.30f, 0.44f, 0.56f); line(0.20f, 0.30f, 0.80f, 0.30f); line(0.42f, 0.18f, 0.58f, 0.18f) }
            "check" -> { line(0.20f, 0.54f, 0.42f, 0.76f); line(0.42f, 0.76f, 0.80f, 0.28f) }
            "close" -> { line(0.28f, 0.28f, 0.72f, 0.72f); line(0.72f, 0.28f, 0.28f, 0.72f) }
            "send" -> poly(listOf(0.16f to 0.50f, 0.84f to 0.18f, 0.62f to 0.84f, 0.46f to 0.60f), filled = true)
            "spark" -> poly(
                listOf(0.5f to 0.10f, 0.60f to 0.40f, 0.90f to 0.5f, 0.60f to 0.60f, 0.5f to 0.90f, 0.40f to 0.60f, 0.10f to 0.5f, 0.40f to 0.40f),
                filled = true,
            )
            "download" -> { line(0.5f, 0.16f, 0.5f, 0.62f); line(0.32f, 0.46f, 0.5f, 0.64f); line(0.68f, 0.46f, 0.5f, 0.64f); line(0.22f, 0.84f, 0.78f, 0.84f) }
            "upload" -> { line(0.5f, 0.64f, 0.5f, 0.18f); line(0.32f, 0.34f, 0.5f, 0.16f); line(0.68f, 0.34f, 0.5f, 0.16f); line(0.22f, 0.84f, 0.78f, 0.84f) }
            "refresh" -> {
                drawArc(tint, 40f, 280f, false, Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.64f), style = s)
                poly(listOf(0.78f to 0.14f, 0.86f to 0.36f, 0.62f to 0.34f), filled = true)
            }
            "board" -> { rect(0.12f, 0.16f, 0.76f, 0.54f); line(0.26f, 0.36f, 0.60f, 0.36f); line(0.26f, 0.52f, 0.46f, 0.52f); line(0.34f, 0.70f, 0.26f, 0.88f); line(0.66f, 0.70f, 0.74f, 0.88f) }
            "list" -> { line(0.30f, 0.30f, 0.82f, 0.30f); line(0.30f, 0.50f, 0.82f, 0.50f); line(0.30f, 0.70f, 0.82f, 0.70f); circle(0.18f, 0.30f, 0.04f, true); circle(0.18f, 0.50f, 0.04f, true); circle(0.18f, 0.70f, 0.04f, true) }
            "voice" -> { poly(listOf(0.22f to 0.42f, 0.38f to 0.42f, 0.60f to 0.24f, 0.60f to 0.76f, 0.38f to 0.58f, 0.22f to 0.58f), filled = true); drawArc(tint, -50f, 100f, false, Offset(w * 0.52f, h * 0.28f), Size(w * 0.40f, h * 0.44f), style = s) }
            "back" -> { line(0.66f, 0.20f, 0.34f, 0.50f); line(0.34f, 0.50f, 0.66f, 0.80f) }
            "up" -> { line(0.24f, 0.62f, 0.50f, 0.36f); line(0.50f, 0.36f, 0.76f, 0.62f) }
            "down" -> { line(0.24f, 0.38f, 0.50f, 0.64f); line(0.50f, 0.64f, 0.76f, 0.38f) }
            "quiz" -> { circle(0.5f, 0.5f, 0.38f); line(0.40f, 0.38f, 0.52f, 0.30f); line(0.52f, 0.30f, 0.62f, 0.40f); line(0.62f, 0.40f, 0.50f, 0.54f); circle(0.5f, 0.70f, 0.045f, true) }
            "sim" -> { line(0.16f, 0.84f, 0.86f, 0.84f); line(0.16f, 0.84f, 0.16f, 0.16f); drawArc(tint, 180f, 180f, false, Offset(w * 0.24f, h * 0.30f), Size(w * 0.56f, h * 0.54f), style = s) }
            "pbl" -> { rect(0.18f, 0.20f, 0.64f, 0.62f); line(0.34f, 0.40f, 0.44f, 0.50f); line(0.44f, 0.50f, 0.66f, 0.30f) }
            "mind" -> { circle(0.5f, 0.5f, 0.13f, true); circle(0.22f, 0.24f, 0.09f); circle(0.80f, 0.28f, 0.09f); circle(0.26f, 0.78f, 0.09f); circle(0.78f, 0.76f, 0.09f); line(0.42f, 0.42f, 0.28f, 0.30f); line(0.58f, 0.42f, 0.73f, 0.33f); line(0.42f, 0.58f, 0.31f, 0.72f); line(0.58f, 0.58f, 0.72f, 0.70f) }
            "code" -> { line(0.38f, 0.30f, 0.18f, 0.50f); line(0.18f, 0.50f, 0.38f, 0.70f); line(0.62f, 0.30f, 0.82f, 0.50f); line(0.82f, 0.50f, 0.62f, 0.70f) }
            "search" -> { circle(0.42f, 0.42f, 0.28f); line(0.62f, 0.62f, 0.84f, 0.84f) }
            "mic" -> { rect(0.40f, 0.12f, 0.20f, 0.44f); drawArc(tint, 0f, 180f, false, Offset(w * 0.26f, h * 0.30f), Size(w * 0.48f, h * 0.48f), style = s); line(0.5f, 0.78f, 0.5f, 0.90f); line(0.36f, 0.90f, 0.64f, 0.90f) }
            "folder" -> { poly(listOf(0.14f to 0.78f, 0.14f to 0.26f, 0.40f to 0.26f, 0.50f to 0.38f, 0.86f to 0.38f, 0.86f to 0.78f)) }
            "link" -> { drawArc(tint, 90f, 270f, false, Offset(w * 0.10f, h * 0.34f), Size(w * 0.44f, h * 0.32f), style = s); drawArc(tint, -90f, 270f, false, Offset(w * 0.46f, h * 0.34f), Size(w * 0.44f, h * 0.32f), style = s) }
            "file" -> { poly(listOf(0.28f to 0.88f, 0.28f to 0.12f, 0.58f to 0.12f, 0.76f to 0.30f, 0.76f to 0.88f)); line(0.58f, 0.12f, 0.58f, 0.30f); line(0.58f, 0.30f, 0.76f, 0.30f); line(0.40f, 0.52f, 0.64f, 0.52f); line(0.40f, 0.68f, 0.64f, 0.68f) }
            "image" -> { rect(0.14f, 0.18f, 0.72f, 0.64f); circle(0.34f, 0.38f, 0.07f, true); poly(listOf(0.14f to 0.76f, 0.40f to 0.52f, 0.56f to 0.66f, 0.68f to 0.56f, 0.86f to 0.72f)) }
            "game" -> { poly(listOf(0.24f to 0.34f, 0.76f to 0.34f, 0.88f to 0.68f, 0.72f to 0.78f, 0.60f to 0.62f, 0.40f to 0.62f, 0.28f to 0.78f, 0.12f to 0.68f)); line(0.30f, 0.50f, 0.44f, 0.50f); line(0.37f, 0.43f, 0.37f, 0.57f); circle(0.64f, 0.46f, 0.04f, true); circle(0.74f, 0.56f, 0.04f, true) }
            "edit" -> { poly(listOf(0.18f to 0.82f, 0.24f to 0.58f, 0.66f to 0.16f, 0.84f to 0.34f, 0.42f to 0.76f)); line(0.58f, 0.24f, 0.76f, 0.42f) }
            "expand" -> { line(0.16f, 0.36f, 0.16f, 0.16f); line(0.16f, 0.16f, 0.36f, 0.16f); line(0.64f, 0.16f, 0.84f, 0.16f); line(0.84f, 0.16f, 0.84f, 0.36f); line(0.84f, 0.64f, 0.84f, 0.84f); line(0.84f, 0.84f, 0.64f, 0.84f); line(0.36f, 0.84f, 0.16f, 0.84f); line(0.16f, 0.84f, 0.16f, 0.64f) }
            "subtitle" -> { rect(0.10f, 0.24f, 0.80f, 0.52f); line(0.22f, 0.62f, 0.52f, 0.62f); line(0.60f, 0.62f, 0.78f, 0.62f); line(0.22f, 0.44f, 0.78f, 0.44f) }
            "speed" -> { drawArc(tint, 150f, 240f, false, Offset(w * 0.14f, h * 0.14f), Size(w * 0.72f, h * 0.72f), style = s); line(0.5f, 0.52f, 0.68f, 0.34f); circle(0.5f, 0.52f, 0.05f, true) }
            "library" -> { line(0.24f, 0.16f, 0.24f, 0.84f); line(0.42f, 0.16f, 0.42f, 0.84f); line(0.60f, 0.20f, 0.78f, 0.82f); line(0.16f, 0.84f, 0.86f, 0.84f) }
            "clock" -> { circle(0.5f, 0.5f, 0.38f); line(0.5f, 0.32f, 0.5f, 0.52f); line(0.5f, 0.52f, 0.66f, 0.60f) }
            "flame" -> { poly(listOf(0.5f to 0.10f, 0.66f to 0.36f, 0.78f to 0.56f, 0.70f to 0.80f, 0.52f to 0.90f, 0.34f to 0.82f, 0.24f to 0.60f, 0.36f to 0.38f, 0.44f to 0.52f)) }
            "target" -> { circle(0.5f, 0.5f, 0.38f); circle(0.5f, 0.5f, 0.24f); circle(0.5f, 0.5f, 0.09f, true) }
            "stop" -> { rect(0.26f, 0.26f, 0.48f, 0.48f) }
            "chat" -> { poly(listOf(0.16f to 0.20f, 0.84f to 0.20f, 0.84f to 0.64f, 0.44f to 0.64f, 0.28f to 0.82f, 0.28f to 0.64f, 0.16f to 0.64f)); line(0.30f, 0.38f, 0.70f, 0.38f); line(0.30f, 0.52f, 0.56f, 0.52f) }
            "wand" -> { line(0.22f, 0.78f, 0.62f, 0.38f); poly(listOf(0.72f to 0.12f, 0.78f to 0.30f, 0.94f to 0.34f, 0.80f to 0.42f, 0.78f to 0.58f, 0.70f to 0.44f, 0.56f to 0.42f, 0.66f to 0.32f), filled = true) }
            "at" -> { circle(0.5f, 0.5f, 0.38f); circle(0.5f, 0.5f, 0.16f); line(0.66f, 0.42f, 0.66f, 0.62f) }
            "skip" -> { poly(listOf(0.18f to 0.24f, 0.18f to 0.76f, 0.50f to 0.50f), filled = true); poly(listOf(0.48f to 0.24f, 0.48f to 0.76f, 0.80f to 0.50f), filled = true) }
            "copy" -> { rect(0.30f, 0.30f, 0.52f, 0.56f); poly(listOf(0.70f to 0.30f, 0.70f to 0.14f, 0.18f to 0.14f, 0.18f to 0.70f, 0.30f to 0.70f)) }
            "users" -> { circle(0.38f, 0.36f, 0.17f); poly(listOf(0.14f to 0.86f, 0.20f to 0.62f, 0.56f to 0.62f, 0.62f to 0.86f)); circle(0.70f, 0.40f, 0.13f); line(0.68f, 0.64f, 0.82f, 0.66f); line(0.82f, 0.66f, 0.88f, 0.86f) }
            "key" -> { circle(0.36f, 0.62f, 0.22f); line(0.52f, 0.46f, 0.84f, 0.14f); line(0.70f, 0.28f, 0.82f, 0.40f); line(0.60f, 0.38f, 0.70f, 0.48f) }
            "compress" -> { line(0.16f, 0.16f, 0.40f, 0.40f); poly(listOf(0.16f to 0.34f, 0.16f to 0.16f, 0.34f to 0.16f)); line(0.84f, 0.84f, 0.60f, 0.60f); poly(listOf(0.84f to 0.66f, 0.84f to 0.84f, 0.66f to 0.84f)); line(0.84f, 0.16f, 0.60f, 0.40f); poly(listOf(0.66f to 0.16f, 0.84f to 0.16f, 0.84f to 0.34f)); line(0.16f, 0.84f, 0.40f, 0.60f); poly(listOf(0.16f to 0.66f, 0.16f to 0.84f, 0.34f to 0.84f)) }
            "cloud" -> { drawArc(tint, 180f, 180f, false, Offset(w * 0.10f, h * 0.34f), Size(w * 0.44f, h * 0.44f), style = s); drawArc(tint, 270f, 180f, false, Offset(w * 0.42f, h * 0.18f), Size(w * 0.46f, h * 0.52f), style = s); line(0.14f, 0.78f, 0.86f, 0.78f); line(0.50f, 0.86f, 0.50f, 0.62f); line(0.38f, 0.72f, 0.50f, 0.60f); line(0.62f, 0.72f, 0.50f, 0.60f) }
            "wave" -> { line(0.14f, 0.42f, 0.14f, 0.58f); line(0.30f, 0.28f, 0.30f, 0.72f); line(0.46f, 0.16f, 0.46f, 0.84f); line(0.62f, 0.32f, 0.62f, 0.68f); line(0.78f, 0.22f, 0.78f, 0.78f); line(0.90f, 0.42f, 0.90f, 0.58f) }
            else -> circle(0.5f, 0.5f, 0.34f)
        }
    }
}
