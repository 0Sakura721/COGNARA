package com.cognara.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plain data behind the shareable after-class report image (unit-testable). */
data class ReportData(
    val courseTitle: String,
    val masteryPercent: Int,
    /** Null when the course has no graded attempts yet (shown as 未测验). */
    val accuracyPercent: Int?,
    val studySeconds: Long,
    val sceneCount: Int,
    val completed: Boolean,
    val dateLabel: String,
) {
    val accuracyLabel: String get() = accuracyPercent?.let { "$it%" } ?: "未测验"
    val masteryLabel: String get() = "$masteryPercent%"
    val studyLabel: String get() = ReportImage.formatDuration(studySeconds)
}

/**
 * After-class report share image, drawn with Android Canvas (no web container,
 * no screenshot of the Compose tree). COGNARA palette: deep teal flowing
 * into violet, matching the brand gradient used in the app.
 */
object ReportImage {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    // Brand colors mirrored from ui/Theme.kt (engine must not depend on ui).
    private const val TEAL = 0xFF0E6B5C.toInt()
    private const val TEAL_BLUE = 0xFF1D7A8C.toInt()
    private const val VIOLET = 0xFF5B4BC4.toInt()
    private const val INK = 0xFF1D2422.toInt()
    private const val MUTED = 0xFF4C554F.toInt()
    private const val CARD = 0xFFFFFFFF.toInt()

    fun buildData(
        course: Course,
        attempts: List<AttemptRecord>,
        dateMillis: Long = System.currentTimeMillis(),
    ): ReportData {
        val mine = attempts.filter { it.courseId == course.id && it.total > 0 }
        val total = mine.sumOf { it.total }
        val correct = mine.sumOf { it.correct.coerceIn(0, it.total) }
        return ReportData(
            courseTitle = course.title.ifBlank { "COGNARA 课堂" },
            masteryPercent = course.mastery.coerceIn(0, 100),
            accuracyPercent = if (total > 0) correct * 100 / total else null,
            studySeconds = course.studySeconds.coerceAtLeast(0L),
            sceneCount = course.scenes.size,
            completed = course.completed,
            dateLabel = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(dateMillis)),
        )
    }

    fun formatDuration(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        return when {
            safe < 60 -> "$safe 秒"
            safe < 3600 -> "${safe / 60} 分钟"
            else -> "${safe / 3600} 小时 ${(safe % 3600) / 60} 分"
        }
    }

    fun fileName(data: ReportData): String {
        val safe = data.courseTitle
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .ifBlank { "cognara" }
            .take(40)
        return "COGNARA课后报告-$safe.png"
    }

    /** Render the report as PNG bytes. Call off the main thread. */
    fun renderPng(data: ReportData): ByteArray {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            draw(Canvas(bitmap), data)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    /** Write the PNG under cache/exports (FileProvider-covered); null on failure. */
    fun savePng(context: Context, data: ReportData): File? = runCatching {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        File(dir, fileName(data)).apply { writeBytes(renderPng(data)) }
    }.getOrNull()

    private fun draw(canvas: Canvas, data: ReportData) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Brand gradient background.
        paint.shader = LinearGradient(
            0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
            intArrayOf(TEAL, TEAL_BLUE, VIOLET), null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null

        // Decorative flat circles, echoing the course covers.
        paint.color = 0x24FFFFFF
        canvas.drawCircle(WIDTH - 60f, 180f, 260f, paint)
        paint.color = 0x1AFFFFFF
        canvas.drawCircle(40f, HEIGHT - 120f, 300f, paint)

        // Header.
        paint.color = CARD
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 54f
        canvas.drawText("COGNARA", 84f, 150f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 36f
        paint.color = 0xD9FFFFFF.toInt()
        canvas.drawText("课后报告", 84f, 210f, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(data.dateLabel, WIDTH - 84f, 150f, paint)
        paint.textAlign = Paint.Align.LEFT

        // White card.
        val card = RectF(64f, 280f, WIDTH - 64f, HEIGHT - 190f)
        paint.color = CARD
        canvas.drawRoundRect(card, 48f, 48f, paint)

        var y = card.top + 110f
        val left = card.left + 64f
        val right = card.right - 64f

        // Course title, wrapped to at most three lines.
        paint.color = INK
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 62f
        val titleLines = wrap(data.courseTitle, paint, right - left).take(3)
        titleLines.forEach { line ->
            canvas.drawText(line, left, y, paint)
            y += 78f
        }
        y += 6f

        paint.typeface = Typeface.DEFAULT
        paint.textSize = 36f
        paint.color = MUTED
        val status = if (data.completed) "已完成这节课" else "正在学习中"
        canvas.drawText("$status · 共 ${data.sceneCount} 个场景", left, y, paint)
        y += 70f

        // Mastery progress bar.
        paint.color = 0xFFE9EBF2.toInt()
        canvas.drawRoundRect(RectF(left, y, right, y + 28f), 14f, 14f, paint)
        val filled = (right - left) * data.masteryPercent / 100f
        if (filled > 0f) {
            paint.shader = LinearGradient(
                left, y, right, y, intArrayOf(TEAL, VIOLET), null, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(RectF(left, y, left + filled, y + 28f), 14f, 14f, paint)
            paint.shader = null
        }
        y += 110f

        // Stat rows: label left, big value right.
        val rows = listOf(
            "掌握度" to data.masteryLabel,
            "测验正确率" to data.accuracyLabel,
            "本课学习时长" to data.studyLabel,
        )
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) {
                paint.color = 0xFFE9EBF2.toInt()
                canvas.drawRect(left, y - 64f, right, y - 62f, paint)
            }
            paint.color = MUTED
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 40f
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, left, y, paint)
            paint.color = TEAL
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 64f
            paint.textAlign = Paint.Align.RIGHT
            canvas.drawText(value, right, y + 8f, paint)
            paint.textAlign = Paint.Align.LEFT
            y += 130f
        }

        // Footer.
        paint.color = 0xD9FFFFFF.toInt()
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 34f
        canvas.drawText("多智能体互动课堂 · 全原生渲染", 84f, HEIGHT - 84f, paint)
    }

    /** Greedy character wrap using the paint's own measurements. */
    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var rest = text
        while (rest.isNotEmpty()) {
            val count = paint.breakText(rest, true, maxWidth, null)
            if (count <= 0) break
            if (count >= rest.length) {
                lines.add(rest)
                break
            }
            lines.add(rest.substring(0, count))
            rest = rest.substring(count).trimStart()
        }
        return lines.ifEmpty { listOf(text) }
    }
}
