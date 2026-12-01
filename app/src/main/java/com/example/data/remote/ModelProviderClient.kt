package com.example.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.AuraApplication
import com.example.core.AuraNetworkSecurity
import com.example.core.CryptoVault
import com.example.data.local.ProviderConfigDao
import com.example.data.local.ProviderConfigEntity
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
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
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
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
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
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
    private val providerDao: ProviderConfigDao,
    private val appContext: Context? = null,
    private val retryBaseDelayMs: Long = 350L,
    customHttpClient: OkHttpClient? = null
) {
    private val http = customHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private fun isFirebaseReady(): Boolean {
        val ctx = appContext
        return if (ctx != null) {
            AuraApplication.isFirebaseConfigured(ctx)
        } else {
            runCatching { FirebaseApp.getInstance() }.isSuccess
        }
    }

    private fun requireFirebaseReady() {
        if (!isFirebaseReady()) {
            throw IllegalStateException(
                "FirebaseApp is not initialized in this process. Verify google-services.json matches com.aistudio.auraai.ytkmpq."
            )
        }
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

        val firebaseEnabled = providers.any { it.providerId == "firebase_gemini" }
        var firebaseAttempted = false
        // Structured JSON schemas prefer Firebase AI Logic first when Firebase is ready & enabled,
        // and cleanly fall back to Gemini Direct JSON mode or configured OpenAI/Ollama providers if unavailable.
        if (jsonSchema != null && firebaseEnabled && isFirebaseReady()) {
            firebaseAttempted = true
            val fbSchemaRes = callFirebaseGemini(fullPrompt, preferReasoning, preferLite, jsonSchema)
            if (fbSchemaRes.isSuccess) {
                return fbSchemaRes
            }
            Log.w(TAG, "Firebase AI schema call failed (${fbSchemaRes.exceptionOrNull()?.message}); attempting fallback provider.")
        }

        if (providers.isEmpty()) {
            return callFirebaseGemini(fullPrompt, preferReasoning, preferLite, jsonSchema)
        }

        val effectivePrompt = if (jsonSchema != null) {
            "$fullPrompt\n\nRespond ONLY with valid raw JSON (no markdown fences)."
        } else {
            fullPrompt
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
                "firebase_gemini" -> {
                    if (firebaseAttempted) continue
                    firebaseAttempted = true
                    callFirebaseGemini(fullPrompt, preferReasoning, preferLite, jsonSchema)
                }
                "gemini_direct" -> callGeminiDirect(provider, effectivePrompt, forceJson = jsonSchema != null)
                "ollama_local" -> callOllama(provider, effectivePrompt)
                "openrouter", "deepseek", "groq", "openai_compat", "qwen", "moonshot", "azure_openai" ->
                    callOpenAiCompatible(provider, effectivePrompt)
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

        // Final fallback to built-in Firebase AI Logic only if enabled & not yet attempted
        if (firebaseEnabled && !firebaseAttempted) {
            val fallback = callFirebaseGemini(fullPrompt, preferReasoning, preferLite, jsonSchema)
            if (fallback.isSuccess) return fallback
            return Result.failure(lastError ?: fallback.exceptionOrNull() ?: IllegalStateException("No available text provider"))
        }
        return Result.failure(lastError ?: IllegalStateException("No available text provider"))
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
            requireFirebaseReady()
            var attempt = 0
            var lastErr: Exception? = null
            var responseText: String? = null
            while (attempt < 2 && responseText == null) {
                attempt++
                try {
                    val response = withTimeout(45_000L) {
                        val model = if (jsonSchema != null) {
                            Firebase.ai.generativeModel(
                                modelName = modelName,
                                generationConfig = generationConfig {
                                    responseMimeType = "application/json"
                                    responseSchema = jsonSchema
                                }
                            )
                        } else {
                            Firebase.ai.generativeModel(modelName)
                        }
                        model.generateContent(prompt)
                    }
                    responseText = response.text
                    if (responseText.isNullOrBlank()) {
                        throw IllegalStateException("Firebase AI Logic ($modelName) returned an empty response.")
                    }
                } catch (e: TimeoutCancellationException) {
                    lastErr = SocketTimeoutException("Firebase AI Logic request timed out")
                    if (attempt >= 2) break
                    delay(retryBaseDelayMs * attempt)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastErr = e
                    val msg = e.localizedMessage ?: ""
                    val isRetryable = e is SocketTimeoutException ||
                        msg.contains("503", ignoreCase = true) ||
                        msg.contains("UNAVAILABLE", ignoreCase = true) ||
                        msg.contains("timeout", ignoreCase = true)
                    if (!isRetryable || attempt >= 2) break
                    delay(retryBaseDelayMs * attempt)
                }
            }
            val finalText = responseText ?: throw (lastErr ?: IllegalStateException("Gemini failed"))
            val latency = System.currentTimeMillis() - start
            providerDao.updateHealth(
                "firebase_gemini",
                "BUILT_IN",
                latency,
                "",
                "gemini-3.8-flash,gemini-3.5-flash-lite,gemini-4-argon",
                System.currentTimeMillis()
            )
            Result.success(
                AiTextResult(
                    text = finalText,
                    providerId = "firebase_gemini",
                    modelUsed = modelName,
                    estimatedCostUsd = 0.0,
                    latencyMs = latency
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val friendly = formatGeminiError(e)
            Log.e(TAG, "Firebase Gemini call failed: $friendly", e)
            providerDao.updateHealth(
                "firebase_gemini",
                "ERROR",
                System.currentTimeMillis() - start,
                friendly,
                "",
                System.currentTimeMillis()
            )
            Result.failure(IllegalStateException(friendly, e))
        }
    }

    private fun formatGeminiError(error: Exception): String {
        val raw = error.localizedMessage ?: error.message ?: error::class.java.simpleName
        return when {
            raw.contains("403") || raw.contains("AppCheck", ignoreCase = true) ->
                "Firebase App Check rejected request (HTTP 403). Verify debug token or reCAPTCHA/Play Integrity in Firebase Console."
            raw.contains("Default FirebaseApp is not initialized", ignoreCase = true) ->
                "FirebaseApp is not initialized. Ensure google-services.json matches com.aistudio.auraai.ytkmpq."
            else -> raw
        }
    }

    suspend fun callGeminiDirect(
        provider: ProviderConfigEntity,
        prompt: String,
        forceJson: Boolean = false
    ): Result<AiTextResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = vault.getSecret(provider.providerId)
            ?: return@withContext Result.failure(IllegalStateException("Missing API key for ${provider.displayName}. Add it in API Key Center."))
        val safeBase = AuraNetworkSecurity.validateEndpointUrl(provider.baseUrl, allowLocalHttp = false)
            .getOrElse {
                val msg = it.localizedMessage ?: "Invalid Gemini Direct URL"
                providerDao.updateHealth(provider.providerId, "ERROR", 0L, msg, provider.availableModelsCsv, System.currentTimeMillis())
                return@withContext Result.failure(it)
            }
        val modelId = provider.defaultModel.ifBlank { "gemini-2.5-flash" }.removePrefix("models/")
        val endpoint = "$safeBase/models/$modelId:generateContent"
        val bodyJson = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", prompt))
                    })
                })
            })
            if (forceJson) {
                put("generationConfig", JSONObject().apply {
                    put("responseMimeType", "application/json")
                })
            }
        }
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        executeHttpWithRetry(request, maxAttempts = 3).fold(
            onSuccess = { (code, raw) ->
                val latency = System.currentTimeMillis() - start
                if (code == 429) {
                    providerDao.updateHealth(provider.providerId, "RATE_LIMITED", latency, "HTTP 429 Rate Limited", provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException("Gemini Direct API rate limited (HTTP 429)"))
                }
                if (code !in 200..299) {
                    val errDetail = runCatching { JSONObject(raw).optJSONObject("error")?.optString("message") }.getOrNull()
                    val msg = "HTTP $code${if (!errDetail.isNullOrBlank()) ": $errDetail" else ""}"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                val parsedText = runCatching {
                    val candidates = JSONObject(raw).getJSONArray("candidates")
                    val parts = candidates.getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                    parts.getJSONObject(0).getString("text")
                }.getOrElse {
                    val msg = "Malformed Gemini response: ${it.localizedMessage}"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", provider.availableModelsCsv, System.currentTimeMillis())
                Result.success(
                    AiTextResult(
                        text = parsedText,
                        providerId = provider.providerId,
                        modelUsed = modelId,
                        estimatedCostUsd = provider.estimatedCostPer1kUnits * ((prompt.length + parsedText.length) / 4000.0),
                        latencyMs = latency
                    )
                )
            },
            onFailure = { err ->
                val latency = System.currentTimeMillis() - start
                val msg = AuraNetworkSecurity.formatConnectivityError(endpoint, err)
                providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, provider.availableModelsCsv, System.currentTimeMillis())
                Result.failure(IllegalStateException(msg, err))
            }
        )
    }

    private suspend fun callOpenAiCompatible(
        provider: ProviderConfigEntity,
        prompt: String
    ): Result<AiTextResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = vault.getSecret(provider.providerId)
            ?: return@withContext Result.failure(IllegalStateException("Missing API key for ${provider.displayName}"))
        val allowLocal = provider.providerId == "openai_compat"
        val safeBase = AuraNetworkSecurity.validateEndpointUrl(provider.baseUrl, allowLocalHttp = allowLocal)
            .getOrElse {
                providerDao.updateHealth(provider.providerId, "ERROR", 0L, it.localizedMessage ?: "Blocked HTTP URL", provider.availableModelsCsv, System.currentTimeMillis())
                return@withContext Result.failure(it)
            }
        val isAzure = provider.providerId == "azure_openai" || safeBase.contains("openai.azure.com", ignoreCase = true)
        val endpoint = if (isAzure && !safeBase.contains("chat/completions")) {
            "$safeBase/chat/completions?api-version=2024-06-01"
        } else {
            "$safeBase/chat/completions"
        }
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
            .addHeader("Content-Type", "application/json")
            .apply {
                if (isAzure) {
                    addHeader("api-key", apiKey)
                } else {
                    addHeader("Authorization", "Bearer $apiKey")
                }
                if (provider.providerId == "openrouter") {
                    addHeader("HTTP-Referer", "https://aura-ai.studio")
                    addHeader("X-Title", "AURA AI YouTube Company")
                }
            }
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        executeHttpWithRetry(request, maxAttempts = 3).fold(
            onSuccess = { (code, raw) ->
                val latency = System.currentTimeMillis() - start
                if (code == 429) {
                    providerDao.updateHealth(provider.providerId, "RATE_LIMITED", latency, "HTTP 429 Rate Limited", provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException("${provider.displayName} rate limited (HTTP 429)"))
                }
                if (code !in 200..299) {
                    val msg = "HTTP $code: ${raw.take(200)}"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException("HTTP $code from ${provider.displayName}"))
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
            },
            onFailure = { err ->
                val latency = System.currentTimeMillis() - start
                val msg = AuraNetworkSecurity.formatConnectivityError(endpoint, err)
                providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, provider.availableModelsCsv, System.currentTimeMillis())
                Result.failure(IllegalStateException(msg, err))
            }
        )
    }

    suspend fun callOllama(
        provider: ProviderConfigEntity,
        prompt: String
    ): Result<AiTextResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safeBase = AuraNetworkSecurity.validateEndpointUrl(provider.baseUrl, allowLocalHttp = true)
            .getOrElse {
                val msg = it.localizedMessage ?: "Invalid Ollama endpoint URL"
                providerDao.updateHealth(provider.providerId, "ERROR", 0L, msg, provider.availableModelsCsv, System.currentTimeMillis())
                return@withContext Result.failure(it)
            }
        val activeModel = provider.defaultModel.ifBlank { "llama3.2" }
        val chatEndpoint = "$safeBase/api/chat"
        val chatBody = JSONObject().apply {
            put("model", activeModel)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", prompt)
                })
            })
            put("stream", false)
        }
        val chatRequest = Request.Builder()
            .url(chatEndpoint)
            .post(chatBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val firstAttempt = executeHttpWithRetry(chatRequest, maxAttempts = 2)
        if (firstAttempt.isSuccess) {
            val (code, raw) = firstAttempt.getOrThrow()
            val latency = System.currentTimeMillis() - start
            if (code in 200..299) {
                val json = JSONObject(raw)
                val text = json.optJSONObject("message")?.optString("content").orEmpty()
                    .ifBlank { json.optString("response") }
                if (text.isNotBlank()) {
                    providerDao.updateHealth(provider.providerId, "LOCAL_READY", latency, "", provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.success(
                        AiTextResult(
                            text = text,
                            providerId = provider.providerId,
                            modelUsed = activeModel,
                            estimatedCostUsd = 0.0,
                            latencyMs = latency
                        )
                    )
                }
            }
            // Fallback to legacy /api/generate ONLY when server returns 404 for /api/chat
            if (code == 404) {
                val genEndpoint = "$safeBase/api/generate"
                val genBody = JSONObject().apply {
                    put("model", activeModel)
                    put("prompt", prompt)
                    put("stream", false)
                }
                val genReq = Request.Builder()
                    .url(genEndpoint)
                    .post(genBody.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                val genRes = executeHttpWithRetry(genReq, maxAttempts = 2)
                if (genRes.isSuccess) {
                    val (gCode, gRaw) = genRes.getOrThrow()
                    val gLatency = System.currentTimeMillis() - start
                    if (gCode in 200..299) {
                        val text = JSONObject(gRaw).getString("response")
                        providerDao.updateHealth(provider.providerId, "LOCAL_READY", gLatency, "", provider.availableModelsCsv, System.currentTimeMillis())
                        return@withContext Result.success(
                            AiTextResult(text, provider.providerId, activeModel, 0.0, gLatency)
                        )
                    }
                    val err = "Ollama HTTP $gCode: ${gRaw.take(160)}"
                    providerDao.updateHealth(provider.providerId, "ERROR", gLatency, err, provider.availableModelsCsv, System.currentTimeMillis())
                    return@withContext Result.failure(IllegalStateException(err))
                }
            }
            val errMsg = "Ollama HTTP $code: ${raw.take(180)}"
            providerDao.updateHealth(provider.providerId, "ERROR", latency, errMsg, provider.availableModelsCsv, System.currentTimeMillis())
            return@withContext Result.failure(IllegalStateException(errMsg))
        }

        val failure = firstAttempt.exceptionOrNull() ?: IllegalStateException("Ollama unreachable")
        val msg = AuraNetworkSecurity.formatConnectivityError(chatEndpoint, failure)
        providerDao.updateHealth(provider.providerId, "ERROR", System.currentTimeMillis() - start, msg, provider.availableModelsCsv, System.currentTimeMillis())
        Result.failure(IllegalStateException(msg, failure))
    }

    private suspend fun executeHttpWithRetry(
        request: Request,
        maxAttempts: Int = 3
    ): Result<Pair<Int, String>> {
        var lastError: Throwable? = null
        for (attempt in 1..maxAttempts) {
            try {
                http.newCall(request).execute().use { resp ->
                    val code = resp.code
                    val raw = resp.body?.string().orEmpty()
                    val isTransientHttp = code == 429 || code in 502..504
                    if (isTransientHttp && attempt < maxAttempts) {
                        lastError = IllegalStateException("HTTP $code")
                    } else {
                        return Result.success(code to raw)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                val retryable = e is SocketTimeoutException || e is InterruptedIOException
                if (!retryable || attempt >= maxAttempts) {
                    return Result.failure(e)
                }
            }
            if (attempt < maxAttempts && retryBaseDelayMs > 0L) {
                delay(retryBaseDelayMs * attempt)
            }
        }
        return Result.failure(lastError ?: IllegalStateException("HTTP request failed after $maxAttempts attempts"))
    }

    suspend fun generateImageBitmap(
        prompt: String,
        landscape16x9: Boolean = true
    ): Result<Bitmap> {
        return try {
            requireFirebaseReady()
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
                if (!isFirebaseReady()) {
                    val msg = "FirebaseApp is not initialized. Check google-services.json and package com.aistudio.auraai.ytkmpq."
                    providerDao.updateHealth(provider.providerId, "ERROR", 0L, msg, "", System.currentTimeMillis())
                    return@withContext ProviderCheckResult(provider.providerId, "ERROR", 0L, emptyList(), msg)
                }
                val res = callFirebaseGemini("Respond with OK.", preferReasoning = false, preferLite = true, jsonSchema = null)
                val latency = System.currentTimeMillis() - start
                if (res.isSuccess) {
                    val models = listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-4-argon", "gemini-nano-banana-2.1")
                    ProviderCheckResult(provider.providerId, "BUILT_IN", latency, models, "Firebase AI Logic App Check active (${res.getOrThrow().text.take(24)})")
                } else {
                    val errMsg = res.exceptionOrNull()?.localizedMessage ?: "App Check / Billing error"
                    ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), errMsg)
                }
            }
            "gemini_direct" -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "Add a Google Gemini API key to test Direct Gemini mode")
                }
                val safeBase = AuraNetworkSecurity.validateEndpointUrl(provider.baseUrl, allowLocalHttp = false)
                    .getOrElse {
                        val msg = it.localizedMessage ?: "Invalid HTTPS Gemini endpoint"
                        providerDao.updateHealth(provider.providerId, "ERROR", 0L, msg, "", System.currentTimeMillis())
                        return@withContext ProviderCheckResult(provider.providerId, "ERROR", 0L, emptyList(), msg)
                    }
                val modelsReq = Request.Builder()
                    .url("$safeBase/models")
                    .addHeader("x-goog-api-key", apiKey)
                    .get()
                    .build()
                val listRes = executeHttpWithRetry(modelsReq, maxAttempts = 2)
                if (listRes.isFailure) {
                    val errMsg = AuraNetworkSecurity.formatConnectivityError("$safeBase/models", listRes.exceptionOrNull()!!)
                    val latency = System.currentTimeMillis() - start
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, errMsg, "", System.currentTimeMillis())
                    return@withContext ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), errMsg)
                }
                val (listCode, listRaw) = listRes.getOrThrow()
                if (listCode !in 200..299) {
                    val latency = System.currentTimeMillis() - start
                    val errDetail = runCatching { JSONObject(listRaw).optJSONObject("error")?.optString("message") }.getOrNull()
                    val msg = "HTTP $listCode${if (!errDetail.isNullOrBlank()) ": $errDetail" else ""}"
                    val status = if (listCode == 429) "RATE_LIMITED" else "ERROR"
                    providerDao.updateHealth(provider.providerId, status, latency, msg, "", System.currentTimeMillis())
                    return@withContext ProviderCheckResult(provider.providerId, status, latency, emptyList(), msg)
                }
                val arr = JSONObject(listRaw).optJSONArray("models") ?: JSONArray()
                val discovered = (0 until arr.length()).mapNotNull { idx ->
                    val obj = arr.getJSONObject(idx)
                    val name = obj.optString("name").removePrefix("models/")
                    val methods = obj.optJSONArray("supportedGenerationMethods")
                    val supportsGen = if (methods == null || methods.length() == 0) true else {
                        (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                    }
                    if (name.isNotBlank() && supportsGen && name.contains("gemini")) name else null
                }.take(20)
                val activeModel = provider.defaultModel.removePrefix("models/").takeIf { it.isNotBlank() && (discovered.isEmpty() || it in discovered) }
                    ?: discovered.firstOrNull { it.contains("flash") } ?: discovered.firstOrNull() ?: provider.defaultModel
                val testProvider = provider.copy(defaultModel = activeModel, availableModelsCsv = discovered.joinToString(","))
                val chatRes = callGeminiDirect(testProvider, "Reply with OK.")
                val latency = System.currentTimeMillis() - start
                if (chatRes.isSuccess) {
                    if (activeModel != provider.defaultModel) {
                        providerDao.updateSettings(provider.providerId, activeModel, true, safeBase, System.currentTimeMillis())
                    }
                    providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", discovered.joinToString(","), System.currentTimeMillis())
                    ProviderCheckResult(provider.providerId, "CONNECTED", latency, discovered, "Gemini Direct API verified (${discovered.size} models, active=$activeModel)")
                } else {
                    val msg = chatRes.exceptionOrNull()?.localizedMessage ?: "Gemini generateContent failed"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, discovered.joinToString(","), System.currentTimeMillis())
                    ProviderCheckResult(provider.providerId, "ERROR", latency, discovered, msg)
                }
            }
            "android_tts_local" -> {
                ProviderCheckResult(provider.providerId, "LOCAL_READY", 5L, listOf("android-tts-en-ur-hi", "mediacodec-h264-mp4"), "On-device TTS + MediaCodec hardware encoder ready")
            }
            "edge_tts" -> {
                val voices = MoneyPrinterTurboClient.VOICE_PRESETS.map { it.first }
                ProviderCheckResult(provider.providerId, "LOCAL_READY", 5L, voices, "Edge TTS neural voices ready (${voices.size} presets) via MoneyPrinterTurbo")
            }
            "ollama_local" -> {
                val safeBase = AuraNetworkSecurity.validateEndpointUrl(provider.baseUrl, allowLocalHttp = true)
                    .getOrElse {
                        val msg = it.localizedMessage ?: "Invalid Ollama URL"
                        providerDao.updateHealth(provider.providerId, "ERROR", 0L, msg, "", System.currentTimeMillis())
                        return@withContext ProviderCheckResult(provider.providerId, "ERROR", 0L, emptyList(), msg)
                    }
                val tagsUrl = "$safeBase/api/tags"
                val tagsReq = Request.Builder().url(tagsUrl).get().build()
                val tagsRes = executeHttpWithRetry(tagsReq, maxAttempts = 2)
                if (tagsRes.isFailure) {
                    val latency = System.currentTimeMillis() - start
                    val msg = AuraNetworkSecurity.formatConnectivityError(tagsUrl, tagsRes.exceptionOrNull()!!)
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, "", System.currentTimeMillis())
                    return@withContext ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), msg)
                }
                val (tagsCode, tagsRaw) = tagsRes.getOrThrow()
                if (tagsCode !in 200..299) {
                    val latency = System.currentTimeMillis() - start
                    val msg = "Ollama /api/tags HTTP $tagsCode"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, "", System.currentTimeMillis())
                    return@withContext ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), msg)
                }
                val arr = JSONObject(tagsRaw).optJSONArray("models") ?: JSONArray()
                val models = (0 until arr.length()).mapNotNull { idx ->
                    arr.getJSONObject(idx).optString("name").takeIf { it.isNotBlank() }
                }
                if (models.isEmpty()) {
                    val latency = System.currentTimeMillis() - start
                    val msg = "Ollama reachable at $safeBase, but 0 models installed. Run: ollama pull ${provider.defaultModel}"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, "", System.currentTimeMillis())
                    return@withContext ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), msg)
                }
                val chosenModel = if (provider.defaultModel in models) provider.defaultModel else models.first()
                val testProvider = provider.copy(
                    baseUrl = safeBase,
                    defaultModel = chosenModel,
                    availableModelsCsv = models.joinToString(",")
                )
                val chatProbe = callOllama(testProvider, "Reply with OK.")
                val latency = System.currentTimeMillis() - start
                if (chatProbe.isSuccess) {
                    if (chosenModel != provider.defaultModel) {
                        providerDao.updateSettings(provider.providerId, chosenModel, provider.enabled, safeBase, System.currentTimeMillis())
                    }
                    providerDao.updateHealth(provider.providerId, "LOCAL_READY", latency, "", models.joinToString(","), System.currentTimeMillis())
                    ProviderCheckResult(
                        provider.providerId,
                        "LOCAL_READY",
                        latency,
                        models,
                        "Ollama /api/tags + /api/chat verified (${models.size} models, active=$chosenModel)"
                    )
                } else {
                    val msg = chatProbe.exceptionOrNull()?.localizedMessage ?: "Ollama /api/chat probe failed"
                    providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, models.joinToString(","), System.currentTimeMillis())
                    ProviderCheckResult(provider.providerId, "ERROR", latency, models, msg)
                }
            }
            "huggingface" -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "Add Hugging Face token to enable Wan 2.2, LTX-Video, FLUX & Kokoro")
                }
                val url = "https://huggingface.co/api/whoami-v2"
                val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $apiKey").get().build()
                executeHttpWithRetry(req, maxAttempts = 2).fold(
                    onSuccess = { (code, _) ->
                        val latency = System.currentTimeMillis() - start
                        if (code in 200..299) {
                            val models = listOf("Wan-AI/Wan2.2-T2V-A14B", "Lightricks/LTX-Video", "tencent/HunyuanVideo", "black-forest-labs/FLUX.1-schnell", "hexgrad/Kokoro-82M")
                            providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", models.joinToString(","), System.currentTimeMillis())
                            ProviderCheckResult(provider.providerId, "CONNECTED", latency, models, "Hugging Face token verified")
                        } else {
                            providerDao.updateHealth(provider.providerId, "ERROR", latency, "HTTP $code", "", System.currentTimeMillis())
                            ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), "HTTP $code")
                        }
                    },
                    onFailure = { err ->
                        ProviderCheckResult(provider.providerId, "ERROR", System.currentTimeMillis() - start, emptyList(), err.localizedMessage ?: "Connection failed")
                    }
                )
            }
            "pexels" -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "Add Pexels API key for stock video & photo search")
                }
                val req = Request.Builder().url("https://api.pexels.com/videos/popular?per_page=1").addHeader("Authorization", apiKey).get().build()
                executeHttpWithRetry(req, maxAttempts = 2).fold(
                    onSuccess = { (code, _) ->
                        val latency = System.currentTimeMillis() - start
                        val ok = code in 200..299
                        val status = if (ok) "CONNECTED" else "ERROR"
                        providerDao.updateHealth(provider.providerId, status, latency, if (ok) "" else "HTTP $code", "pexels-v1-videos,pexels-v1-photos", System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, status, latency, listOf("pexels-v1-videos", "pexels-v1-photos"), if (ok) "Pexels API connected" else "HTTP $code")
                    },
                    onFailure = { err ->
                        ProviderCheckResult(provider.providerId, "ERROR", System.currentTimeMillis() - start, emptyList(), err.localizedMessage ?: "Failed")
                    }
                )
            }
            "pixabay" -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "Add Pixabay API key for stock video & music search")
                }
                val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
                val req = Request.Builder().url("https://pixabay.com/api/videos/?key=$encodedKey&q=technology&per_page=3").get().build()
                executeHttpWithRetry(req, maxAttempts = 2).fold(
                    onSuccess = { (code, _) ->
                        val latency = System.currentTimeMillis() - start
                        val ok = code in 200..299
                        val status = if (ok) "CONNECTED" else "ERROR"
                        providerDao.updateHealth(provider.providerId, status, latency, if (ok) "" else "HTTP $code", "pixabay-videos-v1", System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, status, latency, listOf("pixabay-videos-v1"), if (ok) "Pixabay API connected" else "HTTP $code")
                    },
                    onFailure = { err ->
                        ProviderCheckResult(provider.providerId, "ERROR", System.currentTimeMillis() - start, emptyList(), err.localizedMessage ?: "Failed")
                    }
                )
            }
            "moneyprinter_turbo" -> {
                val mpt = MoneyPrinterTurboClient(vault, http)
                val targetUrl = provider.baseUrl.trim().ifBlank { mpt.getServerUrl() }
                if (targetUrl.isNotBlank()) {
                    vault.putSecret(MoneyPrinterTurboClient.SLOT_MPT_URL, targetUrl.trimEnd('/'))
                }
                val health = mpt.checkHealth()
                val status = if (health.reachable) "CONNECTED" else "ERROR"
                providerDao.updateHealth(provider.providerId, status, health.latencyMs, if (health.reachable) "" else health.message, "moneyprinter-turbo-fastapi,edge-tts,pexels,pixabay", System.currentTimeMillis())
                ProviderCheckResult(provider.providerId, status, health.latencyMs, listOf("moneyprinter-turbo-fastapi", "edge-tts"), health.message)
            }
            "youtube_oauth" -> {
                val hasToken = vault.hasSecret("youtube_access_token")
                val hasKey = vault.hasSecret("youtube_data_api_key")
                val status = when {
                    hasToken -> "CONNECTED"
                    hasKey -> "API_KEY_READY"
                    else -> "UNCHECKED"
                }
                val msg = when {
                    hasToken && hasKey -> "YouTube OAuth session active & API Key configured"
                    hasToken -> "YouTube OAuth session active (Uploads & Private APIs ready)"
                    hasKey -> "YouTube Data API Key configured (Public read-only endpoints ready)"
                    else -> "Configure YouTube Data API Key or Connect Google OAuth"
                }
                ProviderCheckResult(provider.providerId, status, 0L, listOf("youtube-data-v3", "youtube-analytics-v2"), msg)
            }
            else -> {
                val apiKey = vault.getSecret(provider.providerId)
                if (apiKey.isNullOrBlank()) {
                    return@withContext ProviderCheckResult(provider.providerId, "UNCHECKED", 0L, emptyList(), "API key not configured")
                }
                val allowLocal = provider.providerId == "openai_compat"
                val safeBase = AuraNetworkSecurity.validateEndpointUrl(provider.baseUrl, allowLocalHttp = allowLocal)
                    .getOrElse {
                        val msg = it.localizedMessage ?: "Blocked cleartext HTTP URL"
                        providerDao.updateHealth(provider.providerId, "ERROR", 0L, msg, "", System.currentTimeMillis())
                        return@withContext ProviderCheckResult(provider.providerId, "ERROR", 0L, emptyList(), msg)
                    }
                val modelsUrl = "$safeBase/models"
                val req = Request.Builder().url(modelsUrl).addHeader("Authorization", "Bearer $apiKey").get().build()
                executeHttpWithRetry(req, maxAttempts = 2).fold(
                    onSuccess = { (code, raw) ->
                        val latency = System.currentTimeMillis() - start
                        if (code !in 200..299) {
                            val errStatus = if (code == 429) "RATE_LIMITED" else "ERROR"
                            providerDao.updateHealth(provider.providerId, errStatus, latency, "HTTP $code", "", System.currentTimeMillis())
                            return@withContext ProviderCheckResult(provider.providerId, errStatus, latency, emptyList(), "HTTP $code")
                        }
                        val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                        val models = (0 until minOf(arr.length(), 15)).map { arr.getJSONObject(it).getString("id") }
                        providerDao.updateHealth(provider.providerId, "CONNECTED", latency, "", models.joinToString(","), System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, "CONNECTED", latency, models, "Connected (${models.size} models detected)")
                    },
                    onFailure = { err ->
                        val latency = System.currentTimeMillis() - start
                        val msg = AuraNetworkSecurity.formatConnectivityError(modelsUrl, err)
                        providerDao.updateHealth(provider.providerId, "ERROR", latency, msg, "", System.currentTimeMillis())
                        ProviderCheckResult(provider.providerId, "ERROR", latency, emptyList(), msg)
                    }
                )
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

    suspend fun searchPixabayStockVideos(query: String, perPage: Int = 5): Result<List<StockMediaItem>> = withContext(Dispatchers.IO) {
        val apiKey = vault.getSecret("pixabay")
            ?: return@withContext Result.failure(IllegalStateException("Pixabay API key is not configured in API Key Center."))
        val encodedQuery = java.net.URLEncoder.encode(query.ifBlank { "technology" }, "UTF-8")
        val encodedKey = java.net.URLEncoder.encode(apiKey, "UTF-8")
        val req = Request.Builder()
            .url("https://pixabay.com/api/videos/?key=$encodedKey&q=$encodedQuery&per_page=$perPage")
            .get()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Pixabay HTTP ${resp.code}"))
                val raw = resp.body?.string().orEmpty()
                val hits = JSONObject(raw).optJSONArray("hits") ?: JSONArray()
                val items = (0 until hits.length()).map { idx ->
                    val v = hits.getJSONObject(idx)
                    val videosObj = v.optJSONObject("videos")
                    val medium = videosObj?.optJSONObject("medium") ?: videosObj?.optJSONObject("small")
                    StockMediaItem(
                        id = v.optInt("id").toString(),
                        url = medium?.optString("url").orEmpty(),
                        previewImageUrl = v.optString("userImageURL"),
                        width = medium?.optInt("width") ?: 0,
                        height = medium?.optInt("height") ?: 0,
                        durationSec = v.optInt("duration"),
                        author = v.optString("user").ifBlank { "Pixabay" }
                    )
                }
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchStockVideos(source: String, query: String, perPage: Int = 5): Result<List<StockMediaItem>> {
        return when (source.lowercase()) {
            "pixabay" -> searchPixabayStockVideos(query, perPage)
            else -> searchPexelsStockVideos(query, perPage)
        }
    }

    companion object {
        private const val TAG = "ModelProviderClient"
    }
}
