package com.algorithmx.q_base.core.ai.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AgentExecutionLogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: AgentExecutionLogEntity)

    @Query("SELECT * FROM agent_execution_logs WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun getLogsForSession(sessionId: String): Flow<List<AgentExecutionLogEntity>>

    @Query("SELECT * FROM agent_execution_logs WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getLogsForSessionSync(sessionId: String): List<AgentExecutionLogEntity>

    @Query("DELETE FROM agent_execution_logs WHERE sessionId = :sessionId")
    suspend fun deleteLogsForSession(sessionId: String)
}
