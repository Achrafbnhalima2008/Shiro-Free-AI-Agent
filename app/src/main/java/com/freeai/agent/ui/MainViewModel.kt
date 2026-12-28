package com.freeai.agent.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freeai.agent.FreeAIAgentApp
import com.freeai.agent.agent.AgentTool
import com.freeai.agent.data.model.AgentNote
import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.data.model.ChatMessage
import com.freeai.agent.data.model.ChatSession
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

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FreeAIAgentApp
    private val repository = app.repository
    private val llmClient = app.llmClient
    private val agentEngine = app.agentEngine

    val allTools: List<AgentTool> = app.toolRegistry.allTools()
    val providers: StateFlow<List<ProviderConfig>> = repository.providers
    val settings: StateFlow<AgentSettings> = repository.settings
    val sessions: StateFlow<List<ChatSession>> = repository.sessions
    val notes: StateFlow<List<AgentNote>> = repository.notes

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

    private val _providerStates = MutableStateFlow<Map<String, ProviderActionState>>(emptyMap())
    val providerStates: StateFlow<Map<String, ProviderActionState>> = _providerStates.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var activeRunJob: Job? = null

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun selectSession(sessionId: String) {
        _activeSessionId.value = sessionId
    }

    fun createNewSession() {
        viewModelScope.launch {
            val newSession = ChatSession()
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
        }
    }

    fun saveProvider(updated: ProviderConfig) {
        viewModelScope.launch {
            repository.saveProvider(updated)
            _snackbarMessage.value = "تم حفظ إعدادات ${updated.displayName}"
        }
    }

    fun resetProviders() {
        viewModelScope.launch {
            repository.resetProvidersToDefault()
            _snackbarMessage.value = "تمت استعادة الإعدادات الافتراضية للمزودين"
        }
    }

    fun updateSettings(transform: (AgentSettings) -> AgentSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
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
            _snackbarMessage.value = "تمت إضافة الملاحظة إلى ذاكرة الوكيل"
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
                    _snackbarMessage.value = "تم جلب ${models.size} نموذج من ${provider.displayName}"
                } else {
                    _snackbarMessage.value = "لم يرجع ${provider.displayName} قائمة نماذج؛ يمكنك إدخال اسم النموذج يدوياً."
                }
                updateProviderState(provider.id) { it.copy(isFetchingModels = false) }
            } catch (e: Exception) {
                val err = e.message ?: "تعذر جلب النماذج"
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

    fun stopGeneration() {
        activeRunJob?.cancel()
        activeRunJob = null
        _isRunning.value = false
        _liveStatus.value = ""
        _liveToolSteps.value = emptyList()
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _isRunning.value) return

        val provider = activeProvider.value
        val currentSettings = settings.value
        val allProviders = providers.value

        if (!provider.isReadyToUse && !currentSettings.autoFallbackEnabled) {
            _snackbarMessage.value =
                "المزود ${provider.displayName} يتطلب مفتاح API مجاني. أضفه من تبويب المزودون أو فعّل التحويل التلقائي."
            return
        }

        activeRunJob = viewModelScope.launch {
            val session = currentSession.value
            val previousMessages = session.messages
            val userMsg = ChatMessage(role = MessageRole.USER, content = prompt)
            val newTitle = if (session.messages.isEmpty()) {
                prompt.take(38)
            } else {
                session.title
            }
            val updatedWithUser = session.copy(
                title = newTitle,
                updatedAtMs = System.currentTimeMillis(),
                messages = previousMessages + userMsg
            )
            repository.upsertSession(updatedWithUser)

            _isRunning.value = true
            _liveStatus.value = "جارٍ التحضير..."
            _liveToolSteps.value = emptyList()

            try {
                val effectivePrimary = if (provider.isReadyToUse) {
                    provider
                } else {
                    allProviders.firstOrNull { it.isEnabled && it.isReadyToUse } ?: provider
                }

                val runResult = agentEngine.runTurn(
                    userPrompt = prompt,
                    history = previousMessages,
                    primaryProvider = effectivePrimary,
                    allProviders = allProviders,
                    settings = currentSettings,
                    onStatusUpdate = { status -> _liveStatus.value = status },
                    onToolStep = { step -> _liveToolSteps.value = _liveToolSteps.value + step }
                )

                val fallbackPrefix = if (runResult.usedFallbackFrom != null) {
                    "⚡ تم التحويل تلقائياً من ${runResult.usedFallbackFrom} إلى ${runResult.providerUsed.displayName}\n\n"
                } else {
                    ""
                }

                val assistantMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = fallbackPrefix + runResult.finalAnswer,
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
            } catch (e: Exception) {
                val errorMsg = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = "حدث خطأ أثناء الاتصال بالذكاء الاصطناعي:\n${e.message ?: "خطأ غير معروف"}",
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
}
