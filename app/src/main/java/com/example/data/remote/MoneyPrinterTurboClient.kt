package com.example.data.remote

import com.example.core.AuraNetworkSecurity
import com.example.core.CryptoVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class MptHealthResult(
    val configured: Boolean,
    val reachable: Boolean,
    val status: String,
    val message: String,
    val latencyMs: Long = 0L
)

data class MptSubtitleStyle(
    val enabled: Boolean = true,
    val position: String = "bottom", // top | center | bottom
    val fontSize: Int = 56,
    val textForeColor: String = "#FFFFFF",
    val strokeColor: String = "#000000",
    val strokeWidth: Double = 1.5,
    val fontName: String = "STHeitiMedium.ttc"
)

data class MptVideoRequest(
    val videoSubject: String,
    val videoScript: String = "",
    val videoTerms: String = "",
    val videoAspect: String = "9:16", // 9:16 | 16:9 | 1:1
    val videoConcatMode: String = "random",
    val videoClipDuration: Int = 4,
    val videoCount: Int = 1,
    val videoSource: String = "pexels", // pexels | pixabay | local
    val videoLanguage: String = "en",
    val voiceName: String = "en-US-AndrewMultilingualNeural",
    val voiceVolume: Double = 1.0,
    val bgmType: String = "random", // random | custom | none
    val bgmFile: String = "",
    val bgmVolume: Double = 0.2,
    val subtitleStyle: MptSubtitleStyle = MptSubtitleStyle(),
    val customMaterials: List<String> = emptyList()
)

data class MptTaskStatus(
    val taskId: String,
    val state: Int, // 1 = processing, 4 = completed, -1 = failed
    val progress: Int,
    val videos: List<String>,
    val combinedVideos: List<String>,
    val script: String = "",
    val terms: List<String> = emptyList(),
    val errorMessage: String = ""
) {
    val isCompleted: Boolean get() = state == 4 || (progress >= 100 && videos.isNotEmpty())
    val isFailed: Boolean get() = state == -1
}

/**
 * Production REST client for harry0703/MoneyPrinterTurbo (MIT License).
 * Connects cleanly to a Docker / remote MoneyPrinterTurbo FastAPI backend over HTTPS or local/LAN HTTP.
 * Never executes Python locally inside Android and never fabricates render progress or results.
 */
