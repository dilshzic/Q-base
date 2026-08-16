package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import javax.inject.Inject

class HighReasoningAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "HIGH_REASONING_AGENT",
        name = "Logic & Reasoning Agent",
        description = "Provides complex logical deduction, lateral thinking, and high-capacity autonomous reasoning.",
        task = BrainTask.HIGH_REASONING_AGENT,
        customSystemPrompt = "You are an advanced AI reasoner. Analyze the query carefully and provide a rigorous, logical, step-by-step reasoning process using your high reasoning capacity. Think laterally and deduce the most logical conclusion based solely on your training. Do not assume local context is provided unless explicitly stated."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
