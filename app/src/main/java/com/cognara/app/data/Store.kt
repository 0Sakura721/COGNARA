package com.cognara.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "cognara_settings")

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
        val usageRequests = longPreferencesKey("usage_requests")
        val usageInputTokens = longPreferencesKey("usage_input_tokens")
        val usageOutputTokens = longPreferencesKey("usage_output_tokens")
        val sampleSeeded = booleanPreferencesKey("sample_seeded")
    }

    private fun prefsToSettings(prefs: Preferences): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = prefs[Keys.themeMode] ?: defaults.themeMode,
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
            val next = transform(prefsToSettings(prefs))
            prefs[Keys.themeMode] = next.themeMode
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
}

/* ---------------- Room: courses + attempts ---------------- */

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey val id: String,
    val title: String,
    val json: String,
    val updatedAt: Long,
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
)

@Dao
interface CognaraDao {
    @Query("SELECT * FROM courses ORDER BY updatedAt DESC")
    fun observeCourses(): Flow<List<CourseEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCourse(entity: CourseEntity)

    @Query("DELETE FROM courses WHERE id = :id")
    suspend fun deleteCourse(id: String)

    @Query("SELECT * FROM attempts ORDER BY at DESC LIMIT 200")
    fun observeAttempts(): Flow<List<AttemptEntity>>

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
}

@Database(
    entities = [CourseEntity::class, AttemptEntity::class, KnowledgeDocEntity::class],
    version = 2,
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

        @Volatile
        private var instance: CognaraDatabase? = null

        fun get(context: Context): CognaraDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CognaraDatabase::class.java,
                    "cognara.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    // Safety net only for unknown future version gaps.
                    .fallbackToDestructiveMigration()
                    .build().also { instance = it }
            }
    }
}

class CourseRepository(context: Context) {
    private val dao = CognaraDatabase.get(context).dao()

    // JSON decoding happens off the collector's (main) thread.
    val courses: Flow<List<Course>> = dao.observeCourses().map { entities ->
        entities.mapNotNull { CourseJson.decodeCourse(it.json) }
    }.flowOn(Dispatchers.Default)

    val attempts: Flow<List<AttemptRecord>> = dao.observeAttempts().map { entities ->
        entities.map {
            AttemptRecord(it.id, it.courseId, it.courseTitle, it.sceneTitle, it.correct, it.total, it.at)
        }
    }

    suspend fun save(course: Course) {
        val stamped = course.copy(updatedAt = System.currentTimeMillis())
        dao.upsertCourse(
            CourseEntity(stamped.id, stamped.title, CourseJson.encodeCourse(stamped), stamped.updatedAt),
        )
    }

    suspend fun delete(id: String) = dao.deleteCourse(id)

    suspend fun recordAttempt(record: AttemptRecord) {
        dao.insertAttempt(
            AttemptEntity(
                record.id, record.courseId, record.courseTitle,
                record.sceneTitle, record.correct, record.total, record.at,
            ),
        )
    }

    suspend fun clearAttempts() = dao.clearAttempts()

    val docs: Flow<List<KnowledgeDoc>> = dao.observeDocs().map { entities ->
        entities.map {
            KnowledgeDoc(it.id, it.title, it.folder, it.content, it.source, it.createdAt, it.updatedAt)
        }
    }.flowOn(Dispatchers.Default)

    suspend fun saveDoc(doc: KnowledgeDoc) {
        val stamped = doc.copy(updatedAt = System.currentTimeMillis())
        dao.upsertDoc(
            KnowledgeDocEntity(
                stamped.id, stamped.title, stamped.folder, stamped.content,
                stamped.source, stamped.createdAt, stamped.updatedAt,
            ),
        )
    }

    suspend fun deleteDoc(id: String) = dao.deleteDoc(id)
}
