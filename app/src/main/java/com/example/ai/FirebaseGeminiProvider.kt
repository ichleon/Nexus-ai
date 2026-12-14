package com.example.ai

import android.util.Log
import com.example.domain.model.ProviderSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.InvalidStateException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "FirebaseGeminiProvider"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class FirebaseGeminiProvider : AiProviderClient {

    private val planSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "strategySummary" to Schema.string(
                    description = "Short German summary of how the agents will collaborate"
                ),
                "tasks" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "role" to Schema.enumeration(
                                values = listOf("RESEARCHER", "CODER", "REVIEWER"),
                                description = "Specialized agent role"
                            ),
                            "title" to Schema.string(description = "Short task title in German"),
                            "instructions" to Schema.string(description = "Clear actionable instructions"),
                            "tool" to Schema.enumeration(
                                values = listOf("NONE", "WEB_SEARCH", "WEB_SCRAPE", "CODE_SANDBOX"),
                                description = "Tool to execute for this subtask"
                            ),
                            "toolInput" to Schema.string(
                                description = "Search query, target URL, or code snippet if tool != NONE"
                            )
                        ),
                        optionalProperties = listOf("toolInput")
                    ),
                    description = "1 to 4 parallel/sequential subtasks for the agents"
                )
            )
        )
    }

    private val primaryTextModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackTextModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private val primaryPlanModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = planSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackPlanModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = planSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun hasNonTransientMarkers(throwable: Throwable?): Boolean {
        var curr: Throwable? = throwable
        var depth = 0
        while (curr != null && depth < 6) {
            if (curr is PromptBlockedException ||
                curr is ResponseStoppedException ||
                curr is InvalidAPIKeyException ||
                curr is InvalidStateException ||
                curr is ServiceDisabledException
            ) {
                return true
            }
            val msg = curr.message.orEmpty().lowercase()
            if ("app check" in msg ||
                "attestation" in msg ||
                "api key" in msg ||
                "permission denied" in msg ||
                "unauthorized" in msg ||
                "forbidden" in msg ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)
            ) {
                return true
            }
            curr = curr.cause
            depth++
        }
        return false
    }

    private fun isRecoverableStreamError(e: Exception): Boolean {
        if (hasNonTransientMarkers(e)) return false
        return e is RequestTimeoutException ||
            e is QuotaExceededException ||
            e is ServerException ||
            e is UnknownException
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (hasNonTransientMarkers(e)) return false
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        if (e is UnknownException) {
            Log.w(TAG, "Firebase AI UnknownException cause=${e.cause?.javaClass?.name}: ${e.cause?.message}", e)
            return true
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit recoverable failure (${e.javaClass.simpleName}); falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun generateWithStreamOrUnaryFallback(
        model: GenerativeModel,
        prompt: String
    ): String {
        val sb = StringBuilder()
        var streamError: Exception? = null
        try {
            model.generateContentStream(prompt).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
        } catch (e: TimeoutCancellationException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Firebase AI SDK's SSE onEachLine parser can throw UnknownException(JsonDecodingException: JSON input: {)
            // even after partial chunks were emitted. Always recover via unary generateContent().
            if (isRecoverableStreamError(e)) {
                streamError = e
                Log.w(
                    TAG,
                    "Stream interrupted after ${sb.length} chars (${e.cause?.javaClass?.simpleName}: ${e.cause?.message}); falling back to unary generateContent",
                    e
                )
            } else {
                throw e
            }
        }

        val streamed = sb.toString()
        if (streamError == null && streamed.isNotBlank()) {
            return streamed
        }
        return model.generateContent(prompt).text.orEmpty()
    }

    private fun composePromptWithSystem(systemPrompt: String, userPrompt: String): String {
        return if (systemPrompt.isNotBlank()) {
            "[Systemanweisung]\n$systemPrompt\n\n[Aufgabe]\n$userPrompt"
        } else {
            userPrompt
        }
    }

    override fun streamChat(
        systemPrompt: String,
        history: List<AiChatTurn>,
        userPrompt: String,
        settings: ProviderSettings
    ): Flow<String> = flow {
        val firebaseHistory: List<Content> = history.map { turn ->
            content(role = if (turn.isUser) "user" else "model") {
                text(turn.text)
            }
        }
        val composedPrompt = composePromptWithSystem(systemPrompt, userPrompt)
        val emittedBuffer = StringBuilder()

        var primaryCompletedCleanly = false
        var shouldTryFallbackModel = false

        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                try {
                    val chat = primaryTextModel.startChat(history = firebaseHistory)
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emittedBuffer.append(delta)
                            emit(delta)
                        }
                    }
                    if (emittedBuffer.isNotEmpty()) {
                        primaryCompletedCleanly = true
                    }
                } catch (e: TimeoutCancellationException) {
                    throw e
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isRecoverableStreamError(e)) {
                        Log.w(
                            TAG,
                            "Primary stream interrupted after ${emittedBuffer.length} chars (${e.cause?.javaClass?.simpleName}); trying primary unary sendMessage",
                            e
                        )
                        val unaryText = primaryTextModel.startChat(history = firebaseHistory)
                            .sendMessage(composedPrompt)
                            .text
                            .orEmpty()
                        if (unaryText.isNotEmpty()) {
                            val already = emittedBuffer.toString()
                            if (already.isEmpty()) {
                                emittedBuffer.append(unaryText)
                                emit(unaryText)
                            } else if (unaryText.startsWith(already)) {
                                val rest = unaryText.substring(already.length)
                                if (rest.isNotEmpty()) {
                                    emittedBuffer.append(rest)
                                    emit(rest)
                                }
                            } else {
                                val separator = "\n\n---\n\n"
                                emittedBuffer.append(separator).append(unaryText)
                                emit(separator + unaryText)
                            }
                            primaryCompletedCleanly = true
                        }
                    } else {
                        throw e
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (emittedBuffer.isNotEmpty()) throw e
            shouldTryFallbackModel = true
            Log.w(TAG, "Primary chat timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            shouldTryFallbackModel = true
            Log.w(TAG, "Primary chat failed recoverably; falling back to gemini-3.5-flash-lite", e)
        }

        if (primaryCompletedCleanly) return@flow

        if (!shouldTryFallbackModel && emittedBuffer.isEmpty()) {
            shouldTryFallbackModel = true
        }

        if (shouldTryFallbackModel) {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val fallbackStartOffset = emittedBuffer.length
                var fallbackStreamCompleted = false
                try {
                    val chat = fallbackTextModel.startChat(history = firebaseHistory)
                    chat.sendMessageStream(composedPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            emittedBuffer.append(delta)
                            emit(delta)
                        }
                    }
                    if (emittedBuffer.length > fallbackStartOffset) {
                        fallbackStreamCompleted = true
                    }
                } catch (e: TimeoutCancellationException) {
                    throw e
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isRecoverableStreamError(e)) {
                        throw e
                    }
                    Log.w(
                        TAG,
                        "Fallback stream interrupted (${e.cause?.javaClass?.simpleName}); trying fallback unary sendMessage",
                        e
                    )
                }

                if (!fallbackStreamCompleted) {
                    val unaryText = fallbackTextModel.startChat(history = firebaseHistory)
                        .sendMessage(composedPrompt)
                        .text
                        .orEmpty()
                    if (unaryText.isNotEmpty()) {
                        val fallbackAlready = emittedBuffer.substring(fallbackStartOffset)
                        if (fallbackAlready.isEmpty()) {
                            val prefix = if (emittedBuffer.isNotEmpty()) "\n\n---\n\n" else ""
                            emittedBuffer.append(prefix).append(unaryText)
                            emit(prefix + unaryText)
                        } else if (unaryText.startsWith(fallbackAlready)) {
                            val rest = unaryText.substring(fallbackAlready.length)
                            if (rest.isNotEmpty()) {
                                emittedBuffer.append(rest)
                                emit(rest)
                            }
                        }
                    }
                }
            }
        }
    }

    override suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String {
        val composedPrompt = composePromptWithSystem(systemPrompt, userPrompt)
        return runWithFallback(primaryTextModel, fallbackTextModel) { model ->
            generateWithStreamOrUnaryFallback(model, composedPrompt)
        }
    }

    override suspend fun generateStructuredPlanJson(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String {
        val composedPrompt = composePromptWithSystem(systemPrompt, userPrompt)
        return runWithFallback(primaryPlanModel, fallbackPlanModel) { model ->
            generateWithStreamOrUnaryFallback(model, composedPrompt)
        }
    }
}
