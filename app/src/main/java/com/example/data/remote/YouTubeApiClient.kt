package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.core.CryptoVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class YouTubeChannelSnapshot(
    val channelId: String,
    val title: String,
    val description: String,
    val subscriberCount: Long,
    val viewCount: Long,
    val videoCount: Long
)

data class YouTubeAnalyticsReport(
    val views: Long,
    val estimatedMinutesWatched: Double,
    val averageViewDurationSec: Int,
    val subscribersGained: Long
)

data class YouTubeCommentFetched(
    val commentId: String,
    val videoId: String,
    val author: String,
    val text: String
)

/**
 * Official YouTube Data API v3 & YouTube Analytics API client with OAuth 2.0 PKCE,
 * refresh token management, quota accounting, and resumable video upload.
 */
class YouTubeApiClient(private val vault: CryptoVault) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    fun getDailyQuotaUsed(): Int = vault.getSecret(KEY_QUOTA_USED)?.toIntOrNull() ?: 0

    private fun incrementQuota(units: Int) {
        val updated = getDailyQuotaUsed() + units
        vault.putSecret(KEY_QUOTA_USED, updated.toString())
    }

    fun isConnected(): Boolean = !vault.getSecret(KEY_ACCESS_TOKEN).isNullOrBlank()

    fun launchOAuthPkceFlow(context: Context, oauthClientId: String): Result<Unit> {
        if (oauthClientId.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your Google OAuth Android/Web Client ID in API Key Center first."))
        }
        val verifierBytes = ByteArray(32)
        SecureRandom().nextBytes(verifierBytes)
        val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        vault.putSecret(KEY_PKCE_VERIFIER, codeVerifier)
        vault.putSecret(KEY_OAUTH_CLIENT_ID, oauthClientId.trim())

        val scopes = listOf(
            "https://www.googleapis.com/auth/youtube.upload",
            "https://www.googleapis.com/auth/youtube.force-ssl",
            "https://www.googleapis.com/auth/youtube.readonly",
            "https://www.googleapis.com/auth/yt-analytics.readonly"
        ).joinToString(" ")

        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth")
            .buildUpon()
            .appendQueryParameter("client_id", oauthClientId.trim())
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", scopes)
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .build()

        return try {
            val intent = Intent(Intent.ACTION_VIEW, authUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun handleOAuthRedirectUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val code = uri.getQueryParameter("code")
            ?: return@withContext Result.failure(IllegalStateException(uri.getQueryParameter("error") ?: "No authorization code returned"))
        val verifier = vault.getSecret(KEY_PKCE_VERIFIER)
            ?: return@withContext Result.failure(IllegalStateException("Missing PKCE verifier"))
        val clientId = vault.getSecret(KEY_OAUTH_CLIENT_ID)
            ?: return@withContext Result.failure(IllegalStateException("Missing OAuth Client ID"))

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", REDIRECT_URI)
            .build()

        val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Token exchange failed: HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                val accessToken = json.getString("access_token")
                val expiresInSec = json.optLong("expires_in", 3600L)
                vault.putSecret(KEY_ACCESS_TOKEN, accessToken)
                vault.putSecret(KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() + expiresInSec * 1000L).toString())
                json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                    vault.putSecret(KEY_REFRESH_TOKEN, it)
                }
                Result.success("YouTube OAuth 2.0 connected")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun ensureValidAccessToken(): Result<String> = withContext(Dispatchers.IO) {
        val current = vault.getSecret(KEY_ACCESS_TOKEN)
        val expiry = vault.getSecret(KEY_TOKEN_EXPIRY_MS)?.toLongOrNull() ?: 0L
        if (!current.isNullOrBlank() && System.currentTimeMillis() + 60_000L < expiry) {
            return@withContext Result.success(current)
        }
        val refresh = vault.getSecret(KEY_REFRESH_TOKEN)
            ?: return@withContext if (!current.isNullOrBlank()) Result.success(current) else Result.failure(IllegalStateException("YouTube account not connected"))
        val clientId = vault.getSecret(KEY_OAUTH_CLIENT_ID)
            ?: return@withContext Result.failure(IllegalStateException("Missing OAuth Client ID"))

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .build()
        val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Token refresh failed: HTTP ${resp.code}"))
                val json = JSONObject(raw)
                val newAccess = json.getString("access_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                vault.putSecret(KEY_ACCESS_TOKEN, newAccess)
                vault.putSecret(KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() + expiresIn * 1000L).toString())
                Result.success(newAccess)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnectAccount() {
        vault.deleteSecret(KEY_ACCESS_TOKEN)
        vault.deleteSecret(KEY_REFRESH_TOKEN)
        vault.deleteSecret(KEY_TOKEN_EXPIRY_MS)
        vault.deleteSecret(KEY_PKCE_VERIFIER)
    }

    suspend fun fetchMyChannel(): Result<YouTubeChannelSnapshot> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val req = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&mine=true")
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("YouTube channels API HTTP ${resp.code}"))
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                if (items.length() == 0) {
                    return@withContext Result.failure(IllegalStateException("No YouTube channel found on this Google account. Create a channel manually in YouTube first."))
                }
                val ch = items.getJSONObject(0)
                val snippet = ch.getJSONObject("snippet")
                val stats = ch.getJSONObject("statistics")
                Result.success(
                    YouTubeChannelSnapshot(
                        channelId = ch.getString("id"),
                        title = snippet.optString("title"),
                        description = snippet.optString("description"),
                        subscriberCount = stats.optString("subscriberCount", "0").toLongOrNull() ?: 0L,
                        viewCount = stats.optString("viewCount", "0").toLongOrNull() ?: 0L,
                        videoCount = stats.optString("videoCount", "0").toLongOrNull() ?: 0L
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createPlaylist(title: String, description: String, privacyStatus: String = "public"): Result<String> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val body = JSONObject().apply {
            put("snippet", JSONObject().apply {
                put("title", title.take(150))
                put("description", description.take(5000))
            })
            put("status", JSONObject().apply {
                put("privacyStatus", privacyStatus.lowercase())
            })
        }
        val req = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/playlists?part=snippet,status")
            .addHeader("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(50)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Create playlist HTTP ${resp.code}"))
                Result.success(JSONObject(raw).getString("id"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadVideoResumable(
        mp4File: File,
        title: String,
        description: String,
        tags: List<String>,
        privacyStatus: String = "private",
        publishAtIso: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!mp4File.exists() || mp4File.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Rendered MP4 file missing"))
        }
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val metadata = JSONObject().apply {
            put("snippet", JSONObject().apply {
                put("title", title.take(100))
                put("description", description.take(5000))
                put("tags", JSONArray(tags.take(30)))
                put("categoryId", "27") // Education
            })
            put("status", JSONObject().apply {
                put("privacyStatus", if (!publishAtIso.isNullOrBlank()) "private" else privacyStatus.lowercase())
                if (!publishAtIso.isNullOrBlank()) {
                    put("publishAt", publishAtIso)
                }
                put("selfDeclaredMadeForKids", false)
            })
        }
        val initReq = Request.Builder()
            .url("https://www.googleapis.com/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
            .addHeader("Authorization", "Bearer $token")
            .addHeader("X-Upload-Content-Length", mp4File.length().toString())
            .addHeader("X-Upload-Content-Type", "video/mp4")
            .post(metadata.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .build()

        try {
            val uploadUrl = http.newCall(initReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Upload init HTTP ${resp.code}"))
                resp.header("Location") ?: return@withContext Result.failure(IllegalStateException("Missing upload Location header"))
            }
            val putReq = Request.Builder()
                .url(uploadUrl)
                .put(mp4File.asRequestBody("video/mp4".toMediaType()))
                .build()
            http.newCall(putReq).execute().use { resp ->
                incrementQuota(1600)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Video upload HTTP ${resp.code}"))
                Result.success(JSONObject(raw).getString("id"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadThumbnail(videoId: String, imageFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        if (!imageFile.exists()) return@withContext Result.failure(IllegalArgumentException("Thumbnail file missing"))
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/youtube/v3/thumbnails/set?videoId=$videoId")
            .addHeader("Authorization", "Bearer $token")
            .post(imageFile.asRequestBody("image/jpeg".toMediaType()))
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(50)
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Thumbnail upload HTTP ${resp.code}"))
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAnalyticsSummary(startDate: String, endDate: String): Result<YouTubeAnalyticsReport> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val url = "https://youtubeanalytics.googleapis.com/v2/reports?ids=channel==MINE&startDate=$startDate&endDate=$endDate&metrics=views,estimatedMinutesWatched,averageViewDuration,subscribersGained"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Analytics HTTP ${resp.code}"))
                val rows = JSONObject(raw).optJSONArray("rows") ?: JSONArray()
                if (rows.length() == 0) {
                    return@withContext Result.success(YouTubeAnalyticsReport(0L, 0.0, 0, 0L))
                }
                val row = rows.getJSONArray(0)
                Result.success(
                    YouTubeAnalyticsReport(
                        views = row.optLong(0, 0L),
                        estimatedMinutesWatched = row.optDouble(1, 0.0),
                        averageViewDurationSec = row.optInt(2, 0),
                        subscribersGained = row.optLong(3, 0L)
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchTrendingVideosPublic(apiKey: String, regionCode: String = "US"): Result<List<LiveTrendSignal>> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/videos?part=snippet,statistics&chart=mostPopular&regionCode=$regionCode&maxResults=12&key=$apiKey")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("YouTube Trending API HTTP ${resp.code}"))
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                val out = (0 until items.length()).map { idx ->
                    val v = items.getJSONObject(idx)
                    val snippet = v.getJSONObject("snippet")
                    val stats = v.optJSONObject("statistics")
                    val views = stats?.optString("viewCount", "0")?.toLongOrNull() ?: 0L
                    LiveTrendSignal(
                        title = snippet.optString("title"),
                        source = "YOUTUBE",
                        url = "https://youtube.com/watch?v=${v.optString("id")}",
                        scoreHint = (70.0 + (views / 100_000.0)).coerceAtMost(99.5),
                        snippet = "${snippet.optString("channelTitle")} • $views views"
                    )
                }
                Result.success(out)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchChannelComments(youtubeChannelId: String): Result<List<YouTubeCommentFetched>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val req = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/commentThreads?part=snippet&allThreadsRelatedToChannelId=$youtubeChannelId&maxResults=20")
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Comments API HTTP ${resp.code}"))
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                val list = (0 until items.length()).map { idx ->
                    val thread = items.getJSONObject(idx)
                    val top = thread.getJSONObject("snippet").getJSONObject("topLevelComment")
                    val cs = top.getJSONObject("snippet")
                    YouTubeCommentFetched(
                        commentId = top.getString("id"),
                        videoId = cs.optString("videoId"),
                        author = cs.optString("authorDisplayName"),
                        text = cs.optString("textDisplay")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun postCommentReply(parentCommentId: String, replyText: String): Result<Unit> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val body = JSONObject().apply {
            put("snippet", JSONObject().apply {
                put("parentId", parentCommentId)
                put("textOriginal", replyText.take(2000))
            })
        }
        val req = Request.Builder()
            .url("https://www.googleapis.com/youtube/v3/comments?part=snippet")
            .addHeader("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(50)
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Reply post HTTP ${resp.code}"))
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val REDIRECT_URI = "com.aistudio.auraai.ytkmpq://oauth2redirect"
        const val KEY_ACCESS_TOKEN = "youtube_access_token"
        const val KEY_REFRESH_TOKEN = "youtube_refresh_token"
        const val KEY_TOKEN_EXPIRY_MS = "youtube_token_expiry_ms"
        const val KEY_PKCE_VERIFIER = "youtube_pkce_verifier"
        const val KEY_OAUTH_CLIENT_ID = "youtube_oauth_client_id"
        const val KEY_QUOTA_USED = "youtube_quota_used_today"
    }
}
