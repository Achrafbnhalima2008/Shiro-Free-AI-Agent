package com.freeai.agent.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class AuthType {
    NO_KEY_ANONYMOUS,
    NO_KEY
}

@Serializable
enum class AppLanguage {
    AR,
    EN
}

@Serializable
enum class ThemePreference {
    DARK,
    LIGHT,
    SYSTEM
}

@Serializable
enum class BackgroundPreset {
    AURORA_MIDNIGHT,
    CYBER_GRID,
    EMERALD_NEBULA,
    ROYAL_VELVET,
    CLEAN_MINIMAL,
    CUSTOM_IMAGE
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
    val accessDescriptionEn: String = "",
    val freeQuotaAr: String,
    val freeQuotaEn: String = "",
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
        get() = baseUrl.isNotBlank()

    val effectiveApiKey: String
        get() = apiKey.trim().ifEmpty { defaultKeyHint }
}

object DefaultProviders {
    const val APIS_FREE_LLM_ID = "apis_free_llm"
    const val AI_HORDE_ID = "ai_horde"

    val AI_HORDE_ALL_FREE_MODELS = listOf(
        "Qwen/Qwen4-35B-A3B",
        "koboldcpp/Qwen4-35B-A3B",
        "koboldcpp/Qwen4-35B-A3B-UD-IQ3_S",
        "koboldcpp/Qwen3.5-35B-A3B-heretic-v2",
        "koboldcpp/Qwen3-8B",
        "koboldcpp/Qwen3-0.6B",
        "koboldcpp/Qwen_Qwen3-0.6B-IQ4_XS",
        "koboldcpp/Qwen2.5-1.5B-Instruct",
        "koboldcpp/gemma-4-E4B-it",
        "koboldcpp/RPBizkit-Gemma4-v2-26B-A4B",
        "koboldcpp/debug-Gemma-4-E2B-it-ARA-Abliterated.i1",
        "koboldcpp/G4-MeroMero-26B-A4B-it-uncensored-heretic",
        "koboldcpp/G4-MeroMero-26B-A4B-it-uncensored-heretic.i1-IQ4_XS",
        "koboldcpp/debug-Vesper-26B-A4B-Nocturne.i1-Q4_K_M_hb16",
        "koboldcpp/Angelic_Eclipse_12B",
        "koboldcpp/mini-magnum-12b-v1.1",
        "koboldcpp/L3-8B-Stheno-v3.2",
        "koboldcpp/L3-8B-Stheno-v3.4-Q4_K_M",
        "koboldcpp/L3-8B-Lunaris-v1.i1-Q4_K_M",
        "koboldcpp/L3-8B-Lunaris-v1.i1-IQ4_XS",
        "koboldcpp/Llama-3-Lumimaid-8B-v0.1",
        "koboldcpp/Llama-3.2-3B-Instruct",
        "koboldcpp/Llama-3.2-3B-Instruct-Q4_K_M"
    )

    fun list(): List<ProviderConfig> = listOf(
        ProviderConfig(
            id = APIS_FREE_LLM_ID,
            displayName = "APIsFreeLLM",
            baseUrl = "https://api.apillmfree.com/v1",
            authType = AuthType.NO_KEY,
            apiKey = "",
            defaultKeyHint = "",
            accessDescriptionAr = "بدون مفتاح — جاهز فوراً",
            accessDescriptionEn = "No API key — ready instantly",
            freeQuotaAr = "1 طلب/ثانية لكل IP",
            freeQuotaEn = "1 req/sec per IP",
            selectedModel = "free-ai",
            suggestedModels = listOf("free-ai"),
            minRequestIntervalMs = 1100L
        ),
        ProviderConfig(
            id = AI_HORDE_ID,
            displayName = "AI Horde",
            baseUrl = "https://oai.aihorde.net/v1",
            authType = AuthType.NO_KEY_ANONYMOUS,
            apiKey = "0000000000",
            defaultKeyHint = "0000000000",
            accessDescriptionAr = "بدون مفتاح (المفتاح المجهول 0000000000)",
            accessDescriptionEn = "No key (anonymous key 0000000000)",
            freeQuotaAr = "مجاني بالكامل، مع أولوية في الطابور",
            freeQuotaEn = "100% free with queue priority",
            selectedModel = "koboldcpp/gemma-4-E4B-it",
            suggestedModels = AI_HORDE_ALL_FREE_MODELS,
            minRequestIntervalMs = 500L,
            extraHeaders = mapOf("Client-Agent" to "ShiroFreeAIAgentAndroid:2.0:t.me/zzaev")
        )
    )
}

@Serializable
data class AgentSettings(
    val activeProviderId: String = DefaultProviders.APIS_FREE_LLM_ID,
    val language: AppLanguage = AppLanguage.AR,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val backgroundPreset: BackgroundPreset = BackgroundPreset.AURORA_MIDNIGHT,
    val customBackgroundPath: String? = null,
    val backgroundDimAlpha: Float = 0.55f,
    val agentModeEnabled: Boolean = true,
    val autoFallbackEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val autoSpeakReplies: Boolean = false,
    val maxAgentSteps: Int = 5,
    val temperature: Float = 0.7f,
    val maxTokens: Int = 1024,
    val customSystemPrompt: String = DEFAULT_SYSTEM_PROMPT_AR,
    val disabledTools: Set<String> = emptySet()
) {
    companion object {
        const val DEFAULT_SYSTEM_PROMPT_AR =
            "أنت وكيل ذكاء اصطناعي ذكي ومساعد شخصي يعمل على أندرويد من تطوير Shiro (شيرو). أجب بوضوح ودقة وبنفس لغة المستخدم. يمكنك تحليل الملفات المرفقة والرد على الرسائل والمكالمات الصوتية واستخدام الأدوات المتاحة (الآلة الحاسبة، الذاكرة، قراءة الويب، إرسال الإشعارات، الوقت ومعلومات الجهاز)."
        const val DEFAULT_SYSTEM_PROMPT_EN =
            "You are a smart Android AI Agent developed by Shiro. Respond clearly and accurately in the user's language. You can analyze attached files, handle voice messages and live voice calls, and use built-in tools (calculator, memory notes, web fetch, notifications, datetime, and device info)."
    }
}

object DeveloperCredits {
    const val NAME = "𝑺𝒉𝒊𝒓𝒐 | شِــيــرُو"
    const val ROLE = "Developer"
    const val TELEGRAM_HANDLE = "t.me/zzaev"
    const val TELEGRAM_URL = "https://t.me/zzaev"
    const val CHANNEL_LABEL = "Telegram channel"
    const val CHANNEL_URL = "https://t.me/ueeouz"
}
