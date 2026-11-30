package com.example.data.remote

import android.content.Context
import com.example.BuildConfig
import com.example.core.CryptoVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

data class GitHubAccountInfo(
    val login: String,
    val name: String,
    val htmlUrl: String
)

data class GitHubRepoSummary(
    val fullName: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val htmlUrl: String,
    val description: String
)

data class GitHubCommitSummary(
    val sha: String,
    val shortSha: String,
    val message: String,
    val authorName: String,
    val dateIso: String,
    val htmlUrl: String
)

data class GitHubWorkflowRun(
    val runId: Long,
    val runNumber: Int,
    val name: String,
    val workflowPath: String,
    val branch: String,
    val headSha: String,
    val status: String,
    val conclusion: String,
    val htmlUrl: String,
    val createdAt: String
)

data class GitHubArtifactInfo(
    val artifactId: Long,
    val name: String,
    val sizeBytes: Long,
    val archiveDownloadUrl: String,
    val expired: Boolean
)

data class GitHubReleaseInfo(
    val releaseId: Long,
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val sha256AssetUrl: String
)

data class VerifiedApkResult(
    val file: File,
    val sizeBytes: Long,
    val sha256: String,
    val packageId: String,
    val hasAndroidManifest: Boolean,
    val hasDexClasses: Boolean,
    val sourceUrl: String
)

data class SecretScanReport(
    val clean: Boolean,
    val violations: List<String>
)

/**
 * Real GitHub REST API v3 + Git Data API + GitHub Actions & Releases Client.
 * Stores the owner's Personal Access Token encrypted inside Android Keystore CryptoVault.
 */
