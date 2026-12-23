package com.ultron.assistant.ui.components

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import com.ultron.assistant.ui.UltronUiState
import org.json.JSONObject

class UltronBridge(
    private val onGlobeTap: () -> Unit,
    private val onStartTalkTap: () -> Unit,
    private val onOpenSettings: () -> Unit,
    private val onToggleAutoVoice: () -> Unit,
    private val onToggleMuteOrStop: () -> Unit,
    private val onFocusTextInput: () -> Unit,
    private val onStepTap: (Int) -> Unit,
    private val onFeatureTap: (String) -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onGlobeClicked() {
        mainHandler.post(onGlobeTap)
    }

    @JavascriptInterface
    fun onStartTalkClicked() {
        mainHandler.post(onStartTalkTap)
    }

    @JavascriptInterface
    fun openSettings() {
        mainHandler.post(onOpenSettings)
    }

    @JavascriptInterface
    fun toggleAutoVoice() {
        mainHandler.post(onToggleAutoVoice)
    }

    @JavascriptInterface
    fun toggleMuteOrStop() {
        mainHandler.post(onToggleMuteOrStop)
    }

    @JavascriptInterface
    fun focusTextInput() {
        mainHandler.post(onFocusTextInput)
    }

    @JavascriptInterface
    fun onStepClicked(stepNumber: Int) {
        mainHandler.post { onStepTap(stepNumber) }
    }

    @JavascriptInterface
    fun onFeatureClicked(featureKey: String?) {
        val cleanKey = featureKey.orEmpty().trim()
        mainHandler.post { onFeatureTap(cleanKey) }
    }
}

internal fun buildUltronWebStateScript(
    uiState: UltronUiState,
    statusText: String
): String {
    val payload = JSONObject().apply {
        put("state", uiState.assistantState.name)
        put("statusText", statusText)
        put("voiceRms", uiState.voiceRms.coerceIn(0f, 1f).toDouble())
        put("partialText", uiState.partialSpeechText)
        put("statusHint", uiState.statusHint.orEmpty())
        put("autoVoiceEnabled", uiState.isAutoVoiceEnabled)
        put("isMuted", uiState.isMuted)
        put("hasApiKey", uiState.hasApiKey)
        put("activeModel", uiState.activeModel)
        put("activeProvider", uiState.activeProvider.name)
        put("accessibilityEnabled", uiState.isAccessibilityEnabled)
    }
    val quotedJson = JSONObject.quote(payload.toString())
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
    return "if (window.ultronUpdateState) { window.ultronUpdateState(JSON.parse($quotedJson)); }"
}
