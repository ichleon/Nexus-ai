package com.example.domain.model

enum class ProviderType(val displayName: String, val shortBadge: String) {
    FIREBASE_GEMINI("Vordefiniert (Gemini Cloud)", "Gemini"),
    CUSTOM_OPENAI("Custom API (OpenAI-kompatibel)", "Custom API"),
    ON_DEVICE_LLAMACPP("Lokal On-Device (llama.cpp / GGUF)", "llama.cpp")
}

enum class AgentRole(
    val displayName: String,
    val badge: String,
    val description: String
) {
    PLANNER("Planner", "PLAN", "Zerlegt Aufgaben & koordiniert Agenten"),
    RESEARCHER("Researcher", "WEB", "Web-Suche & HTML-Scraping"),
    CODER("Coder", "CODE", "Code-Erstellung & Sandbox-Ausführung"),
    CODE_VERIFIER("Code-QA Sub-Agent", "VERIFY", "Kompiliert, prüft stdout/Code & gibt Fehleranalyse an Coder zurück"),
    REVIEWER("Reviewer", "QA", "Prüft Fakten, Code & fasst zusammen")
}

enum class TaskStatus(val label: String) {
    QUEUED("Wartend"),
    RUNNING("Läuft"),
    PAUSED("Pausiert"),
    COMPLETED("Fertig"),
    FAILED("Fehler"),
    CANCELLED("Abgebrochen")
}

enum class ToolType(val label: String) {
    NONE("Kein Tool"),
    WEB_SEARCH("Web-Suche"),
    WEB_SCRAPE("Web-Scraper"),
    CODE_SANDBOX("Code-Sandbox")
}

enum class MessageRole {
    USER,
    ASSISTANT,
    ORCHESTRATION,
    TOOL,
    ERROR
}

enum class ModelDownloadStatus {
    AVAILABLE,
    DOWNLOADING,
    READY,
    FAILED
}

data class ProviderSettings(
    val selectedProvider: ProviderType = ProviderType.FIREBASE_GEMINI,
    val customBaseUrl: String = "https://api.openai.com/v1",
    val customApiKey: String = "",
    val customModelId: String = "gpt-4o-mini",
    val activeGgufPath: String = "",
    val activeGgufName: String = "",
    val llamaContextSize: Int = 2048,
    val huggingFaceToken: String = "",
    val multiAgentEnabled: Boolean = true,
    val webSearchEnabled: Boolean = true,
    val webScraperEnabled: Boolean = true,
    val codeRunnerEnabled: Boolean = true
)

data class EnabledAgentsConfig(
    val plannerEnabled: Boolean = true,
    val researcherEnabled: Boolean = true,
    val coderEnabled: Boolean = true,
    val codeVerifierEnabled: Boolean = true,
    val reviewerEnabled: Boolean = true
)

data class WebSearchHit(
    val title: String,
    val url: String,
    val snippet: String
)

data class WebScrapeResult(
    val url: String,
    val title: String,
    val description: String,
    val headings: List<String>,
    val extractedText: String,
    val linkCount: Int
)

data class CodeRunResult(
    val language: String,
    val stdout: String,
    val returnValue: String,
    val error: String?,
    val durationMs: Long,
    val isHtmlPreviewable: Boolean,
    val sourceCode: String,
    val installedPackages: List<String> = emptyList()
)

data class ToolExecutionPayload(
    val toolType: ToolType,
    val title: String,
    val input: String,
    val summary: String,
    val searchHits: List<WebSearchHit> = emptyList(),
    val scrapeResult: WebScrapeResult? = null,
    val codeResult: CodeRunResult? = null
)

data class GgufFileCandidate(
    val repoId: String,
    val filename: String,
    val quantization: String,
    val sizeBytes: Long,
    val downloadUrl: String
)

data class HuggingFaceRepoItem(
    val repoId: String,
    val author: String,
    val downloads: Long,
    val likes: Long,
    val tags: List<String>,
    val ggufFiles: List<GgufFileCandidate> = emptyList(),
    val isLoadingFiles: Boolean = false
)

data class PlannedAgentSubTask(
    val role: AgentRole,
    val title: String,
    val instructions: String,
    val tool: ToolType,
    val toolInput: String = ""
)
