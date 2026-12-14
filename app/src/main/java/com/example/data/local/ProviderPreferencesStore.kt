package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.EnabledAgentsConfig
import com.example.domain.model.ProviderSettings
import com.example.domain.model.ProviderType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nexus_studio_prefs"
)

class ProviderPreferencesStore(private val context: Context) {

    private object Keys {
        val SELECTED_PROVIDER = stringPreferencesKey("selected_provider")
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
        val CUSTOM_MODEL_ID = stringPreferencesKey("custom_model_id")
        val ACTIVE_GGUF_PATH = stringPreferencesKey("active_gguf_path")
        val ACTIVE_GGUF_NAME = stringPreferencesKey("active_gguf_name")
        val LLAMA_CONTEXT_SIZE = intPreferencesKey("llama_context_size")
        val HF_TOKEN = stringPreferencesKey("hf_token")
        val MULTI_AGENT_ENABLED = booleanPreferencesKey("multi_agent_enabled")
        val WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
        val WEB_SCRAPER_ENABLED = booleanPreferencesKey("web_scraper_enabled")
        val CODE_RUNNER_ENABLED = booleanPreferencesKey("code_runner_enabled")
        val ACTIVE_SESSION_ID = stringPreferencesKey("active_session_id")
        val AGENT_PLANNER = booleanPreferencesKey("agent_planner")
        val AGENT_RESEARCHER = booleanPreferencesKey("agent_researcher")
        val AGENT_CODER = booleanPreferencesKey("agent_coder")
        val AGENT_CODE_VERIFIER = booleanPreferencesKey("agent_code_verifier")
        val AGENT_REVIEWER = booleanPreferencesKey("agent_reviewer")
    }

    val providerSettings: Flow<ProviderSettings> = context.studioDataStore.data.map { prefs ->
        val providerName = prefs[Keys.SELECTED_PROVIDER] ?: ProviderType.FIREBASE_GEMINI.name
        val provider = runCatching { ProviderType.valueOf(providerName) }
            .getOrDefault(ProviderType.FIREBASE_GEMINI)
        ProviderSettings(
            selectedProvider = provider,
            customBaseUrl = prefs[Keys.CUSTOM_BASE_URL] ?: "https://api.openai.com/v1",
            customApiKey = prefs[Keys.CUSTOM_API_KEY] ?: "",
            customModelId = prefs[Keys.CUSTOM_MODEL_ID] ?: "gpt-4o-mini",
            activeGgufPath = prefs[Keys.ACTIVE_GGUF_PATH] ?: "",
            activeGgufName = prefs[Keys.ACTIVE_GGUF_NAME] ?: "",
            llamaContextSize = prefs[Keys.LLAMA_CONTEXT_SIZE] ?: 2048,
            huggingFaceToken = prefs[Keys.HF_TOKEN] ?: "",
            multiAgentEnabled = prefs[Keys.MULTI_AGENT_ENABLED] ?: true,
            webSearchEnabled = prefs[Keys.WEB_SEARCH_ENABLED] ?: true,
            webScraperEnabled = prefs[Keys.WEB_SCRAPER_ENABLED] ?: true,
            codeRunnerEnabled = prefs[Keys.CODE_RUNNER_ENABLED] ?: true
        )
    }

    val enabledAgents: Flow<EnabledAgentsConfig> = context.studioDataStore.data.map { prefs ->
        EnabledAgentsConfig(
            plannerEnabled = prefs[Keys.AGENT_PLANNER] ?: true,
            researcherEnabled = prefs[Keys.AGENT_RESEARCHER] ?: true,
            coderEnabled = prefs[Keys.AGENT_CODER] ?: true,
            codeVerifierEnabled = prefs[Keys.AGENT_CODE_VERIFIER] ?: true,
            reviewerEnabled = prefs[Keys.AGENT_REVIEWER] ?: true
        )
    }

    val activeSessionId: Flow<String?> = context.studioDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_SESSION_ID]
    }

    suspend fun setActiveSessionId(sessionId: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_SESSION_ID] = sessionId
        }
    }

    suspend fun updateProviderType(type: ProviderType) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.SELECTED_PROVIDER] = type.name
        }
    }

    suspend fun updateCustomProviderConfig(baseUrl: String, apiKey: String, modelId: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_BASE_URL] = baseUrl.trim()
            prefs[Keys.CUSTOM_API_KEY] = apiKey.trim()
            prefs[Keys.CUSTOM_MODEL_ID] = modelId.trim()
        }
    }

    suspend fun updateActiveGgufModel(path: String, name: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_GGUF_PATH] = path
            prefs[Keys.ACTIVE_GGUF_NAME] = name
        }
    }

    suspend fun updateHuggingFaceToken(token: String) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.HF_TOKEN] = token.trim()
        }
    }

    suspend fun updateLlamaContextSize(size: Int) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.LLAMA_CONTEXT_SIZE] = size
        }
    }

    suspend fun updateToolToggles(
        multiAgent: Boolean? = null,
        webSearch: Boolean? = null,
        webScraper: Boolean? = null,
        codeRunner: Boolean? = null
    ) {
        context.studioDataStore.edit { prefs ->
            multiAgent?.let { prefs[Keys.MULTI_AGENT_ENABLED] = it }
            webSearch?.let { prefs[Keys.WEB_SEARCH_ENABLED] = it }
            webScraper?.let { prefs[Keys.WEB_SCRAPER_ENABLED] = it }
            codeRunner?.let { prefs[Keys.CODE_RUNNER_ENABLED] = it }
        }
    }

    suspend fun updateEnabledAgents(config: EnabledAgentsConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.AGENT_PLANNER] = config.plannerEnabled
            prefs[Keys.AGENT_RESEARCHER] = config.researcherEnabled
            prefs[Keys.AGENT_CODER] = config.coderEnabled
            prefs[Keys.AGENT_CODE_VERIFIER] = config.codeVerifierEnabled
            prefs[Keys.AGENT_REVIEWER] = config.reviewerEnabled
        }
    }
}
