package com.ultron.assistant

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultron.assistant.ui.UltronViewModel
import com.ultron.assistant.ui.screens.SettingsScreen
import com.ultron.assistant.ui.screens.UltronMainScreen
import com.ultron.assistant.ui.theme.UltronTheme

class MainActivity : ComponentActivity() {

    private val viewModel: UltronViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.BLACK),
            navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
        )

        setContent {
            UltronTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                if (uiState.showSettings) {
                    BackHandler(onBack = viewModel::closeSettings)
                    SettingsScreen(
                        uiState = uiState,
                        onProviderSelected = viewModel::onProviderSelected,
                        onApiKeyChange = viewModel::onApiKeyInputChange,
                        onPrimaryModelChange = viewModel::onPrimaryModelInputChange,
                        onAutoVoiceChange = viewModel::setAutoVoiceEnabled,
                        onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                        onSave = viewModel::saveSettings,
                        onTestApi = viewModel::testApiConnection,
                        onBack = viewModel::closeSettings
                    )
                } else {
                    UltronMainScreen(
                        uiState = uiState,
                        uiEvents = viewModel.uiEvents,
                        onInputTextChange = viewModel::onInputTextChange,
                        onSendClick = viewModel::sendCurrentInput,
                        onStartListening = viewModel::startVoiceListening,
                        onStopListening = viewModel::stopVoiceListening,
                        onGlobeOrTalkTap = viewModel::onGlobeOrTalkTapped,
                        onStepClick = viewModel::onStepClicked,
                        onFeatureClick = viewModel::onFeatureClicked,
                        onFocusTextInput = { viewModel.focusTextInput() },
                        onPermissionDenied = viewModel::onAudioPermissionDenied,
                        onToggleAutoVoice = viewModel::toggleAutoVoice,
                        onToggleMuteOrStop = viewModel::toggleMuteOrStopSpeaking,
                        onClearChat = viewModel::clearConversation,
                        onOpenSettings = viewModel::openSettings
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onAppResumed()
    }

    override fun onPause() {
        viewModel.onAppPaused()
        super.onPause()
    }
}
