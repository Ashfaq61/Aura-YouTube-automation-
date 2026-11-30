package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.example.core.CryptoVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.zip.InflaterInputStream

data class DriveFolderItem(
    val id: String,
    val name: String,
    val modifiedTime: String
)

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val md5Checksum: String,
    val modifiedTime: String,
    val webViewLink: String
) {
    val isVideo: Boolean
        get() = mimeType.startsWith("video/") ||
            name.endsWith(".mp4", ignoreCase = true) ||
            name.endsWith(".mov", ignoreCase = true) ||
            name.endsWith(".mkv", ignoreCase = true) ||
            name.endsWith(".webm", ignoreCase = true)

    val isPdf: Boolean
        get() = mimeType == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)
}

data class DownloadedDriveFile(
    val file: File,
    val sizeBytes: Long,
    val sha256: String,
    val resumed: Boolean
)

/**
 * Module 58: Official Google Drive OAuth 2.0 PKCE client, folder/file browser,
 * on-device PDF link extractor (supporting plain & FlateDecode compressed streams),
 * and resumable HTTP downloader with SHA-256 integrity checks.
 */
class GoogleDriveClient(private val vault: CryptoVault) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun isConnected(): Boolean = !vault.getSecret(KEY_ACCESS_TOKEN).isNullOrBlank()

    fun launchDriveOAuthPkceFlow(context: Context, oauthClientIdOverride: String = ""): Result<Unit> {
        val clientId = oauthClientIdOverride.trim()
            .ifBlank { vault.getSecret(KEY_OAUTH_CLIENT_ID).orEmpty() }
            .ifBlank { vault.getSecret(YouTubeApiClient.KEY_OAUTH_CLIENT_ID).orEmpty() }
        if (clientId.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your Google OAuth Client ID in API Key Center first."))
        }
        val verifierBytes = ByteArray(32)
        SecureRandom().nextBytes(verifierBytes)
        val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        vault.putSecret(KEY_PKCE_VERIFIER, codeVerifier)
        vault.putSecret(KEY_OAUTH_CLIENT_ID, clientId)

        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth")
            .buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", YouTubeApiClient.REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", "https://www.googleapis.com/auth/drive.readonly")
            .appendQueryParameter("code_challenge", codeChallenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("access_type", "offline")
            .appendQueryParameter("prompt", "consent")
            .appendQueryParameter("state", OAUTH_STATE)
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
            ?: return@withContext Result.failure(IllegalStateException(uri.getQueryParameter("error") ?: "No Drive authorization code returned"))
        val verifier = vault.getSecret(KEY_PKCE_VERIFIER)
            ?: return@withContext Result.failure(IllegalStateException("Missing Drive PKCE verifier"))
        val clientId = vault.getSecret(KEY_OAUTH_CLIENT_ID)
            ?: return@withContext Result.failure(IllegalStateException("Missing OAuth Client ID"))

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", YouTubeApiClient.REDIRECT_URI)
            .build()

        val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Drive token exchange failed HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                val token = json.getString("access_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                vault.putSecretWithExpiry(KEY_ACCESS_TOKEN, token, expiresIn * 1000L)
                json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                    vault.putSecret(KEY_REFRESH_TOKEN, it)
                }
                Result.success("Google Drive OAuth 2.0 connected")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun ensureValidAccessToken(): Result<String> = withContext(Dispatchers.IO) {
        val current = vault.getSecret(KEY_ACCESS_TOKEN)
        if (!current.isNullOrBlank() && !vault.isSecretExpired(KEY_ACCESS_TOKEN)) {
            return@withContext Result.success(current)
        }
        val refresh = vault.getSecret(KEY_REFRESH_TOKEN)
            ?: return@withContext if (!current.isNullOrBlank()) Result.success(current) else Result.failure(IllegalStateException("Google Drive not connected via OAuth"))
        val clientId = vault.getSecret(KEY_OAUTH_CLIENT_ID)
            ?: return@withContext Result.failure(IllegalStateException("Missing Drive OAuth Client ID"))

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .build()
        val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Drive refresh HTTP ${resp.code}"))
                val json = JSONObject(raw)
                val newAccess = json.getString("access_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                vault.putSecretWithExpiry(KEY_ACCESS_TOKEN, newAccess, expiresIn * 1000L)
                Result.success(newAccess)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnect() {
        vault.revokeAllMatchingPrefix("gdrive_")
    }

    suspend fun listFolders(): Result<List<DriveFolderItem>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val q = URLEncoder.encode("mimeType='application/vnd.google-apps.folder' and trashed=false", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name,modifiedTime)&pageSize=50&orderBy=modifiedTime%20desc"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Drive folders HTTP ${resp.code}"))
                val arr = JSONObject(raw).optJSONArray("files") ?: JSONArray()
                val folders = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    DriveFolderItem(
                        id = o.optString("id"),
                        name = o.optString("name", "Untitled Folder"),
                        modifiedTime = o.optString("modifiedTime")
                    )
                }
                Result.success(folders)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listMediaAndPdfs(folderId: String? = null): Result<List<DriveFileItem>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val baseQ = "(mimeType contains 'video/' or mimeType='application/pdf' or name contains '.mp4' or name contains '.mov' or name contains '.pdf') and trashed=false"
        val fullQ = if (!folderId.isNullOrBlank()) "'$folderId' in parents and $baseQ" else baseQ
        val encodedQ = URLEncoder.encode(fullQ, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&fields=files(id,name,mimeType,size,md5Checksum,modifiedTime,webViewLink)&pageSize=80&orderBy=modifiedTime%20desc"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Drive files HTTP ${resp.code}"))
                val arr = JSONObject(raw).optJSONArray("files") ?: JSONArray()
                val items = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    DriveFileItem(
                        id = o.optString("id"),
                        name = o.optString("name", "file"),
                        mimeType = o.optString("mimeType"),
                        sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                        md5Checksum = o.optString("md5Checksum"),
                        modifiedTime = o.optString("modifiedTime"),
                        webViewLink = o.optString("webViewLink")
                    )
                }
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadDriveFile(
        driveFileId: String,
        destFile: File
    ): Result<DownloadedDriveFile> {
        val token = ensureValidAccessToken().getOrElse { return Result.failure(it) }
        val url = "https://www.googleapis.com/drive/v3/files/$driveFileId?alt=media"
        return downloadFileResumable(url, destFile, bearerToken = token)
    }

    suspend fun readPdfLinksFromDriveFile(pdfFileId: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val url = "https://www.googleapis.com/drive/v3/files/$pdfFileId?alt=media"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Drive PDF download HTTP ${resp.code}"))
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                Result.success(extractLinksFromPdfBytes(bytes))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Pure on-device PDF URL & Drive link extractor.
     * Parses both uncompressed PDF content and /FlateDecode compressed streams.
     */
    fun extractLinksFromPdfBytes(pdfBytes: ByteArray): List<String> {
        if (pdfBytes.isEmpty()) return emptyList()
        val collectedText = StringBuilder()
        val rawLatin = String(pdfBytes, Charsets.ISO_8859_1)
        collectedText.append(rawLatin).append('\n')

        // Inflate /FlateDecode streams cleanly when present
        var searchFrom = 0
        while (searchFrom < rawLatin.length) {
            val streamTagIdx = rawLatin.indexOf("stream", searchFrom)
            if (streamTagIdx < 0) break
            var dataStart = streamTagIdx + "stream".length
            if (dataStart < rawLatin.length && rawLatin[dataStart] == '\r') dataStart++
            if (dataStart < rawLatin.length && rawLatin[dataStart] == '\n') dataStart++
            val endStreamIdx = rawLatin.indexOf("endstream", dataStart)
            if (endStreamIdx <= dataStart) break
            val slice = pdfBytes.copyOfRange(dataStart, endStreamIdx)
            runCatching {
                InflaterInputStream(ByteArrayInputStream(slice)).use { inf ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(2048)
                    var total = 0
                    while (total < 1_500_000) {
                        val n = inf.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        total += n
                    }
                    collectedText.append(String(out.toByteArray(), Charsets.ISO_8859_1)).append('\n')
                }
            }
            searchFrom = endStreamIdx + "endstream".length
        }

        val combined = collectedText.toString()
        val links = linkedSetOf<String>()

        // 1. Explicit PDF /URI(...) annotations
        val uriAnnotRegex = Regex("""/URI\s*\(([^)\r\n]+)\)""")
        uriAnnotRegex.findAll(combined).forEach { m ->
            val candidate = m.groupValues[1].trim()
            if (candidate.startsWith("http://", true) || candidate.startsWith("https://", true)) {
                links += candidate
            }
        }

        // 2. General HTTP/HTTPS URLs embedded in text objects
        val urlRegex = Regex("""https?://[A-Za-z0-9\-._~:/?#\[\]@!$&'*+,;=%]+""")
        urlRegex.findAll(combined).forEach { m ->
            val cleaned = m.value.trimEnd('.', ',', ')', ']', ';', '"', '\'')
            if (cleaned.length > 10 && !cleaned.contains("w3.org/2000") && !cleaned.contains("ns.adobe.com")) {
                links += cleaned
            }
        }

        return links.map { url -> normalizeDriveUrl(url) }.distinct()
    }

    fun normalizeDriveUrl(rawUrl: String): String {
        val driveIdRegex = Regex("""drive\.google\.com/(?:file/d/|open\?id=|uc\?(?:export=download&)?id=)([A-Za-z0-9_-]{10,})""")
        val m = driveIdRegex.find(rawUrl)
        return if (m != null) {
            "https://drive.google.com/uc?export=download&id=${m.groupValues[1]}"
        } else {
            rawUrl
        }
    }

    fun extractDriveFileIdFromUrl(url: String): String? {
        val m = Regex("""(?:drive\.google\.com/(?:file/d/|open\?id=|uc\?(?:export=download&)?id=)|drive/v3/files/)([A-Za-z0-9_-]{10,})""")
            .find(url)
        return m?.groupValues?.getOrNull(1)
    }

    /**
     * Resumable download with HTTP Range support & SHA-256 verification.
     */
    suspend fun downloadFileResumable(
        downloadUrl: String,
        destFile: File,
        bearerToken: String? = null,
        expectedSha256: String = ""
    ): Result<DownloadedDriveFile> = withContext(Dispatchers.IO) {
        try {
            destFile.parentFile?.mkdirs()
            val existingSize = if (destFile.exists()) destFile.length() else 0L
            val reqBuilder = Request.Builder().url(downloadUrl).get()
            if (!bearerToken.isNullOrBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer $bearerToken")
            }
            if (existingSize > 0L) {
                reqBuilder.addHeader("Range", "bytes=$existingSize-")
            }

            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 416 && existingSize > 0L) {
                    // Already completely downloaded
                    val hash = computeSha256(destFile)
                    return@withContext Result.success(DownloadedDriveFile(destFile, destFile.length(), hash, true))
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download HTTP ${resp.code}"))
                }
                val isResumed = resp.code == 206 && existingSize > 0L
                resp.body?.byteStream()?.use { input ->
                    FileOutputStream(destFile, isResumed).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                        }
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Empty download response body"))

                if (!destFile.exists() || destFile.length() == 0L) {
                    return@withContext Result.failure(IllegalStateException("Downloaded file is 0 bytes"))
                }
                val hash = computeSha256(destFile)
                if (expectedSha256.isNotBlank() && !hash.equals(expectedSha256, ignoreCase = true)) {
                    return@withContext Result.failure(SecurityException("File integrity SHA-256 mismatch"))
                }
                Result.success(DownloadedDriveFile(destFile, destFile.length(), hash, isResumed))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buf = ByteArray(8192)
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val OAUTH_STATE = "aura_drive_oauth"
        const val KEY_ACCESS_TOKEN = "gdrive_access_token"
        const val KEY_REFRESH_TOKEN = "gdrive_refresh_token"
        const val KEY_PKCE_VERIFIER = "gdrive_pkce_verifier"
        const val KEY_OAUTH_CLIENT_ID = "gdrive_oauth_client_id"
    }
}
