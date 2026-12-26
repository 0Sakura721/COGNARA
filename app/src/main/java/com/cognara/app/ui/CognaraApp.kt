package com.cognara.app.ui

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cognara.app.data.Course
import kotlinx.coroutines.delay

private enum class Tab(val label: String, val icon: String) {
    HOME("今日", "home"),
    GROWTH("成长", "review"),
    CREATE("工坊", "create"),
    LIBRARY("资料", "folder"),
    ME("我的", "me"),
}

@Composable
fun CognaraApp(viewModel: CognaraViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val message by viewModel.message.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var openCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    var createTopic by rememberSaveable { mutableStateOf("") }
    var createEntry by rememberSaveable { mutableStateOf("") }
    var createPrefillKey by rememberSaveable { mutableIntStateOf(0) }

    fun goCreate(topic: String, entry: String) {
        createTopic = topic
        createEntry = entry
        createPrefillKey++
        tab = Tab.CREATE
    }

    LaunchedEffect(message) {
        if (message != null) {
            delay(3600)
            viewModel.clearMessage()
        }
    }

    var previousProfileId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(settings.activeProfileId) {
        val previous = previousProfileId
        if (previous != null && previous != settings.activeProfileId) {
            openCourseId = null
        }
        previousProfileId = settings.activeProfileId
    }

    LaunchedEffect(openCourseId, courses) {
        val id = openCourseId
        if (id != null && courses.none { it.id == id }) {
            delay(2000)
            if (openCourseId == id) openCourseId = null
        }
    }

    CognaraTheme(settings.themeMode, settings.themePresetId) {
        val t = cognaraTokens()
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = t.paper,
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
                            tab == Tab.HOME -> CoursesScreen(
                                viewModel = viewModel,
                                onOpenProfiles = { tab = Tab.ME },
                                onOpenCourse = { openCourseId = it.id },
                                onCreate = { goCreate("", "") },
                                onCreateWithTopic = { topic -> goCreate(topic, "") },
                                onCreateEntry = { entry -> goCreate("", entry) },
                                onOpenKnowledge = { tab = Tab.LIBRARY },
                            )
                            tab == Tab.GROWTH -> ReviewScreen(
                                viewModel = viewModel,
                                onOpenCourse = { openCourseId = it.id },
                                onOpenKnowledge = { tab = Tab.LIBRARY },
                            )
                            tab == Tab.CREATE -> CreateScreen(
                                viewModel = viewModel,
                                onOpenCourse = { course: Course ->
                                    openCourseId = course.id
                                },
                                onGoSettings = { tab = Tab.ME },
                                initialTopic = createTopic,
                                initialEntry = createEntry,
                                prefillKey = createPrefillKey,
                            )
                            tab == Tab.LIBRARY -> KnowledgeScreen(
                                viewModel = viewModel,
                                onBack = { tab = Tab.HOME },
                            )
                            tab == Tab.ME -> SettingsScreen(viewModel = viewModel)
                        }
                    }
                    if (openCourseId == null) {
                        AtelierDock(current = tab, onSelect = { tab = it })
                    }
                }

                exportProgress?.let { progress ->
                    PaperCard(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp, vertical = 100.dp)
                            .fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp), color = t.accent)
                            Text(
                                progress,
                                style = MaterialTheme.typography.bodyMedium,
                                color = t.ink,
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            TextButton(onClick = { viewModel.cancelExport() }) {
                                Text("取消")
                            }
                        }
                    }
                }

                message?.let { text ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 24.dp, vertical = if (openCourseId == null) 96.dp else 92.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(t.ink)
                            .clickable { viewModel.clearMessage() }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .fillMaxWidth(),
                    ) {
                        Text(
                            text,
                            color = t.paper,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 全新悬浮 Dock：五栏对称布局，中央「工坊」为凸起实色圆钮，
 * 左右各两枚极简图标标签。点击立即响应，无入场延迟。
 */
@Composable
private fun AtelierDock(current: Tab, onSelect: (Tab) -> Unit) {
    val t = cognaraTokens()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(t.paper)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(t.card)
                .border(1.dp, t.hairline, RoundedCornerShape(28.dp))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { item ->
                val selected = item == current
                if (item == Tab.CREATE) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(if (selected) t.ink else t.accent)
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                                this.selected = selected
                            }
                            .clickable { onSelect(item) },
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon(item.icon, size = 24.dp, tint = t.onAccent)
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) t.accentSoft else Color.Transparent)
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                                this.selected = selected
                            }
                            .clickable { onSelect(item) }
                            .padding(vertical = 6.dp),
                    ) {
                        CognaraIcon(
                            item.icon,
                            size = 20.dp,
                            tint = if (selected) t.onAccentSoft else t.softInk,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            item.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) t.onAccentSoft else t.softInk,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