class MoneyPrinterTurboClient(
    private val vault: CryptoVault,
    customHttpClient: OkHttpClient? = null
) {
    private val http = customHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    fun getServerUrl(): String = vault.getSecret(SLOT_MPT_URL)?.trim().orEmpty().trimEnd('/')

    fun getApiKey(): String = vault.getSecret(SLOT_MPT_API_KEY)?.trim().orEmpty()

    fun isConfigured(): Boolean = getServerUrl().startsWith("http", ignoreCase = true)

    fun saveConfig(serverUrl: String, apiKey: String): Result<String> {
        val cleanUrl = serverUrl.trim().trimEnd('/')
        if (cleanUrl.isBlank()) {
            vault.deleteSecret(SLOT_MPT_URL)
            if (apiKey.isBlank()) vault.deleteSecret(SLOT_MPT_API_KEY)
            return Result.success("")
        }
        val validated = AuraNetworkSecurity.validateEndpointUrl(cleanUrl, allowLocalHttp = true)
            .getOrElse { return Result.failure(it) }
        vault.putSecret(SLOT_MPT_URL, validated)
        if (apiKey.isNotBlank()) {
            vault.putSecret(SLOT_MPT_API_KEY, apiKey.trim())
        }
        return Result.success(validated)
    }

    private fun Request.Builder.applyMptAuth(): Request.Builder {
        val key = getApiKey()
        if (key.isNotBlank()) {
            header("x-api-key", key)
            header("Authorization", "Bearer $key")
        }
        return this
    }

    suspend fun checkHealth(): MptHealthResult = withContext(Dispatchers.IO) {
        val url = getServerUrl()
        if (url.isBlank()) {
            return@withContext MptHealthResult(
                configured = false,
                reachable = false,
                status = "NOT_CONFIGURED",
                message = "MoneyPrinterTurbo URL not set. Configure Docker/LAN URL (e.g. http://10.0.2.2:8080) or HTTPS host."
            )
        }
        val safeBase = AuraNetworkSecurity.validateEndpointUrl(url, allowLocalHttp = true).getOrElse {
            return@withContext MptHealthResult(
                configured = true,
                reachable = false,
                status = "INVALID_URL",
                message = it.localizedMessage ?: "Blocked endpoint URL"
            )
        }
        val start = System.currentTimeMillis()
        val req = Request.Builder().url("$safeBase/ping").applyMptAuth().get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    MptHealthResult(
                        configured = true,
                        reachable = true,
                        status = "CONNECTED",
                        message = "MoneyPrinterTurbo reachable at $safeBase (${latency}ms)",
                        latencyMs = latency
                    )
                } else {
                    MptHealthResult(
                        configured = true,
                        reachable = false,
                        status = "HTTP_${resp.code}",
                        message = "MoneyPrinterTurbo returned HTTP ${resp.code}: ${raw.take(140)}",
                        latencyMs = latency
                    )
                }
            }
        } catch (e: Exception) {
            MptHealthResult(
                configured = true,
                reachable = false,
                status = "OFFLINE",
                message = AuraNetworkSecurity.formatConnectivityError("$safeBase/ping", e),
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    suspend fun generateScript(videoSubject: String, videoLanguage: String = "en"): Result<String> =
        withContext(Dispatchers.IO) {
            val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
            val body = JSONObject().apply {
                put("video_subject", videoSubject)
                put("video_language", videoLanguage)
            }
            val req = Request.Builder()
                .url("$base/api/v1/scripts")
                .applyMptAuth()
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("MPT script error HTTP ${resp.code}: ${raw.take(200)}"))
                    }
                    val json = JSONObject(raw)
                    val script = json.optJSONObject("data")?.optString("video_script").orEmpty()
                        .ifBlank { json.optString("video_script") }
                    if (script.isBlank()) {
                        Result.failure(IllegalStateException("MoneyPrinterTurbo returned empty script"))
                    } else {
                        Result.success(script)
                    }
                }
            } catch (e: Exception) {
                Result.failure(IllegalStateException(AuraNetworkSecurity.formatConnectivityError("$base/api/v1/scripts", e), e))
            }
        }

    suspend fun generateSearchTerms(videoSubject: String, videoScript: String, amount: Int = 5): Result<List<String>> =
        withContext(Dispatchers.IO) {
            val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
            val body = JSONObject().apply {
                put("video_subject", videoSubject)
                put("video_script", videoScript)
                put("amount", amount.coerceIn(1, 10))
            }
            val req = Request.Builder()
                .url("$base/api/v1/terms")
                .applyMptAuth()
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("MPT terms error HTTP ${resp.code}"))
                    }
                    val json = JSONObject(raw)
                    val arr = json.optJSONObject("data")?.optJSONArray("video_terms")
                        ?: json.optJSONArray("video_terms")
                        ?: JSONArray()
                    val terms = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                    Result.success(terms)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun listBgmTracks(): Result<List<String>> = withContext(Dispatchers.IO) {
        val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
        val req = Request.Builder().url("$base/api/v1/musics").applyMptAuth().get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("MPT musics HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                val arr = json.optJSONObject("data")?.optJSONArray("files")
                    ?: json.optJSONArray("files")
                    ?: JSONArray()
                val tracks = (0 until arr.length()).mapNotNull { idx ->
                    val item = arr.opt(idx)
                    when (item) {
                        is JSONObject -> item.optString("name").ifBlank { item.optString("file") }
                        else -> item?.toString()
                    }?.takeIf { it.isNotBlank() }
                }
                Result.success(tracks)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun uploadCustomAsset(file: File, fieldName: String = "file"): Result<String> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext Result.failure(IllegalArgumentException("Local media file does not exist"))
        val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(fieldName, file.name, file.asRequestBody("application/octet-stream".toMediaType()))
            .build()
        val req = Request.Builder()
            .url("$base/api/v1/upload")
            .applyMptAuth()
            .post(body)
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Upload HTTP ${resp.code}: ${raw.take(180)}"))
                }
                val json = JSONObject(raw)
                val path = json.optJSONObject("data")?.optString("file").orEmpty()
                    .ifBlank { json.optString("file") }
                Result.success(path)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun submitVideoTask(requestSpec: MptVideoRequest): Result<String> = withContext(Dispatchers.IO) {
        val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
        val payload = buildVideoPayloadJson(requestSpec)
        val req = Request.Builder()
            .url("$base/api/v1/videos")
            .applyMptAuth()
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("MoneyPrinterTurbo HTTP ${resp.code}: ${raw.take(220)}"))
                }
                val json = JSONObject(raw)
                val taskId = json.optJSONObject("data")?.optString("task_id").orEmpty()
                    .ifBlank { json.optString("task_id") }
                if (taskId.isBlank()) {
                    Result.failure(IllegalStateException("MoneyPrinterTurbo did not return a task_id"))
                } else {
                    Result.success(taskId)
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(AuraNetworkSecurity.formatConnectivityError("$base/api/v1/videos", e), e))
        }
    }

    suspend fun getTaskStatus(taskId: String): Result<MptTaskStatus> = withContext(Dispatchers.IO) {
        val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
        val req = Request.Builder()
            .url("$base/api/v1/tasks/$taskId")
            .applyMptAuth()
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("MPT task poll HTTP ${resp.code}: ${raw.take(180)}"))
                }
                val root = JSONObject(raw)
                val data = root.optJSONObject("data") ?: root
                val videosArr = data.optJSONArray("videos") ?: JSONArray()
                val combinedArr = data.optJSONArray("combined_videos") ?: JSONArray()
                val termsArr = data.optJSONArray("terms") ?: JSONArray()

                val videos = (0 until videosArr.length()).mapNotNull {
                    resolveDownloadUrl(base, videosArr.optString(it))
                }
                val combined = (0 until combinedArr.length()).mapNotNull {
                    resolveDownloadUrl(base, combinedArr.optString(it))
                }
                val terms = (0 until termsArr.length()).mapNotNull { termsArr.optString(it).takeIf { s -> s.isNotBlank() } }

                Result.success(
                    MptTaskStatus(
                        taskId = taskId,
                        state = data.optInt("state", 1),
                        progress = data.optInt("progress", 0).coerceIn(0, 100),
                        videos = videos,
                        combinedVideos = combined,
                        script = data.optString("script"),
                        terms = terms,
                        errorMessage = data.optString("error")
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(AuraNetworkSecurity.formatConnectivityError("$base/api/v1/tasks/$taskId", e), e))
        }
    }

    suspend fun downloadRenderedVideo(videoUrl: String, destFile: File): Result<Pair<File, String>> =
        withContext(Dispatchers.IO) {
            val base = validateReadyUrl().getOrElse { return@withContext Result.failure(it) }
            val resolved = resolveDownloadUrl(base, videoUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Blank video download URL"))
            AuraNetworkSecurity.validateEndpointUrl(resolved, allowLocalHttp = true)
                .getOrElse { return@withContext Result.failure(it) }
            destFile.parentFile?.mkdirs()
            val req = Request.Builder().url(resolved).applyMptAuth().get().build()
            try {
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Video download HTTP ${resp.code}"))
                    }
                    val digest = MessageDigest.getInstance("SHA-256")
                    resp.body?.byteStream()?.use { input ->
                        FileOutputStream(destFile).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                digest.update(buf, 0, n)
                            }
                        }
                    } ?: return@withContext Result.failure(IllegalStateException("Empty video download body"))
                    if (!destFile.exists() || destFile.length() == 0L) {
                        return@withContext Result.failure(IllegalStateException("Downloaded MP4 is 0 bytes"))
                    }
                    val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    Result.success(destFile to sha256)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun buildVideoPayloadJson(spec: MptVideoRequest): JSONObject {
        return JSONObject().apply {
            put("video_subject", spec.videoSubject)
            if (spec.videoScript.isNotBlank()) put("video_script", spec.videoScript)
            if (spec.videoTerms.isNotBlank()) put("video_terms", spec.videoTerms)
            put("video_aspect", spec.videoAspect)
            put("video_concat_mode", spec.videoConcatMode)
            put("video_clip_duration", spec.videoClipDuration.coerceIn(2, 10))
            put("video_count", spec.videoCount.coerceIn(1, 5))
            put("video_source", spec.videoSource)
            put("video_language", spec.videoLanguage)
            put("voice_name", spec.voiceName)
            put("voice_volume", spec.voiceVolume)
            put("bgm_type", spec.bgmType)
            if (spec.bgmFile.isNotBlank()) put("bgm_file", spec.bgmFile)
            put("bgm_volume", spec.bgmVolume)
            put("subtitle_enabled", spec.subtitleStyle.enabled)
            put("subtitle_position", spec.subtitleStyle.position)
            put("font_name", spec.subtitleStyle.fontName)
            put("font_size", spec.subtitleStyle.fontSize)
            put("text_fore_color", spec.subtitleStyle.textForeColor)
            put("stroke_color", spec.subtitleStyle.strokeColor)
            put("stroke_width", spec.subtitleStyle.strokeWidth)
            if (spec.customMaterials.isNotEmpty()) {
                put("video_materials", JSONArray().apply {
                    spec.customMaterials.forEach { url ->
                        put(JSONObject().put("provider", "local").put("url", url))
                    }
                })
            }
        }
    }

    private fun resolveDownloadUrl(baseUrl: String, raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        return if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            clean
        } else {
            val sep = if (clean.startsWith("/")) "" else "/"
            "$baseUrl$sep$clean"
        }
    }

    private fun validateReadyUrl(): Result<String> {
        val url = getServerUrl()
        if (url.isBlank()) {
            return Result.failure(IllegalStateException("MoneyPrinterTurbo backend URL not configured."))
        }
        return AuraNetworkSecurity.validateEndpointUrl(url, allowLocalHttp = true)
    }

    companion object {
        const val SLOT_MPT_URL = "moneyprinter_server_url"
        const val SLOT_MPT_API_KEY = "moneyprinter_api_key"

        val VOICE_PRESETS = listOf(
            "en-US-AndrewMultilingualNeural" to "Edge TTS EN (Andrew Multilingual • Free)",
            "en-US-AvaMultilingualNeural" to "Edge TTS EN (Ava Multilingual • Free)",
            "ur-PK-AsadNeural" to "Edge TTS Urdu (Asad • Free)",
            "ur-PK-UzmaNeural" to "Edge TTS Urdu (Uzma • Free)",
            "hi-IN-MadhurNeural" to "Edge TTS Hindi (Madhur • Free)",
            "ar-SA-HamedNeural" to "Edge TTS Arabic (Hamed • Free)"
        )
    }
}
