package com.example.ai

import com.example.domain.model.ProviderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class OpenAiCompatibleProvider(
    private val httpClient: OkHttpClient
) : AiProviderClient {

    private fun buildEndpoint(baseUrl: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        require(clean.isNotBlank()) {
            "Bitte gib eine gültige Custom API Base-URL in den Einstellungen an."
        }
        return if (clean.endsWith("/chat/completions")) {
            clean
        } else {
            "$clean/chat/completions"
        }
    }

    private fun buildPayload(
        systemPrompt: String,
        history: List<AiChatTurn>,
        userPrompt: String,
        modelId: String,
        stream: Boolean
    ): JSONObject {
        val messages = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            history.forEach { turn ->
                put(JSONObject().apply {
                    put("role", if (turn.isUser) "user" else "assistant")
                    put("content", turn.text)
                })
            }
            put(JSONObject().apply {
                put("role", "user")
                put("content", userPrompt)
            })
        }
        return JSONObject().apply {
            put("model", modelId.ifBlank { "gpt-4o-mini" })
            put("messages", messages)
            put("stream", stream)
            put("temperature", 0.4)
        }
    }

    override fun streamChat(
        systemPrompt: String,
        history: List<AiChatTurn>,
        userPrompt: String,
        settings: ProviderSettings
    ): Flow<String> = flow {
        val url = buildEndpoint(settings.customBaseUrl)
        val payload = buildPayload(
            systemPrompt = systemPrompt,
            history = history,
            userPrompt = userPrompt,
            modelId = settings.customModelId,
            stream = true
        )

        val requestBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Accept", "text/event-stream")

        if (settings.customApiKey.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer ${settings.customApiKey.trim()}")
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty().take(300)
                throw IOException("Custom API HTTP ${response.code}: $errBody")
            }
            val body = response.body ?: throw IOException("Leere Antwort vom Custom API Endpunkt.")
            val source = body.source()
            var anySseChunk = false
            val rawFallback = StringBuilder()

            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (line.startsWith("data:")) {
                    anySseChunk = true
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    if (data.isNotBlank()) {
                        runCatching {
                            val json = JSONObject(data)
                            val choices = json.optJSONArray("choices")
                            if (choices != null && choices.length() > 0) {
                                val deltaObj = choices.getJSONObject(0).optJSONObject("delta")
                                val content = deltaObj?.optString("content")
                                if (!content.isNullOrEmpty()) {
                                    emit(content)
                                }
                            }
                        }
                    }
                } else if (!anySseChunk) {
                    rawFallback.append(line)
                }
            }

            if (!anySseChunk && rawFallback.isNotBlank()) {
                val json = JSONObject(rawFallback.toString())
                val content = json.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
                if (content.isNotBlank()) emit(content)
            }
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String = withContext(Dispatchers.IO) {
        val url = buildEndpoint(settings.customBaseUrl)
        val payload = buildPayload(
            systemPrompt = systemPrompt,
            history = emptyList(),
            userPrompt = userPrompt,
            modelId = settings.customModelId,
            stream = false
        )

        val requestBuilder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))

        if (settings.customApiKey.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer ${settings.customApiKey.trim()}")
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("Custom API HTTP ${response.code}: ${raw.take(300)}")
            }
            val json = JSONObject(raw)
            json.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
        }
    }

    override suspend fun generateStructuredPlanJson(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String = generateText(
        systemPrompt = "$systemPrompt\n\nAntworte ausschließlich als valides JSON-Objekt ohne Markdown-Fences.",
        userPrompt = userPrompt,
        settings = settings
    )
}
