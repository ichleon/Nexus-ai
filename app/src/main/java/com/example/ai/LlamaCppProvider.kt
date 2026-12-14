package com.example.ai

import android.util.Log
import com.example.domain.model.ProviderSettings
import com.llamatik.library.platform.GenStream
import com.llamatik.library.platform.LlamaBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

private const val TAG = "LlamaCppProvider"

data class LlamaEngineStatus(
    val loadedModelPath: String = "",
    val loadedModelName: String = "",
    val isLoading: Boolean = false,
    val isReady: Boolean = false,
    val error: String? = null
)

class LlamaCppProvider : AiProviderClient {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "llama-cpp-worker").apply { isDaemon = true }
    }
    private val llamaDispatcher = executor.asCoroutineDispatcher()
    private val mutex = Mutex()

    private val _status = MutableStateFlow(LlamaEngineStatus())
    val status: StateFlow<LlamaEngineStatus> = _status.asStateFlow()

    suspend fun loadModel(modelPath: String, displayName: String): Result<Unit> =
        withContext(llamaDispatcher) {
            mutex.withLock {
                val file = File(modelPath)
                if (!file.exists() || file.length() <= 0L) {
                    val msg = "GGUF-Datei nicht gefunden: $modelPath"
                    _status.value = LlamaEngineStatus(error = msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                if (_status.value.isReady && _status.value.loadedModelPath == modelPath) {
                    return@withContext Result.success(Unit)
                }

                _status.value = LlamaEngineStatus(
                    loadedModelPath = modelPath,
                    loadedModelName = displayName,
                    isLoading = true,
                    isReady = false
                )

                return@withContext try {
                    if (_status.value.loadedModelPath.isNotBlank()) {
                        runCatching { LlamaBridge.shutdown() }
                    }
                    val ok = LlamaBridge.initGenerateModel(file.absolutePath)
                    if (ok) {
                        _status.value = LlamaEngineStatus(
                            loadedModelPath = file.absolutePath,
                            loadedModelName = displayName,
                            isLoading = false,
                            isReady = true
                        )
                        Result.success(Unit)
                    } else {
                        val msg = "llama.cpp konnte das GGUF-Modell nicht initialisieren."
                        _status.value = LlamaEngineStatus(error = msg)
                        Result.failure(IllegalStateException(msg))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to load GGUF model", e)
                    val msg = e.localizedMessage ?: "Fehler beim Laden des GGUF-Modells"
                    _status.value = LlamaEngineStatus(error = msg)
                    Result.failure(Exception(msg, e))
                }
            }
        }

    suspend fun unloadModel() = withContext(llamaDispatcher) {
        mutex.withLock {
            runCatching { LlamaBridge.shutdown() }
            _status.value = LlamaEngineStatus()
        }
    }

    private suspend fun ensureLoaded(settings: ProviderSettings) {
        val current = _status.value
        val targetPath = settings.activeGgufPath
        if (targetPath.isBlank()) {
            throw IllegalStateException(
                "Kein GGUF-Modell ausgewählt. Öffne oben links die Einstellungen und lade im Hugging Face Manager ein GGUF-Modell herunter."
            )
        }
        if (!current.isReady || current.loadedModelPath != targetPath) {
            val res = loadModel(targetPath, settings.activeGgufName.ifBlank { File(targetPath).name })
            res.getOrElse { throw it }
        }
    }

    private fun formatChatMlPrompt(
        systemPrompt: String,
        history: List<AiChatTurn>,
        userPrompt: String
    ): String = buildString {
        append("<|im_start|>system\n")
        append(systemPrompt.trim())
        append("<|im_end|>\n")
        history.takeLast(6).forEach { turn ->
            append("<|im_start|>")
            append(if (turn.isUser) "user" else "assistant")
            append("\n")
            append(turn.text.trim())
            append("<|im_end|>\n")
        }
        append("<|im_start|>user\n")
        append(userPrompt.trim())
        append("<|im_end|>\n<|im_start|>assistant\n")
    }

    override fun streamChat(
        systemPrompt: String,
        history: List<AiChatTurn>,
        userPrompt: String,
        settings: ProviderSettings
    ): Flow<String> = callbackFlow {
        mutex.withLock {
            ensureLoaded(settings)
            val prompt = formatChatMlPrompt(systemPrompt, history, userPrompt)
            LlamaBridge.generateStream(
                prompt = prompt,
                callback = object : GenStream {
                    override fun onDelta(text: String) {
                        val cleaned = text.replace("<|im_end|>", "")
                        if (cleaned.isNotEmpty()) {
                            trySend(cleaned)
                        }
                    }

                    override fun onComplete() {
                        close()
                    }

                    override fun onError(message: String) {
                        close(IllegalStateException("llama.cpp Fehler: $message"))
                    }
                }
            )
        }
        awaitClose { }
    }.flowOn(llamaDispatcher)

    override suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String {
        val sb = StringBuilder()
        streamChat(systemPrompt, emptyList(), userPrompt, settings).collect { chunk ->
            sb.append(chunk)
        }
        return sb.toString()
    }

    override suspend fun generateStructuredPlanJson(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String = generateText(
        systemPrompt = "$systemPrompt\nAntworte kurz als JSON-Objekt {\"strategySummary\":\"...\",\"tasks\":[...]} ohne Markdown.",
        userPrompt = userPrompt,
        settings = settings
    )

    fun releaseOnExit() {
        executor.execute {
            runCatching { LlamaBridge.shutdown() }
        }
        executor.shutdown()
    }
}
