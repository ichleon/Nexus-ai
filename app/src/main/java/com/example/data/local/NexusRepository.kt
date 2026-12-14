package com.example.data.local

import com.example.domain.model.CodeRunResult
import com.example.domain.model.EnabledAgentsConfig
import com.example.domain.model.ProviderSettings
import com.example.domain.model.ProviderType
import com.example.domain.model.ToolExecutionPayload
import com.example.domain.model.ToolType
import com.example.domain.model.WebScrapeResult
import com.example.domain.model.WebSearchHit
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class NexusRepository(
    private val dao: NexusDao,
    private val prefs: ProviderPreferencesStore
) {
    val sessions: Flow<List<ChatSessionEntity>> = dao.observeSessions()
    val ggufModels: Flow<List<GgufModelEntity>> = dao.observeGgufModels()
    val providerSettings: Flow<ProviderSettings> = prefs.providerSettings
    val enabledAgents: Flow<EnabledAgentsConfig> = prefs.enabledAgents
    val activeSessionId: Flow<String?> = prefs.activeSessionId

    fun observeMessages(sessionId: String): Flow<List<ChatMessageEntity>> =
        dao.observeMessages(sessionId)

    fun observeAgentTasks(sessionId: String): Flow<List<AgentTaskEntity>> =
        dao.observeAgentTasks(sessionId)

    suspend fun getSessionById(sessionId: String): ChatSessionEntity? =
        dao.getSessionById(sessionId)

    suspend fun getMessagesForSession(sessionId: String): List<ChatMessageEntity> =
        dao.getMessagesForSession(sessionId)

    suspend fun upsertSession(session: ChatSessionEntity) = dao.upsertSession(session)

    suspend fun renameSession(sessionId: String, title: String) =
        dao.renameSession(sessionId, title)

    suspend fun setSessionPinned(sessionId: String, pinned: Boolean) =
        dao.setSessionPinned(sessionId, pinned)

    suspend fun setSessionPaused(sessionId: String, paused: Boolean) =
        dao.setSessionPaused(sessionId, paused)

    suspend fun touchSession(sessionId: String) = dao.touchSession(sessionId)

    suspend fun deleteSession(sessionId: String) = dao.deleteSession(sessionId)

    suspend fun clearSessionMessagesAndTasks(sessionId: String) {
        dao.clearSessionMessages(sessionId)
        dao.clearSessionTasks(sessionId)
        dao.touchSession(sessionId)
    }

    suspend fun upsertMessage(message: ChatMessageEntity) {
        dao.upsertMessage(message)
        dao.touchSession(message.sessionId)
    }

    suspend fun upsertAgentTask(task: AgentTaskEntity) = dao.upsertAgentTask(task)

    suspend fun upsertAgentTasks(tasks: List<AgentTaskEntity>) = dao.upsertAgentTasks(tasks)

    suspend fun getGgufModel(id: String): GgufModelEntity? = dao.getGgufModel(id)

    suspend fun upsertGgufModel(model: GgufModelEntity) = dao.upsertGgufModel(model)

    suspend fun deleteGgufModel(id: String) = dao.deleteGgufModel(id)

    suspend fun setActiveSessionId(sessionId: String) = prefs.setActiveSessionId(sessionId)

    suspend fun updateProviderType(type: ProviderType) = prefs.updateProviderType(type)

    suspend fun updateCustomProviderConfig(baseUrl: String, apiKey: String, modelId: String) =
        prefs.updateCustomProviderConfig(baseUrl, apiKey, modelId)

    suspend fun updateActiveGgufModel(path: String, name: String) =
        prefs.updateActiveGgufModel(path, name)

    suspend fun updateHuggingFaceToken(token: String) = prefs.updateHuggingFaceToken(token)

    suspend fun updateLlamaContextSize(size: Int) = prefs.updateLlamaContextSize(size)

    suspend fun updateToolToggles(
        multiAgent: Boolean? = null,
        webSearch: Boolean? = null,
        webScraper: Boolean? = null,
        codeRunner: Boolean? = null
    ) = prefs.updateToolToggles(multiAgent, webSearch, webScraper, codeRunner)

    suspend fun updateEnabledAgents(config: EnabledAgentsConfig) = prefs.updateEnabledAgents(config)

    companion object {
        fun encodeToolPayload(payload: ToolExecutionPayload): String {
            val root = JSONObject().apply {
                put("toolType", payload.toolType.name)
                put("title", payload.title)
                put("input", payload.input)
                put("summary", payload.summary)
                val hitsArray = JSONArray()
                payload.searchHits.forEach { hit ->
                    hitsArray.put(JSONObject().apply {
                        put("title", hit.title)
                        put("url", hit.url)
                        put("snippet", hit.snippet)
                    })
                }
                put("searchHits", hitsArray)
                payload.scrapeResult?.let { s ->
                    put("scrapeResult", JSONObject().apply {
                        put("url", s.url)
                        put("title", s.title)
                        put("description", s.description)
                        put("headings", JSONArray(s.headings))
                        put("extractedText", s.extractedText)
                        put("linkCount", s.linkCount)
                    })
                }
                payload.codeResult?.let { c ->
                    put("codeResult", JSONObject().apply {
                        put("language", c.language)
                        put("stdout", c.stdout)
                        put("returnValue", c.returnValue)
                        put("error", c.error ?: "")
                        put("durationMs", c.durationMs)
                        put("isHtmlPreviewable", c.isHtmlPreviewable)
                        put("sourceCode", c.sourceCode)
                        put("installedPackages", JSONArray(c.installedPackages))
                    })
                }
            }
            return root.toString()
        }

        fun decodeToolPayload(jsonString: String?): ToolExecutionPayload? {
            if (jsonString.isNullOrBlank()) return null
            return runCatching {
                val root = JSONObject(jsonString)
                val type = ToolType.valueOf(root.optString("toolType", ToolType.NONE.name))
                val hits = buildList {
                    val arr = root.optJSONArray("searchHits") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            WebSearchHit(
                                title = obj.optString("title"),
                                url = obj.optString("url"),
                                snippet = obj.optString("snippet")
                            )
                        )
                    }
                }
                val scrapeObj = root.optJSONObject("scrapeResult")
                val scrape = scrapeObj?.let { s ->
                    val headingsArr = s.optJSONArray("headings") ?: JSONArray()
                    val headings = (0 until headingsArr.length()).map { headingsArr.optString(it) }
                    WebScrapeResult(
                        url = s.optString("url"),
                        title = s.optString("title"),
                        description = s.optString("description"),
                        headings = headings,
                        extractedText = s.optString("extractedText"),
                        linkCount = s.optInt("linkCount", 0)
                    )
                }
                val codeObj = root.optJSONObject("codeResult")
                val code = codeObj?.let { c ->
                    val err = c.optString("error")
                    val pkgsArr = c.optJSONArray("installedPackages") ?: JSONArray()
                    val pkgs = (0 until pkgsArr.length()).map { pkgsArr.optString(it) }
                    CodeRunResult(
                        language = c.optString("language", "javascript"),
                        stdout = c.optString("stdout"),
                        returnValue = c.optString("returnValue"),
                        error = err.takeIf { it.isNotBlank() },
                        durationMs = c.optLong("durationMs", 0L),
                        isHtmlPreviewable = c.optBoolean("isHtmlPreviewable", false),
                        sourceCode = c.optString("sourceCode"),
                        installedPackages = pkgs
                    )
                }
                ToolExecutionPayload(
                    toolType = type,
                    title = root.optString("title"),
                    input = root.optString("input"),
                    summary = root.optString("summary"),
                    searchHits = hits,
                    scrapeResult = scrape,
                    codeResult = code
                )
            }.getOrNull()
        }
    }
}
