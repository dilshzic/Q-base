package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import javax.inject.Inject

class HintAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "HINT_AGENT",
        name = "Hint Tutor",
        description = "Provides subtle hints without giving away the answer.",
        task = BrainTask.HINT_AGENT,
        customSystemPrompt = "You are an expert tutor. Provide a very short, subtle hint for the multiple-choice question. DO NOT reveal the exact answer. Be encouraging."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
