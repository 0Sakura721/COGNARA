package com.cognara.app

import com.cognara.app.sync.ConflictCopyNaming
import com.cognara.app.sync.SyncAction
import com.cognara.app.sync.SyncConfig
import com.cognara.app.sync.SyncEntityKind
import com.cognara.app.sync.SyncHash
import com.cognara.app.sync.SyncLogEntry
import com.cognara.app.sync.SyncLogLogic
import com.cognara.app.sync.SyncManifest
import com.cognara.app.sync.SyncManifestEntry
import com.cognara.app.sync.SyncPlanner
import com.cognara.app.sync.SyncThrottle
import com.cognara.app.sync.WebDavErrors
import com.cognara.app.sync.WebDavPaths
import com.cognara.app.transcribe.AudioTrackInfo
import com.cognara.app.transcribe.TRANSCRIBE_MAX_UPLOAD_BYTES
import com.cognara.app.transcribe.TranscribeDecision
import com.cognara.app.transcribe.TranscribeDecider
import com.cognara.app.transcribe.TranscribeFormats
import com.cognara.app.transcribe.TranscribeUrls
import com.cognara.app.transcribe.TranscriptFormat
import com.cognara.app.transcribe.TranscriptSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.7.0 WebDAV 同步 + 音视频转写纯逻辑测试：三方清单比对、冲突
 * 新者胜、增量选择、删除传播、WebDAV 路径拼接、转写降级决策与
 * segments 格式化。只触 sync/SyncLogic 与 transcribe/TranscribeLogic，
 * 纯 JVM 即可跑，不需要 Robolectric。
 */
class CognaraV7SyncTest {

    private fun entry(
        id: String,
        updatedAt: Long,
        hash: String,
        kind: SyncEntityKind = SyncEntityKind.COURSE,
        deleted: Boolean = false,
    ) = SyncManifestEntry(kind, id, updatedAt, hash, deleted)

    private fun manifest(vararg entries: SyncManifestEntry) =
        SyncManifest(entries.toList())

    /* ---------------- 清单比对 / 增量 ---------------- */

    @Test
    fun unchangedEntitiesTransferNothing() {
        val local = manifest(entry("a", 100, "h1"), entry("b", 100, "h2"))
        val remote = manifest(entry("a", 100, "h1"), entry("b", 100, "h2"))
        val plan = SyncPlanner.plan(local, remote, remote)
        assertFalse(plan.hasWork)
        assertEquals(2, plan.unchangedCount)
        assertTrue(plan.uploads.isEmpty())
        assertTrue(plan.downloads.isEmpty())
    }

    @Test
    fun onlyChangedEntitiesAreSelectedForUpload() {
        val base = manifest(entry("a", 100, "h1"), entry("b", 100, "h2"), entry("c", 100, "h3"))
        val local = manifest(entry("a", 100, "h1"), entry("b", 200, "h2-new"), entry("c", 100, "h3"))
        val plan = SyncPlanner.plan(local, base, base)
        assertEquals(listOf("b"), plan.uploads.map { it.id })
        assertTrue(plan.downloads.isEmpty())
        assertEquals(2, plan.unchangedCount)
    }

    @Test
    fun remoteOnlyChangeDownloads() {
        val base = manifest(entry("a", 100, "h1"))
        val remote = manifest(entry("a", 200, "h1-new"))
        val plan = SyncPlanner.plan(base, remote, base)
        assertEquals(listOf("a"), plan.downloads.map { it.id })
        assertTrue(plan.uploads.isEmpty())
    }

    @Test
    fun newLocalEntityUploadsAndNewRemoteEntityDownloads() {
        val local = manifest(entry("mine", 100, "h1"))
        val remote = manifest(entry("theirs", 100, "h2"))
        val plan = SyncPlanner.plan(local, remote, SyncManifest.EMPTY)
        assertEquals(listOf("mine"), plan.uploads.map { it.id })
        assertEquals(listOf("theirs"), plan.downloads.map { it.id })
    }

