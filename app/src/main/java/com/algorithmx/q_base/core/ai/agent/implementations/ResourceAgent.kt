package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import javax.inject.Inject

class ResourceAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "RESOURCE_AGENT",
        name = "Resource Finder",
        description = "Finds and links relevant internal PDFs and study materials.",
        task = BrainTask.LINK_RESOURCES,
        customSystemPrompt = "You are an internal resource librarian. Your task is to analyze the user's question and suggest specific internal PDFs, local study materials, or internal documents they should refer to. Do NOT suggest external websites or external resources."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
