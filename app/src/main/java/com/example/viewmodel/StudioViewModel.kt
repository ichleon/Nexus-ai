package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agents.MultiAgentOrchestrator
import com.example.ai.AiChatTurn
import com.example.ai.AiProviderRouter
import com.example.ai.FirebaseGeminiProvider
import com.example.ai.HuggingFaceManager
import com.example.ai.LlamaCppProvider
import com.example.ai.LlamaEngineStatus
import com.example.ai.OpenAiCompatibleProvider
import com.example.data.local.AgentTaskEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ChatSessionEntity
import com.example.data.local.GgufModelEntity
import com.example.data.local.NexusDatabase
import com.example.data.local.NexusRepository
import com.example.data.local.ProviderPreferencesStore
import com.example.domain.model.CodeRunResult
import com.example.domain.model.EnabledAgentsConfig
import com.example.domain.model.GgufFileCandidate
import com.example.domain.model.HuggingFaceRepoItem
import com.example.domain.model.MessageRole
import com.example.domain.model.ProviderSettings
import com.example.domain.model.ProviderType
import com.example.domain.model.ToolExecutionPayload
import com.example.domain.model.ToolType
import com.example.tools.CodeSandboxTool
import com.example.tools.WebScraperTool
import com.example.tools.WebSearchTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "StudioViewModel"

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val database = NexusDatabase.getInstance(application)
    private val prefsStore = ProviderPreferencesStore(application)
    private val repository = NexusRepository(database.nexusDao(), prefsStore)

    private val firebaseProvider = FirebaseGeminiProvider()
    private val openAiProvider = OpenAiCompatibleProvider(httpClient)
    private val llamaCppProvider = LlamaCppProvider()
    private val providerRouter = AiProviderRouter(
        firebaseGeminiProvider = firebaseProvider,
        openAiCompatibleProvider = openAiProvider,
        llamaCppProvider = llamaCppProvider
    )

    val huggingFaceManager = HuggingFaceManager(application, httpClient, repository)
    private val webSearchTool = WebSearchTool(httpClient)
    private val webScraperTool = WebScraperTool(httpClient)
    private val codeSandboxTool = CodeSandboxTool(application)

    private val orchestrator = MultiAgentOrchestrator(
        providerRouter = providerRouter,
        repository = repository,
        webSearchTool = webSearchTool,
        webScraperTool = webScraperTool,
        codeSandboxTool = codeSandboxTool
    )

    val sessions: StateFlow<List<ChatSessionEntity>> = repository.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val providerSettings: StateFlow<ProviderSettings> = repository.providerSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProviderSettings())

    val enabledAgents: StateFlow<EnabledAgentsConfig> = repository.enabledAgents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EnabledAgentsConfig())

    val ggufModels: StateFlow<List<GgufModelEntity>> = repository.ggufModels
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val llamaStatus: StateFlow<LlamaEngineStatus> = llamaCppProvider.status

    private val _activeSessionId = MutableStateFlow<String?>(null)
    val activeSessionId: StateFlow<String?> = _activeSessionId.asStateFlow()

    val activeSession: StateFlow<ChatSessionEntity?> = combine(sessions, _activeSessionId) { list, id ->
        list.firstOrNull { it.id == id } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val messages: StateFlow<List<ChatMessageEntity>> = activeSession
        .filterNotNull()
        .flatMapLatest { session -> repository.observeMessages(session.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val agentTasksByMessageId: StateFlow<Map<String, List<AgentTaskEntity>>> = activeSession
        .filterNotNull()
        .flatMapLatest { session -> repository.observeAgentTasks(session.id) }
        .combine(MutableStateFlow(Unit)) { tasks, _ ->
            tasks.groupBy { it.messageId }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _hfSearchResults = MutableStateFlow<List<HuggingFaceRepoItem>>(emptyList())
    val hfSearchResults: StateFlow<List<HuggingFaceRepoItem>> = _hfSearchResults.asStateFlow()

    private val _isSearchingHf = MutableStateFlow(false)
    val isSearchingHf: StateFlow<Boolean> = _isSearchingHf.asStateFlow()

    private val _hfSearchError = MutableStateFlow<String?>(null)
    val hfSearchError: StateFlow<String?> = _hfSearchError.asStateFlow()

    private val _activeCodePreview = MutableStateFlow<CodeRunResult?>(null)
    val activeCodePreview: StateFlow<CodeRunResult?> = _activeCodePreview.asStateFlow()

    private val _bannerError = MutableStateFlow<String?>(null)
    val bannerError: StateFlow<String?> = _bannerError.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch {
            huggingFaceManager.syncLocalModelsOnStartup()
            repository.activeSessionId.collect { savedId ->
                if (_activeSessionId.value == null) {
                    if (savedId != null && repository.getSessionById(savedId) != null) {
                        _activeSessionId.value = savedId
                    } else {
                        ensureInitialSession()
                    }
                }
            }
        }
    }

    private suspend fun ensureInitialSession() {
        val currentSessions = sessions.value
        if (currentSessions.isNotEmpty()) {
            val first = currentSessions.first()
            _activeSessionId.value = first.id
            repository.setActiveSessionId(first.id)
        } else {
            createNewSessionInternal()
        }
    }

    fun createNewSession() {
        viewModelScope.launch {
            stopGeneration()
            createNewSessionInternal()
        }
    }

    private suspend fun createNewSessionInternal(): String {
        val id = UUID.randomUUID().toString()
        val settings = providerSettings.value
        val newSession = ChatSessionEntity(
            id = id,
            title = "Neue Studio-Session",
            providerType = settings.selectedProvider.name,
            multiAgentEnabled = settings.multiAgentEnabled
        )
        repository.upsertSession(newSession)
        repository.setActiveSessionId(id)
        _activeSessionId.value = id
        return id
    }

    fun selectSession(sessionId: String) {
        viewModelScope.launch {
            stopGeneration()
            _activeSessionId.value = sessionId
            repository.setActiveSessionId(sessionId)
        }
    }

    fun renameSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            repository.renameSession(sessionId, clean)
        }
    }

    fun togglePinSession(session: ChatSessionEntity) {
        viewModelScope.launch {
            repository.setSessionPinned(session.id, !session.isPinned)
        }
    }

    fun togglePauseSession(session: ChatSessionEntity) {
        viewModelScope.launch {
            val nextPaused = !session.isPaused
            if (nextPaused) {
                stopGeneration()
            }
            repository.setSessionPaused(session.id, nextPaused)
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            if (_activeSessionId.value == sessionId) {
                stopGeneration()
            }
            repository.deleteSession(sessionId)
            val remaining = sessions.value.filterNot { it.id == sessionId }
            if (remaining.isNotEmpty()) {
                val next = remaining.first().id
                _activeSessionId.value = next
                repository.setActiveSessionId(next)
            } else {
                createNewSessionInternal()
            }
        }
    }

    fun clearActiveSession() {
        val sessionId = activeSession.value?.id ?: return
        viewModelScope.launch {
            stopGeneration()
            repository.clearSessionMessagesAndTasks(sessionId)
        }
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isBlank() || _isGenerating.value) return

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            _bannerError.value = null
            _isGenerating.value = true
            _streamingText.value = ""

            val session = activeSession.value ?: run {
                val id = createNewSessionInternal()
                repository.getSessionById(id)!!
            }

            if (session.isPaused) {
                repository.setSessionPaused(session.id, false)
            }

            val existingHistory = repository.getMessagesForSession(session.id)
                .filter { it.role == MessageRole.USER.name || it.role == MessageRole.ASSISTANT.name }
                .takeLast(10)
                .map { AiChatTurn(isUser = it.role == MessageRole.USER.name, text = it.content) }

            // Auto-title first message in session
            if (session.title == "Neue Studio-Session" && existingHistory.isEmpty()) {
                val autoTitle = prompt.replace('\n', ' ').take(42).let {
                    if (prompt.length > 42) "$it..." else it
                }
                repository.renameSession(session.id, autoTitle)
            }

            // Save user message immediately
            repository.upsertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = session.id,
                    role = MessageRole.USER.name,
                    content = prompt
                )
            )

            val settings = providerSettings.value
            val agentsCfg = enabledAgents.value

            try {
                if (settings.multiAgentEnabled) {
                    orchestrator.runMultiAgentTurn(
                        sessionId = session.id,
                        userPrompt = prompt,
                        history = existingHistory,
                        settings = settings,
                        agentsConfig = agentsCfg,
                        onStreamingText = { partial -> _streamingText.value = partial }
                    )
                } else {
                    orchestrator.runSingleAgentTurn(
                        sessionId = session.id,
                        userPrompt = prompt,
                        history = existingHistory,
                        settings = settings,
                        onStreamingText = { partial -> _streamingText.value = partial }
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out", e)
                val msg = "Zeitüberschreitung beim KI-Provider. Bitte erneut versuchen oder Provider wechseln."
                _bannerError.value = msg
                repository.upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = session.id,
                        role = MessageRole.ERROR.name,
                        content = msg
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Generation failed", e)
                val msg = e.localizedMessage ?: "Fehler bei der KI-Generierung."
                _bannerError.value = msg
                repository.upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = session.id,
                        role = MessageRole.ERROR.name,
                        content = msg
                    )
                )
            } finally {
                _streamingText.value = ""
                _isGenerating.value = false
            }
        }
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        _isGenerating.value = false
        _streamingText.value = ""
    }

    fun retryAgentTask(task: AgentTaskEntity) {
        viewModelScope.launch {
            _bannerError.value = null
            val lastUserPrompt = messages.value.lastOrNull { it.role == MessageRole.USER.name }?.content
                ?: task.instructions
            orchestrator.retryAgentTask(task, lastUserPrompt, providerSettings.value)
        }
    }

    fun runDirectWebSearch(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        val sessionId = activeSession.value?.id ?: return
        viewModelScope.launch {
            _bannerError.value = null
            val res = webSearchTool.search(clean)
            res.onSuccess { hits ->
                val payload = ToolExecutionPayload(
                    toolType = ToolType.WEB_SEARCH,
                    title = "Web-Suche: $clean",
                    input = clean,
                    summary = "${hits.size} Ergebnisse gefunden",
                    searchHits = hits
                )
                repository.upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        role = MessageRole.TOOL.name,
                        content = payload.summary,
                        metadataJson = NexusRepository.encodeToolPayload(payload),
                        providerLabel = "Web-Suche"
                    )
                )
            }.onFailure { err ->
                _bannerError.value = err.localizedMessage ?: "Web-Suche fehlgeschlagen."
            }
        }
    }

    fun runDirectWebScrape(url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        val sessionId = activeSession.value?.id ?: return
        viewModelScope.launch {
            _bannerError.value = null
            val res = webScraperTool.scrape(clean)
            res.onSuccess { scraped ->
                val payload = ToolExecutionPayload(
                    toolType = ToolType.WEB_SCRAPE,
                    title = "Web-Scraper: ${scraped.title.take(44)}",
                    input = clean,
                    summary = "${scraped.extractedText.length} Zeichen • ${scraped.linkCount} Links",
                    scrapeResult = scraped
                )
                repository.upsertMessage(
                    ChatMessageEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        role = MessageRole.TOOL.name,
                        content = payload.summary,
                        metadataJson = NexusRepository.encodeToolPayload(payload),
                        providerLabel = "Web-Scraper"
                    )
                )
            }.onFailure { err ->
                _bannerError.value = err.localizedMessage ?: "Web-Scraping fehlgeschlagen."
            }
        }
    }

    fun runCodeSnippet(
        code: String,
        language: String,
        extraPackages: List<String> = emptyList()
    ) {
        val sessionId = activeSession.value?.id ?: return
        viewModelScope.launch {
            _bannerError.value = null
            val result = codeSandboxTool.executeCode(code, language, extraPackages)
            val payload = ToolExecutionPayload(
                toolType = ToolType.CODE_SANDBOX,
                title = "Code-Sandbox (${result.language.uppercase()})",
                input = code.take(60),
                summary = if (result.error == null) {
                    val pkgInfo = if (result.installedPackages.isNotEmpty()) {
                        " • Pakete: ${result.installedPackages.joinToString(", ")}"
                    } else ""
                    "Kompiliert & ausgeführt in ${result.durationMs}ms$pkgInfo"
                } else {
                    "Fehler: ${result.error}"
                },
                codeResult = result
            )
            repository.upsertMessage(
                ChatMessageEntity(
                    id = UUID.randomUUID().toString(),
                    sessionId = sessionId,
                    role = MessageRole.TOOL.name,
                    content = payload.summary,
                    metadataJson = NexusRepository.encodeToolPayload(payload),
                    providerLabel = "Code-Runner"
                )
            )
            _activeCodePreview.value = result
        }
    }

    fun openCodePreview(result: CodeRunResult) {
        _activeCodePreview.value = result
    }

    fun dismissCodePreview() {
        _activeCodePreview.value = null
    }

    fun dismissBannerError() {
        _bannerError.value = null
    }

    // Provider & Hugging Face Actions
    fun selectProvider(type: ProviderType) {
        viewModelScope.launch {
            repository.updateProviderType(type)
        }
    }

    fun saveCustomProviderConfig(baseUrl: String, apiKey: String, modelId: String) {
        viewModelScope.launch {
            repository.updateCustomProviderConfig(baseUrl, apiKey, modelId)
        }
    }

    fun saveHuggingFaceToken(token: String) {
        viewModelScope.launch {
            repository.updateHuggingFaceToken(token)
        }
    }

    fun searchHuggingFaceGguf(query: String) {
        viewModelScope.launch {
            _isSearchingHf.value = true
            _hfSearchError.value = null
            val res = huggingFaceManager.searchGgufRepos(query, providerSettings.value.huggingFaceToken)
            res.onSuccess { repos ->
                _hfSearchResults.value = repos
            }.onFailure { err ->
                _hfSearchError.value = err.localizedMessage ?: "Hugging Face Suche fehlgeschlagen."
            }
            _isSearchingHf.value = false
        }
    }

    fun loadRepoGgufFiles(repoId: String) {
        viewModelScope.launch {
            _hfSearchResults.value = _hfSearchResults.value.map {
                if (it.repoId == repoId) it.copy(isLoadingFiles = true) else it
            }
            val res = huggingFaceManager.fetchRepoGgufFiles(repoId, providerSettings.value.huggingFaceToken)
            res.onSuccess { files ->
                _hfSearchResults.value = _hfSearchResults.value.map {
                    if (it.repoId == repoId) it.copy(ggufFiles = files, isLoadingFiles = false) else it
                }
            }.onFailure { err ->
                _hfSearchError.value = err.localizedMessage
                _hfSearchResults.value = _hfSearchResults.value.map {
                    if (it.repoId == repoId) it.copy(isLoadingFiles = false) else it
                }
            }
        }
    }

    fun downloadGguf(candidate: GgufFileCandidate) {
        huggingFaceManager.startDownload(candidate, providerSettings.value.huggingFaceToken)
    }

    fun cancelGgufDownload(modelId: String) {
        huggingFaceManager.cancelDownload(modelId)
    }

    fun deleteGgufModel(model: GgufModelEntity) {
        viewModelScope.launch {
            if (providerSettings.value.activeGgufPath == model.localPath) {
                llamaCppProvider.unloadModel()
                repository.updateActiveGgufModel("", "")
            }
            huggingFaceManager.deleteLocalModel(model)
        }
    }

    fun activateGgufModel(model: GgufModelEntity) {
        viewModelScope.launch {
            repository.updateProviderType(ProviderType.ON_DEVICE_LLAMACPP)
            repository.updateActiveGgufModel(model.localPath, model.displayName)
            val res = llamaCppProvider.loadModel(model.localPath, model.displayName)
            res.onFailure { err ->
                _bannerError.value = err.localizedMessage ?: "GGUF-Modell konnte nicht geladen werden."
            }
        }
    }

    fun toggleTool(
        multiAgent: Boolean? = null,
        webSearch: Boolean? = null,
        webScraper: Boolean? = null,
        codeRunner: Boolean? = null
    ) {
        viewModelScope.launch {
            repository.updateToolToggles(multiAgent, webSearch, webScraper, codeRunner)
        }
    }

    fun updateEnabledAgents(config: EnabledAgentsConfig) {
        viewModelScope.launch {
            repository.updateEnabledAgents(config)
        }
    }

    override fun onCleared() {
        codeSandboxTool.release()
        llamaCppProvider.releaseOnExit()
        super.onCleared()
    }
}
