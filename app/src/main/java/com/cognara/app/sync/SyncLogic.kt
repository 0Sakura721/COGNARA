package com.cognara.app.sync

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * WebDAV 同步的纯逻辑：清单比对（三方：本地 / 远程 / 上次同步）、冲突判定、
 * 增量选择、远程路径拼接与配置校验。全部不依赖 Android 框架，可在纯 JVM
 * 单元测试里跑（见 CognaraV7SyncTest）。
 *
 * 远程布局（增量传输的前提）：
 * ```
 * <远程目录>/manifest.json            清单：每实体 id + updatedAt + 内容哈希
 * <远程目录>/entities/<kind>-<id>.json  每实体一个 JSON，只传变化项
 * ```
 * 删除用清单里的墓碑条目（deleted=true）传播，不静默复活也不静默丢弃：
 * 一侧删除、另一侧同时改过时按冲突处理，改过的一侧保留并重新上传。
 */

enum class SyncEntityKind(val label: String, val filePrefix: String) {
    COURSE("课程", "course"),
    DOC("知识库文档", "doc"),
    PROFILE("档案", "profile"),
    SETTINGS("设置", "settings"),
    ;

    companion object {
        fun fromName(name: String): SyncEntityKind? =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    }
}

/** 设置实体的固定 id（全局只有一份设置参与同步）。 */
const val SYNC_SETTINGS_ID: String = "settings"

/**
 * 清单条目。hash 是实体 JSON 载荷的 SHA-256（见 [SyncHash]），
 * deleted=true 为墓碑：实体已被删除，条目保留以便向其它设备传播删除。
 */
data class SyncManifestEntry(
    val kind: SyncEntityKind,
    val id: String,
    val updatedAt: Long,
    val hash: String,
    val deleted: Boolean = false,
) {
    val key: String get() = "${kind.name}:$id"

    /** 远程实体文件名，如 course-<uuid>.json。 */
    val remoteFileName: String get() = "${kind.filePrefix}-$id.json"
}

data class SyncManifest(
    val entries: List<SyncManifestEntry> = emptyList(),
    /** 清单生成时间（写入方时钟）。 */
    val generatedAt: Long = 0L,
    /**
     * 清单格式版本。v2 起实体载荷哈希不再包含 updatedAt、设置载荷
     * 不再包含 baseUrl/providerId；v1 清单仍可读，迁移见
     * [SyncManifestMigration]。本地新建清单默认 v2。
     */
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
) {
    fun byKey(): Map<String, SyncManifestEntry> = entries.associateBy { it.key }

    companion object {
        const val CURRENT_FORMAT_VERSION: Int = 2
        val EMPTY: SyncManifest = SyncManifest()
    }
}

