package com.example.tools

import android.annotation.SuppressLint
import android.content.Context
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.domain.model.CodeRunResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class PythonSandboxEngine(private val context: Context) {

    private val mutex = Mutex()
    private val pendingResults = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private var webView: WebView? = null
    private var pageLoadedDeferred: CompletableDeferred<Unit>? = null

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun ensureInitialized() = withContext(Dispatchers.Main) {
        if (webView != null) {
            pageLoadedDeferred?.await()
            return@withContext
        }

        val loadedSignal = CompletableDeferred<Unit>()
        pageLoadedDeferred = loadedSignal

        val wv = WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.allowFileAccess = true
            addJavascriptInterface(PythonJsBridge(), "AndroidPythonBridge")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    if (!loadedSignal.isCompleted) {
                        loadedSignal.complete(Unit)
                    }
                }
            }
            loadUrl("file:///android_asset/python_sandbox.html")
        }
        webView = wv
        loadedSignal.await()
    }

    suspend fun compileAndRun(
        pythonCode: String,
        extraPackages: List<String> = emptyList()
    ): CodeRunResult = mutex.withLock {
        val cleanCode = pythonCode.trim()
        if (cleanCode.isBlank()) {
            return CodeRunResult(
                language = "python",
                stdout = "",
                returnValue = "",
                error = "Kein Python-Code zum Kompilieren übergeben.",
                durationMs = 0L,
                isHtmlPreviewable = false,
                sourceCode = ""
            )
        }

        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String>()
        pendingResults[requestId] = deferred

        return try {
            withTimeout(90_000L) {
                ensureInitialized()
                val b64 = Base64.encodeToString(
                    cleanCode.toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                val packagesJson = JSONArray(
                    extraPackages.map { it.trim() }.filter { it.isNotBlank() }
                ).toString()

                val jsCall = "window.compileAndRunPython(${JSONObject.quote(requestId)}, ${JSONObject.quote(b64)}, ${JSONObject.quote(packagesJson)});"
                withContext(Dispatchers.Main) {
                    webView?.evaluateJavascript(jsCall, null)
                }

                val rawJson = deferred.await()
                val json = JSONObject(rawJson)
                val pkgsArr = json.optJSONArray("installedPackages") ?: JSONArray()
                val installed = (0 until pkgsArr.length()).map { pkgsArr.optString(it) }
                    .filter { it.isNotBlank() }
                val errStr = json.optString("error")

                CodeRunResult(
                    language = "python",
                    stdout = json.optString("stdout"),
                    returnValue = json.optString("returnValue"),
                    error = errStr.takeIf { it.isNotBlank() && it != "null" },
                    durationMs = json.optLong("durationMs", 0L),
                    isHtmlPreviewable = false,
                    sourceCode = cleanCode,
                    installedPackages = installed
                )
            }
        } catch (e: Throwable) {
            CodeRunResult(
                language = "python",
                stdout = "",
                returnValue = "",
                error = e.localizedMessage ?: "Python-Sandbox Zeitüberschreitung oder Laufzeitfehler.",
                durationMs = 0L,
                isHtmlPreviewable = false,
                sourceCode = cleanCode,
                installedPackages = extraPackages
            )
        } finally {
            pendingResults.remove(requestId)
        }
    }

    fun release() {
        val wv = webView ?: return
        webView = null
        wv.post {
            wv.destroy()
        }
    }

    private inner class PythonJsBridge {
        @JavascriptInterface
        fun onResult(requestId: String, resultJson: String) {
            pendingResults[requestId]?.complete(resultJson)
        }
    }
}
