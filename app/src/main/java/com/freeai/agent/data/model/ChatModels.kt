package com.freeai.agent.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM
}

@Serializable
data class FileAttachment(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val extractedText: String? = null,
    val isImage: Boolean = false,
    val isAudio: Boolean = false
)

@Serializable
data class ToolExecutionRecord(
    val toolName: String,
    val argumentsJson: String,
    val result: String,
    val isError: Boolean = false,
    val durationMs: Long = 0L
)

@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val providerName: String? = null,
    val modelName: String? = null,
    val latencyMs: Long? = null,
    val toolSteps: List<ToolExecutionRecord> = emptyList(),
    val attachments: List<FileAttachment> = emptyList(),
    val isVoiceMessage: Boolean = false,
    val isError: Boolean = false
)

@Serializable
data class ChatSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "محادثة جديدة",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList()
)

@Serializable
data class AgentNote(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)
