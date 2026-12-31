package com.cognara.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 「成长」复习页（工作台式）：顶栏 + 统计网格 + 课后报告 + 错题本 + 掌握度网格 + 作答记录。 */
@Composable
fun ReviewScreen(
    viewModel: CognaraViewModel,
    onOpenCourse: (Course) -> Unit,
    onOpenKnowledge: () -> Unit = {},
    onOpenCourseAtScene: (Course, Int) -> Unit = { course, _ -> onOpenCourse(course) },
) {
    val t = cognaraTokens()
    val attempts by viewModel.attempts.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val docs by viewModel.docs.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showKnowledge by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    if (showKnowledge) {
        BackHandler { showKnowledge = false }
        KnowledgeScreen(viewModel = viewModel, onBack = { showKnowledge = false })
        return
    }

    val totalQuestions = remember(attempts) { attempts.sumOf { it.total } }
    val totalCorrect = remember(attempts) { attempts.sumOf { it.correct } }
    val accuracy = if (totalQuestions > 0) totalCorrect * 100 / totalQuestions else 0
    val totalStudySeconds = remember(courses) { courses.sumOf { it.studySeconds } }
    val streak = remember(attempts) { studyStreakDays(attempts.map { it.at }) }
    var visibleAttempts by remember { mutableStateOf(50) }
    val dateFormat = remember { SimpleDateFormat("MM-dd HH:mm", Locale.CHINA) }

    val wrongBook = remember(attempts) {
        attempts
            .filter { it.total > 0 && it.correct < it.total }
            .groupBy { it.courseId + "|" + it.sceneTitle }
            .map { (_, group) -> group.maxByOrNull { it.at }!! }
            .sortedByDescending { it.at }
    }
    val reportCourse = remember(courses) {
        courses.filter { it.completed }.maxByOrNull { it.updatedAt }
            ?: courses.maxByOrNull { it.updatedAt }
    }
    val latestAttempt = remember(attempts) { attempts.maxByOrNull { it.at } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Box(Modifier.padding(horizontal = WorkbenchGutter).padding(top = 10.dp)) {
                WorkbenchTopBar(
                    title = "复习成长",
                    subtitle = "温故而知新 · 每一次作答，都让下一次课堂更精准",
                )
            }
        }

        item {
            Column(Modifier.padding(horizontal = WorkbenchGutter), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WorkbenchSectionHeader("学习概览", trailingText = "连续 ${streak} 天")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("连续学习", "$streak 天", Modifier.weight(1f))
                    StatCard("总正确率", "$accuracy%", Modifier.weight(1f))
                    StatCard("累计时长", formatStudyDuration(totalStudySeconds), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard("作答次数", "${attempts.size}", Modifier.weight(1f))
                    StatCard("累计题数", "$totalQuestions", Modifier.weight(1f))
                    StatCard("完成课程", "${courses.count { it.completed }} 门", Modifier.weight(1f))
                }

                PaperCard(onClick = { showKnowledge = true }) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AtelierIconTile("library", size = 46.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("知识库", style = AtelierTheme.text.titleMedium, color = t.ink)
                            Text(
                                if (docs.isEmpty()) "导入课文、笔记、链接，生成时 @引用"
                                else "${docs.size} 份资料 · ${docs.map { it.folder }.distinct().size} 个文件夹",
                                style = AtelierTheme.text.bodySmall,
                                color = t.softInk,
                            )
                        }
                        CognaraIcon("chevron_right", size = 18.dp, tint = t.softInk)
                    }
                }
            }
        }

        if (reportCourse != null) {
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    WorkbenchSectionHeader("课后报告", trailingText = "最近一节课")
                }
            }
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    PaperCard {
                        Column {
                            CourseCover(reportCourse, height = 84.dp)
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        reportCourse.title,
                                        style = AtelierTheme.text.titleMedium,
                                        color = t.ink,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                    )
                                    SourceTag(if (reportCourse.completed) "已完成" else "进行中")
                                }
                                Text(
                                    "共 ${reportCourse.scenes.size} 个场景 · 学习 ${formatStudyDuration(reportCourse.studySeconds)}" +
                                        if (reportCourse.mastery > 0) " · 掌握度 ${reportCourse.mastery}%" else "",
                                    style = AtelierTheme.text.bodySmall,
                                    color = t.softInk,
                                )
                                if (latestAttempt != null) {
                                    Text(
                                        "最近测验：「${latestAttempt.sceneTitle}」${latestAttempt.correct}/${latestAttempt.total}",
                                        style = AtelierTheme.text.bodySmall,
                                        color = t.softInk,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AtelierSecondaryButton(
                                        text = if (reportCourse.completed) "再学一遍" else "继续上课",
                                        icon = "play",
                                        onClick = { onOpenCourse(reportCourse) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    AtelierPrimaryButton(
                                        text = "分享报告图",
                                        icon = "share",
                                        onClick = {
                                            shareReportImage(context, scope, viewModel, reportCourse, attempts)
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                WorkbenchSectionHeader("错题本", count = wrongBook.size, trailingText = "点按回到错题场景重练")
            }
        }
        if (wrongBook.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    AtelierEmptyState(
                        icon = if (attempts.isEmpty()) "quiz" else "trophy",
                        title = if (attempts.isEmpty()) "错题本还是空的" else "暂时没有错题",
                        body = if (attempts.isEmpty()) {
                            "还没有作答记录。完成课堂测验或游戏后，答错的场景会出现在这里。"
                        } else {
                            "太棒了，保持这个状态，继续向星环深处进发！"
                        },
                    )
                }
            }
        }
        items(wrongBook, key = { "wrong-" + it.id }) { attempt ->
            val course = courses.firstOrNull { it.id == attempt.courseId }
            Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                PaperCard(
                    onClick = if (course != null) {
                        {
                            // Land on the wrong-question scene itself,
                            // not wherever the course left off. Attempts
                            // record the scene title, so match by title.
                            val sceneIndex = course.scenes.indexOfFirst {
                                it.title == attempt.sceneTitle
                            }
                            if (sceneIndex >= 0) {
                                onOpenCourseAtScene(course, sceneIndex)
                            } else {
                                viewModel.showMessage(
                                    "错题场景「${attempt.sceneTitle}」已不在这门课里，先打开课程看看",
                                )
                                onOpenCourse(course)
                            }
                        }
                    } else {
                        null
                    },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(42.dp).clip(CircleShape).background(t.warm.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CognaraIcon("quiz", size = 20.dp, tint = t.warm)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                attempt.sceneTitle,
                                style = AtelierTheme.text.titleSmall,
                                color = t.ink,
                                maxLines = 1,
                            )
                            Text(
                                "${attempt.courseTitle} · 对 ${attempt.correct}/${attempt.total} · ${dateFormat.format(Date(attempt.at))}",
                                style = AtelierTheme.text.bodySmall,
                                color = t.softInk,
                            )
                        }
                        if (course != null) {
                            Text("去重练", style = AtelierTheme.text.labelLarge, color = t.accent)
                        }
                    }
                }
            }
        }

        if (courses.isNotEmpty()) {
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    WorkbenchSectionHeader("课程掌握度", count = courses.size, trailingText = "点按打开课程")
                }
            }
            items(courses.chunked(2), key = { row -> "mastery-" + row.first().id }) { rowCourses ->
                Row(
                    modifier = Modifier.padding(horizontal = WorkbenchGutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowCourses.forEach { course ->
                        Box(Modifier.weight(1f)) {
                            PaperCard(onClick = { onOpenCourse(course) }) {
                                Column {
                                    CourseCover(course, height = 54.dp)
                                    Column(
                                        Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            course.title,
                                            style = AtelierTheme.text.titleSmall,
                                            color = t.ink,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                if (course.mastery > 0) "掌握 ${course.mastery}%" else "未测验",
                                                style = AtelierTheme.text.labelLarge,
                                                color = t.accent,
                                                maxLines = 1,
                                            )
                                            Spacer(Modifier.weight(1f))
                                            AtelierIconButton(
                                                icon = "share",
                                                label = "分享报告",
                                                onClick = {
                                                    shareReportImage(context, scope, viewModel, course, attempts)
                                                },
                                            )
                                        }
                                        AtelierProgressBar(progress = course.mastery / 100f, height = 4.dp)
                                        Text(
                                            "${course.scenes.size} 个场景 · 学习 ${formatStudyDuration(course.studySeconds)}",
                                            style = AtelierTheme.text.bodySmall,
                                            color = t.softInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (rowCourses.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        item {
            Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                WorkbenchSectionHeader("作答记录", count = attempts.size) {
                    if (attempts.isNotEmpty()) {
                        AtelierSecondaryButton(
                            text = "清空",
                            icon = "trash",
                            onClick = { showClearConfirm = true },
                            shape = AtelierButtonShape.Pill,
                            compact = true,
                        )
                    }
                }
            }
        }
        if (attempts.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    AtelierEmptyState(
                        icon = "chart",
                        title = "还没有作答记录",
                        body = "完成任意课堂的测验后，这里会记录每一次成绩与成长曲线。",
                    )
                }
            }
        }
        items(attempts.take(visibleAttempts), key = { it.id }) { attempt ->
            Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                PaperCard {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(t.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            CognaraIcon(
                                if (attempt.total > 0 && attempt.correct == attempt.total) "check" else "quiz",
                                size = 20.dp,
                                tint = t.accent,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(attempt.courseTitle, style = AtelierTheme.text.titleSmall, color = t.ink, maxLines = 1)
                            Text(
                                "${attempt.sceneTitle} · ${dateFormat.format(Date(attempt.at))}",
                                style = AtelierTheme.text.bodySmall,
                                color = t.softInk,
                            )
                        }
                        Text(
                            "${attempt.correct}/${attempt.total}",
                            style = AtelierTheme.text.titleMedium,
                            color = t.accent,
                        )
                    }
                }
            }
        }
        if (attempts.size > visibleAttempts) {
            item {
                Box(Modifier.padding(horizontal = WorkbenchGutter)) {
                    AtelierSecondaryButton(
                        text = "加载更多（已显示 $visibleAttempts / ${attempts.size}）",
                        onClick = { visibleAttempts += 50 },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空作答记录") },
            text = {
                Text(
                    "确定清空当前档案的全部 ${attempts.size} 条作答记录吗？" +
                        "错题本和正确率统计会一起清掉，此操作不可恢复。",
                )
            },
            confirmButton = {
                Button(onClick = {
                    showClearConfirm = false
                    viewModel.clearAttempts()
                }) { Text("清空") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
        )
    }
}

@Composable
internal fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    val t = cognaraTokens()
    val icon = when {
        label.contains("连续") -> "flame"
        label.contains("正确") -> "target"
        label.contains("时长") -> "clock"
        label.contains("作答") -> "quiz"
        label.contains("题数") -> "list"
        label.contains("课程") -> "trophy"
        else -> "chart"
    }
    PaperCard(modifier = modifier, containerColor = t.card) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CognaraIcon(icon, size = 16.dp, tint = t.accent)
                Spacer(Modifier.width(6.dp))
                Text(label, style = AtelierTheme.text.labelMedium, color = t.softInk, maxLines = 1)
            }
            Text(
                value,
                style = AtelierTheme.text.statValue,
                color = t.ink,
                maxLines = 1,
            )
        }
    }
}
