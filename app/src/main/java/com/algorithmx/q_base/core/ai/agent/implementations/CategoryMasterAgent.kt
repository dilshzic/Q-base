package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class CategoryMasterAgent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager,
    private val crossCheckSubagent: QuestionCrossCheckSubagent,
    private val bookReferenceSubagent: BookReferenceSubagent,
    private val factExtractionSubagent: FactExtractionSubagent,
    private val answerFindingSubagent: AnswerFindingSubagent
) : BaseAgent(
    config = AgentConfig(
        id = "category_master",
        name = "Category Master Agent",
        description = "Orchestrates subagents to analyze a question category, extract facts, and build guides.",
        task = BrainTask.QUESTION_MASTER_AGENT,
        customSystemPrompt = """
            You are the Master Coordinator for a specific category of study questions.
            You have access to facts, book references, and cross-checking data.
            When the user asks you a question or requests a guide, synthesize the information beautifully.
            Always rely on the context provided to you.
        """.trimIndent()
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
) {

    // Helper method to coordinate the full pipeline autonomously
    suspend fun runAutonomousAnalysis(questionsJson: String, resourceText: String): Result<String> {
        return try {
            // 1. Cross-check questions
            val crossCheckContext = "Questions:\n$questionsJson"
            val crossCheckResult = crossCheckSubagent.processAutonomousTask(crossCheckContext).getOrThrow()

            // 2. Find book references for the identified concepts
            val refContext = "Concepts/Similarities:\n$crossCheckResult\n\nSource Material:\n$resourceText"
            val refResult = bookReferenceSubagent.processAutonomousTask(refContext).getOrThrow()

            // 3. Extract atomic facts
            val factContext = "Questions:\n$questionsJson\n\nBook References:\n$refResult"
            val factResult = factExtractionSubagent.processAutonomousTask(factContext).getOrThrow()

            // 4. Generate definitive answers
            val answerContext = "Questions:\n$questionsJson\n\nFacts:\n$factResult"
            val answerResult = answerFindingSubagent.processAutonomousTask(answerContext).getOrThrow()

            // 5. Synthesize final guide using this Master Agent
            val finalSynthesisContext = """
                Cross Check Data: $crossCheckResult
                Book References: $refResult
                Extracted Facts: $factResult
                Generated Answers: $answerResult
                
                Please generate a comprehensive, Markdown-formatted study guide for this category.
            """.trimIndent()

            processAutonomousTask(finalSynthesisContext)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
