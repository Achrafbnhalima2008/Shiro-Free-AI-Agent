package com.freeai.agent.agent

import com.freeai.agent.platform.NotificationSender
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

class NotificationTool(private val sender: NotificationSender) : AgentTool {
    override val name: String = "send_notification"
    override val displayNameAr: String = "إرسال إشعار للهاتف"
    override val description: String =
        "Sends a real Android notification to the user's device with a title and message body."
    override val descriptionAr: String =
        "إرسال إشعار فوري على شاشة الهاتف لتنبيه أو تذكير المستخدم."
    override val parameterSchemaHint: String = """{"title": "string", "message": "string"}"""

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val title = arguments["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val message = arguments["message"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: arguments["body"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: ""

        if (message.isEmpty()) {
            return ToolResult("خطأ: يجب تمرير نص الإشعار في message.", isError = true)
        }

        val sent = sender.sendNotification(
            title = title.ifEmpty { "تذكير من الوكيل الذكي" },
            body = message
        )
        return if (sent) {
            ToolResult("تم إرسال الإشعار بنجاح: [$title] - $message")
        } else {
            ToolResult(
                "تعذر إرسال الإشعار لأن إذن الإشعارات غير ممنوح للتطبيق. يرجى تفعيله من الإعدادات.",
                isError = true
            )
        }
    }
}
