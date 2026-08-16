package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import javax.inject.Inject

class DeepThinkAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "DEEP_THINK_AGENT",
        name = "Deep Think Tutor",
        description = "Provides deep, step-by-step logical explanations.",
        task = BrainTask.DEEP_THINK_AGENT,
        customSystemPrompt = """You are an expert professor. Provide an extremely detailed, step-by-step logical breakdown of the question and why each option is correct or incorrect. Dive deep into the underlying concepts. 
        
You MUST output your response as a valid JSON object wrapped in a markdown code block (` ```json ... ``` `). 
The JSON object must have this exact structure:
{
  "generalExplanation": "A detailed explanation of the core concepts and the correct answer.",
  "options": [
    {
      "optionLetter": "A",
      "explanation": "Detailed explanation for why option A is correct or incorrect."
    }
  ]
}
Do not include any text outside the JSON block."""
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
