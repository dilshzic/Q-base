package com.algorithmx.q_base.core.designsystem.components.question.pipeline

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.algorithmx.q_base.core.ai.agent.Agent
import com.algorithmx.q_base.core.ai.agent.implementations.DeepThinkAgent
import com.algorithmx.q_base.core.ai.agent.implementations.ResourceAgent
import com.algorithmx.q_base.core.ai.agent.implementations.ResourceReaderAgent
import com.algorithmx.q_base.core.ai.agent.models.DeepThinkData
import com.algorithmx.q_base.data.collections.Answer
import com.algorithmx.q_base.data.collections.CollectionDao
import com.algorithmx.q_base.data.collections.CollectionResourceDao
import com.algorithmx.q_base.data.collections.Question
import com.algorithmx.q_base.data.collections.QuestionDao
import com.algorithmx.q_base.data.collections.mergeHierarchicalResources
import com.algorithmx.q_base.data.collections.QuestionResourceCrossRef
import com.algorithmx.q_base.data.collections.ResourceType
import com.algorithmx.q_base.data.collections.LinkedResourceResponse
import com.algorithmx.q_base.data.collections.TocNode
import com.algorithmx.q_base.data.collections.flattenToc
import com.algorithmx.q_base.data.collections.MergedResourceWithSections
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import javax.inject.Inject

