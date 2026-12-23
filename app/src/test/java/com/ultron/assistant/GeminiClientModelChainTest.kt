package com.ultron.assistant

import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.network.GeminiClient
import com.ultron.assistant.voice.VoiceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiClientModelChainTest {

    @Test
    fun `default model chain preserves primary and deduplicates`() {
        val chain = SettingsRepository.buildModelChain("gemini-2.5-flash")
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-3.5-flash-lite", "gemini-1.5-flash"),
            chain
        )
    }

    @Test
    fun `custom fallback selected as primary avoids duplicates`() {
        val chain = SettingsRepository.buildModelChain("gemini-3.5-flash-lite")
        assertEquals(
            listOf("gemini-3.5-flash-lite", "gemini-1.5-flash", "gemini-2.5-flash"),
            chain
        )
    }

    @Test
    fun `fallback status codes retry on 400 404 429 and 5xx`() {
        assertTrue(GeminiClient.shouldRetryFallback(400))
        assertTrue(GeminiClient.shouldRetryFallback(404))
        assertTrue(GeminiClient.shouldRetryFallback(429))
        assertTrue(GeminiClient.shouldRetryFallback(500))
        assertTrue(GeminiClient.shouldRetryFallback(503))
        assertFalse(GeminiClient.shouldRetryFallback(401))
    }

    @Test
    fun `devanagari detection selects hindi voice`() {
        assertTrue(VoiceManager.containsDevanagari("नमस्ते बॉस, सब सिस्टम ऑनलाइन हैं।"))
        assertFalse(VoiceManager.containsDevanagari("Systems online, Boss."))
    }
}
