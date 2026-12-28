package com.freeai.agent.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freeai.agent.FreeAIAgentApp
import com.freeai.agent.agent.AgentTool
import com.freeai.agent.data.model.AgentNote
import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.data.model.AppLanguage
import com.freeai.agent.data.model.BackgroundPreset
import com.freeai.agent.data.model.ChatMessage
import com.freeai.agent.data.model.ChatSession
import com.freeai.agent.data.model.FileAttachment
import com.freeai.agent.data.model.MessageRole
import com.freeai.agent.data.model.ProviderConfig
import com.freeai.agent.data.model.ToolExecutionRecord
import com.freeai.agent.data.network.ConnectionTestResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProviderActionState(
    val isTesting: Boolean = false,
    val isFetchingModels: Boolean = false,
    val lastTestResult: ConnectionTestResult? = null,
    val fetchError: String? = null
)

enum class VoiceCallPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FreeAIAgentApp
    private val repository = app.repository
    private val llmClient = app.llmClient
    private val agentEngine = app.agentEngine
    private val notificationManager = app.notificationManager
    private val voiceManager = app.voiceManager
    private val fileProcessor = app.fileProcessor

    val allTools: List<AgentTool> = app.toolRegistry.allTools()
    val providers: StateFlow<List<ProviderConfig>> = repository.providers
    val settings: StateFlow<AgentSettings> = repository.settings
    val sessions: StateFlow<List<ChatSession>> = repository.sessions
    val notes: StateFlow<List<AgentNote>> = repository.notes

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking

    private val _activeSessionId = MutableStateFlow(repository.sessions.value.first().id)
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    val currentSession: StateFlow<ChatSession> = combine(sessions, activeSessionId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.first()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), repository.sessions.value.first())

    val activeProvider: StateFlow<ProviderConfig> = combine(providers, settings) { list, cfg ->
        list.firstOrNull { it.id == cfg.activeProviderId } ?: list.first()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), repository.providers.value.first())

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _liveStatus = MutableStateFlow("")
    val liveStatus: StateFlow<String> = _liveStatus.asStateFlow()

    private val _liveToolSteps = MutableStateFlow<List<ToolExecutionRecord>>(emptyList())
    val liveToolSteps: StateFlow<List<ToolExecutionRecord>> = _liveToolSteps.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<FileAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<FileAttachment>> = _pendingAttachments.asStateFlow()

    private val _isInVoiceCall = MutableStateFlow(false)
    val isInVoiceCall: StateFlow<Boolean> = _isInVoiceCall.asStateFlow()

    private val _voiceCallPhase = MutableStateFlow(VoiceCallPhase.IDLE)
    val voiceCallPhase: StateFlow<VoiceCallPhase> = _voiceCallPhase.asStateFlow()

    private val _voiceCallMuted = MutableStateFlow(false)
    val voiceCallMuted: StateFlow<Boolean> = _voiceCallMuted.asStateFlow()

    private val _voiceCallLastUser = MutableStateFlow("")
    val voiceCallLastUser: StateFlow<String> = _voiceCallLastUser.asStateFlow()

    private val _voiceCallLastAi = MutableStateFlow("")
    val voiceCallLastAi: StateFlow<String> = _voiceCallLastAi.asStateFlow()

    private val _providerStates = MutableStateFlow<Map<String, ProviderActionState>>(emptyMap())
    val providerStates: StateFlow<Map<String, ProviderActionState>> = _providerStates.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var activeRunJob: Job? = null

    init {
        refreshAllModelsSilently()
    }

    private fun refreshAllModelsSilently() {
        viewModelScope.launch {
            providers.value.forEach { provider ->
                try {
                    val models = llmClient.fetchModels(provider)
                    if (models.isNotEmpty()) {
                        val chosen = if (provider.selectedModel in models) {
                            provider.selectedModel
                        } else {
                            models.first()
                        }
                        repository.saveProvider(
                            provider.copy(
                                discoveredModels = models,
                                selectedModel = chosen
                            )
                        )
                    }
                } catch (_: Exception) {
                    // Keep built-in live catalog if offline at startup
                }
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun selectSession(sessionId: String) {
        _activeSessionId.value = sessionId
    }

    fun createNewSession() {
        viewModelScope.launch {
            val title = if (settings.value.language == AppLanguage.AR) "محادثة جديدة" else "New Chat"
            val newSession = ChatSession(title = title)
            repository.upsertSession(newSession)
            _activeSessionId.value = newSession.id
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(sessionId)
            val remaining = repository.sessions.value
            if (_activeSessionId.value == sessionId || remaining.none { it.id == _activeSessionId.value }) {
                _activeSessionId.value = remaining.first().id
            }
        }
    }

    fun selectProvider(providerId: String) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(activeProviderId = providerId) }
        }
    }

    fun selectModelForProvider(providerId: String, model: String) {
        val current = providers.value.firstOrNull { it.id == providerId } ?: return
        viewModelScope.launch {
            repository.saveProvider(current.copy(selectedModel = model.trim()))
            repository.updateSettings { it.copy(activeProviderId = providerId) }
        }
    }

    fun saveProvider(updated: ProviderConfig) {
        viewModelScope.launch {
            repository.saveProvider(updated)
            _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                "تم حفظ إعدادات ${updated.displayName}"
            } else {
                "Saved ${updated.displayName} settings"
            }
        }
    }

    fun resetProviders() {
        viewModelScope.launch {
            repository.resetProvidersToDefault()
            _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                "تمت استعادة الإعدادات والنماذج الافتراضية"
            } else {
                "Default providers and models restored"
            }
        }
    }

    fun updateSettings(transform: (AgentSettings) -> AgentSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            repository.updateSettings { cfg ->
                val isUsingDefaultPrompt = cfg.customSystemPrompt == AgentSettings.DEFAULT_SYSTEM_PROMPT_AR ||
                    cfg.customSystemPrompt == AgentSettings.DEFAULT_SYSTEM_PROMPT_EN ||
                    cfg.customSystemPrompt.isBlank()
                val newPrompt = if (isUsingDefaultPrompt) {
                    if (language == AppLanguage.AR) AgentSettings.DEFAULT_SYSTEM_PROMPT_AR
                    else AgentSettings.DEFAULT_SYSTEM_PROMPT_EN
                } else {
                    cfg.customSystemPrompt
                }
                cfg.copy(language = language, customSystemPrompt = newPrompt)
            }
        }
    }

    fun setCustomBackgroundImage(uri: Uri) {
        viewModelScope.launch {
            val savedPath = fileProcessor.saveCustomBackgroundImage(uri)
            if (savedPath != null) {
                repository.updateSettings {
                    it.copy(
                        backgroundPreset = BackgroundPreset.CUSTOM_IMAGE,
                        customBackgroundPath = savedPath
                    )
                }
                _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                    "تم تعيين خلفية التطبيق المخصصة"
                } else {
                    "Custom background updated"
                }
            } else {
                _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                    "تعذر قراءة الصورة المختارة"
                } else {
                    "Could not load selected image"
                }
            }
        }
    }

    fun clearCustomBackgroundImage() {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    backgroundPreset = BackgroundPreset.AURORA_MIDNIGHT,
                    customBackgroundPath = null
                )
            }
        }
    }

    fun attachFile(uri: Uri) {
        viewModelScope.launch {
            try {
                val attachment = fileProcessor.processUri(uri)
                _pendingAttachments.value = _pendingAttachments.value + attachment
                _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                    "تم إرفاق: ${attachment.displayName}"
                } else {
                    "Attached: ${attachment.displayName}"
                }
            } catch (e: Exception) {
                _snackbarMessage.value = e.message ?: "Failed to attach file"
            }
        }
    }

    fun removePendingAttachment(attachmentId: String) {
        _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == attachmentId }
    }

    fun sendTestNotification() {
        val ar = settings.value.language == AppLanguage.AR
        val ok = notificationManager.sendNotification(
            title = if (ar) "وكيل شيرو الذكي" else "Shiro Free AI Agent",
            body = if (ar) {
                "الإشعارات تعمل بنجاح! سيصلك تنبيه عند ردود الوكيل وتذكيراتك."
            } else {
                "Notifications are active! You will be alerted for agent replies & reminders."
            }
        )
        _snackbarMessage.value = when {
            ok && ar -> "تم إرسال إشعار تجريبي بنجاح"
            ok -> "Test notification sent"
            ar -> "يرجى منح إذن الإشعارات للتطبيق أولاً"
            else -> "Please grant notification permission first"
        }
    }

    fun toggleToolEnabled(toolName: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.updateSettings { cfg ->
                val updated = cfg.disabledTools.toMutableSet()
                if (enabled) updated.remove(toolName) else updated.add(toolName)
                cfg.copy(disabledTools = updated)
            }
        }
    }

    fun addManualNote(title: String, content: String, tagsRaw: String) {
        if (content.isBlank()) return
        val tags = tagsRaw.split(",", "،").map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            repository.addNote(title, content, tags)
            _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                "تمت إضافة الملاحظة إلى ذاكرة الوكيل"
            } else {
                "Note saved to agent memory"
            }
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            repository.deleteNote(noteId)
        }
    }

    fun fetchModelsForProvider(provider: ProviderConfig) {
        viewModelScope.launch {
            updateProviderState(provider.id) {
                it.copy(isFetchingModels = true, fetchError = null)
            }
            try {
                val models = llmClient.fetchModels(provider)
                if (models.isNotEmpty()) {
                    val chosenModel = if (provider.selectedModel in models) {
                        provider.selectedModel
                    } else {
                        models.first()
                    }
                    repository.saveProvider(
                        provider.copy(
                            discoveredModels = models,
                            selectedModel = chosenModel
                        )
                    )
                    _snackbarMessage.value = if (settings.value.language == AppLanguage.AR) {
                        "تم تحديث ${models.size} نموذج مجاني من ${provider.displayName}"
                    } else {
                        "Updated ${models.size} free models from ${provider.displayName}"
                    }
                }
                updateProviderState(provider.id) { it.copy(isFetchingModels = false) }
            } catch (e: Exception) {
                val err = e.message ?: "Failed to fetch models"
                updateProviderState(provider.id) {
                    it.copy(isFetchingModels = false, fetchError = err)
                }
                _snackbarMessage.value = err
            }
        }
    }

    fun testProviderConnection(provider: ProviderConfig) {
        viewModelScope.launch {
            updateProviderState(provider.id) {
                it.copy(isTesting = true, fetchError = null)
            }
            val result = llmClient.testConnection(provider)
            if (result.isSuccess && result.discoveredModels.isNotEmpty()) {
                val chosenModel = if (provider.selectedModel in result.discoveredModels) {
                    provider.selectedModel
                } else {
                    result.discoveredModels.first()
                }
                repository.saveProvider(
                    provider.copy(
                        discoveredModels = result.discoveredModels,
                        selectedModel = chosenModel
                    )
                )
            }
            updateProviderState(provider.id) {
                it.copy(isTesting = false, lastTestResult = result)
            }
        }
    }

    // --- Voice Messages & TTS ---

    fun startVoiceMessageCapture() {
        if (_isRunning.value) return
        if (isListening.value) {
            voiceManager.stopListening()
            return
        }
        voiceManager.startListening(
            language = settings.value.language,
            onResult = { spokenText ->
                sendMessage(rawPrompt = spokenText, isVoice = true)
            },
            onError = { err ->
                _snackbarMessage.value = err
            }
        )
    }

    fun speakText(text: String) {
        voiceManager.speak(text, settings.value.language)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    // --- Live Voice Call Mode ---

    fun startVoiceCall() {
        _isInVoiceCall.value = true
        _voiceCallMuted.value = false
        _voiceCallLastUser.value = ""
        _voiceCallLastAi.value = ""
        _voiceCallPhase.value = VoiceCallPhase.LISTENING
        listenInVoiceCall()
    }

    fun toggleVoiceCallMute() {
        val nextMuted = !_voiceCallMuted.value
        _voiceCallMuted.value = nextMuted
        if (nextMuted) {
            voiceManager.stopListening()
            if (_voiceCallPhase.value == VoiceCallPhase.LISTENING) {
                _voiceCallPhase.value = VoiceCallPhase.IDLE
            }
        } else if (_isInVoiceCall.value && !_isRunning.value && !isSpeaking.value) {
            listenInVoiceCall()
        }
    }

    fun triggerVoiceCallListen() {
        if (!_isInVoiceCall.value) return
        voiceManager.stopSpeaking()
        _voiceCallMuted.value = false
        listenInVoiceCall()
    }

    fun endVoiceCall() {
        _isInVoiceCall.value = false
        _voiceCallPhase.value = VoiceCallPhase.IDLE
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
        stopGeneration()
    }

    private fun listenInVoiceCall() {
        if (!_isInVoiceCall.value || _voiceCallMuted.value) return
        _voiceCallPhase.value = VoiceCallPhase.LISTENING
        voiceManager.startListening(
            language = settings.value.language,
            onResult = { transcript ->
                if (!_isInVoiceCall.value) return@startListening
                _voiceCallLastUser.value = transcript
                _voiceCallPhase.value = VoiceCallPhase.THINKING
                sendMessage(
                    rawPrompt = transcript,
                    isVoice = true,
                    fromVoiceCall = true
                )
            },
            onError = { err ->
                if (_isInVoiceCall.value) {
                    _voiceCallPhase.value = VoiceCallPhase.IDLE
                    _voiceCallLastAi.value = err
                }
            }
        )
    }

    fun stopGeneration() {
        activeRunJob?.cancel()
        activeRunJob = null
        _isRunning.value = false
        _liveStatus.value = ""
        _liveToolSteps.value = emptyList()
    }

    fun sendMessage(
        rawPrompt: String,
        isVoice: Boolean = false,
        fromVoiceCall: Boolean = false
    ) {
        val attachmentsToSend = _pendingAttachments.value
        val prompt = rawPrompt.trim().ifEmpty {
            if (attachmentsToSend.isNotEmpty()) {
                if (settings.value.language == AppLanguage.AR) "حلل الملف المرفق واشرح محتواه"
                else "Analyze the attached file and summarize it"
            } else {
                ""
            }
        }
        if (prompt.isEmpty() || _isRunning.value) return

        val provider = activeProvider.value
        val currentSettings = settings.value
        val allProviders = providers.value

        _pendingAttachments.value = emptyList()

        activeRunJob = viewModelScope.launch {
            val session = currentSession.value
            val previousMessages = session.messages
            val userMsg = ChatMessage(
                role = MessageRole.USER,
                content = prompt,
                attachments = attachmentsToSend,
                isVoiceMessage = isVoice
            )
            val newTitle = if (session.messages.isEmpty()) prompt.take(38) else session.title
            val updatedWithUser = session.copy(
                title = newTitle,
                updatedAtMs = System.currentTimeMillis(),
                messages = previousMessages + userMsg
            )
            repository.upsertSession(updatedWithUser)

            _isRunning.value = true
            _liveStatus.value = if (currentSettings.language == AppLanguage.AR) "جارٍ التحضير..." else "Preparing..."
            _liveToolSteps.value = emptyList()

            try {
                val runResult = agentEngine.runTurn(
                    userPrompt = prompt,
                    history = previousMessages,
                    primaryProvider = provider,
                    allProviders = allProviders,
                    settings = currentSettings,
                    attachments = attachmentsToSend,
                    onStatusUpdate = { status -> _liveStatus.value = status },
                    onToolStep = { step -> _liveToolSteps.value = _liveToolSteps.value + step }
                )

                val fallbackPrefix = if (runResult.usedFallbackFrom != null) {
                    if (currentSettings.language == AppLanguage.AR) {
                        "⚡ تم التحويل تلقائياً من ${runResult.usedFallbackFrom} إلى ${runResult.providerUsed.displayName}\n\n"
                    } else {
                        "⚡ Auto-switched from ${runResult.usedFallbackFrom} to ${runResult.providerUsed.displayName}\n\n"
                    }
                } else {
                    ""
                }

                val finalReplyText = fallbackPrefix + runResult.finalAnswer
                val assistantMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = finalReplyText,
                    providerName = runResult.providerUsed.displayName,
                    modelName = runResult.modelUsed,
                    latencyMs = runResult.totalLatencyMs,
                    toolSteps = runResult.toolSteps,
                    isError = false
                )

                repository.upsertSession(
                    updatedWithUser.copy(
                        updatedAtMs = System.currentTimeMillis(),
                        messages = updatedWithUser.messages + assistantMsg
                    )
                )

                if (currentSettings.notificationsEnabled && !fromVoiceCall) {
                    notificationManager.sendNotification(
                        title = "${runResult.providerUsed.displayName} • ${runResult.modelUsed.substringAfterLast('/')}",
                        body = runResult.finalAnswer
                    )
                }

                if (fromVoiceCall && _isInVoiceCall.value) {
                    _voiceCallLastAi.value = runResult.finalAnswer
                    _voiceCallPhase.value = VoiceCallPhase.SPEAKING
                    voiceManager.speak(runResult.finalAnswer, currentSettings.language) {
                        if (_isInVoiceCall.value && !_voiceCallMuted.value) {
                            listenInVoiceCall()
                        } else if (_isInVoiceCall.value) {
                            _voiceCallPhase.value = VoiceCallPhase.IDLE
                        }
                    }
                } else if (currentSettings.autoSpeakReplies || isVoice) {
                    voiceManager.speak(runResult.finalAnswer, currentSettings.language)
                }
            } catch (e: Exception) {
                val errText = if (currentSettings.language == AppLanguage.AR) {
                    "حدث خطأ أثناء الاتصال بالذكاء الاصطناعي:\n${e.message ?: "خطأ غير معروف"}"
                } else {
                    "Error contacting AI provider:\n${e.message ?: "Unknown error"}"
                }
                val errorMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = errText,
                    providerName = provider.displayName,
                    modelName = provider.selectedModel,
                    toolSteps = _liveToolSteps.value,
                    isError = true
                )
                repository.upsertSession(
                    updatedWithUser.copy(
                        updatedAtMs = System.currentTimeMillis(),
                        messages = updatedWithUser.messages + errorMsg
                    )
                )
                if (fromVoiceCall && _isInVoiceCall.value) {
                    _voiceCallLastAi.value = errText
                    _voiceCallPhase.value = VoiceCallPhase.IDLE
                }
            } finally {
                _isRunning.value = false
                _liveStatus.value = ""
                _liveToolSteps.value = emptyList()
                activeRunJob = null
            }
        }
    }

    fun regenerateLastResponse() {
        if (_isRunning.value) return
        val session = currentSession.value
        val lastUserIdx = session.messages.indexOfLast { it.role == MessageRole.USER }
        if (lastUserIdx < 0) return

        val lastPrompt = session.messages[lastUserIdx].content
        val trimmedHistory = session.messages.take(lastUserIdx)

        viewModelScope.launch {
            repository.upsertSession(
                session.copy(
                    messages = trimmedHistory,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            sendMessage(lastPrompt)
        }
    }

    private fun updateProviderState(
        providerId: String,
        transform: (ProviderActionState) -> ProviderActionState
    ) {
        val currentMap = _providerStates.value.toMutableMap()
        val prev = currentMap[providerId] ?: ProviderActionState()
        currentMap[providerId] = transform(prev)
        _providerStates.value = currentMap
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
    }
}
