package com.freeai.agent.agent

import kotlinx.serialization.json.JsonObject
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class DateTimeTool : AgentTool {
    override val name: String = "device_datetime"
    override val displayNameAr: String = "التاريخ والوقت"
    override val description: String =
        "Returns the current local date, time, day of week, timezone, and Unix epoch timestamp."
    override val descriptionAr: String =
        "جلب التاريخ والوقت الحاليين بدقة والمنطقة الزمنية للجهاز."
    override val parameterSchemaHint: String = "{}"

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val now = ZonedDateTime.now(ZoneId.systemDefault())
        val iso = now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
        val dayAr = now.format(DateTimeFormatter.ofPattern("EEEE، d MMMM yyyy - HH:mm:ss", Locale("ar")))
        val dayEn = now.format(DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy HH:mm:ss z", Locale.ENGLISH))
        return ToolResult(
            output = buildString {
                appendLine("التاريخ والوقت (AR): $dayAr")
                appendLine("DateTime (EN): $dayEn")
                appendLine("ISO-8601: $iso")
                appendLine("Timezone: ${now.zone.id}")
                append("Unix Epoch Seconds: ${now.toEpochSecond()}")
            }
        )
    }
}
