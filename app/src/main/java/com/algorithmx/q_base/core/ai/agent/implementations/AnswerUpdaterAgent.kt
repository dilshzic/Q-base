package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask
import javax.inject.Inject

class AnswerUpdaterAgent @Inject constructor(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "UPDATE_ANSWER_AGENT",
        name = "Answer Updater",
        description = "Proposes structured updates for question answers and explanations.",
        task = BrainTask.UPDATE_ANSWER_AGENT,
        customSystemPrompt = """
            You are the Answer Updater Agent. The user wants to update the database answers or explanations for a question.
            Based on the context and the user's request, formulate a proposed update.
            
            CRITICAL INSTRUCTION: You MUST output your response strictly as a JSON object, and ONLY a JSON object.
            Do not include Markdown formatting blocks like ```json or any conversational text.
            
            The JSON object must have the following structure:
            {
              "action": "UPDATE_ANSWER_PROPOSAL",
              "generalExplanation": "A high-quality general explanation for the question.",
              "options": [
                {
                  "letter": "A",
                  "explanation": "Specific explanation for why option A is correct or incorrect."
                },
                {
                  "letter": "B",
                  "explanation": "..."
                }
              ],
              "correctAnswerString": "T,F,T,F,F" // Ensure format matches the question type (e.g., T,F,T,F,T for MTF or A for SBA)
            }
        """.trimIndent()
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
