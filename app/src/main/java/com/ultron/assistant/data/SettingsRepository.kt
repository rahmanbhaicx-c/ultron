package com.ultron.assistant.data

import android.content.Context
import android.content.SharedPreferences
import com.ultron.assistant.model.AiProvider

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getActiveProvider(): AiProvider {
        val saved = AiProvider.fromName(prefs.getString(KEY_ACTIVE_PROVIDER, null))
        if (saved != null) return saved
        return if (getApiKey(AiProvider.GEMINI).isNotEmpty()) {
            AiProvider.GEMINI
        } else {
            AiProvider.OPENROUTER
        }
    }

    fun setActiveProvider(provider: AiProvider) {
        prefs.edit().putString(KEY_ACTIVE_PROVIDER, provider.name).apply()
    }

    fun getApiKey(provider: AiProvider = getActiveProvider()): String {
        return prefs.getString(keyPrefFor(provider), "")?.trim().orEmpty()
    }

    fun getPrimaryModel(provider: AiProvider = getActiveProvider()): String {
        return prefs.getString(modelPrefFor(provider), provider.defaultModel)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: provider.defaultModel
    }

    fun isMuted(): Boolean = prefs.getBoolean(KEY_MUTED, false)

    fun isAutoVoiceEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_VOICE, true)

    fun saveSettings(
        apiKey: String,
        primaryModel: String,
        provider: AiProvider = getActiveProvider()
    ) {
        val normalizedModel = primaryModel.trim().ifEmpty { provider.defaultModel }
        prefs.edit()
            .putString(KEY_ACTIVE_PROVIDER, provider.name)
            .putString(keyPrefFor(provider), apiKey.trim())
            .putString(modelPrefFor(provider), normalizedModel)
            .apply()
    }

    fun setMuted(muted: Boolean) {
        prefs.edit().putBoolean(KEY_MUTED, muted).apply()
    }

    fun setAutoVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_VOICE, enabled).apply()
    }

    private fun keyPrefFor(provider: AiProvider): String {
        return when (provider) {
            AiProvider.OPENROUTER -> KEY_OPENROUTER_API_KEY
            AiProvider.GEMINI -> KEY_GEMINI_API_KEY
        }
    }

    private fun modelPrefFor(provider: AiProvider): String {
        return when (provider) {
            AiProvider.OPENROUTER -> KEY_OPENROUTER_PRIMARY_MODEL
            AiProvider.GEMINI -> KEY_GEMINI_PRIMARY_MODEL
        }
    }

    companion object {
        private const val PREFS_NAME = "ultron_prefs"
        private const val KEY_ACTIVE_PROVIDER = "active_provider"
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
        private const val KEY_OPENROUTER_API_KEY = "openrouter_api_key"
        private const val KEY_GEMINI_PRIMARY_MODEL = "primary_model"
        private const val KEY_OPENROUTER_PRIMARY_MODEL = "openrouter_primary_model"
        private const val KEY_MUTED = "tts_muted"
        private const val KEY_AUTO_VOICE = "auto_voice_enabled"

        const val DEFAULT_PRIMARY_MODEL = "gemini-2.5-flash"

        val AVAILABLE_MODELS = AiProvider.GEMINI.availableModels

        val FALLBACK_CHAIN = AiProvider.GEMINI.fallbackChain

        fun buildModelChain(
            primaryModel: String,
            provider: AiProvider = AiProvider.GEMINI
        ): List<String> {
            val primary = primaryModel.trim().ifEmpty { provider.defaultModel }
            return buildList {
                add(primary)
                provider.fallbackChain.forEach { fallback ->
                    if (fallback !in this) add(fallback)
                }
                if (provider.defaultModel !in this) {
                    add(provider.defaultModel)
                }
            }
        }
    }
}
