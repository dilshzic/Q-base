package com.algorithmx.q_base.core.ai.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Index

@Entity(
    tableName = "agent_execution_logs",
    indices = [Index(value = ["sessionId"])]
)
data class AgentExecutionLogEntity(
    @PrimaryKey
    val logId: String,
    val sessionId: String, // Links to the question ID or chat session
    val agentId: String,   // Which agent executed this
    val taskType: String,  // e.g., "ROUTING", "HINT", "DEEP_THINK"
    val prompt: String,
    val response: String,
    val timestamp: Long
)
