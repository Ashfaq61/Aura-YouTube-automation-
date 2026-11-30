package com.example.data.remote

import com.example.core.CryptoVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class BackendHealthSnapshot(
    val reachable: Boolean,
    val status: String,
    val workerActive: Boolean,
    val queueDepth: Int,
    val capabilitiesSummary: String,
    val message: String
)

data class BackendJobSummary(
    val id: String,
    val type: String,
    val channelId: String,
    val status: String,
    val step: Int,
    val totalSteps: Int,
    val attempts: Int,
    val updatedAt: String,
    val summary: String
)

/**
 * Connects AURA AI Android Dashboard to the 24/7 Cloud Autonomous Worker & Playwright/FFmpeg Backend.
 * Stores backend URL & bearer token encrypted in CryptoVault.
 */
class BackendSyncClient(private val vault: CryptoVault) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun getConfiguredUrl(): String = vault.getSecret(SLOT_BACKEND_URL)?.trim().orEmpty().trimEnd('/')

    fun isConfigured(): Boolean = getConfiguredUrl().startsWith("http")

    fun saveBackendConfig(url: String, bearerToken: String) {
        if (url.isNotBlank()) vault.putSecret(SLOT_BACKEND_URL, url.trim().trimEnd('/'))
        if (bearerToken.isNotBlank()) vault.putSecret(SLOT_BACKEND_TOKEN, bearerToken.trim())
    }

    private fun authHeader(): String? {
        val token = vault.getSecret(SLOT_BACKEND_TOKEN)?.trim().orEmpty()
        return if (token.isNotBlank()) "Bearer $token" else null
    }

    suspend fun checkHealth(): BackendHealthSnapshot = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) {
            return@withContext BackendHealthSnapshot(
                reachable = false,
                status = "NOT_CONFIGURED",
                workerActive = false,
                queueDepth = 0,
                capabilitiesSummary = "Local Android Mode Only",
                message = "Configure your 24/7 Cloud Backend URL to offload continuous background autonomy."
            )
        }
        val reqBuilder = Request.Builder().url("$baseUrl/health").get()
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext BackendHealthSnapshot(false, "HTTP_${resp.code}", false, 0, "", "Backend error ${resp.code}")
                }
                val json = JSONObject(raw)
                val caps = json.optJSONObject("capabilities")
                val ffmpegOk = caps?.optJSONObject("ffmpeg")?.optBoolean("available") == true
                val playwrightOk = caps?.optJSONObject("playwright")?.optBoolean("available") == true
                val redisOk = caps?.optJSONObject("redis")?.optBoolean("available") == true
                val pgOk = caps?.optJSONObject("postgres")?.optBoolean("available") == true
                BackendHealthSnapshot(
                    reachable = true,
                    status = json.optString("status", "ok"),
                    workerActive = json.optBoolean("workerRunning", true),
                    queueDepth = json.optInt("queueDepth", 0),
                    capabilitiesSummary = "FFmpeg=$ffmpegOk • Playwright=$playwrightOk • Redis=$redisOk • Postgres=$pgOk",
                    message = "Connected to 24/7 AURA Backend (${json.optString("mode", "persistent-worker")})"
                )
            }
        } catch (e: Exception) {
            BackendHealthSnapshot(false, "UNREACHABLE", false, 0, "", e.localizedMessage ?: "Connection failed")
        }
    }

    suspend fun dispatchOperatorJob(directive: String, channelId: String): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
        val bodyJson = JSONObject()
            .put("type", "AUTONOMOUS_OPERATOR")
            .put("channelId", channelId)
            .put("payload", JSONObject().put("directive", directive))
        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/jobs")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Backend HTTP ${resp.code}: $raw"))
                val id = JSONObject(raw).optJSONObject("job")?.optString("id").orEmpty()
                Result.success(id.ifBlank { "queued" })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun dispatchAgencySpecialistJob(agentId: String, directive: String, channelId: String): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
        val bodyJson = JSONObject()
            .put("type", "AGENCY_SPECIALIST")
            .put("channelId", channelId)
            .put("payload", JSONObject().put("agentId", agentId).put("directive", directive))
        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/jobs")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Backend HTTP ${resp.code}: $raw"))
                val id = JSONObject(raw).optJSONObject("job")?.optString("id").orEmpty()
                Result.success(id.ifBlank { "queued" })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun dispatchBrowserAutomationTask(targetUrl: String, goal: String): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
        val bodyJson = JSONObject()
            .put("url", targetUrl)
            .put("goal", goal)
        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/browser/execute")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Playwright HTTP ${resp.code}: $raw"))
                Result.success(JSONObject(raw).optString("verificationSummary", raw.take(300)))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchJobs(): Result<List<BackendJobSummary>> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.success(emptyList())
        val reqBuilder = Request.Builder().url("$baseUrl/api/jobs").get()
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Jobs HTTP ${resp.code}"))
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("jobs") ?: JSONArray()
                val list = (0 until arr.length()).map { idx ->
                    val j = arr.getJSONObject(idx)
                    BackendJobSummary(
                        id = j.optString("id"),
                        type = j.optString("type"),
                        channelId = j.optString("channelId"),
                        status = j.optString("status"),
                        step = j.optInt("step"),
                        totalSteps = j.optInt("totalSteps", 10),
                        attempts = j.optInt("attempts"),
                        updatedAt = j.optString("updatedAt"),
                        summary = j.optString("resultSummary")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun runGitTests(): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/github/run-tests")
            .post("{}".toRequestBody("application/json".toMediaType()))
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) Result.failure(IllegalStateException("Tests failed HTTP ${resp.code}: $raw"))
                else Result.success(raw)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushViaBackendGit(commitMessage: String, featureBranch: String, remoteRepo: String, githubToken: String): Result<String> =
        withContext(Dispatchers.IO) {
            val baseUrl = getConfiguredUrl()
            if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
            val bodyJson = JSONObject()
                .put("commitMessage", commitMessage)
                .put("featureBranch", featureBranch)
                .put("remoteRepo", remoteRepo)
                .put("githubToken", githubToken)
            val reqBuilder = Request.Builder()
                .url("$baseUrl/api/github/push")
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            authHeader()?.let { reqBuilder.header("Authorization", it) }
            try {
                http.newCall(reqBuilder.build()).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) Result.failure(IllegalStateException("Backend git push HTTP ${resp.code}: $raw"))
                    else Result.success(raw)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun postSkillOsJson(path: String, payload: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        val reqBuilder = Request.Builder()
            .url("$baseUrl$cleanPath")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("raw", raw) }
                if (!resp.isSuccessful) {
                    Result.failure(IllegalStateException(json.optString("error", "HTTP ${resp.code}: $raw")))
                } else {
                    Result.success(json)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getSkillOsJson(path: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        val baseUrl = getConfiguredUrl()
        if (baseUrl.isBlank()) return@withContext Result.failure(IllegalStateException("Cloud Backend URL not configured"))
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        val reqBuilder = Request.Builder().url("$baseUrl$cleanPath").get()
        authHeader()?.let { reqBuilder.header("Authorization", it) }
        try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrElse { JSONObject().put("raw", raw) }
                if (!resp.isSuccessful) {
                    Result.failure(IllegalStateException(json.optString("error", "HTTP ${resp.code}: $raw")))
                } else {
                    Result.success(json)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val SLOT_BACKEND_URL = "aura_cloud_backend_url"
        const val SLOT_BACKEND_TOKEN = "aura_cloud_backend_token"
    }
}
