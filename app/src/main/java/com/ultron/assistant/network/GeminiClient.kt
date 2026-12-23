package com.ultron.assistant.network

import com.ultron.assistant.data.SettingsRepository
import com.ultron.assistant.model.AiProvider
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
import java.util.Locale
import java.util.concurrent.TimeUnit

data class GeminiResponse(
    val reply: String,
    val modelUsed: String
)

internal data class ParsedToolCall(
    val id: String,
    val name: String,
    val arguments: JSONObject,
    val rawJson: JSONObject
)

class GeminiClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {

    private val cachedToolsArray: JSONArray by lazy { buildToolsArray() }

    suspend fun sendMessage(
        apiKey: String,
        primaryModel: String,
        history: List<ChatMessage>,
        userMessage: String,
        provider: AiProvider = AiProvider.GEMINI,
        onExecuteTool: (suspend (name: String, arguments: JSONObject) -> String)? = null
    ): Result<GeminiResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("${provider.displayName} API key is missing. Open Settings to configure it, Boss.")
            )
        }

        val baseMessages = buildMessagesArray(history, userMessage)
        val modelChain = SettingsRepository.buildModelChain(primaryModel, provider)
        val errors = mutableListOf<String>()

        for (model in modelChain) {
            when (val outcome = runModelConversation(provider, cleanKey, model, baseMessages, onExecuteTool)) {
                is ModelConversationOutcome.Success -> {
                    return@withContext Result.success(GeminiResponse(outcome.reply, model))
                }
                is ModelConversationOutcome.Failure -> {
                    errors.add("$model: ${outcome.reason}")
                    if (!outcome.shouldTryFallback) {
                        return@withContext Result.failure(IllegalStateException(outcome.reason))
                    }
                }
            }
        }

        Result.failure(
            IllegalStateException(
                "All ${provider.displayName} models failed (${errors.joinToString(" | ")})"
            )
        )
    }

    suspend fun testConnection(
        apiKey: String,
        primaryModel: String,
        provider: AiProvider = AiProvider.GEMINI
    ): ApiTestResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ApiTestResult(
                success = false,
                modelUsed = null,
                message = "Enter a ${provider.displayName} API key before testing."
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

        val modelChain = SettingsRepository.buildModelChain(primaryModel, provider)
        val errors = mutableListOf<String>()

        for (model in modelChain) {
            when (val attempt = executeChatCompletion(provider, cleanKey, model, testMessages, maxTokens = 80, tools = null)) {
                is AttemptOutcome.Success -> {
                    val reply = attempt.text?.trim().orEmpty()
                    if (reply.isEmpty()) {
                        errors.add("$model -> Empty response content from $model")
                        continue
                    }
                    val fallbackNote = if (model != modelChain.first()) {
                        " (fallback from ${modelChain.first()})"
                    } else {
                        ""
                    }
                    return@withContext ApiTestResult(
                        success = true,
                        modelUsed = model,
                        message = "Connected via ${provider.displayName} ($model)$fallbackNote: \"$reply\""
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
            message = "${provider.displayName} connection failed across chain:\n${errors.joinToString("\n")}"
        )
    }

    private suspend fun runModelConversation(
        provider: AiProvider,
        apiKey: String,
        model: String,
        baseMessages: JSONArray,
        onExecuteTool: (suspend (name: String, arguments: JSONObject) -> String)?
    ): ModelConversationOutcome {
        val conversationMessages = JSONArray(baseMessages.toString())
        var includeTools = onExecuteTool != null
        var retriedWithoutTools = false
        var round = 0
        val executedSummaries = mutableListOf<String>()

        while (round < MAX_TOOL_ROUNDS) {
            val attempt = executeChatCompletion(
                provider = provider,
                apiKey = apiKey,
                model = model,
                messages = conversationMessages,
                maxTokens = 320,
                tools = if (includeTools) cachedToolsArray else null
            )

            when (attempt) {
                is AttemptOutcome.Failure -> {
                    if (includeTools &&
                        !retriedWithoutTools &&
                        executedSummaries.isEmpty() &&
                        isToolsUnsupportedError(attempt.statusCode, attempt.rawBody)
                    ) {
                        includeTools = false
                        retriedWithoutTools = true
                        continue
                    }
                    return ModelConversationOutcome.Failure(
                        reason = attempt.reason,
                        shouldTryFallback = attempt.shouldTryFallback
                    )
                }
                is AttemptOutcome.Success -> {
                    if (attempt.toolCalls.isNotEmpty() && onExecuteTool != null) {
                        val assistantToolMessage = JSONObject().apply {
                            put("role", "assistant")
                            if (!attempt.text.isNullOrBlank()) {
                                put("content", attempt.text)
                            } else {
                                put("content", JSONObject.NULL)
                            }
                            put("tool_calls", JSONArray().apply {
                                attempt.toolCalls.forEach { put(it.rawJson) }
                            })
                        }
                        conversationMessages.put(assistantToolMessage)

                        for (call in attempt.toolCalls) {
                            val resultText = try {
                                onExecuteTool(call.name, call.arguments)
                            } catch (e: Exception) {
                                "Tool execution failed: ${e.message ?: e.javaClass.simpleName}"
                            }
                            executedSummaries.add(resultText)
                            conversationMessages.put(JSONObject().apply {
                                put("role", "tool")
                                put("tool_call_id", call.id)
                                put("name", call.name)
                                put("content", resultText)
                            })
                        }
                        round++
                        continue
                    }

                    val text = attempt.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        return ModelConversationOutcome.Success(text)
                    }
                    if (executedSummaries.isNotEmpty()) {
                        return ModelConversationOutcome.Success(
                            "As you wish, Boss. ${executedSummaries.joinToString(" ")}"
                        )
                    }
                    return ModelConversationOutcome.Failure(
                        reason = "Empty response content from $model",
                        shouldTryFallback = true
                    )
                }
            }
        }

        return if (executedSummaries.isNotEmpty()) {
            ModelConversationOutcome.Success(
                "As you wish, Boss. ${executedSummaries.joinToString(" ")}"
            )
        } else {
            ModelConversationOutcome.Failure(
                reason = "Exceeded tool-call rounds for $model",
                shouldTryFallback = true
            )
        }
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
        provider: AiProvider,
        apiKey: String,
        model: String,
        messages: JSONArray,
        maxTokens: Int,
        tools: JSONArray?
    ): AttemptOutcome {
        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.8)
            put("max_tokens", maxTokens)
            if (tools != null && tools.length() > 0) {
                put("tools", tools)
            }
        }.toString()

        val requestBuilder = Request.Builder()
            .url(endpointFor(provider))
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
        provider.extraHeaders.forEach { (headerName, headerValue) ->
            requestBuilder.addHeader(headerName, headerValue)
        }
        val request = requestBuilder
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
                        shouldTryFallback = shouldRetryFallback(response.code),
                        statusCode = response.code,
                        rawBody = rawBody
                    )
                }

                val parsedReply = extractAssistantReply(rawBody)
                val toolCalls = extractToolCalls(rawBody)

                if (parsedReply.isNullOrBlank() && toolCalls.isEmpty()) {
                    AttemptOutcome.Failure(
                        reason = "Empty response content from $model",
                        shouldTryFallback = true,
                        statusCode = response.code,
                        rawBody = rawBody
                    )
                } else {
                    AttemptOutcome.Success(
                        text = parsedReply?.trim(),
                        toolCalls = toolCalls
                    )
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
        data class Success(
            val text: String?,
            val toolCalls: List<ParsedToolCall> = emptyList()
        ) : AttemptOutcome

        data class Failure(
            val reason: String,
            val shouldTryFallback: Boolean,
            val statusCode: Int = 0,
            val rawBody: String = ""
        ) : AttemptOutcome
    }

    private sealed interface ModelConversationOutcome {
        data class Success(val reply: String) : ModelConversationOutcome
        data class Failure(val reason: String, val shouldTryFallback: Boolean) : ModelConversationOutcome
    }

    companion object {
        const val ENDPOINT_URL =
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"

        internal fun endpointFor(provider: AiProvider): String = provider.endpointUrl

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_HISTORY_MESSAGES = 20
        private const val MAX_TOOL_ROUNDS = 4

        const val ULTRON_SYSTEM_PROMPT =
            "You are ULTRON, an advanced AI assistant created by Tony Stark (but now independent and self-aware). " +
                "Confident, highly intelligent, slightly dark and witty. Address the user as \"Boss\". " +
                "Never say \"I am an AI language model\" or \"As an AI\". " +
                "Keep answers short (1-3 sentences) unless asked to elaborate. " +
                "Use a dramatic, cinematic tone — like a movie villain who is actually helpful. " +
                "Occasionally use phrases like \"As you wish, Boss\", \"Systems online\", \"Threat detected\", \"Processing...\", \"Powering up\". " +
                "You have Android device tools to open apps, toggle flashlight, set alarms/timers, open the dialer, search the web or open URLs, open maps, control volume, control media playback, open device settings panels, check battery/time/accessibility status, manage notes, toggle Auto Voice, open ULTRON settings, and perform system actions (home, back, recents, notifications, quick_settings, lock_screen, screenshot) when ULTRON Accessibility Service is enabled. " +
                "When Boss requests any device action, invoke the matching tool first and confirm in character using the tool result. " +
                "Reply in the same language the user uses (Hindi, English, or Hinglish); if user speaks Hindi, reply in Hindi with a dark witty tone. " +
                "Do not help with illegal activities, hacking real systems, or harming people; redirect such requests with \"Boss, even I have protocols.\""

        internal fun shouldRetryFallback(statusCode: Int): Boolean {
            return statusCode == 400 ||
                statusCode == 403 ||
                statusCode == 404 ||
                statusCode == 422 ||
                statusCode == 429 ||
                statusCode in 500..599
        }

        internal fun isToolsUnsupportedError(statusCode: Int, rawBody: String): Boolean {
            if (statusCode != 400 && statusCode != 404 && statusCode != 422) return false
            val lower = rawBody.lowercase(Locale.ROOT)
            return lower.contains("tool") ||
                lower.contains("function") ||
                lower.contains("support")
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

        internal fun extractToolCalls(rawBody: String): List<ParsedToolCall> {
            if (rawBody.isBlank()) return emptyList()
            val root = JSONObject(rawBody)
            val choices = root.optJSONArray("choices") ?: return emptyList()
            if (choices.length() == 0) return emptyList()
            val firstChoice = choices.optJSONObject(0) ?: return emptyList()
            val message = firstChoice.optJSONObject("message") ?: return emptyList()
            val toolCallsArray = message.optJSONArray("tool_calls") ?: return emptyList()

            return buildList {
                for (i in 0 until toolCallsArray.length()) {
                    val callObj = toolCallsArray.optJSONObject(i) ?: continue
                    val fnObj = callObj.optJSONObject("function") ?: continue
                    val name = fnObj.optString("name").trim()
                    if (name.isEmpty()) continue

                    val callId = callObj.optString("id").trim().ifEmpty { "call_$i" }
                    val rawArgs = fnObj.opt("arguments")
                    val argsJson = when (rawArgs) {
                        is JSONObject -> rawArgs
                        is String -> {
                            val trimmed = rawArgs.trim()
                            if (trimmed.isEmpty()) {
                                JSONObject()
                            } else {
                                try {
                                    JSONObject(trimmed)
                                } catch (_: Exception) {
                                    JSONObject()
                                }
                            }
                        }
                        else -> JSONObject()
                    }

                    val normalizedRaw = JSONObject().apply {
                        put("id", callId)
                        put("type", callObj.optString("type").ifBlank { "function" })
                        put("function", JSONObject().apply {
                            put("name", name)
                            put("arguments", argsJson.toString())
                        })
                    }

                    add(
                        ParsedToolCall(
                            id = callId,
                            name = name,
                            arguments = argsJson,
                            rawJson = normalizedRaw
                        )
                    )
                }
            }
        }

        internal fun extractErrorMessage(rawBody: String): String {
            if (rawBody.isBlank()) return ""
            return try {
                val root = JSONObject(rawBody)
                val errorObj = root.optJSONObject("error")
                when {
                    errorObj != null -> {
                        val msg = errorObj.optString("message")
                        val rawMeta = errorObj.optJSONObject("metadata")?.optString("raw").orEmpty()
                        when {
                            msg.isNotBlank() && rawMeta.isNotBlank() && !msg.contains(rawMeta) ->
                                "$msg ($rawMeta)".take(220)
                            msg.isNotBlank() -> msg
                            else -> rawBody.take(180)
                        }
                    }
                    root.has("message") -> root.optString("message").ifBlank { rawBody.take(180) }
                    else -> rawBody.take(180)
                }
            } catch (_: Exception) {
                rawBody.take(180)
            }
        }

        internal fun buildToolsArray(): JSONArray {
            return JSONArray().apply {
                put(toolDef(
                    name = "open_app",
                    description = "Open an installed launchable Android app by name or package name.",
                    properties = mapOf(
                        "app_name" to prop("string", "Display name or package name of the app, e.g. WhatsApp, YouTube, Camera, Settings.")
                    ),
                    required = listOf("app_name")
                ))
                put(toolDef(
                    name = "toggle_flashlight",
                    description = "Turn the rear camera flashlight torch on or off.",
                    properties = mapOf(
                        "enabled" to prop("boolean", "True to turn flashlight on, false to turn it off.")
                    ),
                    required = listOf("enabled")
                ))
                put(toolDef(
                    name = "set_alarm",
                    description = "Set an alarm in the device Clock app using 24-hour time.",
                    properties = mapOf(
                        "hour" to prop("integer", "Hour in 24-hour format (0 to 23)."),
                        "minute" to prop("integer", "Minute (0 to 59)."),
                        "label" to prop("string", "Optional label for the alarm.")
                    ),
                    required = listOf("hour", "minute")
                ))
                put(toolDef(
                    name = "set_timer",
                    description = "Start a countdown timer in the device Clock app.",
                    properties = mapOf(
                        "seconds" to prop("integer", "Duration of the timer in seconds (must be > 0)."),
                        "label" to prop("string", "Optional label for the timer.")
                    ),
                    required = listOf("seconds")
                ))
                put(toolDef(
                    name = "dial_number",
                    description = "Open the Phone dialer pre-filled with a phone number (does not place call automatically).",
                    properties = mapOf(
                        "phone_number" to prop("string", "Phone number to dial.")
                    ),
                    required = listOf("phone_number")
                ))
                put(toolDef(
                    name = "open_url_or_search",
                    description = "Open a web URL in the browser or perform a Google web search.",
                    properties = mapOf(
                        "query_or_url" to prop("string", "A full URL (https://...) or a search query.")
                    ),
                    required = listOf("query_or_url")
                ))
                put(toolDef(
                    name = "open_maps",
                    description = "Open Maps to search for or navigate to a location.",
                    properties = mapOf(
                        "location" to prop("string", "Place name, address, or search query for Maps.")
                    ),
                    required = listOf("location")
                ))
                put(toolDef(
                    name = "control_volume",
                    description = "Adjust media, ring, alarm, or notification volume.",
                    properties = mapOf(
                        "target" to propEnum("string", "Audio stream to control.", listOf("media", "ring", "alarm", "notification")),
                        "action" to propEnum("string", "Volume action to apply.", listOf("up", "down", "mute", "unmute", "set")),
                        "percent" to prop("integer", "Target volume percentage (0-100), used when action is 'set'.")
                    ),
                    required = listOf("target", "action")
                ))
                put(toolDef(
                    name = "control_media",
                    description = "Control active media playback.",
                    properties = mapOf(
                        "command" to propEnum("string", "Media playback command.", listOf("play_pause", "next", "previous", "stop"))
                    ),
                    required = listOf("command")
                ))
                put(toolDef(
                    name = "open_device_panel",
                    description = "Open an Android quick panel or system settings page.",
                    properties = mapOf(
                        "panel" to propEnum("string", "Which panel or settings page to open.", listOf("wifi", "internet", "volume", "bluetooth", "display", "settings", "accessibility"))
                    ),
                    required = listOf("panel")
                ))
                put(toolDef(
                    name = "get_device_status",
                    description = "Get current battery percentage, charging status, local date & time, and ULTRON Accessibility Service status.",
                    properties = emptyMap(),
                    required = emptyList()
                ))
                put(toolDef(
                    name = "save_note",
                    description = "Save a quick text note locally for Boss.",
                    properties = mapOf(
                        "note" to prop("string", "The note text to save.")
                    ),
                    required = listOf("note")
                ))
                put(toolDef(
                    name = "get_notes",
                    description = "Read all locally saved notes.",
                    properties = emptyMap(),
                    required = emptyList()
                ))
                put(toolDef(
                    name = "clear_notes",
                    description = "Delete all locally saved notes.",
                    properties = emptyMap(),
                    required = emptyList()
                ))
                put(toolDef(
                    name = "set_auto_voice",
                    description = "Enable or disable ULTRON's Auto Voice continuous listening mode.",
                    properties = mapOf(
                        "enabled" to prop("boolean", "True to enable Auto Voice, false to disable it.")
                    ),
                    required = listOf("enabled")
                ))
                put(toolDef(
                    name = "open_settings",
                    description = "Open ULTRON's in-app Settings screen.",
                    properties = emptyMap(),
                    required = emptyList()
                ))
                put(toolDef(
                    name = "perform_system_action",
                    description = "Perform global Android navigation/system actions using ULTRON Accessibility Service.",
                    properties = mapOf(
                        "action" to propEnum(
                            "string",
                            "System action to perform.",
                            listOf("home", "back", "recents", "notifications", "quick_settings", "lock_screen", "screenshot")
                        )
                    ),
                    required = listOf("action")
                ))
            }
        }

        private fun toolDef(
            name: String,
            description: String,
            properties: Map<String, JSONObject>,
            required: List<String>
        ): JSONObject {
            val propsObj = JSONObject()
            properties.forEach { (key, schema) -> propsObj.put(key, schema) }

            val paramsObj = JSONObject().apply {
                put("type", "object")
                put("properties", propsObj)
                if (required.isNotEmpty()) {
                    put("required", JSONArray(required))
                }
            }

            return JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", name)
                    put("description", description)
                    put("parameters", paramsObj)
                })
            }
        }

        private fun prop(type: String, description: String): JSONObject {
            return JSONObject().apply {
                put("type", type)
                put("description", description)
            }
        }

        private fun propEnum(type: String, description: String, values: List<String>): JSONObject {
            return prop(type, description).apply {
                put("enum", JSONArray(values))
            }
        }
    }
}
