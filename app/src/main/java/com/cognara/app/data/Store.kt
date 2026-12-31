package com.cognara.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cognara.app.sync.SyncConfig
import com.cognara.app.sync.SyncStatus
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/* ---------------- Keystore-encrypted API key ---------------- */

object KeystoreCrypto {
    private const val ALIAS = "cognara_api_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    @Volatile
    private var cachedSecretKey: SecretKey? = null

    private fun secretKey(): SecretKey {
        cachedSecretKey?.let { return it }
        return synchronized(this) {
            cachedSecretKey?.let { return@synchronized it }
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing =
                (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            val key = existing ?: run {
                val generator =
                    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                generator.init(
                    KeyGenParameterSpec.Builder(
                        ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build(),
                )
                generator.generateKey()
            }
            cachedSecretKey = key
            key
        }
    }

    fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) +
            ":" + Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    fun decrypt(stored: String): String? = runCatching {
        val parts = stored.split(":", limit = 2)
        require(parts.size == 2)
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }.getOrNull()
}

/* ---------------- Settings (DataStore) ---------------- */

// 损坏时用空设置替换损坏文件自愈（设置可重填），而不是每次启动都抛
// CorruptionException 让整个设置层瘫痪；课程数据在 Room，不受影响。
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cognara_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/** Cumulative model usage; token counts are character-based estimates. */
data class ModelUsage(
    val requests: Long = 0,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
) {
    val totalTokens: Long get() = inputTokens + outputTokens

    operator fun plus(other: ModelUsage): ModelUsage = ModelUsage(
        requests = requests + other.requests,
        inputTokens = inputTokens + other.inputTokens,
        outputTokens = outputTokens + other.outputTokens,
    )
}

class SettingsStore(private val context: Context) {
    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val themePreset = stringPreferencesKey("theme_preset")
        val providerId = stringPreferencesKey("provider_id")
        val baseUrl = stringPreferencesKey("base_url")
        val model = stringPreferencesKey("model")
        val apiKeyEncrypted = stringPreferencesKey("api_key_encrypted")
        val ttsEnabled = booleanPreferencesKey("tts_enabled")
        val ttsRate = floatPreferencesKey("tts_rate")
        val classmatesEnabled = booleanPreferencesKey("classmates_enabled")
        val autoPlay = booleanPreferencesKey("auto_play")
        val spotlightEnabled = booleanPreferencesKey("spotlight_enabled")
        val laserEnabled = booleanPreferencesKey("laser_enabled")
        val teacherName = stringPreferencesKey("teacher_name")
        val outlineModel = stringPreferencesKey("outline_model")
        val sceneModel = stringPreferencesKey("scene_model")
        val discussionModel = stringPreferencesKey("discussion_model")
        val subtitleEnabled = booleanPreferencesKey("subtitle_enabled")
        val playbackSpeed = floatPreferencesKey("playback_speed")
        val ttsPitch = floatPreferencesKey("tts_pitch")
        val immersive = booleanPreferencesKey("immersive")
        val activeProfileId = stringPreferencesKey("active_profile_id")
        val ttsVoicePreset = stringPreferencesKey("tts_voice_preset")
        val usageRequests = longPreferencesKey("usage_requests")
        val usageInputTokens = longPreferencesKey("usage_input_tokens")
        val usageOutputTokens = longPreferencesKey("usage_output_tokens")
        val sampleSeeded = booleanPreferencesKey("sample_seeded")
        val transcribeModel = stringPreferencesKey("transcribe_model")
        val reasoningEffort = stringPreferencesKey("reasoning_effort")
        val reasoningDialect = stringPreferencesKey("reasoning_dialect")
        // WebDAV sync (v0.7.0): config + encrypted password + status/log.
        // The password and the API key never enter the synced payload.
        val settingsUpdatedAt = longPreferencesKey("settings_updated_at")
        val syncServerUrl = stringPreferencesKey("sync_server_url")
        val syncUsername = stringPreferencesKey("sync_username")
        val syncRemoteDir = stringPreferencesKey("sync_remote_dir")
        val syncAutoSync = booleanPreferencesKey("sync_auto_sync")
        val syncPasswordEncrypted = stringPreferencesKey("sync_password_encrypted")
        val syncLastManifest = stringPreferencesKey("sync_last_manifest")
        val syncLastAt = longPreferencesKey("sync_last_at")
        val syncLastResult = stringPreferencesKey("sync_last_result")
        val syncLastSuccess = booleanPreferencesKey("sync_last_success")
        val syncLog = stringPreferencesKey("sync_log")
    }

