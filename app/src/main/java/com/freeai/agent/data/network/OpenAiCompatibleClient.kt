package com.freeai.agent.data.network

import com.freeai.agent.data.model.OpenAiChatRequest
import com.freeai.agent.data.model.OpenAiChatResponse
import com.freeai.agent.data.model.OpenAiMessage
import com.freeai.agent.data.model.OpenAiModelsResponse
import com.freeai.agent.data.model.OpenAiToolDefinition
import com.freeai.agent.data.model.ProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LlmCompletionResult(
    val content: String,
    val nativeToolCalls: List<com.freeai.agent.data.model.OpenAiToolCall> = emptyList(),
    val modelUsed: String,
    val latencyMs: Long
)

data class ConnectionTestResult(
    val isSuccess: Boolean,
    val message: String,
    val latencyMs: Long,
    val discoveredModels: List<String> = emptyList()
)

interface LlmClient {
    suspend fun chatCompletion(
        provider: ProviderConfig,
        messages: List<OpenAiMessage>,
        temperature: Float = 0.7f,
        maxTokens: Int = 1024,
        tools: List<OpenAiToolDefinition>? = null
    ): LlmCompletionResult

    suspend fun fetchModels(provider: ProviderConfig): List<String>

    suspend fun testConnection(provider: ProviderConfig): ConnectionTestResult
}

