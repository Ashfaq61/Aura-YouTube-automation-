package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.util.Base64
import android.util.Log
import com.example.core.CryptoVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.InflaterInputStream

data class DriveAccountInfo(
    val email: String,
    val displayName: String,
    val photoLink: String = "",
    val storageUsedBytes: Long = 0L,
    val storageTotalBytes: Long = 0L
) {
    val formattedStorageUsed: String
        get() = DriveFileItem.formatByteSize(storageUsedBytes)
    val formattedStorageTotal: String
        get() = DriveFileItem.formatByteSize(storageTotalBytes)
    val storagePercentUsed: Int
        get() = if (storageTotalBytes > 0L) ((storageUsedBytes.toDouble() / storageTotalBytes) * 100).toInt().coerceIn(0, 100) else 0
}

data class DriveFolderItem(
    val id: String,
    val name: String,
    val modifiedTime: String,
    val parentId: String = ""
)

enum class DriveFileCategory {
    ALL, VIDEO, PDF, IMAGE, AUDIO
}

enum class DriveSortField {
    DATE, NAME, SIZE
}

enum class SortOrder {
    ASC, DESC
}

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val md5Checksum: String,
    val modifiedTime: String,
    val webViewLink: String,
    val thumbnailLink: String = "",
    val iconLink: String = "",
    val parentId: String = ""
) {
    val isVideo: Boolean
        get() = mimeType.startsWith("video/") ||
            listOf(".mp4", ".mov", ".mkv", ".webm", ".avi", ".3gp", ".m4v").any { name.endsWith(it, ignoreCase = true) }

    val isPdf: Boolean
        get() = mimeType == "application/pdf" || name.endsWith(".pdf", ignoreCase = true)

    val isImage: Boolean
        get() = mimeType.startsWith("image/") ||
            listOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp").any { name.endsWith(it, ignoreCase = true) }

    val isAudio: Boolean
        get() = mimeType.startsWith("audio/") ||
            listOf(".mp3", ".wav", ".m4a", ".aac", ".ogg", ".flac").any { name.endsWith(it, ignoreCase = true) }

    val formattedSize: String
        get() = formatByteSize(sizeBytes)

    companion object {
        fun formatByteSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
            return String.format(Locale.US, "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
        }
    }
}

data class DownloadProgressInfo(
    val driveFileId: String,
    val filename: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val progressPercent: Int,
    val speedBytesPerSec: Long,
    val status: String, // IDLE, DOWNLOADING, PAUSED, VERIFYING, COMPLETED, FAILED, CANCELLED
    val errorMessage: String = "",
    val destFilePath: String = "",
    val sha256: String = ""
) {
    val formattedSpeed: String
        get() = "${DriveFileItem.formatByteSize(speedBytesPerSec)}/s"
}

data class DownloadedDriveFile(
    val file: File,
    val sizeBytes: Long,
    val sha256: String,
    val resumed: Boolean
)

data class PdfMetadata(
    val title: String = "",
    val author: String = "",
    val creator: String = "",
    val producer: String = "",
    val creationDate: String = "",
    val pageCount: Int = 0,
    val extractedLinks: List<String> = emptyList()
)

/**
 * Production-ready Google Drive API v3 & OAuth 2.0 PKCE Client:
 * 1. Independent Drive OAuth Client ID setting & secure token management in Android Keystore.
 * 2. Minimum necessary scope (drive.readonly).
 * 3. Folder/subfolder navigation, search, multi-file sorting and filtering.
 * 4. Resumable video downloader with HTTP Range, pause/resume/cancel, SHA-256 verification, and storage checks.
 * 5. On-device PDF link & metadata extractor.
 * 6. Folder monitoring and duplicate prevention.
 */
