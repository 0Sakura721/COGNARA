package com.cognara.app.sync

import com.cognara.app.data.CourseRepository
import com.cognara.app.data.DEFAULT_PROFILE_ID
import com.cognara.app.data.KnowledgeDoc
import com.cognara.app.data.LearnerProfile
import com.cognara.app.data.ProfileLogic
import com.cognara.app.data.SettingsStore
import com.cognara.app.data.newId
import kotlinx.coroutines.flow.first

/** 一次同步的结果计数，message 可直接展示。 */
data class SyncReport(
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val conflicts: Int = 0,
    val deletedRemote: Int = 0,
    val deletedLocal: Int = 0,
    val unchanged: Int = 0,
    val message: String = "",
)

/**
 * WebDAV 同步引擎：本地快照 -> 拉远程清单 -> 三方比对（[SyncPlanner]）
 * -> 只传变化项 -> 最后写远程清单。
 *
 * 失败安全：远程清单最后才 PUT，中途失败时远程清单仍是旧版，
 * 下次同步重新规划即可；已下载应用的实体哈希与远程一致会被判为
 * 未变化，已上传的实体文件重复上传是幂等的。不静默丢数据：
 * 冲突落败版本一律保留为冲突副本并随本次同步上传。
 *
 * 同步范围：课程、档案、知识库文档、设置（白名单字段）。
 * 不含 API Key、同步密码、作答记录与知识库的音视频原文件
 * （文档正文与来源标签会同步，原文件仍只在本机）。
 */
