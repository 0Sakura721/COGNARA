package com.cognara.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
* Pure OCR text cleanup / assembly (no Android or ML Kit types), so it can
* be unit-tested on the JVM. ML Kit returns blocks of lines; Chinese OCR
* commonly inserts a space between adjacent CJK characters and repeats a
* line when blocks overlap, both of which are cleaned here.
*/
object OcrText {

/** One recognized line, cleaned: trimmed, inner spacing normalized. */
fun cleanLine(raw: String): String {
val collapsed = raw.replace(Regex("[ \\t\\u3000]+"), " ").trim()
if (collapsed.isEmpty()) return ""
val sb = StringBuilder(collapsed.length)
for (i in collapsed.indices) {
val c = collapsed[i]
if (c == ' ' && i > 0 && i < collapsed.lastIndex &&
isCjk(collapsed[i - 1]) && isCjk(collapsed[i + 1])
) {
continue // space squeezed between two CJK characters
}
sb.append(c)
}
return sb.toString()
}

/**
* Assemble recognized blocks (each a list of raw lines) into document
* text: lines keep their order, blocks are separated by a blank line,
* blank lines and immediately repeated lines are dropped.
*/
fun assemble(blocks: List<List<String>>): String {
val outBlocks = mutableListOf<String>()
for (block in blocks) {
val lines = mutableListOf<String>()
for (raw in block) {
val line = cleanLine(raw)
if (line.isEmpty()) continue
if (lines.lastOrNull() == line) continue
lines += line
}
if (lines.isNotEmpty()) outBlocks += lines.joinToString("\n")
}
return outBlocks.joinToString("\n\n")
}

private fun isCjk(c: Char): Boolean =
c in '一'..'鿿' || // CJK unified ideographs
c in '぀'..'ヿ' || // hiragana + katakana
c in '가'..'힯' || // hangul syllables
c in "，。、；：？！·…—「」『』（）《》〈〉％"
}

/** Outcome of one OCR run; [text] blank + [error] set means honest failure. */
data class OcrOutcome(val text: String, val error: String? = null) {
val succeeded: Boolean get() = text.isNotBlank()
}

/**
* On-device Chinese OCR via ML Kit's bundled model
* (com.google.mlkit:text-recognition-chinese): the model ships inside the
* APK, so recognition works fully offline with no Play Services download.
* A fresh recognizer is created per call and always closed; failures and
* empty results come back as [OcrOutcome] instead of throwing, so callers
* can fall back to manual transcription.
*/
object OcrEngine {

/** Long-edge cap: bigger photos are downsampled before recognition. */
private const val MAX_EDGE = 4096
private const val TIMEOUT_MS = 30_000L

/** Scale [bitmap] down so its long edge is at most [MAX_EDGE]. */
private fun downsample(bitmap: Bitmap): Bitmap {
val longEdge = maxOf(bitmap.width, bitmap.height)
if (longEdge <= MAX_EDGE) return bitmap
val scale = MAX_EDGE.toFloat() / longEdge
return Bitmap.createScaledBitmap(
bitmap,
(bitmap.width * scale).toInt().coerceAtLeast(1),
(bitmap.height * scale).toInt().coerceAtLeast(1),
true,
)
}

/** OCR an archived image file (EXIF rotation honoured by ML Kit). */
suspend fun recognizeFile(context: Context, file: File): OcrOutcome {
if (!file.exists() || file.length() == 0L) {
return OcrOutcome("", "图片文件不存在或为空")
}
val image = try {
val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
BitmapFactory.decodeFile(file.absolutePath, bounds)
if (maxOf(bounds.outWidth, bounds.outHeight) > MAX_EDGE) {
// Decode a downsampled copy ourselves (fromFilePath would load the
// full-resolution photo); carry EXIF rotation over manually.
var sample = 1
while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) {
sample *= 2
}
val decoded = BitmapFactory.decodeFile(
file.absolutePath,
BitmapFactory.Options().apply { inSampleSize = sample },
) ?: return OcrOutcome("", "读不到这张图片")
val rotation = runCatching {
when (ExifInterface(file.absolutePath).getAttributeInt(
ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
)) {
ExifInterface.ORIENTATION_ROTATE_90 -> 90
ExifInterface.ORIENTATION_ROTATE_180 -> 180
ExifInterface.ORIENTATION_ROTATE_270 -> 270
else -> 0
}
}.getOrDefault(0)
val scaled = downsample(decoded)
try {
InputImage.fromBitmap(scaled, rotation)
} finally {
if (scaled !== decoded) decoded.recycle()
}
} else {
InputImage.fromFilePath(context.applicationContext, Uri.fromFile(file))
}
} catch (e: CancellationException) {
throw e
} catch (e: Exception) {
return OcrOutcome("", "读不到这张图片：${e.message?: "未知错误"}")
}
return recognize(image)
}

/** OCR an in-memory bitmap (e.g. a camera preview frame). */
suspend fun recognizeBitmap(bitmap: Bitmap, rotationDegrees: Int = 0): OcrOutcome {
val image = try {
InputImage.fromBitmap(downsample(bitmap), rotationDegrees)
} catch (e: CancellationException) {
throw e
} catch (e: Exception) {
return OcrOutcome("", "读不到这张图片：${e.message?: "未知错误"}")
}
return recognize(image)
}

private suspend fun recognize(image: InputImage): OcrOutcome =
withContext(Dispatchers.Default) {
val recognizer = try {
TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
} catch (e: Exception) {
return@withContext OcrOutcome("", "OCR 引擎初始化失败：${e.message?: "未知错误"}")
}
try {
val result: Text = withTimeoutOrNull<Text>(TIMEOUT_MS) {
suspendCancellableCoroutine<Text> { cont ->
recognizer.process(image)
.addOnSuccessListener { text ->
if (cont.isActive) cont.resume(text)
}
.addOnFailureListener { error ->
if (cont.isActive) cont.resumeWithException(error)
}
}
} ?: return@withContext OcrOutcome("", "OCR 识别超时，请换一张更清晰的图片重试")
val blocks = result.textBlocks.map { block ->
block.lines.map { line -> line.text}
}
val text = OcrText.assemble(blocks)
if (text.isBlank()) {
OcrOutcome("", "没有识别到文字（图片可能太模糊、太暗，或图中本来就没有文字）")
} else {
OcrOutcome(text)
}
} catch (e: CancellationException) {
throw e
} catch (e: Exception) {
OcrOutcome("", "OCR 识别失败：${e.message?: "未知错误"}")
} finally {
runCatching { recognizer.close()}
}
}
}
