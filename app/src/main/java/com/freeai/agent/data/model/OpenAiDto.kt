package com.freeai.agent.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class OpenAiChatRequest(
    val model: String,
    val messages: List<OpenAiMessage>,
    val temperature: Double? = null,
    @SerialName("max_tokens")
    val maxTokens: Int? = null,
    val stream: Boolean = false,
    val tools: List<OpenAiToolDefinition>? = null
)

@Serializable
data class OpenAiMessage(
    val role: String,
    val content: String? = null,
    val name: String? = null,
    @SerialName("tool_call_id")
    val toolCallId: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<OpenAiToolCall>? = null
)

@Serializable
data class OpenAiToolDefinition(
    val type: String = "function",
    val function: OpenAiFunctionDefinition
)

@Serializable
data class OpenAiFunctionDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject
)

@Serializable
data class OpenAiToolCall(
    val id: String? = null,
    val type: String? = "function",
    val function: OpenAiFunctionCall
)

@Serializable
data class OpenAiFunctionCall(
    val name: String,
    val arguments: String = "{}"
)

@Serializable
data class OpenAiChatResponse(
    val id: String? = null,
    val model: String? = null,
    val choices: List<OpenAiChoice> = emptyList(),
    val error: OpenAiErrorBody? = null
)

@Serializable
data class OpenAiChoice(
    val index: Int = 0,
    val message: OpenAiResponseMessage? = null,
    @SerialName("finish_reason")
    val finishReason: String? = null
)

@Serializable
data class OpenAiResponseMessage(
    val role: String? = null,
    val content: String? = null,
    @SerialName("reasoning_content")
    val reasoningContent: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<OpenAiToolCall>? = null
)

@Serializable
data class OpenAiErrorBody(
    val message: String? = null,
    val type: String? = null,
    val code: JsonElement? = null
)

@Serializable
data class OpenAiModelsResponse(
    val data: List<OpenAiModelItem> = emptyList()
)

@Serializable
data class OpenAiModelItem(
    val id: String,
    val ownedBy: String? = null
)
