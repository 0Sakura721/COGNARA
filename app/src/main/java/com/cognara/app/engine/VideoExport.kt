package com.cognara.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Planar YUV 4:2:0 frame (BT.601 limited range), chroma at half resolution. */
internal class YuvPlanes(val y: ByteArray, val u: ByteArray, val v: ByteArray)

/**
 * MP4 export: 1280×720, 15 fps, about 4 seconds per scene (cover included),
 * simple cross-fade between scenes, **no audio track** — the narration is
 * burned in as a subtitle bar instead. The UI copy must say so honestly.
 *
 * Implementation: each scene is rendered once to a [Bitmap] with Canvas,
 * converted once to planar YUV, and fed to an AVC [MediaCodec] encoder in
 * byte-buffer mode (`COLOR_FormatYUV420Flexible`, filled through
 * [MediaCodec.getInputImage] so plane strides are honoured), then muxed
 * with [MediaMuxer]. Presentation timestamps come from the frame index, so
 * export runs as fast as the encoder allows instead of in real time.
 *
 * Any encoder/muxer failure returns null (partial file deleted) instead of
 * crashing; coroutine cancellation is rethrown after cleanup. [onProgress]
 * is invoked on a background thread with values in 0f..1f.
 */
object VideoExport {

    const val WIDTH = 1280
    const val HEIGHT = 720
    const val FPS = 15
    const val SECONDS_PER_SCENE = 4
    private const val FRAMES_PER_SCENE = FPS * SECONDS_PER_SCENE
    private const val TRANSITION_FRAMES = 8
    private const val BIT_RATE = 2_500_000
    private const val TIMEOUT_US = 10_000L

    /**
     * Export [course] to an MP4 in the app Downloads folder (also published
     * to the system Downloads collection on Android 10+). Null on failure.
     */
    suspend fun export(
        context: Context,
        course: Course,
        onProgress: (Float) -> Unit,
    ): File? {
        val appContext = context.applicationContext
        val file = withContext(Dispatchers.IO) {
            runCatching {
                ExportFiles.uniqueFile(
                    ExportFiles.downloadsDir(appContext),
                    ExportFiles.safeName(course.title) + ".mp4",
                )
            }.getOrNull()
        } ?: return null
        val ok = try {
            withContext(Dispatchers.Default) { encode(course, file, onProgress) }
            file.exists() && file.length() > 0
        } catch (e: CancellationException) {
            runCatching { file.delete() }
            throw e
        } catch (e: Exception) {
            false
        }
        if (!ok) {
            runCatching { file.delete() }
            return null
        }
        ExportFiles.publishToDownloads(appContext, file, "video/mp4")
        runCatching { onProgress(1f) }
        return file
    }

