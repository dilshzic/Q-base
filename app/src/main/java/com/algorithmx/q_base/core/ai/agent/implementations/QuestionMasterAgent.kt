package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.Agent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import com.algorithmx.q_base.core.ai.data.AgentExecutionLogDao
import com.algorithmx.q_base.core.ai.data.AgentExecutionLogEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.UUID
import javax.inject.Inject

class QuestionMasterAgent @Inject constructor(
    private val hintAgent: HintAgent,
    private val deepThinkAgent: DeepThinkAgent,
    private val resourceAgent: ResourceAgent,
    private val highReasoningAgent: HighReasoningAgent,
    private val finalAnswerAgent: FinalAnswerAgent,
    private val answerUpdaterAgent: AnswerUpdaterAgent,
    private val executionLogDao: AgentExecutionLogDao,
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "QUESTION_MASTER_AGENT",
        name = "Question Master",
        description = "Orchestrator agent that routes and delegates question tasks.",
        task = BrainTask.QUESTION_MASTER_AGENT
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
) {

    override suspend fun processChat(input: String, sessionId: String): Flow<String> = flow {
        // Step 1: Intent Routing (API Call 1)
        val routePrompt = """
            Analyze the following user request and classify its intent into one or more categories:
            - HINT: User wants a subtle hint, a small nudge, or help without the answer.
            - DEEP: User wants a deep explanation, step-by-step breakdown, or why an option is right/wrong.
            - RESOURCE: User wants to refer to internal PDFs, local study materials, or internal documents.
            - REASONING: User wants complex logical deduction, lateral thinking, or high-capacity autonomous reasoning without local resources.
            - UPDATE: User wants to update the answers, explanations, or fix question details on the database.
            
            Return ONLY a comma-separated list of these categories (e.g., "HINT", "DEEP, RESOURCE").
            Request: "$input"
        """.trimIndent()
        
        val rawClassification = brainManager.askBrain(config.task, routePrompt).getOrNull() ?: "DEEP"
        val classification = rawClassification.uppercase()
        
        logExecution(sessionId, "ROUTER_AGENT", "ROUTING", routePrompt, classification)

        // Determine which agents to engage
        val agentsToRun = mutableListOf<Agent>()
        val isHint = classification.contains("HINT")
        val isDeep = classification.contains("DEEP")
        val isResource = classification.contains("RESOURCE")
        val isReasoning = classification.contains("REASONING")
        val isUpdate = classification.contains("UPDATE")

        if (isUpdate) {
            agentsToRun.add(answerUpdaterAgent)
        } else {
            if (isHint) agentsToRun.add(hintAgent)
            if (isDeep) agentsToRun.add(deepThinkAgent)
            if (isResource) agentsToRun.add(resourceAgent)
            if (isReasoning) agentsToRun.add(highReasoningAgent)
            
            // Fallback to DeepThink if nothing matched
            if (agentsToRun.isEmpty()) {
                agentsToRun.add(deepThinkAgent)
            }
        }

        val fullResponseBuilder = StringBuilder()

        // Step 2 & 3: Delegation and Aggregation
        if (agentsToRun.size == 1) {
            // Fast path: Just stream the single agent's response directly
            val agent = agentsToRun.first()
            val singleResponseBuilder = StringBuilder()
            
            agent.processChat(input, sessionId).collect { chunk ->
                emit(chunk)
                singleResponseBuilder.append(chunk)
                fullResponseBuilder.append(chunk)
            }
            
            logExecution(sessionId, agent.config.id, "EXECUTION", input, singleResponseBuilder.toString())
        } else {
            // Multi-agent path: Run concurrently, wait, then stream combined
            val intermediateOutputs = mutableListOf<String>()
            
            coroutineScope {
                emit("Analyzing request using specialized agents...\n\n")
                
                val deferredResults = agentsToRun.map { agent ->
                    async {
                        val response = agent.processAutonomousTask(input).getOrNull() ?: ""
                        logExecution(sessionId, agent.config.id, "EXECUTION", input, response)
                        val formattedOutput = "**${agent.config.name} Findings:**\n$response"
                        formattedOutput
                    }
                }
                
                for (deferred in deferredResults) {
                    val resultText = deferred.await()
                    intermediateOutputs.add(resultText)
                    emit(resultText + "\n\n")
                    fullResponseBuilder.append(resultText + "\n\n")
                }
            }
            
            // Now compose the final answer using FinalAnswerAgent
            emit("---\n**Final Synthesis:**\n\n")
            val composePrompt = "User Question: $input\n\nIntermediate Findings:\n${intermediateOutputs.joinToString("\n\n")}"
            
            finalAnswerAgent.processChat(composePrompt, sessionId).collect { chunk ->
                emit(chunk)
                fullResponseBuilder.append(chunk)
            }
            
            // Save the final aggregated response to the session history
            sessionManager.appendAssistantResponse(sessionId, fullResponseBuilder.toString())
        }
    }

    private suspend fun logExecution(
        sessionId: String,
        agentId: String,
        taskType: String,
        prompt: String,
        response: String
    ) {
        executionLogDao.insertLog(
            AgentExecutionLogEntity(
                logId = UUID.randomUUID().toString(),
                sessionId = sessionId,
                agentId = agentId,
                taskType = taskType,
                prompt = prompt,
                response = response,
                timestamp = System.currentTimeMillis()
            )
        )
    }
}
