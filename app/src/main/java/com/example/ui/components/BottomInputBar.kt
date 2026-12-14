package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.ProviderSettings
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.StudioBorderBright
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceCard
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun BottomInputBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    providerSettings: ProviderSettings,
    isGenerating: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onOpenManualTools: () -> Unit,
    onToggleMultiAgent: (Boolean) -> Unit,
    onToggleWebSearch: (Boolean) -> Unit,
    onToggleWebScraper: (Boolean) -> Unit,
    onToggleCodeRunner: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StudioSurface,
        border = BorderStroke(1.dp, StudioBorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Tool & Multi-Agent Quick Controls Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = providerSettings.multiAgentEnabled,
                    onClick = { onToggleMultiAgent(!providerSettings.multiAgentEnabled) },
                    label = { Text("Multi-Agent") },
                    leadingIcon = {
                        Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = IndigoContainer,
                        selectedLabelColor = IndigoSecondary,
                        selectedLeadingIconColor = IndigoSecondary
                    ),
                    modifier = Modifier.testTag("toggle_multi_agent_chip")
                )

                FilterChip(
                    selected = providerSettings.webSearchEnabled,
                    onClick = { onToggleWebSearch(!providerSettings.webSearchEnabled) },
                    label = { Text("Web-Suche") },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanContainer,
                        selectedLabelColor = CyanPrimary,
                        selectedLeadingIconColor = CyanPrimary
                    ),
                    modifier = Modifier.testTag("toggle_web_search_chip")
                )

                FilterChip(
                    selected = providerSettings.webScraperEnabled,
                    onClick = { onToggleWebScraper(!providerSettings.webScraperEnabled) },
                    label = { Text("Scraper") },
                    leadingIcon = {
                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanContainer,
                        selectedLabelColor = CyanPrimary,
                        selectedLeadingIconColor = CyanPrimary
                    ),
                    modifier = Modifier.testTag("toggle_scraper_chip")
                )

                FilterChip(
                    selected = providerSettings.codeRunnerEnabled,
                    onClick = { onToggleCodeRunner(!providerSettings.codeRunnerEnabled) },
                    label = { Text("Code-Runner") },
                    leadingIcon = {
                        Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldAccent.copy(alpha = 0.16f),
                        selectedLabelColor = EmeraldAccent,
                        selectedLeadingIconColor = EmeraldAccent
                    ),
                    modifier = Modifier.testTag("toggle_code_runner_chip")
                )
            }

            // Input Box + Direct Tool Button + Send / Stop Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onOpenManualTools,
                    shape = CircleShape,
                    color = StudioSurfaceCard,
                    border = BorderStroke(1.dp, StudioBorderBright),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("manual_tools_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Build,
                        contentDescription = "Direkte Tools öffnen",
                        tint = CyanPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    placeholder = {
                        Text(
                            text = if (providerSettings.multiAgentEnabled) {
                                "Aufgabe an Agenten-Team stellen..."
                            } else {
                                "Nachricht eingeben..."
                            },
                            color = TextMuted
                        )
                    },
                    maxLines = 5,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = StudioSurfaceElevated,
                        unfocusedContainerColor = StudioSurfaceElevated,
                        focusedBorderColor = CyanPrimary,
                        unfocusedBorderColor = StudioBorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field")
                )

                val canSend = inputText.isNotBlank()
                Surface(
                    onClick = {
                        if (isGenerating) onStop() else if (canSend) onSend()
                    },
                    shape = CircleShape,
                    color = when {
                        isGenerating -> CoralError
                        canSend -> CyanPrimary
                        else -> StudioSurfaceCard
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("send_stop_button")
                ) {
                    Icon(
                        imageVector = if (isGenerating) Icons.Default.Stop else Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (isGenerating) "Generierung stoppen" else "Senden",
                        tint = when {
                            isGenerating -> Color.White
                            canSend -> CyanOnPrimary
                            else -> TextSecondary
                        },
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}
