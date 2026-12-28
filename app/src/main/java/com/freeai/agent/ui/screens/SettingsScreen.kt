package com.freeai.agent.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.freeai.agent.data.model.AgentSettings
import com.freeai.agent.data.model.AppLanguage
import com.freeai.agent.data.model.BackgroundPreset
import com.freeai.agent.data.model.DeveloperCredits
import com.freeai.agent.data.model.ThemePreference
import com.freeai.agent.ui.AppStrings
import com.freeai.agent.ui.MainViewModel
import com.freeai.agent.ui.theme.SkyAccent
import com.freeai.agent.ui.theme.VioletAccent
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    strings: AppStrings,
    onPickBackgroundImage: () -> Unit,
    onRequestNotificationTest: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current
    var systemPromptDraft by remember { mutableStateOf(settings.customSystemPrompt) }

    LaunchedEffect(settings.customSystemPrompt) {
        if (systemPromptDraft != settings.customSystemPrompt) {
            systemPromptDraft = settings.customSystemPrompt
        }
    }

    val openUrl: (String) -> Unit = { url ->
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            viewModel.showMessage(url)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
            ),
            title = { Text(strings.settingsTitle, fontWeight = FontWeight.Bold) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Language Switcher
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.languageSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.AR,
                        onClick = { viewModel.setLanguage(AppLanguage.AR) },
                        label = { Text("العربية (RTL)") }
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.EN,
                        onClick = { viewModel.setLanguage(AppLanguage.EN) },
                        label = { Text("English (LTR)") }
                    )
                }
            }

            // 2. Wallpaper & Theme Settings
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.appearanceSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                Text(strings.themeModeLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.themePreference == ThemePreference.DARK,
                        onClick = { viewModel.updateSettings { it.copy(themePreference = ThemePreference.DARK) } },
                        label = { Text(strings.themeDark) }
                    )
                    FilterChip(
                        selected = settings.themePreference == ThemePreference.LIGHT,
                        onClick = { viewModel.updateSettings { it.copy(themePreference = ThemePreference.LIGHT) } },
                        label = { Text(strings.themeLight) }
                    )
                    FilterChip(
                        selected = settings.themePreference == ThemePreference.SYSTEM,
                        onClick = { viewModel.updateSettings { it.copy(themePreference = ThemePreference.SYSTEM) } },
                        label = { Text(strings.themeSystem) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                Text(strings.backgroundStyleLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                val presets = listOf(
                    BackgroundPreset.AURORA_MIDNIGHT to if (settings.language == AppLanguage.AR) "شفق ليلي" else "Aurora Midnight",
                    BackgroundPreset.CYBER_GRID to if (settings.language == AppLanguage.AR) "شبكة ذكية" else "Cyber Grid",
                    BackgroundPreset.EMERALD_NEBULA to if (settings.language == AppLanguage.AR) "زمردي هادئ" else "Emerald Nebula",
                    BackgroundPreset.ROYAL_VELVET to if (settings.language == AppLanguage.AR) "مخملي ملكي" else "Royal Velvet",
                    BackgroundPreset.CLEAN_MINIMAL to if (settings.language == AppLanguage.AR) "صافي بسيط" else "Clean Minimal"
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { (preset, label) ->
                        FilterChip(
                            selected = settings.backgroundPreset == preset,
                            onClick = { viewModel.updateSettings { it.copy(backgroundPreset = preset) } },
                            label = { Text(label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickBackgroundImage,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.chooseGalleryBg)
                    }
                    if (!settings.customBackgroundPath.isNullOrBlank()) {
                        OutlinedButton(onClick = { viewModel.clearCustomBackgroundImage() }) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (settings.backgroundPreset == BackgroundPreset.CUSTOM_IMAGE) {
                    Text(
                        text = "${strings.bgDimLabel}: ${(settings.backgroundDimAlpha * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = settings.backgroundDimAlpha,
                        onValueChange = { v ->
                            viewModel.updateSettings { it.copy(backgroundDimAlpha = v.coerceIn(0.15f, 0.85f)) }
                        },
                        valueRange = 0.15f..0.85f
                    )
                }
            }

            // 3. Voice, Calls & Notifications
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(strings.voiceAndNotifSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                ToggleSettingRow(
                    title = strings.notificationsToggleTitle,
                    description = strings.notificationsToggleDesc,
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(notificationsEnabled = enabled) }
                    }
                )

                OutlinedButton(
                    onClick = onRequestNotificationTest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(strings.testNotificationBtn)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                ToggleSettingRow(
                    title = strings.autoSpeakTitle,
                    description = strings.autoSpeakDesc,
                    checked = settings.autoSpeakReplies,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoSpeakReplies = enabled) }
                    }
                )
            }

            // 4. Agent Behavior
            SettingsCard {
                Text(strings.agentBehaviorTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                ToggleSettingRow(
                    title = strings.agentModeToggleTitle,
                    description = strings.agentModeToggleDesc,
                    checked = settings.agentModeEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(agentModeEnabled = enabled) }
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                ToggleSettingRow(
                    title = strings.fallbackToggleTitle,
                    description = strings.fallbackToggleDesc,
                    checked = settings.autoFallbackEnabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(autoFallbackEnabled = enabled) }
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                Text("${strings.maxStepsLabel}: ${settings.maxAgentSteps}", fontWeight = FontWeight.SemiBold)
                Slider(
                    value = settings.maxAgentSteps.toFloat(),
                    onValueChange = { v ->
                        viewModel.updateSettings { it.copy(maxAgentSteps = v.roundToInt().coerceIn(1, 10)) }
                    },
                    valueRange = 1f..10f,
                    steps = 8
                )

                Text("${strings.temperatureLabel}: ${"%.2f".format(settings.temperature)}", fontWeight = FontWeight.SemiBold)
                Slider(
                    value = settings.temperature,
                    onValueChange = { v ->
                        viewModel.updateSettings { it.copy(temperature = (v * 100).roundToInt() / 100f) }
                    },
                    valueRange = 0f..1.5f
                )

                Text("${strings.maxTokensLabel}: ${settings.maxTokens}", fontWeight = FontWeight.SemiBold)
                Slider(
                    value = settings.maxTokens.toFloat(),
                    onValueChange = { v ->
                        val snapped = ((v / 128f).roundToInt() * 128).coerceIn(256, 4096)
                        viewModel.updateSettings { it.copy(maxTokens = snapped) }
                    },
                    valueRange = 256f..4096f
                )
            }

            // 5. System Prompt
            SettingsCard {
                Text(strings.systemPromptTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = systemPromptDraft,
                    onValueChange = { systemPromptDraft = it },
                    minLines = 3,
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
                        Text(strings.savePromptBtn)
                    }
                    OutlinedButton(
                        onClick = {
                            val defPrompt = if (settings.language == AppLanguage.AR) {
                                AgentSettings.DEFAULT_SYSTEM_PROMPT_AR
                            } else {
                                AgentSettings.DEFAULT_SYSTEM_PROMPT_EN
                            }
                            systemPromptDraft = defPrompt
                            viewModel.updateSettings { it.copy(customSystemPrompt = defPrompt) }
                        }
                    ) {
                        Text(strings.resetDefaultBtn)
                    }
                }
            }

            // 6. Developer Credits Card (Shiro | شيرو)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ),
                border = BorderStroke(1.2.dp, SkyAccent.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = SkyAccent)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = strings.developerSectionTitle,
                            style = MaterialTheme.typography.labelLarge,
                            color = SkyAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = DeveloperCredits.NAME,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${DeveloperCredits.ROLE}  •  ${DeveloperCredits.TELEGRAM_HANDLE}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${DeveloperCredits.CHANNEL_LABEL}: ${DeveloperCredits.CHANNEL_URL}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VioletAccent
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { openUrl(DeveloperCredits.TELEGRAM_URL) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(DeveloperCredits.TELEGRAM_HANDLE)
                        }
                        OutlinedButton(
                            onClick = { openUrl(DeveloperCredits.CHANNEL_URL) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(strings.openTelegramChannel, maxLines = 1)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
