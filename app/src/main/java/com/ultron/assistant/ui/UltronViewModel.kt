package com.ultron.assistant.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.model.ApiTestResult
import com.ultron.assistant.model.AssistantState
import com.ultron.assistant.model.ChatMessage
import com.ultron.assistant.model.MessageRole
import com.ultron.assistant.network.GeminiClient
import com.ultron.assistant.voice.VoiceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    val hasApiKey: Boolean = false,
    val apiKeyInput: String = "",
    val primaryModelInput: String = SettingsRepository.DEFAULT_PRIMARY_MODEL,
    val activeModel: String = SettingsRepository.DEFAULT_PRIMARY_MODEL,
    val showSettings: Boolean = false,
    val isTestingApi: Boolean = false,
    val testResult: ApiTestResult? = null,
    val statusHint: String? = null
)

class UltronViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)
    private val geminiClient = GeminiClient()

    private val _uiState = MutableStateFlow(
        UltronUiState(
            isMuted = settingsRepository.isMuted(),
            hasApiKey = settingsRepository.getApiKey().isNotEmpty(),
            apiKeyInput = settingsRepository.getApiKey(),
            primaryModelInput = settingsRepository.getPrimaryModel(),
            activeModel = settingsRepository.getPrimaryModel()
        )
    )
    val uiState: StateFlow<UltronUiState> = _uiState.asStateFlow()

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
        onVoiceError = { errorMsg ->
            _uiState.update { it.copy(statusHint = errorMsg, partialSpeechText = "") }
        },
        onRmsChanged = { rms ->
            _uiState.update { it.copy(voiceRms = rms) }
        }
    )

    init {
        voiceManager.setMuted(_uiState.value.isMuted)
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

        val apiKey = settingsRepository.getApiKey()
        val primaryModel = settingsRepository.getPrimaryModel()

        viewModelScope.launch {
            val result = geminiClient.sendMessage(
                apiKey = apiKey,
                primaryModel = primaryModel,
                history = priorHistory,
                userMessage = userText
            )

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
                            activeModel = response.modelUsed
                        )
                    }
                    voiceManager.speak(response.reply)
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
                            statusHint = errorText
                        )
                    }
                }
            )
        }
    }

    fun startVoiceListening() {
        _uiState.update { it.copy(statusHint = null) }
        voiceManager.startListening()
    }

    fun stopVoiceListening() {
        voiceManager.stopListening()
    }

    fun onAudioPermissionDenied() {
        _uiState.update {
            it.copy(
                statusHint = "Microphone permission denied. Text input fallback is ready, Boss."
            )
        }
    }

    fun toggleMuteOrStopSpeaking() {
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
        voiceManager.stopSpeaking()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                statusHint = "Memory wiped, Boss."
            )
        }
    }

    fun openSettings() {
        _uiState.update {
            it.copy(
                showSettings = true,
                apiKeyInput = settingsRepository.getApiKey(),
                primaryModelInput = settingsRepository.getPrimaryModel(),
                testResult = null
            )
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun onApiKeyInputChange(value: String) {
        _uiState.update { it.copy(apiKeyInput = value, testResult = null) }
    }

    fun onPrimaryModelInputChange(value: String) {
        _uiState.update { it.copy(primaryModelInput = value, testResult = null) }
    }

    fun saveSettings() {
        val state = _uiState.value
        settingsRepository.saveSettings(
            apiKey = state.apiKeyInput,
            primaryModel = state.primaryModelInput
        )
        val savedKey = settingsRepository.getApiKey()
        val savedModel = settingsRepository.getPrimaryModel()
        _uiState.update {
            it.copy(
                apiKeyInput = savedKey,
                primaryModelInput = savedModel,
                activeModel = savedModel,
                hasApiKey = savedKey.isNotEmpty(),
                statusHint = "Settings saved, Boss."
            )
        }
    }

    fun testApiConnection() {
        val state = _uiState.value
        if (state.isTestingApi) return

        val keyToTest = state.apiKeyInput.trim()
        val modelToTest = state.primaryModelInput.trim()
            .ifEmpty { SettingsRepository.DEFAULT_PRIMARY_MODEL }

        _uiState.update { it.copy(isTestingApi = true, testResult = null) }

        viewModelScope.launch {
            val result = geminiClient.testConnection(
                apiKey = keyToTest,
                primaryModel = modelToTest
            )
            _uiState.update {
                it.copy(
                    isTestingApi = false,
                    testResult = result
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
