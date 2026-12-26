package com.cognara.app

import com.cognara.app.agent.MaterialImport
import com.cognara.app.data.Course
import com.cognara.app.data.Scene
import com.cognara.app.engine.OcrText
import com.cognara.app.engine.VideoExport
import com.cognara.app.engine.WavPcm
import com.cognara.app.ui.TranscriptText
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.4.0 media pure logic: WAV parsing / PCM normalization for MP4
 * narration, OCR text cleanup, transcript segment joining, and the
 * source labels that mark OCR / transcription docs. Android-bound parts
 * (ML Kit, SpeechRecognizer, MediaCodec) are not exercised here.
 */
class CognaraV4MediaTest {

    /* ---------------- WAV fixtures ---------------- */

    private fun le16(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    private fun le32(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 24) and 0xFF)
    }

    private fun pcm16(vararg samples: Int): ByteArray {
        val out = ByteArrayOutputStream()
        samples.forEach { le16(out, it) }
        return out.toByteArray()
    }

    private fun wav(
        pcm: ByteArray,
        sampleRate: Int = 22_050,
        channels: Int = 1,
        bitsPerSample: Int = 16,
        audioFormat: Int = 1,
        extraOddChunk: Boolean = false,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        body.write("WAVE".toByteArray(Charsets.US_ASCII))
        body.write("fmt ".toByteArray(Charsets.US_ASCII))
        le32(body, 16)
        le16(body, audioFormat)
        le16(body, channels)
        le32(body, sampleRate)
        le32(body, sampleRate * channels * bitsPerSample / 8)
        le16(body, channels * bitsPerSample / 8)
        le16(body, bitsPerSample)
        if (extraOddChunk) {
            body.write("LIST".toByteArray(Charsets.US_ASCII))
            le32(body, 3)
            body.write(byteArrayOf(1, 2, 3))
            body.write(0) // word-alignment pad
        }
        body.write("data".toByteArray(Charsets.US_ASCII))
        le32(body, pcm.size)
        body.write(pcm)
        val bodyBytes = body.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        le32(out, bodyBytes.size)
        out.write(bodyBytes)
        return out.toByteArray()
    }

    /* ---------------- WAV parsing ---------------- */

    @Test
    fun parseWavReadsMonoPcmAndDuration() {
        val pcm = pcm16(0, 1000, -1000, 32767, -32768)
        val parsed = VideoExport.parseWav(wav(pcm, sampleRate = 24_000))
        assertTrue(parsed != null)
        parsed!!
        assertEquals(24_000, parsed.sampleRate)
        assertEquals(1, parsed.channels)
        assertEquals(16, parsed.bitsPerSample)
        assertArrayEquals(pcm, parsed.pcm)
        // 5 samples at 24 kHz is under a millisecond.
        assertEquals(0L, parsed.durationMs)
        val oneSecond = VideoExport.parseWav(
            wav(ByteArray(24_000 * 2), sampleRate = 24_000),
        )
        assertEquals(1000L, oneSecond!!.durationMs)
    }

    @Test
    fun parseWavSkipsOddSizedChunks() {
        val pcm = pcm16(10, 20, 30)
        val parsed = VideoExport.parseWav(wav(pcm, extraOddChunk = true))
        assertArrayEquals(pcm, parsed!!.pcm)
    }

    @Test
    fun parseWavRejectsNonWavAndCompressed() {
        assertNull(VideoExport.parseWav(ByteArray(0)))
        assertNull(VideoExport.parseWav("not a wav file at all, really".toByteArray()))
        // Format 6 = A-law: not PCM, must not be muxed as narration.
        assertNull(VideoExport.parseWav(wav(pcm16(1, 2), audioFormat = 6)))
        // Truncated header.
        assertNull(VideoExport.parseWav(wav(pcm16(1, 2)).copyOf(20)))
    }

    @Test
    fun parseWavTrimsPartialFrame() {
        // Stereo 16-bit frames are 4 bytes; a trailing partial frame drops.
        val pcm = pcm16(100, 200, 300) + byteArrayOf(0x7F)
        val parsed = VideoExport.parseWav(wav(pcm, channels = 2))
        assertEquals(4, parsed!!.pcm.size)
    }

    @Test
    fun pcmDurationMsMath() {
        assertEquals(1000L, VideoExport.pcmDurationMs(48_000, 24_000, 1, 16))
        assertEquals(500L, VideoExport.pcmDurationMs(48_000, 24_000, 2, 16))
        assertEquals(0L, VideoExport.pcmDurationMs(48_000, 0, 1, 16))
    }

    /* ---------------- PCM normalization ---------------- */

    @Test
    fun downmixAveragesChannels() {
        val stereo = pcm16(1000, 3000, -2000, 2000)
        assertArrayEquals(pcm16(2000, 0), VideoExport.downmixToMono16(stereo, 2))
        val mono = pcm16(5, -5)
        assertArrayEquals(mono, VideoExport.downmixToMono16(mono, 1))
    }

    @Test
    fun resampleChangesLengthAndKeepsEndpoints() {
        val input = pcm16(0, 10_000, 20_000, 10_000)
        val up = VideoExport.resampleMono16(input, 12_000, 24_000)
        assertEquals(8 * 2, up.size)
        assertArrayEquals(pcm16(0), up.copyOfRange(0, 2))
        val same = VideoExport.resampleMono16(input, 24_000, 24_000)
        assertArrayEquals(input, same)
        assertEquals(0, VideoExport.resampleMono16(ByteArray(0), 12_000, 24_000).size)
    }

    @Test
    fun normalizeNarrationPcmToMono24k() {
        val stereo = WavPcm(
            sampleRate = 48_000, channels = 2, bitsPerSample = 16,
            pcm = ByteArray(48_000 * 2 * 2), // 1 s stereo silence
        )
        val normalized = VideoExport.normalizeNarrationPcm(stereo)
        assertEquals(24_000 * 2, normalized!!.size)
        val eightBit = WavPcm(24_000, 1, 8, ByteArray(24_000))
        assertNull(VideoExport.normalizeNarrationPcm(eightBit))
    }

    @Test
    fun slotFramesCoverNarrationWithMinimum() {
        // Silent / short narration keeps the classic 4 s slot (60 frames).
        assertEquals(60, VideoExport.slotFramesForAudio(0))
        assertEquals(60, VideoExport.slotFramesForAudio(3_000))
        // 10 s narration + 0.3 s tail at 15 fps.
        assertEquals(155, VideoExport.slotFramesForAudio(10_000))
    }

    @Test
    fun narrationTextSelection() {
        val course = Course(title = "光合作用", summary = "从光反应开始")
        assertEquals("光合作用。从光反应开始", VideoExport.coverNarration(course))
        assertEquals(
            "COGNARA 课堂",
            VideoExport.coverNarration(Course(title = "", summary = "")),
        )
        assertEquals(
            "讲稿",
            VideoExport.sceneNarration(Scene(narration = "讲稿", body = "正文")),
        )
        assertEquals(
            "正文",
            VideoExport.sceneNarration(Scene(narration = " ", body = "正文")),
        )
    }

    /* ---------------- OCR text cleanup ---------------- */

    @Test
    fun ocrCleanLineRemovesCjkInnerSpaces() {
        assertEquals("光合作用是植物的本领", OcrText.cleanLine("光 合 作 用 是 植 物 的 本 领"))
        assertEquals("Hello 世界 2026", OcrText.cleanLine("  Hello   世界  2026 "))
        assertEquals("", OcrText.cleanLine("   "))
        assertEquals("第一章。绪论", OcrText.cleanLine("第 一 章 。 绪 论"))
    }

    @Test
    fun ocrAssembleBlocksAndDedupes() {
        val text = OcrText.assemble(
            listOf(
                listOf("第 一 章", "光合作用", "光合作用", ""),
                listOf("  ", "叶绿体是场所"),
                emptyList(),
            ),
        )
        assertEquals("第一章\n光合作用\n\n叶绿体是场所", text)
        assertEquals("", OcrText.assemble(emptyList()))
        assertEquals("", OcrText.assemble(listOf(listOf(" ", ""))))
    }

    @Test
    fun ocrSourceLabelsRoundTrip() {
        val source = MaterialImport.ocrMediaSource("笔记.jpg", "materials/abc.jpg")
        assertTrue(source.contains(MaterialImport.OCR_SOURCE_LABEL))
        assertEquals("materials/abc.jpg", MaterialImport.mediaPathFromSource(source))
        assertEquals(
            MaterialImport.MediaKind.IMAGE,
            MaterialImport.mediaKindFromSource(source),
        )
        assertEquals("图片材料（图片 OCR）· 笔记.jpg", MaterialImport.displaySource(source))

        val plain = MaterialImport.mediaSource(
            MaterialImport.MediaKind.IMAGE, "笔记.jpg", "materials/abc.jpg",
        )
        val labelled = MaterialImport.withOcrLabel(plain)
        assertTrue(labelled.contains(MaterialImport.OCR_SOURCE_LABEL))
        assertEquals("materials/abc.jpg", MaterialImport.mediaPathFromSource(labelled))
        assertEquals(labelled, MaterialImport.withOcrLabel(labelled)) // idempotent
        assertEquals("手动笔记", MaterialImport.withOcrLabel("手动笔记"))
    }

    /* ---------------- transcript joining ---------------- */

    @Test
    fun transcriptJoinSegmentsAddsSentencePunctuation() {
        assertEquals(
            "今天讲光合作用。叶绿体是场所",
            TranscriptText.joinSegments(listOf("今天讲光合作用", "叶绿体是场所")),
        )
        assertEquals(
            "已经有句号。下一句",
            TranscriptText.joinSegments(listOf("已经有句号。", "下一句")),
        )
        assertEquals(
            "逗号结尾，接着说",
            TranscriptText.joinSegments(listOf("逗号结尾，", "接着说")),
        )
    }

    @Test
    fun transcriptJoinSegmentsDropsBlanksAndEchoes() {
        assertEquals(
            "第一句。第二句",
            TranscriptText.joinSegments(listOf("第一句", " ", "第一句", "第二句")),
        )
        assertEquals("", TranscriptText.joinSegments(emptyList()))
        assertEquals("", TranscriptText.joinSegments(listOf("", "  ")))
    }

    @Test
    fun transcriptMergePartialForLiveDisplay() {
        assertEquals("正在说", TranscriptText.mergePartial("", "正在说"))
        assertEquals("已完成。", TranscriptText.mergePartial("已完成。", ""))
        assertEquals(
            "已完成。正在说",
            TranscriptText.mergePartial("已完成。", "正在说"),
        )
        assertEquals(
            "已完成。正在说",
            TranscriptText.mergePartial("已完成", "正在说"),
        )
    }
}
