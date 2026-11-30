package com.example.data.remote

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.core.CryptoVault
import com.google.android.gms.auth.api.identity.AuthorizationClient
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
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
import java.net.URLEncoder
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

data class YouTubeAuthStateSnapshot(
    val isConnected: Boolean,
    val isApiKeyConfigured: Boolean,
    val userEmail: String?,
    val reauthorizationRequired: Boolean,
    val grantedScopes: List<String>,
    val webClientIdConfigured: Boolean,
    val quotaUsedToday: Int
)

/**
 * YouTube Data API v3 & YouTube Analytics API client implementing the verified
 * YouTube authentication architecture:
 *
 * 1. Independent YouTube Data API Key for public read-only endpoints (no OAuth needed).
 * 2. Separate Web Application OAuth Client ID setting, stored as [KEY_GOOGLE_WEB_CLIENT_ID].
 * 3. Google Credential Manager for user account selection.
 * 4. Google Identity Services [AuthorizationClient] for YouTube scope authorization.
 * 5. Verified scopes: youtube.upload, youtube.force-ssl, yt-analytics.readonly.
 * 6. Secure encrypted OAuth access token persistence in Android Keystore ([CryptoVault]).
 * 7. Token expiry and reauthorization handling (invalid_grant / HTTP 401 detection).
 * 8. OAuth access token strictly required for private operations & uploads.
 */
