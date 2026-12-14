package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.model.CodeRunResult
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.IndigoContainer
import com.example.ui.theme.IndigoSecondary
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioBackground
import com.example.ui.theme.StudioBorderSubtle
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceCard
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CodePreviewDialog(
    result: CodeRunResult,
    onDismiss: () -> Unit,
    onReRun: (String, String, List<String>) -> Unit
) {
    var selectedTab by remember(result) {
        mutableIntStateOf(if (result.isHtmlPreviewable) 1 else 0)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Code-Sandbox (${result.language.uppercase()})",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Laufzeit: ${result.durationMs} ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldAccent
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                onReRun(result.sourceCode, result.language, result.installedPackages)
                            }
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Erneut")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Schließen", tint = TextSecondary)
                        }
                    }
                }

                if (result.installedPackages.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        result.installedPackages.forEach { pkg ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = IndigoContainer
                            ) {
                                Text(
                                    text = "pip: $pkg",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = IndigoSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                if (result.isHtmlPreviewable) {
                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = StudioSurfaceElevated
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Konsole & Code") }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Live-Vorschau") }
                        )
                    }
                }

                if (selectedTab == 1 && result.isHtmlPreviewable) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(360.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioBorderSubtle)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = WebViewClient()
                                    loadDataWithBaseURL(null, result.sourceCode, "text/html", "UTF-8", null)
                                }
                            },
                            update = { webView ->
                                webView.loadDataWithBaseURL(null, result.sourceCode, "text/html", "UTF-8", null)
                            }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!result.error.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = CoralError.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "Fehler: ${result.error}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = CoralError,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }

                        if (result.stdout.isNotBlank()) {
                            Text(
                                text = "Stdout Ausgabe:",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanPrimary
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = StudioBackground,
                                border = BorderStroke(1.dp, StudioBorderSubtle)
                            ) {
                                Text(
                                    text = result.stdout,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = EmeraldAccent,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }

                        if (result.returnValue.isNotBlank()) {
                            Text(
                                text = "Rückgabewert: ${result.returnValue}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                color = TextPrimary
                            )
                        }

                        Text(
                            text = "Quellcode:",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioSurfaceCard,
                            border = BorderStroke(1.dp, StudioBorderSubtle)
                        ) {
                            Text(
                                text = result.sourceCode,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                color = TextPrimary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManualToolLauncherDialog(
    onDismiss: () -> Unit,
    onRunSearch: (String) -> Unit,
    onRunScrape: (String) -> Unit,
    onRunCode: (String, String, List<String>) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(2) }
    var searchQuery by remember { mutableStateOf("") }
    var scrapeUrl by remember { mutableStateOf("https://de.wikipedia.org/wiki/K%C3%BCnstliche_Intelligenz") }
    var codeLang by remember { mutableStateOf("python") }
    var pipPackagesInput by remember { mutableStateOf("numpy") }
    var pythonCodeText by remember {
        mutableStateOf(
            """
            # pip: numpy
            import numpy as np

            a = np.array([[2, 1], [1, 3]])
            eigenwerte = np.linalg.eigvals(a)
            print("Matrix:\n", a)
            print("Eigenwerte:", eigenwerte)
            """.trimIndent()
        )
    }
    var jsCodeText by remember {
        mutableStateOf(
            """
            const nums = [3, 7, 12, 19, 25];
            const sum = nums.reduce((a, b) => a + b, 0);
            console.log("Summe:", sum);
            sum;
            """.trimIndent()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurface,
        title = {
            Text(
                text = "Direkte Studio-Tools & Compiler",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = StudioSurfaceElevated
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text("Suche") },
                        icon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text("Scraper") },
                        icon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        text = { Text("Code") },
                        icon = { Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }

                when (selectedTab) {
                    0 -> OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Web-Suchanfrage") },
                        placeholder = { Text("z. B. llama.cpp GGUF Quantisierung") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    1 -> OutlinedTextField(
                        value = scrapeUrl,
                        onValueChange = { scrapeUrl = it },
                        label = { Text("Ziel-URL zum Scrapen") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = codeLang == "python",
                                onClick = { codeLang = "python" },
                                label = { Text("Python 3 (PyPI)") }
                            )
                            FilterChip(
                                selected = codeLang == "javascript",
                                onClick = { codeLang = "javascript" },
                                label = { Text("JS / HTML") }
                            )
                        }

                        if (codeLang == "python") {
                            OutlinedTextField(
                                value = pipPackagesInput,
                                onValueChange = { pipPackagesInput = it },
                                label = { Text("Externe Bibliotheken (pip, kommagetrennt)") },
                                placeholder = { Text("z. B. numpy, sympy, requests") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = pythonCodeText,
                                onValueChange = { pythonCodeText = it },
                                label = { Text("Python 3 Quellcode") },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                minLines = 5,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = jsCodeText,
                                onValueChange = { jsCodeText = it },
                                label = { Text("JavaScript oder HTML/CSS/JS Code") },
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                minLines = 5,
                                maxLines = 8,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (selectedTab) {
                        0 -> if (searchQuery.isNotBlank()) { onRunSearch(searchQuery); onDismiss() }
                        1 -> if (scrapeUrl.isNotBlank()) { onRunScrape(scrapeUrl); onDismiss() }
                        else -> {
                            if (codeLang == "python" && pythonCodeText.isNotBlank()) {
                                val pkgs = pipPackagesInput.split(",").map { it.trim() }.filter { it.isNotBlank() }
                                onRunCode(pythonCodeText, "python", pkgs)
                                onDismiss()
                            } else if (codeLang != "python" && jsCodeText.isNotBlank()) {
                                onRunCode(jsCodeText, "javascript", emptyList())
                                onDismiss()
                            }
                        }
                    }
                }
            ) {
                Text(if (selectedTab == 2 && codeLang == "python") "Kompilieren & Ausführen" else "Ausführen")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Abbrechen")
            }
        }
    )
}
