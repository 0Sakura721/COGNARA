package com.cognara.app.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cognara.app.agent.SampleCourse
import com.cognara.app.ui.CodeScene
import com.cognara.app.ui.GameScene
import com.cognara.app.ui.FinishedSummary
import com.cognara.app.ui.MindmapScene
import com.cognara.app.ui.PblScene
import com.cognara.app.ui.SceneTypeTag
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
}
