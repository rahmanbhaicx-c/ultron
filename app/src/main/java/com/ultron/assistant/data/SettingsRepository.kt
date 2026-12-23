package com.ultron.assistant.data

import android.content.Context
import android.content.SharedPreferences

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getApiKey(): String = prefs.getString(KEY_API_KEY, "")?.trim().orEmpty()

    fun getPrimaryModel(): String =
        prefs.getString(KEY_PRIMARY_MODEL, DEFAULT_PRIMARY_MODEL)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_PRIMARY_MODEL

    fun isMuted(): Boolean = prefs.getBoolean(KEY_MUTED, false)

    fun isAutoVoiceEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_VOICE, true)

    fun saveSettings(apiKey: String, primaryModel: String) {
        val normalizedModel = primaryModel.trim().ifEmpty { DEFAULT_PRIMARY_MODEL }
        prefs.edit()
            .putString(KEY_API_KEY, apiKey.trim())
            .putString(KEY_PRIMARY_MODEL, normalizedModel)
            .apply()
    }

    fun setMuted(muted: Boolean) {
        prefs.edit().putBoolean(KEY_MUTED, muted).apply()
    }

    fun setAutoVoiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_VOICE, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "ultron_prefs"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_PRIMARY_MODEL = "primary_model"
        private const val KEY_MUTED = "tts_muted"
        private const val KEY_AUTO_VOICE = "auto_voice_enabled"

        const val DEFAULT_PRIMARY_MODEL = "gemini-2.5-flash"

        val AVAILABLE_MODELS = listOf(
            "gemini-2.5-flash",
            "gemini-3.5-flash-lite",
            "gemini-1.5-flash"
        )

        val FALLBACK_CHAIN = listOf(
            "gemini-3.5-flash-lite",
            "gemini-1.5-flash"
        )

        fun buildModelChain(primaryModel: String): List<String> {
            val primary = primaryModel.trim().ifEmpty { DEFAULT_PRIMARY_MODEL }
            return buildList {
                add(primary)
                FALLBACK_CHAIN.forEach { fallback ->
                    if (fallback !in this) add(fallback)
                }
                if (DEFAULT_PRIMARY_MODEL !in this) {
                    add(DEFAULT_PRIMARY_MODEL)
                }
            }
        }
    }
}
