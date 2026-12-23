package com.ultron.assistant

import android.speech.SpeechRecognizer
import com.ultron.assistant.accessibility.UltronAccessibilityService
import com.ultron.assistant.actions.PhoneActionExecutor
import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.model.AiProvider
import com.ultron.assistant.network.GeminiClient
import com.ultron.assistant.voice.VoiceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun `openrouter default model chain includes free router and gemma fallbacks`() {
        val chain = SettingsRepository.buildModelChain("openrouter/free", AiProvider.OPENROUTER)
        assertEquals(
            listOf(
                "openrouter/free",
                "google/gemma-4-31b-it:free",
                "google/gemma-4-26b-a4b-it:free"
            ),
            chain
        )
    }

    @Test
    fun `openrouter secondary or custom primary deduplicates and falls back through openrouter free chain`() {
        val secondaryChain = SettingsRepository.buildModelChain(
            "google/gemma-4-31b-it:free",
            AiProvider.OPENROUTER
        )
        assertEquals(
            listOf(
                "google/gemma-4-31b-it:free",
                "openrouter/free",
                "google/gemma-4-26b-a4b-it:free"
            ),
            secondaryChain
        )

        val customChain = SettingsRepository.buildModelChain(
            "meta-llama/llama-3.3-70b-instruct:free",
            AiProvider.OPENROUTER
        )
        assertEquals(
            listOf(
                "meta-llama/llama-3.3-70b-instruct:free",
                "openrouter/free",
                "google/gemma-4-31b-it:free",
                "google/gemma-4-26b-a4b-it:free"
            ),
            customChain
        )
    }

    @Test
    fun `provider endpoints and openrouter headers match configuration`() {
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            GeminiClient.endpointFor(AiProvider.OPENROUTER)
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            GeminiClient.endpointFor(AiProvider.GEMINI)
        )
        assertEquals(
            mapOf(
                "HTTP-Referer" to "https://github.com/rahmanbhaicx-c/ultron",
                "X-Title" to "ULTRON Assistant"
            ),
            AiProvider.OPENROUTER.extraHeaders
        )
        assertTrue(AiProvider.GEMINI.extraHeaders.isEmpty())
        assertEquals(AiProvider.OPENROUTER, AiProvider.fromName("openrouter"))
        assertEquals(AiProvider.GEMINI, AiProvider.fromName("GEMINI"))
        assertNull(AiProvider.fromName("unknown"))
    }

    @Test
    fun `fallback status codes retry on 400 404 422 429 and 5xx`() {
        assertTrue(GeminiClient.shouldRetryFallback(400))
        assertTrue(GeminiClient.shouldRetryFallback(404))
        assertTrue(GeminiClient.shouldRetryFallback(422))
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

    @Test
    fun `voice error classification pauses auto voice only for fatal or permission errors`() {
        val (_, pauseAudio) = VoiceManager.classifyRecognitionError(SpeechRecognizer.ERROR_AUDIO)
        val (_, pausePerm) = VoiceManager.classifyRecognitionError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
        val (_, pauseServer) = VoiceManager.classifyRecognitionError(SpeechRecognizer.ERROR_SERVER)
        val (_, pauseNoMatch) = VoiceManager.classifyRecognitionError(SpeechRecognizer.ERROR_NO_MATCH)
        val (_, pauseTimeout) = VoiceManager.classifyRecognitionError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)

        assertTrue(pauseAudio)
        assertTrue(pausePerm)
        assertTrue(pauseServer)
        assertFalse(pauseNoMatch)
        assertFalse(pauseTimeout)
    }

    @Test
    fun `extractToolCalls parses OpenAI tool_calls with stringified arguments and fallback ids`() {
        val body = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": null,
                    "tool_calls": [
                      {
                        "id": "call_torch_1",
                        "type": "function",
                        "function": {
                          "name": "toggle_flashlight",
                          "arguments": "{\"enabled\": true}"
                        }
                      },
                      {
                        "type": "function",
                        "function": {
                          "name": "get_device_status",
                          "arguments": ""
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val calls = GeminiClient.extractToolCalls(body)
        assertEquals(2, calls.size)
        assertEquals("call_torch_1", calls[0].id)
        assertEquals("toggle_flashlight", calls[0].name)
        assertTrue(calls[0].arguments.getBoolean("enabled"))

        assertEquals("call_1", calls[1].id)
        assertEquals("get_device_status", calls[1].name)
        assertEquals(0, calls[1].arguments.length())
    }

    @Test
    fun `isToolsUnsupportedError detects HTTP 400 404 and 422 tool function or support errors`() {
        assertTrue(
            GeminiClient.isToolsUnsupportedError(
                400,
                """{"error":{"message":"Function calling is not supported for this model"}}"""
            )
        )
        assertTrue(
            GeminiClient.isToolsUnsupportedError(
                400,
                """{"error":{"message":"Unknown name \"tools\" at 'request'"}}"""
            )
        )
        assertTrue(
            GeminiClient.isToolsUnsupportedError(
                404,
                """{"error":{"message":"No endpoints found that support tool use","code":404}}"""
            )
        )
        assertTrue(
            GeminiClient.isToolsUnsupportedError(
                422,
                """{"error":{"message":"Provider does not support function parameters"}}"""
            )
        )
        assertFalse(
            GeminiClient.isToolsUnsupportedError(
                400,
                """{"error":{"message":"API key not valid"}}"""
            )
        )
        assertFalse(
            GeminiClient.isToolsUnsupportedError(
                404,
                """{"error":{"message":"Model not found"}}"""
            )
        )
        assertFalse(
            GeminiClient.isToolsUnsupportedError(
                429,
                """{"error":{"message":"tool quota exceeded"}}"""
            )
        )
    }

    @Test
    fun `extractErrorMessage includes openrouter metadata raw when available`() {
        val body = """
            {
              "error": {
                "message": "Provider returned error",
                "metadata": {
                  "raw": "rate limit exceeded"
                }
              }
            }
        """.trimIndent()
        assertEquals("Provider returned error (rate limit exceeded)", GeminiClient.extractErrorMessage(body))
    }

    @Test
    fun `buildToolsArray registers all 17 phone and system tools`() {
        val tools = GeminiClient.buildToolsArray()
        val names = buildSet {
            for (i in 0 until tools.length()) {
                val obj = tools.getJSONObject(i)
                assertEquals("function", obj.getString("type"))
                add(obj.getJSONObject("function").getString("name"))
            }
        }
        val expected = setOf(
            "open_app",
            "toggle_flashlight",
            "set_alarm",
            "set_timer",
            "dial_number",
            "open_url_or_search",
            "open_maps",
            "control_volume",
            "control_media",
            "open_device_panel",
            "get_device_status",
            "save_note",
            "get_notes",
            "clear_notes",
            "set_auto_voice",
            "open_settings",
            "perform_system_action"
        )
        assertEquals(expected, names)
    }

    @Test
    fun `findBestAppMatch handles exact normalized partial and fuzzy app queries`() {
        val apps = listOf(
            PhoneActionExecutor.LaunchableApp("WhatsApp", "com.whatsapp", "com.whatsapp.Main"),
            PhoneActionExecutor.LaunchableApp("YouTube", "com.google.android.youtube", "com.google.android.youtube.HomeActivity"),
            PhoneActionExecutor.LaunchableApp("Google Maps", "com.google.android.apps.maps", "com.google.android.maps.MapsActivity"),
            PhoneActionExecutor.LaunchableApp("Clock", "com.google.android.deskclock", "com.android.deskclock.DeskClock")
        )

        assertEquals("com.whatsapp", PhoneActionExecutor.findBestAppMatch("whatsapp", apps)?.packageName)
        assertEquals("com.whatsapp", PhoneActionExecutor.findBestAppMatch("whats app", apps)?.packageName)
        assertEquals("com.google.android.apps.maps", PhoneActionExecutor.findBestAppMatch("maps", apps)?.packageName)
        assertEquals("com.google.android.youtube", PhoneActionExecutor.findBestAppMatch("Youtub", apps)?.packageName)
        assertNull(PhoneActionExecutor.findBestAppMatch("NonExistentAppXYZ", apps))
        assertNotNull(PhoneActionExecutor.findBestAppMatch("com.google.android.deskclock", apps))
    }

    @Test
    fun `extractPercentFromText parses volume percentages cleanly`() {
        assertEquals(75, PhoneActionExecutor.extractPercentFromText("set 75%"))
        assertEquals(100, PhoneActionExecutor.extractPercentFromText("150"))
        assertNull(PhoneActionExecutor.extractPercentFromText("up"))
    }

    @Test
    fun `accessibility action normalization handles spaces and hyphens`() {
        assertEquals("quick_settings", UltronAccessibilityService.normalizeAction("Quick Settings"))
        assertEquals("lock_screen", UltronAccessibilityService.normalizeAction("lock-screen"))
    }
}
