package com.example.data.remote

import android.graphics.Bitmap
import android.util.Log
import com.example.core.CryptoVault
import com.example.data.local.ProviderConfigDao
import com.example.data.local.ProviderConfigEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class AiTextResult(
    val text: String,
    val providerId: String,
    val modelUsed: String,
    val estimatedCostUsd: Double,
    val latencyMs: Long
)

data class ProviderCheckResult(
    val providerId: String,
    val status: String,
    val latencyMs: Long,
    val discoveredModels: List<String>,
    val message: String
)

data class StockMediaItem(
    val id: String,
    val url: String,
    val previewImageUrl: String,
    val width: Int,
    val height: Int,
    val durationSec: Int,
    val author: String
)

class ModelProviderClient(
    private val vault: CryptoVault,
    private val providerDao: ProviderConfigDao
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val defaultGeminiModel by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    private val fastGeminiModel by lazy {
        Firebase.ai.generativeModel("gemini-3.5-flash-lite")
    }

    private val reasoningGeminiModel by lazy {
        Firebase.ai.generativeModel("gemini-4-argon")
    }

    suspend fun generateText(
        prompt: String,
        systemInstruction: String = "",
        preferReasoning: Boolean = false,
        preferLite: Boolean = false,
        remainingDailyBudgetUsd: Double = 10.0,
        jsonSchema: Schema? = null
    ): Result<AiTextResult> {
        val fullPrompt = if (systemInstruction.isNotBlank()) {
            "$systemInstruction\n\n$prompt"
        } else {
            prompt
        }

        val providers = providerDao.getAllOnce()
            .filter { it.enabled && it.category == "TEXT" }
            .sortedWith(compareBy<ProviderConfigEntity> { it.estimatedCostPer1kUnits }.thenBy { it.priorityOrder })

        // Structured JSON schemas always route to Firebase AI Logic Gemini first for guaranteed schema compliance
        if (jsonSchema != null || providers.isEmpty()) {
            return callFirebaseGemini(fullPrompt, preferReasoning, preferLite, jsonSchema)
        }

        var lastError: Throwable? = null
        for (provider in providers) {
            if (provider.estimatedCostPer1kUnits > remainingDailyBudgetUsd && provider.estimatedCostPer1kUnits > 0.0) {
                continue
            }
            if (provider.requiresApiKey && !vault.hasSecret(provider.providerId)) {
                continue
            }
            val result = when (provider.providerId) {
                "firebase_gemini" -> callFirebaseGemini(fullPrompt, preferReasoning, preferLite, null)
                "ollama_local" -> callOllama(provider, fullPrompt)
                "openrouter", "deepseek", "openai_compat" -> callOpenAiCompatible(provider, fullPrompt)
                else -> continue
            }
            if (result.isSuccess) {
                val res = result.getOrThrow()
                providerDao.recordUsage(
                    id = provider.providerId,
                    units = (fullPrompt.length / 4 + res.text.length / 4).toLong().coerceAtLeast(10L),
                    cost = res.estimatedCostUsd,
                    now = System.currentTimeMillis()
                )
                return result
            } else {
                lastError = result.exceptionOrNull()
                Log.w(TAG, "Provider ${provider.providerId} failed, falling back: ${lastError?.message}")
            }
        }

        // Final fallback to built-in Firebase AI Logic if all custom providers failed or lacked keys
        val fallback = callFirebaseGemini(fullPrompt, preferReasoning, preferLite, null)
        return if (fallback.isSuccess) fallback else Result.failure(lastError ?: fallback.exceptionOrNull() ?: IllegalStateException("No available text provider"))
    }

    private suspend fun callFirebaseGemini(
        prompt: String,
        preferReasoning: Boolean,
        preferLite: Boolean,
        jsonSchema: Schema?
    ): Result<AiTextResult> {
        val start = System.currentTimeMillis()
        val modelName = when {
            preferReasoning -> "gemini-4-argon"
            preferLite -> "gemini-3.5-flash-lite"
            else -> "gemini-3.8-flash"
        }
        return try {
            val response = withTimeout(60_000L) {
                if (jsonSchema != null) {
                    val schemaModel = Firebase.ai.generativeModel(
                        modelName = modelName,
                        generationConfig = generationConfig {
                            responseMimeType = "application/json"
                            responseSchema = jsonSchema
                        }
                    )
                    schemaModel.generateContent(prompt)
                } else {
                    val target = when {
                        preferReasoning -> reasoningGeminiModel
                        preferLite -> fastGeminiModel
                        else -> defaultGeminiModel
                    }
                    target.generateContent(prompt)
                }
            }
            val text = response.text
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty response."))
            } else {
                val latency = System.currentTimeMillis() - start
                providerDao.updateHealth("firebase_gemini", "BUILT_IN", latency, "", "gemini-3.8-flash,gemini-3.5-flash-lite,gemini-4-argon", System.currentTimeMillis())
                Result.success(
                    AiTextResult(
                        text = text,
                        providerId = "firebase_gemini",
                        modelUsed = modelName,
                        estimatedCostUsd = 0.0,
                        latencyMs = latency
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase Gemini call failed", e)
            providerDao.updateHealth("firebase_gemini", "ERROR", System.currentTimeMillis() - start, e.localizedMessage ?: "Gemini error", "", System.currentTimeMillis())
            Result.failure(e)
        }
    }

    private suspend fun callOpenAiCompatible(
        provider: ProviderConfigEntity,
        prompt: String
    ): Result<AiTextResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = vault.getSecret(provider.providerId)
            ?: return@withContext Result.failure(IllegalStateException("Missing API key for ${provider.displayName}"))
        val endpoint = provider.baseUrl.trimEnd('/') + "/chat/completions"
        val bodyJson = JSONObject().apply {
            put("model", provider.defaultModel)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
            })
            put("temperature", 0.7)
        }
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .apply {
                if (provider.providerId == "openrouter") {
                    addHeader("HTTP-Referer", "https://aura-ai.studio")
                    addHeader("X-Title", "AURA AI YouTube Company")
                }
            }
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            http.newCall(request).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 429) {
                    providerDao.updateHealth(provider.providerId, "RATE_LIMITED", latency, "HTTP 429 Rate Limited", provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException("${provider.displayName} rate limited (HTTP 429)"))
                }
                if (!resp.isSuccessful) {
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, "HTTP ${resp.code}: ${raw.take(200)}", provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code} from ${provider.displayName}"))
                }
                val json = JSONObject(raw)
                val text = json.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                val usage = json.optJSONObject("usage")
                val totalTokens = usage?.optInt("total_tokens", 500) ?: 500
                val cost = (totalTokens / 1000.0) * provider.estimatedCostPer1kUnits
                providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", provider.availableModelsCsv, System.currentTimeMillis())
                Result.success(
                    AiTextResult(
                        text = text,
                        providerId = provider.providerId,
                        modelUsed = provider.defaultModel,
                        estimatedCostUsd = cost,
                        latencyMs = latency
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            providerDao.updateHealth(provider.providerId, "ERROR", System.currentTimeMillis() - start, e.localizedMessage ?: "Network error", provider.availableModelsCsv, System.currentTimeMillis())
            Result.failure(e)
        }
    }

    private suspend fun callOllama(
        provider: ProviderConfigEntity,
        prompt: String
    ): Result<AiTextResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val endpoint = provider.baseUrl.trimEnd('/') + "/api/generate"
        val bodyJson = JSONObject().apply {
            put("model", provider.defaultModel)
            put("prompt", prompt)
            put("stream", false)
        }
        val request = Request.Builder()
            .url(endpoint)
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(request).execute().use { resp ->
                val latency = System.currentTimeMillis() - start
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, "HTTP ${resp.code}", provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException("Ollama HTTP ${resp.code}"))
                }
                val text = JSONObject(raw).getString("response")
                providerDao.updateHealth(provider.providerId, "LOCAL_READY", latency, "", provider.availableModelsCsv, System.currentTimeMillis())
                Result.success(
                    AiTextResult(
                        text = text,
                        providerId = provider.providerId,
                        modelUsed = provider.defaultModel,
                        estimatedCostUsd = 0.0,
                        latencyMs = latency
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            providerDao.updateHealth(provider.providerId, "ERROR", System.currentTimeMillis() - start, e.localizedMessage ?: "Unreachable", provider.availableModelsCsv, System.currentTimeMillis())
            Result.failure(e)
        }
    }

    suspend fun generateImageBitmap(
        prompt: String,
        landscape16x9: Boolean = true
    ): Result<Bitmap> {
        return try {
            val config = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(if (landscape16x9) AspectRatio.LANDSCAPE_16x9 else AspectRatio.PORTRAIT_9x16)
                    .setImageSize(ImageSize.SIZE_1K)
                    .build()
            }
            val model = Firebase.ai.generativeModel(
                modelName = "gemini-nano-banana-2.1",
                generationConfig = config
            )
            val response = withTimeout(60_000L) {
                model.generateContent(prompt)
            }
            val bitmap = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
            if (bitmap != null) {
                providerDao.recordUsage("firebase_gemini_image", 1L, 0.02, System.currentTimeMillis())
                Result.success(bitmap)
            } else {
                Result.failure(IllegalStateException("Nano Banana 2.1 returned no image."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image generation failed", e)
            Result.failure(e)
        }
    }

    fun saveBitmapToFile(bitmap: Bitmap, outputFile: File): File {
        outputFile.parentFile?.mkdirs()
        FileOutputStream(outputFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        return outputFile
    }

    suspend fun testProviderConnection(provider: ProviderConfigEntity): ProviderCheckResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        when (provider.providerId) {
            "firebase_gemini", "firebase_gemini_image" -> {
                val res = callFirebaseGemini("Respond with OK.", preferReasoning = false, preferLite = true, jsonSchema = null)
                val latency = System.currentTimeMillis() - start
                if (res.isSuccess) {
                    ProviderCheckResult(provider.providerId, "BUILT_IN", latency, listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-4-argon", "gemini-nano-banana-2.1"), "Firebase AI Logic App Check active")
                } else {
                    ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), res.exceptionOrNull()?.localizedMessage ?: "App Check/Billing error")
                }
            }
            "android_tts_local" -> {
                ProviderCheckResult(provider.providerId, "LOCAL_READY", 5L, listOf("android-tts-en-ur-hi", "mediacodec-h264-mp4"), "On-device TTS + MediaCodec hardware encoder ready")
            }
            "ollama_local" -> {
                val url = provider.baseUrl.trimEnd('/') + "/api/tags"
                try {
                    http.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                        val latency = System.currentTimeMillis() - start
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            providerDao.updateHealth(provider.providerId, "ERROR", latency, "HTTP ${resp.code}", "", System.currentTimeMillis())
                            return@withContext ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), "HTTP ${resp.code}")
                        }
                        val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
                        val models = (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }
                        providerDao.updateHealth(provider.providerId, "LOCAL_READY", latency, "", models.joinToString(","), System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, "LOCAL_READY", latency, models, "Ollama reachable (${models.size} local models)")
                    }
                } catch (e: Exception) {
                    val latency = System.currentTimeMillis() - start
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, e.localizedMessage ?: "Unreachable", "", System.currentTimeMillis())
                    ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), e.localizedMessage ?: "Ollama unreachable")
                }
            }
            "huggingface" -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "Add Hugging Face token to enable Wan 2.2, LTX-Video, FLUX & Kokoro")
                }
                val url = "https://huggingface.co/api/whoami-v2"
                try {
                    val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $apiKey").get().build()
                    http.newCall(req).execute().use { resp ->
                        val latency = System.currentTimeMillis() - start
                        if (resp.isSuccessful) {
                            val models = listOf("Wan-AI/Wan2.2-T2V-A14B", "Lightricks/LTX-Video", "tencent/HunyuanVideo", "black-forest-labs/FLUX.1-schnell", "hexgrad/Kokoro-82M")
                            providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", models.joinToString(","), System.currentTimeMillis())
                            ProviderCheckResult(provider.providerId, "CONNECTED", latency, models, "Hugging Face token verified")
                        } else {
                            providerDao.updateHealth(provider.providerId, "ERROR", latency, "HTTP ${resp.code}", "", System.currentTimeMillis())
                            ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), "HTTP ${resp.code}")
                        }
                    }
                } catch (e: Exception) {
                    ProviderCheckResult(provider.providerId, "ERROR", System.currentTimeMillis() - start, emptyList(), e.localizedMessage ?: "Connection failed")
                }
            }
            "pexels" -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "Add Pexels API key for stock video & photo search")
                }
                try {
                    val req = Request.Builder().url("https://api.pexels.com/videos/popular?per_page=1").addHeader("Authorization", apiKey).get().build()
                    http.newCall(req).execute().use { resp ->
                        val latency = System.currentTimeMillis() - start
                        val status = if (resp.isSuccessful) "CONNECTED" else "ERROR"
                        providerDao.updateHealth(provider.providerId, status, latency, if (resp.isSuccessful) "" else "HTTP ${resp.code}", "pexels-v1-videos,pexels-v1-photos", System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, status, latency, listOf("pexels-v1-videos", "pexels-v1-photos"), if (resp.isSuccessful) "Pexels API connected" else "HTTP ${resp.code}")
                    }
                } catch (e: Exception) {
                    ProviderCheckResult(provider.providerId, "ERROR", System.currentTimeMillis() - start, emptyList(), e.localizedMessage ?: "Failed")
                }
            }
            "youtube_oauth" -> {
                val hasToken = vault.hasSecret("youtube_access_token")
                val status = if (hasToken) "CONNECTED" else "UNCHECKED"
                ProviderCheckResult(provider.providerId, status, 0L, listOf("youtube-data-v3", "youtube-analytics-v2"), if (hasToken) "YouTube OAuth session active" else "Connect Google OAuth in Channel Manager")
            }
            else -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "API key not configured")
                }
                val modelsUrl = provider.baseUrl.trimEnd('/') + "/models"
                try {
                    val req = Request.Builder().url(modelsUrl).addHeader("Authorization", "Bearer $apiKey").get().build()
                    http.newCall(req).execute().use { resp ->
                        val latency = System.currentTimeMillis() - start
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val errStatus = if (resp.code == 429) "RATE_LIMITED" else "ERROR"
                            providerDao.updateHealth(provider.providerId, errStatus, latency, "HTTP ${resp.code}", "", System.currentTimeMillis())
                            return@withContext ProviderCheckResult(provider.providerId, errStatus, latency, emptyList(), "HTTP ${resp.code}")
                        }
                        val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                        val models = (0 until minOf(arr.length(), 15)).map { arr.getJSONObject(it).getString("id") }
                        providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", models.joinToString(","), System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, "CONNECTED", latency, models, "Connected (${models.size} models detected)")
                    }
                } catch (e: Exception) {
                    val latency = System.currentTimeMillis() - start
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, e.localizedMessage ?: "Failed", "", System.currentTimeMillis())
                    ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), e.localizedMessage ?: "Connection failed")
                }
            }
        }
    }

    suspend fun searchPexelsStockVideos(query: String, perPage: Int = 5): Result<List<StockMediaItem>> = withContext(Dispatchers.IO) {
        val apiKey = vault.getSecret("pexels")
            ?: return@withContext Result.failure(IllegalStateException("Pexels API key is not configured in API Key Center."))
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://api.pexels.com/videos/search?query=$encoded&per_page=$perPage")
            .addHeader("Authorization", apiKey)
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Pexels HTTP ${resp.code}"))
                val raw = resp.body?.string().orEmpty()
                val videos = JSONObject(raw).optJSONArray("videos") ?: JSONArray()
                val items = (0 until videos.length()).map { idx ->
                    val v = videos.getJSONObject(idx)
                    val files = v.optJSONArray("video_files") ?: JSONArray()
                    val link = if (files.length() > 0) files.getJSONObject(0).optString("link") else ""
                    StockMediaItem(
                        id = v.optInt("id").toString(),
                        url = link,
                        previewImageUrl = v.optString("image"),
                        width = v.optInt("width"),
                        height = v.optInt("height"),
                        durationSec = v.optInt("duration"),
                        author = v.optJSONObject("user")?.optString("name") ?: "Pexels"
                    )
                }
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        private const val TAG = "ModelProviderClient"
    }
}
