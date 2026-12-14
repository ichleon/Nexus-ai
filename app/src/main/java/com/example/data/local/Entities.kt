package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "chat_sessions")
data class ChatSessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val providerType: String,
    val isPinned: Boolean = false,
    val isPaused: Boolean = false,
    val multiAgentEnabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val metadataJson: String? = null,
    val providerLabel: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "agent_tasks",
    foreignKeys = [
        ForeignKey(
            entity = ChatSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId"), Index("messageId")]
)
data class AgentTaskEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val messageId: String,
    val agentRole: String,
    val agentName: String,
    val title: String,
    val instructions: String,
    val assignedTool: String,
    val toolInput: String = "",
    val status: String,
    val outputPreview: String = "",
    val toolResultSummary: String = "",
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "gguf_models")
data class GgufModelEntity(
    @PrimaryKey val id: String,
    val repoId: String,
    val filename: String,
    val displayName: String,
    val quantization: String,
    val downloadUrl: String,
    val totalBytes: Long,
    val downloadedBytes: Long = 0L,
    val localPath: String = "",
    val status: String,
    val errorMessage: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
