package com.example.agents

import com.example.data.local.AgentConversationLogEntity
import com.example.data.local.AuraLocalDb
import com.example.data.local.BuildRepairHistoryEntity
import com.example.data.remote.AuraFirestoreRepository
import com.example.data.remote.BackendSyncClient
import com.example.data.remote.GitHubClient
import com.example.data.remote.GitHubWorkflowRun
import com.example.data.remote.ModelProviderClient
import java.util.UUID

data class BuildDiagnosisResult(
    val category: String,
    val summary: String,
    val logSnippet: String,
    val proposedFix: String,
    val retriesUsedForCommit: Int,
    val autoRetryAllowed: Boolean
)

/**
 * Autonomous Build Engineer AI Agent (Module 19):
 * Monitors GitHub Actions failures, reads raw build logs, classifies Gradle/Kotlin/SDK/Signing/Test errors,
 * enforces bounded automatic retry limits, proposes minimal targeted fixes, and records full build repair history.
 */
class BuildEngineerAgent(
    private val localDb: AuraLocalDb,
    private val firestore: AuraFirestoreRepository?,
    private val gitHubClient: GitHubClient,
    private val modelClient: ModelProviderClient,
    private val backendClient: BackendSyncClient
) {
    fun classifyBuildLogError(rawLog: String): Pair<String, String> {
        val lower = rawLog.lowercase()
        return when {
            "keystore" in lower || "signingconfig" in lower || "apksigner" in lower || "android_keystore_base64" in lower ->
                "SIGNING_ERROR" to "Release signing secret or keystore configuration error."
            "could not resolve" in lower || "failed to resolve" in lower || "duplicate class" in lower ->
                "DEPENDENCY_CONFLICT" to "Gradle dependency resolution or duplicate class conflict."
            "compileSdk" in rawLog || "build-tools" in lower || "android_home" in lower || "sdk location" in lower ->
                "ANDROID_SDK" to "Android SDK / Build-Tools / NDK environment mismatch."
            "e: file:///" in lower || "unresolved reference" in lower || "type mismatch" in lower || ":compile" in lower ->
                "KOTLIN_COMPILE" to "Kotlin compilation error detected in source."
            "testdebugunittest" in lower || "assertionerror" in lower || "tests failed" in lower ->
                "TEST_FAILURE" to "Unit or Robolectric test assertion failure."
            else ->
                "GRADLE_ERROR" to "Gradle build or task execution failure."
        }
    }

    fun extractRelevantLogLines(rawLog: String): String {
        val lines = rawLog.lines()
        val hits = lines.filter { line ->
            val l = line.lowercase()
            "error" in l || "exception" in l || "failed" in l || "e: " in l || "unresolved" in l
        }
        return if (hits.isNotEmpty()) hits.takeLast(18).joinToString("\n")
        else lines.takeLast(20).joinToString("\n")
    }

    suspend fun diagnoseFailedRun(
        repo: String,
        run: GitHubWorkflowRun,
        rawLogOverride: String? = null
    ): Result<BuildDiagnosisResult> {
        val logResult = if (rawLogOverride != null) Result.success(rawLogOverride)
        else gitHubClient.fetchRunFailureLogs(run.runId, repo)

        if (logResult.isFailure) {
            return Result.failure(logResult.exceptionOrNull() ?: IllegalStateException("Unable to fetch CI logs"))
        }
        val rawLog = logResult.getOrThrow()
        val (category, quickReason) = classifyBuildLogError(rawLog)
        val snippet = extractRelevantLogLines(rawLog)
        val retriesUsed = localDb.buildRepairHistoryDao().countRetriesForCommit(repo, run.headSha)
        val retryAllowed = retriesUsed < MAX_AUTO_RETRIES

        val aiFix = modelClient.generateText(
            prompt = """
                You are AURA Build Engineer Agent (engineering-devops-automator).
                Repository: $repo (branch: ${run.branch}, commit: ${run.headSha.take(7)}, workflow: ${run.name})
                Detected Error Category: $category ($quickReason)
                Relevant CI Log Lines:
                $snippet

                Provide ONLY:
                1. Exact root cause in 1-2 sentences.
                2. Minimal safe targeted fix (never suggest modifying unrelated files or hardcoding secrets/keystores).
                3. Verification command to run before pushing.
            """.trimIndent(),
            preferReasoning = true
        ).getOrNull()?.text ?: "$quickReason\nInspect lines:\n${snippet.take(400)}"

        val rec = BuildRepairHistoryEntity(
            recordId = "diag_${run.runId}_${UUID.randomUUID().toString().take(6)}",
            repoFullName = repo,
            workflowRunId = run.runId,
            runNumber = run.runNumber,
            branch = run.branch,
            commitSha = run.headSha,
            errorCategory = category,
            diagnosis = "$quickReason | ${snippet.take(400)}",
            proposedFixSummary = aiFix.take(1200),
            repairAttemptCount = retriesUsed,
            status = if (retryAllowed) "DIAGNOSED" else "LIMIT_REACHED"
        )
        localDb.buildRepairHistoryDao().upsert(rec)
        localDb.agentConversationLogDao().insert(
            AgentConversationLogEntity(
                threadId = "ci_run_${run.runId}",
                fromAgentId = "engineering-devops-automator",
                toAgentId = "agents-orchestrator",
                taskType = "TOOL_AUDIT",
                message = "Diagnosed run #${run.runNumber} ($category)",
                deliverableSummary = aiFix.take(1000),
                status = if (retryAllowed) "COMPLETED" else "BLOCKED"
            )
        )
        firestore?.appendAuditLog("CI_BUILD", "BUILD_ENGINEER", "Diagnosed Run #${run.runNumber} ($category)", aiFix.take(400), "SUCCESS")

        return Result.success(
            BuildDiagnosisResult(
                category = category,
                summary = quickReason,
                logSnippet = snippet,
                proposedFix = aiFix,
                retriesUsedForCommit = retriesUsed,
                autoRetryAllowed = retryAllowed
            )
        )
    }

    suspend fun retryBuildWithLimitGuard(
        repo: String,
        run: GitHubWorkflowRun
    ): Result<String> {
        val retriesUsed = localDb.buildRepairHistoryDao().countRetriesForCommit(repo, run.headSha)
        if (retriesUsed >= MAX_AUTO_RETRIES) {
            localDb.buildRepairHistoryDao().upsert(
                BuildRepairHistoryEntity(
                    recordId = "limit_${run.runId}_${UUID.randomUUID().toString().take(6)}",
                    repoFullName = repo,
                    workflowRunId = run.runId,
                    runNumber = run.runNumber,
                    branch = run.branch,
                    commitSha = run.headSha,
                    errorCategory = "RETRY_LIMIT",
                    diagnosis = "Auto-retry cap ($MAX_AUTO_RETRIES) reached for commit ${run.headSha.take(7)}. Manual owner inspection required.",
                    proposedFixSummary = "Prevented endless repair loop.",
                    repairAttemptCount = retriesUsed,
                    status = "LIMIT_REACHED"
                )
            )
            return Result.failure(IllegalStateException("Auto-repair retry limit ($MAX_AUTO_RETRIES) reached for commit ${run.headSha.take(7)} to prevent endless loops."))
        }

        // If backend git workspace is connected, run backend unit tests first
        if (backendClient.isConfigured()) {
            backendClient.runGitTests().onFailure {
                return Result.failure(IllegalStateException("Pre-retry test suite failed on backend: ${it.message}"))
            }
        }

        val rerunRes = gitHubClient.rerunWorkflow(run.runId, repo)
        return if (rerunRes.isSuccess) {
            localDb.buildRepairHistoryDao().upsert(
                BuildRepairHistoryEntity(
                    recordId = "retry_${run.runId}_${UUID.randomUUID().toString().take(6)}",
                    repoFullName = repo,
                    workflowRunId = run.runId,
                    runNumber = run.runNumber,
                    branch = run.branch,
                    commitSha = run.headSha,
                    errorCategory = "RETRIED",
                    diagnosis = "Triggered workflow rerun attempt #${retriesUsed + 1}",
                    proposedFixSummary = "Re-queued GitHub Actions workflow #${run.runId}",
                    repairAttemptCount = retriesUsed + 1,
                    status = "RETRIED"
                )
            )
            Result.success("Triggered safe retry #${retriesUsed + 1}/$MAX_AUTO_RETRIES for Run #${run.runNumber}")
        } else {
            rerunRes
        }
    }

    companion object {
        const val MAX_AUTO_RETRIES = 3
    }
}
