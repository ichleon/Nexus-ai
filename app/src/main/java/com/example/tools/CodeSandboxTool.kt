package com.example.tools

import android.content.Context
import com.example.domain.model.CodeRunResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Context as RhinoContext

class CodeSandboxTool(context: Context) {

    private val pythonEngine = PythonSandboxEngine(context.applicationContext)

    suspend fun executeCode(
        rawCode: String,
        languageHint: String = "javascript",
        extraPackages: List<String> = emptyList()
    ): CodeRunResult {
        val code = rawCode.trim()
        val lowerHint = languageHint.lowercase().trim()

        if (isPythonCode(code, lowerHint)) {
            return pythonEngine.compileAndRun(code, extraPackages)
        }

        val isHtml = looksLikeHtml(code, lowerHint)
        if (isHtml) {
            val inlineJs = extractInlineScript(code)
            if (inlineJs.isNotBlank()) {
                val jsRun = runRhinoJavascript(inlineJs)
                return jsRun.copy(
                    language = "html",
                    isHtmlPreviewable = true,
                    sourceCode = code
                )
            }
            return CodeRunResult(
                language = "html",
                stdout = "HTML/CSS-Struktur erkannt. Öffne die Live-Vorschau, um das UI interaktiv zu rendern.",
                returnValue = "HTML bereit",
                error = null,
                durationMs = 2L,
                isHtmlPreviewable = true,
                sourceCode = code
            )
        }

        return runRhinoJavascript(code)
    }

    fun release() {
        pythonEngine.release()
    }

    private fun isPythonCode(code: String, lowerHint: String): Boolean {
        if (lowerHint in setOf("python", "py", "python3")) return true
        if (lowerHint in setOf("js", "javascript", "html", "htm", "svg", "css")) return false
        return Regex("(^|\\n)\\s*(def\\s+\\w+\\s*\\(|import\\s+\\w+|from\\s+\\w+\\s+import|print\\s*\\(|#\\s*pip\\s*:)")
            .containsMatchIn(code)
    }

    private suspend fun runRhinoJavascript(jsCode: String): CodeRunResult =
        withContext(Dispatchers.Default) {
            val startTime = System.currentTimeMillis()
            val stdoutBuffer = StringBuilder()

            try {
                val finalReturn = withTimeout(5_000L) {
                    val rhino = RhinoContext.enter()
                    try {
                        rhino.optimizationLevel = -1
                        rhino.languageVersion = RhinoContext.VERSION_ES6
                        val scope = rhino.initStandardObjects()

                        val logger = SandboxConsole(stdoutBuffer)
                        ScriptableObject.putProperty(scope, "console", RhinoContext.javaToJS(logger, scope))

                        val prelude = """
                            function print() {
                                var parts = [];
                                for (var i = 0; i < arguments.length; i++) {
                                    parts.push(String(arguments[i]));
                                }
                                console.log(parts.join(' '));
                            }
                        """.trimIndent()

                        rhino.evaluateString(scope, prelude, "prelude.js", 1, null)
                        val result = rhino.evaluateString(scope, jsCode, "sandbox.js", 1, null)
                        RhinoContext.toString(result)
                    } finally {
                        RhinoContext.exit()
                    }
                }

                val elapsed = System.currentTimeMillis() - startTime
                CodeRunResult(
                    language = "javascript",
                    stdout = stdoutBuffer.toString().trim(),
                    returnValue = if (finalReturn == "undefined") "" else finalReturn,
                    error = null,
                    durationMs = elapsed,
                    isHtmlPreviewable = false,
                    sourceCode = jsCode
                )
            } catch (e: Throwable) {
                val elapsed = System.currentTimeMillis() - startTime
                CodeRunResult(
                    language = "javascript",
                    stdout = stdoutBuffer.toString().trim(),
                    returnValue = "",
                    error = e.localizedMessage ?: e.javaClass.simpleName,
                    durationMs = elapsed,
                    isHtmlPreviewable = false,
                    sourceCode = jsCode
                )
            }
        }

    private fun looksLikeHtml(code: String, lowerHint: String): Boolean {
        if (lowerHint == "html" || lowerHint == "xml" || lowerHint == "svg") return true
        val lower = code.lowercase()
        return "<html" in lower || "<!doctype" in lower || "<div" in lower ||
            "<canvas" in lower || "<svg" in lower || ("<style" in lower && "<body" in lower)
    }

    private fun extractInlineScript(html: String): String {
        val matches = Regex("<script[^>]*>([\\s\\S]*?)</script>", RegexOption.IGNORE_CASE)
            .findAll(html)
            .map { it.groupValues[1].trim() }
            .filter { it.isNotBlank() }
            .toList()
        return matches.joinToString("\n")
    }

    class SandboxConsole(private val buffer: StringBuilder) {
        fun log(vararg args: Any?) {
            appendLine("", args)
        }

        fun info(vararg args: Any?) {
            appendLine("[INFO] ", args)
        }

        fun warn(vararg args: Any?) {
            appendLine("[WARN] ", args)
        }

        fun error(vararg args: Any?) {
            appendLine("[ERROR] ", args)
        }

        private fun appendLine(prefix: String, args: Array<out Any?>) {
            if (buffer.length > 16_000) return
            val line = args.joinToString(" ") { item ->
                when (item) {
                    null -> "null"
                    is Double -> if (item % 1.0 == 0.0) item.toLong().toString() else item.toString()
                    else -> RhinoContext.toString(item)
                }
            }
            buffer.append(prefix).append(line).append('\n')
        }
    }
}
