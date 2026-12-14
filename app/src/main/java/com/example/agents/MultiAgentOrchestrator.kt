package com.example.agents

import android.util.Log
import com.example.ai.AiChatTurn
import com.example.ai.AiProviderRouter
import com.example.data.local.AgentTaskEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NexusRepository
import com.example.domain.model.AgentRole
import com.example.domain.model.EnabledAgentsConfig
import com.example.domain.model.MessageRole
import com.example.domain.model.PlannedAgentSubTask
import com.example.domain.model.ProviderSettings
import com.example.domain.model.TaskStatus
import com.example.domain.model.ToolExecutionPayload
import com.example.domain.model.ToolType
import com.example.tools.CodeSandboxTool
import com.example.tools.WebScraperTool
import com.example.tools.WebSearchTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val TAG = "MultiAgentOrchestrator"

class MultiAgentOrchestrator(
    private val providerRouter: AiProviderRouter,
    private val repository: NexusRepository,
    private val webSearchTool: WebSearchTool,
    private val webScraperTool: WebScraperTool,
    private val codeSandboxTool: CodeSandboxTool
) {

    suspend fun runSingleAgentTurn(
        sessionId: String,
        userPrompt: String,
        history: List<AiChatTurn>,
        settings: ProviderSettings,
        onStreamingText: (String) -> Unit
    ) {
        val provider = providerRouter.resolve(settings.selectedProvider)

        // Check if user pasted a URL or explicit command while single-agent mode is active
        val toolContext = runQuickSingleToolIfNeeded(sessionId, userPrompt, settings)
        val systemPrompt = buildString {
            append("Du bist Nexus AI, ein präziser, hilfreicher KI-Assistent in einem modernen Entwickler-Studio. ")
            append("Antworte auf Deutsch (es sei denn, der Nutzer schreibt in einer anderen Sprache). ")
            append("Nutze sauberes Markdown und umschließe ausführbaren Code mit ```python, ```javascript oder ```html Fences. Python unterstützt externe Bibliotheken via # pip: paketname.")
        }
        val augmentedPrompt = if (toolContext.isNotBlank()) {
            "$userPrompt\n\n[Live Tool-Kontext]\n$toolContext"
        } else {
            userPrompt
        }

        val assistantId = UUID.randomUUID().toString()
        val sb = StringBuilder()
        provider.streamChat(systemPrompt, history, augmentedPrompt, settings).collect { delta ->
            sb.append(delta)
            onStreamingText(sb.toString())
        }

        val finalText = sb.toString().ifBlank {
            "Keine Antwort vom ausgewählten Provider erhalten."
        }
        repository.upsertMessage(
            ChatMessageEntity(
                id = assistantId,
                sessionId = sessionId,
                role = MessageRole.ASSISTANT.name,
                content = finalText,
                providerLabel = settings.selectedProvider.shortBadge
            )
        )
    }

    suspend fun runMultiAgentTurn(
        sessionId: String,
        userPrompt: String,
        history: List<AiChatTurn>,
        settings: ProviderSettings,
        agentsConfig: EnabledAgentsConfig,
        onStreamingText: (String) -> Unit
    ) {
        val provider = providerRouter.resolve(settings.selectedProvider)
        val orchestrationMsgId = UUID.randomUUID().toString()

        // 1. Insert Shared Orchestration Message + Planner Task immediately so UI renders live card
        repository.upsertMessage(
            ChatMessageEntity(
                id = orchestrationMsgId,
                sessionId = sessionId,
                role = MessageRole.ORCHESTRATION.name,
                content = "Multi-Agenten-Koordination gestartet...",
                providerLabel = settings.selectedProvider.shortBadge
            )
        )

        val plannerTaskId = UUID.randomUUID().toString()
        if (agentsConfig.plannerEnabled) {
            repository.upsertAgentTask(
                AgentTaskEntity(
                    id = plannerTaskId,
                    sessionId = sessionId,
                    messageId = orchestrationMsgId,
                    agentRole = AgentRole.PLANNER.name,
                    agentName = AgentRole.PLANNER.displayName,
                    title = "Aufgabenanalyse & Team-Aufteilung",
                    instructions = userPrompt.take(140),
                    assignedTool = ToolType.NONE.name,
                    status = TaskStatus.RUNNING.name,
                    sortOrder = 0
                )
            )
        }

        // 2. Ask Planner to decompose prompt into parallel/sequential agent subtasks
        val planResult = createExecutionPlan(provider, userPrompt, settings, agentsConfig)
        val strategySummary = planResult.first
        val plannedSubTasks = planResult.second

        if (agentsConfig.plannerEnabled) {
            repository.upsertAgentTask(
                AgentTaskEntity(
                    id = plannerTaskId,
                    sessionId = sessionId,
                    messageId = orchestrationMsgId,
                    agentRole = AgentRole.PLANNER.name,
                    agentName = AgentRole.PLANNER.displayName,
                    title = "Aufgabenanalyse & Team-Aufteilung",
                    instructions = userPrompt.take(140),
                    assignedTool = ToolType.NONE.name,
                    status = TaskStatus.COMPLETED.name,
                    outputPreview = strategySummary,
                    sortOrder = 0
                )
            )
        }

        repository.upsertMessage(
            ChatMessageEntity(
                id = orchestrationMsgId,
                sessionId = sessionId,
                role = MessageRole.ORCHESTRATION.name,
                content = strategySummary,
                providerLabel = settings.selectedProvider.shortBadge
            )
        )

        val workerTasks = plannedSubTasks.filter { it.role != AgentRole.REVIEWER }
        val reviewerPlan = plannedSubTasks.firstOrNull { it.role == AgentRole.REVIEWER }

        val taskEntities = workerTasks.mapIndexed { idx, sub ->
            AgentTaskEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                messageId = orchestrationMsgId,
                agentRole = sub.role.name,
                agentName = sub.role.displayName,
                title = sub.title,
                instructions = sub.instructions,
                assignedTool = sub.tool.name,
                toolInput = sub.toolInput,
                status = TaskStatus.QUEUED.name,
                sortOrder = idx * 2 + 1
            )
        }

        val verifierMap: Map<String, AgentTaskEntity> = if (agentsConfig.codeVerifierEnabled) {
            taskEntities.filter { it.assignedTool == ToolType.CODE_SANDBOX.name }
                .associate { coderTask ->
                    coderTask.id to AgentTaskEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        messageId = orchestrationMsgId,
                        agentRole = AgentRole.CODE_VERIFIER.name,
                        agentName = AgentRole.CODE_VERIFIER.displayName,
                        title = "Code kompilieren, stdout & Code prüfen",
                        instructions = "Kompiliert Code, prüft stdout und Quellcode auf Fehler und meldet Fehleranalyse an Coder.",
                        assignedTool = ToolType.CODE_SANDBOX.name,
                        status = TaskStatus.QUEUED.name,
                        sortOrder = coderTask.sortOrder + 1
                    )
                }
        } else emptyMap()

        val reviewerTaskEntity = if (agentsConfig.reviewerEnabled) {
            AgentTaskEntity(
                id = UUID.randomUUID().toString(),
                sessionId = sessionId,
                messageId = orchestrationMsgId,
                agentRole = AgentRole.REVIEWER.name,
                agentName = AgentRole.REVIEWER.displayName,
                title = reviewerPlan?.title ?: "Qualitätsprüfung & Synthese",
                instructions = reviewerPlan?.instructions ?: "Ergebnisse prüfen und finale Antwort erstellen.",
                assignedTool = ToolType.NONE.name,
                status = TaskStatus.QUEUED.name,
                sortOrder = taskEntities.size * 2 + 2
            )
        } else null

        val allCreated = taskEntities + verifierMap.values + listOfNotNull(reviewerTaskEntity)
        if (allCreated.isNotEmpty()) {
            repository.upsertAgentTasks(allCreated)
        }

        // 3. Execute worker agent subtasks concurrently via coroutineScope + async
        val workerOutputs: List<Pair<AgentTaskEntity, String>> = coroutineScope {
            taskEntities.map { task ->
                async {
                    executeSingleWorkerTask(
                        sessionId = sessionId,
                        task = task,
                        userPrompt = userPrompt,
                        settings = settings,
                        verifierTask = verifierMap[task.id]
                    )
                }
            }.awaitAll()
        }

        // 4. Reviewer / Synthesis pass streaming final answer into chat
        reviewerTaskEntity?.let { rev ->
            repository.upsertAgentTask(rev.copy(status = TaskStatus.RUNNING.name, updatedAt = System.currentTimeMillis()))
        }

        val synthesisSystemPrompt = buildString {
            append("Du bist der leitende Studio-Orchestrator von Nexus AI. ")
            append("Synthetisiere die Teil-Ergebnisse deiner spezialisierten Agenten zu einer klaren, gut strukturierten finalen Antwort auf Deutsch. ")
            append("Wenn Code erstellt und getestet wurde, präsentiere den vollständigen Code in einem ```python, ```javascript oder ```html Block und erwähne das Testergebnis. ")
            append("Wenn Web-Quellen recherchiert wurden, nenne die wichtigsten URLs.")
        }

        val contextBlock = buildString {
            append("Nutzeranfrage:\n").append(userPrompt).append("\n\n")
            workerOutputs.forEach { (task, output) ->
                append("--- Agent: ${task.agentName} (${task.title}) ---\n")
                if (task.toolResultSummary.isNotBlank()) {
                    append("Tool-Ausgabe:\n").append(task.toolResultSummary).append("\n")
                }
                append("Analyse:\n").append(output).append("\n\n")
            }
        }

        val assistantMsgId = UUID.randomUUID().toString()
        val finalBuffer = StringBuilder()
        provider.streamChat(synthesisSystemPrompt, history, contextBlock, settings).collect { delta ->
            finalBuffer.append(delta)
            onStreamingText(finalBuffer.toString())
        }

        val finalAnswer = finalBuffer.toString().ifBlank {
            workerOutputs.joinToString("\n\n") { (t, out) -> "**${t.agentName}**: $out" }
        }

        reviewerTaskEntity?.let { rev ->
            repository.upsertAgentTask(
                rev.copy(
                    status = TaskStatus.COMPLETED.name,
                    outputPreview = "Synthese abgeschlossen (${finalAnswer.length} Zeichen).",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        repository.upsertMessage(
            ChatMessageEntity(
                id = assistantMsgId,
                sessionId = sessionId,
                role = MessageRole.ASSISTANT.name,
                content = finalAnswer,
                providerLabel = "${settings.selectedProvider.shortBadge} • Multi-Agent"
            )
        )
    }

    suspend fun retryAgentTask(
        task: AgentTaskEntity,
        userPrompt: String,
        settings: ProviderSettings
    ) {
        executeSingleWorkerTask(
            sessionId = task.sessionId,
            task = task,
            userPrompt = userPrompt,
            settings = settings,
            verifierTask = null
        )
    }

    private suspend fun executeSingleWorkerTask(
        sessionId: String,
        task: AgentTaskEntity,
        userPrompt: String,
        settings: ProviderSettings,
        verifierTask: AgentTaskEntity? = null
    ): Pair<AgentTaskEntity, String> {
        val provider = providerRouter.resolve(settings.selectedProvider)
        var currentTask = task.copy(
            status = TaskStatus.RUNNING.name,
            updatedAt = System.currentTimeMillis()
        )
        repository.upsertAgentTask(currentTask)

        return try {
            val toolType = runCatching { ToolType.valueOf(task.assignedTool) }
                .getOrDefault(ToolType.NONE)
            var toolContext = ""
            var toolSummary = ""

            when (toolType) {
                ToolType.WEB_SEARCH -> {
                    val query = task.toolInput.ifBlank { userPrompt }.take(140)
                    val searchRes = webSearchTool.search(query)
                    searchRes.onSuccess { hits ->
                        toolSummary = "${hits.size} Web-Ergebnisse zu \"$query\""
                        toolContext = hits.joinToString("\n") { "- ${it.title} (${it.url}): ${it.snippet}" }
                        val payload = ToolExecutionPayload(
                            toolType = ToolType.WEB_SEARCH,
                            title = "Web-Suche: $query",
                            input = query,
                            summary = toolSummary,
                            searchHits = hits
                        )
                        repository.upsertMessage(
                            ChatMessageEntity(
                                id = UUID.randomUUID().toString(),
                                sessionId = sessionId,
                                role = MessageRole.TOOL.name,
                                content = toolSummary,
                                metadataJson = NexusRepository.encodeToolPayload(payload),
                                providerLabel = task.agentName
                            )
                        )
                    }.onFailure { err ->
                        toolSummary = "Suche fehlgeschlagen: ${err.localizedMessage}"
                    }
                }

                ToolType.WEB_SCRAPE -> {
                    val targetUrl = task.toolInput.ifBlank { extractFirstUrl(userPrompt).orEmpty() }
                    if (targetUrl.isNotBlank()) {
                        val scrapeRes = webScraperTool.scrape(targetUrl)
                        scrapeRes.onSuccess { scraped ->
                            toolSummary = "Gescraped: ${scraped.title} (${scraped.extractedText.length} Zeichen)"
                            toolContext = "Titel: ${scraped.title}\nBeschreibung: ${scraped.description}\nÜberschriften: ${scraped.headings.joinToString(", ")}\nInhalt:\n${scraped.extractedText.take(2200)}"
                            val payload = ToolExecutionPayload(
                                toolType = ToolType.WEB_SCRAPE,
                                title = "Web-Scraper: ${scraped.title.take(48)}",
                                input = targetUrl,
                                summary = toolSummary,
                                scrapeResult = scraped
                            )
                            repository.upsertMessage(
                                ChatMessageEntity(
                                    id = UUID.randomUUID().toString(),
                                    sessionId = sessionId,
                                    role = MessageRole.TOOL.name,
                                    content = toolSummary,
                                    metadataJson = NexusRepository.encodeToolPayload(payload),
                                    providerLabel = task.agentName
                                )
                            )
                        }.onFailure { err ->
                            toolSummary = "Scraping fehlgeschlagen: ${err.localizedMessage}"
                        }
                    }
                }

                ToolType.CODE_SANDBOX -> {
                    val codeGenPrompt = buildString {
                        append("Erstelle für folgende Aufgabe kompakten, direkt ausführbaren Python-3-Code (mit externen Bibliotheken falls nötig, z.B. numpy, sympy, requests) oder JavaScript/HTML-Code. ")
                        append("Wenn du Python nutzt, gib den Code in einem ```python Block zurück und nutze print(...) für Ausgaben. ")
                        append("Aufgabe: ${task.instructions}\nNutzerkontext: $userPrompt")
                    }
                    var generated = provider.generateText(
                        systemPrompt = "Du bist der Coder-Agent von Nexus AI. Schreibe sauberen, fehlerfreien Python-, JavaScript- oder HTML-Code.",
                        userPrompt = codeGenPrompt,
                        settings = settings
                    )
                    var extracted = extractCodeBlock(generated)
                    var codeToRun = extracted.first.ifBlank { generated }
                    var langHint = extracted.second

                    var runResult = codeSandboxTool.executeCode(codeToRun, langHint)
                    var repairLog = ""

                    if (verifierTask != null) {
                        var currentVerifier: AgentTaskEntity = verifierTask
                        val maxAttempts = 3
                        for (attempt in 1..maxAttempts) {
                            currentVerifier = currentVerifier.copy(
                                status = TaskStatus.RUNNING.name,
                                toolResultSummary = "Prüfung $attempt/$maxAttempts: Kompiliere & prüfe stdout/Code",
                                updatedAt = System.currentTimeMillis()
                            )
                            repository.upsertAgentTask(currentVerifier)

                            if (attempt > 1) {
                                runResult = codeSandboxTool.executeCode(codeToRun, langHint)
                            }

                            val auditError = inspectCodeAndStdout(
                                provider = provider,
                                code = codeToRun,
                                language = runResult.language,
                                stdout = runResult.stdout,
                                returnValue = runResult.returnValue,
                                runtimeError = runResult.error,
                                userPrompt = userPrompt,
                                settings = settings
                            )

                            if (auditError == null) {
                                val passSummary = if (attempt == 1) {
                                    "Verifiziert (1. Lauf): Keine Fehler in Code & stdout."
                                } else {
                                    "Verifiziert nach $attempt Läufen: Fehler durch Coder behoben."
                                }
                                currentVerifier = currentVerifier.copy(
                                    status = TaskStatus.COMPLETED.name,
                                    toolResultSummary = passSummary,
                                    outputPreview = "Stdout: ${runResult.stdout.take(180).ifBlank { "(leer)" }}",
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.upsertAgentTask(currentVerifier)
                                repairLog = passSummary
                                break
                            } else if (attempt < maxAttempts) {
                                currentVerifier = currentVerifier.copy(
                                    status = TaskStatus.RUNNING.name,
                                    toolResultSummary = "Fehler in Lauf $attempt → Analyse an Coder",
                                    outputPreview = auditError.take(300),
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.upsertAgentTask(currentVerifier)

                                currentTask = currentTask.copy(
                                    toolResultSummary = "Repariere Code (Versuch ${attempt + 1}/$maxAttempts)...",
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.upsertAgentTask(currentTask)

                                val repairPrompt = buildString {
                                    append("Dein vorheriger Code hat bei der Kompilierung/Ausführung einen Fehler verursacht.\n")
                                    append("Ursprüngliche Aufgabe: ${task.instructions}\n")
                                    append("Nutzeranfrage: $userPrompt\n\n")
                                    append("Fehlerhafter Code:\n```${runResult.language}\n$codeToRun\n```\n\n")
                                    append("Compiler-/Laufzeitfehler: ${runResult.error ?: "keiner"}\n")
                                    append("Stdout:\n${runResult.stdout.ifBlank { "(leer)" }}\n\n")
                                    append("Fehleranalyse des Code-QA Sub-Agents:\n$auditError\n\n")
                                    append("Behebe alle genannten Fehler vollständig und gib den korrigierten Code in einem einzigen ```${runResult.language} Block zurück.")
                                }
                                generated = provider.generateText(
                                    systemPrompt = "Du bist der Coder-Agent von Nexus AI. Repariere den fehlerhaften Code exakt anhand der Sub-Agent-Fehleranalyse.",
                                    userPrompt = repairPrompt,
                                    settings = settings
                                )
                                extracted = extractCodeBlock(generated)
                                codeToRun = extracted.first.ifBlank { generated }
                                langHint = extracted.second.ifBlank { runResult.language }
                            } else {
                                currentVerifier = currentVerifier.copy(
                                    status = TaskStatus.FAILED.name,
                                    toolResultSummary = "Fehler nach $maxAttempts Läufen verblieben",
                                    outputPreview = auditError.take(320),
                                    updatedAt = System.currentTimeMillis()
                                )
                                repository.upsertAgentTask(currentVerifier)
                                repairLog = "Restfehler nach $maxAttempts Prüfungen: $auditError"
                            }
                        }
                    }

                    toolSummary = if (runResult.error == null) {
                        val suffix = if (repairLog.isNotBlank()) " • $repairLog" else ""
                        "Code ausgeführt in ${runResult.durationMs}ms$suffix"
                    } else {
                        "Sandbox-Fehler: ${runResult.error}"
                    }
                    toolContext = buildString {
                        append("Code:\n```${runResult.language}\n${runResult.sourceCode}\n```\n")
                        append("Stdout: ${runResult.stdout}\n")
                        append("Return: ${runResult.returnValue}\n")
                        append("Fehler: ${runResult.error ?: "keiner"}")
                        if (repairLog.isNotBlank()) {
                            append("\nSub-Agent Verifikation: $repairLog")
                        }
                    }

                    val payload = ToolExecutionPayload(
                        toolType = ToolType.CODE_SANDBOX,
                        title = "Code-Sandbox (${runResult.language.uppercase()})",
                        input = task.title,
                        summary = toolSummary,
                        codeResult = runResult
                    )
                    repository.upsertMessage(
                        ChatMessageEntity(
                            id = UUID.randomUUID().toString(),
                            sessionId = sessionId,
                            role = MessageRole.TOOL.name,
                            content = toolSummary,
                            metadataJson = NexusRepository.encodeToolPayload(payload),
                            providerLabel = if (verifierTask != null) "${task.agentName} ↔ Verify" else task.agentName
                        )
                    )
                }

                ToolType.NONE -> Unit
            }

            val agentOutput = if (toolType == ToolType.CODE_SANDBOX && toolContext.isNotBlank()) {
                toolContext
            } else {
                val agentSystem = "Du bist der ${task.agentName}-Agent in Nexus AI. Bearbeite präzise deinen Teilauftrag auf Deutsch."
                val agentPrompt = buildString {
                    append("Teilauftrag: ${task.title}\nAnweisung: ${task.instructions}\nUrsprüngliche Frage: $userPrompt")
                    if (toolContext.isNotBlank()) {
                        append("\n\nTool-Ergebnisse:\n$toolContext")
                    }
                }
                provider.generateText(agentSystem, agentPrompt, settings)
            }

            currentTask = currentTask.copy(
                status = TaskStatus.COMPLETED.name,
                outputPreview = agentOutput.take(360),
                toolResultSummary = toolSummary,
                updatedAt = System.currentTimeMillis()
            )
            repository.upsertAgentTask(currentTask)
            currentTask to agentOutput
        } catch (e: CancellationException) {
            currentTask = currentTask.copy(
                status = TaskStatus.CANCELLED.name,
                outputPreview = "Aufgabe abgebrochen.",
                updatedAt = System.currentTimeMillis()
            )
            repository.upsertAgentTask(currentTask)
            throw e
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Worker task failed: ${task.title} (cause=${e.cause?.javaClass?.simpleName}: ${e.cause?.message})",
                e
            )
            val primaryMsg = e.localizedMessage ?: "Unbekannter Fehler"
            val causeMsg = e.cause?.localizedMessage
            val errMsg = if (!causeMsg.isNullOrBlank() && causeMsg !in primaryMsg) {
                "$primaryMsg ($causeMsg)"
            } else {
                primaryMsg
            }
            currentTask = currentTask.copy(
                status = TaskStatus.FAILED.name,
                outputPreview = errMsg,
                updatedAt = System.currentTimeMillis()
            )
            repository.upsertAgentTask(currentTask)
            currentTask to "Fehler im Agenten ${task.agentName}: $errMsg"
        }
    }

    private suspend fun createExecutionPlan(
        provider: com.example.ai.AiProviderClient,
        userPrompt: String,
        settings: ProviderSettings,
        agentsConfig: EnabledAgentsConfig
    ): Pair<String, List<PlannedAgentSubTask>> {
        val allowedRoles = buildList {
            if (agentsConfig.researcherEnabled) add("RESEARCHER")
            if (agentsConfig.coderEnabled) add("CODER")
            if (agentsConfig.reviewerEnabled) add("REVIEWER")
        }
        val allowedTools = buildList {
            add("NONE")
            if (settings.webSearchEnabled) add("WEB_SEARCH")
            if (settings.webScraperEnabled) add("WEB_SCRAPE")
            if (settings.codeRunnerEnabled) add("CODE_SANDBOX")
        }

        val plannerSystem = """
            Du bist der Planner-Agent in Nexus AI. Zerlege die Nutzeranfrage in 1 bis 3 spezialisierte Teilaufgaben.
            Erlaubte Rollen: ${allowedRoles.joinToString(", ")}.
            Erlaubte Tools: ${allowedTools.joinToString(", ")}.
            Nutze WEB_SEARCH für aktuelle Fakten/Recherchen, WEB_SCRAPE wenn eine URL genannt wird, CODE_SANDBOX wenn Code/Berechnungen/HTML benötigt werden.
        """.trimIndent()

        val rawPlan = runCatching {
            provider.generateStructuredPlanJson(plannerSystem, userPrompt, settings)
        }.getOrNull()

        val parsed = rawPlan?.let { parsePlanJson(it, settings, agentsConfig) }
        if (parsed != null && parsed.second.isNotEmpty()) {
            return parsed
        }

        return buildHeuristicFallbackPlan(userPrompt, settings, agentsConfig)
    }

    private suspend fun inspectCodeAndStdout(
        provider: com.example.ai.AiProviderClient,
        code: String,
        language: String,
        stdout: String,
        returnValue: String,
        runtimeError: String?,
        userPrompt: String,
        settings: ProviderSettings
    ): String? {
        if (!runtimeError.isNullOrBlank()) {
            return "Compiler-/Laufzeitfehler erkannt: $runtimeError"
        }

        val stdoutLines = stdout.lines()
        val errorSignatures = listOf(
            "traceback (most recent call last)",
            "syntaxerror",
            "indentationerror",
            "nameerror",
            "typeerror",
            "valueerror",
            "referenceerror",
            "modulenotfounderror",
            "importerror",
            "zerodivisionerror",
            "attributeerror",
            "keyerror",
            "indexerror",
            "runtimeerror",
            "assertionerror"
        )
        val matchedStdoutError = stdoutLines.firstOrNull { line ->
            val lower = line.trim().lowercase()
            errorSignatures.any { sig -> lower.contains(sig) } ||
                lower.startsWith("error:") ||
                lower.startsWith("exception:") ||
                lower.startsWith("fehler:")
        }
        if (matchedStdoutError != null) {
            return "Fehlerausgabe im Stdout erkannt ($matchedStdoutError):\n${stdout.take(500)}"
        }

        return try {
            val auditSystemPrompt = buildString {
                append("Du bist der Code-QA Sub-Agent von Nexus AI. ")
                append("Prüfe sowohl den Quellcode als auch das Ausführungsergebnis (stdout und Rückgabewert) streng auf Syntaxfehler, Laufzeitfehler, fehlende Ausgaben, Logikfehler oder Abweichungen von der Nutzeranfrage. ")
                append("Wenn der Code sauber kompiliert, fehlerfrei ausgeführt wurde und fachlich korrekt ist, antworte ausschließlich mit dem Wort: OK")
                append("\nWenn ein Fehler oder Bug vorliegt, antworte mit einer prägnanten deutschen Fehleranalyse und konkreten Korrekturhinweisen für den Coder-Agenten.")
            }
            val auditUserPrompt = buildString {
                append("Nutzeranfrage:\n").append(userPrompt.take(600)).append("\n\n")
                append("Sprache: ").append(language).append("\n")
                append("Quellcode:\n```").append(language).append("\n").append(code.take(3500)).append("\n```\n\n")
                append("Stdout:\n").append(stdout.ifBlank { "(leer)" }.take(1200)).append("\n\n")
                append("Rückgabewert: ").append(returnValue.ifBlank { "(keiner)" }.take(400))
            }
            val verdict = provider.generateText(
                systemPrompt = auditSystemPrompt,
                userPrompt = auditUserPrompt,
                settings = settings
            ).trim()

            val normalized = verdict
                .replace("`", "")
                .trim()
                .trimEnd('.', '!', ':')
            if (normalized.equals("OK", ignoreCase = true) ||
                normalized.startsWith("OK\n", ignoreCase = true) ||
                normalized.startsWith("OK ", ignoreCase = true)
            ) {
                null
            } else {
                verdict.ifBlank { null }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Code-QA inspection skipped due to provider exception", e)
            null
        }
    }

    private fun parsePlanJson(
        raw: String,
        settings: ProviderSettings,
        agentsConfig: EnabledAgentsConfig
    ): Pair<String, List<PlannedAgentSubTask>>? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val startIdx = cleaned.indexOf('{')
        val endIdx = cleaned.lastIndexOf('}')
        if (startIdx == -1 || endIdx <= startIdx) return null

        return runCatching {
            val json = JSONObject(cleaned.substring(startIdx, endIdx + 1))
            val summary = json.optString("strategySummary", "Multi-Agenten-Plan erstellt.")
            val arr = json.optJSONArray("tasks") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val role = runCatching { AgentRole.valueOf(obj.optString("role", "RESEARCHER").uppercase()) }
                        .getOrDefault(AgentRole.RESEARCHER)
                    if (!isRoleEnabled(role, agentsConfig)) continue

                    var tool = runCatching { ToolType.valueOf(obj.optString("tool", "NONE").uppercase()) }
                        .getOrDefault(ToolType.NONE)
                    if (!isToolEnabled(tool, settings)) tool = ToolType.NONE

                    val title = obj.optString("title").ifBlank { role.displayName }
                    val instructions = obj.optString("instructions").ifBlank { title }
                    val toolInput = obj.optString("toolInput")
                    add(PlannedAgentSubTask(role, title, instructions, tool, toolInput))
                }
            }
            summary to list
        }.getOrNull()
    }

    private fun buildHeuristicFallbackPlan(
        userPrompt: String,
        settings: ProviderSettings,
        agentsConfig: EnabledAgentsConfig
    ): Pair<String, List<PlannedAgentSubTask>> {
        val lower = userPrompt.lowercase()
        val url = extractFirstUrl(userPrompt)
        val tasks = mutableListOf<PlannedAgentSubTask>()

        if (agentsConfig.researcherEnabled) {
            when {
                url != null && settings.webScraperEnabled -> {
                    tasks.add(
                        PlannedAgentSubTask(
                            role = AgentRole.RESEARCHER,
                            title = "Webseite auslesen & analysieren",
                            instructions = "Inhalt von $url strukturieren und Kernpunkte extrahieren.",
                            tool = ToolType.WEB_SCRAPE,
                            toolInput = url
                        )
                    )
                }
                settings.webSearchEnabled && (
                    "suche" in lower || "aktuell" in lower || "news" in lower ||
                        "preis" in lower || "was ist" in lower || "recherch" in lower || "wer ist" in lower
                    ) -> {
                    tasks.add(
                        PlannedAgentSubTask(
                            role = AgentRole.RESEARCHER,
                            title = "Live-Webrecherche durchführen",
                            instructions = "Relevante Fakten und Quellen im Web suchen.",
                            tool = ToolType.WEB_SEARCH,
                            toolInput = userPrompt.take(100)
                        )
                    )
                }
                else -> {
                    tasks.add(
                        PlannedAgentSubTask(
                            role = AgentRole.RESEARCHER,
                            title = "Kontext & Faktenanalyse",
                            instructions = "Kernanforderungen und Fachwissen zur Anfrage strukturieren.",
                            tool = ToolType.NONE
                        )
                    )
                }
            }
        }

        if (agentsConfig.coderEnabled && (
                "code" in lower || "python" in lower || "numpy" in lower || "pandas" in lower ||
                    "script" in lower || "javascript" in lower || "html" in lower ||
                    "programm" in lower || "berechne" in lower || "funktion" in lower || "algorithm" in lower
                )
        ) {
            tasks.add(
                PlannedAgentSubTask(
                    role = AgentRole.CODER,
                    title = "Code erstellen & in Sandbox testen",
                    instructions = "Ausführbaren Code schreiben und verifizieren.",
                    tool = if (settings.codeRunnerEnabled) ToolType.CODE_SANDBOX else ToolType.NONE,
                    toolInput = userPrompt
                )
            )
        }

        if (tasks.isEmpty()) {
            tasks.add(
                PlannedAgentSubTask(
                    role = AgentRole.RESEARCHER,
                    title = "Analyse & Lösungserarbeitung",
                    instructions = userPrompt,
                    tool = ToolType.NONE
                )
            )
        }

        return "Aufgabe auf ${tasks.size} spezialisierte Agenten verteilt." to tasks
    }

    private suspend fun runQuickSingleToolIfNeeded(
        sessionId: String,
        userPrompt: String,
        settings: ProviderSettings
    ): String {
        val url = extractFirstUrl(userPrompt)
        if (url != null && settings.webScraperEnabled) {
            val res = webScraperTool.scrape(url).getOrNull()
            if (res != null) {
                val payload = ToolExecutionPayload(
                    toolType = ToolType.WEB_SCRAPE,
                    title = "Web-Scraper: ${res.title.take(42)}",
                    input = url,
                    summary = "${res.extractedText.length} Zeichen extrahiert",
                    scrapeResult = res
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
                return "Gescrapte Seite (${res.url}):\nTitel: ${res.title}\n${res.extractedText.take(2000)}"
            }
        }
        return ""
    }

    private fun isRoleEnabled(role: AgentRole, config: EnabledAgentsConfig): Boolean = when (role) {
        AgentRole.PLANNER -> config.plannerEnabled
        AgentRole.RESEARCHER -> config.researcherEnabled
        AgentRole.CODER -> config.coderEnabled
        AgentRole.CODE_VERIFIER -> config.codeVerifierEnabled
        AgentRole.REVIEWER -> config.reviewerEnabled
    }

    private fun isToolEnabled(tool: ToolType, settings: ProviderSettings): Boolean = when (tool) {
        ToolType.NONE -> true
        ToolType.WEB_SEARCH -> settings.webSearchEnabled
        ToolType.WEB_SCRAPE -> settings.webScraperEnabled
        ToolType.CODE_SANDBOX -> settings.codeRunnerEnabled
    }

    companion object {
        fun extractFirstUrl(text: String): String? {
            return Regex("https?://[^\\s\\])>\"']+").find(text)?.value
        }

        fun extractCodeBlock(markdown: String): Pair<String, String> {
            val match = Regex("```([a-zA-Z0-9_-]*)\\s*\\n([\\s\\S]*?)```").find(markdown)
            return if (match != null) {
                val lang = match.groupValues[1].ifBlank { "javascript" }.lowercase()
                val code = match.groupValues[2].trim()
                code to lang
            } else {
                "" to "javascript"
            }
        }
    }
}
