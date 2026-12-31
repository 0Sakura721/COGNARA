package com.cognara.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.SceneType
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.sync.SyncConfig
import com.cognara.app.sync.SyncLogEntry
import com.cognara.app.sync.SyncStatus
import com.cognara.app.transcribe.TranscribeOutcome
import com.cognara.app.transcribe.TranscribeProgress

private fun sampleScene(type: SceneType): Scene =
    SampleCourse.create().scenes.first { it.type == type }

@Preview(name = "课程卡-浅色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardLight() {
    CognaraTheme("LIGHT") {
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create().copy(mastery = 82, progressScene = 3, studySeconds = 1800),
                onOpen = {}, onDelete = {}, onExportMarkdown = {}, onExportJson = {},
            )
        }
    }
}

@Preview(name = "课程卡-深色", showBackground = true, widthDp = 400, heightDp = 560)
@Composable
fun PreviewCourseCardDark() {
    CognaraTheme("DARK") {
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CourseCard(
                course = SampleCourse.create().copy(mastery = 82, progressScene = 3, studySeconds = 1800),
                onOpen = {}, onDelete = {}, onExportMarkdown = {}, onExportJson = {},
            )
        }
    }
}

@Preview(name = "幻灯片场景-浅色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSlideLight() {
    CognaraTheme("LIGHT") {
        val scene = SampleCourse.create().scenes[1]
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneStageHeader(scene = scene, courseTitle = "二次函数", pageLabel = "第 2 页")
            SlideScene(scene, spotlightIndex = 1, spotlightEnabled = true)
        }
    }
}

@Preview(name = "仿真场景-深色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSimDark() {
    CognaraTheme("DARK") {
        val scene = SampleCourse.create().scenes[3]
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            SimScene(scene)
        }
    }
}

@Preview(name = "思维导图-浅色", showBackground = true, widthDp = 400, heightDp = 520)
@Composable
fun PreviewMindmapLight() {
    CognaraTheme("LIGHT") {
        val scene = sampleScene(SceneType.MINDMAP)
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SceneTypeTag(scene)
            MindmapScene(scene)
        }
    }
}

@Preview(name = "新首页书封列表", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewHomeAtelierLight() {
    CognaraTheme("LIGHT") {
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AtelierHeader("COGNARA · ATELIER", "今日", "今天想弄懂什么？")
            CourseCard(
                SampleCourse.create().copy(mastery = 82, progressScene = 2),
                {}, {}, {}, {},
            )
            CourseCard(
                SampleCourse.create().copy(id = "c2", title = "光合作用：光与暗的协奏", coverSeed = 7, mastery = 64),
                {}, {}, {}, {},
            )
        }
    }
}

@Preview(name = "新首页深色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewHomeAtelierDark() {
    CognaraTheme("DARK") {
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AtelierHeader("COGNARA · ATELIER", "今日", "今天想弄懂什么？")
            CourseCard(
                SampleCourse.create().copy(mastery = 82, progressScene = 2),
                {}, {}, {}, {},
            )
        }
    }
}

@Preview(name = "新统计卡", showBackground = true, widthDp = 411, heightDp = 220)
@Composable
fun PreviewGrowthStatsLight() {
    CognaraTheme("LIGHT") {
        Row(
            Modifier.fillMaxWidth().background(cognaraTokens().paper).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatCard("连续学习", "6 天", Modifier.weight(1f))
            StatCard("总正确率", "86%", Modifier.weight(1f))
            StatCard("完成课程", "4 门", Modifier.weight(1f))
        }
    }
}

@Preview(name = "设置区块", showBackground = true, widthDp = 411, heightDp = 420)
@Composable
fun PreviewSettingsAtelier() {
    CognaraTheme("LIGHT") {
        Column(
            Modifier.fillMaxSize().background(cognaraTokens().paper)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsSection("模型（BYOK）", "spark") {
                SwitchRow("AI 同学讨论", "小满、阿澈、团团参与课堂", true) {}
                SwitchRow("老师字幕", "舞台下方显示讲解字幕条", true) {}
            }
        }
    }
}

@Preview(name = "幻灯片深色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewSlideDark() = CognaraTheme("DARK") {
    SlideScene(sampleScene(SceneType.SLIDE), spotlightIndex = 0, spotlightEnabled = true)
}

@Preview(name = "测验浅色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewQuizLight() = CognaraTheme("LIGHT") {
    QuizScene(sampleScene(SceneType.QUIZ)) { _, _ -> }
}

@Preview(name = "测验深色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewQuizDark() = CognaraTheme("DARK") {
    QuizScene(sampleScene(SceneType.QUIZ)) { _, _ -> }
}

@Preview(name = "游戏浅色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewGameLight() = CognaraTheme("LIGHT") {
    GameScene(sampleScene(SceneType.GAME))
}

@Preview(name = "游戏深色", showBackground = true, widthDp = 400, heightDp = 640)
@Composable
fun PreviewGameDark() = CognaraTheme("DARK") {
    GameScene(sampleScene(SceneType.GAME))
}

