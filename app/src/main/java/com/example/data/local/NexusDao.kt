package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NexusDao {
    // Sessions
    @Query("SELECT * FROM chat_sessions ORDER BY isPinned DESC, updatedAt DESC")
    fun observeSessions(): Flow<List<ChatSessionEntity>>

    @Query("SELECT * FROM chat_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ChatSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ChatSessionEntity)

    @Query("UPDATE chat_sessions SET title = :title, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun renameSession(sessionId: String, title: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE chat_sessions SET isPinned = :pinned, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun setSessionPinned(sessionId: String, pinned: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE chat_sessions SET isPaused = :paused, updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun setSessionPaused(sessionId: String, paused: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE chat_sessions SET updatedAt = :updatedAt WHERE id = :sessionId")
    suspend fun touchSession(sessionId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    // Messages
    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessagesForSession(sessionId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    suspend fun clearSessionMessages(sessionId: String)

    // Agent Tasks
    @Query("SELECT * FROM agent_tasks WHERE sessionId = :sessionId ORDER BY sortOrder ASC, updatedAt ASC")
    fun observeAgentTasks(sessionId: String): Flow<List<AgentTaskEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgentTask(task: AgentTaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgentTasks(tasks: List<AgentTaskEntity>)

    @Query("DELETE FROM agent_tasks WHERE sessionId = :sessionId")
    suspend fun clearSessionTasks(sessionId: String)

    // GGUF Models
    @Query("SELECT * FROM gguf_models ORDER BY updatedAt DESC")
    fun observeGgufModels(): Flow<List<GgufModelEntity>>

    @Query("SELECT * FROM gguf_models WHERE id = :id LIMIT 1")
    suspend fun getGgufModel(id: String): GgufModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGgufModel(model: GgufModelEntity)

    @Query("DELETE FROM gguf_models WHERE id = :id")
    suspend fun deleteGgufModel(id: String)
}
