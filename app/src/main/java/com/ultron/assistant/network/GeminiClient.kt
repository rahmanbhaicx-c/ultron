package com.ultron.assistant.network

import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.model.ApiTestResult
import com.ultron.assistant.model.ChatMessage
import com.ultron.assistant.model.MessageRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class GeminiResponse(
    val reply: String,
    val modelUsed: String
)

class GeminiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {

    suspend fun sendMessage(
        apiKey: String,
        primaryModel: String,
        history: List<ChatMessage>,
        userMessage: String
    ): Result<GeminiResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Gemini API key is missing. Open Settings to configure it, Boss.")
            )
        }

        val messagesArray = buildMessagesArray(history, userMessage)
        val modelChain = SettingsRepository.buildModelChain(primaryModel)
        val errors = mutableListOf<String>()

        for (model in modelChain) {
            when (val attempt = executeChatCompletion(cleanKey, model, messagesArray, maxTokens = 320)) {
                is AttemptOutcome.Success -> {
                    return@withContext Result.success(GeminiResponse(attempt.text, model))
                }
                is AttemptOutcome.Failure -> {
                    errors.add("$model: ${attempt.reason}")
                    if (!attempt.shouldTryFallback) {
                        return@withContext Result.failure(IllegalStateException(attempt.reason))
                    }
                }
            }
        }

        Result.failure(
            IllegalStateException(
                "All models failed (${errors.joinToString(" | ")})"
            )
        )
    }

    suspend fun testConnection(
        apiKey: String,
        primaryModel: String
    ): ApiTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ApiTestResult(
                success = false,
                modelUsed = null,
                message = "Enter a Gemini API key before testing."
            )
        }

        val testMessages = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", ULTRON_SYSTEM_PROMPT)
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", "Status check. Respond in one short sentence.")
            })
        }

        val modelChain = SettingsRepository.buildModelChain(primaryModel)
        val errors = mutableListOf<String>()

        for (model in modelChain) {
            when (val attempt = executeChatCompletion(cleanKey, model, testMessages, maxTokens = 80)) {
                is AttemptOutcome.Success -> {
                    val fallbackNote = if (model != modelChain.first()) {
                        " (fallback from ${modelChain.first()})"
                    } else {
                        ""
                    }
                    return@withContext ApiTestResult(
                        success = true,
                        modelUsed = model,
                        message = "Connected via $model$fallbackNote: \"${attempt.text}\""
                    )
                }
                is AttemptOutcome.Failure -> {
                    errors.add("$model -> ${attempt.reason}")
                    if (!attempt.shouldTryFallback) {
                        return@withContext ApiTestResult(
                            success = false,
                            modelUsed = null,
                            message = attempt.reason
                        )
                    }
                }
            }
        }

        ApiTestResult(
            success = false,
            modelUsed = null,
            message = "Connection failed across chain:\n${errors.joinToString("\n")}"
        )
    }

    private fun buildMessagesArray(
        history: List<ChatMessage>,
        newUserMessage: String
    ): JSONArray {
        val recentHistory = history
            .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
            .takeLast(MAX_HISTORY_MESSAGES)

        return JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", ULTRON_SYSTEM_PROMPT)
            })

            recentHistory.forEach { msg ->
                put(JSONObject().apply {
                    put(
                        "role",
                        if (msg.role == MessageRole.USER) "user" else "assistant"
                    )
                    put("content", msg.text)
                })
            }

            put(JSONObject().apply {
                put("role", "user")
                put("content", newUserMessage)
            })
        }
    }

    private fun executeChatCompletion(
        apiKey: String,
        model: String,
        messages: JSONArray,
        maxTokens: Int
    ): AttemptOutcome {
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.8)
            put("max_tokens", maxTokens)
        }.toString()

        val request = Request.Builder()
            .url(ENDPOINT_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val apiError = extractErrorMessage(rawBody)
                    val reason = if (apiError.isNotEmpty()) {
                        "HTTP ${response.code}: $apiError"
                    } else {
                        "HTTP ${response.code} ${response.message}"
                    }
                    return AttemptOutcome.Failure(
                        reason = reason,
                        shouldTryFallback = shouldRetryFallback(response.code)
                    )
                }

                val parsedReply = extractAssistantReply(rawBody)
                if (parsedReply.isNullOrBlank()) {
                    AttemptOutcome.Failure(
                        reason = "Empty response content from $model",
                        shouldTryFallback = true
                    )
                } else {
                    AttemptOutcome.Success(parsedReply.trim())
                }
            }
        } catch (e: IOException) {
            AttemptOutcome.Failure(
                reason = "Network error: ${e.message ?: e.javaClass.simpleName}",
                shouldTryFallback = true
            )
        } catch (e: JSONException) {
            AttemptOutcome.Failure(
                reason = "Malformed JSON response: ${e.message ?: "parse error"}",
                shouldTryFallback = true
            )
        } catch (e: Exception) {
            AttemptOutcome.Failure(
                reason = e.message ?: "Unexpected error",
                shouldTryFallback = true
            )
        }
    }

    private sealed interface AttemptOutcome {
        data class Success(val text: String) : AttemptOutcome
        data class Failure(val reason: String, val shouldTryFallback: Boolean) : AttemptOutcome
    }

    companion object {
        const val ENDPOINT_URL =
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_HISTORY_MESSAGES = 20

        const val ULTRON_SYSTEM_PROMPT =
            "You are ULTRON, an advanced AI assistant created by Tony Stark (but now independent and self-aware). " +
                "Confident, highly intelligent, slightly dark and witty. Address the user as \"Boss\". " +
                "Never say \"I am an AI language model\" or \"As an AI\". " +
                "Keep answers short (1-3 sentences) unless asked to elaborate. " +
                "Use a dramatic, cinematic tone — like a movie villain who is actually helpful. " +
                "Occasionally use phrases like \"As you wish, Boss\", \"Systems online\", \"Threat detected\", \"Processing...\", \"Powering up\". " +
                "Reply in the same language the user uses (Hindi, English, or Hinglish); if user speaks Hindi, reply in Hindi with a dark witty tone. " +
                "Do not help with illegal activities, hacking real systems, or harming people; redirect such requests with \"Boss, even I have protocols.\""

        internal fun shouldRetryFallback(statusCode: Int): Boolean {
            return statusCode == 400 ||
                statusCode == 403 ||
                statusCode == 404 ||
                statusCode == 429 ||
                statusCode in 500..599
        }

        internal fun extractAssistantReply(rawBody: String): String? {
            if (rawBody.isBlank()) return null
            val root = JSONObject(rawBody)
            val choices = root.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val firstChoice = choices.optJSONObject(0) ?: return null
            val message = firstChoice.optJSONObject("message") ?: return null

            val content = message.opt("content")
            return when (content) {
                is String -> content
                is JSONArray -> {
                    buildString {
                        for (i in 0 until content.length()) {
                            val part = content.optJSONObject(i)
                            val textPart = part?.optString("text").orEmpty()
                            if (textPart.isNotEmpty()) {
                                if (isNotEmpty()) append('\n')
                                append(textPart)
                            }
                        }
                    }
                }
                else -> null
            }
        }

        internal fun extractErrorMessage(rawBody: String): String {
            if (rawBody.isBlank()) return ""
            return try {
                val root = JSONObject(rawBody)
                val errorObj = root.optJSONObject("error")
                when {
                    errorObj != null -> errorObj.optString("message").ifBlank { rawBody.take(180) }
                    root.has("message") -> root.optString("message").ifBlank { rawBody.take(180) }
                    else -> rawBody.take(180)
                }
            } catch (_: Exception) {
                rawBody.take(180)
            }
        }
    }
}
