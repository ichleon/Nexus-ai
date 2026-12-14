package com.example.tools

import android.net.Uri
import android.util.Log
import com.example.domain.model.WebSearchHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder

private const val TAG = "WebSearchTool"

class WebSearchTool(
    private val httpClient: OkHttpClient
) {
    suspend fun search(query: String, maxResults: Int = 5): Result<List<WebSearchHit>> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Suchbegriff darf nicht leer sein."))
            }

            // 1. Primary: DuckDuckGo HTML search
            val ddgHits = runCatching { searchDuckDuckGoHtml(cleanQuery, maxResults) }
                .onFailure { if (it is CancellationException) throw it else Log.w(TAG, "DDG search failed", it) }
                .getOrDefault(emptyList())

            if (ddgHits.isNotEmpty()) {
                return@withContext Result.success(ddgHits)
            }

            // 2. Secondary fallback: Wikipedia Search API
            val wikiHits = runCatching { searchWikipedia(cleanQuery, maxResults) }
                .onFailure { if (it is CancellationException) throw it else Log.w(TAG, "Wiki search failed", it) }
                .getOrDefault(emptyList())

            if (wikiHits.isNotEmpty()) {
                return@withContext Result.success(wikiHits)
            }

            Result.failure(IllegalStateException("Keine Suchergebnisse gefunden oder Netzwerk nicht erreichbar."))
        }

    private fun searchDuckDuckGoHtml(query: String, maxResults: Int): List<WebSearchHit> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://html.duckduckgo.com/html/?q=$encoded"
        val req = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .header("Accept-Language", "de-DE,de;q=0.9,en;q=0.8")
            .build()

        httpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val html = response.body?.string().orEmpty()
            if (html.isBlank()) return emptyList()

            val doc = Jsoup.parse(html)
            val resultElements = doc.select(".result")
            val hits = mutableListOf<WebSearchHit>()
            for (el in resultElements) {
                if (hits.size >= maxResults) break
                val linkEl = el.selectFirst("a.result__a") ?: continue
                val title = linkEl.text().trim()
                val rawHref = linkEl.attr("href").trim()
                val resolvedUrl = resolveDuckDuckGoHref(rawHref)
                val snippet = el.selectFirst(".result__snippet")?.text()?.trim().orEmpty()
                if (title.isNotBlank() && resolvedUrl.startsWith("http")) {
                    hits.add(WebSearchHit(title = title, url = resolvedUrl, snippet = snippet))
                }
            }
            return hits
        }
    }

    private fun resolveDuckDuckGoHref(rawHref: String): String {
        if (rawHref.startsWith("http://") || rawHref.startsWith("https://")) {
            val uri = runCatching { Uri.parse(rawHref) }.getOrNull()
            val uddg = uri?.getQueryParameter("uddg")
            return if (!uddg.isNullOrBlank()) uddg else rawHref
        }
        if (rawHref.startsWith("//")) {
            val uri = runCatching { Uri.parse("https:$rawHref") }.getOrNull()
            val uddg = uri?.getQueryParameter("uddg")
            return if (!uddg.isNullOrBlank()) uddg else "https:$rawHref"
        }
        return rawHref
    }

    private fun searchWikipedia(query: String, maxResults: Int): List<WebSearchHit> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://de.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&srlimit=$maxResults&format=json&utf8=1"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "NexusAIStudio/1.0 (Android)")
            .build()

        httpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string().orEmpty()
            val root = JSONObject(body)
            val arr = root.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val title = obj.optString("title")
                    val snippetHtml = obj.optString("snippet")
                    val cleanSnippet = Jsoup.parse(snippetHtml).text()
                    val articleUrl = "https://de.wikipedia.org/wiki/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}"
                    if (title.isNotBlank()) {
                        add(WebSearchHit(title = title, url = articleUrl, snippet = cleanSnippet))
                    }
                }
            }
        }
    }
}
