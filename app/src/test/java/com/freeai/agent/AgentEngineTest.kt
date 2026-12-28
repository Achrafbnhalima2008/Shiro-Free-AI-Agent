package com.freeai.agent

import com.freeai.agent.agent.AgentEngine
import com.freeai.agent.agent.CalculatorTool
import com.freeai.agent.agent.ListNotesTool
import com.freeai.agent.agent.NotificationTool
import com.freeai.agent.agent.SaveNoteTool
import com.freeai.agent.agent.ToolRegistry
import com.freeai.agent.agent.WebFetchTool
import com.freeai.agent.data.model.AgentNote
import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.data.model.AuthType
import com.freeai.agent.data.model.DefaultProviders
import com.freeai.agent.data.model.DeveloperCredits
import com.freeai.agent.data.model.FileAttachment
import com.freeai.agent.data.model.OpenAiMessage
import com.freeai.agent.data.model.OpenAiToolDefinition
import com.freeai.agent.data.model.ProviderConfig
import com.freeai.agent.data.network.ConnectionTestResult
import com.freeai.agent.data.network.LlmClient
import com.freeai.agent.data.network.LlmCompletionResult
import com.freeai.agent.data.network.OpenAiCompatibleClient
import com.freeai.agent.data.storage.NotesRepository
import com.freeai.agent.platform.NotificationSender
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AgentEngineTest {

    private class InMemoryNotesRepo : NotesRepository {
        private val items = mutableListOf<AgentNote>()
        override fun getAllNotes(): List<AgentNote> = items.toList()
        override suspend fun addNote(title: String, content: String, tags: List<String>): AgentNote {
            val note = AgentNote(title = title, content = content, tags = tags)
            items.add(0, note)
            return note
        }
        override fun searchNotes(query: String): List<AgentNote> =
            items.filter { it.title.contains(query, true) || it.content.contains(query, true) }
        override suspend fun deleteNote(idOrTitle: String): Boolean =
            items.removeIf { it.id == idOrTitle || it.title.equals(idOrTitle, true) }
    }

    @Test
    fun defaultProvidersContainOnlyTheTwoKeylessProvidersWithAllFreeModels() {
        val providers = DefaultProviders.list()
        assertEquals(2, providers.size)

        val byId = providers.associateBy { it.id }
        val apisFree = byId.getValue(DefaultProviders.APIS_FREE_LLM_ID)
        assertEquals("https://api.apillmfree.com/v1", apisFree.baseUrl)
        assertEquals(AuthType.NO_KEY, apisFree.authType)
        assertEquals("free-ai", apisFree.selectedModel)
        assertTrue(apisFree.minRequestIntervalMs >= 1000L)
        assertTrue(apisFree.isReadyToUse)

        val aiHorde = byId.getValue(DefaultProviders.AI_HORDE_ID)
        assertEquals("https://oai.aihorde.net/v1", aiHorde.baseUrl)
        assertEquals(AuthType.NO_KEY_ANONYMOUS, aiHorde.authType)
        assertEquals("0000000000", aiHorde.effectiveApiKey)
        assertTrue(aiHorde.allKnownModels.size >= 20)
        assertTrue(aiHorde.isReadyToUse)

        assertEquals("t.me/zzaev", DeveloperCredits.TELEGRAM_HANDLE)
        assertEquals("https://t.me/ueeouz", DeveloperCredits.CHANNEL_URL)
    }

    @Test
    fun calculatorToolEvaluatesComplexExpressionsAndErrorsSafely() = runTest {
        val tool = CalculatorTool()
        val r1 = tool.execute(buildJsonObject { put("expression", "(1450 * 18) / 12 + sqrt(2025)") })
        assertFalse(r1.isError)
        assertTrue(r1.output.endsWith("2220"))

        val r2 = tool.execute(buildJsonObject { put("expression", "2^10") })
        assertFalse(r2.isError)
        assertTrue(r2.output.endsWith("1024"))

        val r3 = tool.execute(buildJsonObject { put("expression", "10 / 0") })
        assertTrue(r3.isError)
    }

    @Test
    fun notificationToolSendsRealNotificationThroughSender() = runTest {
        var sentTitle = ""
        var sentBody = ""
        val fakeSender = object : NotificationSender {
            override fun sendNotification(title: String, body: String): Boolean {
                sentTitle = title
                sentBody = body
                return true
            }
        }

        val tool = NotificationTool(fakeSender)
        val res = tool.execute(
            buildJsonObject {
                put("title", "تذكير")
                put("message", "وقت الاجتماع")
            }
        )
        assertFalse(res.isError)
        assertEquals("تذكير", sentTitle)
        assertEquals("وقت الاجتماع", sentBody)
    }

    @Test
    fun agentEngineEnrichesPromptWithAttachedFileContent() = runTest {
        val registry = ToolRegistry(listOf(CalculatorTool()))
        var capturedPrompt = ""
        val fakeClient = object : LlmClient {
            override suspend fun chatCompletion(
                provider: ProviderConfig,
                messages: List<OpenAiMessage>,
                temperature: Float,
                maxTokens: Int,
                tools: List<OpenAiToolDefinition>?
            ): LlmCompletionResult {
                capturedPrompt = messages.last().content.orEmpty()
                return LlmCompletionResult("تم تحليل الملف", modelUsed = provider.selectedModel, latencyMs = 20)
            }

            override suspend fun fetchModels(provider: ProviderConfig): List<String> = emptyList()
            override suspend fun testConnection(provider: ProviderConfig): ConnectionTestResult =
                ConnectionTestResult(true, "ok", 10)
        }

        val engine = AgentEngine(fakeClient, registry)
        val providers = DefaultProviders.list()
        val file = FileAttachment(
            displayName = "notes.txt",
            mimeType = "text/plain",
            sizeBytes = 42,
            extractedText = "Hello Shiro AI Agent"
        )
        engine.runTurn(
            userPrompt = "لخّص الملف",
            history = emptyList(),
            primaryProvider = providers.first(),
            allProviders = providers,
            settings = AgentSettings(agentModeEnabled = false),
            attachments = listOf(file)
        )

        assertTrue(capturedPrompt.contains("notes.txt"))
        assertTrue(capturedPrompt.contains("Hello Shiro AI Agent"))
    }

    @Test
    fun agentEngineExecutesMultiStepToolLoop() = runTest {
        val notesRepo = InMemoryNotesRepo()
        val registry = ToolRegistry(
            listOf(
                CalculatorTool(),
                SaveNoteTool(notesRepo),
                ListNotesTool(notesRepo)
            )
        )

        var callCount = 0
        val fakeClient = object : LlmClient {
            override suspend fun chatCompletion(
                provider: ProviderConfig,
                messages: List<OpenAiMessage>,
                temperature: Float,
                maxTokens: Int,
                tools: List<OpenAiToolDefinition>?
            ): LlmCompletionResult {
                callCount++
                return when (callCount) {
                    1 -> LlmCompletionResult(
                        content = """سأحسب الناتج أولاً: <tool_call>{"name":"calculator","arguments":{"expression":"15 * 4"}}</tool_call>""",
                        modelUsed = provider.selectedModel,
                        latencyMs = 50
                    )
                    2 -> LlmCompletionResult(
                        content = """<tool_call>{"name":"save_note","arguments":{"title":"الحساب","content":"الناتج هو 60"}}</tool_call>""",
                        modelUsed = provider.selectedModel,
                        latencyMs = 40
                    )
                    else -> LlmCompletionResult(
                        content = "تم الحساب وحفظ النتيجة (60) في الملاحظات.",
                        modelUsed = provider.selectedModel,
                        latencyMs = 30
                    )
                }
            }

            override suspend fun fetchModels(provider: ProviderConfig): List<String> = emptyList()
            override suspend fun testConnection(provider: ProviderConfig): ConnectionTestResult =
                ConnectionTestResult(true, "ok", 10)
        }

        val engine = AgentEngine(fakeClient, registry)
        val providers = DefaultProviders.list()
        val result = engine.runTurn(
            userPrompt = "احسب 15 ضرب 4 واحفظه",
            history = emptyList(),
            primaryProvider = providers.first(),
            allProviders = providers,
            settings = AgentSettings(agentModeEnabled = true, maxAgentSteps = 5)
        )

        assertEquals(2, result.toolSteps.size)
        assertEquals("calculator", result.toolSteps[0].toolName)
        assertEquals("save_note", result.toolSteps[1].toolName)
        assertEquals(1, notesRepo.getAllNotes().size)
        assertTrue(result.finalAnswer.contains("60"))
    }

    @Test
    fun agentEngineFallsBackBetweenKeylessProvidersOnFailure() = runTest {
        val registry = ToolRegistry(listOf(CalculatorTool()))
        val fakeClient = object : LlmClient {
            override suspend fun chatCompletion(
                provider: ProviderConfig,
                messages: List<OpenAiMessage>,
                temperature: Float,
                maxTokens: Int,
                tools: List<OpenAiToolDefinition>?
            ): LlmCompletionResult {
                if (provider.id == DefaultProviders.AI_HORDE_ID) {
                    throw IOException("Queue full")
                }
                return LlmCompletionResult(
                    content = "أهلاً من ${provider.displayName}",
                    modelUsed = provider.selectedModel,
                    latencyMs = 25
                )
            }

            override suspend fun fetchModels(provider: ProviderConfig): List<String> = emptyList()
            override suspend fun testConnection(provider: ProviderConfig): ConnectionTestResult =
                ConnectionTestResult(true, "ok", 10)
        }

        val engine = AgentEngine(fakeClient, registry)
        val providers = DefaultProviders.list()
        val aiHorde = providers.first { it.id == DefaultProviders.AI_HORDE_ID }
        val result = engine.runTurn(
            userPrompt = "مرحبا",
            history = emptyList(),
            primaryProvider = aiHorde,
            allProviders = providers,
            settings = AgentSettings(agentModeEnabled = false, autoFallbackEnabled = true)
        )

        assertEquals(DefaultProviders.APIS_FREE_LLM_ID, result.providerUsed.id)
        assertEquals("AI Horde", result.usedFallbackFrom)
        assertTrue(result.finalAnswer.contains("APIsFreeLLM"))
    }

    @Test
    fun openAiClientParsesModelsAndEndpointsProperly() {
        val client = OpenAiCompatibleClient()
        assertEquals(
            "https://oai.aihorde.net/v1/chat/completions",
            OpenAiCompatibleClient.buildEndpoint("https://oai.aihorde.net/v1/", "chat/completions")
        )

        val standardJson = """{"data":[{"id":"free-ai"},{"id":"koboldcpp/gemma-4-E4B-it"}]}"""
        assertEquals(listOf("free-ai", "koboldcpp/gemma-4-E4B-it"), client.parseModelsList(standardJson))

        val errJson = """{"error":{"message":"Rate limit reached"}}"""
        assertEquals("Rate limit reached", client.extractErrorMessage(errJson, 429, "Too Many Requests"))

        val html = "<html><head><title>Test Page</title><script>bad()</script></head><body><h1>Hello</h1><p>World &amp; AI</p></body></html>"
        val clean = WebFetchTool.extractReadableTextFromHtml(html)
        assertTrue(clean.contains("Title: Test Page"))
        assertTrue(clean.contains("Hello"))
        assertTrue(clean.contains("World & AI"))
        assertFalse(clean.contains("bad()"))
    }
}