class OpenAiCompatibleClient(
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
    private val json: Json = defaultJson()
) : LlmClient {

    private val providerLocks = ConcurrentHashMap<String, Mutex>()
    private val lastRequestTimestamp = ConcurrentHashMap<String, Long>()

    override suspend fun chatCompletion(
        provider: ProviderConfig,
        messages: List<OpenAiMessage>,
        temperature: Float,
        maxTokens: Int,
        tools: List<OpenAiToolDefinition>?
    ): LlmCompletionResult = withContext(Dispatchers.IO) {
        enforceRateLimit(provider)

        val endpoint = buildEndpoint(provider.baseUrl, "chat/completions")
        val requestPayload = OpenAiChatRequest(
            model = provider.selectedModel.trim().ifEmpty { "default" },
            messages = messages,
            temperature = temperature.toDouble(),
            maxTokens = maxTokens,
            stream = false,
            tools = tools?.takeIf { it.isNotEmpty() }
        )

        val requestJson = json.encodeToString(requestPayload)
        val request = buildRequest(provider, endpoint)
            .post(requestJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val startTime = System.currentTimeMillis()
        httpClient.newCall(request).execute().use { response ->
            val latencyMs = System.currentTimeMillis() - startTime
            val rawBody = response.body?.string().orEmpty()

            if (!response.isSuccessful) {
                val detail = extractErrorMessage(rawBody, response.code, response.message)
                throw IOException("[${provider.displayName}] HTTP ${response.code}: $detail")
            }

            val parsed = parseChatResponse(rawBody, provider.displayName)
            if (parsed.error?.message != null) {
                throw IOException("[${provider.displayName}] ${parsed.error.message}")
            }

            val firstChoice = parsed.choices.firstOrNull()?.message
                ?: throw IOException("[${provider.displayName}] استجابة فارغة من النموذج")

            val text = firstChoice.content?.trim().orEmpty()
            val toolCalls = firstChoice.toolCalls.orEmpty()

            if (text.isEmpty() && toolCalls.isEmpty()) {
                val fallbackReasoning = firstChoice.reasoningContent?.trim().orEmpty()
                if (fallbackReasoning.isEmpty()) {
                    throw IOException("[${provider.displayName}] لم يرجع النموذج أي محتوى نصي")
                }
                return@withContext LlmCompletionResult(
                    content = fallbackReasoning,
                    nativeToolCalls = emptyList(),
                    modelUsed = parsed.model ?: provider.selectedModel,
                    latencyMs = latencyMs
                )
            }

            LlmCompletionResult(
                content = text,
                nativeToolCalls = toolCalls,
                modelUsed = parsed.model ?: provider.selectedModel,
                latencyMs = latencyMs
            )
        }
    }

    override suspend fun fetchModels(provider: ProviderConfig): List<String> = withContext(Dispatchers.IO) {
        enforceRateLimit(provider)
        val endpoint = buildEndpoint(provider.baseUrl, "models")
        val request = buildRequest(provider, endpoint).get().build()

        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = extractErrorMessage(rawBody, response.code, response.message)
                throw IOException("[${provider.displayName}] فشل جلب النماذج (HTTP ${response.code}): $detail")
            }
            parseModelsList(rawBody)
        }
    }

    override suspend fun testConnection(provider: ProviderConfig): ConnectionTestResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val models = fetchModels(provider)
            val elapsed = System.currentTimeMillis() - start
            val summary = if (models.isNotEmpty()) {
                "تم الاتصال بنجاح (${models.size} نموذج متاح)"
            } else {
                "تم الاتصال بنجاح"
            }
            ConnectionTestResult(
                isSuccess = true,
                message = summary,
                latencyMs = elapsed,
                discoveredModels = models
            )
        } catch (modelsError: Exception) {
            // Some free endpoints disable /models while /chat/completions works fine.
            try {
                val reply = chatCompletion(
                    provider = provider,
                    messages = listOf(OpenAiMessage(role = "user", content = "Hi")),
                    temperature = 0.2f,
                    maxTokens = 16
                )
                ConnectionTestResult(
                    isSuccess = true,
                    message = "نجح اختبار المحادثة (${reply.modelUsed})",
                    latencyMs = reply.latencyMs,
                    discoveredModels = emptyList()
                )
            } catch (chatError: Exception) {
                val elapsed = System.currentTimeMillis() - start
                ConnectionTestResult(
                    isSuccess = false,
                    message = chatError.message ?: modelsError.message ?: "تعذر الاتصال بالمزود",
                    latencyMs = elapsed
                )
            }
        }
    }

    private suspend fun enforceRateLimit(provider: ProviderConfig) {
        if (provider.minRequestIntervalMs <= 0L) return
        val lock = providerLocks.computeIfAbsent(provider.id) { Mutex() }
        lock.withLock {
            val now = System.currentTimeMillis()
            val last = lastRequestTimestamp[provider.id] ?: 0L
            val waitMs = provider.minRequestIntervalMs - (now - last)
            if (waitMs > 0L) {
                delay(waitMs)
            }
            lastRequestTimestamp[provider.id] = System.currentTimeMillis()
        }
    }

    private fun buildRequest(provider: ProviderConfig, url: String): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")

        val key = provider.effectiveApiKey
        if (key.isNotBlank()) {
            builder.header("Authorization", "Bearer $key")
        }

        provider.extraHeaders.forEach { (name, value) ->
            if (name.isNotBlank() && value.isNotBlank()) {
                builder.header(name, value)
            }
        }

        return builder
    }

    internal fun parseChatResponse(rawBody: String, providerName: String): OpenAiChatResponse {
        return try {
            json.decodeFromString<OpenAiChatResponse>(rawBody)
        } catch (e: Exception) {
            throw IOException("[$providerName] تعذر قراءة استجابة JSON: ${rawBody.take(180)}", e)
        }
    }

    internal fun parseModelsList(rawBody: String): List<String> {
        if (rawBody.isBlank()) return emptyList()
        return try {
            val standard = json.decodeFromString<OpenAiModelsResponse>(rawBody)
            if (standard.data.isNotEmpty()) {
                return standard.data.map { it.id.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
            }
            parseFlexibleModels(rawBody)
        } catch (_: Exception) {
            parseFlexibleModels(rawBody)
        }
    }

    private fun parseFlexibleModels(rawBody: String): List<String> {
        return try {
            val element = json.parseToJsonElement(rawBody)
            when (element) {
                is JsonArray -> element.mapNotNull { item ->
                    when (item) {
                        is JsonPrimitive -> item.content
                        is JsonObject -> item["id"]?.jsonPrimitive?.content ?: item["name"]?.jsonPrimitive?.content
                        else -> null
                    }
                }
                is JsonObject -> {
                    val array = element["data"] as? JsonArray ?: element["models"] as? JsonArray
                    array?.mapNotNull { item ->
                        when (item) {
                            is JsonPrimitive -> item.content
                            is JsonObject -> item["id"]?.jsonPrimitive?.content ?: item["name"]?.jsonPrimitive?.content
                            else -> null
                        }
                    }.orEmpty()
                }
                else -> emptyList()
            }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun extractErrorMessage(rawBody: String, statusCode: Int, statusMessage: String): String {
        if (rawBody.isNotBlank()) {
            try {
                val root = json.parseToJsonElement(rawBody).jsonObject
                val errorObj = root["error"]
                if (errorObj is JsonObject) {
                    val msg = errorObj["message"]?.jsonPrimitive?.content
                    if (!msg.isNullOrBlank()) return msg
                } else if (errorObj is JsonPrimitive && errorObj.content.isNotBlank()) {
                    return errorObj.content
                }
                val topMessage = root["message"]?.jsonPrimitive?.content ?: root["detail"]?.jsonPrimitive?.content
                if (!topMessage.isNullOrBlank()) return topMessage
            } catch (_: Exception) {
                // Fall back to plain snippet
            }
            return rawBody.trim().take(240)
        }
        return statusMessage.ifBlank { "خطأ غير معروف ($statusCode)" }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildEndpoint(baseUrl: String, path: String): String {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanPath = path.trim().trimStart('/')
            return "$cleanBase/$cleanPath"
        }

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
            isLenient = true
        }

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
