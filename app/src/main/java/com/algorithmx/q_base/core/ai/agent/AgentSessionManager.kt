package com.algorithmx.q_base.core.ai.agent

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AgentSessionManager @Inject constructor() {
    
    // In-memory session store for now.
    // Could be updated to use Room for persistent agent memory.
    private val sessions = mutableMapOf<String, MutableList<String>>()
    
    fun buildPromptWithHistory(sessionId: String, input: String, customSystemPrompt: String?): String {
        val history = sessions.getOrPut(sessionId) { mutableListOf() }
        
        val promptBuilder = StringBuilder()
        if (customSystemPrompt != null) {
            promptBuilder.appendLine("Agent Instructions: $customSystemPrompt")
            promptBuilder.appendLine("---")
        }
        
        if (history.isNotEmpty()) {
            promptBuilder.appendLine("Conversation History:")
            history.forEach { promptBuilder.appendLine(it) }
            promptBuilder.appendLine("---")
        }
        
        promptBuilder.appendLine("User: $input")
        
        // Save the user input to history
        history.add("User: $input")
        
        return promptBuilder.toString()
    }
    
    fun appendAssistantResponse(sessionId: String, response: String) {
        val history = sessions.getOrPut(sessionId) { mutableListOf() }
        history.add("Assistant: $response")
    }
    
    fun clearSession(sessionId: String) {
        sessions.remove(sessionId)
    }
}