class SyncEngine(
    private val repository: CourseRepository,
    private val settingsStore: SettingsStore,
    private val client: WebDavClient = WebDavClient(),
) {
    fun cancel() = client.cancelAll()

    suspend fun testConnection(config: SyncConfig, password: String): String =
        client.testConnection(config, password)

    suspend fun sync(
        config: SyncConfig,
        password: String,
        onProgress: (String) -> Unit = {},
    ): SyncReport {
        WebDavPaths.validateServerUrl(config.serverUrl)?.let {
            throw WebDavException(it)
        }
        WebDavPaths.validateRemoteDir(config.remoteDir)?.let {
            throw WebDavException(it)
        }
        if (config.username.isBlank()) throw WebDavException("还没有填 WebDAV 账号")
        if (password.isBlank()) throw WebDavException("还没有填 WebDAV 密码")

        onProgress("正在连接 WebDAV…")
        client.ensureCollections(config, password)

        val localEntities = localSnapshot()
        val localManifest = SyncManifest(
            localEntities.values.map { it.entry },
            System.currentTimeMillis(),
        )
        onProgress("正在读取远程清单…")
        val remoteText = client.getText(
            config, password,
            WebDavPaths.manifestUrl(config.serverUrl, config.remoteDir),
            "同步清单",
        )
        val remoteManifest = when {
            remoteText == null -> SyncManifest.EMPTY
            else -> SyncCodec.decodeManifest(remoteText)
                ?: throw WebDavException(
                    "远程目录里的 manifest.json 不是 COGNARA 同步清单或已损坏，" +
                        "没有继续同步以免覆盖。检查远程目录名是否填错",
                )
        }
        val baseManifest = SyncCodec.decodeManifest(
            settingsStore.lastSyncManifestJson(),
        ) ?: SyncManifest.EMPTY

        val plan = SyncPlanner.plan(localManifest, remoteManifest, baseManifest)
        val finalEntries = mutableMapOf<String, SyncManifestEntry>()
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        var deletedRemote = 0
        var deletedLocal = 0
        val totalWork = plan.actions.count { it !is SyncAction.Unchanged }
        var doneWork = 0
        fun progress(what: String) {
            doneWork++
            onProgress("同步中 $doneWork/$totalWork：$what")
        }

        // Profiles first so downloaded courses/docs land in existing
        // profiles; settings last so a settings conflict copy can be
        // filed under a profile that already exists.
        val ordered = plan.actions.sortedBy { action ->
            when (action.entry.kind) {
                SyncEntityKind.PROFILE -> 0
                SyncEntityKind.COURSE -> 1
                SyncEntityKind.DOC -> 2
                SyncEntityKind.SETTINGS -> 3
            }
        }

        for (action in ordered) {
            when (action) {
                is SyncAction.Unchanged -> finalEntries[action.entry.key] = action.entry
                is SyncAction.Upload -> {
                    val local = localEntities[action.entry.key]
                        ?: throw WebDavException("本地实体已变化，请重新同步")
                    client.putText(
                        config, password,
                        WebDavPaths.entityUrl(config.serverUrl, config.remoteDir, action.entry),
                        local.payload,
                        "${action.entry.kind.label}「${action.entry.id.take(8)}」",
                    )
                    uploaded++
                    finalEntries[action.entry.key] = action.entry
                    progress("上传${action.entry.kind.label}")
                }
                is SyncAction.Download -> {
                    val decoded = downloadEntity(config, password, action.entry)
                    preserveConcurrentLocalEdit(action.entry, localEntities)
                    applyDecoded(decoded)
                    downloaded++
                    finalEntries[action.entry.key] = action.entry
                    progress("下载${action.entry.kind.label}")
                }
                is SyncAction.Conflict -> {
                    conflicts++
                    // Loser first: fetch/build the conflict copy before
                    // the winner overwrites anything.
                    val copy = buildConflictCopy(
                        config, password, action, localEntities,
                    )
                    if (action.winnerIsLocal) {
                        val local = localEntities[action.winner.key]
                            ?: throw WebDavException("本地实体已变化，请重新同步")
                        client.putText(
                            config, password,
                            WebDavPaths.entityUrl(
                                config.serverUrl, config.remoteDir, action.winner,
                            ),
                            local.payload,
                            "${action.winner.kind.label}（冲突胜者）",
                        )
                        uploaded++
                    } else {
                        val decoded = downloadEntity(config, password, action.winner)
                        applyDecoded(decoded)
                        downloaded++
                    }
                    finalEntries[action.winner.key] = action.winner
                    if (copy != null) {
                        client.putText(
                            config, password,
                            WebDavPaths.entityUrl(
                                config.serverUrl, config.remoteDir, copy.entry,
                            ),
                            copy.payload,
                            "冲突副本",
                        )
                        uploaded++
                        finalEntries[copy.entry.key] = copy.entry
                    }
                    progress("处理${action.winner.kind.label}冲突（已保留冲突副本）")
                }
                is SyncAction.DeleteRemote -> {
                    client.delete(
                        config, password,
                        WebDavPaths.entityUrl(config.serverUrl, config.remoteDir, action.entry),
                        action.entry.kind.label,
                    )
                    deletedRemote++
                    finalEntries[action.entry.key] = action.entry.copy(
                        updatedAt = System.currentTimeMillis(),
                        deleted = true,
                    )
                    progress("传播删除${action.entry.kind.label}")
                }
                is SyncAction.DeleteLocal -> {
                    val applied = applyLocalDelete(action.entry)
                    if (applied) {
                        deletedLocal++
                        finalEntries[action.entry.key] = action.entry.copy(
                            updatedAt = System.currentTimeMillis(),
                            deleted = true,
                        )
                    } else {
                        // Refused (e.g. last profile): keep and re-upload.
                        val local = localEntities[action.entry.key]
                        if (local != null) {
                            client.putText(
                                config, password,
                                WebDavPaths.entityUrl(
                                    config.serverUrl, config.remoteDir, action.entry,
                                ),
                                local.payload,
                                action.entry.kind.label,
                            )
                            uploaded++
                            finalEntries[action.entry.key] = action.entry
                        }
                    }
                    progress("删除本地${action.entry.kind.label}")
                }
            }
        }

        // Keep remote tombstones we did not touch so deletions keep
        // propagating to devices that have not synced yet.
        remoteManifest.entries.filter { it.deleted }.forEach { tombstone ->
            finalEntries.putIfAbsent(tombstone.key, tombstone)
        }

        onProgress("正在写入远程清单…")
        val finalManifest = SyncManifest(
            finalEntries.values.sortedBy { it.key },
            System.currentTimeMillis(),
        )
        client.putText(
            config, password,
            WebDavPaths.manifestUrl(config.serverUrl, config.remoteDir),
            SyncCodec.encodeManifest(finalManifest),
            "同步清单",
        )
        settingsStore.setLastSyncManifestJson(SyncCodec.encodeManifest(finalManifest))
        fixActiveProfileAfterSync()

        val message = buildString {
            append("同步完成：上传 $uploaded、下载 $downloaded")
            if (conflicts > 0) append("、冲突 $conflicts（落败版本已保留为冲突副本）")
            if (deletedRemote + deletedLocal > 0) {
                append("、删除传播 ${deletedRemote + deletedLocal}")
            }
            append("、未变化 ${plan.unchangedCount} 项")
        }
        return SyncReport(
            uploaded = uploaded,
            downloaded = downloaded,
            conflicts = conflicts,
            deletedRemote = deletedRemote,
            deletedLocal = deletedLocal,
            unchanged = plan.unchangedCount,
            message = message,
        )
    }

    /* ---------------- local snapshot ---------------- */

    private suspend fun localSnapshot(): Map<String, SyncCodec.LocalEntity> {
        val entities = mutableListOf<SyncCodec.LocalEntity>()
        repository.profiles.first().forEach { entities.add(SyncCodec.profileEntity(it)) }
        repository.courses.first().forEach { entities.add(SyncCodec.courseEntity(it)) }
        repository.docs.first().forEach { entities.add(SyncCodec.docEntity(it)) }
        entities.add(
            SyncCodec.settingsEntity(
                settingsStore.settings.first(),
                settingsStore.settingsUpdatedAt(),
            ),
        )
        return entities.associateBy { it.entry.key }
    }

    /* ---------------- download / apply ---------------- */

    private suspend fun downloadEntity(
        config: SyncConfig,
        password: String,
        entry: SyncManifestEntry,
    ): SyncCodec.DecodedEntity {
        val payload = client.getText(
            config, password,
            WebDavPaths.entityUrl(config.serverUrl, config.remoteDir, entry),
            entry.kind.label,
        ) ?: throw WebDavException(
            "远程清单里有${entry.kind.label}「${entry.id.take(8)}」但实体文件不存在（404），" +
                "远程数据不完整，没有应用这一项",
        )
        return SyncCodec.decodeEntity(payload, entry)
            ?: throw WebDavException(
                "远程${entry.kind.label}「${entry.id.take(8)}」内容损坏或与清单哈希不一致，" +
                    "没有应用这一项",
            )
    }

    private suspend fun applyDecoded(decoded: SyncCodec.DecodedEntity) {
        when (decoded) {
            is SyncCodec.DecodedEntity.CourseEntity ->
                repository.saveCoursePreserving(decoded.course)
            is SyncCodec.DecodedEntity.DocEntity ->
                repository.saveDocPreserving(decoded.doc)
            is SyncCodec.DecodedEntity.ProfileEntity ->
                repository.saveProfilePreserving(decoded.profile)
            is SyncCodec.DecodedEntity.SettingsEntity ->
                settingsStore.applySyncedSettings(
                    decoded.settings,
                    decoded.entry.updatedAt,
                )
        }
    }

    /**
     * The user may edit an entity while sync runs. Before a download
     * overwrites it, compare the current local hash with the snapshot:
     * changed meanwhile -> keep the current version as a conflict copy
     * (uploaded next sync) instead of silently overwriting it.
     */
    private suspend fun preserveConcurrentLocalEdit(
        entry: SyncManifestEntry,
        snapshot: Map<String, SyncCodec.LocalEntity>,
    ) {
        val snapshotHash = snapshot[entry.key]?.entry?.hash
        val current = currentLocalEntity(entry) ?: return
        if (current.entry.hash == snapshotHash) return
        if (current.entry.hash == entry.hash) return
        saveConflictCopyOf(current)
    }

    private suspend fun currentLocalEntity(
        entry: SyncManifestEntry,
    ): SyncCodec.LocalEntity? = when (entry.kind) {
        SyncEntityKind.COURSE -> repository.courses.first()
            .firstOrNull { it.id == entry.id }?.let { SyncCodec.courseEntity(it) }
        SyncEntityKind.DOC -> repository.docs.first()
            .firstOrNull { it.id == entry.id }?.let { SyncCodec.docEntity(it) }
        SyncEntityKind.PROFILE -> repository.profiles.first()
            .firstOrNull { it.id == entry.id }?.let { SyncCodec.profileEntity(it) }
        SyncEntityKind.SETTINGS -> SyncCodec.settingsEntity(
            settingsStore.settings.first(),
            settingsStore.settingsUpdatedAt(),
        )
    }

    /* ---------------- conflict copies ---------------- */

    /**
     * Build + locally save the conflict copy for the losing version,
     * returning its uploadable entity. Settings have no copy entity:
     * the losing settings JSON is filed as a knowledge doc instead
     * (uploaded as that doc on the next sync; returned null here).
     */
    private suspend fun buildConflictCopy(
        config: SyncConfig,
        password: String,
        action: SyncAction.Conflict,
        localEntities: Map<String, SyncCodec.LocalEntity>,
    ): SyncCodec.LocalEntity? {
        val loserLocal = if (!action.winnerIsLocal) {
            localEntities[action.loser.key]
        } else {
            null
        }
        if (loserLocal != null) return saveConflictCopyOf(loserLocal)
        // Loser is remote: download it, then copy it locally.
        val decoded = downloadEntity(config, password, action.loser)
        return saveConflictCopyOf(decoded)
    }

    private suspend fun saveConflictCopyOf(
        local: SyncCodec.LocalEntity,
    ): SyncCodec.LocalEntity? {
        val decoded = SyncCodec.decodeEntity(local.payload, local.entry) ?: return null
        return saveConflictCopyOf(decoded)
    }

    private suspend fun saveConflictCopyOf(
        decoded: SyncCodec.DecodedEntity,
    ): SyncCodec.LocalEntity? {
        val now = System.currentTimeMillis()
        return when (decoded) {
            is SyncCodec.DecodedEntity.CourseEntity -> {
                val copy = decoded.course.copy(
                    id = newId(),
                    title = ConflictCopyNaming.title(decoded.course.title, now),
                    updatedAt = now,
                )
                repository.saveCoursePreserving(copy)
                SyncCodec.courseEntity(copy)
            }
            is SyncCodec.DecodedEntity.DocEntity -> {
                val copy = decoded.doc.copy(
                    id = newId(),
                    title = ConflictCopyNaming.title(decoded.doc.title, now),
                    updatedAt = now,
                    createdAt = now,
                )
                repository.saveDocPreserving(copy)
                SyncCodec.docEntity(copy)
            }
            is SyncCodec.DecodedEntity.ProfileEntity -> {
                // Only the profile identity is copied; its courses/docs
                // stay under the winning profile id (they sync as their
                // own entities). The copy preserves the losing name.
                val copy = LearnerProfile(
                    id = newId(),
                    name = ConflictCopyNaming.title(decoded.profile.name, now),
                    colorSeed = decoded.profile.colorSeed,
                    createdAt = now,
                    updatedAt = now,
                )
                repository.saveProfilePreserving(copy)
                SyncCodec.profileEntity(copy)
            }
            is SyncCodec.DecodedEntity.SettingsEntity -> {
                val activeId = ProfileLogic.normalizeId(
                    settingsStore.settings.first().activeProfileId,
                )
                val doc = KnowledgeDoc(
                    title = ConflictCopyNaming.title("设置", now),
                    folder = "同步冲突",
                    content = "同步时两台设备的设置都改过，较新的设置已生效；" +
                        "下面是落败版本的设置 JSON，留作参考（不含 API Key 与同步密码）：\n\n" +
                        SyncCodec.encodeSettingsData(decoded.settings).toString(2),
                    source = "WebDAV 同步冲突副本",
                    createdAt = now,
                    updatedAt = now,
                    profileId = activeId.ifBlank { DEFAULT_PROFILE_ID },
                )
                repository.saveDocPreserving(doc)
                // Uploaded as a normal doc on the next sync.
                null
            }
        }
    }

    /* ---------------- deletions ---------------- */

    /** Returns false when the deletion is refused (last profile/settings). */
    private suspend fun applyLocalDelete(entry: SyncManifestEntry): Boolean =
        when (entry.kind) {
            SyncEntityKind.COURSE -> {
                repository.delete(entry.id)
                true
            }
            SyncEntityKind.DOC -> {
                repository.deleteDoc(entry.id)
                true
            }
            SyncEntityKind.PROFILE -> {
                val profiles = repository.profiles.first()
                if (profiles.size <= 1) {
                    false
                } else {
                    repository.deleteProfileRowOnly(entry.id)
                    true
                }
            }
            SyncEntityKind.SETTINGS -> false
        }

    /** If sync deleted the active profile, switch to a surviving one. */
    private suspend fun fixActiveProfileAfterSync() {
        val profiles = repository.profiles.first()
        if (profiles.isEmpty()) {
            repository.ensureDefaultProfile()
            return
        }
        val activeId = ProfileLogic.normalizeId(
            settingsStore.settings.first().activeProfileId,
        )
        if (profiles.none { it.id == activeId }) {
            val fallback = profiles.minByOrNull { it.createdAt }?.id
                ?: DEFAULT_PROFILE_ID
            settingsStore.update { it.copy(activeProfileId = fallback) }
        }
    }
}