    private fun prefsToSettings(prefs: Preferences): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = prefs[Keys.themeMode] ?: defaults.themeMode,
            themePresetId = prefs[Keys.themePreset] ?: defaults.themePresetId,
            providerId = prefs[Keys.providerId] ?: defaults.providerId,
            baseUrl = prefs[Keys.baseUrl] ?: defaults.baseUrl,
            model = prefs[Keys.model] ?: defaults.model,
            ttsEnabled = prefs[Keys.ttsEnabled] ?: defaults.ttsEnabled,
            ttsRate = prefs[Keys.ttsRate] ?: defaults.ttsRate,
            classmatesEnabled = prefs[Keys.classmatesEnabled] ?: defaults.classmatesEnabled,
            autoPlay = prefs[Keys.autoPlay] ?: defaults.autoPlay,
            spotlightEnabled = prefs[Keys.spotlightEnabled] ?: defaults.spotlightEnabled,
            laserEnabled = prefs[Keys.laserEnabled] ?: defaults.laserEnabled,
            teacherName = prefs[Keys.teacherName] ?: defaults.teacherName,
            outlineModel = prefs[Keys.outlineModel] ?: defaults.outlineModel,
            sceneModel = prefs[Keys.sceneModel] ?: defaults.sceneModel,
            discussionModel = prefs[Keys.discussionModel] ?: defaults.discussionModel,
            subtitleEnabled = prefs[Keys.subtitleEnabled] ?: defaults.subtitleEnabled,
            playbackSpeed = prefs[Keys.playbackSpeed] ?: defaults.playbackSpeed,
            ttsPitch = prefs[Keys.ttsPitch] ?: defaults.ttsPitch,
            immersive = prefs[Keys.immersive] ?: defaults.immersive,
            activeProfileId = ProfileLogic.normalizeId(prefs[Keys.activeProfileId]),
            ttsVoicePreset = prefs[Keys.ttsVoicePreset] ?: defaults.ttsVoicePreset,
            transcribeModel = prefs[Keys.transcribeModel]?.takeIf { it.isNotBlank() }
                ?: defaults.transcribeModel,
            reasoningEffort = prefs[Keys.reasoningEffort]?.takeIf { it.isNotBlank() }
                ?: defaults.reasoningEffort,
            reasoningDialect = prefs[Keys.reasoningDialect]?.takeIf { it.isNotBlank() }
                ?: defaults.reasoningDialect,
        )
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefsToSettings(it) }

    /**
     * The transform runs inside DataStore's serialized edit, on the latest
     * stored values. Reading first() and editing afterwards (the old shape)
     * let two rapid toggles read the same snapshot and overwrite each other.
     */
    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = prefsToSettings(prefs)
            val next = transform(current)
            writeSettings(prefs, next)
            // WebDAV sync timestamps the settings entity. Switching the
            // active profile is device-local and must not look like a
            // settings edit to other devices.
            // 只改设备本地项（当前档案 / 接口地址）不算同步设置编辑，
            // 否则本机换个地址就会在冲突里压过别台的真设置修改。
            val nextSynced = next.copy(
                activeProfileId = current.activeProfileId,
                providerId = current.providerId,
                baseUrl = current.baseUrl,
            )
            if (nextSynced != current) {
                prefs[Keys.settingsUpdatedAt] = System.currentTimeMillis()
            }
        }
    }

    private fun writeSettings(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        next: AppSettings,
    ) {
        prefs[Keys.themeMode] = next.themeMode
        prefs[Keys.themePreset] = next.themePresetId
        prefs[Keys.providerId] = next.providerId
        prefs[Keys.baseUrl] = next.baseUrl
        prefs[Keys.model] = next.model
        prefs[Keys.ttsEnabled] = next.ttsEnabled
        prefs[Keys.ttsRate] = next.ttsRate
        prefs[Keys.classmatesEnabled] = next.classmatesEnabled
        prefs[Keys.autoPlay] = next.autoPlay
        prefs[Keys.spotlightEnabled] = next.spotlightEnabled
        prefs[Keys.laserEnabled] = next.laserEnabled
        prefs[Keys.teacherName] = next.teacherName
        prefs[Keys.outlineModel] = next.outlineModel
        prefs[Keys.sceneModel] = next.sceneModel
        prefs[Keys.discussionModel] = next.discussionModel
        prefs[Keys.subtitleEnabled] = next.subtitleEnabled
        prefs[Keys.playbackSpeed] = next.playbackSpeed
        prefs[Keys.ttsPitch] = next.ttsPitch
        prefs[Keys.immersive] = next.immersive
        prefs[Keys.activeProfileId] = ProfileLogic.normalizeId(next.activeProfileId)
        prefs[Keys.ttsVoicePreset] = next.ttsVoicePreset
        prefs[Keys.transcribeModel] = next.transcribeModel
        prefs[Keys.reasoningEffort] = next.reasoningEffort
        prefs[Keys.reasoningDialect] = next.reasoningDialect
    }

    /** Settings entity timestamp for WebDAV sync (0 = never edited). */
    suspend fun settingsUpdatedAt(): Long =
        context.dataStore.data.catch { emit(emptyPreferences()) }
            .first()[Keys.settingsUpdatedAt] ?: 0L

    /**
     * Apply settings downloaded by WebDAV sync, keeping the remote
     * timestamp (stamping "now" would make this device win every
     * future conflict) and the device-local values: active profile
     * and providerId/baseUrl (connection config is never synced;
     * a remote payload must not redirect this device's API traffic).
     */
    suspend fun applySyncedSettings(remote: AppSettings, remoteUpdatedAt: Long) {
        context.dataStore.edit { prefs ->
            val current = prefsToSettings(prefs)
            writeSettings(
                prefs,
                remote.copy(
                    activeProfileId = current.activeProfileId,
                    providerId = current.providerId,
                    baseUrl = current.baseUrl,
                ),
            )
            prefs[Keys.settingsUpdatedAt] = remoteUpdatedAt
        }
    }

    /* ---------------- model usage (estimated tokens) ---------------- */

    val usage: Flow<ModelUsage> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            ModelUsage(
                requests = prefs[Keys.usageRequests] ?: 0L,
                inputTokens = prefs[Keys.usageInputTokens] ?: 0L,
                outputTokens = prefs[Keys.usageOutputTokens] ?: 0L,
            )
        }

    /** One attempted request; increments are atomic inside edit. */
    suspend fun recordUsage(inputTokens: Int, outputTokens: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.usageRequests] = (prefs[Keys.usageRequests] ?: 0L) + 1L
            prefs[Keys.usageInputTokens] =
                (prefs[Keys.usageInputTokens] ?: 0L) + inputTokens.coerceAtLeast(0).toLong()
            prefs[Keys.usageOutputTokens] =
                (prefs[Keys.usageOutputTokens] ?: 0L) + outputTokens.coerceAtLeast(0).toLong()
        }
    }

    suspend fun clearUsage() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.usageRequests)
            prefs.remove(Keys.usageInputTokens)
            prefs.remove(Keys.usageOutputTokens)
        }
    }

    /* ---------------- first-launch sample seeding ---------------- */

    suspend fun isSampleSeeded(): Boolean =
        context.dataStore.data.catch { emit(emptyPreferences()) }
            .first()[Keys.sampleSeeded] ?: false

    suspend fun markSampleSeeded() {
        context.dataStore.edit { prefs -> prefs[Keys.sampleSeeded] = true }
    }

    suspend fun apiKey(): String {
        val stored = context.dataStore.data.catch { emit(emptyPreferences()) }
            .first()[Keys.apiKeyEncrypted] ?: return ""
        if (stored.isBlank()) return ""
        return KeystoreCrypto.decrypt(stored) ?: ""
    }

    suspend fun hasApiKey(): Boolean = apiKey().isNotBlank()

    suspend fun setApiKey(plain: String) {
        context.dataStore.edit { prefs ->
            if (plain.isBlank()) prefs.remove(Keys.apiKeyEncrypted)
            else prefs[Keys.apiKeyEncrypted] = KeystoreCrypto.encrypt(plain.trim())
        }
    }

    /* ---------------- WebDAV sync config / status / log ---------------- */

    private fun prefsToSyncConfig(prefs: Preferences): SyncConfig = SyncConfig(
        serverUrl = prefs[Keys.syncServerUrl].orEmpty(),
        username = prefs[Keys.syncUsername].orEmpty(),
        remoteDir = prefs[Keys.syncRemoteDir]?.takeIf { it.isNotBlank() }
            ?: SyncConfig.DEFAULT_REMOTE_DIR,
        autoSync = prefs[Keys.syncAutoSync] ?: true,
    )

    val syncConfig: Flow<SyncConfig> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefsToSyncConfig(it) }

    suspend fun syncConfigOnce(): SyncConfig =
        prefsToSyncConfig(
            context.dataStore.data.catch { emit(emptyPreferences()) }.first(),
        )

    /**
     * Save sync config. [password] null keeps the stored password
     * (the settings UI never prefills it); blank clears it. The
     * password is Keystore AES-GCM encrypted like the API key and
     * never enters the synced payload.
     */
    suspend fun setSyncConfig(config: SyncConfig, password: String?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.syncServerUrl] = config.serverUrl.trim()
            prefs[Keys.syncUsername] = config.username.trim()
            prefs[Keys.syncRemoteDir] = config.remoteDir.trim()
                .ifBlank { SyncConfig.DEFAULT_REMOTE_DIR }
            prefs[Keys.syncAutoSync] = config.autoSync
            when {
                password == null -> Unit
                password.isBlank() -> prefs.remove(Keys.syncPasswordEncrypted)
                else -> prefs[Keys.syncPasswordEncrypted] =
                    KeystoreCrypto.encrypt(password)
            }
        }
    }

    /** Forget the sync account entirely (back to local-only mode). */
    suspend fun clearSyncConfig() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.syncServerUrl)
            prefs.remove(Keys.syncUsername)
            prefs.remove(Keys.syncRemoteDir)
            prefs.remove(Keys.syncPasswordEncrypted)
            prefs.remove(Keys.syncLastManifest)
        }
    }

    suspend fun syncPassword(): String {
        val stored = context.dataStore.data.catch { emit(emptyPreferences()) }
            .first()[Keys.syncPasswordEncrypted] ?: return ""
        if (stored.isBlank()) return ""
        return KeystoreCrypto.decrypt(stored) ?: ""
    }

    suspend fun hasSyncPassword(): Boolean = syncPassword().isNotBlank()

    val syncStatus: Flow<SyncStatus> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            SyncStatus(
                lastSyncAt = prefs[Keys.syncLastAt] ?: 0L,
                lastResult = prefs[Keys.syncLastResult].orEmpty(),
                lastSuccess = prefs[Keys.syncLastSuccess] ?: false,
            )
        }

    suspend fun recordSyncStatus(status: SyncStatus) {
        context.dataStore.edit { prefs ->
            prefs[Keys.syncLastAt] = status.lastSyncAt
            prefs[Keys.syncLastResult] = status.lastResult
            prefs[Keys.syncLastSuccess] = status.lastSuccess
        }
    }

    /** Last successfully synced manifest JSON (the three-way merge base). */
    suspend fun lastSyncManifestJson(): String =
        context.dataStore.data.catch { emit(emptyPreferences()) }
            .first()[Keys.syncLastManifest].orEmpty()

    suspend fun setLastSyncManifestJson(json: String) {
        context.dataStore.edit { prefs -> prefs[Keys.syncLastManifest] = json }
    }

    /** Sync log JSON (encoded by sync/SyncCodec, capped there). */
    val syncLogJson: Flow<String> = context.dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { it[Keys.syncLog].orEmpty() }

    suspend fun setSyncLogJson(json: String) {
        context.dataStore.edit { prefs -> prefs[Keys.syncLog] = json }
    }
}

