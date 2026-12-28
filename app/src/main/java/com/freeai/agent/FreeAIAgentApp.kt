package com.freeai.agent

import android.app.Application
import com.freeai.agent.agent.AgentEngine
import com.freeai.agent.agent.CalculatorTool
import com.freeai.agent.agent.DateTimeTool
import com.freeai.agent.agent.DeleteNoteTool
import com.freeai.agent.agent.DeviceInfoTool
import com.freeai.agent.agent.ListNotesTool
import com.freeai.agent.agent.SaveNoteTool
import com.freeai.agent.agent.SearchNotesTool
import com.freeai.agent.agent.ToolRegistry
import com.freeai.agent.agent.WebFetchTool
import com.freeai.agent.data.network.OpenAiCompatibleClient
import com.freeai.agent.data.storage.AppRepository

class FreeAIAgentApp : Application() {

    lateinit var repository: AppRepository
        private set

    lateinit var llmClient: OpenAiCompatibleClient
        private set

    lateinit var toolRegistry: ToolRegistry
        private set

    lateinit var agentEngine: AgentEngine
        private set

    override fun onCreate() {
        super.onCreate()
        repository = AppRepository(this)
        llmClient = OpenAiCompatibleClient()
        toolRegistry = ToolRegistry(
            listOf(
                CalculatorTool(),
                DateTimeTool(),
                WebFetchTool(),
                SaveNoteTool(repository),
                ListNotesTool(repository),
                SearchNotesTool(repository),
                DeleteNoteTool(repository),
                DeviceInfoTool(this)
            )
        )
        agentEngine = AgentEngine(
            llmClient = llmClient,
            toolRegistry = toolRegistry
        )
    }
}
