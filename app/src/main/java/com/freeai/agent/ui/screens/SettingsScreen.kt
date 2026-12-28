package com.freeai.agent.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.ui.MainViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: MainViewModel) {
    val settings by viewModel.settings.collectAsState()
    var systemPromptDraft by remember { mutableStateOf(settings.customSystemPrompt) }

    LaunchedEffect(settings.customSystemPrompt) {
        if (systemPromptDraft != settings.customSystemPrompt) {
            systemPromptDraft = settings.customSystemPrompt
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("إعدادات الوكيل", fontWeight = FontWeight.Bold) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تفعيل وضع الوكيل (Agent Mode)", fontWeight = FontWeight.Bold)
                            Text(
                                text = "السماح للنموذج باستدعاء الأدوات وتنفيذ خطوات متعددة تلقائياً.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.agentModeEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(agentModeEnabled = enabled) }
                            }
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("التحويل التلقائي بين المزودين", fontWeight = FontWeight.Bold)
                            Text(
                                text = "عند تعذر المزود النشط أو تجاوز الحد، ينتقل تلقائياً لمزود مجاني آخر جاهز.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = settings.autoFallbackEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.updateSettings { it.copy(autoFallbackEnabled = enabled) }
                            }
                        )
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "الحد الأقصى لخطوات الوكيل: ${settings.maxAgentSteps}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = settings.maxAgentSteps.toFloat(),
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(maxAgentSteps = v.roundToInt().coerceIn(1, 10)) }
                        },
                        valueRange = 1f..10f,
                        steps = 8
                    )

                    Text(
                        text = "درجة الإبداع (Temperature): ${"%.2f".format(settings.temperature)}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = settings.temperature,
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(temperature = (v * 100).roundToInt() / 100f) }
                        },
                        valueRange = 0f..1.5f
                    )

                    Text(
                        text = "الحد الأقصى للرموز (Max Tokens): ${settings.maxTokens}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Slider(
                        value = settings.maxTokens.toFloat(),
                        onValueChange = { v ->
                            val snapped = ((v / 128f).roundToInt() * 128).coerceIn(256, 4096)
                            viewModel.updateSettings { it.copy(maxTokens = snapped) }
                        },
                        valueRange = 256f..4096f
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                )
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("توجيه النظام (System Prompt)", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = systemPromptDraft,
                        onValueChange = { systemPromptDraft = it },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.updateSettings { it.copy(customSystemPrompt = systemPromptDraft) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("حفظ التوجيه")
                        }
                        OutlinedButton(
                            onClick = {
                                systemPromptDraft = AgentSettings.DEFAULT_SYSTEM_PROMPT
                                viewModel.updateSettings {
                                    it.copy(customSystemPrompt = AgentSettings.DEFAULT_SYSTEM_PROMPT)
                                }
                            }
                        ) {
                            Text("افتراضي")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
