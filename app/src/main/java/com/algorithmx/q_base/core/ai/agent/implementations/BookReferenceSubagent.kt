package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class BookReferenceSubagent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "book_reference",
        name = "Book Reference Finder",
        description = "Maps concepts to specific sections in a source book.",
        task = BrainTask.RESOURCE_AGENT,
        customSystemPrompt = """
            You are a meticulous research assistant.
            You are provided with a list of concepts and a text block from a source material (book/document).
            For each concept, find the most relevant excerpt or section from the source material.
            Provide the direct quote and a brief summary of how it explains the concept.
        """.trimIndent()
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