@Preview(name = "代码深色", showBackground = true, widthDp = 400, heightDp = 680)
@Composable
fun PreviewCodeDark() = CognaraTheme("DARK") {
    CodeScene(sampleScene(SceneType.CODE))
}

@Preview(name = "PBL浅色", showBackground = true, widthDp = 400, heightDp = 680)
@Composable
fun PreviewPblLight() = CognaraTheme("LIGHT") {
    PblScene(sampleScene(SceneType.PBL)) {}
}

@Preview(name = "PBL深色", showBackground = true, widthDp = 400, heightDp = 680)
@Composable
fun PreviewPblDark() = CognaraTheme("DARK") {
    PblScene(sampleScene(SceneType.PBL)) {}
}

@Preview(name = "立方体3D", showBackground = true, widthDp = 400, heightDp = 480)
@Composable
fun PreviewCube3DLight() = CognaraTheme("LIGHT") { Scene3DSim("cube3d") }

@Preview(name = "分子3D深色", showBackground = true, widthDp = 400, heightDp = 480)
@Composable
fun PreviewMolecule3DDark() = CognaraTheme("DARK") { Scene3DSim("molecule3d") }

@Preview(name = "结业小结浅色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewFinishedLight() = CognaraTheme("LIGHT") {
    Column(Modifier.padding(16.dp)) {
        FinishedSummary(SampleCourse.create(), 3 to 4, {}, {})
    }
}

@Preview(name = "同步设置浅色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewSyncSettingsLight() = CognaraTheme("LIGHT") {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SyncSettingsContent(
            config = SyncConfig(),
            hasPassword = false,
            status = SyncStatus(),
            log = emptyList<SyncLogEntry>(),
            syncProgress = null,
            testing = false,
            testResult = null,
            transcribeModel = "whisper-1",
            onSave = { _, _ -> },
            onTest = { _, _ -> },
            onSyncNow = {},
            onCancelSync = {},
            onClear = {},
            onTranscribeModelSave = {},
        )
    }
}

@Preview(name = "课堂动作卡-浅色", showBackground = true, widthDp = 411, heightDp = 900)
@Composable
fun PreviewActionCardsLight() = CognaraTheme("LIGHT") {
    Column(
        Modifier.fillMaxSize().background(cognaraTokens().paper)
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ActionZoomCard(
            ClassroomAction.Zoom(0, 1.6f, 0.5f, 0.4f, "顶点坐标"),
            "顶点坐标 (-b/2a, (4ac-b²)/4a)",
        )
        ActionAnnotateCard(ClassroomAction.Annotate(1, "注意符号", "wave"))
        ActionPollCard(
            ClassroomAction.Poll("开口方向由谁决定？", listOf("a 的符号", "b 的符号", "c 的符号")),
        )
        ActionTimerCard(ClassroomAction.Timer(60, "思考时间"))
    }
}

@Preview(name = "知识库引用选择器-深色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewKnowledgePickerDark() = CognaraTheme("DARK") {
    Column(
        Modifier.fillMaxSize().background(cognaraTokens().paper).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        KnowledgePicker(
            docs = (1..8).map { index ->
                KnowledgeDoc(
                    id = "doc-$index",
                    title = "资料 $index：二次函数讲义",
                    folder = if (index % 2 == 0) "数学" else "默认文件夹",
                    content = "讲义正文示例，包含顶点式与配方法。",
                )
            },
            selectedIds = setOf("doc-2"),
            onToggle = {},
            onOpenKnowledge = {},
        )
    }
}

@Preview(name = "幻灯片版式-标题与数据", showBackground = true, widthDp = 800, heightDp = 900)
@Composable
fun PreviewSlideLayouts() = CognaraTheme("LIGHT") {
    Column(
        Modifier.fillMaxSize().background(cognaraTokens().paper).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SlideTitleLayout(title = "二次函数的图像与性质", subtitle = "从抛物线看懂 a、b、c")
        SlideDataLayout(
            title = "关键数据",
            stats = listOf(
                SlideStat("a > 0", "开口向上", "a 越大开口越窄"),
                SlideStat("x = -b/2a", "对称轴", "顶点横坐标"),
                SlideStat("Δ = b²-4ac", "判别式", "决定交点个数"),
            ),
        )
        SlideQuoteLayout(quote = "数学是上帝用来书写宇宙的文字。", attribution = "伽利略")
    }
}

@Preview(name = "空状态与骨架屏-深色", showBackground = true, widthDp = 411, heightDp = 800)
@Composable
fun PreviewEmptyAndSkeletonDark() = CognaraTheme("DARK") {
    Column(
        Modifier.fillMaxSize().background(cognaraTokens().paper).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AtelierEmptyState(
            icon = "orbit",
            title = "还没有课程",
            body = "输入一句话，COGNARA 就为你生成一堂互动课。",
            actionLabel = "新建一堂课",
            onAction = {},
        )
        AtelierSkeletonList(rows = 2)
    }
}