/** SHA-256 内容哈希（十六进制小写），清单比对与冲突判定的依据。 */
object SyncHash {
    fun of(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/**
 * 清单实体 id 字符集校验：id 会拼进远程文件名，远程清单是不可信输入。
 * 只允许 [A-Za-z0-9._-]{1,128} 且不含 ..（防路径穿越），单独的 "."
 * 也不允许。本机生成的 UUID / default / settings / conflict-* 均合规。
 */
object SyncIdValidation {
    private val pattern = Regex("^[A-Za-z0-9._-]{1,128}$")

    fun isValid(id: String): Boolean =
        id != "." && !id.contains("..") && pattern.matches(id)
}

/**
 * v1 -> v2 清单哈希迁移。v2 载荷去掉了 updatedAt（课程/文档）与
 * baseUrl/providerId（设置），同一内容的新旧哈希必然不同：若直接拿
 * v1 远程 + v1 base 三方比对，每一项都会被误判为双侧修改而冲突。
 *
 * 处理：远程仍是 v1 时，对「远程自上次同步后未再变」的条目
 * （remote.updatedAt <= base.updatedAt）把 base 换成远程条目本身，
 * 规划器便只看到本地哈希变化 -> 全量重传一轮（可接受，实体文件
 * 幂等覆盖）。远程比 base 新的条目（别的设备在旧版上改过、还没
 * 下载到本机）不做此替换，仍按冲突处理、新者胜且保留副本，不丢
 * 数据。远程已是 v2 时 base 即使是 v1 也不用改：内容相同的实体
 * 新哈希相等判未变化，内容不同的按冲突保留副本，安全收敛。
 */
object SyncManifestMigration {
    fun effectiveBase(remote: SyncManifest, base: SyncManifest): SyncManifest {
        if (remote.formatVersion >= SyncManifest.CURRENT_FORMAT_VERSION) return base
        val baseByKey = base.byKey()
        val entries = base.entries.toMutableList()
        val indexByKey = entries.withIndex().associate { it.value.key to it.index }
        remote.entries.forEach { remoteEntry ->
            val baseEntry = baseByKey[remoteEntry.key] ?: return@forEach
            if (remoteEntry.updatedAt <= baseEntry.updatedAt) {
                indexByKey[remoteEntry.key]?.let { entries[it] = remoteEntry }
            }
        }
        return base.copy(entries = entries)
    }
}

/** 一次同步计划里的一条动作。 */
sealed interface SyncAction {
    val entry: SyncManifestEntry

    /** 本地较新（或远程没有）：把本地实体上传。 */
    data class Upload(override val entry: SyncManifestEntry) : SyncAction

    /** 远程较新（或本地没有）：下载远程实体并应用到本地。 */
    data class Download(override val entry: SyncManifestEntry) : SyncAction

    /**
     * 两侧都改过且内容不同：时间戳新者胜（[winner]），落败版本
     * （[loser]）保留为冲突副本，绝不静默丢弃。winnerIsLocal 决定
     * 胜者实体最终上传还是下载应用。
     */
    data class Conflict(
        val winner: SyncManifestEntry,
        val loser: SyncManifestEntry,
        val winnerIsLocal: Boolean,
    ) : SyncAction {
        override val entry: SyncManifestEntry get() = winner
    }

    /** 本地已删除且远程未改：删除远程实体并写入墓碑。 */
    data class DeleteRemote(override val entry: SyncManifestEntry) : SyncAction

    /** 远程已删除（墓碑）且本地未改：删除本地实体。 */
    data class DeleteLocal(override val entry: SyncManifestEntry) : SyncAction

    /** 两侧一致：什么都不传（增量的关键）。 */
    data class Unchanged(override val entry: SyncManifestEntry) : SyncAction
}

data class SyncPlan(val actions: List<SyncAction>) {
    val uploads: List<SyncManifestEntry>
        get() = actions.filterIsInstance<SyncAction.Upload>().map { it.entry }
    val downloads: List<SyncManifestEntry>
        get() = actions.filterIsInstance<SyncAction.Download>().map { it.entry }
    val conflicts: List<SyncAction.Conflict>
        get() = actions.filterIsInstance<SyncAction.Conflict>()
    val deleteRemotes: List<SyncManifestEntry>
        get() = actions.filterIsInstance<SyncAction.DeleteRemote>().map { it.entry }
    val deleteLocals: List<SyncManifestEntry>
        get() = actions.filterIsInstance<SyncAction.DeleteLocal>().map { it.entry }
    val unchangedCount: Int
        get() = actions.count { it is SyncAction.Unchanged }

    /** 是否有任何需要传输/应用的动作（全一致时同步可直接报“已是最新”）。 */
    val hasWork: Boolean get() = actions.any { it !is SyncAction.Unchanged }
}

/**
 * 三方清单比对。
 *
 * [base] 是上次成功同步后保存的清单，用来区分“只有一侧改过”（直接
 * 上传/下载）与“两侧都改过”（冲突）。首次同步 base 为空：两侧同 id
 * 内容不同一律按冲突处理，新者胜、旧者留冲突副本。
 *
 * 删除传播：base 里有、本地没有且远程未改 -> DeleteRemote；
 * 远程是墓碑、本地未改 -> DeleteLocal；删除与修改相撞 -> 修改胜出
 * （实体保留），不生成冲突副本（删除本身没有内容可保留）。
 */
object SyncPlanner {

    fun plan(
        local: SyncManifest,
        remote: SyncManifest,
        base: SyncManifest,
    ): SyncPlan {
        val localByKey = local.byKey()
        val remoteByKey = remote.byKey()
        val baseByKey = base.byKey()
        val keys = (localByKey.keys + remoteByKey.keys + baseByKey.keys).sorted()
        val actions = mutableListOf<SyncAction>()
        for (key in keys) {
            val l = localByKey[key]
            val r = remoteByKey[key]
            val b = baseByKey[key]
            actions.add(decide(l, r, b) ?: continue)
        }
        return SyncPlan(actions)
    }

    private fun decide(
        local: SyncManifestEntry?,
        remote: SyncManifestEntry?,
        base: SyncManifestEntry?,
    ): SyncAction? {
        // 本地实体（非墓碑；本地清单不产生墓碑，删除靠 base 推断）。
        val localAlive = local?.takeUnless { it.deleted }
        val remoteAlive = remote?.takeUnless { it.deleted }
        val baseAlive = base?.takeUnless { it.deleted }

        if (localAlive != null && remoteAlive != null) {
            if (localAlive.hash == remoteAlive.hash) {
                return SyncAction.Unchanged(localAlive)
            }
            // updatedAt == 0 means "never edited" (fresh settings):
            // it follows the other side instead of conflicting.
            if (localAlive.updatedAt == 0L && remoteAlive.updatedAt > 0L) {
                return SyncAction.Download(remoteAlive)
            }
            if (remoteAlive.updatedAt == 0L && localAlive.updatedAt > 0L) {
                return SyncAction.Upload(localAlive)
            }
            val localChanged = baseAlive == null || baseAlive.hash != localAlive.hash
            val remoteChanged = baseAlive == null || baseAlive.hash != remoteAlive.hash
            return when {
                localChanged && !remoteChanged -> SyncAction.Upload(localAlive)
                remoteChanged && !localChanged -> SyncAction.Download(remoteAlive)
                else -> conflict(localAlive, remoteAlive)
            }
        }
        if (localAlive != null && remoteAlive == null) {
            // 远程没有：要么远程从没见过（上传），要么远程已删除（墓碑）。
            if (remote?.deleted == true && baseAlive != null &&
                baseAlive.hash == localAlive.hash
            ) {
                // 远程删了、本地没改：跟随删除。
                return SyncAction.DeleteLocal(localAlive)
            }
            // 远程删除与本地修改相撞，或远程从未有过：本地保留并上传。
            return SyncAction.Upload(localAlive)
        }
        if (localAlive == null && remoteAlive != null) {
            if (baseAlive != null && baseAlive.hash == remoteAlive.hash) {
                // 本地删了、远程没改：把删除传播到远程。
                return SyncAction.DeleteRemote(remoteAlive)
            }
            // 本地删除与远程修改相撞，或本地从未有过：下载远程版本。
            return SyncAction.Download(remoteAlive)
        }
        // 两侧都没有活实体：墓碑/空条目无需动作。
        return null
    }

    /**
     * 冲突判定：updatedAt 新者胜；时间戳相同按哈希字典序定胜负，
     * 保证两台设备独立计算得到同一结果、最终收敛。
     */
    fun conflict(local: SyncManifestEntry, remote: SyncManifestEntry): SyncAction.Conflict {
        val localWins = when {
            local.updatedAt != remote.updatedAt -> local.updatedAt > remote.updatedAt
            else -> local.hash > remote.hash
        }
        return if (localWins) {
            SyncAction.Conflict(winner = local, loser = remote, winnerIsLocal = true)
        } else {
            SyncAction.Conflict(winner = remote, loser = local, winnerIsLocal = false)
        }
    }
}

/** 冲突副本命名：原标题 +「冲突副本 时间」，一眼能认出、不会与原实体混淆。 */
object ConflictCopyNaming {
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)

    fun title(originalTitle: String, atMillis: Long): String {
        val base = originalTitle.trim().ifBlank { "未命名" }
        // 已是冲突副本的不要叠加后缀，避免反复冲突时标题无限变长。
        val stripped = base.replace(Regex("""（冲突副本 [^）]*）$"""), "").trim()
        return "$stripped（冲突副本 ${format.format(Date(atMillis))}）"
    }

    fun isConflictCopy(title: String): Boolean =
        Regex("""（冲突副本 [^）]*）$""").containsMatchIn(title.trim())

    /**
     * 冲突副本 id 确定性派生（原 id + 落败版本哈希）：同一冲突在
     * 同步失败重试 / 412 重规划时重复处理只会覆盖同一副本，不会
     * 每重试一次多一份。结果满足 [SyncIdValidation] 字符集。
     */
    fun derivedId(originalId: String, loserHash: String): String =
        "conflict-" + SyncHash.of("$originalId:$loserHash").take(40)
}

/* ---------------- WebDAV 配置与路径 ---------------- */

/**
 * 用户填的 WebDAV 配置。密码不在这里：单独用 Keystore 加密存储，
 * 也永不进入同步内容。
 */
data class SyncConfig(
    val serverUrl: String = "",
    val username: String = "",
    val remoteDir: String = DEFAULT_REMOTE_DIR,
    val autoSync: Boolean = true,
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank()

    companion object {
        const val DEFAULT_REMOTE_DIR: String = "COGNARA"
    }
}

object WebDavPaths {

