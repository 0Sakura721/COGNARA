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

// All exports run through CognaraViewModel.exportBytes (one at a time,
// progress + cancel in the app shell, application-context sharing), so
// switching tabs mid-export cannot lose or duplicate the work. The
// scope parameter is kept for call-site compatibility and unused.

fun exportCourseZip(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
) {
    viewModel.exportBytes(
        context, "ZIP 课程包", safeFileName(course.title) + ".zip", "application/zip",
    ) {
        runCatching { ZipExporter.export(course) }.getOrNull()
    }
}

fun exportCoursePptx(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
) {
    viewModel.exportBytes(
        context,
        "PPTX 幻灯片",
        safeFileName(course.title) + ".pptx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    ) {
        runCatching { PptxExporter.export(course) }.getOrNull()
    }
}

fun exportCourseText(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
    markdown: Boolean,
) {
    val label = if (markdown) "Markdown" else "JSON"
    viewModel.exportBytes(
        context,
        label,
        safeFileName(course.title) + if (markdown) ".md" else ".json",
        if (markdown) "text/markdown" else "application/json",
    ) {
        runCatching {
            val text = if (markdown) Exporter.toMarkdown(course) else Exporter.toJson(course)
            text.takeIf { it.isNotBlank() }?.toByteArray(Charsets.UTF_8)
        }.getOrNull()
    }
}

fun shareReportImage(
    context: Context,
    scope: CoroutineScope,
    viewModel: CognaraViewModel,
    course: Course,
    attempts: List<AttemptRecord>,
) {
    val data = ReportImage.buildData(course, attempts)
    viewModel.exportBytes(context, "课后报告图", ReportImage.fileName(data), "image/png") {
        runCatching { ReportImage.renderPng(data) }.getOrNull()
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
