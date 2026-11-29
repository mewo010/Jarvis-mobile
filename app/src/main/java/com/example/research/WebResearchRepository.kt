package com.example.research

import android.text.Html
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "WebResearchRepository"

data class ResearchSource(
    val title: String,
    val url: String,
    val snippet: String,
    val provider: String,
    val metadata: String = ""
)

data class ResearchFetchOutcome(
    val sources: List<ResearchSource>,
    val warnings: List<String>
)

class WebResearchRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun searchFreeSources(query: String): ResearchFetchOutcome = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            return@withContext ResearchFetchOutcome(emptyList(), listOf("Enter a search query first."))
        }
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        val results = mutableListOf<ResearchSource>()
        val warnings = mutableListOf<String>()

        // 1. Wikipedia Free Public API
        try {
            val wikiUrl = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encoded&format=json&utf8=1&srlimit=4"
            val req = Request.Builder()
                .url(wikiUrl)
                .header("User-Agent", "JarvisMobileAndroid/1.0 (FreeResearchClient)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val hits = json.optJSONObject("query")?.optJSONArray("search")
                    if (hits != null) {
                        for (i in 0 until hits.length()) {
                            val item = hits.getJSONObject(i)
                            val title = item.getString("title")
                            val rawSnippet = item.optString("snippet", "")
                            val cleanSnippet = Html.fromHtml(rawSnippet, Html.FROM_HTML_MODE_LEGACY).toString().trim()
                            val slug = URLEncoder.encode(title.replace(" ", "_"), "UTF-8")
                            results.add(
                                ResearchSource(
                                    title = title,
                                    url = "https://en.wikipedia.org/wiki/$slug",
                                    snippet = cleanSnippet,
                                    provider = "Wikipedia",
                                    metadata = "Encyclopedia"
                                )
                            )
                        }
                    }
                } else {
                    warnings.add("Wikipedia returned HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia lookup failed", e)
            warnings.add("Wikipedia unavailable: ${e.localizedMessage}")
        }

        // 2. Hacker News Algolia Public Search API (zero auth, $0)
        try {
            val hnUrl = "https://hn.algolia.com/api/v1/search?query=$encoded&hitsPerPage=4"
            val req = Request.Builder()
                .url(hnUrl)
                .header("User-Agent", "JarvisMobileAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val hits = JSONObject(body).optJSONArray("hits")
                    if (hits != null) {
                        for (i in 0 until hits.length()) {
                            val item = hits.getJSONObject(i)
                            val title = item.optString("title").ifBlank { item.optString("story_title") }
                            val url = item.optString("url").ifBlank {
                                val id = item.optString("objectID")
                                "https://news.ycombinator.com/item?id=$id"
                            }
                            val points = item.optInt("points", 0)
                            val comments = item.optInt("num_comments", 0)
                            if (title.isNotBlank()) {
                                results.add(
                                    ResearchSource(
                                        title = title,
                                        url = url,
                                        snippet = "Tech community discussion ($points pts, $comments comments).",
                                        provider = "Hacker News",
                                        metadata = "$points pts"
                                    )
                                )
                            }
                        }
                    }
                } else {
                    warnings.add("Hacker News returned HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "HN lookup failed", e)
            warnings.add("Hacker News unavailable: ${e.localizedMessage}")
        }

        // 3. GitHub Public Repositories API (zero auth free tier)
        try {
            val ghUrl = "https://api.github.com/search/repositories?q=$encoded&sort=stars&per_page=3"
            val req = Request.Builder()
                .url(ghUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "JarvisMobileAndroid/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val items = JSONObject(body).optJSONArray("items")
                    if (items != null) {
                        for (i in 0 until items.length()) {
                            val repo = items.getJSONObject(i)
                            val fullName = repo.getString("full_name")
                            val htmlUrl = repo.getString("html_url")
                            val desc = repo.optString("description", "Open-source repository")
                            val stars = repo.optInt("stargazers_count", 0)
                            val lang = repo.optString("language", "Code")
                            results.add(
                                ResearchSource(
                                    title = fullName,
                                    url = htmlUrl,
                                    snippet = desc,
                                    provider = "GitHub",
                                    metadata = "$lang · ★$stars"
                                )
                            )
                        }
                    }
                } else if (resp.code == 403 || resp.code == 429) {
                    warnings.add("GitHub public rate limit reached; try again in a minute.")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "GitHub lookup failed", e)
            warnings.add("GitHub unavailable: ${e.localizedMessage}")
        }

        ResearchFetchOutcome(sources = results, warnings = warnings)
    }
}
