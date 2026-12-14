package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.ChatSessionEntity
import com.example.ui.components.BottomInputBar
import com.example.ui.components.ChatTimeline
import com.example.ui.components.CodePreviewDialog
import com.example.ui.components.ManualToolLauncherDialog
import com.example.ui.components.ProviderSettingsSheet
import com.example.ui.components.RenameSessionDialog
import com.example.ui.components.SessionHistoryList
import com.example.ui.components.TopStudioHeader
import com.example.ui.theme.CoralError
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.StudioViewModel

@Composable
fun StudioScreen(
    viewModel: StudioViewModel = viewModel()
) {
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val activeSession by viewModel.activeSession.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val agentTasksByMessageId by viewModel.agentTasksByMessageId.collectAsStateWithLifecycle()
    val providerSettings by viewModel.providerSettings.collectAsStateWithLifecycle()
    val enabledAgents by viewModel.enabledAgents.collectAsStateWithLifecycle()
    val llamaStatus by viewModel.llamaStatus.collectAsStateWithLifecycle()
    val ggufModels by viewModel.ggufModels.collectAsStateWithLifecycle()
    val hfSearchResults by viewModel.hfSearchResults.collectAsStateWithLifecycle()
    val isSearchingHf by viewModel.isSearchingHf.collectAsStateWithLifecycle()
    val hfSearchError by viewModel.hfSearchError.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()
    val activeCodePreview by viewModel.activeCodePreview.collectAsStateWithLifecycle()
    val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()

    var inputText by remember { mutableStateOf("") }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showManualTools by remember { mutableStateOf(false) }
    var isHistoryExpanded by remember { mutableStateOf(false) }
    var wideRenameTarget by remember { mutableStateOf<ChatSessionEntity?>(null) }

    BackHandler(enabled = showSettingsSheet || isHistoryExpanded || showManualTools) {
        when {
            showSettingsSheet -> showSettingsSheet = false
            showManualTools -> showManualTools = false
            isHistoryExpanded -> isHistoryExpanded = false
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBackground)
    ) {
        val isWideLayout = maxWidth >= 780.dp

        Scaffold(
            containerColor = StudioBackground,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopStudioHeader(
                    providerSettings = providerSettings,
                    activeSession = activeSession,
                    sessions = sessions,
                    isHistoryExpanded = isHistoryExpanded,
                    isGenerating = isGenerating,
                    isWideLayout = isWideLayout,
                    onOpenSettings = { showSettingsSheet = true },
                    onToggleHistory = { isHistoryExpanded = !isHistoryExpanded },
                    onCreateNewSession = { viewModel.createNewSession() },
                    onSelectSession = {
                        viewModel.selectSession(it)
                        isHistoryExpanded = false
                    },
                    onTogglePauseSession = { viewModel.togglePauseSession(it) },
                    onTogglePinSession = { viewModel.togglePinSession(it) },
                    onRenameSession = { id, title -> viewModel.renameSession(id, title) },
                    onDeleteSession = { viewModel.deleteSession(it) },
                    onClearActiveSession = { viewModel.clearActiveSession() },
                    modifier = Modifier.statusBarsPadding()
                )
            },
            bottomBar = {
                BottomInputBar(
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    providerSettings = providerSettings,
                    isGenerating = isGenerating,
                    onSend = {
                        val toSend = inputText
                        inputText = ""
                        viewModel.sendMessage(toSend)
                    },
                    onStop = { viewModel.stopGeneration() },
                    onOpenManualTools = { showManualTools = true },
                    onToggleMultiAgent = { viewModel.toggleTool(multiAgent = it) },
                    onToggleWebSearch = { viewModel.toggleTool(webSearch = it) },
                    onToggleWebScraper = { viewModel.toggleTool(webScraper = it) },
                    onToggleCodeRunner = { viewModel.toggleTool(codeRunner = it) }
                )
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // On wide/tablet screens, show Session History docked directly below top-left controls
                if (isWideLayout) {
                    Column(
                        modifier = Modifier
                            .width(290.dp)
                            .fillMaxHeight()
                            .background(StudioSurface)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Chat-Historie",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        SessionHistoryList(
                            sessions = sessions,
                            activeSessionId = activeSession?.id,
                            onSelectSession = { viewModel.selectSession(it) },
                            onTogglePin = { viewModel.togglePinSession(it) },
                            onRequestRename = { wideRenameTarget = it },
                            onDeleteSession = { viewModel.deleteSession(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                // Main Chat Box Layer
                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    bannerError?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = CoralError.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, CoralError.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { viewModel.dismissBannerError() }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Hinweis schließen",
                                        tint = CoralError
                                    )
                                }
                            }
                        }
                    }

                    ChatTimeline(
                        messages = messages,
                        agentTasksByMessageId = agentTasksByMessageId,
                        isGenerating = isGenerating,
                        streamingText = streamingText,
                        onQuickPrompt = { prompt -> viewModel.sendMessage(prompt) },
                        onRetryAgentTask = { task -> viewModel.retryAgentTask(task) },
                        onRunCode = { code, lang -> viewModel.runCodeSnippet(code, lang) },
                        onOpenCodePreview = { result -> viewModel.openCodePreview(result) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    if (showSettingsSheet) {
        ProviderSettingsSheet(
            settings = providerSettings,
            enabledAgents = enabledAgents,
            llamaStatus = llamaStatus,
            ggufModels = ggufModels,
            curatedModels = viewModel.huggingFaceManager.curatedStarterModels,
            hfSearchResults = hfSearchResults,
            isSearchingHf = isSearchingHf,
            hfSearchError = hfSearchError,
            onDismiss = { showSettingsSheet = false },
            onSelectProvider = { viewModel.selectProvider(it) },
            onSaveCustomProvider = { url, key, model ->
                viewModel.saveCustomProviderConfig(url, key, model)
            },
            onSaveHfToken = { viewModel.saveHuggingFaceToken(it) },
            onSearchHf = { viewModel.searchHuggingFaceGguf(it) },
            onLoadRepoFiles = { viewModel.loadRepoGgufFiles(it) },
            onDownloadGguf = { viewModel.downloadGguf(it) },
            onCancelDownload = { viewModel.cancelGgufDownload(it) },
            onDeleteModel = { viewModel.deleteGgufModel(it) },
            onActivateModel = { viewModel.activateGgufModel(it) },
            onUpdateAgents = { viewModel.updateEnabledAgents(it) }
        )
    }

    if (showManualTools) {
        ManualToolLauncherDialog(
            onDismiss = { showManualTools = false },
            onRunSearch = { viewModel.runDirectWebSearch(it) },
            onRunScrape = { viewModel.runDirectWebScrape(it) },
            onRunCode = { code, lang, pkgs -> viewModel.runCodeSnippet(code, lang, pkgs) }
        )
    }

    activeCodePreview?.let { codeRes ->
        CodePreviewDialog(
            result = codeRes,
            onDismiss = { viewModel.dismissCodePreview() },
            onReRun = { code, lang, pkgs -> viewModel.runCodeSnippet(code, lang, pkgs) }
        )
    }

    wideRenameTarget?.let { target ->
        RenameSessionDialog(
            initialTitle = target.title,
            onDismiss = { wideRenameTarget = null },
            onConfirm = { newTitle ->
                viewModel.renameSession(target.id, newTitle)
                wideRenameTarget = null
            }
        )
    }
}
