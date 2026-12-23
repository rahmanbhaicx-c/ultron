package com.ultron.assistant.model

enum class AiProvider(
    val displayName: String,
    val shortLabel: String,
    val endpointUrl: String,
    val defaultModel: String,
    val availableModels: List<String>,
    val fallbackChain: List<String>,
    val extraHeaders: Map<String, String> = emptyMap()
) {
    OPENROUTER(
        displayName = "OpenRouter Free",
        shortLabel = "OpenRouter (Free)",
        endpointUrl = "https://openrouter.ai/api/v1/chat/completions",
        defaultModel = "openrouter/free",
        availableModels = listOf(
            "openrouter/free",
            "google/gemma-4-31b-it:free",
            "google/gemma-4-26b-a4b-it:free"
        ),
        fallbackChain = listOf(
            "openrouter/free",
            "google/gemma-4-31b-it:free",
            "google/gemma-4-26b-a4b-it:free"
        ),
        extraHeaders = mapOf(
            "HTTP-Referer" to "https://github.com/rahmanbhaicx-c/ultron",
            "X-Title" to "ULTRON Assistant"
        )
    ),
    GEMINI(
        displayName = "Google Gemini",
        shortLabel = "Google Gemini",
        endpointUrl = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
        defaultModel = "gemini-2.5-flash",
        availableModels = listOf(
            "gemini-2.5-flash",
            "gemini-3.5-flash-lite",
            "gemini-1.5-flash"
        ),
        fallbackChain = listOf(
            "gemini-3.5-flash-lite",
            "gemini-1.5-flash"
        )
    );

    companion object {
        fun fromName(name: String?): AiProvider? {
            if (name.isNullOrBlank()) return null
            return entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        }
    }
}

enum class AssistantState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM_ERROR
}

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val text: String,
    val modelUsed: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ApiTestResult(
    val success: Boolean,
    val modelUsed: String?,
    val message: String
)