class GoogleDriveClient(
    private val vault: CryptoVault,
    customHttpClient: OkHttpClient? = null
) {

    private val http = customHttpClient ?: OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // ------------------------------------------------------------------------
    // OAuth Client ID & Connection Status
    // ------------------------------------------------------------------------

    fun getOAuthClientId(): String {
        return vault.getSecret(KEY_OAUTH_CLIENT_ID)?.trim()?.ifEmpty { null }
            ?: vault.getSecret(YouTubeApiClient.KEY_OAUTH_CLIENT_ID)?.trim()?.ifEmpty { null }
            ?: ""
    }

    fun setOAuthClientId(clientId: String) {
        val clean = clientId.trim()
        if (clean.isBlank()) {
            vault.deleteSecret(KEY_OAUTH_CLIENT_ID)
        } else {
            vault.putSecret(KEY_OAUTH_CLIENT_ID, clean)
        }
    }

    fun isConnected(): Boolean {
        val token = vault.getSecret(KEY_ACCESS_TOKEN)
        val status = vault.getSecret(KEY_AUTH_STATUS)
        return !token.isNullOrBlank() && status != STATUS_EXPIRED
    }

    fun getAuthStatus(): String {
        if (!isConnected()) {
            val status = vault.getSecret(KEY_AUTH_STATUS)
            return if (status == STATUS_EXPIRED) STATUS_EXPIRED else "DISCONNECTED"
        }
        return "CONNECTED"
    }

    // ------------------------------------------------------------------------
    // OAuth 2.0 PKCE Flow
    // ------------------------------------------------------------------------

    fun launchDriveOAuthPkceFlow(
        context: Context,
        oauthClientIdOverride: String = "",
        includeUploadScope: Boolean = false
    ): Result<Unit> {
        val clientId = oauthClientIdOverride.trim()
            .ifBlank { getOAuthClientId() }
        if (clientId.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your Google Drive OAuth Client ID first."))
        }
        val verifierBytes = ByteArray(32)
        SecureRandom().nextBytes(verifierBytes)
        val codeVerifier = Base64.encodeToString(verifierBytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        val codeChallenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        vault.putSecret(KEY_PKCE_VERIFIER, codeVerifier)
        vault.putSecret(KEY_OAUTH_CLIENT_ID, clientId)

        val scopes = if (includeUploadScope) {
            "$SCOPE_DRIVE_READONLY $SCOPE_DRIVE_FILE"
        } else {
            SCOPE_DRIVE_READONLY
        }

        val authUri = Uri.parse("https://accounts.google.com/o/oauth2/v2/auth")
            .buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", YouTubeApiClient.REDIRECT_URI)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("scope", scopes)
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
        val clientId = getOAuthClientId()
        if (clientId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing Google Drive OAuth Client ID"))
        }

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
                    return@withContext Result.failure(IllegalStateException("Drive token exchange failed HTTP ${resp.code}: $raw"))
                }
                val json = JSONObject(raw)
                val token = json.getString("access_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                vault.putSecretWithExpiry(KEY_ACCESS_TOKEN, token, expiresIn * 1000L)
                json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
                    vault.putSecret(KEY_REFRESH_TOKEN, it)
                }
                vault.putSecret(KEY_AUTH_STATUS, "CONNECTED")
                // Fetch and save account profile
                fetchDriveAccountInfo()
                Result.success("Google Drive OAuth 2.0 connected successfully")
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
        if (refresh.isNullOrBlank()) {
            return@withContext if (!current.isNullOrBlank()) {
                Result.success(current)
            } else {
                vault.putSecret(KEY_AUTH_STATUS, "DISCONNECTED")
                Result.failure(IllegalStateException("Google Drive not connected via OAuth"))
            }
        }
        val clientId = getOAuthClientId()
        if (clientId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing Drive OAuth Client ID"))
        }

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .build()
        val req = Request.Builder().url("https://oauth2.googleapis.com/token").post(form).build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    if (resp.code == 400 || resp.code == 401) {
                        vault.putSecret(KEY_AUTH_STATUS, STATUS_EXPIRED)
                    }
                    return@withContext Result.failure(IllegalStateException("Drive refresh HTTP ${resp.code}: $raw"))
                }
                val json = JSONObject(raw)
                val newAccess = json.getString("access_token")
                val expiresIn = json.optLong("expires_in", 3600L)
                vault.putSecretWithExpiry(KEY_ACCESS_TOKEN, newAccess, expiresIn * 1000L)
                vault.putSecret(KEY_AUTH_STATUS, "CONNECTED")
                Result.success(newAccess)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun disconnect() {
        vault.revokeAllMatchingPrefix("gdrive_")
        vault.deleteSecret(KEY_ACCESS_TOKEN)
        vault.deleteSecret(KEY_REFRESH_TOKEN)
        vault.deleteSecret(KEY_USER_EMAIL)
        vault.deleteSecret(KEY_USER_NAME)
        vault.deleteSecret(KEY_USER_PHOTO)
        vault.deleteSecret(KEY_STORAGE_USED)
        vault.deleteSecret(KEY_STORAGE_TOTAL)
        vault.putSecret(KEY_AUTH_STATUS, "DISCONNECTED")
    }

    // ------------------------------------------------------------------------
    // Account Profile & Storage Quota
    // ------------------------------------------------------------------------

    suspend fun fetchDriveAccountInfo(): Result<DriveAccountInfo> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val url = "https://www.googleapis.com/drive/v3/about?fields=user(displayName,emailAddress,photoLink),storageQuota(limit,usage)"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Drive about HTTP ${resp.code}"))
                }
                val json = JSONObject(raw)
                val userObj = json.optJSONObject("user")
                val quotaObj = json.optJSONObject("storageQuota")

                val email = userObj?.optString("emailAddress").orEmpty()
                val displayName = userObj?.optString("displayName").orEmpty()
                val photoLink = userObj?.optString("photoLink").orEmpty()
                val storageUsed = quotaObj?.optString("usage", "0")?.toLongOrNull() ?: 0L
                val storageTotal = quotaObj?.optString("limit", "0")?.toLongOrNull() ?: 0L

                if (email.isNotBlank()) vault.putSecret(KEY_USER_EMAIL, email)
                if (displayName.isNotBlank()) vault.putSecret(KEY_USER_NAME, displayName)
                if (photoLink.isNotBlank()) vault.putSecret(KEY_USER_PHOTO, photoLink)
                vault.putSecret(KEY_STORAGE_USED, storageUsed.toString())
                vault.putSecret(KEY_STORAGE_TOTAL, storageTotal.toString())

                Result.success(DriveAccountInfo(email, displayName, photoLink, storageUsed, storageTotal))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun getSavedAccountInfo(): DriveAccountInfo? {
        val email = vault.getSecret(KEY_USER_EMAIL) ?: return null
        val displayName = vault.getSecret(KEY_USER_NAME) ?: email
        val photoLink = vault.getSecret(KEY_USER_PHOTO) ?: ""
        val storageUsed = vault.getSecret(KEY_STORAGE_USED)?.toLongOrNull() ?: 0L
        val storageTotal = vault.getSecret(KEY_STORAGE_TOTAL)?.toLongOrNull() ?: 0L
        return DriveAccountInfo(email, displayName, photoLink, storageUsed, storageTotal)
    }

    // ------------------------------------------------------------------------
    // Folder & File Browsing
    // ------------------------------------------------------------------------

    suspend fun listFolders(parentId: String? = null): Result<List<DriveFolderItem>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val baseQ = "mimeType='application/vnd.google-apps.folder' and trashed=false"
        val fullQ = if (!parentId.isNullOrBlank() && parentId != "root") "'$parentId' in parents and $baseQ" else baseQ
        val encodedQ = URLEncoder.encode(fullQ, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&fields=files(id,name,modifiedTime,parents)&pageSize=100&orderBy=name%20asc"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Drive folders HTTP ${resp.code}"))
                val arr = JSONObject(raw).optJSONArray("files") ?: JSONArray()
                val folders = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val parents = o.optJSONArray("parents")
                    DriveFolderItem(
                        id = o.optString("id"),
                        name = o.optString("name", "Untitled Folder"),
                        modifiedTime = o.optString("modifiedTime"),
                        parentId = if (parents != null && parents.length() > 0) parents.optString(0) else ""
                    )
                }
                Result.success(folders)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listMediaAndPdfs(folderId: String? = null): Result<List<DriveFileItem>> {
        return listFiles(folderId = folderId, category = DriveFileCategory.ALL)
    }

    suspend fun listFiles(
        folderId: String? = null,
        searchQuery: String = "",
        category: DriveFileCategory = DriveFileCategory.ALL,
        sortBy: DriveSortField = DriveSortField.DATE,
        sortOrder: SortOrder = SortOrder.DESC,
        pageSize: Int = 100
    ): Result<List<DriveFileItem>> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }

        val categoryQuery = when (category) {
            DriveFileCategory.VIDEO -> "(mimeType contains 'video/' or name contains '.mp4' or name contains '.mov' or name contains '.mkv' or name contains '.webm')"
            DriveFileCategory.PDF -> "(mimeType='application/pdf' or name contains '.pdf')"
            DriveFileCategory.IMAGE -> "(mimeType contains 'image/' or name contains '.jpg' or name contains '.jpeg' or name contains '.png')"
            DriveFileCategory.AUDIO -> "(mimeType contains 'audio/' or name contains '.mp3' or name contains '.wav' or name contains '.m4a')"
            DriveFileCategory.ALL -> "mimeType!='application/vnd.google-apps.folder'"
        }

        val conditions = mutableListOf("trashed=false", categoryQuery)
        if (!folderId.isNullOrBlank() && folderId != "all") {
            conditions += "'$folderId' in parents"
        }
        if (searchQuery.isNotBlank()) {
            val safeSearch = searchQuery.replace("'", "\\'")
            conditions += "name contains '$safeSearch'"
        }

        val fullQ = conditions.joinToString(" and ")
        val encodedQ = URLEncoder.encode(fullQ, "UTF-8")

        val orderBy = when (sortBy) {
            DriveSortField.NAME -> if (sortOrder == SortOrder.ASC) "name asc" else "name desc"
            DriveSortField.DATE -> if (sortOrder == SortOrder.ASC) "modifiedTime asc" else "modifiedTime desc"
            DriveSortField.SIZE -> if (sortOrder == SortOrder.ASC) "quotaBytesUsed asc" else "quotaBytesUsed desc"
        }

        val fields = "files(id,name,mimeType,size,md5Checksum,modifiedTime,webViewLink,thumbnailLink,iconLink,parents)"
        val url = "https://www.googleapis.com/drive/v3/files?q=$encodedQ&fields=$fields&pageSize=$pageSize&orderBy=${URLEncoder.encode(orderBy, "UTF-8")}"
        val req = Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()

        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Drive files HTTP ${resp.code}: $raw"))
                }
                val arr = JSONObject(raw).optJSONArray("files") ?: JSONArray()
                val items = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val parents = o.optJSONArray("parents")
                    DriveFileItem(
                        id = o.optString("id"),
                        name = o.optString("name", "file"),
                        mimeType = o.optString("mimeType"),
                        sizeBytes = o.optString("size", "0").toLongOrNull() ?: 0L,
                        md5Checksum = o.optString("md5Checksum"),
                        modifiedTime = o.optString("modifiedTime"),
                        webViewLink = o.optString("webViewLink"),
                        thumbnailLink = o.optString("thumbnailLink"),
                        iconLink = o.optString("iconLink"),
                        parentId = if (parents != null && parents.length() > 0) parents.optString(0) else ""
                    )
                }
                Result.success(items)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ------------------------------------------------------------------------
    // Resumable Download Engine with SHA-256 Verification & Storage Check
    // ------------------------------------------------------------------------

    fun checkStorageAvailable(targetDir: File, requiredBytes: Long): Boolean {
        return try {
            targetDir.mkdirs()
            val stat = StatFs(targetDir.absolutePath)
            val available = stat.availableBlocksLong * stat.blockSizeLong
            val bufferMargin = 20L * 1024L * 1024L // 20 MB safety margin
            available > (requiredBytes + bufferMargin)
        } catch (e: Exception) {
            true // fallback gracefully if StatFs fails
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

    suspend fun downloadDriveFileResumable(
        driveFileId: String,
        destFile: File,
        expectedSha256: String = "",
        onProgress: ((bytesDownloaded: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit)? = null,
        isPaused: (() -> Boolean)? = null,
        isCancelled: (() -> Boolean)? = null
    ): Result<DownloadedDriveFile> = withContext(Dispatchers.IO) {
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val url = "https://www.googleapis.com/drive/v3/files/$driveFileId?alt=media"

        try {
            destFile.parentFile?.mkdirs()
            val parentDir = destFile.parentFile ?: File("/tmp")

            var existingSize = if (destFile.exists()) destFile.length() else 0L

            // If file already exists and matches expected hash, prevent duplicate download
            if (existingSize > 0L && expectedSha256.isNotBlank()) {
                val currentHash = computeSha256(destFile)
                if (currentHash.equals(expectedSha256, ignoreCase = true)) {
                    onProgress?.invoke(existingSize, existingSize, 0L)
                    return@withContext Result.success(DownloadedDriveFile(destFile, existingSize, currentHash, true))
                }
            }

            val reqBuilder = Request.Builder().url(url).addHeader("Authorization", "Bearer $token")
            if (existingSize > 0L) {
                reqBuilder.addHeader("Range", "bytes=$existingSize-")
            }

            http.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 416 && existingSize > 0L) {
                    val hash = computeSha256(destFile)
                    onProgress?.invoke(existingSize, existingSize, 0L)
                    return@withContext Result.success(DownloadedDriveFile(destFile, existingSize, hash, true))
                }
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Drive download HTTP ${resp.code}: ${resp.message}"))
                }

                val contentLength = resp.body?.contentLength() ?: -1L
                val totalBytes = if (contentLength > 0L) {
                    if (resp.code == 206) existingSize + contentLength else contentLength
                } else {
                    -1L
                }

                // Verify storage space
                if (contentLength > 0L && !checkStorageAvailable(parentDir, contentLength)) {
                    return@withContext Result.failure(IllegalStateException("Insufficient device storage to download this video file."))
                }

                val isResumed = resp.code == 206 && existingSize > 0L
                var downloaded = existingSize
                var lastTime = System.currentTimeMillis()
                var bytesSinceLastSample = 0L
                var currentSpeed = 0L

                resp.body?.byteStream()?.use { input ->
                    FileOutputStream(destFile, isResumed).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            if (isCancelled?.invoke() == true) {
                                return@withContext Result.failure(java.util.concurrent.CancellationException("Download cancelled by user"))
                            }
                            while (isPaused?.invoke() == true) {
                                kotlinx.coroutines.delay(500)
                                if (isCancelled?.invoke() == true) {
                                    return@withContext Result.failure(java.util.concurrent.CancellationException("Download cancelled during pause"))
                                }
                            }

                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            bytesSinceLastSample += n

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTime
                            if (elapsed >= 500) {
                                currentSpeed = (bytesSinceLastSample * 1000L) / elapsed.coerceAtLeast(1)
                                lastTime = now
                                bytesSinceLastSample = 0L
                                onProgress?.invoke(downloaded, totalBytes, currentSpeed)
                            }
                        }
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Empty download response body"))

                if (!destFile.exists() || destFile.length() == 0L) {
                    return@withContext Result.failure(IllegalStateException("Downloaded file is empty (0 bytes)"))
                }

                val actualHash = computeSha256(destFile)
                if (expectedSha256.isNotBlank() && !actualHash.equals(expectedSha256, ignoreCase = true)) {
                    return@withContext Result.failure(SecurityException("File integrity check failed: SHA-256 hash mismatch"))
                }

                onProgress?.invoke(destFile.length(), destFile.length(), 0L)
                Result.success(DownloadedDriveFile(destFile, destFile.length(), actualHash, isResumed))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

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

    // ------------------------------------------------------------------------
    // Automatic Folder Monitoring
    // ------------------------------------------------------------------------

    suspend fun checkForNewVideosInFolder(
        folderId: String,
        knownFileIds: Set<String>,
        excludePatterns: List<String> = emptyList()
    ): Result<List<DriveFileItem>> = withContext(Dispatchers.IO) {
        val allFilesRes = listFiles(folderId = folderId, category = DriveFileCategory.VIDEO)
        if (allFilesRes.isFailure) return@withContext Result.failure(allFilesRes.exceptionOrNull()!!)
        val allVideos = allFilesRes.getOrThrow()

        val newVideos = allVideos.filter { video ->
            if (knownFileIds.contains(video.id)) return@filter false
            val nameLower = video.name.lowercase()
            val matchesExclude = excludePatterns.any { pat ->
                val clean = pat.trim().lowercase().removePrefix("*").removeSuffix("*")
                clean.isNotBlank() && nameLower.contains(clean)
            }
            !matchesExclude
        }
        Result.success(newVideos)
    }

    // ------------------------------------------------------------------------
    // PDF Link Extraction & Metadata
    // ------------------------------------------------------------------------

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

    suspend fun uploadFileToDrive(
        file: File,
        mimeType: String = "video/mp4",
        title: String = file.name,
        parentFolderId: String? = null
    ): Result<DriveFileItem> = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("File to upload is missing or empty"))
        }
        val token = ensureValidAccessToken().getOrElse { return@withContext Result.failure(it) }
        val metaJson = JSONObject().apply {
            put("name", title)
            if (!parentFolderId.isNullOrBlank() && parentFolderId != "root") {
                put("parents", JSONArray().put(parentFolderId))
            }
        }
        val body = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metaJson.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .addPart(file.asRequestBody(mimeType.toMediaType()))
            .build()
        val req = Request.Builder()
            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,mimeType,size,md5Checksum,modifiedTime,webViewLink")
            .addHeader("Authorization", "Bearer $token")
            .post(body)
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val hint = if (resp.code == 403) " Enable Drive Upload Scope (drive.file) by reconnecting Drive with Upload permission." else ""
                    return@withContext Result.failure(IllegalStateException("Drive upload HTTP ${resp.code}: $raw$hint"))
                }
                val o = JSONObject(raw)
                Result.success(
                    DriveFileItem(
                        id = o.optString("id"),
                        name = o.optString("name", title),
                        mimeType = o.optString("mimeType", mimeType),
                        sizeBytes = o.optString("size", file.length().toString()).toLongOrNull() ?: file.length(),
                        md5Checksum = o.optString("md5Checksum"),
                        modifiedTime = o.optString("modifiedTime"),
                        webViewLink = o.optString("webViewLink")
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun extractPdfText(pdfBytes: ByteArray): String {
        if (pdfBytes.isEmpty()) return ""
        val combined = StringBuilder()
        val rawLatin = String(pdfBytes, Charsets.ISO_8859_1)
        combined.append(rawLatin).append('\n')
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
                    while (total < 1_000_000) {
                        val n = inf.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        total += n
                    }
                    combined.append(String(out.toByteArray(), Charsets.ISO_8859_1)).append('\n')
                }
            }
            searchFrom = endStreamIdx + "endstream".length
        }

        val tokens = mutableListOf<String>()
        val textParenRegex = Regex("""\(([^()\r\n]{2,300})\)\s*(?:Tj|'|")""")
        textParenRegex.findAll(combined.toString()).forEach { m ->
            val cleaned = m.groupValues[1]
                .replace("\\(", "(")
                .replace("\\)", ")")
                .replace("\\n", " ")
                .trim()
            if (cleaned.any { it.isLetterOrDigit() }) {
                tokens += cleaned
            }
        }
        return tokens.distinct().joinToString(" ").take(8000)
    }

    fun extractPdfMetadata(pdfBytes: ByteArray): PdfMetadata {
        val links = extractLinksFromPdfBytes(pdfBytes)
        val rawLatin = String(pdfBytes, Charsets.ISO_8859_1)

        fun extractField(key: String): String {
            val r = Regex("""/$key\s*\(([^)\r\n]+)\)""")
            return r.find(rawLatin)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }

        val title = extractField("Title")
        val author = extractField("Author")
        val creator = extractField("Creator")
        val producer = extractField("Producer")
        val creationDate = extractField("CreationDate")

        val pageCount = Regex("""/Type\s*/Page\b""").findAll(rawLatin).count().coerceAtLeast(1)

        return PdfMetadata(
            title = title,
            author = author,
            creator = creator,
            producer = producer,
            creationDate = creationDate,
            pageCount = pageCount,
            extractedLinks = links
        )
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

    fun validateDriveLink(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isBlank()) return false
        return extractDriveFileIdFromUrl(trimmed) != null ||
            (trimmed.startsWith("http://") || trimmed.startsWith("https://")) &&
            (trimmed.endsWith(".mp4", true) || trimmed.endsWith(".mov", true) || trimmed.endsWith(".pdf", true))
    }

    companion object {
        const val OAUTH_STATE = "aura_drive_oauth"
        const val SCOPE_DRIVE_READONLY = "https://www.googleapis.com/auth/drive.readonly"
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val STATUS_EXPIRED = "AUTH_EXPIRED"
        const val KEY_ACCESS_TOKEN = "gdrive_access_token"
        const val KEY_REFRESH_TOKEN = "gdrive_refresh_token"
        const val KEY_PKCE_VERIFIER = "gdrive_pkce_verifier"
        const val KEY_OAUTH_CLIENT_ID = "gdrive_oauth_client_id"
        const val KEY_AUTH_STATUS = "gdrive_auth_status"
        const val KEY_USER_EMAIL = "gdrive_user_email"
        const val KEY_USER_NAME = "gdrive_user_name"
        const val KEY_USER_PHOTO = "gdrive_user_photo"
        const val KEY_STORAGE_USED = "gdrive_storage_used"
        const val KEY_STORAGE_TOTAL = "gdrive_storage_total"
    }
}
