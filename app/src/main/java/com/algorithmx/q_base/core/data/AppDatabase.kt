package com.algorithmx.q_base.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.algorithmx.q_base.core.ai.data.*
import com.algorithmx.q_base.data.collections.*
import com.algorithmx.q_base.core.data.*
import com.algorithmx.q_base.feature.sessions.data.*

@Database(
    entities = [
        StudyCollection::class,
        Question::class,
        QuestionOption::class,
        Answer::class,
        QuestionSet::class,
        SetQuestionCrossRef::class,
        com.algorithmx.q_base.feature.sessions.data.StudySession::class,
        com.algorithmx.q_base.feature.sessions.data.SessionAttempt::class,
        ProblemReport::class,
        UserEntity::class,
        AiResponseEntity::class,
        BrainUsageEntity::class,
        CollectionVersionLedgerEntity::class,
        com.algorithmx.q_base.sync.orchestration.OfflineActionEntity::class,
        QuestionAiMessageEntity::class,
        CollectionResource::class,
        AgentExecutionLogEntity::class,
        QuestionResourceCrossRef::class,
        SetResourceCrossRef::class,
        QuestionSetGuide::class,
        ExtractedFact::class
    ],
    version = 38,
    exportSchema = false
)
@TypeConverters(com.algorithmx.q_base.core.data.util.TypeConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun questionDao(): QuestionDao
    abstract fun collectionDao(): CollectionDao
    abstract fun sessionDao(): SessionDao
    abstract fun problemReportDao(): ProblemReportDao
    abstract fun userDao(): UserDao
    abstract fun aiResponseDao(): AiResponseDao
    abstract fun brainUsageDao(): BrainUsageDao
    abstract fun collectionVersionLedgerDao(): CollectionVersionLedgerDao
    abstract fun actionQueueDao(): com.algorithmx.q_base.data.sync.ActionQueueDao
    abstract fun questionAiMessageDao(): QuestionAiMessageDao
    abstract fun collectionResourceDao(): CollectionResourceDao
    abstract fun agentExecutionLogDao(): AgentExecutionLogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_31_32 = object : androidx.room.migration.Migration(31, 32) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `QuestionResourceCrossRef` (" +
                    "`question_id` TEXT NOT NULL, " +
                    "`resource_id` TEXT NOT NULL, " +
                    "PRIMARY KEY(`question_id`, `resource_id`))"
                )
            }
        }

        val MIGRATION_32_33 = object : androidx.room.migration.Migration(32, 33) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `CollectionResources` ADD COLUMN `toc` TEXT")
                db.execSQL("ALTER TABLE `QuestionResourceCrossRef` ADD COLUMN `linked_sections` TEXT")
            }
        }

        val MIGRATION_33_34 = object : androidx.room.migration.Migration(33, 34) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `QuestionResourceCrossRef` ADD COLUMN `order_index` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_34_35 = object : androidx.room.migration.Migration(34, 35) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `SetResourceCrossRef` (" +
                    "`set_id` TEXT NOT NULL, " +
                    "`resource_id` TEXT NOT NULL, " +
                    "`linked_sections` TEXT, " +
                    "`order_index` INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(`set_id`, `resource_id`))"
                )
            }
        }

        val MIGRATION_35_36 = object : androidx.room.migration.Migration(35, 36) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `Question_Sets` ADD COLUMN `priority_list` TEXT")
            }
        }

        val MIGRATION_36_37 = object : androidx.room.migration.Migration(36, 37) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `Answers_new` (`question_id` TEXT NOT NULL, `correct_answer_string` TEXT, `general_explanation` TEXT, PRIMARY KEY(`question_id`))"
                )
                db.execSQL(
                    "INSERT INTO `Answers_new` (`question_id`, `correct_answer_string`, `general_explanation`) SELECT `question_id`, `correct_answer_string`, `general_explanation` FROM `Answers`"
                )
                db.execSQL("DROP TABLE `Answers`")
                db.execSQL("ALTER TABLE `Answers_new` RENAME TO `Answers`")
            }
        }

        val MIGRATION_37_38 = object : androidx.room.migration.Migration(37, 38) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `Question_Set_Guides` (`guide_id` TEXT NOT NULL, `set_id` TEXT NOT NULL, `guide_content` TEXT NOT NULL, `generated_timestamp` INTEGER NOT NULL, PRIMARY KEY(`guide_id`), FOREIGN KEY(`set_id`) REFERENCES `Question_Sets`(`set_id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_Question_Set_Guides_set_id` ON `Question_Set_Guides` (`set_id`)")
                
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `Extracted_Facts` (`fact_id` TEXT NOT NULL, `set_id` TEXT NOT NULL, `fact_content` TEXT NOT NULL, `source_references` TEXT, `extracted_timestamp` INTEGER NOT NULL, PRIMARY KEY(`fact_id`), FOREIGN KEY(`set_id`) REFERENCES `Question_Sets`(`set_id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_Extracted_Facts_set_id` ON `Extracted_Facts` (`set_id`)")
                
                db.execSQL("ALTER TABLE `Questions` ADD COLUMN `bookReference` TEXT")
                db.execSQL("ALTER TABLE `Questions` ADD COLUMN `similarQuestionIds` TEXT")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                try {
                    val instance = Room.databaseBuilder(
                        context.applicationContext,
                        AppDatabase::class.java,
                        "Qbase.db"
                    )
                    .addMigrations(MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37, MIGRATION_37_38)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    INSTANCE = instance
                    instance
                } catch (e: Exception) {
                    android.util.Log.e("AppDatabase", "Error building database", e)
                    throw e
                }
            }
        }
    }
}