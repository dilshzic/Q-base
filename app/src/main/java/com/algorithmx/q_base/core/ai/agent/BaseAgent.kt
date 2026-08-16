package com.algorithmx.q_base.core.ai.agent

import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach

abstract class BaseAgent(
    override val config: AgentConfig,
    protected val brainManager: AiBrainManager,
    protected val sessionManager: AgentSessionManager
) : Agent {

    override val activeModel: StateFlow<String?> = brainManager.activeModelFlow

    override suspend fun processAutonomousTask(context: String, fallbackModelOverride: String?): Result<String> {
        val prompt = buildAutonomousPrompt(context)
        return brainManager.askBrain(config.task, prompt, fallbackModelOverride)
    }

    override suspend fun processChat(input: String, sessionId: String): Flow<String> {
        val prompt = sessionManager.buildPromptWithHistory(sessionId, input, config.customSystemPrompt)
        val responseBuilder = StringBuilder()
        
        return brainManager.streamFromBrain(config.task, prompt)
            .onEach { chunk -> responseBuilder.append(chunk) }
            .onCompletion { error ->
                if (error == null) {
                    sessionManager.appendAssistantResponse(sessionId, responseBuilder.toString())
                }
            }
    }
    
    protected open fun buildAutonomousPrompt(context: String): String {
        return buildString {
            config.customSystemPrompt?.let { appendLine(it) }
            appendLine("Context for execution:")
            appendLine(context)
        }
    }
}