    /**
     * 校验服务器地址，返回中文错误或 null。只接受 http/https，
     * 不接受内嵌账号密码与查询串（账号密码有单独输入框）。
     */
    fun validateServerUrl(raw: String): String? {
        val url = raw.trim()
        if (url.isEmpty()) return "请填写 WebDAV 服务器地址，例如 https://dav.example.com/dav"
        if (url.any { it.isWhitespace() }) return "服务器地址里不能有空格"
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return "服务器地址要以 http:// 或 https:// 开头"
        }
        if (url.contains('?') || url.contains('#')) {
            return "服务器地址不要带 ?参数 或 #锚点，只填到路径为止"
        }
        val uri = runCatching { java.net.URI(url) }.getOrNull()
            ?: return "服务器地址格式不对，检查一下有没有多余符号"
        if (uri.userInfo != null) {
            return "服务器地址不要带用户名密码，账号密码填在下方输入框"
        }
        val host = uri.host
        if (host.isNullOrBlank()) {
            return "服务器地址缺少域名，例如 https://dav.example.com/dav"
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return "服务器地址的端口号不对"
        }
        // 明文 http 会把账号密码与全部同步内容裸奔在网络上，只放行
        // 本机回环地址（本机自建 WebDAV 调试）；不做全局 cleartext。
        if (uri.scheme.equals("http", ignoreCase = true) && !isLoopbackHost(host)) {
            return "http 是明文连接，WebDAV 账号密码和同步内容会被窃听，已拦截。" +
                "请改用 https 地址（只有本机 127.0.0.1 / localhost 可用 http）"
        }
        return null
    }