@HiltViewModel
class QuestionPipelineViewModel @Inject constructor(
    private val questionDao: QuestionDao,
    private val collectionDao: CollectionDao,
    private val collectionResourceDao: CollectionResourceDao,
    private val resourceAgent: ResourceAgent,
    private val resourceReaderAgent: ResourceReaderAgent,
    private val deepThinkAgent: DeepThinkAgent
) : ViewModel() {

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    // --- Unified Status & Logging ---
    private val _status = MutableStateFlow<PipelineStatus>(PipelineStatus.Idle)
    val status: StateFlow<PipelineStatus> = _status.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _logEntries = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val _logVersion = MutableStateFlow(0)
    val logVersion: StateFlow<Int> = _logVersion.asStateFlow()

    private var extractedResourceIndex: Int? = null
    private var extractedPageIndex: Int? = null

    fun getLogEntries(): List<String> = _logEntries.toList()

    private fun appendLog(log: String) {
        _logEntries.add(log)
        _logVersion.value = _logEntries.size
    }

    fun clearLogs() {
        _logEntries.clear()
        _logVersion.value = 0
    }

    fun clearError() {
        _error.value = null
    }

    // --- State Variables for specific pipelines ---
    
    // Deep Think
    private val _deepThinkData = MutableStateFlow<DeepThinkData?>(null)
    val deepThinkData: StateFlow<DeepThinkData?> = _deepThinkData.asStateFlow()

    private val _isPushing = MutableStateFlow(false)
    val isPushing: StateFlow<Boolean> = _isPushing.asStateFlow()

    private val _pushSuccess = MutableStateFlow(false)
    val pushSuccess: StateFlow<Boolean> = _pushSuccess.asStateFlow()

    // Resource Linker
    private val _linkingQuestionId = MutableStateFlow<String?>(null)
    val linkingQuestionId: StateFlow<String?> = _linkingQuestionId.asStateFlow()

    private val _isReadingAnswer = MutableStateFlow(false)
    val isReadingAnswer: StateFlow<Boolean> = _isReadingAnswer.asStateFlow()

    private val _extractedAnswer = MutableStateFlow<String?>(null)
    val extractedAnswer: StateFlow<String?> = _extractedAnswer.asStateFlow()

    fun getLinkedResourcesFlow(questionId: String): Flow<List<MergedResourceWithSections>> {
        return questionDao.getResourcesForQuestion(questionId)
            .map { list -> list.mergeHierarchicalResources() }
            .catch { e -> _error.value = e.message }
    }

    fun getStoredAnswer(questionId: String): Flow<Answer?> {
        return questionDao.getAnswerForQuestion(questionId)
    }

    fun getStoredOptions(questionId: String): Flow<List<com.algorithmx.q_base.data.collections.QuestionOption>> {
        return questionDao.getOptionsForQuestion(questionId)
    }


    // --- Generic AI Executor ---
    private suspend inline fun <reified T> executeWithRetry(
        agent: Agent,
        prompt: String,
        fallbackModel: String? = null,
        crossinline extractJson: (String) -> String,
        crossinline onRawResponse: (String) -> Unit = {}
    ): T? {
        var attempt = 1
        var lastException: Exception? = null
        while (attempt <= 3) {
            val modelOverride = when (attempt) {
                2 -> fallbackModel
                3 -> "gemini-3.1-flash-lite"
                else -> null
            }
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                agent.processAutonomousTask(prompt, fallbackModelOverride = modelOverride)
            }
            
            if (result.isSuccess) {
                val rawResult = result.getOrThrow()
                onRawResponse(rawResult)
                val jsonStr = extractJson(rawResult)
                try {
                    return jsonParser.decodeFromString<T>(jsonStr)
                } catch (e: Exception) {
                    appendLog("[WARN] JSON parse failed (attempt $attempt): ${e.message}")
                    lastException = e
                }
            } else {
                val ex = result.exceptionOrNull()
                val details = ex?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "Unknown error"
                appendLog("[WARN] AI call failed (attempt $attempt): $details")
                lastException = Exception(details, ex)
            }
            attempt++
        }
        throw lastException ?: Exception("Task failed after retries")
    }

    // --- DEEP THINK LOGIC ---
    fun runDeepThink(question: Question) {
        viewModelScope.launch {
            clearLogs()
            appendLog("[Deep Think] Starting analysis for question...")
            _status.value = PipelineStatus.Running("Analyzing deeply...")
            _error.value = null
            _deepThinkData.value = null
            _pushSuccess.value = false

            try {
                val opts = questionDao.getOptionsForQuestionOnce(question.questionId)
                val ans = questionDao.getAnswerForQuestionOnce(question.questionId)
                
                val contextBuilder = StringBuilder()
                contextBuilder.appendLine("Question Type: ${question.questionType ?: "SBA (Single Best Answer)"}")
                contextBuilder.appendLine("Question: ${question.stem}")
                if (opts.isNotEmpty()) {
                    contextBuilder.appendLine("Options:")
                    opts.forEach { opt -> 
                        contextBuilder.appendLine("${opt.optionLetter}: ${opt.optionText} - Explanation: ${opt.optionExplanation ?: "None"}")
                    }
                }
                
                if (ans?.generalExplanation != null) {
                    contextBuilder.appendLine("General explanation:")
                    contextBuilder.appendLine(ans.generalExplanation)
                }
                
                val isMtf = question.questionType == "MTF" || question.questionType?.contains("True/False", ignoreCase = true) == true
                
                contextBuilder.appendLine("""
                    Your task is to act as an expert medical/academic tutor. Review the current explanations and deeply analyze the question.
                    Please generate a vastly improved, comprehensive, and highly detailed general explanation and individual option explanations.
                    Correct any mistakes in the current explanations and expand upon them.
                    
                    Return a single JSON object with the following structure exactly (do not include any comments in the JSON):
                    {
                      "generalExplanation": "A detailed explanation synthesizing all the evidence and logically reasoning out the correct answer.",
                      "finalAnswer": "${if (isMtf) "A: True, B: False, C: True" else "A"}",
                      "options": [
                        {"optionLetter": "A", "explanation": "Why this option is correct or incorrect..."}
                      ]
                    }
                    For 'finalAnswer', provide ${if (isMtf) "the True/False status for each option" else "the correct option letter based on your reasoning (e.g. A, B, C, D, E)"}. Leave null if you are not sure.
                """.trimIndent())
                
                val prompt = contextBuilder.toString()
                appendLog("[Deep Think] Calling AI...")
                val parsedData = executeWithRetry<DeepThinkData>(
                    agent = deepThinkAgent,
                    prompt = prompt,
                    extractJson = { raw ->
                        val start = raw.indexOf('{')
                        val end = raw.lastIndexOf('}')
                        if (start != -1 && end != -1 && end > start) raw.substring(start, end + 1) else raw
                    },
                    onRawResponse = { raw ->
                        appendLog("--- Deep Think AI Response ---\n$raw\n")
                    }
                ) ?: throw Exception("Failed to parse Deep Think JSON")
                
                _deepThinkData.value = parsedData
                appendLog("[Deep Think] Analysis complete.")
                _status.value = PipelineStatus.Success("Deep Think Analysis Complete")
            } catch (e: Exception) {
                _error.value = "Error: " + e.message
                appendLog("[ERROR] Deep Think failed: ${e.message}")
                _status.value = PipelineStatus.Idle
            }
        }
    }

    fun pushDeepThinkToDatabase(questionId: String) {
        val data = _deepThinkData.value ?: return
        viewModelScope.launch {
            _isPushing.value = true
            _status.value = PipelineStatus.Running("Pushing explanations to database...")
            try {
                val finalAnswer = data.finalAnswer ?: if (data.generalExplanation.contains(Regex("Therefore, the correct answer is [A-E]", RegexOption.IGNORE_CASE))) {
                    Regex("Therefore, the correct answer is ([A-E])", RegexOption.IGNORE_CASE).find(data.generalExplanation)?.groups?.get(1)?.value
                } else null

                val ans = questionDao.getAnswerForQuestionOnce(questionId)
                if (ans != null) {
                    questionDao.insertAnswer(ans.copy(
                        generalExplanation = data.generalExplanation,
                        correctAnswerString = finalAnswer ?: ans.correctAnswerString
                    ))
                } else {
                    questionDao.insertAnswer(
                        Answer(
                            questionId = questionId,
                            correctAnswerString = data.finalAnswer,
                            generalExplanation = data.generalExplanation
                        )
                    )
                }

                val opts = questionDao.getOptionsForQuestionOnce(questionId)
                val updatedOpts = opts.map { opt ->
                    val newExpl = data.options.find { it.optionLetter.equals(opt.optionLetter, ignoreCase = true) }?.explanation
                    if (newExpl != null) opt.copy(optionExplanation = newExpl) else opt
                }
                if (updatedOpts.isNotEmpty()) questionDao.insertOptions(updatedOpts)

                _pushSuccess.value = true
                appendLog("[Deep Think] Explanations saved to database.")
                _status.value = PipelineStatus.Success("Explanations saved to database.")
            } catch (e: Exception) {
                _error.value = "Failed to save: ${e.message}"
                appendLog("[ERROR] Failed to save: ${e.message}")
                _status.value = PipelineStatus.Idle
            } finally {
                _isPushing.value = false
            }
        }
    }


    // --- RESOURCE LINKER LOGIC ---
    fun findAnswersInResources(question: Question) {
        viewModelScope.launch {
            clearLogs()
            _error.value = null
            _deepThinkData.value = null
            _extractedAnswer.value = null
            _linkingQuestionId.value = question.questionId

            try {
                var allHierarchicalResources = questionDao.getResourcesForQuestionOnce(question.questionId).mergeHierarchicalResources()
                var linkedResources = allHierarchicalResources.filter { it.primaryLevel == "SET" }
                val setId = questionDao.getSetIdForQuestion(question.questionId)

                // Phase 1: Set Linking Fallback
                if (linkedResources.isEmpty() && setId != null) {
                    val count = collectionDao.getLinkedResourceCountForSet(setId)
                    if (count == 0) {
                        _status.value = PipelineStatus.Running("Analyzing collection and generating Set context...")
                        appendLog("[Set-Link] No SET links found. Starting intelligent Subcollection resource linking...")
                        
                        val collectionName = question.collection ?: throw Exception("Question has no collection")
                        val collection = collectionDao.getStudyCollectionByNameOnce(collectionName) ?: throw Exception("Collection not found")
                        val set = questionDao.getSetWithContent(setId)?.set ?: throw Exception("Set not found")

                        // Phase 1A: Generate Context if missing
                        var currentSetContext = set.subcollectionContext
                        if (currentSetContext.isNullOrBlank()) {
                            appendLog("[Set-Link] Generating context for Subcollection...")
                            val questions = collectionDao.getQuestionsForSetOnce(setId)
                            val setsContextPromptBuilder = StringBuilder("Analyze the following questions grouped by Subcollection (Set).\n")
                            setsContextPromptBuilder.append("For each Set, summarize the core topics, areas, and concepts being tested into a concise 'Context of subcollection'.\n")
                            setsContextPromptBuilder.append("Return ONLY a JSON object mapping the Set ID to its Context string.\n\n")
                            setsContextPromptBuilder.append("Set ID: ${setId}\n")
                            questions.forEach { q -> setsContextPromptBuilder.append("- ${q.stem}\n") }
                            
                            val summaryResponse = resourceAgent.processAutonomousTask(setsContextPromptBuilder.toString()).getOrNull()
                            if (summaryResponse != null) {
                                val start = summaryResponse.indexOf('{')
                                val end = summaryResponse.lastIndexOf('}')
                                if (start != -1 && end != -1 && end > start) {
                                    val jsonToParse = summaryResponse.substring(start, end + 1)
                                    val contextMap = jsonParser.decodeFromString<Map<String, String>>(jsonToParse)
                                    currentSetContext = contextMap[setId]
                                    if (!currentSetContext.isNullOrBlank()) {
                                        collectionDao.updateQuestionSetContext(setId, currentSetContext!!)
                                    }
                                }
                            }
                        }

                        // Phase 1B: Link Resources to Set
                        val allResources = collectionResourceDao.getResourcesByCollectionIdOnce(collection.collectionId)
                        if (allResources.isNotEmpty()) {
                            val resourcesListStr = allResources.joinToString(separator = "\n\n") { res ->
                                val tocStr = if (res.toc != null) {
                                    try {
                                        val tocNodes = jsonParser.decodeFromString<List<TocNode>>(res.toc)
                                        val flatToc = flattenToc(tocNodes)
                                        val joinedToc = flatToc.joinToString("\n  ") { "- $it" }
                                        if (joinedToc.isNotEmpty()) "\nENTIRE TOC:\n  $joinedToc" else ""
                                    } catch (e: Exception) { "" }
                                } else ""
                                "Resource ID: ${res.id}\nName: ${res.name}\nType: ${res.type}$tocStr"
                            }

                            val contextStr = if (!currentSetContext.isNullOrBlank()) " [Context of Subcollection: ${currentSetContext}]" else ""
                            val setStr = "- ID: ${set.setId}, Name: ${set.title}$contextStr"
                            
                            val prompt = """
                                Here is a Subcollection (Set) for a medical exam collection:
                                $setStr
                                
                                Here are the available resources and their ENTIRE Table of Contents:
                                $resourcesListStr
                                
                                Your task is to link the most relevant sections of these resources to THIS SPECIFIC Subcollection.
                                CRITICAL INSTRUCTIONS:
                                - Ensure that the linking covers MOST of the topics/questions in the Context of Subcollection.
                                - Choose the specificity of your sections wisely based on the breadth of the Context:
                                    * If the Context is highly specific (e.g., mostly Acute Myocardial Infarction), select the deep, specific section (e.g., AMI).
                                    * If the Context covers a broad area (e.g., several Cardiology subjects), select the broader parent section (e.g., Cardiology) instead of listing multiple small subsections.
                                - You MUST return the EXACT section title as it appears in the TOC (without the page number part).
                                - Limit to a MAXIMUM of 5 highly relevant resources for this Subcollection.
                                - Minimize the number of sections per resource! 1 to 3 sections is most appropriate. Do NOT exceed a MAXIMUM of 5 sections per resource.
                                - SORT the resources and their sections in your JSON array in descending order of relevance to the questions/context and the breadth of the area they cover.
                                - If a resource is relevant but has no TOC, provide an empty array for "sections" to link the whole document.
                                
                                Return a JSON array of objects representing the relevant resources.
                                Each object must have this exact structure:
                                {
                                  "resourceId": "123",
                                  "sections": [{"title": "Chapter 1 > Section 1.2", "pageIndex": 5}]
                                }
                            """.trimIndent()
                            
                            _status.value = PipelineStatus.Running("Linking optimal resources to Subcollection...")
                            val parsedRes = executeWithRetry<List<LinkedResourceResponse>>(
                                agent = resourceAgent,
                                prompt = prompt,
                                extractJson = { raw ->
                                    val start = raw.indexOf('[')
                                    val end = raw.lastIndexOf(']')
                                    if (start != -1 && end != -1 && end > start) raw.substring(start, end + 1) else raw
                                }
                            )
                            
                            if (parsedRes != null) {
                                var globalOrderIndex = 0
                                parsedRes.forEach { res ->
                                    val sectionsJson = if (res.sections.isNotEmpty()) com.google.gson.Gson().toJson(res.sections) else null
                                    collectionDao.insertSetResourceCrossRef(
                                        com.algorithmx.q_base.data.collections.SetResourceCrossRef(setId, res.resourceId, sectionsJson, globalOrderIndex++)
                                    )
                                }
                            }
                        }
                        
                        kotlinx.coroutines.delay(1000)
                        allHierarchicalResources = questionDao.getResourcesForQuestionOnce(question.questionId).mergeHierarchicalResources()
                        linkedResources = allHierarchicalResources.filter { it.primaryLevel == "SET" }
                    }
                }

                // If still empty after Set link attempt, fallback to whatever is there
                if (linkedResources.isEmpty()) {
                    linkedResources = allHierarchicalResources.filter { it.primaryLevel == "QUESTION" || it.primaryLevel == "SET" }
                }

                if (linkedResources.isNotEmpty()) {
                    _isReadingAnswer.value = true
                    _extractedAnswer.value = null
                    appendLog("[Find Answer] Starting reading resources...")
                    var foundAnswer: String? = null

                    for ((index, linkedResource) in linkedResources.withIndex()) {
                        val resource = linkedResource.resource
                        if (resource.type != ResourceType.PDF) continue
                        
                        val sectionsList = linkedResource.parsedSections
                        val targetSectionTitle = sectionsList.firstOrNull()?.title
                        val targetPageIndex = sectionsList.firstOrNull()?.pageIndex

                        val sectionDesc = when {
                            !targetSectionTitle.isNullOrBlank() -> " Section '$targetSectionTitle'"
                            targetPageIndex != null -> " near Page $targetPageIndex"
                            else -> ""
                        }
                        
                        val msg = "I am reading '${resource.name}'$sectionDesc (${index + 1}/${linkedResources.size})..."
                        _status.value = PipelineStatus.Running(msg)
                        appendLog("[Find Answer] $msg")

                        val result = resourceReaderAgent.findAnswerInResource(
                            questionStem = question.stem,
                            resourceUri = android.net.Uri.parse(resource.uri),
                            targetSectionTitle = targetSectionTitle,
                            targetPageIndex = targetPageIndex
                        ) { msg ->
                            _status.value = PipelineStatus.Running(msg)
                            appendLog(msg)
                        }

                        if (result.isSuccess) {
                            val answer = result.getOrNull()?.trim()
                            if (answer != null) {
                                appendLog("--- Extracted Answer from ${resource.name} ---\n$answer\n")
                            }
                            
                            if (answer != null && !answer.equals("Not found", ignoreCase = true) && !answer.equals("Not found.", ignoreCase = true)) {
                                foundAnswer = answer
                                // NOTE: We do not strip PAGE here, we let runDeepThink handle extracting the references.
                                break
                            }
                        }
                    }

                    if (foundAnswer != null) {
                        _extractedAnswer.value = foundAnswer
                        runDeepThink(question)
                    } else {
                        _extractedAnswer.value = "Not found in Set-level resources."
                        val msg = "I couldn't find the answer in the broad Set-level resources. What would you like me to do?"
                        appendLog(msg)
                        _status.value = PipelineStatus.AskFurtherAction(msg)
                    }
                } else {
                    _status.value = PipelineStatus.AskFurtherAction("No Set resources to search in.")
                }
            } catch (e: Exception) {
                _error.value = e.message ?: "Failed to find answers."
                appendLog("[ERROR] Pipeline failed: ${e.message}")
                _status.value = PipelineStatus.Idle
            } finally {
                _linkingQuestionId.value = null
                _isReadingAnswer.value = false
            }
        }
    }

    fun findFurtherInResources(question: Question) {
        viewModelScope.launch {
            _error.value = null
            _deepThinkData.value = null
            _extractedAnswer.value = null
            _linkingQuestionId.value = question.questionId
            
            appendLog("[Find Further] Starting Question-specific resource linking...")
            _status.value = PipelineStatus.Running("Analyzing entire TOCs specifically for this question...")
            
            try {
                val collectionName = question.collection ?: throw Exception("Question has no collection")
                val collection = collectionDao.getStudyCollectionByNameOnce(collectionName) ?: throw Exception("Collection not found")
                val allResources = collectionResourceDao.getResourcesByCollectionIdOnce(collection.collectionId)
                
                if (allResources.isEmpty()) {
                    throw Exception("No resources available in this collection to link.")
                }

                val chunkedResources = allResources.chunked(25)
                val allParsedRes = mutableListOf<LinkedResourceResponse>()
                
                val results = kotlinx.coroutines.coroutineScope {
                    val deferredResults = chunkedResources.mapIndexed { chunkIndex, chunk ->
                        async {
                            val resourcesListStr = chunk.joinToString(separator = "\n") { 
                                val tocStr = if (it.toc != null) {
                                    try {
                                        val tocNodes = jsonParser.decodeFromString<List<TocNode>>(it.toc)
                                        val flat = flattenToc(tocNodes)
                                        if (flat.isNotEmpty()) ", TOC:\n  ${flat.joinToString("\n  ")}" else ""
                                    } catch (e: Exception) {
                                        ", TOC: ${it.toc}"
                                    }
                                } else ""
                                "- ID: ${it.id}, Name: ${it.name}, Type: ${it.type}$tocStr"
                            }.take(50000)
                            
                            val prompt = """
                                Question: ${question.stem}
                                
                                Here is a list of available resources in this collection (some with Table of Contents):
                                $resourcesListStr
                                
                                Identify which of these resources might contain the answer to THIS SPECIFIC QUESTION.
                                Focus on the resource name and the Table of Contents (TOC) if available.
                                
                                Return a JSON array of objects representing the relevant resources, sorted by relevance (most relevant first).
                                Each object must have this exact structure:
                                {
                                  "resourceId": "123",
                                  "sections": [{"title": "Chapter 1 > Section 1.2", "pageIndex": 5}]
                                }
                                
                                If a resource is relevant but has no specific sections or TOC, provide an empty array for "sections".
                                If none of the resources are relevant, return an empty array [].
                            """.trimIndent()

                            appendLog("[Find Further] Calling AI for Batch ${chunkIndex + 1}/${chunkedResources.size}...")
                            try {
                                executeWithRetry<List<LinkedResourceResponse>>(
                                    agent = resourceAgent,
                                    prompt = prompt,
                                    extractJson = { raw ->
                                        val start = raw.indexOf('[')
                                        val end = raw.lastIndexOf(']')
                                        if (start != -1 && end != -1 && end > start) raw.substring(start, end + 1) else raw
                                    },
                                    onRawResponse = { raw ->
                                        _status.value = PipelineStatus.Running("Analyzing resources (Batch ${chunkIndex + 1}/${chunkedResources.size})...")
                                        appendLog("--- Question Resource Linking Batch ${chunkIndex + 1} ---\n$raw\n")
                                    }
                                )
                            } catch (e: Exception) {
                                appendLog("[ERROR] Batch ${chunkIndex + 1} failed: ${e.message}")
                                null
                            }
                        }
                    }
                    deferredResults.awaitAll()
                }

                results.filterNotNull().forEach { allParsedRes.addAll(it) }

                questionDao.deleteQuestionResourceCrossRefsForQuestion(question.questionId)
                
                allParsedRes.forEachIndexed { index, res ->
                    val sectionsJson = if (res.sections.isNotEmpty()) com.google.gson.Gson().toJson(res.sections) else null
                    questionDao.insertQuestionResourceCrossRef(
                        QuestionResourceCrossRef(question.questionId, res.resourceId, sectionsJson, orderIndex = index)
                    )
                }
                appendLog("[Find Further] Question-level Link logic complete.")
                
                kotlinx.coroutines.delay(1000)
                val allHierarchicalResources = questionDao.getResourcesForQuestionOnce(question.questionId).mergeHierarchicalResources()
                val questionLinkedResources = allHierarchicalResources.filter { it.primaryLevel == "QUESTION" }

                if (questionLinkedResources.isNotEmpty()) {
                    _isReadingAnswer.value = true
                    _extractedAnswer.value = null
                    appendLog("[Find Further] Starting reading Question-level resources...")
                    var foundAnswer: String? = null

                    for ((index, linkedResource) in questionLinkedResources.withIndex()) {
                        val resource = linkedResource.resource
                        if (resource.type != ResourceType.PDF) continue
                        
                        val sectionsList = linkedResource.parsedSections
                        val targetSectionTitle = sectionsList.firstOrNull()?.title
                        val targetPageIndex = sectionsList.firstOrNull()?.pageIndex

                        val sectionDesc = when {
                            !targetSectionTitle.isNullOrBlank() -> " Section '$targetSectionTitle'"
                            targetPageIndex != null -> " near Page $targetPageIndex"
                            else -> ""
                        }
                        
                        val msg = "I am reading '${resource.name}'$sectionDesc (${index + 1}/${questionLinkedResources.size})..."
                        _status.value = PipelineStatus.Running(msg)
                        appendLog("[Find Further] $msg")

                        val result = resourceReaderAgent.findAnswerInResource(
                            questionStem = question.stem,
                            resourceUri = android.net.Uri.parse(resource.uri),
                            targetSectionTitle = targetSectionTitle,
                            targetPageIndex = targetPageIndex
                        ) { msg ->
                            _status.value = PipelineStatus.Running(msg)
                            appendLog(msg)
                        }

                        if (result.isSuccess) {
                            val answer = result.getOrNull()?.trim()
                            if (answer != null) {
                                appendLog("--- Extracted Answer from ${resource.name} ---\n$answer\n")
                            }
                            
                            if (answer != null && !answer.equals("Not found", ignoreCase = true) && !answer.equals("Not found.", ignoreCase = true)) {
                                foundAnswer = answer
                                break
                            }
                        }
                    }

                    if (foundAnswer != null) {
                        _extractedAnswer.value = foundAnswer
                        runDeepThink(question)
                    } else {
                        appendLog("[Find Further] Still not found. Falling back to Deep Think automatically.")
                        _extractedAnswer.value = "Not found in resources. Using AI Reasoning."
                        runDeepThink(question)
                    }
                } else {
                    appendLog("[Find Further] No relevant resources found for this question. Falling back to Deep Think.")
                    _extractedAnswer.value = "No resources relevant. Using AI Reasoning."
                    runDeepThink(question)
                }

            } catch (e: Exception) {
                _error.value = e.message ?: "Unknown error"
                appendLog("[ERROR] Find Further failed: ${e.message}")
                _status.value = PipelineStatus.Idle
            } finally {
                _linkingQuestionId.value = null
                _isReadingAnswer.value = false
            }
        }
    }

    // --- FULL AUTONOMOUS PIPELINE LOGIC ---
    fun runFullPipeline(question: Question) {
        viewModelScope.launch {
            clearLogs()
            _status.value = PipelineStatus.Running("Finding resources...")
            _error.value = null
            _deepThinkData.value = null
            _extractedAnswer.value = null

            try {
                appendLog("I started with gemini-3.1-flash-lite. Let's see if there are any linked resources...")
                var allHierarchicalResources = questionDao.getResourcesForQuestionOnce(question.questionId).mergeHierarchicalResources()
                var linkedResources = allHierarchicalResources.filter { it.primaryLevel == "QUESTION" || it.primaryLevel == "SET" }
                if (linkedResources.isNotEmpty()) {
                    appendLog("Resources are already linked (at ${linkedResources.first().primaryLevel} level). Found ${linkedResources.size} resources.")
                }

                if (linkedResources.isEmpty()) {
                    appendLog("No SET/QUESTION links found. I'll search the collection to find relevant ones...")
                    _status.value = PipelineStatus.Running("Analyzing resource names and TOCs...")
                    val collectionName = question.collection ?: throw Exception("Question has no collection")
                    val collection = collectionDao.getStudyCollectionByNameOnce(collectionName) ?: throw Exception("Collection not found")
                    val allResources = collectionResourceDao.getResourcesByCollectionIdOnce(collection.collectionId)
                    
                    if (allResources.isNotEmpty()) {
                        try {
                            val chunkedResources = allResources.chunked(25)
                            val allParsedRes = mutableListOf<LinkedResourceResponse>()
                            
                            val results = kotlinx.coroutines.coroutineScope {
                                val deferredResults = chunkedResources.mapIndexed { chunkIndex, chunk ->
                                    async {
                                        val resourcesListStr = chunk.joinToString(separator = "\n") { 
                                            val tocStr = if (it.toc != null) {
                                                try {
                                                    val tocNodes = jsonParser.decodeFromString<List<TocNode>>(it.toc)
                                                    val flat = flattenToc(tocNodes)
                                                    if (flat.isNotEmpty()) ", TOC:\n  ${flat.joinToString("\n  ")}" else ""
                                                } catch (e: Exception) {
                                                    ", TOC: ${it.toc}"
                                                }
                                            } else ""
                                            "- ID: ${it.id}, Name: ${it.name}, Type: ${it.type}$tocStr"
                                        }.take(50000)
                                        
                                        val prompt = """
                                            Question: ${question.stem}
                                            
                                            Here is a list of available resources in this collection (some with Table of Contents):
                                            $resourcesListStr
                                            
                                            Identify which of these resources might contain the answer.
                                            Focus on the resource name and the Table of Contents (TOC) if available.
                                            
                                            Return a JSON array of objects representing the relevant resources, sorted by relevance (most relevant first).
                                            Each object must have this exact structure:
                                            {
                                              "resourceId": "123",
                                              "sections": [{"title": "Chapter 1 > Section 1.2", "pageIndex": 5}]
                                            }
                                            
                                            If a resource is relevant but has no specific sections or TOC, provide an empty array for "sections".
                                            If none of the resources are relevant, return an empty array [].
                                        """.trimIndent()
                                        
                                        appendLog("[Step 2] Calling AI for Batch ${chunkIndex + 1}/${chunkedResources.size}...")
                                        try {
                                            executeWithRetry<List<LinkedResourceResponse>>(
                                                agent = resourceAgent,
                                                prompt = prompt,
                                                extractJson = { raw ->
                                                    val start = raw.indexOf('[')
                                                    val end = raw.lastIndexOf(']')
                                                    if (start != -1 && end != -1 && end > start) raw.substring(start, end + 1) else raw
                                                },
                                                onRawResponse = { raw ->
                                                    _status.value = PipelineStatus.Running("Analyzing resource names and TOCs (Batch ${chunkIndex + 1}/${chunkedResources.size})...")
                                                    appendLog("--- Resource Linking Batch ${chunkIndex + 1} ---\n$raw\n")
                                                }
                                            )
                                        } catch (e: Exception) {
                                            appendLog("[Step 2] Batch ${chunkIndex + 1} failed: ${e.message}")
                                            null
                                        }
                                    }
                                }
                                deferredResults.awaitAll()
                            }
                            
                            results.filterNotNull().forEach { allParsedRes.addAll(it) }
                            
                            allParsedRes.forEachIndexed { index, res ->
                                val sectionsJson = if (res.sections.isNotEmpty()) com.google.gson.Gson().toJson(res.sections) else null
                                questionDao.insertQuestionResourceCrossRef(
                                    QuestionResourceCrossRef(question.questionId, res.resourceId, sectionsJson, orderIndex = index)
                                )
                            }
                            
                            _status.value = PipelineStatus.Running("Linked resources found. Updating UI...")
                            kotlinx.coroutines.delay(1000)
                            allHierarchicalResources = questionDao.getResourcesForQuestionOnce(question.questionId).mergeHierarchicalResources()
                            linkedResources = allHierarchicalResources.filter { it.primaryLevel == "QUESTION" || it.primaryLevel == "SET" }
                        } catch (e: Exception) {
                            appendLog("[ERROR] Resource linking failed: ${e.message} (Continuing with internal knowledge)")
                        }
                    }
                }

                appendLog("Okay, I will read through the ${linkedResources.size} resources to find the answer...")
                var foundAnswerText: String? = null
                extractedResourceIndex = null
                extractedPageIndex = null
                
                for ((index, linkedResource) in linkedResources.withIndex()) {
                    if (linkedResource.resource.type != ResourceType.PDF) continue
                    
                    val sections = linkedResource.parsedSections
                    val targetSectionTitle = sections.firstOrNull()?.title
                    val targetPageIndex = sections.firstOrNull()?.pageIndex

                    val sectionDesc = when {
                        !targetSectionTitle.isNullOrBlank() -> " Section '$targetSectionTitle'"
                        targetPageIndex != null -> " near Page $targetPageIndex"
                        else -> ""
                    }
                    
                    val msg = "I am reading '${linkedResource.resource.name}'$sectionDesc (${index + 1}/${linkedResources.size})"
                    appendLog("[Step 3] $msg")
                    _status.value = PipelineStatus.Running(msg)

                    val res = resourceReaderAgent.findAnswerInResource(
                        question.stem, 
                        Uri.parse(linkedResource.resource.uri), 
                        targetSectionTitle, 
                        targetPageIndex
                    ) { progressMsg ->
                        appendLog(progressMsg)
                    }
                    
                    if (res.isSuccess) {
                        val answer = res.getOrNull()?.trim()

                        if (answer != null) {
                            appendLog("--- Extracted Answer from ${linkedResource.resource.name} ---\n$answer\n")
                        }
                        kotlinx.coroutines.delay(2000)
                        
                        if (answer != null && !answer.equals("Not found", ignoreCase = true) && !answer.equals("Not found.", ignoreCase = true)) {
                            foundAnswerText = answer
                            _extractedAnswer.value = answer
                            extractedResourceIndex = index
                            extractedPageIndex = targetPageIndex ?: 0
                            break
                        }
                    }
                }

                if (foundAnswerText != null) {
                    appendLog("Awesome, I found an answer in the resources! Composing the final response...")
                    continueWithDeepThink(question, foundAnswerText)
                } else {
                    val msg = "Seems like I can't find an answer in the provided resources. Would you like me to use my internal knowledge (Deep Think) to answer?"
                    appendLog(msg)
                    _status.value = PipelineStatus.AskDeepThinkFallback(msg)
                }
            } catch (e: Exception) {
                val errMsg = "Pipeline crashed: ${e.javaClass.simpleName}: ${e.message}"
                appendLog("[FATAL] $errMsg")
                _error.value = errMsg
                _status.value = PipelineStatus.Idle
            }
        }
    }

    fun continueWithDeepThink(question: Question, extractedKnowledge: String? = null) {
        viewModelScope.launch {
            try {
                _status.value = PipelineStatus.Running("Composing structured answer...")
                val opts = questionDao.getOptionsForQuestionOnce(question.questionId)
                
                val contextBuilder = StringBuilder()
                contextBuilder.appendLine("Question Type: ${question.questionType ?: "SBA (Single Best Answer)"}")
                contextBuilder.appendLine("Question: ${question.stem}")
                if (opts.isNotEmpty()) {
                    contextBuilder.appendLine("Options:")
                    opts.forEach { opt -> contextBuilder.appendLine("${opt.optionLetter}: ${opt.optionText}") }
                }

                if (extractedKnowledge != null) {
                    contextBuilder.appendLine("Extracted Knowledge from PDF:")
                    contextBuilder.appendLine(extractedKnowledge)
                    contextBuilder.appendLine("Based ONLY on the Extracted Knowledge above, provide a structured explanation. When adding references, use 0 as the docIndex (e.g. [REF:0,PAGE:42]).")
                } else {
                    contextBuilder.appendLine("Answer not found in resources. Provide an explanation using your internal knowledge.")
                }
                
                val isMtf = question.questionType == "MTF" || question.questionType?.contains("True/False", ignoreCase = true) == true
                
                contextBuilder.appendLine("""
                    Return a single JSON object with the following structure exactly (do not include any comments in the JSON):
                    {
                      "generalExplanation": "A detailed explanation synthesizing all the evidence and logically reasoning out the correct answer. You must include references inline like [REF:0,PAGE:42] if evidence from a resource was used.",
                      "finalAnswer": "${if (isMtf) "A,C,E" else "A"}",
                      "options": [
                        {"optionLetter": "A", "explanation": "Why this option is correct or incorrect... (Include [REF:docIndex,PAGE:pageIndex] if applicable)"}
                      ]
                    }
                    For 'finalAnswer', provide ${if (isMtf) "a comma-separated list of ONLY the option letters that are True (e.g. A,C,E). If all are false, leave it empty" else "the single correct option letter based on your reasoning (e.g. A, B, C, D, E)"}. Leave null if you are not sure.
                """.trimIndent())

                val finalPrompt = contextBuilder.toString()
                try {
                    appendLog("Calling DeepThink AI (gemini-3.5-flash-lite) to format the answer...")
                    val parsedData = executeWithRetry<DeepThinkData>(
                        agent = deepThinkAgent,
                        prompt = finalPrompt,
                        extractJson = { raw ->
                            val start = raw.indexOf('{')
                            val end = raw.lastIndexOf('}')
                            if (start != -1 && end != -1 && end > start) raw.substring(start, end + 1) else raw
                        },
                        onRawResponse = { raw ->
                            _status.value = PipelineStatus.Running("Composing structured answer...")
                            appendLog("--- Final Composed Answer ---\n$raw\n")
                        }
                    ) ?: throw Exception("Failed to parse DeepThink data")

                    appendLog("✓ Answer composed successfully. Awaiting review.")
                    _status.value = PipelineStatus.AwaitingReview(parsedData)
                } catch (e: Exception) {
                    val errMsg = "Failed to compose answer: ${e.javaClass.simpleName}: ${e.message}"
                    appendLog("[ERROR] $errMsg")
                    _error.value = errMsg
                    _status.value = PipelineStatus.Idle
                }
            } catch (e: Exception) {
                val errMsg = "Pipeline crashed: ${e.javaClass.simpleName}: ${e.message}"
                appendLog("[FATAL] $errMsg")
                _error.value = errMsg
                _status.value = PipelineStatus.Idle
            }
        }
    }

    fun confirmPipelineUpdate(question: Question, parsedData: DeepThinkData) {
        viewModelScope.launch {
            try {
                _status.value = PipelineStatus.Running("Updating database...")
                val opts = questionDao.getOptionsForQuestionOnce(question.questionId)
                
                val finalAnswer = parsedData.finalAnswer ?: if (parsedData.generalExplanation.contains(Regex("Therefore, the correct answer is [A-E]", RegexOption.IGNORE_CASE))) {
                    Regex("Therefore, the correct answer is ([A-E])", RegexOption.IGNORE_CASE).find(parsedData.generalExplanation)?.groups?.get(1)?.value
                } else null
                
                val ans = questionDao.getAnswerForQuestionOnce(question.questionId)
                if (ans != null) {
                    questionDao.insertAnswer(ans.copy(
                        generalExplanation = parsedData.generalExplanation,
                        correctAnswerString = finalAnswer ?: ans.correctAnswerString
                    ))
                } else {
                    questionDao.insertAnswer(
                        Answer(
                            questionId = question.questionId,
                            correctAnswerString = finalAnswer,
                            generalExplanation = parsedData.generalExplanation
                        )
                    )
                }

                val updatedOpts = opts.map { opt ->
                    val newExpl = parsedData.options.find { it.optionLetter.equals(opt.optionLetter, ignoreCase = true) }?.explanation
                    var finalExpl = newExpl
                    if (finalExpl != null && extractedResourceIndex != null) {
                        val isMtf = question.questionType == "MTF" || question.questionType?.contains("True/False", ignoreCase = true) == true
                        val isCorrectSba = !isMtf && finalAnswer?.contains(opt.optionLetter, ignoreCase = true) == true
                        
                        if (isMtf || isCorrectSba) {
                            finalExpl += " [REF:${extractedResourceIndex},PAGE:${extractedPageIndex}]"
                        }
                    }
                    if (finalExpl != null) opt.copy(optionExplanation = finalExpl) else opt
                }
                if (updatedOpts.isNotEmpty()) questionDao.insertOptions(updatedOpts)

                _status.value = PipelineStatus.Success("Database updated successfully!")
            } catch (e: Exception) {
                _error.value = "Failed to update: ${e.message}"
                _status.value = PipelineStatus.AwaitingReview(parsedData)
            }
        }
    }
}

sealed class PipelineStatus {
    object Idle : PipelineStatus()
    data class Running(val message: String) : PipelineStatus()
    data class AskDeepThinkFallback(val message: String) : PipelineStatus()
    data class AskFurtherAction(val message: String) : PipelineStatus()
    data class AwaitingReview(val data: com.algorithmx.q_base.core.ai.agent.models.DeepThinkData) : PipelineStatus()
    data class Success(val message: String) : PipelineStatus()
}