class YouTubeApiClient(private val vault: CryptoVault) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    // ------------------------------------------------------------------------
    // Quota Management
    // ------------------------------------------------------------------------

    fun getDailyQuotaUsed(): Int = vault.getSecret(KEY_QUOTA_USED)?.toIntOrNull() ?: 0

    private fun incrementQuota(units: Int) {
        val updated = getDailyQuotaUsed() + units
        vault.putSecret(KEY_QUOTA_USED, updated.toString())
    }

    // ------------------------------------------------------------------------
    // API Key Configuration (Public read-only endpoints)
    // ------------------------------------------------------------------------

    fun getApiKey(): String? = vault.getSecret(KEY_API_KEY)?.trim()?.ifEmpty { null }

    fun setApiKey(apiKey: String) {
        val clean = apiKey.trim()
        if (clean.isBlank()) {
            vault.deleteSecret(KEY_API_KEY)
        } else {
            vault.putSecret(KEY_API_KEY, clean)
        }
    }

    fun hasApiKey(): Boolean = !getApiKey().isNullOrBlank()

    // ------------------------------------------------------------------------
    // Web Application OAuth Client ID (stored as "googleWebClientId")
    // ------------------------------------------------------------------------

    fun getGoogleWebClientId(): String {
        return vault.getSecret(KEY_GOOGLE_WEB_CLIENT_ID)?.trim()?.ifEmpty { null }
            ?: vault.getSecret(KEY_OAUTH_CLIENT_ID)?.trim()?.ifEmpty { null }
            ?: ""
    }

    fun setGoogleWebClientId(clientId: String) {
        val clean = clientId.trim()
        if (clean.isBlank()) {
            vault.deleteSecret(KEY_GOOGLE_WEB_CLIENT_ID)
            vault.deleteSecret(KEY_OAUTH_CLIENT_ID)
        } else {
            vault.putSecret(KEY_GOOGLE_WEB_CLIENT_ID, clean)
            vault.putSecret(KEY_OAUTH_CLIENT_ID, clean)
        }
    }

    // ------------------------------------------------------------------------
    // Connection & Token Status
    // ------------------------------------------------------------------------

    fun isConnected(): Boolean {
        val token = vault.getSecret(KEY_ACCESS_TOKEN)
        val status = vault.getSecret(KEY_AUTH_STATUS)
        return !token.isNullOrBlank() && status != STATUS_REAUTHORIZATION_REQUIRED
    }

    fun isReauthorizationRequired(): Boolean {
        return vault.getSecret(KEY_AUTH_STATUS) == STATUS_REAUTHORIZATION_REQUIRED
    }

    fun clearReauthorizationFlag() {
        if (isReauthorizationRequired()) {
            vault.deleteSecret(KEY_AUTH_STATUS)
        }
    }

    fun isTokenExpired(): Boolean {
        val expiry = vault.getSecret(KEY_TOKEN_EXPIRY_MS)?.toLongOrNull() ?: 0L
        return System.currentTimeMillis() + 60_000L >= expiry
    }

    fun getConnectedUserEmail(): String? = vault.getSecret(KEY_USER_EMAIL)

    fun getGrantedScopes(): List<String> {
        return vault.getSecret(KEY_GRANTED_SCOPES)
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    fun getAuthStateSnapshot(): YouTubeAuthStateSnapshot {
        return YouTubeAuthStateSnapshot(
            isConnected = isConnected(),
            isApiKeyConfigured = hasApiKey(),
            userEmail = getConnectedUserEmail(),
            reauthorizationRequired = isReauthorizationRequired(),
            grantedScopes = getGrantedScopes(),
            webClientIdConfigured = getGoogleWebClientId().isNotBlank(),
            quotaUsedToday = getDailyQuotaUsed()
        )
    }

    // ------------------------------------------------------------------------
    // Token Storage & Refresh
    // ------------------------------------------------------------------------

    fun storeAuthorizationResult(authResult: AuthorizationResult, userEmail: String? = null) {
        val accessToken = authResult.accessToken
        val serverAuthCode = authResult.serverAuthCode
        val grantedScopes = authResult.grantedScopes ?: emptyList()
        val account = authResult.toGoogleSignInAccount()

        val effectiveEmail = userEmail
            ?: account?.email
            ?: vault.getSecret(KEY_USER_EMAIL)
            ?: ""

        if (effectiveEmail.isNotBlank()) {
            vault.putSecret(KEY_USER_EMAIL, effectiveEmail)
        }

        if (!accessToken.isNullOrBlank()) {
            vault.putSecret(KEY_ACCESS_TOKEN, accessToken)
            vault.putSecret(KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() + 3600_000L).toString())
            vault.putSecret(KEY_AUTH_STATUS, STATUS_CONNECTED)
        }

        if (!serverAuthCode.isNullOrBlank()) {
            vault.putSecret(KEY_SERVER_AUTH_CODE, serverAuthCode)
        }

        if (grantedScopes.isNotEmpty()) {
            vault.putSecret(KEY_GRANTED_SCOPES, grantedScopes.joinToString(","))
        }
    }

    fun storeDirectAccessToken(
        accessToken: String,
        expiresInSec: Long = 3600L,
        refreshToken: String? = null,
        userEmail: String? = null,
        scopes: List<String> = listOf(SCOPE_YOUTUBE_UPLOAD, SCOPE_YOUTUBE_FORCE_SSL, SCOPE_YT_ANALYTICS_READONLY)
    ) {
        require(accessToken.isNotBlank()) { "Access token must not be blank" }
        vault.putSecret(KEY_ACCESS_TOKEN, accessToken.trim())
        vault.putSecret(KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() + expiresInSec * 1000L).toString())
        vault.putSecret(KEY_AUTH_STATUS, STATUS_CONNECTED)
        if (!refreshToken.isNullOrBlank()) {
            vault.putSecret(KEY_REFRESH_TOKEN, refreshToken.trim())
        }
        if (!userEmail.isNullOrBlank()) {
            vault.putSecret(KEY_USER_EMAIL, userEmail.trim())
        }
        if (scopes.isNotEmpty()) {
            vault.putSecret(KEY_GRANTED_SCOPES, scopes.joinToString(","))
        }
    }

    fun saveSelectedUserEmail(email: String) {
        if (email.isNotBlank()) {
            vault.putSecret(KEY_USER_EMAIL, email.trim())
        }
    }

    suspend fun ensureValidAccessToken(): Result<String> = withContext(Dispatchers.IO) {
        val current = vault.getSecret(KEY_ACCESS_TOKEN)
        val expiry = vault.getSecret(KEY_TOKEN_EXPIRY_MS)?.toLongOrNull() ?: 0L

        // Return current token if still valid for at least 60 seconds
        if (!current.isNullOrBlank() && System.currentTimeMillis() + 60_000L < expiry && !isReauthorizationRequired()) {
            return@withContext Result.success(current)
        }

        val refresh = vault.getSecret(KEY_REFRESH_TOKEN)
        val authCode = vault.getSecret(KEY_SERVER_AUTH_CODE)
        val webClientId = getGoogleWebClientId()

        // 1. Refresh using refresh_token if available
        if (!refresh.isNullOrBlank() && webClientId.isNotBlank()) {
            val form = FormBody.Builder()
                .add("client_id", webClientId)
                .add("refresh_token", refresh)
                .add("grant_type", "refresh_token")
                .build()
            val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
            try {
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val json = JSONObject(raw)
                        val newAccess = json.getString("access_token")
                        val expiresIn = json.optLong("expires_in", 3600L)
                        vault.putSecret(KEY_ACCESS_TOKEN, newAccess)
                        vault.putSecret(KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() + expiresIn * 1000L).toString())
                        vault.putSecret(KEY_AUTH_STATUS, STATUS_CONNECTED)
                        return@withContext Result.success(newAccess)
                    } else if (resp.code == 400 || resp.code == 401) {
                        if (raw.contains("invalid_grant", ignoreCase = true) || raw.contains("token has been expired or revoked", ignoreCase = true)) {
                            vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                            return@withContext Result.failure(
                                IllegalStateException("YouTube OAuth session expired or revoked (invalid_grant). Reauthorization required.")
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Token refresh network call failed: ${e.message}")
            }
        }

        // 2. Exchange serverAuthCode if available from offline authorization
        if (!authCode.isNullOrBlank() && webClientId.isNotBlank()) {
            val form = FormBody.Builder()
                .add("client_id", webClientId)
                .add("code", authCode)
                .add("grant_type", "authorization_code")
                .build()
            val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
            try {
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val json = JSONObject(raw)
                        val newAccess = json.getString("access_token")
                        val expiresIn = json.optLong("expires_in", 3600L)
                        vault.putSecret(KEY_ACCESS_TOKEN, newAccess)
                        vault.putSecret(KEY_TOKEN_EXPIRY_MS, (System.currentTimeMillis() + expiresIn * 1000L).toString())
                        json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                            vault.putSecret(KEY_REFRESH_TOKEN, it)
                        }
                        vault.deleteSecret(KEY_SERVER_AUTH_CODE)
                        vault.putSecret(KEY_AUTH_STATUS, STATUS_CONNECTED)
                        return@withContext Result.success(newAccess)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Server auth code exchange call failed: ${e.message}")
            }
        }

        // 3. Fallback to existing token if still present and not marked reauth
        if (!current.isNullOrBlank() && !isReauthorizationRequired()) {
            return@withContext Result.success(current)
        }

        Result.failure(
            IllegalStateException("YouTube account not connected. Please authorize your YouTube channel via Google OAuth.")
        )
    }

    fun disconnectAccount() {
        vault.deleteSecret(KEY_ACCESS_TOKEN)
        vault.deleteSecret(KEY_REFRESH_TOKEN)
        vault.deleteSecret(KEY_TOKEN_EXPIRY_MS)
        vault.deleteSecret(KEY_SERVER_AUTH_CODE)
        vault.deleteSecret(KEY_USER_EMAIL)
        vault.deleteSecret(KEY_GRANTED_SCOPES)
        vault.deleteSecret(KEY_PKCE_VERIFIER)
        vault.putSecret(KEY_AUTH_STATUS, STATUS_DISCONNECTED)
    }

    // ------------------------------------------------------------------------
    // Google Identity Services Authorization Request Builder
    // ------------------------------------------------------------------------

    fun buildAuthorizationRequest(webClientId: String, userEmail: String?): AuthorizationRequest {
        val requestedScopes = listOf(
            Scope(SCOPE_YOUTUBE_UPLOAD),
            Scope(SCOPE_YOUTUBE_FORCE_SSL),
            Scope(SCOPE_YT_ANALYTICS_READONLY)
        )
        val builder = AuthorizationRequest.builder()
            .setRequestedScopes(requestedScopes)
            .requestOfflineAccess(webClientId, false)

        val targetEmail = userEmail?.trim()?.ifEmpty { null } ?: getConnectedUserEmail()
        if (!targetEmail.isNullOrBlank()) {
            builder.setAccount(Account(targetEmail, "com.google"))
        }
        return builder.build()
    }

    // ------------------------------------------------------------------------
    // PUBLIC READ-ONLY ENDPOINTS (Independently powered by YouTube Data API Key)
    // ------------------------------------------------------------------------

    suspend fun fetchTrendingVideosPublic(
        regionCode: String = "US",
        apiKeyOverride: String? = null
    ): Result<List<LiveTrendSignal>> = withContext(Dispatchers.IO) {
        val effectiveKey = apiKeyOverride?.trim()?.ifEmpty { null }
            ?: getApiKey()
            ?: return@withContext Result.failure(
                IllegalStateException("YouTube Data API Key not configured. Enter your API key in API Key Center.")
            )

        val url = "https://www.googleapis.com/youtube/v3/videos?part=snippet,statistics&chart=mostPopular&regionCode=$regionCode&maxResults=12&key=$effectiveKey"
        val req = Request.Builder().url(url).get().build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube Trending API HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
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

    suspend fun fetchPublicChannel(
        channelId: String,
        apiKeyOverride: String? = null
    ): Result<YouTubeChannelSnapshot> = withContext(Dispatchers.IO) {
        val effectiveKey = apiKeyOverride?.trim()?.ifEmpty { null }
            ?: getApiKey()
            ?: return@withContext Result.failure(
                IllegalStateException("YouTube Data API Key not configured. Enter your API key in API Key Center.")
            )

        val url = "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics&id=$channelId&key=$effectiveKey"
        val req = Request.Builder().url(url).get().build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube Channels API HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                if (items.length() == 0) {
                    return@withContext Result.failure(IllegalStateException("No public YouTube channel found with ID $channelId"))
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

    suspend fun searchPublicVideos(
        query: String,
        maxResults: Int = 10,
        apiKeyOverride: String? = null
    ): Result<List<LiveTrendSignal>> = withContext(Dispatchers.IO) {
        val effectiveKey = apiKeyOverride?.trim()?.ifEmpty { null }
            ?: getApiKey()
            ?: return@withContext Result.failure(
                IllegalStateException("YouTube Data API Key not configured. Enter your API key in API Key Center.")
            )

        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&q=$encodedQuery&type=video&maxResults=$maxResults&key=$effectiveKey"
        val req = Request.Builder().url(url).get().build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(100)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube Search API HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                val list = (0 until items.length()).map { idx ->
                    val itm = items.getJSONObject(idx)
                    val idObj = itm.optJSONObject("id")
                    val videoId = idObj?.optString("videoId").orEmpty()
                    val snippet = itm.getJSONObject("snippet")
                    LiveTrendSignal(
                        title = snippet.optString("title"),
                        source = "YOUTUBE_SEARCH",
                        url = "https://youtube.com/watch?v=$videoId",
                        scoreHint = 85.0,
                        snippet = snippet.optString("description")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchPublicVideoComments(
        videoId: String,
        maxResults: Int = 20,
        apiKeyOverride: String? = null
    ): Result<List<YouTubeCommentFetched>> = withContext(Dispatchers.IO) {
        val effectiveKey = apiKeyOverride?.trim()?.ifEmpty { null }
            ?: getApiKey()
            ?: return@withContext Result.failure(
                IllegalStateException("YouTube Data API Key not configured. Enter your API key in API Key Center.")
            )

        val url = "https://www.googleapis.com/youtube/v3/commentThreads?part=snippet&videoId=$videoId&maxResults=$maxResults&key=$effectiveKey"
        val req = Request.Builder().url(url).get().build()
        try {
            http.newCall(req).execute().use { resp ->
                incrementQuota(1)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("YouTube Comments API HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                val list = (0 until items.length()).map { idx ->
                    val thread = items.getJSONObject(idx)
                    val top = thread.getJSONObject("snippet").getJSONObject("topLevelComment")
                    val cs = top.getJSONObject("snippet")
                    YouTubeCommentFetched(
                        commentId = top.getString("id"),
                        videoId = cs.optString("videoId", videoId),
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

    // ------------------------------------------------------------------------
    // PRIVATE OPERATIONS (Strictly require verified OAuth 2.0 Access Token)
    // ------------------------------------------------------------------------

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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) {
                        vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    }
                    return@withContext Result.failure(
                        IllegalStateException("YouTube channels API HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
                val items = JSONObject(raw).optJSONArray("items") ?: JSONArray()
                if (items.length() == 0) {
                    return@withContext Result.failure(
                        IllegalStateException("No YouTube channel found on this Google account. Create a channel manually in YouTube Studio first.")
                    )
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

    suspend fun createPlaylist(
        title: String,
        description: String,
        privacyStatus: String = "public"
    ): Result<String> = withContext(Dispatchers.IO) {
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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    return@withContext Result.failure(
                        IllegalStateException("Create playlist HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    val raw = resp.body?.string().orEmpty()
                    return@withContext Result.failure(
                        IllegalStateException("Upload init HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
                resp.header("Location")
                    ?: return@withContext Result.failure(IllegalStateException("Missing upload Location header"))
            }
            val putReq = Request.Builder()
                .url(uploadUrl)
                .put(mp4File.asRequestBody("video/mp4".toMediaType()))
                .build()
            http.newCall(putReq).execute().use { resp ->
                incrementQuota(1600)
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    return@withContext Result.failure(
                        IllegalStateException("Video upload HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    val raw = resp.body?.string().orEmpty()
                    return@withContext Result.failure(
                        IllegalStateException("Thumbnail upload HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    return@withContext Result.failure(
                        IllegalStateException("Analytics HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    return@withContext Result.failure(
                        IllegalStateException("Comments API HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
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
                if (!resp.isSuccessful) {
                    if (resp.code == 401) vault.putSecret(KEY_AUTH_STATUS, STATUS_REAUTHORIZATION_REQUIRED)
                    val raw = resp.body?.string().orEmpty()
                    return@withContext Result.failure(
                        IllegalStateException("Reply post HTTP ${resp.code}: ${parseGoogleErrorMessage(raw)}")
                    )
                }
                Result.success(Unit)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ------------------------------------------------------------------------
    // Helper & Backward-Compatibility
    // ------------------------------------------------------------------------

    private fun parseGoogleErrorMessage(rawJson: String): String {
        return try {
            val errObj = JSONObject(rawJson).optJSONObject("error")
            errObj?.optString("message")?.ifBlank { null } ?: rawJson.take(200)
        } catch (_: Exception) {
            rawJson.take(200)
        }
    }

    companion object {
        private const val TAG = "YouTubeApiClient"

        // Secret slots in CryptoVault
        const val KEY_API_KEY = "youtube_data_api_key"
        const val KEY_GOOGLE_WEB_CLIENT_ID = "googleWebClientId"
        const val KEY_ACCESS_TOKEN = "youtube_access_token"
        const val KEY_REFRESH_TOKEN = "youtube_refresh_token"
        const val KEY_TOKEN_EXPIRY_MS = "youtube_token_expiry_ms"
        const val KEY_SERVER_AUTH_CODE = "youtube_server_auth_code"
        const val KEY_USER_EMAIL = "youtube_user_email"
        const val KEY_AUTH_STATUS = "youtube_auth_status"
        const val KEY_GRANTED_SCOPES = "youtube_granted_scopes"
        const val KEY_QUOTA_USED = "youtube_quota_used_today"

        // Legacy slots preserved for backward compatibility
        const val KEY_PKCE_VERIFIER = "youtube_pkce_verifier"
        const val KEY_OAUTH_CLIENT_ID = "youtube_oauth_client_id"
        const val REDIRECT_URI = "com.aistudio.auraai.ytkmpq://oauth2redirect"

        // Auth statuses
        const val STATUS_CONNECTED = "CONNECTED"
        const val STATUS_DISCONNECTED = "DISCONNECTED"
        const val STATUS_REAUTHORIZATION_REQUIRED = "REAUTHORIZATION_REQUIRED"

        // Verified YouTube scopes
        const val SCOPE_YOUTUBE_UPLOAD = "https://www.googleapis.com/auth/youtube.upload"
        const val SCOPE_YOUTUBE_FORCE_SSL = "https://www.googleapis.com/auth/youtube.force-ssl"
        const val SCOPE_YT_ANALYTICS_READONLY = "https://www.googleapis.com/auth/yt-analytics.readonly"
    }
}
