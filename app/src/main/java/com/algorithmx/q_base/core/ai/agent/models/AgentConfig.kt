package com.algorithmx.q_base.core.ai.agent.models

import com.algorithmx.q_base.core.ai.brain.models.BrainTask

data class AgentConfig(
    val id: String,
    val name: String,
    val description: String,
    val task: BrainTask,
    val customSystemPrompt: String? = null
)