    private suspend fun encode(course: Course, file: File, onProgress: (Float) -> Unit) {
        val scenes = course.scenes.ifEmpty {
            listOf(Scene(title = course.title.ifBlank { "COGNARA 课堂" }, body = course.summary))
        }
        // Frame 0 is the cover; then one frame block per scene.
        val bitmaps = mutableListOf<Bitmap>()
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            bitmaps += renderCover(course, scenes.size)
            scenes.forEachIndexed { index, scene ->
                bitmaps += renderScene(course, scene, index, scenes.size)
            }
            val planes = bitmaps.map { bitmapToYuv(it) }
            val totalFrames = planes.size * FRAMES_PER_SCENE

            val format = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT,
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec = encoder
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val muxerObj = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = muxerObj

            val info = MediaCodec.BufferInfo()
            var trackIndex = -1
            var frameIndex = 0
            var inputDone = false
            var outputDone = false
            var stallRounds = 0
            while (!outputDone) {
                currentCoroutineContext().ensureActive()
                var progressed = false
                if (!inputDone) {
                    val inputIndex = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        progressed = true
                        if (frameIndex < totalFrames) {
                            val size = fillInputBuffer(
                                encoder, inputIndex, framePlanes(planes, frameIndex),
                            )
                            val ptsUs = frameIndex * 1_000_000L / FPS
                            encoder.queueInputBuffer(inputIndex, 0, size, ptsUs, 0)
                            frameIndex++
                            runCatching { onProgress(frameIndex.toFloat() / totalFrames) }
                        } else {
                            val ptsUs = totalFrames * 1_000_000L / FPS
                            encoder.queueInputBuffer(
                                inputIndex, 0, 0, ptsUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        }
                    }
                }
                // Drain whatever output is ready.
                while (true) {
                    val outputIndex = encoder.dequeueOutputBuffer(
                        info, if (inputDone) TIMEOUT_US else 0L,
                    )
                    when {
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            progressed = true
                            if (trackIndex < 0) {
                                trackIndex = muxerObj.addTrack(encoder.outputFormat)
                                muxerObj.start()
                                muxerStarted = true
                            }
                        }
                        outputIndex >= 0 -> {
                            progressed = true
                            val buffer = encoder.getOutputBuffer(outputIndex)
                            if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                info.size = 0
                            }
                            if (info.size > 0 && buffer != null) {
                                check(muxerStarted) { "encoder output before format change" }
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                muxerObj.writeSampleData(trackIndex, buffer, info)
                            }
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputDone = true
                            }
                        }
                        else -> break
                    }
                    if (outputDone) break
                }
                if (progressed) {
                    stallRounds = 0
                } else if (++stallRounds > 600) {
                    error("encoder stalled")
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            bitmaps.forEach { runCatching { it.recycle() } }
        }
    }

    /** Planes for [frameIndex], cross-fading into the next scene at the tail. */
    private fun framePlanes(planes: List<YuvPlanes>, frameIndex: Int): YuvPlanes {
        val sceneIndex = (frameIndex / FRAMES_PER_SCENE).coerceAtMost(planes.lastIndex)
        val within = frameIndex % FRAMES_PER_SCENE
        val fadeStart = FRAMES_PER_SCENE - TRANSITION_FRAMES
        return if (within >= fadeStart && sceneIndex < planes.lastIndex) {
            val alpha = (within - fadeStart + 1).toFloat() / (TRANSITION_FRAMES + 1)
            blendPlanes(planes[sceneIndex], planes[sceneIndex + 1], alpha)
        } else {
            planes[sceneIndex]
        }
    }

    private fun fillInputBuffer(codec: MediaCodec, index: Int, planes: YuvPlanes): Int {
        val image = runCatching { codec.getInputImage(index) }.getOrNull()
        if (image != null && image.planes.size >= 3) {
            fillPlane(image.planes[0], planes.y, WIDTH, HEIGHT)
            fillPlane(image.planes[1], planes.u, WIDTH / 2, HEIGHT / 2)
            fillPlane(image.planes[2], planes.v, WIDTH / 2, HEIGHT / 2)
            return 0 // size must be 0 when the input Image was filled
        }
        // Fallback for encoders without an input Image: assume NV12 layout
        // (Y plane followed by interleaved UV). Rare; failure still returns
        // null from export() instead of crashing.
        val buffer = codec.getInputBuffer(index) ?: error("no input buffer")
        buffer.clear()
        buffer.put(planes.y)
        val chroma = planes.u.size
        val interleaved = ByteArray(chroma * 2)
        for (i in 0 until chroma) {
            interleaved[i * 2] = planes.u[i]
            interleaved[i * 2 + 1] = planes.v[i]
        }
        buffer.put(interleaved)
        return planes.y.size + interleaved.size
    }

    private fun fillPlane(
        plane: android.media.Image.Plane,
        src: ByteArray,
        srcWidth: Int,
        srcHeight: Int,
    ) {
        val buffer = plane.buffer
        buffer.clear()
        if (plane.pixelStride == 1) {
            for (row in 0 until srcHeight) {
                buffer.position(row * plane.rowStride)
                buffer.put(src, row * srcWidth, srcWidth)
            }
        } else {
            for (row in 0 until srcHeight) {
                val rowBase = row * plane.rowStride
                val srcBase = row * srcWidth
                for (col in 0 until srcWidth) {
                    buffer.put(rowBase + col * plane.pixelStride, src[srcBase + col])
                }
            }
        }
    }

    private fun bitmapToYuv(bitmap: Bitmap): YuvPlanes {
        val pixels = IntArray(WIDTH * HEIGHT)
        bitmap.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        return rgbToYuv(pixels, WIDTH, HEIGHT)
    }

    /** ARGB pixels → planar YUV420 (BT.601 limited range). Pure; unit-tested. */
    internal fun rgbToYuv(pixels: IntArray, width: Int, height: Int): YuvPlanes {
        val yPlane = ByteArray(width * height)
        val uPlane = ByteArray(width / 2 * (height / 2))
        val vPlane = ByteArray(width / 2 * (height / 2))
        for (row in 0 until height) {
            for (col in 0 until width) {
                val pixel = pixels[row * width + col]
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yPlane[row * width + col] = y.coerceIn(0, 255).toByte()
                if (row % 2 == 0 && col % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    val chromaIndex = (row / 2) * (width / 2) + col / 2
                    uPlane[chromaIndex] = u.coerceIn(0, 255).toByte()
                    vPlane[chromaIndex] = v.coerceIn(0, 255).toByte()
                }
            }
        }
        return YuvPlanes(yPlane, uPlane, vPlane)
    }

    /** Linear blend of two frames; [alpha] 0 = [a], 1 = [b]. Pure; unit-tested. */
    internal fun blendPlanes(a: YuvPlanes, b: YuvPlanes, alpha: Float): YuvPlanes {
        fun blend(x: ByteArray, y: ByteArray): ByteArray {
            val out = ByteArray(x.size)
            val keep = 1f - alpha
            for (i in x.indices) {
                val value = (x[i].toInt() and 0xFF) * keep + (y[i].toInt() and 0xFF) * alpha
                out[i] = value.toInt().coerceIn(0, 255).toByte()
            }
            return out
        }
        return YuvPlanes(blend(a.y, b.y), blend(a.u, b.u), blend(a.v, b.v))
    }

    /* ---------------- frame rendering (Canvas) ---------------- */

    private data class Palette(val bg: Int, val accent: Int)

    private val palettes = listOf(
        Palette(Color.rgb(18, 28, 48), Color.rgb(94, 156, 255)),
        Palette(Color.rgb(16, 40, 36), Color.rgb(64, 199, 160)),
        Palette(Color.rgb(42, 26, 52), Color.rgb(190, 130, 255)),
        Palette(Color.rgb(48, 32, 18), Color.rgb(255, 176, 92)),
        Palette(Color.rgb(20, 36, 54), Color.rgb(92, 200, 235)),
    )

    private fun renderCover(course: Course, sceneCount: Int): Bitmap {
        val palette = palettes[0]
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.bg)
        drawAccentBar(canvas, palette)
        var y = 150f
        y += drawText(canvas, "COGNARA 课堂", 80f, y, 30f, palette.accent, bold = true)
        y += 18f
        y += drawText(
            canvas, course.title.ifBlank { "COGNARA 课堂" }, 80f, y, 64f,
            Color.WHITE, bold = true, maxLines = 2,
        )
        y += 16f
        if (course.summary.isNotBlank()) {
            y += drawText(
                canvas, course.summary, 80f, y, 32f,
                Color.rgb(198, 210, 228), maxLines = 3,
            )
        }
        drawText(
            canvas, "共 $sceneCount 个场景 · 无声视频，讲解以字幕呈现",
            80f, HEIGHT - 120f, 28f, Color.rgb(160, 176, 200),
        )
        return bitmap
    }

    private fun renderScene(course: Course, scene: Scene, index: Int, total: Int): Bitmap {
        val palette = palettes[(index + 1) % palettes.size]
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.bg)
        drawAccentBar(canvas, palette)

        var y = 56f
        drawText(
            canvas, "${index + 1} / $total · ${scene.type.label}", 80f, y, 28f,
            palette.accent, bold = true,
        )
        drawText(
            canvas, course.title, WIDTH - 480f, y, 26f,
            Color.rgb(150, 166, 192), maxWidth = 400,
        )
        y += 54f
        y += drawText(
            canvas, scene.title.ifBlank { "场景 ${index + 1}" }, 80f, y, 52f,
            Color.WHITE, bold = true, maxLines = 2,
        )
        y += 14f
        if (scene.body.isNotBlank()) {
            y += drawText(
                canvas, scene.body, 80f, y, 31f,
                Color.rgb(205, 216, 235), maxLines = 3,
            )
            y += 10f
        }
        val lines = sceneLines(scene)
        val subtitleTop = HEIGHT - 128f
        for (line in lines) {
            if (y > subtitleTop - 52f) break
            val height = measureText(line, 32f, WIDTH - 190, maxLines = 2)
            if (y + height > subtitleTop - 8f) break
            y += drawText(canvas, line, 96f, y, 32f, Color.WHITE, maxLines = 2)
            y += 12f
        }

        // Subtitle bar: narration, falling back to the scene body.
        val subtitle = scene.narration.ifBlank { scene.body }.trim()
        if (subtitle.isNotBlank()) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(205, 0, 0, 0)
            }
            canvas.drawRoundRect(
                RectF(64f, subtitleTop, WIDTH - 64f, HEIGHT - 36f), 18f, 18f, paint,
            )
            drawText(
                canvas, subtitle, 96f, subtitleTop + 16f, 29f, Color.WHITE,
                maxLines = 2, maxWidth = WIDTH - 192,
            )
        }
        // Progress segments.
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent }
        val fraction = (index + 1).toFloat() / total.coerceAtLeast(1)
        canvas.drawRect(0f, HEIGHT - 8f, WIDTH * fraction, HEIGHT.toFloat(), paint)
        return bitmap
    }

    private fun sceneLines(scene: Scene): List<String> {
        val lines = mutableListOf<String>()
        scene.bullets.forEach { lines += "• $it" }
        if (scene.formula.isNotBlank()) lines += "公式：${scene.formula}"
        if (scene.type == SceneType.SIM) {
            lines += "交互仿真（${scene.simKind.ifBlank { "模板" }}）请在 App 内动手操作"
        }
        if (scene.code.isNotBlank()) {
            scene.code.lines().filter { it.isNotBlank() }.take(4).forEach { lines += it }
        }
        scene.questions.forEachIndexed { qi, q -> lines += "测验 ${qi + 1}：${q.prompt}" }
        scene.milestones.forEach { lines += (if (it.done) "☑ " else "☐ ") + it.title }
        scene.gamePairs.forEach { lines += "配对：${it.substringBefore('=')} → ?" }
        if (scene.mindNodes.isNotEmpty()) lines += scene.mindNodes.joinToString(" · ")
        return lines
    }

    private fun drawAccentBar(canvas: Canvas, palette: Palette) {
        val paint = Paint().apply { color = palette.accent }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 10f, paint)
        canvas.drawCircle(WIDTH - 90f, 86f, 54f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
        })
    }

    private fun textPaint(size: Float, color: Int, bold: Boolean): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun layout(
        text: String,
        size: Float,
        color: Int,
        bold: Boolean,
        maxWidth: Int,
        maxLines: Int,
    ): StaticLayout = StaticLayout.Builder
        .obtain(text, 0, text.length, textPaint(size, color, bold), maxWidth.coerceAtLeast(1))
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setLineSpacing(0f, 1.18f)
        .setMaxLines(maxLines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()

    private fun measureText(text: String, size: Float, maxWidth: Int, maxLines: Int): Float =
        layout(text, size, Color.WHITE, bold = false, maxWidth = maxWidth, maxLines = maxLines)
            .height.toFloat()

    /** Draw wrapped text at ([x], [y]); returns the height consumed. */
    private fun drawText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        bold: Boolean = false,
        maxLines: Int = 1,
        maxWidth: Int = WIDTH - 160,
    ): Float {
        if (text.isBlank()) return 0f
        val layout = layout(text, size, color, bold, maxWidth, maxLines)
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }
}
