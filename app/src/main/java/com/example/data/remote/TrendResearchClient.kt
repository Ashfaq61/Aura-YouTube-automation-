package com.example.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class LiveTrendSignal(
    val title: String,
    val source: String,
    val url: String,
    val scoreHint: Double,
    val snippet: String
)

data class OpenSourceProjectMetadata(
    val name: String,
    val platform: String,
    val repoUrl: String,
    val license: String,
    val stars: Long,
    val lastUpdated: String,
    val description: String,
    val tags: List<String>
)

class TrendResearchClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchGoogleTrendsRss(geo: String = "US"): Result<List<LiveTrendSignal>> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://trends.google.com/trending/rss?geo=$geo")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AURA-Research/1.0")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Google Trends HTTP ${resp.code}"))
                val xml = resp.body?.string().orEmpty()
                val items = parseRssTitles(xml, "GOOGLE_TRENDS", 88.0)
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchRedditHot(subreddit: String = "technology"): Result<List<LiveTrendSignal>> = withContext(Dispatchers.IO) {
        val cleanSub = subreddit.replace(Regex("[^a-zA-Z0-9_]"), "").ifBlank { "technology" }
        val req = Request.Builder()
            .url("https://www.reddit.com/r/$cleanSub/hot.json?limit=12")
            .header("User-Agent", "android:com.aistudio.auraai:v1.0 (research)")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Reddit HTTP ${resp.code}"))
                val json = JSONObject(resp.body?.string().orEmpty())
                val children = json.optJSONObject("data")?.optJSONArray("children") ?: JSONArray()
                val list = (0 until children.length()).mapNotNull { i ->
                    val d = children.getJSONObject(i).optJSONObject("data") ?: return@mapNotNull null
                    if (d.optBoolean("stickied")) return@mapNotNull null
                    val ups = d.optInt("ups", 100)
                    LiveTrendSignal(
                        title = d.optString("title"),
                        source = "REDDIT",
                        url = "https://reddit.com" + d.optString("permalink"),
                        scoreHint = (60.0 + (ups / 250.0)).coerceAtMost(99.0),
                        snippet = "r/$cleanSub • $ups upvotes • ${d.optInt("num_comments")} comments"
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchGoogleNewsRss(query: String): Result<List<LiveTrendSignal>> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.ifBlank { "AI technology" }, "UTF-8")
        val req = Request.Builder()
            .url("https://news.google.com/rss/search?q=$encoded&hl=en-US&gl=US&ceid=US:en")
            .header("User-Agent", "Mozilla/5.0 AURA-News-Agent/1.0")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("News RSS HTTP ${resp.code}"))
                val xml = resp.body?.string().orEmpty()
                Result.success(parseRssTitles(xml, "NEWS", 80.0))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchGitHubRepositories(query: String): Result<List<OpenSourceProjectMetadata>> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.ifBlank { "text-to-video OR tts OR youtube automation" }, "UTF-8")
        val req = Request.Builder()
            .url("https://api.github.com/search/repositories?q=$encoded&sort=stars&order=desc&per_page=8")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "AURA-AI-Upgrade-Inspector")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("GitHub API HTTP ${resp.code}"))
                val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: JSONArray()
                val parsed = (0 until items.length()).map { idx ->
                    val r = items.getJSONObject(idx)
                    val licenseName = r.optJSONObject("license")?.optString("spdx_id") ?: "UNKNOWN"
                    val topicsArr = r.optJSONArray("topics") ?: JSONArray()
                    val tags = (0 until topicsArr.length()).map { topicsArr.getString(it) }
                    OpenSourceProjectMetadata(
                        name = r.optString("full_name"),
                        platform = "GITHUB",
                        repoUrl = r.optString("html_url"),
                        license = licenseName,
                        stars = r.optLong("stargazers_count"),
                        lastUpdated = r.optString("pushed_at"),
                        description = r.optString("description"),
                        tags = tags
                    )
                }
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchHuggingFaceModels(query: String): Result<List<OpenSourceProjectMetadata>> = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.ifBlank { "text-to-video" }, "UTF-8")
        val req = Request.Builder()
            .url("https://huggingface.co/api/models?search=$encoded&sort=downloads&direction=-1&limit=8")
            .header("User-Agent", "AURA-AI-HF-Inspector")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Hugging Face HTTP ${resp.code}"))
                val arr = JSONArray(resp.body?.string().orEmpty())
                val parsed = (0 until arr.length()).map { idx ->
                    val m = arr.getJSONObject(idx)
                    val tagsArr = m.optJSONArray("tags") ?: JSONArray()
                    val tags = (0 until tagsArr.length()).map { tagsArr.getString(it) }
                    val licenseTag = tags.firstOrNull { it.startsWith("license:") }?.removePrefix("license:") ?: "CHECK_MODEL_CARD"
                    val modelId = m.optString("id")
                    OpenSourceProjectMetadata(
                        name = modelId,
                        platform = "HUGGING_FACE",
                        repoUrl = "https://huggingface.co/$modelId",
                        license = licenseTag,
                        stars = m.optLong("likes"),
                        lastUpdated = m.optString("lastModified"),
                        description = "Pipeline: ${m.optString("pipeline_tag", "multimodal")} • Downloads: ${m.optLong("downloads")}",
                        tags = tags.take(6)
                    )
                }
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseRssTitles(xml: String, source: String, defaultScore: Double): List<LiveTrendSignal> {
        val results = mutableListOf<LiveTrendSignal>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var insideItem = false
        var currentTag = ""
        var title = ""
        var link = ""
        var pubDate = ""

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && results.size < 12) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    if (currentTag == "item") {
                        insideItem = true
                        title = ""
                        link = ""
                        pubDate = ""
                    }
                }
                XmlPullParser.TEXT -> if (insideItem) {
                    when (currentTag) {
                        "title" -> title += parser.text
                        "link" -> link += parser.text
                        "pubDate" -> pubDate += parser.text
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item" && insideItem) {
                        if (title.isNotBlank()) {
                            results += LiveTrendSignal(
                                title = title.trim(),
                                source = source,
                                url = link.trim(),
                                scoreHint = (defaultScore - results.size * 1.5).coerceAtLeast(55.0),
                                snippet = pubDate.trim().ifBlank { source }
                            )
                        }
                        insideItem = false
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return results
    }
}
