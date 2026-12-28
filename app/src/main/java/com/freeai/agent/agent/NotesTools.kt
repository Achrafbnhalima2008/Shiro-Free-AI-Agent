package com.freeai.agent.agent

import com.freeai.agent.data.storage.NotesRepository
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class SaveNoteTool(private val repository: NotesRepository) : AgentTool {
    override val name: String = "save_note"
    override val displayNameAr: String = "حفظ ملاحظة في الذاكرة"
    override val description: String =
        "Saves a persistent note or memory item on the user's Android device."
    override val descriptionAr: String =
        "حفظ الملاحظات أو المعلومات المهمة في ذاكرة الوكيل الدائمة على الجهاز."
    override val parameterSchemaHint: String =
        """{"title": "string", "content": "string", "tags": ["optional", "tags"]}"""

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val title = arguments["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val content = arguments["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (content.isEmpty()) {
            return ToolResult("خطأ: يجب توفير محتوى الملاحظة في content.", isError = true)
        }
        val tags = (arguments["tags"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            .orEmpty()

        val saved = repository.addNote(
            title = title.ifEmpty { content.take(36) },
            content = content,
            tags = tags
        )
        return ToolResult("تم حفظ الملاحظة بنجاح: [${saved.title}] (ID: ${saved.id.take(8)})")
    }
}

class ListNotesTool(private val repository: NotesRepository) : AgentTool {
    override val name: String = "list_notes"
    override val displayNameAr: String = "عرض الملاحظات المحفوظة"
    override val description: String =
        "Lists all saved notes/memories stored on the device."
    override val descriptionAr: String =
        "استعراض جميع الملاحظات المحفوظة في ذاكرة الوكيل."
    override val parameterSchemaHint: String = "{}"

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val notes = repository.getAllNotes()
        if (notes.isEmpty()) {
            return ToolResult("لا توجد ملاحظات محفوظة حالياً.")
        }
        val formatted = notes.mapIndexed { idx, note ->
            val tagsPart = if (note.tags.isNotEmpty()) " [${note.tags.joinToString(", ")}]" else ""
            "${idx + 1}. ${note.title}$tagsPart\n   ${note.content}"
        }.joinToString("\n\n")
        return ToolResult("الملاحظات المحفوظة (${notes.size}):\n\n$formatted")
    }
}

class SearchNotesTool(private val repository: NotesRepository) : AgentTool {
    override val name: String = "search_notes"
    override val displayNameAr: String = "البحث في الذاكرة"
    override val description: String =
        "Searches saved notes/memories by keyword in title, content, or tags."
    override val descriptionAr: String =
        "البحث السريع داخل ملاحظات الوكيل المحفوظة."
    override val parameterSchemaHint: String = """{"query": "string"}"""

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val query = arguments["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val matches = repository.searchNotes(query)
        if (matches.isEmpty()) {
            return ToolResult("لم يتم العثور على ملاحظات مطابقة للبحث: '$query'.")
        }
        val formatted = matches.joinToString("\n\n") { "- ${it.title}: ${it.content}" }
        return ToolResult("نتائج البحث (${matches.size}):\n$formatted")
    }
}

class DeleteNoteTool(private val repository: NotesRepository) : AgentTool {
    override val name: String = "delete_note"
    override val displayNameAr: String = "حذف ملاحظة"
    override val description: String =
        "Deletes a saved note by its exact title or ID."
    override val descriptionAr: String =
        "حذف ملاحظة معينة من ذاكرة الوكيل عبر العنوان أو المعرف."
    override val parameterSchemaHint: String = """{"title_or_id": "string"}"""

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val key = arguments["title_or_id"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: arguments["title"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: ""
        if (key.isEmpty()) {
            return ToolResult("خطأ: يرجى تحديد title_or_id للحذف.", isError = true)
        }
        val deleted = repository.deleteNote(key)
        return if (deleted) {
            ToolResult("تم حذف الملاحظة '$key' بنجاح.")
        } else {
            ToolResult("لم يتم العثور على ملاحظة باسم أو معرف '$key'.", isError = true)
        }
    }
}