    /** 回环地址判定：localhost、127.0.0.0/8、::1。 */
    fun isLoopbackHost(host: String): Boolean {
        val normalized = host.trim().trim('[', ']').lowercase()
        if (normalized == "localhost" || normalized.endsWith(".localhost")) return true
        if (normalized == "::1") return true
        val parts = normalized.split('.')
        return parts.size == 4 && parts[0] == "127" &&
            parts.all { part -> part.toIntOrNull()?.let { it in 0..255 } == true }
    }

    /**
     * 清洗远程目录名：去掉首尾斜杠与空段，拒绝 .. 越级，
     * 允许嵌套目录（如 backup/cognara）。空则用默认目录。
     */
    fun sanitizeRemoteDir(raw: String): String {
        val segments = raw.trim().split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." }
        if (segments.any { it == ".." }) return SyncConfig.DEFAULT_REMOTE_DIR
        return segments.joinToString("/").ifBlank { SyncConfig.DEFAULT_REMOTE_DIR }
    }

    fun validateRemoteDir(raw: String): String? {
        val dir = raw.trim()
        if (dir.split('/').any { it.trim() == ".." }) {
            return "远程目录名不能包含 .."
        }
        if (dir.any { it.isISOControl() }) return "远程目录名里有看不见的控制字符，检查一下"
        return null
    }

    /** 服务器地址去尾斜杠。 */
    fun normalizeServer(raw: String): String = raw.trim().trimEnd('/')

    /**
     * 拼远程集合 URL：<server>/<remoteDir>/（带尾斜杠，WebDAV 集合惯例）。
     * 每段路径做百分号编码，中文目录名也能用。
     */
    fun collectionUrl(serverUrl: String, remoteDir: String): String {
        val server = normalizeServer(serverUrl)
        val dir = sanitizeRemoteDir(remoteDir)
        val encoded = dir.split('/').joinToString("/") { encodeSegment(it) }
        return "$server/$encoded/"
    }

    /** 集合下的某个文件 URL，如 manifest.json / entities/course-x.json。 */
    fun fileUrl(serverUrl: String, remoteDir: String, relativePath: String): String {
        val collection = collectionUrl(serverUrl, remoteDir)
        val encoded = relativePath.trim('/').split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { encodeSegment(it) }
        return collection + encoded
    }

    fun manifestUrl(serverUrl: String, remoteDir: String): String =
        fileUrl(serverUrl, remoteDir, "manifest.json")

    fun entityUrl(
        serverUrl: String,
        remoteDir: String,
        entry: SyncManifestEntry,
    ): String = fileUrl(serverUrl, remoteDir, "entities/${entry.remoteFileName}")

    fun entitiesCollectionUrl(serverUrl: String, remoteDir: String): String =
        fileUrl(serverUrl, remoteDir, "entities") + "/"

