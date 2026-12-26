package com.cognara.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cognara.app.data.Course
import kotlinx.coroutines.delay

private enum class Tab(val label: String, val icon: String) {
    HOME("首页", "courses"),
    CLASSROOM("课堂", "classroom"),
    CREATE("创建", "create"),
    REVIEW("复习", "review"),
    ME("我的", "me"),
}

@Composable
fun CognaraApp(viewModel: CognaraViewModel = viewModel()) {
    val settings by viewModel.settings.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val message by viewModel.message.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()

    // Saveable so rotation / process recreation does not dump the user back
    // to the home tab or lose the course they were in.
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var openCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    // Home hero / entry chips prefill the create page.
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

    // If the open course disappears (deleted), release the id so the bottom
    // bar comes back. The grace delay covers a just-generated course whose
    // id is set before the courses flow emits it.
    // Switching profiles closes any open course: it belongs to the old
    // profile and must not stay on screen under the new one. The previous
    // id is saveable so rotation/process restore does not close it.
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
                                        onBack = { tab = Tab.HOME },
                                    )
                                } else {
                                    EmptyClassroom(onCreate = { goCreate("", "") })
                                }
                            }
                            tab == Tab.HOME -> CoursesScreen(
                                viewModel = viewModel,
                                onOpenProfiles = { tab = Tab.ME },
                                onOpenCourse = { openCourseId = it.id },
                                onCreate = { goCreate("", "") },
                                onCreateWithTopic = { topic -> goCreate(topic, "") },
                                onCreateEntry = { entry -> goCreate("", entry) },
                            )
                            tab == Tab.CREATE -> CreateScreen(
                                viewModel = viewModel,
                                onOpenCourse = { course: Course ->
                                    openCourseId = course.id
                                    tab = Tab.CLASSROOM
                                },
                                onGoSettings = { tab = Tab.ME },
                                initialTopic = createTopic,
                                initialEntry = createEntry,
                                prefillKey = createPrefillKey,
                            )
                            tab == Tab.REVIEW -> ReviewScreen(
                                viewModel = viewModel,
                                onOpenCourse = { openCourseId = it.id },
                            )
                            tab == Tab.ME -> SettingsScreen(viewModel = viewModel)
                        }
                    }
                    // Five tabs always visible except inside an opened course
                    // (back button returns); no entry is ever hidden.
                    if (openCourseId == null) {
                        BottomBar(current = tab, onSelect = { tab = it })
                    }
                }

                exportProgress?.let { progress ->
                    Card(
                        border = BorderStroke(1.dp, cognaraTokens().divider),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 88.dp)
                            .fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(Modifier.size(20.dp))
                            Text(
                                progress,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            TextButton(onClick = { viewModel.cancelExport() }) {
                                Text("取消")
                            }
                        }
                    }
                }

                message?.let { text ->
                    Snackbar(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 88.dp)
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
        Button(onClick = onCreate) { Text("创建课堂") }
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    val tokens = cognaraTokens()
    // Flat chat-style bar: 1dp divider on top, no shadow. IME +
    // navigation-bar insets are consumed exactly here, once.
    Column(Modifier.fillMaxWidth().background(tokens.bottomBar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(tokens.divider))
        Row(
            Modifier
                .fillMaxWidth()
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
                        modifier = Modifier.weight(1f)
                            .heightIn(min = 56.dp)
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                                this.selected = selected
                            }
                            .clickable { onSelect(item) }
                            .padding(vertical = 4.dp),
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .background(cognaraHeroBrush()),
                            contentAlignment = Alignment.Center,
                        ) {
                            CognaraIcon("create", size = 28.dp, tint = tokens.onHero)
                        }
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (selected) tokens.bottomBarIndicator else Color.Transparent,
                            )
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                                this.selected = selected
                            }
                            .clickable { onSelect(item) }
                            .padding(vertical = 8.dp),
                    ) {
                        CognaraIcon(
                            item.icon,
                            size = 24.dp,
                            tint = if (selected) {
                                tokens.onBottomBarIndicator
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                tokens.onBottomBarIndicator
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
