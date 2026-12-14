package com.example.ai

import com.example.domain.model.ProviderSettings
import com.example.domain.model.ProviderType
import kotlinx.coroutines.flow.Flow

data class AiChatTurn(
    val isUser: Boolean,
    val text: String
)

interface AiProviderClient {
    fun streamChat(
        systemPrompt: String,
        history: List<AiChatTurn>,
        userPrompt: String,
        settings: ProviderSettings
    ): Flow<String>

    suspend fun generateText(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String

    suspend fun generateStructuredPlanJson(
        systemPrompt: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String
}

class AiProviderRouter(
    private val firebaseGeminiProvider: FirebaseGeminiProvider,
    private val openAiCompatibleProvider: OpenAiCompatibleProvider,
    private val llamaCppProvider: LlamaCppProvider
) {
    fun resolve(type: ProviderType): AiProviderClient = when (type) {
        ProviderType.FIREBASE_GEMINI -> firebaseGeminiProvider
        ProviderType.CUSTOM_OPENAI -> openAiCompatibleProvider
        ProviderType.ON_DEVICE_LLAMACPP -> llamaCppProvider
    }
}
