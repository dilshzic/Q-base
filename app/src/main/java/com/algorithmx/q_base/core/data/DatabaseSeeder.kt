package com.algorithmx.q_base.core.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.room.withTransaction
import com.algorithmx.q_base.data.collections.*
import com.algorithmx.q_base.core.data.chat.*
import com.algorithmx.q_base.core.data.*
import com.algorithmx.q_base.data.collections.StudyCollection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

class DatabaseSeeder @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val chatDatabase: ChatDatabase,
    private val chatLocalDataSource: com.algorithmx.q_base.core.data.chat.ChatLocalDataSource,
    private val userDao: UserDao,
    private val dataStoreManager: com.algorithmx.q_base.core.ai.brain.BrainDataStoreManager,
        private val authRepository: com.algorithmx.q_base.core.data.auth.AuthRepository
) {
    private fun getColumnString(cursor: android.database.Cursor, index: Int): String? {
        return if (index != -1 && !cursor.isNull(index)) cursor.getString(index) else null
    }

    suspend fun seedDatabaseIfNeeded() = withContext(Dispatchers.IO) {
        val collectionDao = database.collectionDao()
        val questionDao = database.questionDao()

        val seedApplied = dataStoreManager.isSeedAppliedV3Flow.first()
        val collectionCount = collectionDao.getStudyCollectionCount()

        if (seedApplied && collectionCount > 0) {
            Log.d("DatabaseSeeder", "Seed V3 already applied and data exists. Skipping.")
            return@withContext
        }

        Log.d("DatabaseSeeder", "Seeding database from assets (seedAppliedV3=$seedApplied, count=$collectionCount)...")

        val tempDbFile = File(context.cacheDir, "seed_temp.db")
        try {
            context.assets.open("database/qbase.db").use { input ->
                FileOutputStream(tempDbFile).use { output ->
                    input.copyTo(output)
                }
            }

            val sqliteDb = SQLiteDatabase.openDatabase(
                tempDbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY
            )

            try {
                database.withTransaction {
                    // Clear old tables to prevent duplicates/clashes
                    database.openHelper.writableDatabase.execSQL("DELETE FROM Question_Sets")
                    database.openHelper.writableDatabase.execSQL("DELETE FROM Set_Questions_CrossRef")
                    database.openHelper.writableDatabase.execSQL("DELETE FROM Questions")
                    database.openHelper.writableDatabase.execSQL("DELETE FROM Question_Options")
                    database.openHelper.writableDatabase.execSQL("DELETE FROM Answers")
                    database.openHelper.writableDatabase.execSQL("DELETE FROM StudyCollections")

                    val batchSize = 500
                    val questionTypeMap = mutableMapOf<String, String>()
                    val questionOptionsMap = mutableMapOf<String, MutableList<String>>()

                    // --- Step 1: Seed raw Questions ---
                    sqliteDb.rawQuery("SELECT * FROM Questions", null).use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow("question_id")
                        val mcIdx = cursor.getColumnIndex("master_category")
                        val catIdx = cursor.getColumnIndex("category")
                        val tagIdx = cursor.getColumnIndex("tags")
                        val qtIdx = cursor.getColumnIndex("question_type")
                        val stemIdx = cursor.getColumnIndexOrThrow("stem")

                        val batch = mutableListOf<Question>()
                        while (cursor.moveToNext()) {
                            val qId = cursor.getString(idIdx)
                            val qType = getColumnString(cursor, qtIdx) ?: "SBA"
                            questionTypeMap[qId] = qType

                            batch.add(Question(
                                questionId = qId,
                                collection = getColumnString(cursor, mcIdx),
                                category = getColumnString(cursor, catIdx),
                                tags = getColumnString(cursor, tagIdx),
                                questionType = qType,
                                stem = cursor.getString(stemIdx),
                                isPinned = false
                            ))
                            if (batch.size >= batchSize) {
                                questionDao.insertQuestions(batch)
                                batch.clear()
                            }
                        }
                        if (batch.isNotEmpty()) questionDao.insertQuestions(batch)
                    }

                    // Seed Options
                    val optionsQuery = """
                        SELECT qo.question_id, qo.option_letter, qo.option_text, MAX(oe.specific_explanation) as specific_explanation
                        FROM Question_Options qo 
                        LEFT JOIN Option_Explanations oe ON qo.question_id = oe.question_id 
                        AND (
                            trim(upper(oe.option_letter)) = trim(upper(qo.option_letter)) OR
                            trim(upper(oe.option_letter)) LIKE trim(upper(qo.option_letter)) || '.%' OR
                            trim(upper(oe.option_letter)) LIKE '% ' || trim(upper(qo.option_letter)) || '. %'
                        )
                        GROUP BY qo.question_id, qo.option_letter, qo.option_text
                    """.trimIndent()

                    sqliteDb.rawQuery(optionsQuery, null).use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow("question_id")
                        val letIdx = cursor.getColumnIndexOrThrow("option_letter")
                        val txtIdx = cursor.getColumnIndexOrThrow("option_text")
                        val expIdx = cursor.getColumnIndex("specific_explanation")

                        val batch = mutableListOf<QuestionOption>()
                        while (cursor.moveToNext()) {
                            val qId = cursor.getString(idIdx)
                            val letter = cursor.getString(letIdx)
                            
                            questionOptionsMap.getOrPut(qId) { mutableListOf() }.add(letter)

                            batch.add(QuestionOption(
                                questionId = qId,
                                optionLetter = letter,
                                optionText = cursor.getString(txtIdx),
                                optionExplanation = getColumnString(cursor, expIdx)
                            ))
                            if (batch.size >= batchSize) {
                                questionDao.insertOptions(batch)
                                batch.clear()
                            }
                        }
                        if (batch.isNotEmpty()) questionDao.insertOptions(batch)
                    }

                    // Seed Answers
                    sqliteDb.rawQuery("SELECT * FROM Answers", null).use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow("question_id")
                        val ansIdx = cursor.getColumnIndexOrThrow("correct_answer_string")
                        val genIdx = cursor.getColumnIndexOrThrow("general_explanation")
                        val refIdx = cursor.getColumnIndex("reference")

                        val batch = mutableListOf<Answer>()
                        while (cursor.moveToNext()) {
                            val qId = cursor.getString(idIdx)
                            var ansStr = cursor.getString(ansIdx)
                            val qType = questionTypeMap[qId]?.uppercase() ?: "SBA"

                            // Convert MTF "T,F,T,F,T" format to "A,C,E" format if detected
                            if (qType in listOf("MTF", "MCQ", "T/F", "MCQ1")) {
                                val tokens = ansStr.split(",").map { it.trim().uppercase() }
                                val options = questionOptionsMap[qId]
                                if (options != null && tokens.all { it == "T" || it == "F" } && tokens.size == options.size) {
                                    val trueLetters = mutableListOf<String>()
                                    tokens.forEachIndexed { index, token ->
                                        if (token == "T") {
                                            trueLetters.add(options[index])
                                        }
                                    }
                                    ansStr = trueLetters.joinToString(",")
                                }
                            }

                            var explanation = cursor.getString(genIdx)
                            if (refIdx != -1) {
                                val reference = getColumnString(cursor, refIdx)
                                if (!reference.isNullOrBlank()) {
                                    explanation = if (explanation.isNullOrBlank()) {
                                        "**References:**\n$reference"
                                    } else {
                                        "$explanation\n\n**References:**\n$reference"
                                    }
                                }
                            }

                            batch.add(Answer(
                                questionId = qId,
                                correctAnswerString = ansStr,
                                generalExplanation = explanation
                            ))
                            if (batch.size >= batchSize) {
                                questionDao.insertAnswers(batch)
                                batch.clear()
                            }
                        }
                        if (batch.isNotEmpty()) questionDao.insertAnswers(batch)
                    }

                    // Step 2-4: Metadata seeding
                    val masterCategoryMap = mutableMapOf<String, String>()
                    sqliteDb.rawQuery("SELECT DISTINCT master_category FROM Questions", null).use { cursor ->
                        val mcIdx = cursor.getColumnIndexOrThrow("master_category")
                        while (cursor.moveToNext()) {
                            val name = cursor.getString(mcIdx)
                            if (!name.isNullOrEmpty()) {
                                masterCategoryMap[name] = UUID.randomUUID().toString()
                            }
                        }
                    }
                    
                    val collections = masterCategoryMap.map { (name, id) ->
                        StudyCollection(collectionId = id, name = name)
                    }
                    collectionDao.insertStudyCollections(collections)

                    val collectionMap = mutableMapOf<String, String>()
                    sqliteDb.rawQuery("SELECT DISTINCT category, master_category FROM Questions", null).use { cursor ->
                        val catIdx = cursor.getColumnIndexOrThrow("category")
                        val mcIdx = cursor.getColumnIndexOrThrow("master_category")
                        
                        while (cursor.moveToNext()) {
                            val category = cursor.getString(catIdx)
                            val masterName = cursor.getString(mcIdx)
                            if (!category.isNullOrEmpty() && !masterName.isNullOrEmpty()) {
                                val masterCategoryId = masterCategoryMap[masterName] ?: continue
                                val key = "$category|$masterName"
                                if (!collectionMap.containsKey(key)) {
                                    val setId = UUID.randomUUID().toString()
                                    collectionMap[key] = setId
                                    collectionDao.insertSets(listOf(
                                        QuestionSet(
                                            setId = setId,
                                            title = category,
                                            parentCollectionId = masterCategoryId,
                                            createdTimestamp = System.currentTimeMillis()
                                        )
                                    ))
                                }
                            }
                        }
                    }

                    sqliteDb.rawQuery("SELECT question_id, category, master_category FROM Questions", null).use { cursor ->
                        val idIdx = cursor.getColumnIndexOrThrow("question_id")
                        val catIdx = cursor.getColumnIndexOrThrow("category")
                        val mcIdx = cursor.getColumnIndexOrThrow("master_category")
                        
                        val batch = mutableListOf<SetQuestionCrossRef>()
                        while (cursor.moveToNext()) {
                            val questionId = cursor.getString(idIdx)
                            val category = cursor.getString(catIdx)
                            val masterName = cursor.getString(mcIdx)
                            if (!category.isNullOrEmpty() && !masterName.isNullOrEmpty()) {
                                val key = "$category|$masterName"
                                val setId = collectionMap[key] ?: continue
                                batch.add(SetQuestionCrossRef(setId = setId, questionId = questionId))
                                if (batch.size >= batchSize) {
                                    collectionDao.insertCrossRefs(batch)
                                    batch.clear()
                                }
                            }
                        }
                        if (batch.isNotEmpty()) collectionDao.insertCrossRefs(batch)
                    }
                    
                    dataStoreManager.markSeedV3AsApplied()
                }
                Log.d("DatabaseSeeder", "Seeding completed successfully.")
            } finally {
                sqliteDb.close()
            }
        } catch (e: Exception) {
            Log.e("DatabaseSeeder", "Error seeding database", e)
        } finally {
            if (tempDbFile.exists()) tempDbFile.delete()
        }
    }
}