    /**
     * MKCOL 需要逐级建目录时要请求的 URL 列表（从浅到深），
     * 含远程目录本身与 entities 子目录。
     */
    fun collectionChain(serverUrl: String, remoteDir: String): List<String> {
        val server = normalizeServer(serverUrl)
        val dir = sanitizeRemoteDir(remoteDir)
        val chain = mutableListOf<String>()
        var current = server
        for (segment in dir.split('/')) {
            current += "/" + encodeSegment(segment)
            chain.add("$current/")
        }
        chain.add(entitiesCollectionUrl(serverUrl, remoteDir))
        return chain
    }

    /** RFC 3986 路径段百分号编码（空格编成 %20，不是表单的 +）。 */
    fun encodeSegment(segment: String): String {
        val builder = StringBuilder()
        for (byte in segment.toByteArray(Charsets.UTF_8)) {
            val c = byte.toInt().toChar()
            val unreserved = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' ||
                c == '-' || c == '.' || c == '_' || c == '~'
            if (unreserved) {
                builder.append(c)
            } else {
                builder.append('%')
                builder.append("%02X".format(byte.toInt() and 0xFF))
            }
        }
        return builder.toString()
    }
}

/** WebDAV HTTP 状态码 -> 诚实、可操作的中文说明。 */
object WebDavErrors {
    fun describe(code: Int, detail: String = ""): String {
        val hint = when {
            code == 401 -> "账号或密码不对（401），检查 WebDAV 账号和密码（有些网盘要用应用专用密码）"
            code == 403 -> "服务器拒绝访问（403），检查账号是否有该目录的读写权限"
            code == 404 -> "远程目录或文件不存在（404），检查服务器地址和远程目录名"
            code == 405 -> "服务器不支持这个 WebDAV 操作（405），确认地址是 WebDAV 地址而不是普通网页"
            code == 409 -> "远程目录的父目录不存在（409），换一个已存在的上级目录或先在网盘里建好"
            code == 507 -> "网盘空间不足（507），清理空间后再同步"
            code in 500..599 -> "WebDAV 服务器出错了（$code），稍后再试"
            else -> "WebDAV 服务器返回 $code"
        }
        val trimmed = redactCredentials(detail).trim().take(160)
        return if (trimmed.isEmpty()) hint else "$hint：$trimmed"
    }

    /**
     * 错误 detail 可能回显请求头，展示前抹掉 Bearer/Basic 凭据，
     * 避免同步密码的 Base64 被抄进界面、日志或截图。
     */
    fun redactCredentials(detail: String): String = detail
        .replace(Regex("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]+"), "$1 ***")
        .replace(
            Regex("(?i)(authorization\\s*[:=]\\s*)\\S+"),
            "$1***",
        )

    /** PROPFIND 成功是 207 Multi-Status；200/201/204 也是成功。 */
    fun isSuccess(code: Int): Boolean = code in 200..299
}

/** 同步状态与日志（持久化在 DataStore，见 SettingsStore）。 */
data class SyncStatus(
    val lastSyncAt: Long = 0L,
    val lastResult: String = "",
    val lastSuccess: Boolean = false,
)

data class SyncLogEntry(
    val at: Long,
    val success: Boolean,
    val message: String,
)

object SyncLogLogic {
    const val MAX_ENTRIES: Int = 30

    /** 追加一条并只保留最近 [MAX_ENTRIES] 条（新的在前）。 */
    fun append(
        existing: List<SyncLogEntry>,
        entry: SyncLogEntry,
        max: Int = MAX_ENTRIES,
    ): List<SyncLogEntry> = (listOf(entry) + existing).take(max.coerceAtLeast(1))
}

/** 打开 App 自动同步的节流判定。 */
object SyncThrottle {
    /** 自动同步最小间隔：6 小时内打开 App 不重复自动同步。 */
    const val AUTO_SYNC_MIN_INTERVAL_MS: Long = 6L * 60 * 60 * 1000

    fun shouldAutoSync(
        config: SyncConfig,
        hasPassword: Boolean,
        lastSyncAt: Long,
        now: Long,
        minIntervalMs: Long = AUTO_SYNC_MIN_INTERVAL_MS,
    ): Boolean {
        if (!config.isConfigured || !config.autoSync || !hasPassword) return false
        if (lastSyncAt <= 0L) return true
        // 时钟回拨时宁可同步一次，也不要永远不自动同步。
        if (now < lastSyncAt) return true
        return now - lastSyncAt >= minIntervalMs
    }
}
