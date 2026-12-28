package com.freeai.agent.agent

import kotlinx.serialization.json.JsonObject

data class ToolResult(
    val output: String,
    val isError: Boolean = false
)

interface AgentTool {
    val name: String
    val displayNameAr: String
    val description: String
    val descriptionAr: String
    val parameterSchemaHint: String

    suspend fun execute(arguments: JsonObject): ToolResult
}

class ToolRegistry(private val tools: List<AgentTool>) {

    fun allTools(): List<AgentTool> = tools

    fun enabledTools(disabledNames: Set<String>): List<AgentTool> =
        tools.filterNot { it.name in disabledNames }

    fun findByName(name: String, disabledNames: Set<String> = emptySet()): AgentTool? =
        tools.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) && it.name !in disabledNames }

    fun buildToolsPromptSection(disabledNames: Set<String>): String {
        val active = enabledTools(disabledNames)
        if (active.isEmpty()) return ""

        val sb = StringBuilder()
        sb.appendLine("\n=== الأدوات المتاحة للوكيل (Available Agent Tools) ===")
        sb.appendLine("يمكنك استخدام الأدوات التالية عندما تحتاج لمعلومات دقيقة أو عمليات حسابية أو حفظ ملاحظات أو قراءة رابط ويب.")
        sb.appendLine("لاستدعاء أداة، أخرج الكتلة التالية بالضبط (JSON صالح فقط داخل الوسم):")
        sb.appendLine("""<tool_call>{"name": "TOOL_NAME", "arguments": { ... }}</tool_call>""")
        sb.appendLine("بعد استدعاء الأداة، ستحصل على نتيجتها في رسالة لاحقة داخل <tool_result>، ثم يمكنك إما استدعاء أداة أخرى أو تقديم الإجابة النهائية للمستخدم بدون وسوم <tool_call>.")
        sb.appendLine()
        active.forEach { tool ->
            sb.appendLine("- `${tool.name}`: ${tool.description}")
            sb.appendLine("  Arguments JSON: ${tool.parameterSchemaHint}")
        }
        return sb.toString()
    }
}
