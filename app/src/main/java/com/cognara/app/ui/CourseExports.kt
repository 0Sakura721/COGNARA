package com.cognara.app.ui

import android.content.Context
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.Course
import com.cognara.app.data.SceneType
import com.cognara.app.engine.Exporter
import com.cognara.app.engine.PptxExporter
import com.cognara.app.engine.ReportImage
import com.cognara.app.engine.ZipExporter
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun exportCourseZip(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
) {
    scope.launch {
        val bytes = withContext(Dispatchers.Default) {
            runCatching { ZipExporter.export(course) }.getOrNull()
        }
        val ok = bytes != null && shareExportFile(
            context, safeFileName(course.title) + ".zip", bytes, "application/zip",
        )
        if (!ok) viewModel.showMessage("导出 ZIP 失败")
    }
}

fun exportCoursePptx(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
) {
    scope.launch {
        val bytes = withContext(Dispatchers.Default) {
            runCatching { PptxExporter.export(course) }.getOrNull()
        }
        val ok = bytes != null && shareExportFile(
            context,
            safeFileName(course.title) + ".pptx",
            bytes,
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        )
        if (!ok) viewModel.showMessage("导出 PPTX 失败")
    }
}

fun exportCourseText(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
    markdown: Boolean,
) {
    scope.launch {
        val text = withContext(Dispatchers.Default) {
            runCatching {
                if (markdown) Exporter.toMarkdown(course) else Exporter.toJson(course)
            }.getOrNull()
        }
        if (text.isNullOrBlank()) {
            viewModel.showMessage(if (markdown) "导出 Markdown 失败" else "导出 JSON 失败")
        } else {
            shareText(context, course.title, text)
        }
    }
}

fun shareReportImage(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
    attempts: List<AttemptRecord>,
) {
    scope.launch {
        val data = ReportImage.buildData(course, attempts)
        val bytes = withContext(Dispatchers.Default) {
            runCatching { ReportImage.renderPng(data) }.getOrNull()
        }
        val ok = bytes != null && bytes.isNotEmpty() && shareExportFile(
            context, ReportImage.fileName(data), bytes, "image/png",
        )
        if (!ok) viewModel.showMessage("生成课后报告图失败")
    }
}

fun sceneTypeIcon(type: SceneType): String = when (type.name) {
    "QUIZ" -> "quiz"
    "SIM" -> "sim"
    "PBL" -> "pbl"
    "MINDMAP" -> "mind"
    "CODE" -> "code"
    "GAME" -> "game"
    else -> "classroom"
}

fun studyStreakDays(attemptTimes: List<Long>): Int {
    if (attemptTimes.isEmpty()) return 0
    fun dayKey(time: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = time
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
    val days = attemptTimes.map { dayKey(it) }.toSet()
    val cursor = Calendar.getInstance()
    cursor.timeInMillis = dayKey(System.currentTimeMillis())
    if (cursor.timeInMillis !in days) {
        cursor.add(Calendar.DAY_OF_YEAR, -1)
        if (cursor.timeInMillis !in days) return 0
    }
    var streak = 0
    while (cursor.timeInMillis in days) {
        streak++
        cursor.add(Calendar.DAY_OF_YEAR, -1)
    }
    return streak
}
