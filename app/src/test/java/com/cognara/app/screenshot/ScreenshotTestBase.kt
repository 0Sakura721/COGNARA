package com.cognara.app.screenshot

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.cognara.app.agent.LocalCourse
import com.cognara.app.agent.SampleCourse
import com.cognara.app.data.AppSettings
import com.cognara.app.data.AttemptRecord
import com.cognara.app.data.CognaraDatabase
import com.cognara.app.data.Course
import com.cognara.app.data.CourseRepository
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.SettingsStore
import com.cognara.app.ui.CognaraTheme
import com.cognara.app.ui.CognaraViewModel
import java.io.File
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.robolectric.Shadows

/**
 * Compose 整屏截图基座（Robolectric NATIVE graphics）。
 *
 * 策略（不改生产行为）：页面入口收 [CognaraViewModel]，故构造真实
 * ViewModel，假课程/作答经 [CourseRepository] 播种进真实 Room，
 * 假偏好经 [SettingsStore] 写进真实 DataStore，再渲染真实 Screen。
 *
 * 确定性与已知坑（同类项目 CI 踩过）：
 * - 抓图不用 captureToImage：它等帧驱动绘制 pass，Robolectric 无帧
 *   循环必超时；改 decorView.draw(Canvas) 同步绘制（NATIVE 真实
 *   栅格化），并断言位图非纯色防空白假绿；
 * - compose 主时钟 autoAdvance=true；节点查询/点击全部容错
 *   （找不到只警告继续截图，不让整例失败）；
 * - 假偏好钉死：主题按用例、TTS 关、自动播放关；无 API Key
 *   （hasApiKey 走空串短路，不碰 Keystore、不发网络）；
 * - 每例先清库重播种，PNG 落 build/screenshots（相对 app 模块，
 *   即 workflow 上传的 app/build/screenshots），工作目录为仓库根
 *   时镜像 app/build/screenshots，文件名 页面_主题.png。
 */
abstract class ScreenshotTestBase {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var viewModel: CognaraViewModel? = null

    protected val app: Application
        get() = ApplicationProvider.getApplicationContext()

    /** 播种的示例课（掌握度/进度已设，课堂页从 progressScene 进入）。 */
    protected val sampleCourse: Course =
        SampleCourse.create().copy(mastery = 82, progressScene = 1, studySeconds = 1800)

    protected val secondCourse: Course =
        LocalCourse.course("光合作用", "", LocalCourse.outline("光合作用", ""))
            .copy(source = "本地模板", mastery = 64, progressScene = 2, studySeconds = 960)

    /** 知识库播种资料（knowledge_docs 表，Room v2）。 */
    protected val seedDocs: List<KnowledgeDoc> = listOf(
        KnowledgeDoc(
            id = "seed-doc-1",
            title = "光合作用课文摘录",
            folder = "生物",
            content = "光合作用是绿色植物利用光能，把二氧化碳和水转化成有机物并释放氧气的过程。" +
                "影响因素包括光照强度、二氧化碳浓度与温度。",
            source = "导入文件",
        ),
        KnowledgeDoc(
            id = "seed-doc-2",
            title = "二次函数错题整理",
            folder = "数学",
            content = "顶点式 y = a(x-h)²+k 的顶点是 (h, k)，对称轴 x = h；注意 a 的符号决定开口方向。",
            source = "手动添加",
        ),
    )

    @After
    fun tearDownViewModel() {
        // VM 未进 ViewModelStore，手动取消 scope 防遗留流收集泄漏。
        viewModel?.viewModelScope?.cancel()
        viewModel = null
    }

