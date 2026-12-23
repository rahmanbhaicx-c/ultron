package com.ultron.assistant.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ultron.assistant.accessibility.UltronAccessibilityService
import com.ultron.assistant.actions.PhoneActionExecutor
import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.model.AiProvider
import com.ultron.assistant.model.ApiTestResult
import com.ultron.assistant.model.AssistantState
import com.ultron.assistant.model.ChatMessage
import com.ultron.assistant.model.MessageRole
import com.ultron.assistant.network.GeminiClient
import com.ultron.assistant.voice.VoiceManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class UltronUiState(
    val assistantState: AssistantState = AssistantState.IDLE,
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val partialSpeechText: String = "",
    val voiceRms: Float = 0f,
    val isMuted: Boolean = false,
    val isAutoVoiceEnabled: Boolean = true,
    val activeProvider: AiProvider = AiProvider.OPENROUTER,
    val selectedProviderInput: AiProvider = AiProvider.OPENROUTER,
    val hasApiKey: Boolean = false,
    val apiKeyInput: String = "",
    val primaryModelInput: String = AiProvider.OPENROUTER.defaultModel,
    val activeModel: String = AiProvider.OPENROUTER.defaultModel,
    val showSettings: Boolean = false,
    val isTestingApi: Boolean = false,
    val testResult: ApiTestResult? = null,
    val statusHint: String? = null,
    val isAccessibilityEnabled: Boolean = false
)

sealed interface UltronUiEvent {
    data object RequestVoicePermissionAndListen : UltronUiEvent
    data object FocusTextInput : UltronUiEvent
}

class UltronViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    private val geminiClient = GeminiClient()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val phoneActionExecutor = PhoneActionExecutor(
        context = application,
        onSetAutoVoice = { enabled ->
            mainHandler.post { setAutoVoiceEnabled(enabled) }
        },
        onOpenUltronSettings = {
            mainHandler.post { openSettings() }
        }
    )

    private val initialProvider = settingsRepository.getActiveProvider()

    private val _uiState = MutableStateFlow(
        UltronUiState(
            isMuted = settingsRepository.isMuted(),
            isAutoVoiceEnabled = settingsRepository.isAutoVoiceEnabled(),
            activeProvider = initialProvider,
            selectedProviderInput = initialProvider,
            hasApiKey = settingsRepository.getApiKey(initialProvider).isNotEmpty(),
            apiKeyInput = settingsRepository.getApiKey(initialProvider),
            primaryModelInput = settingsRepository.getPrimaryModel(initialProvider),
            activeModel = settingsRepository.getPrimaryModel(initialProvider),
            isAccessibilityEnabled = UltronAccessibilityService.isServiceEnabled(application)
        )
    )
    val uiState: StateFlow<UltronUiState> = _uiState.asStateFlow()

    private val _uiEvents = MutableSharedFlow<UltronUiEvent>(extraBufferCapacity = 8)
    val uiEvents: SharedFlow<UltronUiEvent> = _uiEvents.asSharedFlow()

    private var autoListenJob: Job? = null
    private var isAppInForeground: Boolean = true
    private val draftApiKeys = mutableMapOf<AiProvider, String>()
    private val draftPrimaryModels = mutableMapOf<AiProvider, String>()

    private val voiceManager: VoiceManager = VoiceManager(
        context = application,
        onSpeakingChanged = { speaking ->
            _uiState.update { current ->
                val nextState = when {
                    speaking -> AssistantState.SPEAKING
                    current.assistantState == AssistantState.SPEAKING -> AssistantState.IDLE
                    else -> current.assistantState
                }
                current.copy(assistantState = nextState)
            }
        },
        onSpeechCompleted = { isGreeting ->
            scheduleAutoListenIfEligible(isGreeting)
        },
        onListeningChanged = { listening ->
            _uiState.update { current ->
                val nextState = when {
                    listening -> AssistantState.LISTENING
                    current.assistantState == AssistantState.LISTENING -> AssistantState.IDLE
                    else -> current.assistantState
                }
                current.copy(
                    assistantState = nextState,
                    voiceRms = if (listening) current.voiceRms else 0f
                )
            }
        },
        onPartialSpeech = { partial ->
            _uiState.update { it.copy(partialSpeechText = partial) }
        },
        onFinalSpeech = { spokenText ->
            _uiState.update { it.copy(partialSpeechText = "", statusHint = null) }
            sendMessage(spokenText)
        },
        onVoiceError = { errorMsg, shouldPauseAutoVoice ->
            autoListenJob?.cancel()
            if (shouldPauseAutoVoice) {
                settingsRepository.setAutoVoiceEnabled(false)
                _uiState.update {
                    it.copy(
                        isAutoVoiceEnabled = false,
                        statusHint = errorMsg,
                        partialSpeechText = ""
                    )
                }
                _uiEvents.tryEmit(UltronUiEvent.FocusTextInput)
            } else {
                _uiState.update {
                    it.copy(
                        statusHint = errorMsg,
                        partialSpeechText = ""
                    )
                }
            }
        },
        onRmsChanged = { rms ->
            _uiState.update { it.copy(voiceRms = rms) }
        }
    )

    init {
        voiceManager.setMuted(_uiState.value.isMuted)
    }

    private fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun scheduleAutoListenIfEligible(isGreeting: Boolean) {
        val state = _uiState.value
        if (!state.isAutoVoiceEnabled ||
            state.isMuted ||
            !isAppInForeground ||
            state.showSettings ||
            !hasAudioPermission() ||
            !voiceManager.isRecognitionAvailable()
        ) {
            return
        }
        if (isGreeting && !state.hasApiKey) {
            return
        }

        autoListenJob?.cancel()
        autoListenJob = viewModelScope.launch {
            delay(AUTO_LISTEN_DELAY_MS)
            val latest = _uiState.value
            if (latest.isAutoVoiceEnabled &&
                !latest.isMuted &&
                isAppInForeground &&
                !latest.showSettings &&
                latest.assistantState == AssistantState.IDLE &&
                hasAudioPermission()
            ) {
                voiceManager.startListening()
            }
        }
    }

    fun onInputTextChange(text: String) {
        _uiState.update { it.copy(inputText = text, statusHint = null) }
    }

    fun sendCurrentInput() {
        val text = _uiState.value.inputText.trim()
        if (text.isEmpty()) return
        _uiState.update { it.copy(inputText = "", statusHint = null) }
        sendMessage(text)
    }

    fun sendMessage(rawText: String) {
        val userText = rawText.trim()
        if (userText.isEmpty()) return
        if (_uiState.value.assistantState == AssistantState.PROCESSING) return

        autoListenJob?.cancel()
        voiceManager.stopSpeaking()

        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            text = userText
        )

        val priorHistory = _uiState.value.messages
        _uiState.update {
            it.copy(
                messages = it.messages + userMessage,
                assistantState = AssistantState.PROCESSING,
                statusHint = null
            )
        }

        val activeProvider = settingsRepository.getActiveProvider()
        val apiKey = settingsRepository.getApiKey(activeProvider)
        val primaryModel = settingsRepository.getPrimaryModel(activeProvider)

        viewModelScope.launch {
            val result = geminiClient.sendMessage(
                apiKey = apiKey,
                primaryModel = primaryModel,
                history = priorHistory,
                userMessage = userText,
                provider = activeProvider,
                onExecuteTool = { toolName, arguments ->
                    phoneActionExecutor.executeTool(toolName, arguments)
                }
            )

            val accessibilityEnabled = UltronAccessibilityService.isServiceEnabled(getApplication())

            result.fold(
                onSuccess = { response ->
                    val assistantMessage = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = MessageRole.ASSISTANT,
                        text = response.reply,
                        modelUsed = response.modelUsed
                    )
                    _uiState.update {
                        it.copy(
                            messages = it.messages + assistantMessage,
                            assistantState = AssistantState.IDLE,
                            activeModel = response.modelUsed,
                            isAccessibilityEnabled = accessibilityEnabled
                        )
                    }
                    voiceManager.speak(response.reply, isGreeting = false)
                },
                onFailure = { error ->
                    val errorText = error.message ?: "Request failed, Boss."
                    val errorMessage = ChatMessage(
                        id = UUID.randomUUID().toString(),
                        role = MessageRole.SYSTEM_ERROR,
                        text = errorText
                    )
                    _uiState.update {
                        it.copy(
                            messages = it.messages + errorMessage,
                            assistantState = AssistantState.IDLE,
                            statusHint = errorText,
                            isAccessibilityEnabled = accessibilityEnabled
                        )
                    }
                }
            )
        }
    }

    fun onGlobeOrTalkTapped() {
        when (_uiState.value.assistantState) {
            AssistantState.LISTENING -> stopVoiceListening()
            AssistantState.PROCESSING -> {
                _uiState.update { it.copy(statusHint = "Processing your previous command, Boss.") }
            }
            AssistantState.IDLE,
            AssistantState.SPEAKING -> {
                autoListenJob?.cancel()
                voiceManager.stopSpeaking()
                _uiEvents.tryEmit(UltronUiEvent.RequestVoicePermissionAndListen)
            }
        }
    }

    fun onStepClicked(stepNumber: Int) {
        when (stepNumber) {
            1 -> {
                _uiState.update {
                    it.copy(
                        statusHint = "Step 1 ready, Boss. Open Settings to link your ${it.activeProvider.displayName} Brain."
                    )
                }
            }
            2 -> openSettings()
            3 -> focusTextInput("Type a command below, Boss.")
            4 -> {
                openSettings()
                val provider = settingsRepository.getActiveProvider()
                if (settingsRepository.getApiKey(provider).isNotEmpty()) {
                    testApiConnection()
                }
            }
            5 -> onGlobeOrTalkTapped()
        }
    }

    fun onFeatureClicked(featureKey: String) {
        when (featureKey) {
            "voice" -> onGlobeOrTalkTapped()
            "smart" -> focusTextInput("Ask Ultron anything below, Boss.")
            "control" -> openSettings()
        }
    }

    fun focusTextInput(hint: String? = null) {
        if (!hint.isNullOrBlank()) {
            _uiState.update { it.copy(statusHint = hint) }
        }
        _uiEvents.tryEmit(UltronUiEvent.FocusTextInput)
    }

    fun startVoiceListening() {
        autoListenJob?.cancel()
        _uiState.update { it.copy(statusHint = null) }
        voiceManager.startListening()
    }

    fun stopVoiceListening() {
        autoListenJob?.cancel()
        voiceManager.stopListening()
    }

    fun onAudioPermissionDenied() {
        autoListenJob?.cancel()
        settingsRepository.setAutoVoiceEnabled(false)
        _uiState.update {
            it.copy(
                isAutoVoiceEnabled = false,
                statusHint = "Microphone permission denied. Auto Voice paused; text input is ready, Boss."
            )
        }
        _uiEvents.tryEmit(UltronUiEvent.FocusTextInput)
    }

    fun toggleAutoVoice() {
        setAutoVoiceEnabled(!_uiState.value.isAutoVoiceEnabled)
    }

    fun setAutoVoiceEnabled(enabled: Boolean) {
        settingsRepository.setAutoVoiceEnabled(enabled)
        if (!enabled) {
            autoListenJob?.cancel()
        }
        _uiState.update {
            it.copy(
                isAutoVoiceEnabled = enabled,
                statusHint = if (enabled) {
                    "Auto Voice ON — Ultron will listen after replying."
                } else {
                    "Auto Voice OFF — tap globe or mic to talk."
                }
            )
        }
    }

    fun toggleMuteOrStopSpeaking() {
        autoListenJob?.cancel()
        if (_uiState.value.assistantState == AssistantState.SPEAKING) {
            voiceManager.stopSpeaking()
            return
        }
        val nextMuted = !_uiState.value.isMuted
        settingsRepository.setMuted(nextMuted)
        voiceManager.setMuted(nextMuted)
        _uiState.update {
            it.copy(
                isMuted = nextMuted,
                statusHint = if (nextMuted) "Voice output muted." else "Voice output active."
            )
        }
    }

    fun clearConversation() {
        autoListenJob?.cancel()
        voiceManager.stopSpeaking()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                statusHint = "Memory wiped, Boss."
            )
        }
    }

    fun openSettings() {
        autoListenJob?.cancel()
        voiceManager.stopListening()
        val accessibilityEnabled = UltronAccessibilityService.isServiceEnabled(getApplication())
        val activeProvider = settingsRepository.getActiveProvider()
        draftApiKeys.clear()
        draftPrimaryModels.clear()
        _uiState.update {
            it.copy(
                showSettings = true,
                activeProvider = activeProvider,
                selectedProviderInput = activeProvider,
                apiKeyInput = settingsRepository.getApiKey(activeProvider),
                primaryModelInput = settingsRepository.getPrimaryModel(activeProvider),
                testResult = null,
                isAccessibilityEnabled = accessibilityEnabled
            )
        }
    }

    fun openAccessibilitySettings() {
        val opened = UltronAccessibilityService.openAccessibilitySettings(getApplication())
        if (!opened) {
            _uiState.update {
                it.copy(statusHint = "Could not open Android Accessibility Settings on this device.")
            }
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun onProviderSelected(provider: AiProvider) {
        val current = _uiState.value
        if (current.selectedProviderInput == provider) return

        draftApiKeys[current.selectedProviderInput] = current.apiKeyInput
        draftPrimaryModels[current.selectedProviderInput] = current.primaryModelInput

        val nextKey = draftApiKeys[provider] ?: settingsRepository.getApiKey(provider)
        val nextModel = draftPrimaryModels[provider] ?: settingsRepository.getPrimaryModel(provider)

        _uiState.update {
            it.copy(
                selectedProviderInput = provider,
                apiKeyInput = nextKey,
                primaryModelInput = nextModel,
                testResult = null
            )
        }
    }

    fun onApiKeyInputChange(value: String) {
        _uiState.update {
            draftApiKeys[it.selectedProviderInput] = value
            it.copy(apiKeyInput = value, testResult = null)
        }
    }

    fun onPrimaryModelInputChange(value: String) {
        _uiState.update {
            draftPrimaryModels[it.selectedProviderInput] = value
            it.copy(primaryModelInput = value, testResult = null)
        }
    }

    fun saveSettings() {
        val state = _uiState.value
        val provider = state.selectedProviderInput
        settingsRepository.saveSettings(
            apiKey = state.apiKeyInput,
            primaryModel = state.primaryModelInput,
            provider = provider
        )
        val savedKey = settingsRepository.getApiKey(provider)
        val savedModel = settingsRepository.getPrimaryModel(provider)
        draftApiKeys[provider] = savedKey
        draftPrimaryModels[provider] = savedModel
        _uiState.update {
            it.copy(
                activeProvider = provider,
                selectedProviderInput = provider,
                apiKeyInput = savedKey,
                primaryModelInput = savedModel,
                activeModel = savedModel,
                hasApiKey = savedKey.isNotEmpty(),
                statusHint = "${provider.displayName} settings saved, Boss."
            )
        }
    }

    fun testApiConnection() {
        val state = _uiState.value
        if (state.isTestingApi) return

        val provider = state.selectedProviderInput
        val keyToTest = state.apiKeyInput.trim()
        val modelToTest = state.primaryModelInput.trim()
            .ifEmpty { provider.defaultModel }

        _uiState.update { it.copy(isTestingApi = true, testResult = null) }

        viewModelScope.launch {
            val result = geminiClient.testConnection(
                apiKey = keyToTest,
                primaryModel = modelToTest,
                provider = provider
            )
            _uiState.update {
                it.copy(
                    isTestingApi = false,
                    testResult = result
                )
            }
        }
    }

    fun onAppPaused() {
        isAppInForeground = false
        autoListenJob?.cancel()
        voiceManager.stopListening()
    }

    fun onAppResumed() {
        isAppInForeground = true
        val accessibilityEnabled = UltronAccessibilityService.isServiceEnabled(getApplication())
        _uiState.update {
            if (it.isAccessibilityEnabled == accessibilityEnabled) {
                it
            } else {
                it.copy(isAccessibilityEnabled = accessibilityEnabled)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        autoListenJob?.cancel()
        voiceManager.release()
    }

    companion object {
        private const val AUTO_LISTEN_DELAY_MS = 400L
    }
}
