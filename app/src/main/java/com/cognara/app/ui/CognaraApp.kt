package com.cognara.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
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
fun CognaraApp(
    viewModel: CognaraViewModel = viewModel(),
    sharedText: String? = null,
    onSharedTextConsumed: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsState()
    val settingsLoaded by viewModel.settingsLoaded.collectAsState()
    val courses by viewModel.courses.collectAsState()
    val message by viewModel.message.collectAsState()
    val exportProgress by viewModel.exportProgress.collectAsState()

    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var openCourseId by rememberSaveable { mutableStateOf<String?>(null) }
    // Scene to open at (wrong-question retry); -1 = resume progress.
    var openSceneIndex by rememberSaveable { mutableIntStateOf(-1) }
    var createTopic by rememberSaveable { mutableStateOf("") }
    var createEntry by rememberSaveable { mutableStateOf("") }
    var createPrefillKey by rememberSaveable { mutableIntStateOf(0) }

    data class Route(val courseId: String?, val tab: Tab)
    val route = Route(openCourseId, tab)

    fun goCreate(topic: String, entry: String) {
        createTopic = topic
        createEntry = entry
        createPrefillKey++
        tab = Tab.CREATE
    }

    // Shared-in text becomes a create topic exactly once.
    LaunchedEffect(sharedText) {
        val topic = sharedText?.trim().orEmpty()
        if (topic.isNotEmpty()) {
            openCourseId = null
            openSceneIndex = -1
            goCreate(topic.take(2000), "")
            onSharedTextConsumed()
        }
    }

    // System back: close the open course first, then fall back to the
    // home tab from any other tab; on home the system default (exit)
    // applies. Inner sub-pages (knowledge inside create/review, the
    // classroom drawer) register their own handlers closer to the leaf.
    BackHandler(enabled = openCourseId != null) {
        openCourseId = null
        openSceneIndex = -1
    }
    BackHandler(enabled = openCourseId == null && tab != Tab.HOME) {
        tab = Tab.HOME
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

    if (!settingsLoaded) {
        // Cold start: settings (theme mode / preset) have not arrived
        // yet. Rendering the real UI now would flash the default light
        // theme and then jump; show a neutral placeholder keyed to the
        // system dark mode instead until the first settings emission.
        val systemDark = isSystemInDarkTheme()
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        if (systemDark) {
                            listOf(CognaraBrand.deep, CognaraBrand.deepSoft)
                        } else {
                            listOf(Color(0xFFF5F6FC), Color(0xFFE6E8FF))
                        },
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CognaraBrandMark(size = 84.dp, onDark = systemDark)
                Spacer(Modifier.height(18.dp))
                Text(
                    "COGNARA",
                    color = if (systemDark) Color.White else CognaraBrand.deep,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "正在点亮星环…",
                    color = if (systemDark) CognaraBrand.lavender else Color(0xFF5B6284),
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(22.dp))
                CircularProgressIndicator(
                    color = if (systemDark) CognaraBrand.star else CognaraBrand.violet,
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        return
    }

    CognaraTheme(settings.themeMode, settings.themePresetId) {
        val t = cognaraTokens()
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = t.paper,
        ) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    AnimatedContent(
                        targetState = route,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        transitionSpec = {
                            val forward = when {
                                targetState.courseId != null && initialState.courseId == null -> true
                                targetState.courseId == null && initialState.courseId != null -> false
                                else -> targetState.tab.ordinal >= initialState.tab.ordinal
                            }
                            val dir = if (forward) 1 else -1
                            (fadeIn(animationSpec = tween(210)) +
                                slideInHorizontally(animationSpec = tween(240)) { dir * it / 10 } +
                                scaleIn(animationSpec = tween(240), initialScale = 0.985f))
                                .togetherWith(
                                    fadeOut(animationSpec = tween(150)) +
                                        slideOutHorizontally(animationSpec = tween(190)) { -dir * it / 14 },
                                )
                        },
                        label = "routeTransition",
                    ) { target ->
                        val openCourse = courses.firstOrNull { it.id == target.courseId }
                        when {
                            openCourse != null -> ClassroomScreen(
                                course = openCourse,
                                viewModel = viewModel,
                                onBack = {
                                    openCourseId = null
                                    openSceneIndex = -1
                                },
                                initialSceneIndex = openSceneIndex,
                            )
                            target.tab == Tab.HOME -> CoursesScreen(
                                viewModel = viewModel,
                                onOpenProfiles = { tab = Tab.ME },
                                onOpenCourse = {
                                    openSceneIndex = -1
                                    openCourseId = it.id
                                },
                                onCreate = { goCreate("", "") },
                                onCreateWithTopic = { topic -> goCreate(topic, "") },
                                onCreateEntry = { entry -> goCreate("", entry) },
                                onOpenKnowledge = { tab = Tab.LIBRARY },
                            )
                            target.tab == Tab.GROWTH -> ReviewScreen(
                                viewModel = viewModel,
                                onOpenCourse = {
                                    openSceneIndex = -1
                                    openCourseId = it.id
                                },
                                onOpenCourseAtScene = { course, sceneIndex ->
                                    openSceneIndex = sceneIndex
                                    openCourseId = course.id
                                },
                                onOpenKnowledge = { tab = Tab.LIBRARY },
                            )
                            target.tab == Tab.CREATE -> CreateScreen(
                                viewModel = viewModel,
                                onOpenCourse = { course: Course ->
                                    openSceneIndex = -1
                                    openCourseId = course.id
                                },
                                onGoSettings = { tab = Tab.ME },
                                initialTopic = createTopic,
                                initialEntry = createEntry,
                                prefillKey = createPrefillKey,
                                onEntryConsumed = { createEntry = "" },
                            )
                            target.tab == Tab.LIBRARY -> KnowledgeScreen(
                                viewModel = viewModel,
                                onBack = { tab = Tab.HOME },
                            )
                            target.tab == Tab.ME -> SettingsScreen(viewModel = viewModel)
                        }
                    }
                    AnimatedVisibility(
                        visible = openCourseId == null,
                        enter = slideInVertically(animationSpec = tween(240)) { it } + fadeIn(tween(200)),
                        exit = slideOutVertically(animationSpec = tween(200)) { it } + fadeOut(tween(160)),
                    ) {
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
                                style = AtelierTheme.text.bodyMedium,
                                color = t.ink,
                                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            )
                            TextButton(onClick = { viewModel.cancelExport() }) {
                                Text("取消")
                            }
                        }
                    }
                }

                androidx.compose.foundation.layout.Column(Modifier.align(Alignment.BottomCenter)) {
                    AnimatedVisibility(
                        visible = message != null,
                        enter = slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(200)),
                        exit = slideOutVertically(tween(180)) { it / 2 } + fadeOut(tween(150)),
                    ) {
                        val text = message.orEmpty()
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 24.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(t.ink)
                                .clickable { viewModel.clearMessage() }
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .fillMaxWidth(),
                        ) {
                            Text(
                                text,
                                color = t.paper,
                                style = AtelierTheme.text.bodyMedium,
                            )
                        }
                    }
                    Spacer(Modifier.height(if (openCourseId == null) 92.dp else 86.dp))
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
            // No imePadding here: the window already resizes for the
            // keyboard (adjustResize), so padding the dock by the IME
            // inset again double-counted it and floated the dock above
            // the keyboard with a gap. Navigation-bar padding stays.
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    if (t.dark) 10.dp else 14.dp,
                    RoundedCornerShape(30.dp),
                    clip = false,
                    ambientColor = t.shadowTint,
                    spotColor = t.shadowTint,
                )
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            t.card.copy(alpha = if (t.dark) 0.92f else 0.94f),
                            t.card.copy(alpha = if (t.dark) 0.82f else 0.86f),
                        ),
                    ),
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (t.dark) 0.20f else 0.75f),
                            t.hairline,
                        ),
                    ),
                    RoundedCornerShape(30.dp),
                )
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
                            .shadow(8.dp, CircleShape, clip = false, ambientColor = t.shadowTint, spotColor = t.brandViolet.copy(alpha = 0.35f))
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    if (selected) {
                                        listOf(t.brandViolet, t.accent)
                                    } else {
                                        listOf(CognaraBrand.blue, CognaraBrand.violet)
                                    },
                                ),
                            )
                            .border(1.5.dp, t.star.copy(alpha = if (selected) 0.9f else 0.45f), CircleShape)
                            .semantics {
                                contentDescription = item.label
                                role = Role.Tab
                                this.selected = selected
                            }
                            .clickable { onSelect(item) },
                        contentAlignment = Alignment.Center,
                    ) {
                        CognaraIcon(item.icon, size = 24.dp, tint = Color.White)
                    }
                } else {
                    val pillBg by animateColorAsState(
                        if (selected) t.accentSoft else Color.Transparent,
                        tween(240),
                        label = "dockPillBg",
                    )
                    val iconTint by animateColorAsState(
                        if (selected) t.onAccentSoft else t.softInk,
                        tween(200),
                        label = "dockTint",
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 54.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (selected) {
                                    Brush.linearGradient(listOf(t.accentSoft, t.brandViolet.copy(alpha = if (t.dark) 0.34f else 0.16f)))
                                } else {
                                    Brush.linearGradient(listOf(pillBg, pillBg))
                                },
                            )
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
                            tint = iconTint,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            item.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = iconTint,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
