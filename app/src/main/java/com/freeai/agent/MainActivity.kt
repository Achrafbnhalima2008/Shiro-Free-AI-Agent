package com.freeai.agent

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.freeai.agent.data.model.AppLanguage
import com.freeai.agent.data.model.ThemePreference
import com.freeai.agent.ui.MainViewModel
import com.freeai.agent.ui.components.AppBackgroundLayer
import com.freeai.agent.ui.components.VoiceCallOverlay
import com.freeai.agent.ui.screens.ChatScreen
import com.freeai.agent.ui.screens.ProvidersScreen
import com.freeai.agent.ui.screens.SettingsScreen
import com.freeai.agent.ui.screens.ToolsAndMemoryScreen
import com.freeai.agent.ui.stringsFor
import com.freeai.agent.ui.theme.FreeAIAgentTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FreeAIAgentRoot()
        }
    }
}

private data class NavTab(
    val label: String,
    val icon: ImageVector
)

private enum class PendingAudioAction {
    NONE,
    VOICE_MESSAGE,
    VOICE_CALL
}

@Composable
private fun FreeAIAgentRoot(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val activeProvider by viewModel.activeProvider.collectAsState()
    val isInVoiceCall by viewModel.isInVoiceCall.collectAsState()
    val voiceCallPhase by viewModel.voiceCallPhase.collectAsState()
    val voiceCallMuted by viewModel.voiceCallMuted.collectAsState()
    val partialTranscript by viewModel.partialTranscript.collectAsState()
    val voiceCallLastUser by viewModel.voiceCallLastUser.collectAsState()
    val voiceCallLastAi by viewModel.voiceCallLastAi.collectAsState()
    val snackbarMsg by viewModel.snackbarMessage.collectAsState()

    val strings = remember(settings.language) { stringsFor(settings.language) }
    val layoutDirection = if (settings.language == AppLanguage.AR) LayoutDirection.Rtl else LayoutDirection.Ltr
    val darkTheme = when (settings.themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }

    var pendingAudioAction by remember { mutableStateOf(PendingAudioAction.NONE) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingAudioAction
        pendingAudioAction = PendingAudioAction.NONE
        if (granted) {
            when (action) {
                PendingAudioAction.VOICE_MESSAGE -> viewModel.startVoiceMessageCapture()
                PendingAudioAction.VOICE_CALL -> viewModel.startVoiceCall()
                PendingAudioAction.NONE -> {}
            }
        } else {
            viewModel.showMessage(
                if (settings.language == AppLanguage.AR) "يرجى منح إذن الميكروفون لاستخدام الصوت والمكالمات"
                else "Microphone permission is required for voice messages & calls"
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.sendTestNotification()
        } else {
            viewModel.showMessage(
                if (settings.language == AppLanguage.AR) "لم يتم منح إذن الإشعارات"
                else "Notification permission was denied"
            )
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.attachFile(uri)
        }
    }

    val bgImagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            viewModel.setCustomBackgroundImage(uri)
        }
    }

    val ensureMicAndRun: (PendingAudioAction) -> Unit = { action ->
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            when (action) {
                PendingAudioAction.VOICE_MESSAGE -> viewModel.startVoiceMessageCapture()
                PendingAudioAction.VOICE_CALL -> viewModel.startVoiceCall()
                PendingAudioAction.NONE -> {}
            }
        } else {
            pendingAudioAction = action
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val ensureNotificationsAndTest: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (hasNotif) {
                viewModel.sendTestNotification()
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            viewModel.sendTestNotification()
        }
    }

    // Request notification permission softly once on Android 13+ if enabled
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && settings.notificationsEnabled) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    FreeAIAgentTheme(darkTheme = darkTheme) {
        CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
            val tabs = remember(strings) {
                listOf(
                    NavTab(strings.tabAgent, Icons.Default.AutoAwesome),
                    NavTab(strings.tabProviders, Icons.Default.Cloud),
                    NavTab(strings.tabTools, Icons.Default.Build),
                    NavTab(strings.tabSettings, Icons.Default.Settings)
                )
            }

            var currentTab by remember { mutableIntStateOf(0) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(snackbarMsg) {
                snackbarMsg?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearSnackbar()
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                AppBackgroundLayer(
                    preset = settings.backgroundPreset,
                    customImagePath = settings.customBackgroundPath,
                    dimAlpha = settings.backgroundDimAlpha
                )

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                        ) {
                            tabs.forEachIndexed { index, tab ->
                                NavigationBarItem(
                                    selected = currentTab == index,
                                    onClick = { currentTab = index },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (currentTab) {
                            0 -> ChatScreen(
                                viewModel = viewModel,
                                strings = strings,
                                onNavigateToProviders = { currentTab = 1 },
                                onPickFile = { filePickerLauncher.launch(arrayOf("*/*")) },
                                onRequestVoiceMessage = { ensureMicAndRun(PendingAudioAction.VOICE_MESSAGE) },
                                onRequestVoiceCall = { ensureMicAndRun(PendingAudioAction.VOICE_CALL) }
                            )
                            1 -> ProvidersScreen(
                                viewModel = viewModel,
                                strings = strings
                            )
                            2 -> ToolsAndMemoryScreen(
                                viewModel = viewModel,
                                strings = strings
                            )
                            3 -> SettingsScreen(
                                viewModel = viewModel,
                                strings = strings,
                                onPickBackgroundImage = { bgImagePickerLauncher.launch("image/*") },
                                onRequestNotificationTest = ensureNotificationsAndTest
                            )
                        }
                    }
                }

                if (isInVoiceCall) {
                    VoiceCallOverlay(
                        strings = strings,
                        providerLabel = activeProvider.displayName,
                        modelLabel = activeProvider.selectedModel,
                        phase = voiceCallPhase,
                        isMuted = voiceCallMuted,
                        partialTranscript = partialTranscript,
                        lastUserText = voiceCallLastUser,
                        lastAiText = voiceCallLastAi,
                        onToggleMute = { viewModel.toggleVoiceCallMute() },
                        onTapToSpeak = { viewModel.triggerVoiceCallListen() },
                        onEndCall = { viewModel.endVoiceCall() }
                    )
                }
            }
        }
    }
}
