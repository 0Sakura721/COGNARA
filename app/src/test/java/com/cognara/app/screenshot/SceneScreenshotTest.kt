package com.cognara.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.engine.ClassroomAction
import com.cognara.app.ui.ActionAnnotateCard
import com.cognara.app.ui.ActionPollCard
import com.cognara.app.ui.ActionTimerCard
import com.cognara.app.ui.ActionZoomCard
import com.cognara.app.ui.KnowledgePicker
import com.cognara.app.ui.CodeScene
import com.cognara.app.ui.GameScene
import com.cognara.app.ui.FinishedSummary
import com.cognara.app.ui.MindmapScene
import com.cognara.app.ui.PblScene
import com.cognara.app.ui.SceneTypeTag
import com.cognara.app.ui.SlideDataLayout
import com.cognara.app.ui.SlideQuoteLayout
import com.cognara.app.ui.SlideStat
import com.cognara.app.ui.SlideTitleLayout
import com.cognara.app.ui.AtelierEmptyState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 无状态场景整屏截图：思维导图 / GAME 配对 / 代码 / PBL 四阶段 / 课后小结，
 * 亮 + 深。不需要 VM，直接传示例课场景（仍走基座播种保持环境一致）。
 * 示例课场景：2 思维导图、5 GAME、7 代码、8 PBL。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class SceneScreenshotTest : ScreenshotTestBase() {

    private fun scenePage(dark: Boolean, page: String, content: @Composable () -> Unit) {
        val (_, settings) = prepare(dark)
        render(settings) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) { content() }
        }
        capture(page, dark)
    }

    @Test fun mindmap_light() = mindmap(dark = false)
    @Test fun mindmap_dark() = mindmap(dark = true)

    private fun mindmap(dark: Boolean) {
        val scene = SampleCourse.create().scenes[2]
        scenePage(dark, "mindmap") {
            SceneTypeTag(scene)
            MindmapScene(scene)
        }
    }

    @Test fun game_light() = game(dark = false)
    @Test fun game_dark() = game(dark = true)

    private fun game(dark: Boolean) {
        val scene = SampleCourse.create().scenes[5]
        scenePage(dark, "game") {
            SceneTypeTag(scene)
            GameScene(scene) { _, _ -> }
        }
    }

    @Test fun code_light() = code(dark = false)
    @Test fun code_dark() = code(dark = true)

    private fun code(dark: Boolean) {
        val scene = SampleCourse.create().scenes[7]
        scenePage(dark, "code") {
            SceneTypeTag(scene)
            CodeScene(scene)
        }
    }

    @Test fun pbl_light() = pbl(dark = false)
    @Test fun pbl_dark() = pbl(dark = true)

    private fun pbl(dark: Boolean) {
        val base = SampleCourse.create().scenes[8]
        val scene = base.copy(
            pblStage = 1,
            milestones = base.milestones.mapIndexed { index, milestone ->
                if (index == 0) milestone.copy(done = true) else milestone
            },
        )
        scenePage(dark, "pbl") {
            SceneTypeTag(scene)
            PblScene(scene) {}
        }
    }

    @Test fun finished_light() = finished(dark = false)
    @Test fun finished_dark() = finished(dark = true)

    private fun finished(dark: Boolean) {
        scenePage(dark, "finished") {
            FinishedSummary(
                course = sampleCourse,
                quizSummary = 3 to 4,
                onRestart = {},
                onBack = {},
            )
        }
    }

    @Test fun action_cards_light() = actionCards(dark = false)
    @Test fun action_cards_dark() = actionCards(dark = true)

    private fun actionCards(dark: Boolean) {
        scenePage(dark, "action_cards") {
            ActionZoomCard(
                ClassroomAction.Zoom(0, 1.6f, 0.5f, 0.4f, "顶点坐标"),
                "顶点坐标 (-b/2a, (4ac-b²)/4a)",
            )
            ActionAnnotateCard(ClassroomAction.Annotate(1, "注意符号", "wave"))
            ActionPollCard(
                ClassroomAction.Poll(
                    "开口方向由谁决定？",
                    listOf("a 的符号", "b 的符号", "c 的符号"),
                ),
            )
            ActionTimerCard(ClassroomAction.Timer(60, "思考时间"))
        }
    }

    @Test fun knowledge_picker_light() = knowledgePicker(dark = false)
    @Test fun knowledge_picker_dark() = knowledgePicker(dark = true)

    private fun knowledgePicker(dark: Boolean) {
        scenePage(dark, "knowledge_picker") {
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

    @Test fun slide_layouts_light() = slideLayouts(dark = false)
    @Test fun slide_layouts_dark() = slideLayouts(dark = true)

    private fun slideLayouts(dark: Boolean) {
        scenePage(dark, "slide_layouts") {
            SlideTitleLayout(title = "二次函数的图像与性质", subtitle = "从抛物线看懂 a、b、c")
            SlideDataLayout(
                title = "关键数据",
                stats = listOf(
                    SlideStat("a > 0", "开口向上"),
                    SlideStat("x = -b/2a", "对称轴"),
                ),
            )
            SlideQuoteLayout(quote = "数学是上帝用来书写宇宙的文字。", attribution = "伽利略")
        }
    }

    @Test fun empty_state_light() = emptyState(dark = false)
    @Test fun empty_state_dark() = emptyState(dark = true)

    private fun emptyState(dark: Boolean) {
        scenePage(dark, "empty_state") {
            AtelierEmptyState(
                icon = "orbit",
                title = "还没有课程",
                body = "输入一句话，COGNARA 就为你生成一堂互动课。",
                actionLabel = "新建一堂课",
                onAction = {},
            )
        }
    }
}