    /**
     * 清库 + 播种假数据 + 写假偏好 + 构造真实 ViewModel，
     * 等偏好流送达后返回 (viewModel, settings)。
     */
    protected fun prepare(dark: Boolean): Pair<CognaraViewModel, AppSettings> {
        val settings = AppSettings(
            themeMode = if (dark) "DARK" else "LIGHT",
            ttsEnabled = false,
            autoPlay = false,
            classmatesEnabled = true,
            spotlightEnabled = true,
            laserEnabled = true,
            subtitleEnabled = true,
            playbackSpeed = 1.25f,
        )
        val repository = CourseRepository(app)
        runBlocking {
            val dao = CognaraDatabase.get(app).dao()
            dao.observeCourses().first().forEach { dao.deleteCourse(it.id) }
            dao.clearAttempts()
            dao.observeDocs().first().forEach { dao.deleteDoc(it.id) }
            seedDocs.forEach { repository.saveDoc(it) }
            repository.save(sampleCourse)
            repository.save(secondCourse)
            val now = System.currentTimeMillis()
            listOf(
                AttemptRecord(
                    courseId = sampleCourse.id, courseTitle = sampleCourse.title,
                    sceneTitle = "随堂测验", correct = 3, total = 4, at = now - 3_600_000L,
                ),
                AttemptRecord(
                    courseId = secondCourse.id, courseTitle = secondCourse.title,
                    sceneTitle = "随堂测验", correct = 4, total = 5, at = now - 86_400_000L,
                ),
                AttemptRecord(
                    courseId = sampleCourse.id, courseTitle = sampleCourse.title,
                    sceneTitle = "随堂测验", correct = 2, total = 4, at = now - 2 * 86_400_000L,
                ),
            ).forEach { repository.recordAttempt(it) }
            SettingsStore(app).update { settings }
        }
        val vm = CognaraViewModel(app)
        viewModel = vm
        awaitCondition("假偏好到达 ViewModel", pumpCompose = false) {
            vm.settings.value.themeMode == settings.themeMode
        }
        return vm to settings
    }

