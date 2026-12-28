package com.freeai.agent.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class AuthType {
    NO_KEY_ANONYMOUS,
    NO_KEY,
    FREE_ACCOUNT_KEY
}

@Serializable
data class ProviderConfig(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val authType: AuthType,
    val apiKey: String = "",
    val defaultKeyHint: String = "",
    val accessDescriptionAr: String,
    val freeQuotaAr: String,
    val selectedModel: String,
    val suggestedModels: List<String> = emptyList(),
    val discoveredModels: List<String> = emptyList(),
    val minRequestIntervalMs: Long = 0L,
    val extraHeaders: Map<String, String> = emptyMap(),
    val isEnabled: Boolean = true
) {
    val allKnownModels: List<String>
        get() = (discoveredModels + suggestedModels + listOf(selectedModel))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    val isReadyToUse: Boolean
        get() = when (authType) {
            AuthType.NO_KEY, AuthType.NO_KEY_ANONYMOUS -> baseUrl.isNotBlank()
            AuthType.FREE_ACCOUNT_KEY -> baseUrl.isNotBlank() && apiKey.isNotBlank()
        }

    val effectiveApiKey: String
        get() = apiKey.trim().ifEmpty { defaultKeyHint }
}

object DefaultProviders {
    const val AI_HORDE_ID = "ai_horde"
    const val APIS_FREE_LLM_ID = "apis_free_llm"
    const val INFERWAY_ID = "inferway"
    const val KITANI_ID = "kitani"
    const val UNCENSORED_LLM_ID = "uncensored_llm"

    fun list(): List<ProviderConfig> = listOf(
        ProviderConfig(
            id = AI_HORDE_ID,
            displayName = "AI Horde",
            baseUrl = "https://oai.aihorde.net/v1",
            authType = AuthType.NO_KEY_ANONYMOUS,
            apiKey = "0000000000",
            defaultKeyHint = "0000000000",
            accessDescriptionAr = "بدون مفتاح (المفتاح المجهول 0000000000)",
            freeQuotaAr = "مجاني بالكامل، مع أولوية في الطابور",
            selectedModel = "aphrodite/meta-llama/Meta-Llama-3.1-8B-Instruct",
            suggestedModels = listOf(
                "aphrodite/meta-llama/Meta-Llama-3.1-8B-Instruct",
                "koboldcpp/L3-8B-Stheno-v3.2",
                "koboldcpp/Mistral-Nemo-Instruct-2407",
                "koboldcpp/Qwen2.5-7B-Instruct"
            ),
            minRequestIntervalMs = 500L,
            extraHeaders = mapOf("Client-Agent" to "FreeAIAgentAndroid:1.0:github")
        ),
        ProviderConfig(
            id = APIS_FREE_LLM_ID,
            displayName = "APIsFreeLLM",
            baseUrl = "https://api.apillmfree.com/v1",
            authType = AuthType.NO_KEY,
            apiKey = "",
            defaultKeyHint = "",
            accessDescriptionAr = "بدون مفتاح",
            freeQuotaAr = "1 طلب/ثانية لكل IP",
            selectedModel = "gpt-4o-mini",
            suggestedModels = listOf(
                "gpt-4o-mini",
                "llama-3.1-8b-instant",
                "qwen-2.5-72b-instruct",
                "deepseek-chat"
            ),
            minRequestIntervalMs = 1100L
        ),
        ProviderConfig(
            id = INFERWAY_ID,
            displayName = "Inferway",
            baseUrl = "https://api.inferway.ai/v1",
            authType = AuthType.FREE_ACCOUNT_KEY,
            apiKey = "",
            defaultKeyHint = "",
            accessDescriptionAr = "حساب مجاني (يتطلب مفتاح API)",
            freeQuotaAr = "2 مليون token/يوم",
            selectedModel = "meta-llama/Llama-3.3-70B-Instruct",
            suggestedModels = listOf(
                "meta-llama/Llama-3.3-70B-Instruct",
                "Qwen/Qwen2.5-72B-Instruct",
                "deepseek-ai/DeepSeek-V3"
            ),
            minRequestIntervalMs = 200L
        ),
        ProviderConfig(
            id = KITANI_ID,
            displayName = "Kitani",
            baseUrl = "https://api.kitani.ai/v1",
            authType = AuthType.FREE_ACCOUNT_KEY,
            apiKey = "",
            defaultKeyHint = "",
            accessDescriptionAr = "حساب مجاني (يتطلب مفتاح API)",
            freeQuotaAr = "200 طلب/يوم",
            selectedModel = "llama-3.3-70b-instruct",
            suggestedModels = listOf(
                "llama-3.3-70b-instruct",
                "qwen-2.5-72b-instruct",
                "mistral-small-latest"
            ),
            minRequestIntervalMs = 200L
        ),
        ProviderConfig(
            id = UNCENSORED_LLM_ID,
            displayName = "uncensored-llm.sbs",
            baseUrl = "https://uncensored-llm.sbs/v1",
            authType = AuthType.NO_KEY,
            apiKey = "",
            defaultKeyHint = "",
            accessDescriptionAr = "بدون مفتاح",
            freeQuotaAr = "يدّعي المجانية بالكامل",
            selectedModel = "default",
            suggestedModels = listOf(
                "default",
                "dolphin-2.9-llama3-8b",
                "uncensored-llama3"
            ),
            minRequestIntervalMs = 500L
        )
    )
}

@Serializable
data class AgentSettings(
    val activeProviderId: String = DefaultProviders.AI_HORDE_ID,
    val agentModeEnabled: Boolean = true,
    val autoFallbackEnabled: Boolean = true,
    val maxAgentSteps: Int = 5,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 1024,
    val customSystemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val disabledTools: Set<String> = emptySet()
) {
    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "أنت وكيل ذكاء اصطناعي ذكي ومساعد شخصي يعمل على أندرويد. أجب بوضوح ودقة وبنفس لغة المستخدم (العربية افتراضياً). استخدم الأدوات المتاحة عند الحاجة لإجراء الحسابات أو حفظ الملاحظات أو جلب صفحات الويب أو معرفة الوقت."
    }
}
