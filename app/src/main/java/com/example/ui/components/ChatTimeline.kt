package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.local.AgentTaskEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NexusRepository
import com.example.domain.model.AgentRole
import com.example.domain.model.CodeRunResult
import com.example.domain.model.MessageRole
import com.example.domain.model.TaskStatus
import com.example.domain.model.ToolExecutionPayload
import com.example.domain.model.ToolType
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceCard
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ChatTimeline(
    messages: List<ChatMessageEntity>,
    agentTasksByMessageId: Map<String, List<AgentTaskEntity>>,
    isGenerating: Boolean,
    streamingText: String,
    onQuickPrompt: (String) -> Unit,
    onRetryAgentTask: (AgentTaskEntity) -> Unit,
    onRunCode: (String, String) -> Unit,
    onOpenCodePreview: (CodeRunResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, streamingText.length) {
        val total = messages.size + if (streamingText.isNotBlank() || isGenerating) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    if (messages.isEmpty() && !isGenerating) {
        StudioEmptyState(
            onQuickPrompt = onQuickPrompt,
            modifier = modifier
        )
    } else {
        LazyColumn(
            state = listState,
            modifier = modifier
                .fillMaxSize()
                .testTag("chat_timeline"),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val role = runCatching { MessageRole.valueOf(msg.role) }
                    .getOrDefault(MessageRole.ASSISTANT)
                when (role) {
                    MessageRole.USER -> UserMessageBubble(msg)
                    MessageRole.ORCHESTRATION -> {
                        val tasks = agentTasksByMessageId[msg.id].orEmpty()
                        SharedAgentOrchestrationCard(
                            summary = msg.content,
                            providerLabel = msg.providerLabel ?: "Studio",
                            tasks = tasks,
                            onRetryTask = onRetryAgentTask
                        )
                    }
                    MessageRole.TOOL -> {
                        val payload = remember(msg.metadataJson) {
                            NexusRepository.decodeToolPayload(msg.metadataJson)
                        }
                        if (payload != null) {
                            ToolExecutionCard(
                                payload = payload,
                                agentLabel = msg.providerLabel ?: "Tool",
                                onOpenCodePreview = onOpenCodePreview
                            )
                        }
                    }
                    MessageRole.ERROR -> ErrorMessageCard(msg.content)
                    MessageRole.ASSISTANT -> AssistantMessageBubble(
                        content = msg.content,
                        providerLabel = msg.providerLabel,
                        isStreaming = false,
                        onRunCode = onRunCode
                    )
                }
            }

            if (isGenerating) {
                item(key = "streaming_indicator") {
                    AssistantMessageBubble(
                        content = streamingText.ifBlank { "Agenten denken & koordinieren..." },
                        providerLabel = "Live-Stream",
                        isStreaming = true,
                        onRunCode = onRunCode
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioEmptyState(
    onQuickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 540.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.linearGradient(listOf(CyanPrimary.copy(alpha = 0.25f), IndigoSecondary.copy(alpha = 0.25f)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Groups,
                    contentDescription = null,
                    tint = CyanPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }

            Text(
                text = "Nexus Multi-Agent Studio",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
            Text(
                text = "Teile Aufgaben auf parallele KI-Agenten auf, recherchiere live im Web, scrape Seiteninhalte oder führe Code direkt in der Sandbox aus.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(Modifier.height(4.dp))

            val starters = listOf(
                Triple(
                    "Multi-Agent Web & Code",
                    "Recherchiere aktuelle Trends zu lokalen GGUF-Modellen und schreibe ein JS-Benchmark-Skript dazu.",
                    Icons.Default.Search
                ),
                Triple(
                    "Web-Scraping Analyse",
                    "Scrape https://de.wikipedia.org/wiki/Quantisierung_(KI) und fasse die Kernaussagen zusammen.",
                    Icons.Default.Language
                ),
                Triple(
                    "Python + Externe Pakete",
                    "Schreibe ein Python-Skript mit numpy oder sympy zur Matrix-Berechnung und führe es in der Sandbox aus.",
                    Icons.Default.Code
                )
            )

            starters.forEach { (title, prompt, icon) ->
                Surface(
                    onClick = { onQuickPrompt(prompt) },
                    shape = RoundedCornerShape(14.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, StudioBorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserMessageBubble(msg: ChatMessageEntity) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            color = CyanContainer,
            border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.4f)),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Text(
                text = msg.content,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun SharedAgentOrchestrationCard(
    summary: String,
    providerLabel: String,
    tasks: List<AgentTaskEntity>,
    onRetryTask: (AgentTaskEntity) -> Unit
) {
    var expanded by remember { mutableStateOf(true) }
    val completedCount = tasks.count { it.status == TaskStatus.COMPLETED.name }
    val progress = if (tasks.isNotEmpty()) completedCount.toFloat() / tasks.size.toFloat() else 0.1f

    val pulseTransition = rememberInfiniteTransition(label = "agent_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, IndigoSecondary.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("shared_agent_task_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Groups,
                        contentDescription = null,
                        tint = IndigoSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Geteilte Agenten-Aufgaben ($completedCount/${tasks.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = providerLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = IndigoSecondary
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Aufgaben ein-/ausklappen",
                        tint = TextSecondary
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = if (completedCount == tasks.size && tasks.isNotEmpty()) EmeraldAccent else IndigoSecondary,
                trackColor = StudioSurfaceCard
            )

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tasks.forEach { task ->
                        val status = runCatching { TaskStatus.valueOf(task.status) }
                            .getOrDefault(TaskStatus.QUEUED)
                        val role = runCatching { AgentRole.valueOf(task.agentRole) }
                            .getOrDefault(AgentRole.RESEARCHER)
                        val tool = runCatching { ToolType.valueOf(task.assignedTool) }
                            .getOrDefault(ToolType.NONE)

                        val statusColor = when (status) {
                            TaskStatus.RUNNING -> CyanPrimary
                            TaskStatus.COMPLETED -> EmeraldAccent
                            TaskStatus.FAILED -> CoralError
                            TaskStatus.PAUSED -> AmberAccent
                            TaskStatus.CANCELLED -> TextMuted
                            TaskStatus.QUEUED -> IndigoSecondary
                        }

                        var showOutput by remember(task.id) { mutableStateOf(false) }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StudioSurfaceCard,
                            border = BorderStroke(1.dp, StudioBorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (task.outputPreview.isNotBlank()) showOutput = !showOutput }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .alpha(if (status == TaskStatus.RUNNING) pulseAlpha else 1f)
                                                .clip(CircleShape)
                                                .background(statusColor)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = IndigoContainer
                                        ) {
                                            Text(
                                                text = role.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = IndigoSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = task.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (tool != ToolType.NONE) {
                                            Text(
                                                text = tool.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CyanPrimary
                                            )
                                        }
                                        Text(
                                            text = status.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor
                                        )
                                        if (status == TaskStatus.FAILED || status == TaskStatus.CANCELLED) {
                                            IconButton(
                                                onClick = { onRetryTask(task) },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Refresh,
                                                    contentDescription = "Aufgabe wiederholen",
                                                    tint = AmberAccent,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                if (task.toolResultSummary.isNotBlank()) {
                                    Text(
                                        text = task.toolResultSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldAccent
                                    )
                                }

                                if (showOutput && task.outputPreview.isNotBlank()) {
                                    Text(
                                        text = task.outputPreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolExecutionCard(
    payload: ToolExecutionPayload,
    agentLabel: String,
    onOpenCodePreview: (CodeRunResult) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    var expanded by remember { mutableStateOf(payload.toolType == ToolType.CODE_SANDBOX) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = StudioSurface,
        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    val icon = when (payload.toolType) {
                        ToolType.WEB_SEARCH -> Icons.Default.Search
                        ToolType.WEB_SCRAPE -> Icons.Default.Language
                        ToolType.CODE_SANDBOX -> Icons.Default.Code
                        ToolType.NONE -> Icons.Default.AutoAwesome
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = payload.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$agentLabel • ${payload.summary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldAccent
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    payload.searchHits.forEach { hit ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioSurfaceElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { runCatching { uriHandler.openUri(hit.url) } }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = hit.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CyanPrimary
                                )
                                Text(
                                    text = hit.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (hit.snippet.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = hit.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    payload.scrapeResult?.let { scraped ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioSurfaceElevated
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = scraped.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanPrimary
                                )
                                if (scraped.headings.isNotEmpty()) {
                                    Text(
                                        text = "Struktur: ${scraped.headings.take(4).joinToString(" • ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }
                                Text(
                                    text = scraped.extractedText.take(650),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    payload.codeResult?.let { codeRes ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioBackground,
                            border = BorderStroke(1.dp, StudioBorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (codeRes.installedPackages.isNotEmpty()) {
                                    Text(
                                        text = "Pakete: ${codeRes.installedPackages.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = IndigoSecondary
                                    )
                                }
                                if (codeRes.stdout.isNotBlank()) {
                                    Text(
                                        text = codeRes.stdout.take(400),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = EmeraldAccent
                                    )
                                }
                                if (codeRes.returnValue.isNotBlank()) {
                                    Text(
                                        text = "=> ${codeRes.returnValue}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanPrimary
                                    )
                                }
                                if (!codeRes.error.isNullOrBlank()) {
                                    Text(
                                        text = "Fehler: ${codeRes.error}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = CoralError
                                    )
                                }
                                TextButton(onClick = { onOpenCodePreview(codeRes) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (codeRes.isHtmlPreviewable) "Live-Vorschau & Code öffnen" else "Sandbox-Details öffnen")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorMessageCard(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CoralError.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, CoralError.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = "Fehler",
                tint = CoralError
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

private sealed interface MarkdownSegment {
    data class Prose(val text: String) : MarkdownSegment
    data class Code(val language: String, val code: String) : MarkdownSegment
}

private fun parseMarkdownSegments(input: String): List<MarkdownSegment> {
    val segments = mutableListOf<MarkdownSegment>()
    val regex = Regex("```([a-zA-Z0-9_-]*)\\s*\\n([\\s\\S]*?)```")
    var lastIndex = 0
    for (match in regex.findAll(input)) {
        if (match.range.first > lastIndex) {
            val prose = input.substring(lastIndex, match.range.first).trim()
            if (prose.isNotBlank()) segments.add(MarkdownSegment.Prose(prose))
        }
        val lang = match.groupValues[1].ifBlank { "javascript" }
        val code = match.groupValues[2].trimEnd()
        segments.add(MarkdownSegment.Code(lang, code))
        lastIndex = match.range.last + 1
    }
    if (lastIndex < input.length) {
        val tail = input.substring(lastIndex)
        val openFence = Regex("```([a-zA-Z0-9_-]*)\\s*\\n([\\s\\S]*)$").find(tail)
        if (openFence != null) {
            val before = tail.substring(0, openFence.range.first).trim()
            if (before.isNotBlank()) segments.add(MarkdownSegment.Prose(before))
            val lang = openFence.groupValues[1].ifBlank { "text" }
            val code = openFence.groupValues[2].trimEnd()
            segments.add(MarkdownSegment.Code(lang, code))
        } else {
            val trimmedTail = tail.trim()
            if (trimmedTail.isNotBlank()) segments.add(MarkdownSegment.Prose(trimmedTail))
        }
    }
    if (segments.isEmpty() && input.isNotBlank()) {
        segments.add(MarkdownSegment.Prose(input))
    }
    return segments
}

@Composable
private fun AssistantMessageBubble(
    content: String,
    providerLabel: String?,
    isStreaming: Boolean,
    onRunCode: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val segments = remember(content) { parseMarkdownSegments(content) }

    Surface(
        shape = RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(
            1.dp,
            if (isStreaming) CyanPrimary.copy(alpha = 0.55f) else StudioBorderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = CyanPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = providerLabel ?: "Nexus AI",
                        style = MaterialTheme.typography.labelMedium,
                        color = CyanPrimary
                    )
                }
                IconButton(
                    onClick = { clipboard.setText(AnnotatedString(content)) },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Antwort kopieren",
                        tint = TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            segments.forEach { seg ->
                when (seg) {
                    is MarkdownSegment.Prose -> {
                        FormattedMarkdownBlock(markdown = seg.text)
                    }
                    is MarkdownSegment.Code -> {
                        ExecutableCodeBlockCard(
                            language = seg.language,
                            code = seg.code,
                            onCopy = { clipboard.setText(AnnotatedString(seg.code)) },
                            onRun = { onRunCode(seg.code, seg.language) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExecutableCodeBlockCard(
    language: String,
    code: String,
    onCopy: () -> Unit,
    onRun: () -> Unit
) {
    val runnable = language.lowercase() in setOf(
        "python", "py", "python3", "js", "javascript", "html", "htm", "svg", ""
    )
    val runLabel = if (language.lowercase() in setOf("python", "py", "python3")) {
        "Kompilieren & Run"
    } else {
        "Ausführen"
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = StudioBackground,
        border = BorderStroke(1.dp, StudioBorderBright)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioSurfaceCard)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = language.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Code kopieren",
                            tint = TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (runnable) {
                        OutlinedButton(
                            onClick = onRun,
                            border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = EmeraldAccent),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Code ausführen",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = runLabel,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
            Text(
                text = code,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                color = TextPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data object Divider : MdBlock
    data class Blockquote(val lines: List<String>) : MdBlock
    data class BulletItem(val indentLevel: Int, val text: String) : MdBlock
    data class NumberedItem(val number: String, val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data class Paragraph(val text: String) : MdBlock
}

private data class MdLink(val label: String, val url: String)

private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.+)$")
private val DIVIDER_REGEX = Regex("^([-*_])\\1{2,}\\s*$")
private val BULLET_REGEX = Regex("^(\\s*)[-*+]\\s+(.+)$")
private val NUMBERED_REGEX = Regex("^\\s*(\\d+)[.)]\\s+(.+)$")
private val TABLE_SEP_REGEX = Regex("^\\s*\\|?(?:\\s*:?-{3,}:?\\s*\\|)+\\s*:?-{3,}:?\\s*\\|?\\s*$")
private val INLINE_LINK_REGEX = Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")

private fun parseTableRow(line: String): List<String> {
    var trimmed = line.trim()
    if (trimmed.startsWith("|")) trimmed = trimmed.drop(1)
    if (trimmed.endsWith("|")) trimmed = trimmed.dropLast(1)
    return trimmed.split("|").map { it.trim() }
}

private fun parseMarkdownBlocks(markdown: String): List<MdBlock> {
    val lines = markdown.replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    val paragraphBuffer = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphBuffer.isNotEmpty()) {
            blocks.add(MdBlock.Paragraph(paragraphBuffer.joinToString("\n")))
            paragraphBuffer.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            flushParagraph()
            i++
            continue
        }

        if (DIVIDER_REGEX.matches(trimmed)) {
            flushParagraph()
            blocks.add(MdBlock.Divider)
            i++
            continue
        }

        HEADING_REGEX.matchEntire(trimmed)?.let { m ->
            flushParagraph()
            blocks.add(MdBlock.Heading(level = m.groupValues[1].length, text = m.groupValues[2].trim()))
            i++
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quoteLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                quoteLines.add(lines[i].trim().removePrefix(">").trimStart())
                i++
            }
            blocks.add(MdBlock.Blockquote(quoteLines))
            continue
        }

        if (trimmed.contains("|") && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1].trim())) {
            flushParagraph()
            val headers = parseTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size) {
                val rowTrimmed = lines[i].trim()
                if (rowTrimmed.isEmpty() || !rowTrimmed.contains("|")) break
                rows.add(parseTableRow(rowTrimmed))
                i++
            }
            blocks.add(MdBlock.Table(headers, rows))
            continue
        }

        BULLET_REGEX.matchEntire(line)?.let { m ->
            flushParagraph()
            val indent = (m.groupValues[1].length / 2).coerceAtMost(3)
            blocks.add(MdBlock.BulletItem(indentLevel = indent, text = m.groupValues[2].trim()))
            i++
            continue
        }

        NUMBERED_REGEX.matchEntire(line)?.let { m ->
            flushParagraph()
            blocks.add(MdBlock.NumberedItem(number = m.groupValues[1], text = m.groupValues[2].trim()))
            i++
            continue
        }

        paragraphBuffer.add(line.trimEnd())
        i++
    }
    flushParagraph()
    return blocks
}

private fun extractMarkdownLinks(text: String): List<MdLink> {
    return INLINE_LINK_REGEX.findAll(text).map {
        MdLink(label = it.groupValues[1], url = it.groupValues[2])
    }.distinctBy { it.url }.toList()
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    val tokenRegex = Regex(
        "`([^`]+)`" +
            "|\\*\\*\\*(.+?)\\*\\*\\*" +
            "|\\*\\*(.+?)\\*\\*" +
            "|__(.+?)__" +
            "|~~(.+?)~~" +
            "|\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)" +
            "|\\*([^\\s*][^*]*?)\\*" +
            "|(?<![\\p{Alnum}_])_([^\\s_][^_]*?)_(?![\\p{Alnum}_])"
    )
    return buildAnnotatedString {
        var cursor = 0
        for (match in tokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val codeSpan = match.groups[1]?.value
            val boldItalic = match.groups[2]?.value
            val boldStar = match.groups[3]?.value
            val boldUnder = match.groups[4]?.value
            val strike = match.groups[5]?.value
            val linkLabel = match.groups[6]?.value
            val italicStar = match.groups[8]?.value
            val italicUnder = match.groups[9]?.value

            when {
                codeSpan != null -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            color = CyanPrimary,
                            background = StudioSurfaceCard
                        )
                    ) {
                        append(" $codeSpan ")
                    }
                }
                boldItalic != null -> {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            color = TextPrimary
                        )
                    ) {
                        append(boldItalic)
                    }
                }
                boldStar != null || boldUnder != null -> {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    ) {
                        append(boldStar ?: boldUnder.orEmpty())
                    }
                }
                strike != null -> {
                    withStyle(
                        SpanStyle(
                            textDecoration = TextDecoration.LineThrough,
                            color = TextMuted
                        )
                    ) {
                        append(strike)
                    }
                }
                linkLabel != null -> {
                    withStyle(
                        SpanStyle(
                            color = CyanPrimary,
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.Underline
                        )
                    ) {
                        append(linkLabel)
                    }
                }
                italicStar != null || italicUnder != null -> {
                    withStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic,
                            color = TextPrimary
                        )
                    ) {
                        append(italicStar ?: italicUnder.orEmpty())
                    }
                }
                else -> append(match.value)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}

@Composable
private fun FormattedMarkdownBlock(markdown: String) {
    val uriHandler = LocalUriHandler.current
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val links = remember(markdown) { extractMarkdownLinks(markdown) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        3 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
                    }
                    val color = if (block.level <= 2) CyanPrimary else TextPrimary
                    Text(
                        text = remember(block.text) { parseInlineMarkdown(block.text) },
                        style = style,
                        color = color,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }

                MdBlock.Divider -> {
                    HorizontalDivider(
                        color = StudioBorderSubtle,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                is MdBlock.Blockquote -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = StudioSurfaceCard,
                        border = BorderStroke(1.dp, IndigoSecondary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(IndigoSecondary)
                            )
                            Text(
                                text = remember(block.lines) {
                                    parseInlineMarkdown(block.lines.joinToString("\n"))
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                is MdBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 12).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = if (block.indentLevel == 0) "•" else "◦",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = CyanPrimary
                        )
                        Text(
                            text = remember(block.text) { parseInlineMarkdown(block.text) },
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${block.number}.",
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = IndigoSecondary
                        )
                        Text(
                            text = remember(block.text) { parseInlineMarkdown(block.text) },
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Table -> {
                    val colCount = maxOf(
                        block.headers.size,
                        block.rows.maxOfOrNull { it.size } ?: 0
                    ).coerceAtLeast(1)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioBackground,
                        border = BorderStroke(1.dp, StudioBorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(StudioSurfaceCard, RoundedCornerShape(6.dp))
                                    .padding(vertical = 6.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                for (c in 0 until colCount) {
                                    Text(
                                        text = remember(block.headers, c) {
                                            parseInlineMarkdown(block.headers.getOrElse(c) { "" })
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = CyanPrimary,
                                        modifier = Modifier.widthIn(min = 84.dp, max = 200.dp)
                                    )
                                }
                            }
                            block.rows.forEach { row ->
                                HorizontalDivider(color = StudioBorderSubtle)
                                Row(
                                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    for (c in 0 until colCount) {
                                        Text(
                                            text = remember(row, c) {
                                                parseInlineMarkdown(row.getOrElse(c) { "" })
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimary,
                                            modifier = Modifier.widthIn(min = 84.dp, max = 200.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = remember(block.text) { parseInlineMarkdown(block.text) },
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }
            }
        }

        if (links.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                links.forEach { link ->
                    Surface(
                        onClick = { runCatching { uriHandler.openUri(link.url) } },
                        shape = RoundedCornerShape(8.dp),
                        color = CyanContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                tint = CyanPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = link.label.take(28),
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

