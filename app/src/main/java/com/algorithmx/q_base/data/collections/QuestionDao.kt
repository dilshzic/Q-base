package com.algorithmx.q_base.data.collections

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface QuestionDao {
    @Query("SELECT * FROM Questions WHERE master_category = :collection")
    fun getQuestionsByStudyCollection(collection: String): Flow<List<Question>>

    @Query("SELECT * FROM Questions WHERE master_category = :collection")
    suspend fun getQuestionsByStudyCollectionOnce(collection: String): List<Question>

    @Query("SELECT * FROM Questions WHERE category = :category")
    fun getQuestionsByCategory(category: String): Flow<List<Question>>

    @Query("SELECT * FROM Questions WHERE tags LIKE :tag")
    fun getQuestionsByTag(tag: String): Flow<List<Question>>

    @Query("SELECT * FROM Questions WHERE category = :category AND tags LIKE :tag")
    fun getQuestionsByCategoryAndTag(category: String, tag: String): Flow<List<Question>>

    @Query("SELECT * FROM Question_Options WHERE question_id = :questionId")
    fun getOptionsForQuestion(questionId: String): Flow<List<QuestionOption>>

    @Query("SELECT * FROM Answers WHERE question_id = :questionId")
    fun getAnswerForQuestion(questionId: String): Flow<Answer?>

    @Query("SELECT * FROM Question_Options WHERE question_id = :questionId")
    suspend fun getOptionsForQuestionOnce(questionId: String): List<QuestionOption>

    @Query("SELECT * FROM Answers WHERE question_id = :questionId")
    suspend fun getAnswerForQuestionOnce(questionId: String): Answer?

    @Query("SELECT * FROM Questions WHERE question_id = :questionId")
    suspend fun getQuestionById(questionId: String): Question?

    @Update
    suspend fun updateQuestion(question: Question)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<Question>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOptions(options: List<QuestionOption>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnswers(answers: List<Answer>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSet(set: QuestionSet)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestion(question: Question)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOption(option: QuestionOption)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAnswer(answer: Answer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetQuestionCrossRef(crossRef: SetQuestionCrossRef)

    @Query("SELECT COUNT(*) FROM Questions")
    fun getQuestionCountFlow(): Flow<Int>

    @Query("""
        SELECT COUNT(q.question_id) 
        FROM Questions q 
        INNER JOIN StudyCollections c ON q.master_category = c.name 
        WHERE c.is_user_created = 1
    """)
    fun getUserCreatedQuestionCount(): Flow<Int>

    @Query("""
        SELECT COUNT(q.question_id) 
        FROM Questions q 
        INNER JOIN StudyCollections c ON q.master_category = c.name 
        WHERE c.is_shared = 1
    """)
    fun getSharedQuestionCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM Questions")
    suspend fun getQuestionCount(): Int

    @Query("SELECT * FROM Questions WHERE is_pinned = 1")
    fun getPinnedQuestions(): Flow<List<Question>>

    @Transaction
    @Query("SELECT * FROM Question_Sets WHERE set_id = :setId")
    suspend fun getSetWithContent(setId: String): SetWithQuestions?

    @Query("SELECT COUNT(*) FROM Questions WHERE master_category = :collectionName")
    fun getQuestionCountByStudyCollection(collectionName: String): Flow<Int>

    @Query("SELECT set_id FROM Set_Questions_CrossRef WHERE question_id = :questionId LIMIT 1")
    suspend fun getSetIdForQuestion(questionId: String): String?

    @Query("DELETE FROM Question_Options WHERE question_id = :questionId")
    suspend fun deleteOptionsForQuestion(questionId: String)

    @Query("DELETE FROM Question_Sets WHERE set_id = :setId")
    suspend fun deleteSetById(setId: String)

    @Query("DELETE FROM Question_Sets WHERE set_id IN (:setIds)")
    suspend fun deleteSetsByIds(setIds: List<String>)

    @Query("DELETE FROM Set_Questions_CrossRef WHERE set_id IN (:setIds)")
    suspend fun deleteCrossRefsForSets(setIds: List<String>)

    @Query("DELETE FROM Set_Questions_CrossRef WHERE set_id = :setId AND question_id = :questionId")
    suspend fun removeQuestionFromSet(setId: String, questionId: String)

    @Query("DELETE FROM Questions WHERE question_id = :questionId")
    suspend fun deleteQuestionById(questionId: String)

    @Query("DELETE FROM Questions")
    suspend fun deleteAllQuestions()

    @Query("DELETE FROM Question_Options")
    suspend fun deleteAllOptions()

    @Query("DELETE FROM Answers")
    suspend fun deleteAllAnswers()

    @Query("DELETE FROM Set_Questions_CrossRef")
    suspend fun deleteAllCrossRefs()

    @Query("""
        SELECT r.*, qx.linked_sections, 'QUESTION' as source_level
        FROM CollectionResources r
        INNER JOIN QuestionResourceCrossRef qx ON r.id = qx.resource_id
        WHERE qx.question_id = :questionId

        UNION ALL

        SELECT r.*, sx.linked_sections, 'SET' as source_level
        FROM CollectionResources r
        INNER JOIN SetResourceCrossRef sx ON r.id = sx.resource_id
        INNER JOIN Set_Questions_CrossRef sqx ON sx.set_id = sqx.set_id
        WHERE sqx.question_id = :questionId

        UNION ALL

        SELECT r.*, NULL as linked_sections, 'COLLECTION' as source_level
        FROM CollectionResources r
        INNER JOIN Questions q ON r.collection_id = q.master_category
        WHERE q.question_id = :questionId
    """)
    fun getResourcesForQuestion(questionId: String): Flow<List<ResourceWithSections>>

    @Query("""
        SELECT r.*, qx.linked_sections, 'QUESTION' as source_level
        FROM CollectionResources r
        INNER JOIN QuestionResourceCrossRef qx ON r.id = qx.resource_id
        WHERE qx.question_id = :questionId

        UNION ALL

        SELECT r.*, sx.linked_sections, 'SET' as source_level
        FROM CollectionResources r
        INNER JOIN SetResourceCrossRef sx ON r.id = sx.resource_id
        INNER JOIN Set_Questions_CrossRef sqx ON sx.set_id = sqx.set_id
        WHERE sqx.question_id = :questionId

        UNION ALL

        SELECT r.*, NULL as linked_sections, 'COLLECTION' as source_level
        FROM CollectionResources r
        INNER JOIN Questions q ON r.collection_id = q.master_category
        WHERE q.question_id = :questionId
    """)
    suspend fun getResourcesForQuestionOnce(questionId: String): List<ResourceWithSections>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestionResourceCrossRef(crossRef: QuestionResourceCrossRef)

    @Query("DELETE FROM QuestionResourceCrossRef WHERE question_id = :questionId AND resource_id = :resourceId")
    suspend fun deleteQuestionResourceCrossRef(questionId: String, resourceId: String)
    
    @Query("DELETE FROM QuestionResourceCrossRef WHERE question_id = :questionId")
    suspend fun deleteQuestionResourceCrossRefsForQuestion(questionId: String)

    @Query("DELETE FROM QuestionResourceCrossRef WHERE question_id IN (SELECT question_id FROM Set_Questions_CrossRef WHERE set_id IN (SELECT set_id FROM Question_Sets WHERE parent_collection_id = :collectionId))")
    suspend fun deleteQuestionResourceCrossRefsForCollection(collectionId: String)

    // New AI Guide and Facts methods
    @Query("SELECT * FROM Question_Set_Guides WHERE set_id = :setId ORDER BY generated_timestamp DESC LIMIT 1")
    fun getGuideForSet(setId: String): Flow<QuestionSetGuide?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuide(guide: QuestionSetGuide)
    
    @Query("SELECT * FROM Extracted_Facts WHERE set_id = :setId")
    fun getFactsForSet(setId: String): Flow<List<ExtractedFact>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFacts(facts: List<ExtractedFact>)
}