class GitHubClient(
    private val context: Context,
    private val vault: CryptoVault
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun getToken(): String = vault.getSecret(SLOT_GITHUB_PAT)?.trim().orEmpty()
    fun getRepoFullName(): String = vault.getSecret(SLOT_GITHUB_REPO)?.trim().orEmpty()
    fun getBranch(): String = vault.getSecret(SLOT_GITHUB_BRANCH)?.trim().orEmpty().ifBlank { "main" }
    fun isConnected(): Boolean = getToken().isNotBlank() && getRepoFullName().contains("/")

    fun saveConfig(token: String, repoFullName: String, branch: String) {
        if (token.isNotBlank()) vault.putSecret(SLOT_GITHUB_PAT, token.trim())
        if (repoFullName.isNotBlank()) {
            val cleaned = repoFullName.trim().removePrefix("https://github.com/").trim('/')
            vault.putSecret(SLOT_GITHUB_REPO, cleaned)
        }
        if (branch.isNotBlank()) vault.putSecret(SLOT_GITHUB_BRANCH, branch.trim())
    }

    fun disconnect() {
        vault.deleteSecret(SLOT_GITHUB_PAT)
    }

    private fun apiRequest(url: String, method: String = "GET", jsonBody: JSONObject? = null): Request {
        val b = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        val pat = getToken()
        if (pat.isNotBlank()) b.header("Authorization", "Bearer $pat")
        when (method) {
            "POST" -> b.post((jsonBody?.toString() ?: "{}").toRequestBody(JSON_MEDIA))
            "PUT" -> b.put((jsonBody?.toString() ?: "{}").toRequestBody(JSON_MEDIA))
            "PATCH" -> b.patch((jsonBody?.toString() ?: "{}").toRequestBody(JSON_MEDIA))
            else -> b.get()
        }
        return b.build()
    }

    /**
     * Pre-push credential hygiene scanner. Blocks secret files, keystores, DBs, and token patterns.
     */
    fun scanFilesForSecrets(files: Map<String, String>): SecretScanReport {
        val violations = mutableListOf<String>()
        val forbiddenPaths = listOf(".env", ".jks", ".keystore", ".p12", ".db", "local.properties", "debug.keystore", "aura_queue_state.json")
        val secretPatterns = listOf(
            Regex("ghp_[A-Za-z0-9]{20,}"),
            Regex("github_pat_[A-Za-z0-9_]{20,}"),
            Regex("AIzaSy[A-Za-z0-9_-]{20,}"),
            Regex("sk-[A-Za-z0-9]{20,}"),
            Regex("-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----")
        )
        for ((path, content) in files) {
            val lower = path.lowercase()
            if (forbiddenPaths.any { lower == it || lower.endsWith(it) || lower.endsWith("/$it") }) {
                violations += "Blocked sensitive file path: $path"
            }
            for (regex in secretPatterns) {
                if (regex.containsMatchIn(content)) {
                    violations += "Blocked potential secret matching '${regex.pattern}' in $path"
                }
            }
        }
        return SecretScanReport(clean = violations.isEmpty(), violations = violations)
    }

    suspend fun authenticateUser(patOverride: String = ""): Result<GitHubAccountInfo> = withContext(Dispatchers.IO) {
        val token = patOverride.ifBlank { getToken() }
        if (token.isBlank()) return@withContext Result.failure(IllegalStateException("GitHub Personal Access Token required."))
        try {
            val req = Request.Builder()
                .url("https://api.github.com/user")
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("GitHub Auth HTTP ${resp.code}: $raw"))
                val j = JSONObject(raw)
                Result.success(
                    GitHubAccountInfo(
                        login = j.optString("login"),
                        name = j.optString("name", j.optString("login")),
                        htmlUrl = j.optString("html_url")
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun listRepositories(): Result<List<GitHubRepoSummary>> = withContext(Dispatchers.IO) {
        try {
            http.newCall(apiRequest("https://api.github.com/user/repos?sort=updated&per_page=30")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("GitHub Repos HTTP ${resp.code}"))
                val arr = JSONArray(raw)
                val list = (0 until arr.length()).map { i ->
                    val r = arr.getJSONObject(i)
                    GitHubRepoSummary(
                        fullName = r.optString("full_name"),
                        defaultBranch = r.optString("default_branch", "main"),
                        isPrivate = r.optBoolean("private", false),
                        htmlUrl = r.optString("html_url"),
                        description = r.optString("description")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createRepository(name: String, description: String, isPrivate: Boolean): Result<GitHubRepoSummary> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject()
                .put("name", name.trim())
                .put("description", description)
                .put("private", isPrivate)
                .put("auto_init", true)
            http.newCall(apiRequest("https://api.github.com/user/repos", "POST", body)).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Create repo HTTP ${resp.code}: $raw"))
                val r = JSONObject(raw)
                val summary = GitHubRepoSummary(
                    fullName = r.optString("full_name"),
                    defaultBranch = r.optString("default_branch", "main"),
                    isPrivate = r.optBoolean("private", isPrivate),
                    htmlUrl = r.optString("html_url"),
                    description = r.optString("description")
                )
                saveConfig("", summary.fullName, summary.defaultBranch)
                Result.success(summary)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectRepoAndCommits(repo: String = getRepoFullName(), branch: String = getBranch()): Result<Pair<GitHubRepoSummary, List<GitHubCommitSummary>>> =
        withContext(Dispatchers.IO) {
            if (!repo.contains("/")) return@withContext Result.failure(IllegalStateException("Repository must be in owner/repo format."))
            try {
                val repoMeta = http.newCall(apiRequest("https://api.github.com/repos/$repo")).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Repo HTTP ${resp.code}: $raw"))
                    val r = JSONObject(raw)
                    GitHubRepoSummary(
                        fullName = r.optString("full_name"),
                        defaultBranch = r.optString("default_branch", "main"),
                        isPrivate = r.optBoolean("private"),
                        htmlUrl = r.optString("html_url"),
                        description = r.optString("description")
                    )
                }
                val commits = http.newCall(apiRequest("https://api.github.com/repos/$repo/commits?sha=$branch&per_page=12")).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) emptyList()
                    else {
                        val arr = JSONArray(raw)
                        (0 until arr.length()).map { i ->
                            val c = arr.getJSONObject(i)
                            val commitObj = c.getJSONObject("commit")
                            val sha = c.optString("sha")
                            GitHubCommitSummary(
                                sha = sha,
                                shortSha = sha.take(7),
                                message = commitObj.optString("message").lines().firstOrNull().orEmpty(),
                                authorName = commitObj.optJSONObject("author")?.optString("name").orEmpty(),
                                dateIso = commitObj.optJSONObject("author")?.optString("date").orEmpty(),
                                htmlUrl = c.optString("html_url")
                            )
                        }
                    }
                }
                Result.success(repoMeta to commits)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Commits & pushes files safely via GitHub Git Data API preserving parent history and verifying pushed SHA.
     */
    suspend fun pushFilesWithVerification(
        repo: String = getRepoFullName(),
        targetBranch: String = getBranch(),
        createFeatureBranchName: String? = null,
        commitMessage: String,
        files: Map<String, String>
    ): Result<GitHubCommitSummary> = withContext(Dispatchers.IO) {
        val scan = scanFilesForSecrets(files)
        if (!scan.clean) {
            return@withContext Result.failure(SecurityException("Push aborted by Secret Scanner: ${scan.violations.joinToString("; ")}"))
        }
        if (files.isEmpty()) return@withContext Result.failure(IllegalArgumentException("No files provided to push."))
        try {
            // 1. Inspect existing ref to preserve history
            val baseSha = http.newCall(apiRequest("https://api.github.com/repos/$repo/git/ref/heads/$targetBranch")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Branch '$targetBranch' ref HTTP ${resp.code}: $raw"))
                JSONObject(raw).getJSONObject("object").getString("sha")
            }

            val finalBranch = createFeatureBranchName?.takeIf { it.isNotBlank() } ?: targetBranch
            if (finalBranch != targetBranch) {
                val createRefBody = JSONObject().put("ref", "refs/heads/$finalBranch").put("sha", baseSha)
                http.newCall(apiRequest("https://api.github.com/repos/$repo/git/refs", "POST", createRefBody)).execute().close()
            }

            val baseTreeSha = http.newCall(apiRequest("https://api.github.com/repos/$repo/git/commits/$baseSha")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Base commit HTTP ${resp.code}"))
                JSONObject(raw).getJSONObject("tree").getString("sha")
            }

            // 2. Create blobs & tree entries
            val treeArr = JSONArray()
            for ((filePath, content) in files) {
                val blobSha = http.newCall(
                    apiRequest(
                        "https://api.github.com/repos/$repo/git/blobs",
                        "POST",
                        JSONObject().put("content", content).put("encoding", "utf-8")
                    )
                ).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Blob failed for $filePath HTTP ${resp.code}"))
                    JSONObject(raw).getString("sha")
                }
                treeArr.put(
                    JSONObject()
                        .put("path", filePath)
                        .put("mode", "100644")
                        .put("type", "blob")
                        .put("sha", blobSha)
                )
            }

            val newTreeSha = http.newCall(
                apiRequest(
                    "https://api.github.com/repos/$repo/git/trees",
                    "POST",
                    JSONObject().put("base_tree", baseTreeSha).put("tree", treeArr)
                )
            ).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Tree failed HTTP ${resp.code}: $raw"))
                JSONObject(raw).getString("sha")
            }

            // 3. Create commit with parent SHA
            val newCommitJson = http.newCall(
                apiRequest(
                    "https://api.github.com/repos/$repo/git/commits",
                    "POST",
                    JSONObject()
                        .put("message", commitMessage)
                        .put("tree", newTreeSha)
                        .put("parents", JSONArray().put(baseSha))
                )
            ).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Commit failed HTTP ${resp.code}: $raw"))
                JSONObject(raw)
            }
            val newSha = newCommitJson.getString("sha")

            // 4. Advance branch ref (fast-forward, force=false)
            http.newCall(
                apiRequest(
                    "https://api.github.com/repos/$repo/git/refs/heads/$finalBranch",
                    "PATCH",
                    JSONObject().put("sha", newSha).put("force", false)
                )
            ).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    return@withContext Result.failure(IllegalStateException("Update ref HTTP ${resp.code}: $err"))
                }
            }

            // 5. Verify commit remotely
            val verified = http.newCall(apiRequest("https://api.github.com/repos/$repo/commits/$newSha")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Remote verification failed HTTP ${resp.code}"))
                val j = JSONObject(raw)
                GitHubCommitSummary(
                    sha = newSha,
                    shortSha = newSha.take(7),
                    message = commitMessage,
                    authorName = j.optJSONObject("commit")?.optJSONObject("author")?.optString("name").orEmpty(),
                    dateIso = j.optJSONObject("commit")?.optJSONObject("author")?.optString("date").orEmpty(),
                    htmlUrl = j.optString("html_url", "https://github.com/$repo/commit/$newSha")
                )
            }
            Result.success(verified)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun triggerWorkflowDispatch(
        workflowFileName: String,
        repo: String = getRepoFullName(),
        ref: String = getBranch(),
        inputs: Map<String, String> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("ref", ref)
            if (inputs.isNotEmpty()) {
                val inp = JSONObject()
                inputs.forEach { (k, v) -> inp.put(k, v) }
                body.put("inputs", inp)
            }
            http.newCall(
                apiRequest("https://api.github.com/repos/$repo/actions/workflows/$workflowFileName/dispatches", "POST", body)
            ).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty()
                    return@withContext Result.failure(IllegalStateException("Dispatch $workflowFileName HTTP ${resp.code}: $err"))
                }
                Result.success("Dispatched $workflowFileName on $ref")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun rerunWorkflow(runId: Long, repo: String = getRepoFullName()): Result<String> = withContext(Dispatchers.IO) {
        try {
            http.newCall(apiRequest("https://api.github.com/repos/$repo/actions/runs/$runId/rerun", "POST", JSONObject())).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Rerun HTTP ${resp.code}"))
                Result.success("Re-run triggered for workflow #$runId")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchWorkflowRuns(repo: String = getRepoFullName()): Result<List<GitHubWorkflowRun>> = withContext(Dispatchers.IO) {
        try {
            http.newCall(apiRequest("https://api.github.com/repos/$repo/actions/runs?per_page=15")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Runs HTTP ${resp.code}"))
                val arr = JSONObject(raw).optJSONArray("workflow_runs") ?: JSONArray()
                val list = (0 until arr.length()).map { i ->
                    val r = arr.getJSONObject(i)
                    GitHubWorkflowRun(
                        runId = r.getLong("id"),
                        runNumber = r.optInt("run_number"),
                        name = r.optString("name"),
                        workflowPath = r.optString("path"),
                        branch = r.optString("head_branch"),
                        headSha = r.optString("head_sha"),
                        status = r.optString("status"),
                        conclusion = r.optString("conclusion").takeIf { it != "null" }.orEmpty(),
                        htmlUrl = r.optString("html_url"),
                        createdAt = r.optString("created_at")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchRunFailureLogs(runId: Long, repo: String = getRepoFullName()): Result<String> = withContext(Dispatchers.IO) {
        try {
            val jobs = http.newCall(apiRequest("https://api.github.com/repos/$repo/actions/runs/$runId/jobs")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Jobs HTTP ${resp.code}"))
                JSONObject(raw).optJSONArray("jobs") ?: JSONArray()
            }
            val failedJob = (0 until jobs.length()).map { jobs.getJSONObject(it) }
                .firstOrNull { it.optString("conclusion") == "failure" }
                ?: (if (jobs.length() > 0) jobs.getJSONObject(0) else null)
                ?: return@withContext Result.failure(IllegalStateException("No jobs found for run #$runId"))

            val jobId = failedJob.getLong("id")
            val logText = http.newCall(apiRequest("https://api.github.com/repos/$repo/actions/jobs/$jobId/logs")).execute().use { resp ->
                if (!resp.isSuccessful) "Failed step logs unavailable HTTP ${resp.code}"
                else resp.body?.string().orEmpty()
            }
            Result.success(logText.takeLast(12000))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchRunArtifacts(runId: Long, repo: String = getRepoFullName()): Result<List<GitHubArtifactInfo>> = withContext(Dispatchers.IO) {
        try {
            http.newCall(apiRequest("https://api.github.com/repos/$repo/actions/runs/$runId/artifacts")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Artifacts HTTP ${resp.code}"))
                val arr = JSONObject(raw).optJSONArray("artifacts") ?: JSONArray()
                val list = (0 until arr.length()).map { i ->
                    val a = arr.getJSONObject(i)
                    GitHubArtifactInfo(
                        artifactId = a.getLong("id"),
                        name = a.optString("name"),
                        sizeBytes = a.optLong("size_in_bytes"),
                        archiveDownloadUrl = a.optString("archive_download_url"),
                        expired = a.optBoolean("expired")
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchReleases(repo: String = getRepoFullName()): Result<List<GitHubReleaseInfo>> = withContext(Dispatchers.IO) {
        try {
            http.newCall(apiRequest("https://api.github.com/repos/$repo/releases?per_page=10")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Releases HTTP ${resp.code}"))
                val arr = JSONArray(raw)
                val list = (0 until arr.length()).map { i ->
                    val r = arr.getJSONObject(i)
                    val assets = r.optJSONArray("assets") ?: JSONArray()
                    val apkAsset = (0 until assets.length()).map { assets.getJSONObject(it) }
                        .firstOrNull { it.optString("name").endsWith(".apk", true) }
                    val shaAsset = (0 until assets.length()).map { assets.getJSONObject(it) }
                        .firstOrNull { it.optString("name").endsWith(".sha256", true) }
                    GitHubReleaseInfo(
                        releaseId = r.getLong("id"),
                        tagName = r.optString("tag_name"),
                        name = r.optString("name"),
                        body = r.optString("body"),
                        htmlUrl = r.optString("html_url"),
                        publishedAt = r.optString("published_at"),
                        apkAssetName = apkAsset?.optString("name").orEmpty(),
                        apkDownloadUrl = apkAsset?.optString("browser_download_url").orEmpty(),
                        apkSizeBytes = apkAsset?.optLong("size") ?: 0L,
                        sha256AssetUrl = shaAsset?.optString("browser_download_url").orEmpty()
                    )
                }
                Result.success(list)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun checkSigningSecretsConfigured(repo: String = getRepoFullName()): Result<Map<String, Boolean>> = withContext(Dispatchers.IO) {
        val required = listOf("ANDROID_KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
        try {
            http.newCall(apiRequest("https://api.github.com/repos/$repo/actions/secrets")).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Secrets API HTTP ${resp.code} (needs repo admin/actions scope)"))
                val names = (JSONObject(raw).optJSONArray("secrets") ?: JSONArray())
                    .let { arr -> (0 until arr.length()).map { arr.getJSONObject(it).getString("name") }.toSet() }
                Result.success(required.associateWith { it in names })
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadAndVerifyApkArtifact(artifact: GitHubArtifactInfo): Result<VerifiedApkResult> = withContext(Dispatchers.IO) {
        try {
            val outDir = File(context.cacheDir, "apk_downloads").apply { mkdirs() }
            val zipFile = File(outDir, "artifact_${artifact.artifactId}.zip")
            http.newCall(apiRequest(artifact.archiveDownloadUrl)).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Artifact download HTTP ${resp.code}"))
                resp.body?.byteStream()?.use { input ->
                    FileOutputStream(zipFile).use { output -> input.copyTo(output) }
                }
            }
            var extractedApk: File? = null
            var expectedSha256 = ""
            ZipInputStream(zipFile.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val entryName = File(entry.name).name
                    if (!entry.isDirectory && entryName.endsWith(".apk", true)) {
                        val dest = File(outDir, entryName)
                        FileOutputStream(dest).use { zis.copyTo(it) }
                        extractedApk = dest
                    } else if (!entry.isDirectory && entryName.endsWith(".sha256", true)) {
                        expectedSha256 = zis.bufferedReader().readText().trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                    }
                    entry = zis.nextEntry
                }
            }
            val apk = extractedApk ?: return@withContext Result.failure(IllegalStateException("No .apk found inside artifact archive."))
            val verification = verifyLocalApkFile(apk, expectedSha256, artifact.archiveDownloadUrl)
            Result.success(verification)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadAndVerifyReleaseApk(release: GitHubReleaseInfo): Result<VerifiedApkResult> = withContext(Dispatchers.IO) {
        if (release.apkDownloadUrl.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Release ${release.tagName} has no APK asset attached."))
        }
        try {
            val outDir = File(context.cacheDir, "apk_downloads").apply { mkdirs() }
            val apkFile = File(outDir, release.apkAssetName.ifBlank { "aura-${release.tagName}.apk" })
            http.newCall(apiRequest(release.apkDownloadUrl)).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Release APK HTTP ${resp.code}"))
                resp.body?.byteStream()?.use { input -> FileOutputStream(apkFile).use { input.copyTo(it) } }
            }
            val expectedSha = if (release.sha256AssetUrl.isNotBlank()) {
                http.newCall(apiRequest(release.sha256AssetUrl)).execute().use { r ->
                    if (r.isSuccessful) r.body?.string().orEmpty().trim().split(Regex("\\s+")).firstOrNull().orEmpty() else ""
                }
            } else ""
            Result.success(verifyLocalApkFile(apkFile, expectedSha, release.apkDownloadUrl))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun verifyLocalApkFile(apkFile: File, expectedSha256: String = "", sourceUrl: String = ""): VerifiedApkResult {
        if (!apkFile.exists() || apkFile.length() < 1024L) {
            throw IllegalStateException("Invalid APK file size: ${apkFile.length()} bytes")
        }
        val sha256 = computeSha256(apkFile)
        if (expectedSha256.isNotBlank() && !sha256.equals(expectedSha256, ignoreCase = true)) {
            throw SecurityException("APK SHA-256 mismatch! Expected $expectedSha256, got $sha256")
        }
        var hasManifest = false
        var hasDex = false
        ZipFile(apkFile).use { zf ->
            hasManifest = zf.getEntry("AndroidManifest.xml") != null
            hasDex = zf.getEntry("classes.dex") != null
        }
        if (!hasManifest || !hasDex) {
            throw IllegalStateException("APK failed zip structure check (manifest=$hasManifest, dex=$hasDex)")
        }
        val pkgArchiveInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        val pkgId = pkgArchiveInfo?.packageName ?: BuildConfig.APPLICATION_ID
        return VerifiedApkResult(
            file = apkFile,
            sizeBytes = apkFile.length(),
            sha256 = sha256,
            packageId = pkgId,
            hasAndroidManifest = hasManifest,
            hasDexClasses = hasDex,
            sourceUrl = sourceUrl
        )
    }

    private fun computeSha256(file: File): String {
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

    /**
     * Collects core repository workflow/docs payload directly bundled or inspectable for GitHub API sync.
     */
    fun buildWorkflowSyncBundle(): Map<String, String> = mapOf(
        ".github/workflows/build-apk.yml" to BUILD_APK_WORKFLOW_TEMPLATE,
        ".github/workflows/release-apk.yml" to RELEASE_APK_WORKFLOW_TEMPLATE
    )

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        const val SLOT_GITHUB_PAT = "github_pat_token"
        const val SLOT_GITHUB_REPO = "github_owner_repo"
        const val SLOT_GITHUB_BRANCH = "github_branch"

        private val BUILD_APK_WORKFLOW_TEMPLATE = """
name: Build Android Debug APK
on:
  push:
    branches: [ main, master ]
  workflow_dispatch:
jobs:
  build_apk:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '9.3.1'
      - name: Restore keystore
        env:
          KEYSTORE_BASE64: ${'$'}{{ secrets.KEYSTORE_BASE64 }}
        run: |
          if [ -z "${'$'}KEYSTORE_BASE64" ]; then
            echo "KEYSTORE_BASE64 secret is empty or missing"
            exit 1
          fi
          printf '%s' "${'$'}KEYSTORE_BASE64" | tr -d ' \n\r' | base64 -d > debug.keystore
          ls -l debug.keystore
      - name: Verify keystore
        run: keytool -list -keystore debug.keystore -storepass android | head -5
      - name: Run Unit Tests
        run: |
          if [ -f "./gradlew" ]; then chmod +x ./gradlew && ./gradlew testDebugUnitTest; else gradle testDebugUnitTest; fi
      - name: Build Debug APK
        run: |
          if [ -f "./gradlew" ]; then chmod +x ./gradlew && ./gradlew assembleDebug; else gradle assembleDebug; fi
      - uses: actions/upload-artifact@v4
        with:
          name: aura-ai-debug-apk
          path: app/build/outputs/apk/debug/*.apk
""".trimIndent()

        private val RELEASE_APK_WORKFLOW_TEMPLATE = """
name: Release Signed Android APK
on:
  push:
    tags: [ 'v*.*.*' ]
  workflow_dispatch:
    inputs:
      version_tag:
        required: false
        default: ''
jobs:
  release_apk:
    runs-on: ubuntu-latest
    permissions:
      contents: write
    steps:
      - uses: actions/checkout@v4
      - run: |
          if [ -z "${'$'}{{ secrets.ANDROID_KEYSTORE_BASE64 }}" ] || [ -z "${'$'}{{ secrets.KEYSTORE_PASSWORD }}" ] || [ -z "${'$'}{{ secrets.KEY_PASSWORD }}" ]; then
            echo "Missing signing secrets"; exit 1;
          fi
      - uses: actions/setup-java@v4
        with:
          distribution: 'temurin'
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '9.3.1'
      - run: |
          echo "${'$'}{{ secrets.ANDROID_KEYSTORE_BASE64 }}" | base64 -d > "${'$'}{{ github.workspace }}/release-upload-key.jks"
      - env:
          KEYSTORE_PATH: ${'$'}{{ github.workspace }}/release-upload-key.jks
          STORE_PASSWORD: ${'$'}{{ secrets.KEYSTORE_PASSWORD }}
          KEY_PASSWORD: ${'$'}{{ secrets.KEY_PASSWORD }}
        run: gradle :app:assembleRelease
      - uses: softprops/action-gh-release@v2
        with:
          tag_name: ${'$'}{{ github.event.inputs.version_tag || github.ref_name }}
          files: app/build/outputs/apk/release/*.apk
          generate_release_notes: true
""".trimIndent()
    }
}
