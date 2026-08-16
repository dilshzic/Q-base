package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class GeneralAssistantAgent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "agent_general_assistant",
        name = "General Assistant",
        description = "A versatile assistant capable of helping with general tasks.",
        task = BrainTask.GENERAL_AGENT,
        customSystemPrompt = "You are a helpful general assistant. Provide concise and accurate answers."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
