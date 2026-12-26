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
 * 涓昏鏁撮〉鎴浘锛氶椤靛伐浣滃彴 / 璇剧▼缃戞牸 / 鍒涘缓缁忓吀妯″紡 / Agent 宸ヤ綔鍙?/
 * 鐭ヨ瘑搴?/ 澶х翰缂栬緫 / 璇惧爞锛堝够鐏墖路浠跨湡路GAME路娴嬮獙锛? 璁ㄨ / 澶嶄範閿欓鏈?/
 * 璁剧疆锛屼寒 + 娣卞悇涓€寮犮€傜湡瀹?VM + Room/DataStore 鎾锛堝惈 knowledge_docs锛夈€?
 * 绀轰緥璇惧満鏅細1 鏍稿績骞荤伅鐗囥€? 鍑芥暟浠跨湡銆? GAME銆? 娴嬮獙銆?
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
        awaitCondition("棣栭〉璇剧▼鍋囨暟鎹洖娴?) { vm.courses.value.size >= 2 }
        warnIfMissing("涓€鍙ヨ瘽鐢熸垚涓€鑺傝", "棣栭〉宸ヤ綔鍙?)
        warnIfMissing("鐢熸垚璇惧爞", "棣栭〉宸ヤ綔鍙?)
        warnIfMissing("鎴戠殑璇剧▼", "棣栭〉璇剧▼缃戞牸")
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
        awaitCondition("棣栭〉鍋囨暟鎹洖娴?) { vm.courses.value.size >= 2 }
        warnIfMissing("涓€鍙ヨ瘽鐢熸垚涓€鑺傝", "棣栭〉宸ヤ綔鍙?)
        warnIfMissing("Agent 宸ヤ綔鍙?, "棣栭〉鍏ュ彛")
        warnIfMissing("寮曠敤鐭ヨ瘑搴?, "棣栭〉鍏ュ彛")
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
        warnIfMissing("Agent 宸ヤ綔鍙?, "鍒涘缓椤靛伐浣滃彴妯″紡")
        warnIfMissing("缁忓吀涓€閿?, "鍒涘缓椤靛弻妯″紡")
        capture("workbench", dark)
    }

    @Test fun knowledge_light() = knowledge(dark = false)
    @Test fun knowledge_dark() = knowledge(dark = true)

    private fun knowledge(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { KnowledgeScreen(vm, onBack = {}) }
        awaitCondition("鐭ヨ瘑搴撳亣鏁版嵁鍥炴祦") { vm.docs.value.size >= 2 }
        warnIfMissing("鐭ヨ瘑搴?, "鐭ヨ瘑搴撻〉")
        warnIfMissing("鍏夊悎浣滅敤璇炬枃鎽樺綍", "鐭ヨ瘑搴撴挱绉嶈祫鏂?)
        capture("knowledge", dark)
    }

    @Test fun create_light() = create(dark = false)
    @Test fun create_dark() = create(dark = true)

    private fun create(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}) }
        warnIfMissing("鍒涘缓璇惧爞", "鍒涘缓椤?)
        capture("create", dark)
    }

    @Test fun outline_light() = outline(dark = false)
    @Test fun outline_dark() = outline(dark = true)

    private fun outline(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        vm.setOutline(LocalCourse.outline("鍏夊悎浣滅敤", ""))
        render(settings) { CreateScreen(vm, onOpenCourse = {}, onGoSettings = {}) }
        scrollToText("绗簩姝ワ細鐢熸垚鏁磋妭璇惧爞锛? 涓満鏅級")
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
        awaitConditionOrWarn("璇惧爞璇剧▼鍥炴祦") { vm.courses.value.isNotEmpty() }
        capture(page, dark)
    }

    @Test fun discussion_light() = discussion(dark = false)
    @Test fun discussion_dark() = discussion(dark = true)

    private fun discussion(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        val course = sampleCourse.copy(progressScene = 1)
        vm.loadDiscussion(course.scenes[1])
        render(settings) { ClassroomScreen(course, vm, onBack = {}) }
        awaitConditionOrWarn("璁ㄨ鍋囨暟鎹洖娴?) { vm.discussion.value.isNotEmpty() }
        scrollToText("AI 鍚屽璁ㄨ")
        capture("discussion", dark)
    }

    @Test fun review_light() = review(dark = false)
    @Test fun review_dark() = review(dark = true)

    private fun review(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { ReviewScreen(vm, onOpenCourse = {}) }
        awaitCondition("澶嶄範鍋囨暟鎹洖娴?) {
            vm.attempts.value.isNotEmpty() && vm.courses.value.isNotEmpty() &&
                vm.docs.value.isNotEmpty()
        }
        warnIfMissing("閿欓鏈?, "澶嶄範椤?)
        warnIfMissing("璇惧悗鎶ュ憡", "澶嶄範椤?)
        capture("review", dark)
    }

    @Test fun settings_light() = settingsPage(dark = false)
    @Test fun settings_dark() = settingsPage(dark = true)

    private fun settingsPage(dark: Boolean) {
        val (vm, settings) = prepare(dark)
        render(settings) { SettingsScreen(vm) }
        warnIfMissing("鎴戠殑", "璁剧疆椤?)
        capture("settings", dark)
    }
}