    /** 在真实主题里渲染页面。 */
    protected fun render(settings: AppSettings, content: @Composable () -> Unit) {
        composeRule.mainClock.autoAdvance = true
        runCatching {
            composeRule.setContent {
                CognaraTheme(settings.themeMode) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background,
                    ) { content() }
                }
            }
        }.onFailure { e ->
            println("警告：setContent 未能等到 idle（${e.javaClass.simpleName}: ${e.message}），继续截图")
        }
        settle(500)
    }

    protected fun advanceClock(milliseconds: Long) {
        runCatching { composeRule.mainClock.advanceTimeBy(milliseconds) }
            .onFailure {
                runCatching {
                    composeRule.mainClock.autoAdvance = false
                    try {
                        composeRule.mainClock.advanceTimeBy(milliseconds)
                    } finally {
                        composeRule.mainClock.autoAdvance = true
                    }
                }.onFailure { e ->
                    println("警告：推进时钟失败（${e.javaClass.simpleName}: ${e.message}）")
                }
            }
        idleMain()
    }

    protected fun settle(milliseconds: Long = 500) {
        advanceClock(milliseconds)
        idleMain()
        Thread.sleep(50)
        idleMain()
        advanceClock(100)
        idleMain()
    }

    /** 等 Room/DataStore 异步回流到达目标值，轮询泵主 Looper。 */
    protected fun awaitCondition(
        description: String,
        pumpCompose: Boolean = true,
        timeoutMs: Long = 15_000,
        fatal: Boolean = true,
        condition: () -> Boolean,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            idleMain()
            if (pumpCompose) advanceClock(50)
            if (runCatching { condition() }.getOrDefault(false)) return true
            Thread.sleep(20)
        }
        idleMain()
        if (runCatching { condition() }.getOrDefault(false)) return true
        if (fatal) fail("等待超时：$description")
        else println("警告：等待超时（继续截图）：$description")
        return false
    }

    protected fun awaitConditionOrWarn(
        description: String,
        timeoutMs: Long = 10_000,
        condition: () -> Boolean,
    ): Boolean = awaitCondition(description, timeoutMs = timeoutMs, fatal = false, condition = condition)

    // 节点交互容错：找不到只警告继续截图，绝不让整例失败。

    protected fun nodeExists(text: String): Boolean =
        runCatching {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false) ||
            runCatching {
                composeRule.onAllNodesWithText(text, useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)

    protected fun warnIfMissing(text: String, context: String): Boolean {
        val exists = nodeExists(text)
        if (!exists) println("警告：$context 未找到文本节点「$text」，仍继续截图")
        return exists
    }

    private fun awaitNode(text: String): Boolean {
        if (awaitConditionOrWarn("文本节点出现：「$text」", timeoutMs = 5_000) { nodeExists(text) }) {
            return true
        }
        repeat(6) {
            runCatching {
                composeRule.onRoot().performTouchInput { swipeUp() }
            }.onFailure { e ->
                println("警告：上滑查找「$text」失败（${e.javaClass.simpleName}: ${e.message}）")
            }
            settle(300)
            if (nodeExists(text)) return true
        }
        println("警告：上滑后仍未找到文本节点「$text」")
        return false
    }

    protected fun clickText(text: String): Boolean {
        if (!awaitNode(text)) return false
        val clicked = runCatching {
            composeRule.onAllNodesWithText(text)[0].performClick()
        }.recoverCatching {
            composeRule.onAllNodesWithText(text, useUnmergedTree = true)[0].performClick()
        }.onFailure { e ->
            println("警告：点击「$text」失败（${e.javaClass.simpleName}: ${e.message}），继续截图")
        }.isSuccess
        settle(500)
        return clicked
    }

    protected fun scrollToText(text: String): Boolean {
        if (!awaitNode(text)) return false
        val scrolled = runCatching {
            composeRule.onAllNodesWithText(text)[0].performScrollTo()
        }.recoverCatching {
            composeRule.onAllNodesWithText(text, useUnmergedTree = true)[0].performScrollTo()
        }.onFailure { e ->
            println("警告：滚动到「$text」失败（${e.javaClass.simpleName}: ${e.message}），继续截图")
        }.isSuccess
        settle(500)
        return scrolled
    }

    protected fun idleMain() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /** 递归把整棵 View 树切到软件图层。仅作兜底策略：整树切软件
     *  层本身可能让 Compose RenderNode 录制失效，故排在普通
     *  decor.draw 之后（见 drawDecorView）。 */
    private fun forceSoftwareLayer(view: View) {
        runCatching { view.setLayerType(View.LAYER_TYPE_SOFTWARE, null) }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) forceSoftwareLayer(view.getChildAt(i))
        }
    }

    private fun findComposeView(view: View): View? {
        if (view.javaClass.name.contains("AndroidComposeView")) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findComposeView(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun describeTree(view: View, depth: Int = 0): String {
        val sb = StringBuilder()
        sb.append("  ".repeat(depth))
            .append(view.javaClass.simpleName)
            .append(" ${view.width}x${view.height}")
            .append(" layer=${view.layerType} laidOut=${view.isLaidOut}\n")
        if (view is ViewGroup && depth < 4) {
            for (i in 0 until view.childCount) sb.append(describeTree(view.getChildAt(i), depth + 1))
        }
        return sb.toString()
    }

    private fun drawView(view: View): Bitmap {
        val bitmap = Bitmap.createBitmap(
            view.width.coerceAtLeast(1), view.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        view.draw(Canvas(bitmap))
        return bitmap
    }

    /**
     * Draw strategies, first non-blank wins. Order matters: the plain
     * decor draw is the exact method proven green in the sibling
     * project (38 screenshots); forcing a software layer / unconditional
     * re-measure on the whole tree can itself blank the Compose
     * RenderNode recording, so those are fallbacks only, never first.
     * Every strategy result is recorded in [lastDiagnostics] and written
     * next to the PNG by capture(), because test stdout does not reach
     * the CI console even with showStandardStreams.
     */
    private var lastDiagnostics: String = ""

    private fun drawDecorView(): Bitmap {
        val activity = composeRule.activity
        val decor = activity.window.decorView
        val diag = StringBuilder()
        diag.append("decor=${decor.width}x${decor.height} ")
            .append("laidOut=${decor.isLaidOut} attached=${decor.isAttachedToWindow}\n")
        diag.append("semanticsNodes=").append(semanticsNodeCount()).append('\n')

        fun ensureLaidOut() {
            if (decor.width <= 0 || decor.height <= 0) {
                val metrics = decor.resources.displayMetrics
                val width = metrics.widthPixels.coerceAtLeast(1)
                val height = metrics.heightPixels.coerceAtLeast(1)
                decor.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
                )
                decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
            }
        }

        val strategies = mutableListOf<Pair<String, () -> Bitmap>>()
        strategies += "decor-plain" to {
            ensureLaidOut()
            drawView(decor)
        }
        strategies += "decor-invalidate" to {
            ensureLaidOut()
            decor.requestLayout()
            decor.invalidate()
            idleMain()
            advanceClock(100)
            idleMain()
            drawView(decor)
        }
        findComposeView(decor)?.let { composeView ->
            strategies += "composeView-plain" to { drawView(composeView) }
        }
        strategies += "decor-software" to {
            ensureLaidOut()
            forceSoftwareLayer(decor)
            decor.invalidate()
            idleMain()
            drawView(decor)
        }

        var best: Bitmap? = null
        var bestCount = -1
        for ((name, draw) in strategies) {
            val bitmap = runCatching { draw() }
                .onFailure { e ->
                    diag.append("strategy=$name error=${e.javaClass.simpleName}: ${e.message}\n")
                }.getOrNull() ?: continue
            val count = sampledNonBackgroundPixels(bitmap)
            diag.append(
                "strategy=$name bitmap=${bitmap.width}x${bitmap.height} " +
                    "nonBackgroundSampled=$count " +
                    "corner=${Integer.toHexString(bitmap.getPixel(0, 0))} " +
                    "center=${Integer.toHexString(
                        bitmap.getPixel(bitmap.width / 2, bitmap.height / 2),
                    )}\n",
            )
            if (count > bestCount) {
                best = bitmap
                bestCount = count
            }
            if (count > 20) {
                lastDiagnostics = diag.toString()
                println("截图诊断:\n$lastDiagnostics")
                return bitmap
            }
        }
        diag.append("viewTree:\n").append(describeTree(decor))
        lastDiagnostics = diag.toString()
        println("截图诊断:\n$lastDiagnostics")
        return best ?: drawView(decor)
    }

    /** Semantics node count: >0 proves content composed even if draw is blank. */
    private fun semanticsNodeCount(): Int = runCatching {
        composeRule.onRoot(useUnmergedTree = true)
            .fetchSemanticsNode().children.size
    }.getOrDefault(-1)

    private fun sampledNonBackgroundPixels(bitmap: Bitmap): Int {
        val background = bitmap.getPixel(0, 0)
        val stepX = (bitmap.width / 64).coerceAtLeast(1)
        val stepY = (bitmap.height / 64).coerceAtLeast(1)
        var count = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                if (bitmap.getPixel(x, y) != background) count++
                x += stepX
            }
            y += stepY
        }
        return count
    }

    /**
     * 同步绘制 decorView 存 PNG，断言非空非纯色。
     * 不用 captureToImage（Robolectric 无帧循环必超时，见类注释）。
     */
    protected fun capture(page: String, dark: Boolean) {
        advanceClock(1_500)
        idleMain()
        Thread.sleep(100)
        idleMain()
        advanceClock(200)
        idleMain()
        runCatching { composeRule.waitForIdle() }
        idleMain()
        val bitmap = runCatching { drawDecorView() }
            .recoverCatching { e ->
                println("警告：首次抓图失败（${e.javaClass.simpleName}: ${e.message}），settle 后重试：$page")
                settle(500)
                drawDecorView()
            }.getOrThrow()
        // Write PNG + diagnostics BEFORE asserting: on failure the
        // screenshots artifact then contains the actual (blank) bitmap
        // and the strategy log, instead of no artifact at all. Test
        // stdout never reached the CI console, so the file is the
        // diagnostic channel.
        val primary = File(
            System.getProperty("cognara.screenshots.dir") ?: "build/screenshots",
        )
        val dirs = linkedSetOf(primary, File("build/screenshots"))
        if (File("app").isDirectory) dirs += File("app/build/screenshots")
        val fileName = "${page}_${if (dark) "dark" else "light"}.png"
        var written = 0
        for (dir in dirs) {
            runCatching {
                dir.mkdirs()
                val file = File(dir, fileName)
                file.outputStream().use { out ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        "PNG 编码失败：${file.path}"
                    }
                }
                check(file.length() > 0) { "PNG 文件为空：${file.path}" }
                File(dir, "${page}_${if (dark) "dark" else "light"}.diagnostics.txt")
                    .writeText(lastDiagnostics)
                written++
                println("截图已保存：${file.absolutePath} (${bitmap.width}x${bitmap.height})")
            }.onFailure { e ->
                println("警告：截图写入 ${dir.path} 失败（${e.javaClass.simpleName}: ${e.message}）")
            }
        }
        assertTrue("截图位图为空：$page", bitmap.width > 0 && bitmap.height > 0)
        val sampled = sampledNonBackgroundPixels(bitmap)
        if (sampled <= 20) {
            fail(
                "截图为纯色空白图（未真渲染）：$page ${bitmap.width}x${bitmap.height} " +
                    "nonBackgroundSampled=$sampled\n$lastDiagnostics",
            )
        }
        assertTrue("截图未能写入任何目录：$page（尝试 ${dirs.map { it.path }}）", written > 0)
    }
}
