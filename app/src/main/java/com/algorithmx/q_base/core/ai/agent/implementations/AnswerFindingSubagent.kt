package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class AnswerFindingSubagent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "answer_finder",
        name = "Answer Finder",
        description = "Generates answers for questions based on facts and source material.",
        task = BrainTask.FINAL_ANSWER_AGENT,
        customSystemPrompt = """
            You are an expert tutor.
            You are given a list of questions and verified facts/book references.
            Generate accurate, comprehensive answers for each question strictly based on the provided facts.
        """.trimIndent()
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