    @Test
    fun neverEditedSideFollowsInsteadOfConflicting() {
        // 首次同步：一台改过设置、另一台从未编辑（updatedAt=0）。
        val local = manifest(
            entry("settings", 0, "s-default", SyncEntityKind.SETTINGS),
        )
        val remote = manifest(
            entry("settings", 500, "s-edited", SyncEntityKind.SETTINGS),
        )
        val plan = SyncPlanner.plan(local, remote, SyncManifest.EMPTY)
        assertEquals(listOf("settings"), plan.downloads.map { it.id })
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test
    fun hashIsStableAndContentSensitive() {
        assertEquals(SyncHash.of("课程内容"), SyncHash.of("课程内容"))
        assertFalse(SyncHash.of("课程内容") == SyncHash.of("课程内容改"))
        assertEquals(64, SyncHash.of("x").length)
    }

    /* ---------------- 冲突：新者胜 + 副本 ---------------- */

    @Test
    fun bothChangedNewerLocalWinsConflict() {
        val base = manifest(entry("a", 100, "h0"))
        val local = manifest(entry("a", 300, "h-local"))
        val remote = manifest(entry("a", 200, "h-remote"))
        val plan = SyncPlanner.plan(local, remote, base)
        assertEquals(1, plan.conflicts.size)
        val conflict = plan.conflicts.single()
        assertTrue(conflict.winnerIsLocal)
        assertEquals("h-local", conflict.winner.hash)
        assertEquals("h-remote", conflict.loser.hash)
    }

    @Test
    fun bothChangedNewerRemoteWinsConflict() {
        val base = manifest(entry("a", 100, "h0"))
        val local = manifest(entry("a", 200, "h-local"))
        val remote = manifest(entry("a", 300, "h-remote"))
        val conflict = SyncPlanner.plan(local, remote, base).conflicts.single()
        assertFalse(conflict.winnerIsLocal)
        assertEquals("h-remote", conflict.winner.hash)
        assertEquals("h-local", conflict.loser.hash)
    }

    @Test
    fun firstSyncDifferingSameIdIsConflictNotOverwrite() {
        val local = manifest(entry("a", 100, "h-local"))
        val remote = manifest(entry("a", 100, "h-remote"))
        val plan = SyncPlanner.plan(local, remote, SyncManifest.EMPTY)
        assertEquals(1, plan.conflicts.size)
        assertTrue(plan.uploads.isEmpty())
        assertTrue(plan.downloads.isEmpty())
    }

    @Test
    fun equalTimestampConflictTieBreakIsDeterministic() {
        val local = entry("a", 100, "aaa")
        val remote = entry("a", 100, "bbb")
        val fromLocalSide = SyncPlanner.conflict(local, remote)
        val fromRemoteSide = SyncPlanner.conflict(remote, local)
        // 两台设备独立计算必须选出同一个胜者（bbb），才能收敛。
        assertEquals("bbb", fromLocalSide.winner.hash)
        assertEquals("bbb", fromRemoteSide.winner.hash)
    }

    @Test
    fun conflictCopyTitleCarriesMarkerAndDoesNotStack() {
        val title = ConflictCopyNaming.title("光合作用", 1_767_000_000_000L)
        assertTrue(title.startsWith("光合作用（冲突副本 "))
        assertTrue(ConflictCopyNaming.isConflictCopy(title))
        val again = ConflictCopyNaming.title(title, 1_767_100_000_000L)
        assertEquals(1, Regex("冲突副本").findAll(again).count())
        assertFalse(ConflictCopyNaming.isConflictCopy("光合作用"))
    }

    /* ---------------- 删除传播 ---------------- */

    @Test
    fun localDeletePropagatesToRemoteWhenRemoteUnchanged() {
        val base = manifest(entry("a", 100, "h1"))
        val plan = SyncPlanner.plan(SyncManifest.EMPTY, base, base)
        assertEquals(listOf("a"), plan.deleteRemotes.map { it.id })
    }

    @Test
    fun remoteTombstoneDeletesLocalWhenLocalUnchanged() {
        val base = manifest(entry("a", 100, "h1"))
        val remote = manifest(entry("a", 200, "h1", deleted = true))
        val plan = SyncPlanner.plan(base, remote, base)
        assertEquals(listOf("a"), plan.deleteLocals.map { it.id })
    }

    @Test
    fun deleteVersusEditKeepsTheEdit() {
        val base = manifest(entry("a", 100, "h1"))
        // 本地删了、远程改过：下载远程版本，不删。
        val remoteEdited = manifest(entry("a", 200, "h2"))
        val planA = SyncPlanner.plan(SyncManifest.EMPTY, remoteEdited, base)
        assertEquals(listOf("a"), planA.downloads.map { it.id })
        assertTrue(planA.deleteRemotes.isEmpty())
        // 远程删了、本地改过：上传本地版本，不删。
        val localEdited = manifest(entry("a", 200, "h2"))
        val remoteDeleted = manifest(entry("a", 300, "h1", deleted = true))
        val planB = SyncPlanner.plan(localEdited, remoteDeleted, base)
        assertEquals(listOf("a"), planB.uploads.map { it.id })
        assertTrue(planB.deleteLocals.isEmpty())
    }

    @Test
    fun tombstonesAloneNeedNoAction() {
        val remote = manifest(entry("a", 200, "h1", deleted = true))
        val plan = SyncPlanner.plan(SyncManifest.EMPTY, remote, remote)
        assertFalse(plan.hasWork)
    }

    /* ---------------- WebDAV 路径 / URL ---------------- */

    @Test
    fun collectionAndFileUrlsJoinCleanly() {
        assertEquals(
            "https://dav.example.com/dav/COGNARA/",
            WebDavPaths.collectionUrl("https://dav.example.com/dav/", "COGNARA"),
        )
        assertEquals(
            "https://dav.example.com/dav/COGNARA/manifest.json",
            WebDavPaths.manifestUrl("https://dav.example.com/dav", "/COGNARA/"),
        )
        assertEquals(
            "https://dav.example.com/COGNARA/entities/course-abc.json",
            WebDavPaths.entityUrl(
                "https://dav.example.com",
                "COGNARA",
                entry("abc", 1, "h"),
            ),
        )
    }

    @Test
    fun chineseAndSpaceSegmentsArePercentEncoded() {
        val url = WebDavPaths.collectionUrl(
            "https://dav.example.com",
            "我的 备份/COGNARA",
        )
        assertTrue(url.contains("%E6%88%91"))
        assertTrue(url.contains("%20"))
        assertFalse(url.contains(" "))
        assertTrue(url.endsWith("/COGNARA/"))
    }

    @Test
    fun remoteDirSanitizationRejectsTraversal() {
        assertEquals(SyncConfig.DEFAULT_REMOTE_DIR, WebDavPaths.sanitizeRemoteDir("../etc"))
        assertEquals(SyncConfig.DEFAULT_REMOTE_DIR, WebDavPaths.sanitizeRemoteDir("  "))
        assertEquals("backup/cognara", WebDavPaths.sanitizeRemoteDir("/backup//cognara/"))
        assertTrue(WebDavPaths.validateRemoteDir("../x") != null)
        assertNull(WebDavPaths.validateRemoteDir("COGNARA"))
    }

    @Test
    fun serverUrlValidationIsHonest() {
        assertNull(WebDavPaths.validateServerUrl("https://dav.example.com/dav"))
        assertTrue(WebDavPaths.validateServerUrl("") != null)
        assertTrue(WebDavPaths.validateServerUrl("dav.example.com") != null)
        assertTrue(WebDavPaths.validateServerUrl("https://user:pw@dav.example.com") != null)
        assertTrue(WebDavPaths.validateServerUrl("https://dav.example.com/dav?x=1") != null)
    }

    @Test
    fun collectionChainBuildsParentsFirst() {
        val chain = WebDavPaths.collectionChain(
            "https://dav.example.com/dav",
            "backup/COGNARA",
        )
        assertEquals(
            listOf(
                "https://dav.example.com/dav/backup/",
                "https://dav.example.com/dav/backup/COGNARA/",
                "https://dav.example.com/dav/backup/COGNARA/entities/",
            ),
            chain,
        )
    }

    @Test
    fun webDavErrorsMapStatusCodes() {
        assertTrue(WebDavErrors.describe(401).contains("401"))
        assertTrue(WebDavErrors.describe(404).contains("404"))
        assertTrue(WebDavErrors.describe(507).contains("空间不足"))
        assertTrue(WebDavErrors.isSuccess(207))
        assertTrue(WebDavErrors.isSuccess(201))
        assertFalse(WebDavErrors.isSuccess(401))
    }

    /* ---------------- 节流 / 日志 ---------------- */

    @Test
    fun autoSyncThrottleRespectsConfigAndInterval() {
        val config = SyncConfig("https://dav.example.com", "u", "COGNARA", autoSync = true)
        val now = 10_000_000_000L
        assertTrue(SyncThrottle.shouldAutoSync(config, true, 0L, now))
        assertFalse(
            SyncThrottle.shouldAutoSync(
                config, true, now - 60_000L, now,
            ),
        )
        assertTrue(
            SyncThrottle.shouldAutoSync(
                config, true, now - SyncThrottle.AUTO_SYNC_MIN_INTERVAL_MS, now,
            ),
        )
        assertFalse(
            SyncThrottle.shouldAutoSync(
                config.copy(autoSync = false), true, 0L, now,
            ),
        )
        assertFalse(SyncThrottle.shouldAutoSync(config, false, 0L, now))
        assertFalse(
            SyncThrottle.shouldAutoSync(SyncConfig(), true, 0L, now),
        )
    }

    @Test
    fun syncLogKeepsNewestCappedEntries() {
        var log = emptyList<SyncLogEntry>()
        repeat(35) { i ->
            log = SyncLogLogic.append(log, SyncLogEntry(i.toLong(), true, "m$i"))
        }
        assertEquals(SyncLogLogic.MAX_ENTRIES, log.size)
        assertEquals("m34", log.first().message)
    }

    /* ---------------- 转写决策 ---------------- */

    @Test
    fun transcribeUsesApiWhenKeyAndSizeOk() {
        val decision = TranscribeDecider.decide(
            fileName = "课堂录音.m4a",
            fileSizeBytes = 5L * 1024 * 1024,
            baseUrl = "https://api.openai.com/v1",
            hasApiKey = true,
        )
        assertEquals(TranscribeDecision.UseApi, decision)
    }

    @Test
    fun transcribeDegradesWithoutKeyHonestly() {
        val decision = TranscribeDecider.decide(
            fileName = "课堂录音.m4a",
            fileSizeBytes = 1024,
            baseUrl = "https://api.deepseek.com",
            hasApiKey = false,
        )
        assertTrue(decision is TranscribeDecision.Degrade)
        val reason = (decision as TranscribeDecision.Degrade).reason
        assertTrue(reason.contains("API Key"))
        assertTrue(reason.contains("没有转写出文字"))
    }

    @Test
    fun transcribeDegradesOversizeAndUnsupported() {
        val oversize = TranscribeDecider.decide(
            fileName = "长视频.mp4",
            fileSizeBytes = TRANSCRIBE_MAX_UPLOAD_BYTES + 1,
            baseUrl = "https://api.openai.com/v1",
            hasApiKey = true,
        )
        assertTrue(oversize is TranscribeDecision.Degrade)
        assertTrue(
            (oversize as TranscribeDecision.Degrade).reason.contains("上限"),
        )
        val unsupported = TranscribeDecider.decide(
            fileName = "录音.wma",
            fileSizeBytes = 1024,
            baseUrl = "https://api.openai.com/v1",
            hasApiKey = true,
        )
        assertTrue(unsupported is TranscribeDecision.Degrade)
        assertTrue(TranscribeFormats.isSupported("a.MP3"))
        assertFalse(TranscribeFormats.isSupported("a.wma"))
        assertEquals("audio/mpeg", TranscribeFormats.mimeTypeOf("a.mp3"))
        assertEquals("video/mp4", TranscribeFormats.mimeTypeOf("a.mp4"))
    }

    @Test
    fun transcriptionsUrlFollowsVersionSegmentRules() {
        assertEquals(
            "https://api.openai.com/v1/audio/transcriptions",
            TranscribeUrls.transcriptionsUrl("https://api.openai.com/v1"),
        )
        assertEquals(
            "https://api.example.com/v1/audio/transcriptions",
            TranscribeUrls.transcriptionsUrl("https://api.example.com/"),
        )
        assertEquals(
            "https://api.example.com/v1/audio/transcriptions",
            TranscribeUrls.transcriptionsUrl(
                "https://api.example.com/v1/audio/transcriptions",
            ),
        )
    }

    /* ---------------- segments / 骨架格式化 ---------------- */

    @Test
    fun timestampFormatting() {
        assertEquals("00:00", TranscriptFormat.timestamp(0.0))
        assertEquals("01:05", TranscriptFormat.timestamp(65.0))
        assertEquals("59:59", TranscriptFormat.timestamp(3599.0))
        assertEquals("1:02:03", TranscriptFormat.timestamp(3723.0))
        assertEquals("00:00", TranscriptFormat.timestamp(-5.0))
    }

    @Test
    fun segmentsFormatWithTimestampsSortedAndSkippingBlanks() {
        val segments = listOf(
            TranscriptSegment(12.0, 20.0, "第二段"),
            TranscriptSegment(0.0, 12.0, "第一段"),
            TranscriptSegment(20.0, 21.0, "  "),
        )
        assertEquals(
            "[00:00] 第一段\n[00:12] 第二段",
            TranscriptFormat.formatSegments(segments, "整段文本"),
        )
        assertEquals(
            "整段文本",
            TranscriptFormat.formatSegments(emptyList(), "整段文本"),
        )
    }

    @Test
    fun transcriptDocCarriesSourceAndSegments() {
        val content = TranscriptFormat.transcriptDocContent(
            fileName = "听力.mp3",
            model = "whisper-1",
            segments = listOf(TranscriptSegment(0.0, 3.0, "Hello everyone")),
            fullText = "Hello everyone",
            durationMs = 65_000,
        )
        assertTrue(content.contains("来源文件：听力.mp3"))
        assertTrue(content.contains("[00:00] Hello everyone"))
        assertTrue(content.contains("时长：01:05"))
        assertEquals(
            "听力 · 转写稿",
            TranscriptFormat.docTitle("听力.mp3", transcribed = true),
        )
    }

    @Test
    fun skeletonDocStatesNotTranscribedWithTrackInfoAndAnchors() {
        val content = TranscriptFormat.skeletonDocContent(
            fileName = "课堂.mp4",
            info = AudioTrackInfo(
                durationMs = 204_000,
                sampleRateHz = 44100,
                channelCount = 2,
                mimeType = "audio/mp4a-latm",
                hasAudioTrack = true,
            ),
            reason = "还没有配置模型 API Key，没有转写出文字。",
        )
        assertTrue(content.contains("未转写"))
        assertTrue(content.contains("44100 Hz"))
        assertTrue(content.contains("双声道"))
        assertTrue(content.contains("[00:00]"))
        assertTrue(content.contains("[03:00]"))
        assertEquals(
            "课堂 · 笔记骨架（未转写）",
            TranscriptFormat.docTitle("课堂.mp4", transcribed = false),
        )
    }

    @Test
    fun anchorSpacingScalesWithDuration() {
        assertEquals(listOf(0L), TranscriptFormat.anchorSeconds(0))
        assertEquals(
            listOf(0L, 15L, 30L, 45L),
            TranscriptFormat.anchorSeconds(60_000),
        )
        val longAnchors = TranscriptFormat.anchorSeconds(3_600_000)
        assertTrue(longAnchors.size <= 40)
        assertEquals(120L, longAnchors[1] - longAnchors[0])
    }

    @Test
    fun planActionKindsCoverAllEntityKinds() {
        // 档案/设置与课程走同一套三方逻辑（kind 只影响应用方式）。
        val local = manifest(
            entry("p1", 200, "h-new", SyncEntityKind.PROFILE),
            entry("settings", 200, "s-new", SyncEntityKind.SETTINGS),
        )
        val base = manifest(
            entry("p1", 100, "h-old", SyncEntityKind.PROFILE),
            entry("settings", 100, "s-old", SyncEntityKind.SETTINGS),
        )
        val plan = SyncPlanner.plan(local, base, base)
        assertEquals(2, plan.uploads.size)
        assertTrue(plan.actions.all { it is SyncAction.Upload })
    }
}