/* ---------------- Room: courses + attempts ---------------- */

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val json: String,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "'default'")
    val profileId: String = DEFAULT_PROFILE_ID,
)

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorSeed: Int,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0L,
)

@Entity(tableName = "attempts")
data class AttemptEntity(
    @PrimaryKey val id: String,
    val courseId: String,
    val courseTitle: String,
    val sceneTitle: String,
    val correct: Int,
    val total: Int,
    val at: Long,
    @ColumnInfo(defaultValue = "'default'")
    val profileId: String = DEFAULT_PROFILE_ID,
)

@Entity(tableName = "knowledge_docs")
data class KnowledgeDocEntity(
    @PrimaryKey val id: String,
    val title: String,
    val folder: String,
    val content: String,
    val source: String,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "'default'")
    val profileId: String = DEFAULT_PROFILE_ID,
)

@Dao
interface CognaraDao {
    @Query("SELECT * FROM courses ORDER BY updatedAt DESC")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourse(entity: CourseEntity)

    @Query("DELETE FROM courses WHERE id = :id")
    suspend fun deleteCourse(id: String)

    // No global cap: stats/wrong-book need every record. The review list
    // paginates in the UI; attemptsPage is for bounded consumers.
    @Query("SELECT * FROM attempts ORDER BY at DESC")
    fun observeAttempts(): Flow<List<AttemptEntity>>

