package com.algorithmx.q_base.sync.orchestration

import android.util.Log
import com.algorithmx.q_base.data.collections.Question
import com.algorithmx.q_base.data.collections.QuestionOption
import com.algorithmx.q_base.data.collections.Answer
import com.algorithmx.q_base.data.collections.SetQuestionCrossRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Deep copies a collection and all its associated data (Sets, Questions, Options, Answers).
 * Generates new UUIDs for everything to ensure the copy is independent.
 */
suspend fun CollectionSyncRepository.duplicateCollection(collectionId: String): String = withContext(Dispatchers.IO) {
    try {
        val original = collectionDao.getStudyCollectionByIdOnce(collectionId)
            ?: throw Exception("Original collection not found")
        
        // 1. Prepare unique name
        var counter = 1
        var uniqueName = "${original.name} (Copy)"
        while (collectionDao.getStudyCollectionByNameOnce(uniqueName) != null) {
            uniqueName = "${original.name} (Copy $counter)"
            counter++
        }
        
        val newCollectionId = UUID.randomUUID().toString()
        val newCollection = original.copy(
            collectionId = newCollectionId,
            name = uniqueName,
            isShared = false,
            sharedWithGroupId = null,
            updatedAt = System.currentTimeMillis()
        )
        
        // 2. Load sets and cross-refs
        val originalSets = collectionDao.getSetsByStudyCollectionIdOnce(collectionId)
        val originalSetIds = originalSets.map { it.setId }
        val originalCrossRefs = collectionDao.getCrossRefsForSetsBatch(originalSetIds)
        
        // 3. Load all questions
        val originalQuestionIds = originalCrossRefs.map { it.questionId }.distinct()
        
        val oldToNewQuestionIds = mutableMapOf<String, String>()
        val newQuestions = mutableListOf<Question>()
        val newOptions = mutableListOf<QuestionOption>()
        val newAnswers = mutableListOf<Answer>()
        
        for (qId in originalQuestionIds) {
            val q = questionDao.getQuestionById(qId) ?: continue
            val newQId = UUID.randomUUID().toString()
            oldToNewQuestionIds[qId] = newQId
            
            newQuestions.add(q.copy(
                questionId = newQId,
                collection = uniqueName, // master_category
                category = uniqueName
            ))
            
            // Options
            val options = questionDao.getOptionsForQuestionOnce(qId)
            newOptions.addAll(options.map { it.copy(questionId = newQId) })
            
            // Answer
            val answer = questionDao.getAnswerForQuestionOnce(qId)
            if (answer != null) {
                newAnswers.add(answer.copy(questionId = newQId))
            }
        }
        
        // 4. Map Sets
        val oldToNewSetIds = mutableMapOf<String, String>()
        val newSets = originalSets.map { set ->
            val newSetId = UUID.randomUUID().toString()
            oldToNewSetIds[set.setId] = newSetId
            set.copy(
                setId = newSetId,
                parentCollectionId = newCollectionId
            )
        }
        
        // 5. Map Cross-Refs
        val newCrossRefs = originalCrossRefs.mapNotNull { ref ->
            val newSetId = oldToNewSetIds[ref.setId]
            val newQId = oldToNewQuestionIds[ref.questionId]
            if (newSetId != null && newQId != null) {
                SetQuestionCrossRef(setId = newSetId, questionId = newQId)
            } else null
        }
        
        // 6. Persistence
        collectionDao.insertStudyCollections(listOf(newCollection))
        collectionDao.insertSets(newSets)
        questionDao.insertQuestions(newQuestions)
        questionDao.insertOptions(newOptions)
        questionDao.insertAnswers(newAnswers)
        collectionDao.insertCrossRefs(newCrossRefs)
        
        Log.d("CollectionCopy", "Duplicated collection $collectionId to $newCollectionId as '$uniqueName'")
        return@withContext newCollectionId
    } catch (e: Exception) {
        Log.e("CollectionCopy", "Failed to duplicate collection", e)
        throw e
    }
}
