package com.algorithmx.q_base.core.ai.agent

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AgentRegistry @Inject constructor() {
    private val agents = mutableMapOf<String, Agent>()

    fun registerAgent(agent: Agent) {
        agents[agent.config.id] = agent
    }

    fun getAgent(id: String): Agent? {
        return agents[id]
    }
    
    fun getAllAgents(): List<Agent> {
        return agents.values.toList()
    }
}
