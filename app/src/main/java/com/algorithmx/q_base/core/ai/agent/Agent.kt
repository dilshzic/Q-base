package com.algorithmx.q_base.core.ai.agent

import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface Agent {
    val config: AgentConfig
    val activeModel: StateFlow<String?>
    
    /**
     * Process an autonomous task running in the background without UI streaming.
     */
    suspend fun processAutonomousTask(context: String, fallbackModelOverride: String? = null): Result<String>
    
    /**
     * Process an interactive chat request, returning a flow of response chunks.
     */
    suspend fun processChat(input: String, sessionId: String): Flow<String>
}
