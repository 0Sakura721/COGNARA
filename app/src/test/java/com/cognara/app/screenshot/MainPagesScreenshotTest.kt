package com.cognara.app.screenshot

import com.cognara.app.agent.LocalCourse
import com.cognara.app.ui.ClassroomScreen
import com.cognara.app.ui.CoursesScreen
import com.cognara.app.ui.CreateScreen
import com.cognara.app.ui.ReviewScreen
import com.cognara.app.ui.SettingsScreen
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 主要整页截图：课程库 / 创建 / 大纲编辑 / 课堂（幻灯片·仿真·测验）/
 * 讨论 / 复习 / 设置，亮 + 深各一张。真实 VM + Room/DataStore 播种。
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
        awaitCondition("课程库假数据回流") { vm.courses.value.size >= 2 }
        warnIfMissing("新建课堂", "课程库")
        capture("courses", dark)
    }

    @Test fun create_light() = create(dark = false)
    @Test fun create_dark() = create(dark = true)

    private fun create(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}) }
        warnIfMissing("创建课堂", "创建页")
        capture("create", dark)
    }

    @Test fun outline_light() = outline(dark = false)
    @Test fun outline_dark() = outline(dark = true)

    private fun outline(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        vm.setOutline(LocalCourse.outline("光合作用", ""))
        render(settings) { CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}) }
        scrollToText("第二步：生成整节课堂")
        capture("outline", dark)
    }

    @Test fun classroom_slide_light() = classroom(dark = false, progress = 1, page = "classroom_slide")
    @Test fun classroom_slide_dark() = classroom(dark = true, progress = 1, page = "classroom_slide")
    @Test fun classroom_sim_light() = classroom(dark = false, progress = 3, page = "classroom_sim")
    @Test fun classroom_sim_dark() = classroom(dark = true, progress = 3, page = "classroom_sim")
    @Test fun classroom_quiz_light() = classroom(dark = false, progress = 5, page = "classroom_quiz")
    @Test fun classroom_quiz_dark() = classroom(dark = true, progress = 5, page = "classroom_quiz")

    private fun classroom(dark: Boolean, progress: Int, page: String) {
        val (vm, settings) = prepare(dark)
        val course = sampleCourse.copy(progressScene = progress)
        render(settings) { ClassroomScreen(course, vm, onBack = {}) }
        awaitConditionOrWarn("课堂课程回流") { vm.courses.value.isNotEmpty() }
        capture(page, dark)
    }

    @Test fun discussion_light() = discussion(dark = false)
    @Test fun discussion_dark() = discussion(dark = true)

    private fun discussion(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        val course = sampleCourse.copy(progressScene = 1)
        vm.loadDiscussion(course.scenes[1])
        render(settings) { ClassroomScreen(course, vm, onBack = {}) }
        awaitConditionOrWarn("讨论假数据回流") { vm.discussion.value.isNotEmpty() }
        scrollToText("AI 同学讨论")
        capture("discussion", dark)
    }

    @Test fun review_light() = review(dark = false)
    @Test fun review_dark() = review(dark = true)

    private fun review(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { ReviewScreen(vm, onOpenCourse = {}) }
        awaitCondition("复习假数据回流") {
            vm.attempts.value.isNotEmpty() && vm.courses.value.isNotEmpty()
        }
        capture("review", dark)
    }

    @Test fun settings_light() = settingsPage(dark = false)
    @Test fun settings_dark() = settingsPage(dark = true)

    private fun settingsPage(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { SettingsScreen(vm) }
        warnIfMissing("我的", "设置页")
        capture("settings", dark)
    }
}
