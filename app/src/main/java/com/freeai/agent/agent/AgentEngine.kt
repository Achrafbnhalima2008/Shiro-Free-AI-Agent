package com.freeai.agent.agent

import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.data.model.AppLanguage
import com.freeai.agent.data.model.ChatMessage
import com.freeai.agent.data.model.FileAttachment
import com.freeai.agent.data.model.MessageRole
import com.freeai.agent.data.model.OpenAiMessage
import com.freeai.agent.data.model.ProviderConfig
import com.freeai.agent.data.model.ToolExecutionRecord
import com.freeai.agent.data.network.LlmClient
import com.freeai.agent.data.network.LlmCompletionResult
import com.freeai.agent.data.network.OpenAiCompatibleClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ParsedToolCall(
    val name: String,
    val arguments: JsonObject,
    val rawArguments: String
)

data class AgentRunResult(
    val finalAnswer: String,
    val toolSteps: List<ToolExecutionRecord>,
    val providerUsed: ProviderConfig,
    val modelUsed: String,
    val totalLatencyMs: Long,
    val usedFallbackFrom: String? = null
)

class AgentEngine(
    private val llmClient: LlmClient,
    private val toolRegistry: ToolRegistry,
    private val json: Json = OpenAiCompatibleClient.defaultJson()
) {

    suspend fun runTurn(
        userPrompt: String,
        history: List<ChatMessage>,
        primaryProvider: ProviderConfig,
        allProviders: List<ProviderConfig>,
        settings: AgentSettings,
        attachments: List<FileAttachment> = emptyList(),
        onStatusUpdate: (String) -> Unit = {},
        onToolStep: (ToolExecutionRecord) -> Unit = {}
    ): AgentRunResult {
        val totalStart = System.currentTimeMillis()
        val systemPrompt = buildSystemPrompt(settings)

        val conversation = mutableListOf<OpenAiMessage>()
        conversation.add(OpenAiMessage(role = "system", content = systemPrompt))

        // Include recent conversation history (last 16 messages to stay within free model context limits)
        history.takeLast(16).forEach { msg ->
            if (!msg.isError && msg.content.isNotBlank()) {
                val role = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.SYSTEM -> "system"
                }
                conversation.add(OpenAiMessage(role = role, content = msg.content))
            }
        }
        val enrichedPrompt = buildPromptWithAttachments(userPrompt, attachments)
        conversation.add(OpenAiMessage(role = "user", content = enrichedPrompt))

        val executedSteps = mutableListOf<ToolExecutionRecord>()
        val maxSteps = if (settings.agentModeEnabled) settings.maxAgentSteps.coerceIn(1, 10) else 1

        var lastProvider = primaryProvider
        var lastModel = primaryProvider.selectedModel
        var fallbackOrigin: String? = null

        for (step in 1..maxSteps) {
            onStatusUpdate(
                if (step == 1) {
                    "جارٍ التفكير عبر ${lastProvider.displayName}..."
                } else {
                    "خطوة الوكيل $step من $maxSteps عبر ${lastProvider.displayName}..."
                }
            )

            val (completion, activeProvider, switchedFrom) = callWithOptionalFallback(
                primary = lastProvider,
                allProviders = allProviders,
                settings = settings,
                messages = conversation,
                onStatusUpdate = onStatusUpdate
            )
            lastProvider = activeProvider
            lastModel = completion.modelUsed
            if (switchedFrom != null && fallbackOrigin == null) {
                fallbackOrigin = switchedFrom
            }

            if (!settings.agentModeEnabled) {
                return AgentRunResult(
                    finalAnswer = completion.content,
                    toolSteps = emptyList(),
                    providerUsed = lastProvider,
                    modelUsed = lastModel,
                    totalLatencyMs = System.currentTimeMillis() - totalStart,
                    usedFallbackFrom = fallbackOrigin
                )
            }

            val requestedCalls = extractToolCalls(completion)
            if (requestedCalls.isEmpty() || step == maxSteps) {
                val cleanedAnswer = stripToolCallTags(completion.content).ifBlank {
                    if (executedSteps.isNotEmpty()) {
                        "تم تنفيذ الأدوات المطلوبة:\n" + executedSteps.joinToString("\n") {
                            "- ${it.toolName}: ${it.result}"
                        }
                    } else {
                        completion.content
                    }
                }
                return AgentRunResult(
                    finalAnswer = cleanedAnswer,
                    toolSteps = executedSteps.toList(),
                    providerUsed = lastProvider,
                    modelUsed = lastModel,
                    totalLatencyMs = System.currentTimeMillis() - totalStart,
                    usedFallbackFrom = fallbackOrigin
                )
            }

            // Record assistant's tool request turn
            conversation.add(
                OpenAiMessage(
                    role = "assistant",
                    content = completion.content.ifBlank {
                        requestedCalls.joinToString("\n") {
                            """<tool_call>{"name":"${it.name}","arguments":${it.rawArguments}}</tool_call>"""
                        }
                    }
                )
            )

            val observationBuilder = StringBuilder()
            for (call in requestedCalls) {
                onStatusUpdate("جارٍ تنفيذ الأداة: ${call.name}...")
                val toolStart = System.currentTimeMillis()
                val tool = toolRegistry.findByName(call.name, settings.disabledTools)
                val result = if (tool == null) {
                    ToolResult("الأداة '${call.name}' غير موجودة أو معطّلة.", isError = true)
                } else {
                    try {
                        tool.execute(call.arguments)
                    } catch (e: Exception) {
                        ToolResult("حدث خطأ أثناء تنفيذ ${call.name}: ${e.message}", isError = true)
                    }
                }
                val duration = System.currentTimeMillis() - toolStart
                val record = ToolExecutionRecord(
                    toolName = call.name,
                    argumentsJson = call.rawArguments,
                    result = result.output,
                    isError = result.isError,
                    durationMs = duration
                )
                executedSteps.add(record)
                onToolStep(record)

                observationBuilder.appendLine("<tool_result name=\"${call.name}\" error=\"${result.isError}\">")
                observationBuilder.appendLine(result.output)
                observationBuilder.appendLine("</tool_result>")
            }

            observationBuilder.append("استخدم نتائج الأدوات أعلاه للإجابة على المستخدم بوضوح أو استدعِ أداة أخرى إذا لزم الأمر.")
            conversation.add(OpenAiMessage(role = "user", content = observationBuilder.toString()))
        }

        return AgentRunResult(
            finalAnswer = "وصل الوكيل للحد الأقصى من الخطوات.",
            toolSteps = executedSteps,
            providerUsed = lastProvider,
            modelUsed = lastModel,
            totalLatencyMs = System.currentTimeMillis() - totalStart,
            usedFallbackFrom = fallbackOrigin
        )
    }

    private suspend fun callWithOptionalFallback(
        primary: ProviderConfig,
        allProviders: List<ProviderConfig>,
        settings: AgentSettings,
        messages: List<OpenAiMessage>,
        onStatusUpdate: (String) -> Unit
    ): Triple<LlmCompletionResult, ProviderConfig, String?> {
        val candidates = buildList {
            add(primary)
            if (settings.autoFallbackEnabled) {
                allProviders
                    .filter { it.id != primary.id && it.isEnabled && it.isReadyToUse }
                    .forEach { add(it) }
            }
        }

        val errors = mutableListOf<String>()
        for ((index, candidate) in candidates.withIndex()) {
            if (index > 0) {
                onStatusUpdate("تعذر ${candidates[index - 1].displayName} — جاري التحويل التلقائي إلى ${candidate.displayName}...")
            }
            try {
                val res = llmClient.chatCompletion(
                    provider = candidate,
                    messages = messages,
                    temperature = settings.temperature,
                    maxTokens = settings.maxTokens,
                    tools = null
                )
                val switchedFrom = if (index > 0) primary.displayName else null
                return Triple(res, candidate, switchedFrom)
            } catch (e: Exception) {
                errors.add("${candidate.displayName}: ${e.message ?: "خطأ غير معروف"}")
            }
        }

        throw IllegalStateException(
            "فشلت جميع المحاولات مع المزودين المتاحين:\n" + errors.joinToString("\n• ", prefix = "• ")
        )
    }

    internal fun buildSystemPrompt(settings: AgentSettings): String {
        val fallbackDefault = if (settings.language == AppLanguage.EN) {
            AgentSettings.DEFAULT_SYSTEM_PROMPT_EN
        } else {
            AgentSettings.DEFAULT_SYSTEM_PROMPT_AR
        }
        val base = settings.customSystemPrompt.trim().ifEmpty { fallbackDefault }
        if (!settings.agentModeEnabled) return base
        val toolsSection = toolRegistry.buildToolsPromptSection(settings.disabledTools)
        return if (toolsSection.isBlank()) base else "$base\n$toolsSection"
    }

    internal fun buildPromptWithAttachments(userPrompt: String, attachments: List<FileAttachment>): String {
        if (attachments.isEmpty()) return userPrompt
        val sb = StringBuilder()
        if (userPrompt.isNotBlank()) {
            sb.appendLine(userPrompt)
            sb.appendLine()
        }
        sb.appendLine("=== الملفات المرفقة (Attached Files) ===")
        attachments.forEachIndexed { idx, file ->
            sb.appendLine("${idx + 1}. File: ${file.displayName} (${file.mimeType}, ${file.sizeBytes} bytes)")
            if (!file.extractedText.isNullOrBlank()) {
                sb.appendLine("--- Content ---")
                sb.appendLine(file.extractedText)
                sb.appendLine("--- End ---")
            }
        }
        return sb.toString().trim()
    }

    internal fun extractToolCalls(completion: LlmCompletionResult): List<ParsedToolCall> {
        val parsed = mutableListOf<ParsedToolCall>()

        // 1. Native OpenAI tool_calls if returned
        completion.nativeToolCalls.forEach { tc ->
            val argsObj = parseJsonObjectOrEmpty(tc.function.arguments)
            parsed.add(
                ParsedToolCall(
                    name = tc.function.name.trim(),
                    arguments = argsObj,
                    rawArguments = tc.function.arguments.ifBlank { "{}" }
                )
            )
        }

        // 2. Universal <tool_call>{...}</tool_call> tags
        if (parsed.isEmpty() && completion.content.contains("<tool_call>", ignoreCase = true)) {
            val matches = TOOL_CALL_REGEX.findAll(completion.content)
            for (match in matches) {
                val inner = match.groupValues[1]
                    .trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
                val parsedObj = parseJsonObjectOrEmpty(inner)
                val name = parsedObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isNotEmpty()) {
                    val argsEl = parsedObj["arguments"]
                    val argsObj = when {
                        argsEl is JsonObject -> argsEl
                        argsEl != null -> parseJsonObjectOrEmpty(argsEl.jsonPrimitive.contentOrNull.orEmpty())
                        else -> buildJsonObject {}
                    }
                    parsed.add(
                        ParsedToolCall(
                            name = name,
                            arguments = argsObj,
                            rawArguments = argsObj.toString()
                        )
                    )
                }
            }
        }

        return parsed
    }

    private fun parseJsonObjectOrEmpty(raw: String): JsonObject {
        if (raw.isBlank()) return buildJsonObject {}
        return try {
            json.parseToJsonElement(raw).jsonObject
        } catch (_: Exception) {
            buildJsonObject {}
        }
    }

    internal fun stripToolCallTags(text: String): String {
        return text.replace(TOOL_CALL_REGEX, "").trim()
    }

    companion object {
        private val TOOL_CALL_REGEX = Regex("(?is)<tool_call>\\s*(.*?)\\s*</tool_call>")
    }
}
