package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatSessionEntity
import com.example.domain.model.ProviderSettings
import com.example.domain.model.ProviderType
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceCard
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TopStudioHeader(
    providerSettings: ProviderSettings,
    activeSession: ChatSessionEntity?,
    sessions: List<ChatSessionEntity>,
    isHistoryExpanded: Boolean,
    isGenerating: Boolean,
    isWideLayout: Boolean,
    onOpenSettings: () -> Unit,
    onToggleHistory: () -> Unit,
    onCreateNewSession: () -> Unit,
    onSelectSession: (String) -> Unit,
    onTogglePauseSession: (ChatSessionEntity) -> Unit,
    onTogglePinSession: (ChatSessionEntity) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onClearActiveSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    var renameTarget by remember { mutableStateOf<ChatSessionEntity?>(null) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Row: Top-Left Settings Button + Brand + Active Provider Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(12.dp),
                        color = StudioSurfaceCard,
                        border = BorderStroke(1.dp, StudioBorderBright),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Provider Einstellungen öffnen",
                                tint = CyanPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Einstellungen",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                        }
                    }

                    Column {
                        Text(
                            text = "NEXUS AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (providerSettings.multiAgentEnabled) "Multi-Agent Studio" else "Einzel-Agent Modus",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }

                // Active Provider Chip (tapping also opens Provider Settings)
                val badgeColor = when (providerSettings.selectedProvider) {
                    ProviderType.FIREBASE_GEMINI -> CyanPrimary
                    ProviderType.CUSTOM_OPENAI -> IndigoSecondary
                    ProviderType.ON_DEVICE_LLAMACPP -> EmeraldAccent
                }
                val providerLabel = when (providerSettings.selectedProvider) {
                    ProviderType.FIREBASE_GEMINI -> "Gemini"
                    ProviderType.CUSTOM_OPENAI -> providerSettings.customModelId.ifBlank { "Custom" }
                    ProviderType.ON_DEVICE_LLAMACPP -> providerSettings.activeGgufName.ifBlank { "GGUF Lokal" }
                }

                Surface(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(20.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f)),
                    modifier = Modifier.testTag("provider_badge_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(badgeColor)
                        )
                        Text(
                            text = providerLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Directly BELOW Settings Button: Session-Kontrolle & Chat-Historie Bar
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioBorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("session_control_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (!isWideLayout) {
                            Surface(
                                onClick = onToggleHistory,
                                shape = RoundedCornerShape(10.dp),
                                color = if (isHistoryExpanded) CyanPrimary.copy(alpha = 0.16f) else StudioSurfaceCard,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("toggle_history_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.History,
                                        contentDescription = "Chat-Historie umschalten",
                                        tint = if (isHistoryExpanded) CyanPrimary else TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Historie (${sessions.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isHistoryExpanded) CyanPrimary else TextPrimary
                                    )
                                    Icon(
                                        imageVector = if (isHistoryExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                        ) {
                            Text(
                                text = activeSession?.title ?: "Neue Studio-Session",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    isGenerating -> "Agenten aktiv..."
                                    activeSession?.isPaused == true -> "Session pausiert"
                                    else -> "Session aktiv • Lokal gespeichert"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    isGenerating -> CyanPrimary
                                    activeSession?.isPaused == true -> AmberAccent
                                    else -> TextMuted
                                },
                                maxLines = 1
                            )
                        }
                    }

                    // Session Control Actions
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (activeSession != null) {
                            IconButton(
                                onClick = { onTogglePauseSession(activeSession) },
                                modifier = Modifier.testTag("pause_session_button")
                            ) {
                                Icon(
                                    imageVector = if (activeSession.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                    contentDescription = if (activeSession.isPaused) "Session fortsetzen" else "Session pausieren",
                                    tint = if (activeSession.isPaused) EmeraldAccent else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = onClearActiveSession,
                                modifier = Modifier.testTag("clear_session_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Session-Verlauf leeren",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = onCreateNewSession,
                            shape = RoundedCornerShape(10.dp),
                            color = CyanPrimary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("new_session_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Neue Session erstellen",
                                    tint = CyanPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Neu",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CyanPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Chat-Historie directly below Session Control on compact devices
            AnimatedVisibility(
                visible = isHistoryExpanded && !isWideLayout,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                SessionHistoryList(
                    sessions = sessions,
                    activeSessionId = activeSession?.id,
                    onSelectSession = onSelectSession,
                    onTogglePin = onTogglePinSession,
                    onRequestRename = { renameTarget = it },
                    onDeleteSession = onDeleteSession,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                )
            }
        }
    }

    renameTarget?.let { target ->
        RenameSessionDialog(
            initialTitle = target.title,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle ->
                onRenameSession(target.id, newTitle)
                renameTarget = null
            }
        )
    }
}

@Composable
fun SessionHistoryList(
    sessions: List<ChatSessionEntity>,
    activeSessionId: String?,
    onSelectSession: (String) -> Unit,
    onTogglePin: (ChatSessionEntity) -> Unit,
    onRequestRename: (ChatSessionEntity) -> Unit,
    onDeleteSession: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFormatter = remember { SimpleDateFormat("dd.MM • HH:mm", Locale.GERMANY) }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioBorderSubtle)
    ) {
        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Noch keine lokalen Sessions vorhanden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(sessions, key = { it.id }) { session ->
                    val isActive = session.id == activeSessionId
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isActive) CyanPrimary.copy(alpha = 0.12f) else StudioSurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (isActive) CyanPrimary.copy(alpha = 0.55f) else StudioBorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectSession(session.id) }
                            .testTag("history_session_${session.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (session.isPinned) {
                                        Icon(
                                            imageVector = Icons.Filled.PushPin,
                                            contentDescription = "Angepinnt",
                                            tint = AmberAccent,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    Text(
                                        text = session.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isActive) CyanPrimary else TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${timeFormatter.format(Date(session.updatedAt))} • ${session.providerType.substringBefore('_')}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onTogglePin(session) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (session.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                        contentDescription = "Session anpinnen",
                                        tint = if (session.isPinned) AmberAccent else TextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onRequestRename(session) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Session umbenennen",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteSession(session.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Session löschen",
                                        tint = TextMuted,
                                        modifier = Modifier.size(16.dp)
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
fun RenameSessionDialog(
    initialTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurfaceCard,
        title = {
            Text(
                text = "Session umbenennen",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("Titel") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }) {
                Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        }
    )
}
