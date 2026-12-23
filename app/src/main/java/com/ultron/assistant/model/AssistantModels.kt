package com.ultron.assistant.model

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
