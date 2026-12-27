package com.cognara.app.screenshot

import com.cognara.app.agent.LocalCourse
import com.cognara.app.ui.ClassroomScreen
import com.cognara.app.ui.CoursesScreen
import com.cognara.app.ui.CreateScreen
import com.cognara.app.ui.KnowledgeScreen
import com.cognara.app.ui.ReviewScreen
import com.cognara.app.ui.SettingsScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Main page screenshot tests (Atelier redesign).
 * Sample course scene indices: 1 slide, 3 sim, 5 game, 6 quiz.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class MainPagesScreenshotTest : ScreenshotTestBase() {

    @Test fun courses_light() = courses(dark = false)
    @Test fun courses_dark() = courses(dark = true)

    private fun courses(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { CoursesScreen(vm, onOpenCourse = {}, onCreate = {}) }
        awaitCondition("courses seeded") { vm.courses.value.size >= 2 }
        warnIfMissing("\u751f\u6210\u8bfe\u5802", "home hero button")
        warnIfMissing("\u77e5\u8bc6\u5e93\u8d44\u6599", "home library row")
        capture("courses", dark)
    }

    @Test fun home_light() = home(dark = false)
    @Test fun home_dark() = home(dark = true)

    private fun home(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) {
            CoursesScreen(
                vm,
                onOpenCourse = {},
                onCreate = {},
                onCreateWithTopic = {},
                onCreateEntry = {},
            )
        }
        awaitCondition("home seeded") { vm.courses.value.size >= 2 }
        warnIfMissing("Agent \u5171\u521b", "home entry")
        capture("home", dark)
    }

    @Test fun workbench_light() = workbench(dark = false)
    @Test fun workbench_dark() = workbench(dark = true)

    private fun workbench(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) {
            CreateScreen(
                vm,
                onOpenCourse = {},
                onGoSettings = {},
                initialEntry = "workbench",
            )
        }
        warnIfMissing("Agent \u5de5\u4f5c\u53f0", "workbench title")
        warnIfMissing("\u7ecf\u5178\u4e00\u952e", "mode toggle")
        capture("workbench", dark)
    }

    @Test fun workbench_chat_dark() {
        val (vm, settings) = prepare(true)
        vm.sendWorkbench(
            "\u7ed9\u521d\u4e2d\u751f\u8bb2\u5149\u5408\u4f5c\u7528\uff0c\u8981\u6709\u5b9e\u9a8c\u4eff\u771f\u548c\u6d4b\u9a8c\uff0c\u63a7\u5236\u5728 8 \u4e2a\u573a\u666f",
            "",
        )
        awaitCondition("\u5de5\u4f5c\u53f0\u672c\u5730\u56de\u590d") { vm.workbench.value.size >= 2 }
        render(settings) {
            CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}, initialEntry = "workbench")
        }
        warnIfMissing("\u89c4\u5212\u667a\u80fd\u4f53", "assistant bubble")
        capture("workbench_chat", true)
    }

    @Test fun knowledge_light() = knowledge(dark = false)
    @Test fun knowledge_dark() = knowledge(dark = true)

    private fun knowledge(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { KnowledgeScreen(vm, onBack = {}) }
        awaitCondition("docs seeded") { vm.docs.value.size >= 2 }
        warnIfMissing("\u77e5\u8bc6\u5e93", "knowledge title")
        capture("knowledge", dark)
    }

    @Test fun create_light() = create(dark = false)
    @Test fun create_dark() = create(dark = true)

    private fun create(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}) }
        warnIfMissing("\u8bfe\u5802\u5de5\u574a", "studio header")
        capture("create", dark)
    }

    @Test fun outline_light() = outline(dark = false)
    @Test fun outline_dark() = outline(dark = true)

    private fun outline(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        vm.setOutline(LocalCourse.outline("photosynthesis", ""))
        render(settings) { CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}) }
        scrollToText("\u7b2c\u4e8c\u5e55")
        capture("outline", dark)
    }

    @Test fun classroom_slide_light() = classroom(dark = false, progress = 1, page = "classroom_slide")
    @Test fun classroom_slide_dark() = classroom(dark = true, progress = 1, page = "classroom_slide")
    @Test fun classroom_sim_light() = classroom(dark = false, progress = 3, page = "classroom_sim")
    @Test fun classroom_sim_dark() = classroom(dark = true, progress = 3, page = "classroom_sim")
    @Test fun classroom_game_light() = classroom(dark = false, progress = 5, page = "classroom_game")
    @Test fun classroom_game_dark() = classroom(dark = true, progress = 5, page = "classroom_game")
    @Test fun classroom_quiz_light() = classroom(dark = false, progress = 6, page = "classroom_quiz")
    @Test fun classroom_quiz_dark() = classroom(dark = true, progress = 6, page = "classroom_quiz")

    private fun classroom(dark: Boolean, progress: Int, page: String) {
        val (vm, settings) = prepare(dark)
        val course = sampleCourse.copy(progressScene = progress)
        render(settings) { ClassroomScreen(course, vm, onBack = {}) }
        awaitConditionOrWarn("classroom courses") { vm.courses.value.isNotEmpty() }
        capture(page, dark)
    }

    @Test fun discussion_light() = discussion(dark = false)
    @Test fun discussion_dark() = discussion(dark = true)

    private fun discussion(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        val course = sampleCourse.copy(progressScene = 1)
        vm.loadDiscussion(course.scenes[1])
        render(settings) { ClassroomScreen(course, vm, onBack = {}) }
        awaitConditionOrWarn("discussion loaded") { vm.discussion.value.isNotEmpty() }
        scrollToText("AI \u540c\u5b66\u8ba8\u8bba")
        capture("discussion", dark)
    }

    @Test fun review_light() = review(dark = false)
    @Test fun review_dark() = review(dark = true)

    private fun review(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { ReviewScreen(vm, onOpenCourse = {}) }
        awaitCondition("review seeded") {
            vm.attempts.value.isNotEmpty() && vm.courses.value.isNotEmpty() &&
                vm.docs.value.isNotEmpty()
        }
        warnIfMissing("\u9519\u9898\u672c", "wrong book")
        warnIfMissing("\u8bfe\u540e\u62a5\u544a", "report")
        capture("review", dark)
    }

    @Test fun settings_light() = settingsPage(dark = false)
    @Test fun settings_dark() = settingsPage(dark = true)

    private fun settingsPage(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { SettingsScreen(vm) }
        warnIfMissing("\u5916\u89c2", "overview appearance card")
        capture("settings", dark)
    }

    @Test fun settings_model_light() = settingsModel(dark = false)
    @Test fun settings_model_dark() = settingsModel(dark = true)

    private fun settingsModel(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { SettingsScreen(vm) }
        clickText("\u6a21\u578b")
        scrollToText("\u63a5\u53e3\u53c2\u6570\u65b9\u8a00")
        capture("settings_model", dark)
    }

    @Test fun shell_home_light() = shellHome(dark = false)
    @Test fun shell_home_dark() = shellHome(dark = true)

    private fun shellHome(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { com.cognara.app.ui.CognaraApp(viewModel = vm) }
        awaitCondition("shell courses") { vm.courses.value.size >= 2 }
        capture("shell_home", dark)
    }
}
