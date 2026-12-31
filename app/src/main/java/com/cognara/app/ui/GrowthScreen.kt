package com.cognara.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cognara.app.data.Course
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 全新「成长」复习页：仪表盘 + 错题诊断卡 + 课后报告 + 掌握度雷达列表 */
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
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Box(Modifier.padding(horizontal = 20.dp)) {
                AtelierHeader(
                    eyebrow = "GROWTH · 成长档案",
                    title = "温故而知新",
                    subtitle = "每一次作答，都在让下一次课堂更精准。",
                )
            }
        }

        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(44.dp).clip(CircleShape).background(t.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            CognaraIcon("library", size = 22.dp, tint = t.accent)
                        }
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
                Box(Modifier.padding(horizontal = 20.dp)) {
                    SectionHeader("课后报告", "target")
                }
            }
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    PaperCard {
                        Column {
                            CourseCover(reportCourse, height = 88.dp)
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Box(Modifier.padding(horizontal = 20.dp)) {
                SectionHeader("错题本", "quiz")
            }
        }
        if (wrongBook.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    PaperCard(containerColor = t.paper) {
                        Text(
                            if (attempts.isEmpty()) {
                                "还没有作答记录。完成课堂测验或游戏后，答错的场景会出现在这里。"
                            } else {
                                "太棒了，暂时没有错题，保持这个状态！"
                            },
                            style = AtelierTheme.text.bodyMedium,
                            color = t.softInk,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            }
        }
        items(wrongBook, key = { "wrong-" + it.id }) { attempt ->
            val course = courses.firstOrNull { it.id == attempt.courseId }
            Box(Modifier.padding(horizontal = 20.dp)) {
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
                        Modifier.fillMaxWidth().padding(16.dp),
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
                Box(Modifier.padding(horizontal = 20.dp)) {
                    Text("课程掌握度", style = AtelierTheme.text.titleLarge, color = t.ink)
                }
            }
            items(courses, key = { "mastery-" + it.id }) { course ->
                Box(Modifier.padding(horizontal = 20.dp)) {
                    PaperCard(onClick = { onOpenCourse(course) }) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(coverBrush(course.coverSeed)))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    course.title,
                                    style = AtelierTheme.text.titleSmall,
                                    color = t.ink,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    if (course.mastery > 0) "${course.mastery}%" else "未测验",
                                    color = t.accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { course.mastery / 100f },
                                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                                color = t.accent,
                                trackColor = t.hairline,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "学习时长 ${formatStudyDuration(course.studySeconds)}",
                                    style = AtelierTheme.text.bodySmall,
                                    color = t.softInk,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = {
                                    shareReportImage(context, scope, viewModel, course, attempts)
                                }) { Text("分享报告") }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("作答记录", style = AtelierTheme.text.titleLarge, color = t.ink, modifier = Modifier.weight(1f))
                if (attempts.isNotEmpty()) {
                    TextButton(onClick = { showClearConfirm = true }) { Text("清空") }
                }
            }
        }
        if (attempts.isEmpty()) {
            item {
                Box(Modifier.padding(horizontal = 20.dp)) {
                    Text("完成任意课堂的测验后，这里会记录每一次成绩。", style = AtelierTheme.text.bodyMedium, color = t.softInk)
                }
            }
        }
        items(attempts.take(visibleAttempts), key = { it.id }) { attempt ->
            Box(Modifier.padding(horizontal = 20.dp)) {
                PaperCard {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
                Box(Modifier.padding(horizontal = 20.dp)) {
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
    PaperCard(modifier = modifier, containerColor = t.card) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                value,
                style = AtelierTheme.text.headlineSmall,
                color = t.accent,
                maxLines = 1,
            )
            Text(label, style = AtelierTheme.text.bodySmall, color = t.softInk, maxLines = 1)
        }
    }
}