    @Query(
        "SELECT * FROM attempts WHERE profileId = :profileId " +
            "ORDER BY at DESC LIMIT :limit OFFSET :offset",
    )
    suspend fun attemptsPage(profileId: String, limit: Int, offset: Int): List<AttemptEntity>

    @Query("SELECT COUNT(*) FROM attempts WHERE profileId = :profileId")
    suspend fun attemptsCount(profileId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAttempt(entity: AttemptEntity)

    @Query("DELETE FROM attempts")
    suspend fun clearAttempts()

    @Query("SELECT * FROM knowledge_docs ORDER BY updatedAt DESC")
    fun observeDocs(): Flow<List<KnowledgeDocEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDoc(entity: KnowledgeDocEntity)

    @Query("DELETE FROM knowledge_docs WHERE id = :id")
    suspend fun deleteDoc(id: String)

    @Query("SELECT * FROM profiles ORDER BY createdAt ASC")
    fun observeProfiles(): Flow<List<ProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(entity: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfile(id: String)

    @Query("DELETE FROM courses WHERE profileId = :profileId")
    suspend fun deleteCoursesByProfile(profileId: String)

    @Query("DELETE FROM attempts WHERE profileId = :profileId")
    suspend fun deleteAttemptsByProfile(profileId: String)

    @Query("DELETE FROM knowledge_docs WHERE profileId = :profileId")
    suspend fun deleteDocsByProfile(profileId: String)

    @Query("DELETE FROM attempts WHERE profileId = :profileId")
    suspend fun clearAttemptsByProfile(profileId: String)
}

@Database(
    entities = [
        CourseEntity::class, AttemptEntity::class, KnowledgeDocEntity::class,
        ProfileEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class CognaraDatabase : RoomDatabase() {
    abstract fun dao(): CognaraDao

    companion object {
        /** v1 -> v2: add the knowledge-base table; existing data is kept. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `knowledge_docs` (" +
                        "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `folder` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, `source` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        /**
         * v2 -> v3: local multi-profile. Adds the profiles table (seeded
         * with the default profile) and a profileId column on courses /
         * attempts / knowledge_docs. Existing rows get the column default
         * 'default', i.e. all pre-v3 data belongs to the default profile;
         * nothing is rewritten or dropped. The SQL defaults must match
         * the @ColumnInfo(defaultValue) on the entities exactly, or Room
         * schema validation rejects the migrated database.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `profiles` (" +
                        "`id` TEXT NOT NULL, `name` TEXT NOT NULL, " +
                        "`colorSeed` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `profiles` (`id`, `name`, `colorSeed`, `createdAt`) " +
                        "VALUES ('$DEFAULT_PROFILE_ID', '$DEFAULT_PROFILE_NAME', 0, " +
                        System.currentTimeMillis() + ")",
                )
                db.execSQL(
                    "ALTER TABLE `courses` ADD COLUMN `profileId` TEXT NOT NULL " +
                        "DEFAULT '$DEFAULT_PROFILE_ID'",
                )
                db.execSQL(
                    "ALTER TABLE `attempts` ADD COLUMN `profileId` TEXT NOT NULL " +
                        "DEFAULT '$DEFAULT_PROFILE_ID'",
                )
                db.execSQL(
                    "ALTER TABLE `knowledge_docs` ADD COLUMN `profileId` TEXT NOT NULL " +
                        "DEFAULT '$DEFAULT_PROFILE_ID'",
                )
            }
        }

        /**
         * v3 -> v4: profile updatedAt for WebDAV sync conflict
         * resolution. Existing profiles backfill updatedAt = createdAt.
         * The SQL default must match @ColumnInfo(defaultValue = "0").
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `profiles` ADD COLUMN `updatedAt` INTEGER NOT NULL " +
                        "DEFAULT 0",
                )
                db.execSQL("UPDATE `profiles` SET `updatedAt` = `createdAt`")
            }
        }

        @Volatile
        private var instance: CognaraDatabase? = null

        fun get(context: Context): CognaraDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CognaraDatabase::class.java,
                    "cognara.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    // No destructive fallback: an unknown version gap
                    // must fail loudly, never wipe courses/profiles.
                    .build().also { instance = it }
            }
    }
}

class CourseRepository(context: Context) {
    private val database = CognaraDatabase.get(context)
    private val dao = database.dao()

    // JSON decoding happens off the collector's (main) thread. The
    // profileId column is authoritative over the copy inside the JSON.
    val courses: Flow<List<Course>> = dao.observeCourses().map { entities ->
        entities.mapNotNull { entity ->
            // 数据库读路径不截断场景（截断只对导入/模型载荷）。
            CourseJson.decodeCourse(entity.json, truncateScenes = false)?.copy(
                profileId = ProfileLogic.normalizeId(entity.profileId),
            )
        }
    }.flowOn(Dispatchers.Default)

    /**
     * 一次性课程快照 + 解码失败的原始行 id。同步前必须检查：
     * 解码失败行若被当成「本地已删除」，删除会被传播到远程、
     * 其它设备跟着删，损坏一行变全设备丢课。
     */
    data class CourseSnapshot(
        val courses: List<Course>,
        val undecodableRowIds: List<String>,
        val totalRows: Int,
    )

    suspend fun courseSnapshot(): CourseSnapshot {
        val entities = dao.observeCourses().first()
        val decoded = mutableListOf<Course>()
        val undecodable = mutableListOf<String>()
        entities.forEach { entity ->
            val course = CourseJson.decodeCourse(
                entity.json, truncateScenes = false,
            )
            if (course == null) {
                undecodable.add(entity.id)
            } else {
                decoded.add(
                    course.copy(
                        profileId = ProfileLogic.normalizeId(entity.profileId),
                    ),
                )
            }
        }
        return CourseSnapshot(decoded, undecodable, entities.size)
    }

    val attempts: Flow<List<AttemptRecord>> = dao.observeAttempts().map { entities ->
        entities.map {
            AttemptRecord(
                it.id, it.courseId, it.courseTitle, it.sceneTitle,
                it.correct, it.total, it.at,
                profileId = ProfileLogic.normalizeId(it.profileId),
            )
        }
    }

    val profiles: Flow<List<LearnerProfile>> = dao.observeProfiles().map { entities ->
        entities.map {
            LearnerProfile(
                it.id, it.name, it.colorSeed, it.createdAt,
                updatedAt = if (it.updatedAt > 0) it.updatedAt else it.createdAt,
            )
        }
    }

    /** Fresh installs have no profiles row yet; migrated ones already do. */
    suspend fun ensureDefaultProfile() {
        if (dao.observeProfiles().first().isEmpty()) {
            val now = System.currentTimeMillis()
            dao.upsertProfile(
                ProfileEntity(
                    DEFAULT_PROFILE_ID, DEFAULT_PROFILE_NAME,
                    ProfileLogic.colorSeedFor(DEFAULT_PROFILE_NAME),
                    now, updatedAt = now,
                ),
            )
        }
    }

    /** Local create/rename: stamps updatedAt for WebDAV sync. */
    suspend fun saveProfile(profile: LearnerProfile) {
        dao.upsertProfile(
            ProfileEntity(
                profile.id, profile.name, profile.colorSeed, profile.createdAt,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * Delete a profile and every row it owns (courses/attempts/docs),
     * atomically: a crash mid-cascade must not leave orphan rows
     * pointing at a profile that no longer exists.
     */
    suspend fun deleteProfileCascade(profileId: String) {
        val id = ProfileLogic.normalizeId(profileId)
        database.withTransaction {
            dao.deleteCoursesByProfile(id)
            dao.deleteAttemptsByProfile(id)
            dao.deleteDocsByProfile(id)
            dao.deleteProfile(id)
        }
    }

    suspend fun save(course: Course) {
        // 空场景课程解码时会被判损坏行；拒绝保存，避免一次坏保存
        // 把已有课程覆盖成读不回来的行（同步还会误判为已删除）。
        require(course.scenes.isNotEmpty()) {
            "课程没有场景，已拒绝保存，避免覆盖已有内容"
        }
        val stamped = course.copy(
            updatedAt = System.currentTimeMillis(),
            profileId = ProfileLogic.normalizeId(course.profileId),
        )
        dao.upsertCourse(
            CourseEntity(
                stamped.id, stamped.title, CourseJson.encodeCourse(stamped),
                stamped.updatedAt, stamped.profileId,
            ),
        )
    }

    suspend fun delete(id: String) = dao.deleteCourse(id)

    suspend fun recordAttempt(record: AttemptRecord) {
        dao.insertAttempt(
            AttemptEntity(
                record.id, record.courseId, record.courseTitle,
                record.sceneTitle, record.correct, record.total, record.at,
                ProfileLogic.normalizeId(record.profileId),
            ),
        )
    }

    suspend fun clearAttempts() = dao.clearAttempts()

    suspend fun clearAttempts(profileId: String) =
        dao.clearAttemptsByProfile(ProfileLogic.normalizeId(profileId))

    val docs: Flow<List<KnowledgeDoc>> = dao.observeDocs().map { entities ->
        entities.map {
            KnowledgeDoc(
                it.id, it.title, it.folder, it.content, it.source,
                it.createdAt, it.updatedAt,
                profileId = ProfileLogic.normalizeId(it.profileId),
            )
        }
    }.flowOn(Dispatchers.Default)

    suspend fun saveDoc(doc: KnowledgeDoc) {
        val stamped = doc.copy(
            updatedAt = System.currentTimeMillis(),
            profileId = ProfileLogic.normalizeId(doc.profileId),
        )
        dao.upsertDoc(
            KnowledgeDocEntity(
                stamped.id, stamped.title, stamped.folder, stamped.content,
                stamped.source, stamped.createdAt, stamped.updatedAt, stamped.profileId,
            ),
        )
    }

    suspend fun deleteDoc(id: String) = dao.deleteDoc(id)

    /* ---------------- WebDAV sync: timestamp-preserving writes ----------------
     * Sync applies downloaded / conflict-copy entities with their original
     * updatedAt. The stamping save() above would make this device look
     * like the newest editor and win every later conflict. */

    suspend fun saveCoursePreserving(course: Course) {
        val normalized = course.copy(
            profileId = ProfileLogic.normalizeId(course.profileId),
        )
        dao.upsertCourse(
            CourseEntity(
                normalized.id, normalized.title, CourseJson.encodeCourse(normalized),
                normalized.updatedAt, normalized.profileId,
            ),
        )
    }

    suspend fun saveDocPreserving(doc: KnowledgeDoc) {
        val normalized = doc.copy(
            profileId = ProfileLogic.normalizeId(doc.profileId),
        )
        dao.upsertDoc(
            KnowledgeDocEntity(
                normalized.id, normalized.title, normalized.folder, normalized.content,
                normalized.source, normalized.createdAt, normalized.updatedAt,
                normalized.profileId,
            ),
        )
    }

    suspend fun saveProfilePreserving(profile: LearnerProfile) {
        dao.upsertProfile(
            ProfileEntity(
                profile.id, profile.name, profile.colorSeed, profile.createdAt,
                updatedAt = if (profile.updatedAt > 0) {
                    profile.updatedAt
                } else {
                    profile.createdAt
                },
            ),
        )
    }

    /**
     * Delete only the profile row (sync deletion propagation: its
     * courses/docs are separate sync entities with their own tombstones,
     * so cascading here could delete rows another device just edited).
     */
    suspend fun deleteProfileRowOnly(profileId: String) {
        dao.deleteProfile(ProfileLogic.normalizeId(profileId))
    }
}
