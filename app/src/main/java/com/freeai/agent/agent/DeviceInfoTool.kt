package com.freeai.agent.agent

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import kotlinx.serialization.json.JsonObject
import java.util.Locale

class DeviceInfoTool(private val context: Context) : AgentTool {
    override val name: String = "device_info"
    override val displayNameAr: String = "معلومات الجهاز"
    override val description: String =
        "Returns basic Android device info (manufacturer, model, Android version, language, battery percentage)."
    override val descriptionAr: String =
        "قراءة معلومات الجهاز الأساسية مثل الطراز وإصدار أندرويد ونسبة البطارية."
    override val parameterSchemaHint: String = "{}"

    override suspend fun execute(arguments: JsonObject): ToolResult {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val batteryPct = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val batteryText = if (batteryPct != null && batteryPct in 0..100) "$batteryPct%" else "غير متاح"

        return ToolResult(
            output = buildString {
                appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("إصدار أندرويد: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("اللغة الحالية: ${Locale.getDefault().displayName} (${Locale.getDefault().toLanguageTag()})")
                append("نسبة البطارية: $batteryText")
            }
        )
    }
}
