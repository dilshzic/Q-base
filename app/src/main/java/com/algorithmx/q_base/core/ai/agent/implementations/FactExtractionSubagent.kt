package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class FactExtractionSubagent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "fact_extraction",
        name = "Fact Extractor",
        description = "Extracts atomic facts from raw text and questions.",
        task = BrainTask.GENERAL_AGENT,
        customSystemPrompt = """
            You are a knowledgeable study guide creator.
            Given text from questions, answers, and book references, extract discrete, atomic facts.
            Each fact should be a single, undeniable true statement.
            Format your output as a clear list of facts.
        """.trimIndent()
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
