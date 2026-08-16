package com.algorithmx.q_base.core.ai.agent.implementations

import android.content.Context
import android.net.Uri
import com.algorithmx.core.pdf.engine.AlxExtractionEngine
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class ResourceReaderAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager,
    @ApplicationContext private val context: Context
) : BaseAgent(
    config = AgentConfig(
        id = "RESOURCE_READER_AGENT",
        name = "Resource Reader",
        description = "Extracts text from internal PDFs and finds specific answers.",
        task = BrainTask.RESOURCE_AGENT, // Reusing RESOURCE_AGENT
        customSystemPrompt = "You are an AI assistant helping a medical student. You will be provided with extracted text from a textbook or resource, and a question. Your ONLY job is to find the answer to the question within the provided text. If the answer is found, explain it clearly based ONLY on the text. If the answer is NOT explicitly found in the text, you MUST reply exactly with 'Not found'. Do NOT use outside knowledge to answer the question if it's missing from the text."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
) {
    suspend fun findAnswerInResource(
        questionStem: String,
        resourceUri: Uri,
        targetSectionTitle: String? = null,
        targetPageIndex: Int? = null,
        onProgress: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            PDFBoxResourceLoader.init(context)
            val engine = AlxExtractionEngine(context)
            onProgress("Loading PDF structure...")
            val sections = engine.extractSections(resourceUri)
            onProgress("PDF loaded — ${sections.size} sections found.")
            
            var currentTargetTitle = targetSectionTitle
            var currentTargetIndex = targetPageIndex
            
            for (attempt in 1..3) {
                val pagesToExtract = mutableListOf<Int>()
                
                if (currentTargetTitle != null) {
                    val leafTitle = currentTargetTitle!!.split(" > ").last().trim()
                    val matchedSection = sections.find { 
                        it.title.contains(leafTitle, ignoreCase = true) || 
                        leafTitle.contains(it.title.trim(), ignoreCase = true)
                    }
                    if (matchedSection != null) {
                        val start = matchedSection.startPage
                        val end = java.lang.Math.max(matchedSection.endPage, start + 5)
                        pagesToExtract.addAll(start..end)
                        onProgress("Attempt $attempt/3: Found section '${matchedSection.title}' (pages $start-$end)")
                    } else if (currentTargetIndex != null) {
                        val sectionByIndex = sections.find { currentTargetIndex!! >= it.startPage && currentTargetIndex!! <= it.endPage }
                        if (sectionByIndex != null) {
                            val start = sectionByIndex.startPage
                            val end = java.lang.Math.max(sectionByIndex.endPage, start + 5)
                            pagesToExtract.addAll(start..end)
                            onProgress("Attempt $attempt/3: Found section '${sectionByIndex.title}' (pages $start-$end)")
                        } else {
                            pagesToExtract.addAll(currentTargetIndex!!..(currentTargetIndex!! + 5))
                            onProgress("Attempt $attempt/3: Extracting near page $currentTargetIndex...")
                        }
                    } else {
                        if (attempt == 1) return@withContext Result.failure(Exception("Target section not found."))
                        break
                    }
                } else if (currentTargetIndex != null) {
                    val sectionByIndex = sections.find { currentTargetIndex!! >= it.startPage && currentTargetIndex!! <= it.endPage }
                    if (sectionByIndex != null) {
                        val start = sectionByIndex.startPage
                        val end = java.lang.Math.max(sectionByIndex.endPage, start + 5)
                        pagesToExtract.addAll(start..end)
                        onProgress("Attempt $attempt/3: Found section '${sectionByIndex.title}' (pages $start-$end)")
                    } else {
                        pagesToExtract.addAll(currentTargetIndex!!..(currentTargetIndex!! + 5))
                        onProgress("Attempt $attempt/3: Extracting near page $currentTargetIndex...")
                    }
                } else {
                    pagesToExtract.addAll(0..9)
                    onProgress("Attempt $attempt/3: Extracting first 10 pages...")
                }
                
                val uniquePages = pagesToExtract.distinct().sorted()
                
                val extractedTextBuilder = java.lang.StringBuilder()
                for ((i, page) in uniquePages.withIndex()) {
                    onProgress("Attempt $attempt/3: Reading page ${page + 1} (${i + 1}/${uniquePages.size})...")
                    val singlePageResult = engine.extractText(resourceUri, listOf(page))
                    if (singlePageResult.isSuccess) {
                        val text = singlePageResult.getOrNull() ?: ""
                        if (text.isNotBlank()) {
                            extractedTextBuilder.append("\n--- START PAGE $page ---\n").append(text).append("\n--- END PAGE $page ---\n")
                        }
                    }
                }
                val extractedText = extractedTextBuilder.toString()
                
                if (extractedText.trim().isEmpty()) {
                    onProgress("Attempt $attempt/3: Failed to extract text.")
                    if (attempt == 3) return@withContext Result.failure(Exception("Extracted text is empty."))
                    continue
                }
                
                onProgress("Attempt $attempt/3: Sending ${uniquePages.size} pages to AI for analysis...")
                val verificationPrompt = """
                    Question: $questionStem
                    
                    Extracted Text:
                    $extractedText
                    
                    Your task:
                    1. Read the text carefully and check if it contains the answer to the question.
                    2. If found, explain it clearly based ONLY on the text. Provide the exact page number formatted exactly as: [PAGE: <number>].
                    3. Return your response as a strictly valid JSON object:
                    {
                      "status": "FOUND",
                      "answer": "Your detailed explanation and page number here."
                    }
                    4. If the answer is NOT explicitly found in the text, return exactly:
                    {
                      "status": "NOT_FOUND",
                      "answer": "Not found."
                    }
                """.trimIndent()
                
                val verifyRes = processAutonomousTask(verificationPrompt, fallbackModelOverride = "gemini-3.1-flash-lite")
                if (verifyRes.isSuccess) {
                    val rawJson = verifyRes.getOrNull() ?: ""
                    val start = rawJson.indexOf('{')
                    val end = rawJson.lastIndexOf('}')
                    if (start != -1 && end != -1) {
                        val jsonStr = rawJson.substring(start, end + 1)
                        try {
                            val jsonElement = com.google.gson.JsonParser.parseString(jsonStr).asJsonObject
                            val status = jsonElement.get("status")?.asString ?: "NOT_FOUND"
                            if (status == "FOUND") {
                                val finalAns = jsonElement.get("answer")?.asString ?: "Found."
                                onProgress("Answer found successfully!")
                                return@withContext Result.success(finalAns)
                            }
                        } catch (e: Exception) {
                            // ignore JSON parse error
                        }
                    }
                }
                
                if (attempt < 3 && sections.isNotEmpty()) {
                    onProgress("Attempt $attempt/3: Answer not found. Analyzing TOC for next location...")
                    val tocStr = sections.joinToString("\n") { "- ${it.title} (Pages ${it.startPage}-${it.endPage})" }.take(30000)
                    
                    val navPrompt = """
                        Question: $questionStem
                        
                        We recently checked the section titled "${currentTargetTitle ?: currentTargetIndex}" and read pages ${uniquePages.first()} to ${uniquePages.last()}, but the answer was NOT found.
                        
                        Here is the Table of Contents for this document:
                        $tocStr
                        
                        Your task:
                        1. Based on the TOC, identify the NEXT most probable section that might contain the answer.
                        2. If you think the answer might still be in the current section but further down, you can navigate to the next page after ${uniquePages.last()}.
                        3. If you believe the document does not contain the answer at all, or we have exhausted all logical sections, give up.
                        
                        Return your response as a strictly valid JSON object:
                        {
                          "action": "CHANGE_SECTION" | "SEARCH_FURTHER" | "GIVE_UP",
                          "targetSectionTitle": "Exact title from TOC, required if CHANGE_SECTION",
                          "targetPageIndex": the page index to start from
                        }
                    """.trimIndent()
                    
                    val navRes = processAutonomousTask(navPrompt, fallbackModelOverride = "gemini-3.1-flash-lite")
                    if (navRes.isSuccess) {
                        val rawJson = navRes.getOrNull() ?: ""
                        val start = rawJson.indexOf('{')
                        val end = rawJson.lastIndexOf('}')
                        if (start != -1 && end != -1) {
                            val jsonStr = rawJson.substring(start, end + 1)
                            try {
                                val navElement = com.google.gson.JsonParser.parseString(jsonStr).asJsonObject
                                val action = navElement.get("action")?.asString ?: "GIVE_UP"
                                if (action == "GIVE_UP") {
                                    onProgress("AI concluded the answer is not in this document.")
                                    return@withContext Result.success("Not found")
                                } else if (action == "CHANGE_SECTION") {
                                    currentTargetTitle = navElement.get("targetSectionTitle")?.asString ?: currentTargetTitle
                                    currentTargetIndex = navElement.get("targetPageIndex")?.asInt ?: currentTargetIndex
                                    onProgress("Navigating to new section: $currentTargetTitle")
                                } else if (action == "SEARCH_FURTHER") {
                                    currentTargetIndex = navElement.get("targetPageIndex")?.asInt ?: (uniquePages.last() + 1)
                                    currentTargetTitle = null
                                    onProgress("Looking further down the document...")
                                }
                            } catch (e: Exception) {
                                break
                            }
                        } else {
                            break
                        }
                    } else {
                        break
                    }
                }
            }
            return@withContext Result.success("Not found")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
