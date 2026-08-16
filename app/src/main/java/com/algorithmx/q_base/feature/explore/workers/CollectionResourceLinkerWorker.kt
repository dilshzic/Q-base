package com.algorithmx.q_base.feature.explore.workers

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.algorithmx.q_base.core.ai.agent.implementations.ResourceAgent
import com.algorithmx.q_base.data.collections.CollectionDao
import com.algorithmx.q_base.data.collections.CollectionResourceDao
import com.algorithmx.q_base.data.collections.QuestionDao
import com.algorithmx.q_base.data.collections.QuestionResourceCrossRef
import com.algorithmx.q_base.data.collections.SetResourceCrossRef
import com.algorithmx.q_base.data.collections.TocNode
import com.algorithmx.q_base.data.collections.flattenToc
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.algorithmx.q_base.data.collections.LinkedResourceResponse
import com.algorithmx.q_base.data.collections.LinkedSectionResponse

@HiltWorker
class CollectionResourceLinkerWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val collectionDao: CollectionDao,
    private val questionDao: QuestionDao,
    private val collectionResourceDao: CollectionResourceDao,
    private val resourceAgent: ResourceAgent
) : CoroutineWorker(appContext, workerParams) {

    private val jsonParser = Json { ignoreUnknownKeys = true }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID, 
                createNotification("Starting resource linker..."),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, createNotification("Starting resource linker..."))
        }
    }

    private fun createNotification(progressText: String): Notification {
        val channelId = "linker_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Resource Linker",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(appContext, channelId)
            .setContentTitle("Linking Resources")
            .setContentText(progressText)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setOngoing(true)
            .build()
    }

    private suspend fun updateNotification(text: String) {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID, 
                createNotification(text), 
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, createNotification(text))
        }
        setForeground(info)
        setProgress(androidx.work.workDataOf("progress_msg" to text))
    }

    override suspend fun doWork(): Result {
        val collectionId = inputData.getString(KEY_COLLECTION_ID) ?: return Result.failure()

        try {
            val userHint = inputData.getString("user_hint") ?: ""
            updateNotification("Fetching collection details...")
            
            val collection = collectionDao.getStudyCollectionByIdOnce(collectionId)
                ?: return Result.failure()
            
            // Delete old cross-refs and contexts before fetching sets so we start perfectly clean
            collectionDao.deleteSetResourceCrossRefsForCollection(collectionId)
            collectionDao.clearSubcollectionContextsForCollection(collectionId)
                
            val allSets = collectionDao.getSetsByStudyCollectionIdOnce(collectionId).toMutableList()
            if (allSets.isEmpty()) return Result.success()

            // Phase 1: Bulk generate Context of Subcollection for Sets missing it
            val setsMissingContext = allSets.filter { it.subcollectionContext.isNullOrBlank() }
            if (setsMissingContext.isNotEmpty()) {
                updateNotification("Analyzing context for ${setsMissingContext.size} sets in bulk...")
                
                val setsContextPromptBuilder = StringBuilder("Analyze the following questions grouped by Subcollection (Set).\n")
                setsContextPromptBuilder.append("For each Set, summarize the core topics, areas, and concepts being tested into a concise 'Context of subcollection'.\n")
                setsContextPromptBuilder.append("Return ONLY a JSON object mapping the Set ID to its Context string.\n\n")
                
                for (set in setsMissingContext) {
                    val questions = collectionDao.getQuestionsForSetOnce(set.setId)
                    if (questions.isNotEmpty()) {
                        setsContextPromptBuilder.append("Set ID: ${set.setId}\n")
                        questions.forEach { q ->
                            setsContextPromptBuilder.append("- ${q.stem}\n")
                        }
                        setsContextPromptBuilder.append("\n")
                    }
                }
                
                val contextPrompt = setsContextPromptBuilder.toString()
                val summaryResponse = resourceAgent.processAutonomousTask(contextPrompt).getOrNull()
                
                if (summaryResponse != null) {
                    try {
                        val start = summaryResponse.indexOf('{')
                        val end = summaryResponse.lastIndexOf('}')
                        if (start != -1 && end != -1 && end > start) {
                            val jsonToParse = summaryResponse.substring(start, end + 1)
                            val contextMap = jsonParser.decodeFromString<Map<String, String>>(jsonToParse)
                            
                            for ((setId, contextStr) in contextMap) {
                                if (contextStr.isNotBlank()) {
                                    collectionDao.updateQuestionSetContext(setId, contextStr)
                                    val index = allSets.indexOfFirst { it.setId == setId }
                                    if (index != -1) {
                                        allSets[index] = allSets[index].copy(subcollectionContext = contextStr)
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("ResourceLinker", "Failed to parse context JSON map", e)
                    }
                }
            }

            val allRawResources = collectionResourceDao.getResourcesByCollectionIdOnce(collectionId)
            if (allRawResources.isEmpty()) return Result.success()

            // Filter out orphaned (unreachable) resources and missing physical files
            val reachableIds = mutableSetOf<String>()
            var added: Boolean
            do {
                added = false
                for (res in allRawResources) {
                    if (!reachableIds.contains(res.id)) {
                        if (res.parentFolderId == null || reachableIds.contains(res.parentFolderId)) {
                            reachableIds.add(res.id)
                            added = true
                        }
                    }
                }
            } while (added)

            val resourcesToDelete = mutableListOf<com.algorithmx.q_base.data.collections.CollectionResource>()
            val validResources = mutableListOf<com.algorithmx.q_base.data.collections.CollectionResource>()

            for (res in allRawResources) {
                var isValid = true
                
                // Check 1: Is it orphaned?
                if (!reachableIds.contains(res.id)) {
                    isValid = false
                } 
                // Check 2: If it's a PDF, does the physical file still exist?
                else if (res.type == com.algorithmx.q_base.data.collections.ResourceType.PDF && res.uri != null) {
                    try {
                        val uri = android.net.Uri.parse(res.uri)
                        val docFile = androidx.documentfile.provider.DocumentFile.fromSingleUri(appContext, uri)
                        if (docFile == null || !docFile.exists()) {
                            isValid = false
                        }
                    } catch (e: Exception) {
                        isValid = false
                    }
                }

                if (isValid) {
                    validResources.add(res)
                } else {
                    resourcesToDelete.add(res)
                }
            }

            if (resourcesToDelete.isNotEmpty()) {
                updateNotification("Cleaning up ${resourcesToDelete.size} missing/orphaned resources...")
                for (res in resourcesToDelete) {
                    collectionResourceDao.deleteResource(res)
                }
            }

            val allResources = validResources.filter { it.type == com.algorithmx.q_base.data.collections.ResourceType.PDF }
            if (allResources.isEmpty()) return Result.success()

            updateNotification("Processing resources...")
            
            var globalOrderIndex = 0

            for (set in allSets) {
                updateNotification("Linking resources for set: ${set.title}")
                
                val parsedResponse = processResourceBatchForSet(set, allResources, userHint)
                
                // Insert the results for this Set
                if (parsedResponse != null) {
                    val validResourceIds = allResources.map { it.id }.toSet()
                    
                    parsedResponse.linkedResources.forEach { res ->
                        if (validResourceIds.contains(res.resourceId)) {
                            val sectionsJson = if (res.sections.isNotEmpty()) {
                                Json.encodeToString(
                                    kotlinx.serialization.serializer(),
                                    res.sections
                                )
                            } else null
                            
                            collectionDao.insertSetResourceCrossRef(
                                SetResourceCrossRef(
                                    setId = set.setId,
                                    resourceId = res.resourceId,
                                    linkedSections = sectionsJson,
                                    orderIndex = globalOrderIndex++
                                )
                            )
                        } else {
                            android.util.Log.w("ResourceLinker", "AI linked to non-existent resourceId: ${res.resourceId}")
                        }
                    }
                }
            }

            // Final notification
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val finalNotification = NotificationCompat.Builder(appContext, "linker_channel")
                .setContentTitle("Resource Linking Complete")
                .setContentText("Successfully linked resources for ${collection.name}")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setAutoCancel(true)
                .build()
            manager.notify(NOTIFICATION_ID + 1, finalNotification)

            return Result.success()

        } catch (e: Exception) {
            android.util.Log.e("ResourceLinker", "Worker failed with exception", e)
            e.printStackTrace()
            return Result.failure()
        }
    }

    private suspend fun processResourceBatchForSet(
        set: com.algorithmx.q_base.data.collections.QuestionSet,
        resources: List<com.algorithmx.q_base.data.collections.CollectionResource>,
        userHint: String
    ): BatchSetLinkResponse? {
        val resourcesListStr = resources.joinToString(separator = "\n\n") { res ->
            val tocStr = if (res.toc != null) {
                try {
                    val tocNodes = jsonParser.decodeFromString<List<TocNode>>(res.toc)
                    val flatToc = flattenToc(tocNodes)
                    val joinedToc = flatToc.joinToString("\n  ") { "- $it" }
                    if (joinedToc.isNotEmpty()) "\nENTIRE TOC:\n  $joinedToc" else ""
                } catch (e: Exception) {
                    ""
                }
            } else ""
            "Resource ID: ${res.id}\nName: ${res.name}\nType: ${res.type}$tocStr"
        }

        val context = if (!set.subcollectionContext.isNullOrBlank()) " [Context of Subcollection: ${set.subcollectionContext}]" else ""
        val setStr = "- ID: ${set.setId}, Name: ${set.title}$context"

        val hintStr = if (userHint.isNotBlank()) "User Hint on what to look for: $userHint" else ""

        val prompt = """
            Here is a Subcollection (Set) for a medical exam collection:
            $setStr
            
            Here are the available resources and their ENTIRE Table of Contents:
            $resourcesListStr
            
            $hintStr
            
            Your task is to link the most relevant sections of these resources to THIS SPECIFIC Subcollection.
            CRITICAL INSTRUCTIONS:
            - Ensure that the linking covers MOST of the topics/questions in the Context of Subcollection.
            - Choose the specificity of your sections wisely based on the breadth of the Context:
                * If the Context is highly specific (e.g., mostly Acute Myocardial Infarction), select the deep, specific section (e.g., AMI).
                * If the Context covers a broad area (e.g., several Cardiology subjects), select the broader parent section (e.g., Cardiology) instead of listing multiple small subsections.
            - You MUST return the EXACT section title as it appears in the TOC (without the page number part).
            - You MUST ONLY use the EXACT Resource IDs provided above. Do NOT invent or hallucinate resource IDs.
            - Limit to a MAXIMUM of 5 highly relevant resources for this Subcollection.
            - Minimize the number of sections per resource! 1 to 3 sections is most appropriate. Do NOT exceed a MAXIMUM of 5 sections per resource.
            - SORT the resources and their sections in your JSON array in descending order of relevance to the questions/context and the breadth of the area they cover.
            - If a resource is relevant but has no TOC, provide an empty array for "sections" to link the whole document.
            
            Return a JSON object exactly in this structure:
            {
              "setId": "${set.setId}",
              "linkedResources": [
                {
                  "resourceId": "res1",
                  "sections": [
                      {"title": "Chapter 1 > Section 1.1", "pageIndex": 5},
                      {"title": "Chapter 2 > Cardiology", "pageIndex": 12}
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsedResponse = try {
            val rawResponse = resourceAgent.processAutonomousTask(prompt).getOrNull()
            if (rawResponse == null) return null
            
            val start = rawResponse.indexOf('{')
            val end = rawResponse.lastIndexOf('}')
            val jsonToParse = if (start != -1 && end != -1 && end > start) rawResponse.substring(start, end + 1) else rawResponse
            
            jsonParser.decodeFromString<BatchSetLinkResponse>(jsonToParse)
        } catch (e: Exception) {
            android.util.Log.e("ResourceLinker", "Failed to parse BatchSetLinkResponse JSON", e)
            return null
        }
        
        return parsedResponse
    }

    companion object {
        const val KEY_COLLECTION_ID = "collection_id"
        const val NOTIFICATION_ID = 4042
    }
}

@Serializable
data class BatchSetLinkResponse(
    val setId: String,
    val linkedResources: List<LinkedResourceResponse>
)
