package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cognara.app.data.Course
import kotlinx.coroutines.delay

private enum class Tab(val label: String, val icon: String) {
    CLASSROOM("课堂", "classroom"),
    COURSES("课程", "courses"),
    CREATE("创建", "create"),
    REVIEW("复习", "review"),
    ME("我的", "me"),
}

@Composable
fun CognaraApp(viewModel: CognaraViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val message by viewModel.message.collectAsState()

    var tab by remember { mutableStateOf(Tab.COURSES) }
    var openCourseId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(message) {
        if (message != null) {
            delay(3600)
            viewModel.clearMessage()
        }
    }

    CognaraTheme(settings.themeMode) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val openCourse = courses.firstOrNull { it.id == openCourseId }
                        when {
                            openCourse != null -> ClassroomScreen(
                                course = openCourse,
                                viewModel = viewModel,
                                onBack = { openCourseId = null },
                            )
                            tab == Tab.CLASSROOM -> {
                                val recent = courses.maxByOrNull { it.updatedAt }
                                if (recent != null) {
                                    ClassroomScreen(
                                        course = recent,
                                        viewModel = viewModel,
                                        onBack = { tab = Tab.COURSES },
                                    )
                                } else {
                                    EmptyClassroom(onCreate = { tab = Tab.CREATE })
                                }
                            }
                            tab == Tab.COURSES -> CoursesScreen(
                                viewModel = viewModel,
                                onOpenCourse = { openCourseId = it.id },
                                onCreate = { tab = Tab.CREATE },
                            )
                            tab == Tab.CREATE -> CreateScreen(
                                viewModel = viewModel,
                                onOpenCourse = { course: Course ->
                                    openCourseId = course.id
                                    tab = Tab.CLASSROOM
                                },
                                onGoSettings = { tab = Tab.ME },
                            )
                            tab == Tab.REVIEW -> ReviewScreen(
                                viewModel = viewModel,
                                onOpenCourse = { openCourseId = it.id },
                            )
                            tab == Tab.ME -> SettingsScreen(viewModel = viewModel)
                        }
                    }
                    if (openCourseId == null) {
                        BottomBar(current = tab, onSelect = { tab = it })
                    }
                }

                message?.let { text ->
                    Snackbar(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 86.dp)
                            .clickable { viewModel.clearMessage() },
                    ) {
                        Text(text)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyClassroom(onCreate: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CognaraIcon("classroom", size = 64.dp, tint = MaterialTheme.colorScheme.primary)
        Text(
            "还没有可上的课",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            "去「创建」输入一句话主题，生成你的第一堂课。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        androidx.compose.material3.Button(onClick = onCreate) { Text("创建课堂") }
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    // IME + navigation-bar insets are consumed exactly here, once.
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEach { item ->
            val selected = item == current
            if (item == Tab.CREATE) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).clickable { onSelect(item) },
                ) {
                    Box(
                        Modifier.size(52.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon("create", size = 28.dp, tint = MaterialTheme.colorScheme.onPrimary)
                    }
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else androidx.compose.ui.graphics.Color.Transparent,
                        )
                        .clickable { onSelect(item) }
                        .padding(vertical = 8.dp),
                ) {
                    CognaraIcon(
                        item.icon,
                        size = 24.dp,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
