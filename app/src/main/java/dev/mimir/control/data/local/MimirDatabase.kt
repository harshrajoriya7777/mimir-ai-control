package dev.mimir.control.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.mimir.control.data.defaults.Defaults
import dev.mimir.control.data.model.AiCategory
import dev.mimir.control.data.model.AiEntry
import dev.mimir.control.data.model.AiProviderType
import dev.mimir.control.data.model.ChatMessage
import dev.mimir.control.data.model.OpenInMode
import dev.mimir.control.data.model.PromptTemplate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

class MimirTypeConverters {
    @TypeConverter
    fun fromCategory(value: AiCategory): String = value.name

    @TypeConverter
    fun toCategory(value: String): AiCategory =
        runCatching { AiCategory.valueOf(value) }.getOrDefault(AiCategory.CHAT)

    @TypeConverter
    fun fromOpenInMode(value: OpenInMode): String = value.name

    @TypeConverter
    fun toOpenInMode(value: String): OpenInMode =
        runCatching { OpenInMode.valueOf(value) }.getOrDefault(OpenInMode.WEBVIEW)

    @TypeConverter
    fun fromProviderType(value: AiProviderType): String = value.name

    @TypeConverter
    fun toProviderType(value: String): AiProviderType =
        runCatching { AiProviderType.valueOf(value) }.getOrDefault(AiProviderType.WEB)
}

@Dao
interface AiDao {
    @Query("SELECT * FROM ai_entries ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<AiEntry>>

    @Query("SELECT * FROM ai_entries ORDER BY sortOrder ASC, name ASC")
    suspend fun getAll(): List<AiEntry>

    @Query("SELECT * FROM ai_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AiEntry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<AiEntry>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: AiEntry)

    @Update
    suspend fun update(item: AiEntry)

    @Query("DELETE FROM ai_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM ai_entries")
    suspend fun deleteAll()
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM prompt_templates ORDER BY sortOrder ASC, title ASC")
    fun observeAll(): Flow<List<PromptTemplate>>

    @Query("SELECT * FROM prompt_templates ORDER BY sortOrder ASC, title ASC")
    suspend fun getAll(): List<PromptTemplate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PromptTemplate>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PromptTemplate)

    @Query("DELETE FROM prompt_templates WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM prompt_templates")
    suspend fun deleteAll()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE aiId = :aiId ORDER BY timestampMillis ASC")
    fun observeMessages(aiId: String): Flow<List<ChatMessage>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessage)

    @Query("DELETE FROM chat_messages WHERE aiId = :aiId")
    suspend fun clearForAi(aiId: String)
}

@Database(
    entities = [AiEntry::class, PromptTemplate::class, ChatMessage::class],
    version = 2,
    exportSchema = true
)
@TypeConverters(MimirTypeConverters::class)
abstract class MimirDatabase : RoomDatabase() {
    abstract fun aiDao(): AiDao
    abstract fun templateDao(): TemplateDao
    abstract fun chatDao(): ChatDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_entries ADD COLUMN accountLabel TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE ai_entries ADD COLUMN isolatedProfile INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var instance: MimirDatabase? = null
        @Volatile
        private var instanceContextIdentityHash: Int = 0

        fun getInstance(context: Context): MimirDatabase {
            val appCtx = context.applicationContext
            val appCtxIdentity = System.identityHashCode(appCtx)
            val current = instance
            if (current != null && instanceContextIdentityHash == appCtxIdentity) {
                return current
            }
            return synchronized(this) {
                val checked = instance
                if (checked != null && instanceContextIdentityHash == appCtxIdentity) {
                    checked
                } else {
                    buildDatabase(appCtx).also {
                        instance = it
                        instanceContextIdentityHash = appCtxIdentity
                    }
                }
            }
        }

        private fun buildDatabase(context: Context): MimirDatabase {
            return Room.databaseBuilder(
                context,
                MimirDatabase::class.java,
                "mimir_control.db"
            ).addMigrations(MIGRATION_1_2)
                .addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    CoroutineScope(Dispatchers.IO).launch {
                        val database = getInstance(context)
                        database.aiDao().upsertAll(Defaults.defaultAis + Defaults.catalogueAis)
                        database.templateDao().upsertAll(Defaults.defaultTemplates)
                    }
                }
            }).build()
        }

        suspend fun ensureSeeded(db: MimirDatabase) {
            if (db.aiDao().getAll().isEmpty()) {
                db.aiDao().upsertAll(Defaults.defaultAis + Defaults.catalogueAis)
            }
            if (db.templateDao().getAll().isEmpty()) {
                db.templateDao().upsertAll(Defaults.defaultTemplates)
            }
        }
    }
}
