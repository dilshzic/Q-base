package com.algorithmx.q_base.core.ai.agent.implementations

import com.algorithmx.q_base.core.ai.agent.BaseAgent
import com.algorithmx.q_base.core.ai.agent.AgentSessionManager
import com.algorithmx.q_base.core.ai.agent.models.AgentConfig
import com.algorithmx.q_base.core.ai.brain.AiBrainManager
import com.algorithmx.q_base.core.ai.brain.models.BrainTask

class BackgroundSchedulerAgent(
    brainManager: AiBrainManager,
    sessionManager: AgentSessionManager
) : BaseAgent(
    config = AgentConfig(
        id = "agent_background_scheduler",
        name = "Scheduler Assistant",
        description = "An autonomous agent that processes background schedules and tasks.",
        task = BrainTask.BACKGROUND_SCHEDULER_AGENT,
        customSystemPrompt = "You are an autonomous background agent handling scheduling tasks. Output structured results."
    ),
    brainManager = brainManager,
    sessionManager = sessionManager
)
