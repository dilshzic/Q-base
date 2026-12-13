package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class QuestionCrossCheckSubagent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "question_cross_check",
        name = "Question Cross Checker",
        description = "Analyzes a set of questions to group similar concepts and find redundancies.",
        task = BrainTask.HIGH_REASONING_AGENT,
        customSystemPrompt = """
            You are an expert educational content analyzer.
            Your task is to review a provided set of questions and cross-check them.
            Identify distinct concepts being tested.
            Group questions that elicit the exact same points.
            Output a JSON mapping of distinct concepts to their corresponding question IDs.
        """.trimIndent()
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
