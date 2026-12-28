package com.freeai.agent.data.storage

import android.content.Context
import com.freeai.agent.data.model.AgentNote
import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.data.model.ChatSession
import com.freeai.agent.data.model.DefaultProviders
import com.freeai.agent.data.model.ProviderConfig
import com.freeai.agent.data.network.OpenAiCompatibleClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

interface NotesRepository {
    fun getAllNotes(): List<AgentNote>
    suspend fun addNote(title: String, content: String, tags: List<String> = emptyList()): AgentNote
    fun searchNotes(query: String): List<AgentNote>
    suspend fun deleteNote(idOrTitle: String): Boolean
}

class AppRepository(
    context: Context,
    private val json: Json = OpenAiCompatibleClient.defaultJson()
) : NotesRepository {

    private val storageDir = File(context.filesDir, "free_ai_agent_store").apply { mkdirs() }
    private val providersFile = File(storageDir, "providers.json")
    private val settingsFile = File(storageDir, "settings.json")
    private val sessionsFile = File(storageDir, "sessions.json")
    private val notesFile = File(storageDir, "notes.json")

    private val writeLock = Mutex()

    private val _providers = MutableStateFlow(loadProviders())
    val providers: StateFlow<List<ProviderConfig>> = _providers.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AgentSettings> = _settings.asStateFlow()

    private val _sessions = MutableStateFlow(loadSessions())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val _notes = MutableStateFlow(loadNotes())
    val notes: StateFlow<List<AgentNote>> = _notes.asStateFlow()

    private fun loadProviders(): List<ProviderConfig> {
        val defaults = DefaultProviders.list()
        if (!providersFile.exists()) return defaults
        return try {
            val saved = json.decodeFromString<List<ProviderConfig>>(providersFile.readText())
            val savedById = saved.associateBy { it.id }
            defaults.map { def ->
                val existing = savedById[def.id]
                if (existing != null) {
                    def.copy(
                        baseUrl = existing.baseUrl.ifBlank { def.baseUrl },
                        apiKey = existing.apiKey.ifBlank { def.apiKey },
                        selectedModel = existing.selectedModel.ifBlank { def.selectedModel },
                        discoveredModels = existing.discoveredModels,
                        isEnabled = existing.isEnabled
                    )
                } else {
                    def
                }
            }
        } catch (_: Exception) {
            defaults
        }
    }

    private fun loadSettings(): AgentSettings {
        if (!settingsFile.exists()) return AgentSettings()
        return try {
            json.decodeFromString<AgentSettings>(settingsFile.readText())
        } catch (_: Exception) {
            AgentSettings()
        }
    }

    private fun loadSessions(): List<ChatSession> {
        if (!sessionsFile.exists()) return listOf(ChatSession())
        return try {
            val loaded = json.decodeFromString<List<ChatSession>>(sessionsFile.readText())
            if (loaded.isEmpty()) listOf(ChatSession()) else loaded.sortedByDescending { it.updatedAtMs }
        } catch (_: Exception) {
            listOf(ChatSession())
        }
    }

    private fun loadNotes(): List<AgentNote> {
        if (!notesFile.exists()) return emptyList()
        return try {
            json.decodeFromString<List<AgentNote>>(notesFile.readText())
                .sortedByDescending { it.createdAtMs }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun saveProvider(updated: ProviderConfig) {
        val current = _providers.value.toMutableList()
        val index = current.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            current[index] = updated
        } else {
            current.add(updated)
        }
        _providers.value = current
        persistJson(providersFile, json.encodeToString(current))
    }

    suspend fun resetProvidersToDefault() {
        val defaults = DefaultProviders.list()
        _providers.value = defaults
        persistJson(providersFile, json.encodeToString(defaults))
    }

    suspend fun updateSettings(transform: (AgentSettings) -> AgentSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        persistJson(settingsFile, json.encodeToString(updated))
    }

    suspend fun upsertSession(session: ChatSession) {
        val current = _sessions.value.filterNot { it.id == session.id }.toMutableList()
        current.add(0, session)
        val sorted = current.sortedByDescending { it.updatedAtMs }
        _sessions.value = sorted
        persistJson(sessionsFile, json.encodeToString(sorted))
    }

    suspend fun deleteSession(sessionId: String) {
        val remaining = _sessions.value.filterNot { it.id == sessionId }
        val finalSessions = remaining.ifEmpty { listOf(ChatSession()) }
        _sessions.value = finalSessions
        persistJson(sessionsFile, json.encodeToString(finalSessions))
    }

    override fun getAllNotes(): List<AgentNote> = _notes.value

    override suspend fun addNote(title: String, content: String, tags: List<String>): AgentNote {
        val note = AgentNote(
            title = title.trim().ifEmpty { "ملاحظة بدون عنوان" },
            content = content.trim(),
            tags = tags.map { it.trim() }.filter { it.isNotEmpty() }
        )
        val updated = listOf(note) + _notes.value
        _notes.value = updated
        persistJson(notesFile, json.encodeToString(updated))
        return note
    }

    override fun searchNotes(query: String): List<AgentNote> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return _notes.value
        return _notes.value.filter { note ->
            note.title.lowercase().contains(q) ||
                note.content.lowercase().contains(q) ||
                note.tags.any { it.lowercase().contains(q) }
        }
    }

    override suspend fun deleteNote(idOrTitle: String): Boolean {
        val needle = idOrTitle.trim().lowercase()
        val before = _notes.value
        val after = before.filterNot {
            it.id.equals(idOrTitle.trim(), ignoreCase = true) ||
                it.title.lowercase() == needle
        }
        if (after.size == before.size) return false
        _notes.value = after
        persistJson(notesFile, json.encodeToString(after))
        return true
    }

    private suspend fun persistJson(targetFile: File, payload: String) = withContext(Dispatchers.IO) {
        writeLock.withLock {
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
            tempFile.writeText(payload, Charsets.UTF_8)
            if (!tempFile.renameTo(targetFile)) {
                targetFile.writeText(payload, Charsets.UTF_8)
                tempFile.delete()
            }
        }
    }
}
