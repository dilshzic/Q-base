package com.algorithmx.q_base.core.ai.data

import android.util.Log
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.AiCollectionResponse
import com.algorithmx.q_base.data.collections.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiRepository @Inject constructor(
    private val aiBrainManager: AiBrainManager,
    private val questionDao: QuestionDao,
    private val collectionDao: CollectionDao,
    private val aiResponseDao: AiResponseDao
) {
    private val TAG = "AiRepository"
    private val json = Json { 
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun generateCollection(
        topic: String,
        count: Int = 5,
        type: String = "SBA",
        difficulty: String = "Medium",
        optionCount: Int = 5,
        collectionId: String,
        collectionName: String
    ): Result<String> {
        val prompt = """
            Generate a question collection for the topic: $topic.
            Count: $count questions.
            Question Type: $type.
            Difficulty Level: $difficulty level scenario.
            Number of Options: CRITICAL - EVERY question MUST have EXACTLY 5 options (A, B, C, D, E). Do NOT use 4 options.
            
            SPECIAL INSTRUCTIONS FOR QUESTION TYPES:
            CRITICAL for MTF (Multiple True False):
            - Each option should be an independent statement related to the stem.
            - You MUST randomly vary the number of True and False statements for each question between 1 and 4.
            - Do NOT use the exact same distribution or predictable patterns (like 1 False and 4 True) for every question.
            - Randomize the positions of the True and False statements.
            - The "correctLetter" in "answer" MUST be a comma-separated string of "T" and "F" matching the exact order and number of options.
            - The "explanation" field within EACH option must explicitly explain why that specific statement is True or False.
            
            For all other types (e.g., SBA, EMQ):
            - The "correctLetter" should simply be the letter of the correct option (e.g., "A").
            
            Return ONLY a valid JSON object with this exact structure:
            {
              "collectionTitle": "...",
              "collectionDescription": "...",
              "questions": [
                {
                  "stem": "Question text here...",
                  "type": "$type",
                  "category": "Broad sub-topic (e.g. Thermodynamics). MUST NOT be hyper-specific. Ensure at least 4-5 questions per category.",
                  "options": [
                    {"letter": "A", "text": "Option text...", "explanation": "Why this is right/wrong"},
                    ...
                  ],
                  "answer": {
                    "correctLetter": "A",
                    "explanation": "Detailed explanation of why the correct option is right and others are wrong."
                  }
                }
              ]
            }
            
            CRITICAL: Do not include ANY text outside the JSON object.
        """.trimIndent()

        return try {
            val brainResult = aiBrainManager.askBrain(com.algorithmx.q_base.core.ai.brain.models.BrainTask.COLLECTION_GEN, prompt)
            
            if (brainResult.isFailure) {
                return Result.failure(brainResult.exceptionOrNull() ?: Exception("Unknown AI failure"))
            }

            val rawResponse = brainResult.getOrThrow()
            val jsonString = extractJsonFromResponse(rawResponse)
            
            // Validate JSON
            try {
                val response = json.decodeFromString<AiCollectionResponse>(jsonString)
                
                // Save to Cache instead of main DB
                val responseId = UUID.randomUUID().toString()
                aiResponseDao.insertResponse(AiResponseEntity(
                    responseId = responseId,
                    topic = topic,
                    rawJson = jsonString
                ))
                
                Result.success(responseId)
            } catch (e: Exception) {
                Log.e(TAG, "JSON Parsing failed. Raw response: $rawResponse")
                Result.failure(Exception("AI returned invalid JSON structure: ${e.message}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to generate collection: ${e.message}", e)
            Result.failure(e)
        }
    }

    suspend fun saveAsSet(
        response: AiCollectionResponse,
        parentCollectionId: String,
        parentCollectionName: String
    ): String = withContext(Dispatchers.IO) { // Return the first setId
        val groupedQuestions = response.questions.groupBy { it.category.ifBlank { "General" } }
        var firstSetId: String? = null
        
        for ((categoryName, questionsInCategory) in groupedQuestions) {
            val setId = UUID.randomUUID().toString()
            if (firstSetId == null) firstSetId = setId
            
            val set = QuestionSet(
                setId = setId,
                title = categoryName,
                parentCollectionId = parentCollectionId,
                description = "Imported AI questions",
                isUserCreated = true
            )
            questionDao.insertSet(set)
            saveQuestionsToSet(questionsInCategory, setId, parentCollectionName)
        }
        
        parentCollectionId
    }

    suspend fun saveAsCollection(
        response: AiCollectionResponse,
        overrideName: String? = null
    ): String = withContext(Dispatchers.IO) { // Return the first setId
        val collectionId = UUID.randomUUID().toString()
        var collectionName = overrideName ?: response.collectionTitle
        
        // Ensure collection name is unique to prevent merging with existing collections
        var counter = 1
        var uniqueName = collectionName
        while (collectionDao.getStudyCollectionByNameOnce(uniqueName) != null) {
            uniqueName = "$collectionName ($counter)"
            counter++
        }
        collectionName = uniqueName
        
        // 1. Create a new top-level Collection
        val collection = StudyCollection(
            collectionId = collectionId,
            name = collectionName,
            description = response.collectionDescription,
            isUserCreated = true,
            updatedAt = System.currentTimeMillis()
        )
        collectionDao.insertStudyCollections(listOf(collection))

        // 2. Create a set for each category
        val groupedQuestions = response.questions.groupBy { it.category.ifBlank { "General" } }
        var firstSetId: String? = null
        
        for ((categoryName, questionsInCategory) in groupedQuestions) {
            val setId = UUID.randomUUID().toString()
            if (firstSetId == null) firstSetId = setId
            
            val set = QuestionSet(
                setId = setId,
                title = categoryName,
                parentCollectionId = collectionId,
                description = "Imported questions for $collectionName",
                isUserCreated = true
            )
            questionDao.insertSet(set)
            saveQuestionsToSet(questionsInCategory, setId, collectionName)
        }

        collectionId
    }

    private suspend fun saveQuestionsToSet(questions: List<com.algorithmx.q_base.core.ai.brain.models.AiQuestion>, setId: String, collectionName: String) {
        questions.forEach { aiQ ->
            val questionId = UUID.randomUUID().toString()
            
            val question = Question(
                questionId = questionId,
                collection = collectionName, 
                category = aiQ.category.ifBlank { collectionName },
                tags = "AI Generated",
                questionType = aiQ.type,
                stem = aiQ.stem,
                isPinned = false
            )
            questionDao.insertQuestion(question)

            aiQ.options.forEach { aiOpt ->
                val option = QuestionOption(
                    questionId = questionId,
                    optionLetter = aiOpt.letter,
                    optionText = aiOpt.text,
                    optionExplanation = aiOpt.explanation
                )
                questionDao.insertOption(option)
            }

            val formattedCorrectAnswer = if (aiQ.type.uppercase() in listOf("MTF", "MCQ", "T/F", "MCQ1")) {
                val tokens = aiQ.answer.correctLetter.split(",").map { it.trim().uppercase() }
                if (tokens.all { it == "T" || it == "F" } && tokens.size == aiQ.options.size) {
                    val trueLetters = mutableListOf<String>()
                    tokens.forEachIndexed { index, token ->
                        if (token == "T") {
                            trueLetters.add(aiQ.options[index].letter)
                        }
                    }
                    trueLetters.joinToString(",")
                } else {
                    aiQ.answer.correctLetter
                }
            } else {
                aiQ.answer.correctLetter
            }

            val answer = Answer(
                questionId = questionId,
                correctAnswerString = formattedCorrectAnswer,
                generalExplanation = aiQ.answer.explanation
            )
            questionDao.insertAnswer(answer)

            val crossRef = SetQuestionCrossRef(
                setId = setId,
                questionId = questionId
            )
            questionDao.insertSetQuestionCrossRef(crossRef)
        }
    }

    suspend fun extractQuestionsFromText(
        text: String,
        collectionId: String,
        collectionName: String,
        difficulty: String = "Medium",
        types: List<String> = listOf("SBA"),
        customInstructions: String? = null
    ): Result<String> {
        val prompt = """
            Extract and format questions from the following text:
            ---
            $text
            ---
            
            Question Types: ${types.joinToString(", ")}
            Target Difficulty: $difficulty level questions.
            ${if (!customInstructions.isNullOrBlank()) "ADDITIONAL INSTRUCTIONS: $customInstructions" else ""}
            
            SPECIAL INSTRUCTIONS FOR QUESTION TYPES:
            CRITICAL for MTF (Multiple True False):
            - Treat each statement as an option. MUST have exactly 5 options.
            - You MUST randomly vary the number of True and False statements for each question between 1 and 4.
            - Do NOT use the exact same distribution or predictable patterns (like 1 False and 4 True) for every question.
            - Randomize the positions of the True and False statements.
            - The "correctLetter" in "answer" MUST be a comma-separated string of "T" and "F" indicating the true/false status of each option in order.
            - The "explanation" field within EACH option must explicitly explain why that specific statement is True or False.
            
            For all other types (e.g., SBA, EMQ):
            - MUST have exactly 5 options (A, B, C, D, E).
            - The "correctLetter" should simply be the letter of the correct option (e.g., "A").
            
            Return ONLY a valid JSON object with this exact structure:
            {
              "collectionTitle": "...",
              "collectionDescription": "...",
              "questions": [
                {
                  "stem": "Question text here...",
                  "type": "SBA",
                  "category": "Broad sub-topic (e.g. Thermodynamics). MUST NOT be hyper-specific. Ensure at least 4-5 questions per category.",
                  "options": [
                    {"letter": "A", "text": "Option...", "explanation": "..."},
                    ...
                  ],
                  "answer": {
                    "correctLetter": "A",
                    "explanation": "Detailed explanation of why the correct option is right."
                  }
                }
              ]
            }
        """.trimIndent()

        return try {
                        val brainResult = aiBrainManager.askBrain(com.algorithmx.q_base.core.ai.brain.models.BrainTask.QUESTION_EXTRACTION, prompt)
            
            if (brainResult.isFailure) {
                return Result.failure(brainResult.exceptionOrNull() ?: Exception("Extraction AI call failed"))
            }

            val rawResponse = brainResult.getOrThrow()
            val jsonString = extractJsonFromResponse(rawResponse)
            
            // Validate JSON
            try {
                val response = json.decodeFromString<AiCollectionResponse>(jsonString)
                
                // Save to Cache instead of main DB
                val responseId = UUID.randomUUID().toString()
                aiResponseDao.insertResponse(AiResponseEntity(
                    responseId = responseId,
                    topic = "Extracted from text",
                    rawJson = jsonString
                ))
                
                Result.success(responseId)
            } catch (e: Exception) {
                Log.e(TAG, "Extraction JSON Parsing failed. Raw: $rawResponse")
                Result.failure(Exception("AI extraction returned invalid format: ${e.message}"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Extraction failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun promoteAiResponseToDatabase(
        responseId: String,
        targetCollectionId: String? = null,
        targetCollectionName: String? = null,
        overrideName: String? = null
    ): Result<String> = withContext(Dispatchers.IO) { // Return setId
        try {
            val aiResponse = aiResponseDao.getResponseById(responseId) 
                ?: return@withContext Result.failure(Exception("AI Response not found"))
            
            val response = json.decodeFromString<AiCollectionResponse>(aiResponse.rawJson)
            
            val setId = if (targetCollectionId != null && targetCollectionName != null) {
                saveAsSet(response, targetCollectionId, targetCollectionName)
            } else {
                saveAsCollection(response, overrideName)
            }
            
            // Mark as promoted
            aiResponseDao.updateResponse(aiResponse.copy(isPromoted = true))
            
            Result.success(setId)

        } catch (e: Exception) {
            Log.e(TAG, "Promotion failed: ${e.message}")
            Result.failure(e)
        }
    }

    suspend fun assistQuestionEditing(stem: String, options: String = "", context: String = ""): Result<String> {
        val prompt = """
            Assist in creating a question.
            Stem: ${if (stem.isBlank()) "[Empty]" else stem}
            Options so far: ${if (options.isBlank()) "[None]" else options}
            Context/Topic: $context
            
            Based on the above, suggest improvements for the stem and provide 5 plausible options (A-E) with high quality explanations.
            Format your response as a helpful AI assistant.
        """.trimIndent()
        
        return aiBrainManager.askBrain(com.algorithmx.q_base.core.ai.brain.models.BrainTask.EDIT_ASSISTANT, prompt)
    }

    suspend fun getAiAssistance(prompt: String): Result<String> {
        return aiBrainManager.askBrain(com.algorithmx.q_base.core.ai.brain.models.BrainTask.CHAT_BOT, prompt)
    }

    suspend fun getAiResponseById(responseId: String): AiResponseEntity? {
        return aiResponseDao.getResponseById(responseId)
    }

    private fun extractJsonFromResponse(response: String): String {
        val startIndex = response.indexOf("{")
        val endIndex = response.lastIndexOf("}")
        if (startIndex != -1 && endIndex != -1 && endIndex > startIndex) {
            return response.substring(startIndex, endIndex + 1)
        }
        return response
    }
}