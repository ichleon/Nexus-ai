package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ai.HuggingFaceManager
import com.example.ai.LlamaEngineStatus
import com.example.data.local.GgufModelEntity
import com.example.domain.model.AgentRole
import com.example.domain.model.EnabledAgentsConfig
import com.example.domain.model.GgufFileCandidate
import com.example.domain.model.HuggingFaceRepoItem
import com.example.domain.model.ModelDownloadStatus
import com.example.domain.model.ProviderSettings
import com.example.domain.model.ProviderType
import com.example.ui.theme.AmberAccent
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanOnPrimary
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProviderSettingsSheet(
    settings: ProviderSettings,
    enabledAgents: EnabledAgentsConfig,
    llamaStatus: LlamaEngineStatus,
    ggufModels: List<GgufModelEntity>,
    curatedModels: List<GgufFileCandidate>,
    hfSearchResults: List<HuggingFaceRepoItem>,
    isSearchingHf: Boolean,
    hfSearchError: String?,
    onDismiss: () -> Unit,
    onSelectProvider: (ProviderType) -> Unit,
    onSaveCustomProvider: (String, String, String) -> Unit,
    onSaveHfToken: (String) -> Unit,
    onSearchHf: (String) -> Unit,
    onLoadRepoFiles: (String) -> Unit,
    onDownloadGguf: (GgufFileCandidate) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteModel: (GgufModelEntity) -> Unit,
    onActivateModel: (GgufModelEntity) -> Unit,
    onUpdateAgents: (EnabledAgentsConfig) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var baseUrl by remember(settings.customBaseUrl) { mutableStateOf(settings.customBaseUrl) }
    var apiKey by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }
    var modelId by remember(settings.customModelId) { mutableStateOf(settings.customModelId) }
    var hfToken by remember(settings.huggingFaceToken) { mutableStateOf(settings.huggingFaceToken) }
    var hfQuery by remember { mutableStateOf("Qwen2.5 Instruct GGUF") }

    // Automatically trigger initial HF GGUF listing when On-Device provider is active
    LaunchedEffect(settings.selectedProvider) {
        if (settings.selectedProvider == ProviderType.ON_DEVICE_LLAMACPP && hfSearchResults.isEmpty()) {
            onSearchHf("")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "AI-Provider & Studio-Menü",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Wähle Cloud, eigene API oder lokales llama.cpp (GGUF)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Schließen", tint = TextSecondary)
                }
            }

            // Provider Cards Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProviderOptionCard(
                    title = ProviderType.FIREBASE_GEMINI.displayName,
                    subtitle = "Sofort startklar ohne eigenen API-Key (Gemini 4 Hydrogen + Auto-Fallback)",
                    icon = Icons.Default.AutoAwesome,
                    accent = CyanPrimary,
                    selected = settings.selectedProvider == ProviderType.FIREBASE_GEMINI,
                    testTag = "provider_option_gemini",
                    onClick = { onSelectProvider(ProviderType.FIREBASE_GEMINI) }
                )

                ProviderOptionCard(
                    title = ProviderType.CUSTOM_OPENAI.displayName,
                    subtitle = "Beliebiger OpenAI-kompatibler Endpunkt (OpenAI, Groq, OpenRouter, Ollama)",
                    icon = Icons.Default.Cloud,
                    accent = IndigoSecondary,
                    selected = settings.selectedProvider == ProviderType.CUSTOM_OPENAI,
                    testTag = "provider_option_custom",
                    onClick = { onSelectProvider(ProviderType.CUSTOM_OPENAI) }
                )

                ProviderOptionCard(
                    title = ProviderType.ON_DEVICE_LLAMACPP.displayName,
                    subtitle = "100% Offline-Generierung via llama.cpp & aktiviert den Hugging Face GGUF-Manager",
                    icon = Icons.Default.Memory,
                    accent = EmeraldAccent,
                    selected = settings.selectedProvider == ProviderType.ON_DEVICE_LLAMACPP,
                    testTag = "provider_option_llamacpp",
                    onClick = { onSelectProvider(ProviderType.ON_DEVICE_LLAMACPP) }
                )
            }

            // Custom API Configuration Panel
            if (settings.selectedProvider == ProviderType.CUSTOM_OPENAI) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, IndigoSecondary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Custom API Konfiguration",
                            style = MaterialTheme.typography.titleMedium,
                            color = IndigoSecondary
                        )
                        OutlinedTextField(
                            value = baseUrl,
                            onValueChange = { baseUrl = it },
                            label = { Text("Base URL (z. B. https://api.openai.com/v1)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = modelId,
                            onValueChange = { modelId = it },
                            label = { Text("Modell-ID (z. B. gpt-4o-mini)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API Key (optional für lokales Ollama)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onSaveCustomProvider(baseUrl, apiKey, modelId) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Endpunkt speichern")
                        }
                    }
                }
            }

            // Hugging Face GGUF Download Manager (activated when On-Device llama.cpp is selected!)
            if (settings.selectedProvider == ProviderType.ON_DEVICE_LLAMACPP) {
                HuggingFaceGgufManagerPanel(
                    settings = settings,
                    llamaStatus = llamaStatus,
                    ggufModels = ggufModels,
                    curatedModels = curatedModels,
                    hfSearchResults = hfSearchResults,
                    isSearchingHf = isSearchingHf,
                    hfSearchError = hfSearchError,
                    hfQuery = hfQuery,
                    onHfQueryChange = { hfQuery = it },
                    hfToken = hfToken,
                    onHfTokenChange = { hfToken = it },
                    onSaveHfToken = onSaveHfToken,
                    onSearchHf = onSearchHf,
                    onLoadRepoFiles = onLoadRepoFiles,
                    onDownloadGguf = onDownloadGguf,
                    onCancelDownload = onCancelDownload,
                    onDeleteModel = onDeleteModel,
                    onActivateModel = onActivateModel
                )
            }

            HorizontalDivider(color = StudioBorderSubtle)

            // Multi-Agent Team Configuration
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioSurfaceElevated,
                border = BorderStroke(1.dp, StudioBorderSubtle)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = CyanPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Multi-Agenten Team verwalten",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }

                    AgentToggleRow(
                        role = AgentRole.PLANNER,
                        checked = enabledAgents.plannerEnabled,
                        onCheckedChange = {
                            onUpdateAgents(enabledAgents.copy(plannerEnabled = it))
                        }
                    )
                    AgentToggleRow(
                        role = AgentRole.RESEARCHER,
                        checked = enabledAgents.researcherEnabled,
                        onCheckedChange = {
                            onUpdateAgents(enabledAgents.copy(researcherEnabled = it))
                        }
                    )
                    AgentToggleRow(
                        role = AgentRole.CODER,
                        checked = enabledAgents.coderEnabled,
                        onCheckedChange = {
                            onUpdateAgents(enabledAgents.copy(coderEnabled = it))
                        }
                    )
                    AgentToggleRow(
                        role = AgentRole.CODE_VERIFIER,
                        checked = enabledAgents.codeVerifierEnabled,
                        onCheckedChange = {
                            onUpdateAgents(enabledAgents.copy(codeVerifierEnabled = it))
                        }
                    )
                    AgentToggleRow(
                        role = AgentRole.REVIEWER,
                        checked = enabledAgents.reviewerEnabled,
                        onCheckedChange = {
                            onUpdateAgents(enabledAgents.copy(reviewerEnabled = it))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderOptionCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.12f) else StudioSurfaceElevated,
        border = BorderStroke(1.dp, if (selected) accent else StudioBorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Ausgewählt",
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun HuggingFaceGgufManagerPanel(
    settings: ProviderSettings,
    llamaStatus: LlamaEngineStatus,
    ggufModels: List<GgufModelEntity>,
    curatedModels: List<GgufFileCandidate>,
    hfSearchResults: List<HuggingFaceRepoItem>,
    isSearchingHf: Boolean,
    hfSearchError: String?,
    hfQuery: String,
    onHfQueryChange: (String) -> Unit,
    hfToken: String,
    onHfTokenChange: (String) -> Unit,
    onSaveHfToken: (String) -> Unit,
    onSearchHf: (String) -> Unit,
    onLoadRepoFiles: (String) -> Unit,
    onDownloadGguf: (GgufFileCandidate) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDeleteModel: (GgufModelEntity) -> Unit,
    onActivateModel: (GgufModelEntity) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.45f)),
        modifier = Modifier.testTag("hf_download_manager")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hugging Face GGUF Download-Manager",
                        style = MaterialTheme.typography.titleMedium,
                        color = EmeraldAccent
                    )
                    Text(
                        text = when {
                            llamaStatus.isLoading -> "Lade GGUF-Modell in llama.cpp..."
                            llamaStatus.isReady -> "Aktiv in llama.cpp: ${llamaStatus.loadedModelName}"
                            settings.activeGgufName.isNotBlank() -> "Ausgewählt: ${settings.activeGgufName}"
                            else -> "Lade ein Q4_K_M GGUF-Modell für Offline-Betrieb herunter"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (llamaStatus.isReady) EmeraldAccent else TextSecondary
                    )
                }
                if (llamaStatus.isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = EmeraldAccent
                    )
                }
            }

            // Local & Active Downloads
            if (ggufModels.isNotEmpty()) {
                Text(
                    text = "Lokale GGUF-Modelle & Downloads",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                ggufModels.forEach { model ->
                    val status = runCatching { ModelDownloadStatus.valueOf(model.status) }
                        .getOrDefault(ModelDownloadStatus.AVAILABLE)
                    val isActive = settings.activeGgufPath == model.localPath && model.localPath.isNotBlank()

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StudioSurfaceCard,
                        border = BorderStroke(
                            1.dp,
                            if (isActive) EmeraldAccent else StudioBorderSubtle
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${model.quantization} • ${HuggingFaceManager.formatBytes(model.totalBytes)} • ${model.repoId}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (status == ModelDownloadStatus.READY) {
                                        Button(
                                            onClick = { onActivateModel(model) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isActive) EmeraldAccent else CyanPrimary,
                                                contentColor = CyanOnPrimary
                                            ),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isActive) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = if (isActive) "Aktiv" else "Laden",
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    } else if (status == ModelDownloadStatus.DOWNLOADING) {
                                        TextButton(onClick = { onCancelDownload(model.id) }) {
                                            Text("Abbruch", color = AmberAccent)
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteModel(model) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Modell löschen",
                                            tint = TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            if (status == ModelDownloadStatus.DOWNLOADING) {
                                val progress = if (model.totalBytes > 0L) {
                                    (model.downloadedBytes.toFloat() / model.totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = EmeraldAccent
                                )
                                Text(
                                    text = "${HuggingFaceManager.formatBytes(model.downloadedBytes)} / ${HuggingFaceManager.formatBytes(model.totalBytes)} (${(progress * 100).toInt()}%)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            if (!model.errorMessage.isNullOrBlank()) {
                                Text(
                                    text = model.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CoralError
                                )
                            }
                        }
                    }
                }
            }

            // Curated Mobile-Friendly GGUF Starter Models
            Text(
                text = "Empfohlene Mobile-GGUFs (Q4_K_M)",
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary
            )
            curatedModels.forEach { candidate ->
                val modelId = "${candidate.repoId}/${candidate.filename}"
                val existing = ggufModels.firstOrNull { it.id == modelId }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioSurfaceCard,
                    border = BorderStroke(1.dp, StudioBorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.filename,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${candidate.repoId} • ${HuggingFaceManager.formatBytes(candidate.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (existing == null || existing.status == ModelDownloadStatus.FAILED.name || existing.status == ModelDownloadStatus.AVAILABLE.name) {
                            OutlinedButton(
                                onClick = { onDownloadGguf(candidate) },
                                border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.6f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = "Herunterladen",
                                    tint = EmeraldAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Laden", color = EmeraldAccent)
                            }
                        } else {
                            Text(
                                text = if (existing.status == ModelDownloadStatus.READY.name) "Bereit" else "Lädt...",
                                style = MaterialTheme.typography.labelMedium,
                                color = EmeraldAccent
                            )
                        }
                    }
                }
            }

            // Live Hugging Face GGUF Search
            Text(
                text = "Hugging Face GGUF Suche",
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = hfQuery,
                    onValueChange = onHfQueryChange,
                    label = { Text("Repo oder Modell (z. B. Qwen, Gemma, Llama)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { onSearchHf(hfQuery) },
                    enabled = !isSearchingHf,
                    modifier = Modifier.height(52.dp)
                ) {
                    if (isSearchingHf) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Search, contentDescription = "Suchen")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = hfToken,
                    onValueChange = onHfTokenChange,
                    label = { Text("HF Token (optional für Gated Repos)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { onSaveHfToken(hfToken) }) {
                    Text("Speichern")
                }
            }

            hfSearchError?.let { err ->
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = CoralError)
            }

            hfSearchResults.take(6).forEach { repo ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioSurfaceCard,
                    border = BorderStroke(1.dp, StudioBorderSubtle)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = repo.repoId,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CyanPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${repo.downloads} Downloads • ${repo.likes} Likes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            if (repo.ggufFiles.isEmpty()) {
                                TextButton(
                                    onClick = { onLoadRepoFiles(repo.repoId) },
                                    enabled = !repo.isLoadingFiles
                                ) {
                                    Text(if (repo.isLoadingFiles) "Lade..." else ".gguf Dateien")
                                }
                            }
                        }

                        if (repo.ggufFiles.isNotEmpty()) {
                            repo.ggufFiles.take(5).forEach { file ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${file.filename} (${HuggingFaceManager.formatBytes(file.sizeBytes)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { onDownloadGguf(file) }) {
                                        Text("Download", color = EmeraldAccent)
                                    }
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
private fun AgentToggleRow(
    role: AgentRole,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = checked,
                    onClick = { onCheckedChange(!checked) },
                    label = { Text(role.badge, style = MaterialTheme.typography.labelSmall) }
                )
                Text(
                    text = role.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
            Text(
                text = role.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
