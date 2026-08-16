package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import javax.inject.Inject

class FinalAnswerAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "FINAL_ANSWER_AGENT",
        name = "Final Synthesizer",
        description = "Takes outputs from multiple specialized agents and composes a unified, highly accurate final answer.",
        task = BrainTask.FINAL_ANSWER_AGENT,
        customSystemPrompt = "Act as an expert synthesizer. You will receive a user question and several intermediate outputs from other specialized AI agents (like a Resource Reader and a Logic Reasoner). Compare their findings, resolve any contradictions, and compose a unified, highly accurate, and beautifully formatted final answer. Do not just summarize; synthesize a coherent response."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
