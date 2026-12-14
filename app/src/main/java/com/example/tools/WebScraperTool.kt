package com.example.tools

import android.util.Log
import com.example.domain.model.WebScrapeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException

private const val TAG = "WebScraperTool"

class WebScraperTool(
    private val httpClient: OkHttpClient
) {
    suspend fun scrape(rawUrl: String): Result<WebScrapeResult> = withContext(Dispatchers.IO) {
        val targetUrl = normalizeUrl(rawUrl)
        if (targetUrl.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Ungültige URL für Web-Scraping."))
        }

        return@withContext try {
            val req = Request.Builder()
                .url(targetUrl)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()

            httpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException("Webseite antwortete mit HTTP ${response.code}")
                    )
                }
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) {
                    return@withContext Result.failure(IOException("Leerer Seiteninhalt"))
                }

                val doc = Jsoup.parse(html, targetUrl)
                val title = doc.title().ifBlank { targetUrl }
                val description = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
                    ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
                    ?: ""

                val linkCount = doc.select("a[href]").size

                // Remove boilerplate elements before extracting readable prose
                doc.select("script, style, noscript, svg, nav, footer, header, aside, iframe").remove()

                val headings = doc.select("h1, h2, h3")
                    .map { it.text().trim() }
                    .filter { it.length in 3..120 }
                    .distinct()
                    .take(10)

                val mainElement = doc.selectFirst("main, article, [role=main]") ?: doc.body()
                val textBlocks = mainElement?.select("p, li, h1, h2, h3, pre, code")
                    ?.map { it.text().trim() }
                    ?.filter { it.length >= 12 }
                    ?.distinct()
                    .orEmpty()

                val extracted = if (textBlocks.isNotEmpty()) {
                    textBlocks.joinToString("\n\n").take(4500)
                } else {
                    mainElement?.text().orEmpty().take(4500)
                }

                Result.success(
                    WebScrapeResult(
                        url = response.request.url.toString(),
                        title = title,
                        description = description,
                        headings = headings,
                        extractedText = extracted,
                        linkCount = linkCount
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Scrape failed for $targetUrl", e)
            Result.failure(e)
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().removeSurrounding("\"").removeSurrounding("'")
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else if (trimmed.contains(".")) {
            "https://$trimmed"
        } else {
            ""
        }
    }
}
