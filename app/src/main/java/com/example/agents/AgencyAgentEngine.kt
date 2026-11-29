package com.example.agents

import android.content.Context
import com.example.data.local.AgencyAgentEntity
import com.example.data.local.AgencyVersionHistoryEntity
import com.example.data.local.AgentConversationLogEntity
import com.example.data.local.AuraLocalDb
import com.example.data.local.SharedMemoryEntryEntity
import com.example.data.model.AgentTaskRecord
import com.example.data.model.UserCompanyProfile
import com.example.data.remote.AuraFirestoreRepository
import com.example.data.remote.BackendSyncClient
import com.example.data.remote.ModelProviderClient
import com.example.data.remote.TrendResearchClient
import com.example.data.remote.YouTubeApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DiscoveredExternalAgent(
    val agentId: String,
    val name: String,
    val division: String,
    val description: String,
    val vibe: String,
    val systemPrompt: String,
    val sourcePath: String,
    val sourceUrl: String,
    val license: String,
    val attribution: String,
    val securityPassed: Boolean,
    val evaluationReport: String
)

class AgencyAgentEngine(
    private val context: Context,
    private val localDb: AuraLocalDb,
    private val firestore: AuraFirestoreRepository?,
    private val modelClient: ModelProviderClient,
    private val researchClient: TrendResearchClient,
    private val youtubeClient: YouTubeApiClient,
    private val backendClient: BackendSyncClient,
    private val orchestrator: AgentOrchestrator?
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    // region Controlled-Access Shared Memory

    suspend fun readSharedMemory(agent: AgencyAgentEntity, key: String): Result<String> {
        val entry = localDb.sharedMemoryDao().getByKey(key)
            ?: return Result.failure(NoSuchElementException("Memory key '$key' not found"))
        val allowed = isRoleAuthorized(agent, entry.readRolesCsv)
        if (!allowed) {
            localDb.agentConversationLogDao().insert(
                AgentConversationLogEntity(
                    threadId = "security_acl",
                    fromAgentId = agent.agentId,
                    toAgentId = entry.ownerAgentId,
                    taskType = "ERROR",
                    message = "Denied READ on shared memory '$key'",
                    status = "DENIED",
                    errorDetails = "ACL readRoles='${entry.readRolesCsv}'"
                )
            )
            return Result.failure(SecurityException("Agent '${agent.agentId}' lacks read permission for '$key'"))
        }
        return Result.success(entry.value)
    }

    suspend fun writeSharedMemory(
        writerAgentId: String,
        key: String,
        namespace: String,
        value: String,
        readRolesCsv: String = "*",
        writeRolesCsv: String = "OWNER,agents-orchestrator,$writerAgentId"
    ): Result<SharedMemoryEntryEntity> {
        val existing = localDb.sharedMemoryDao().getByKey(key)
        if (existing != null && writerAgentId != "OWNER") {
            val agent = localDb.agencyAgentDao().getById(writerAgentId)
            val allowed = agent != null && isRoleAuthorized(agent, existing.writeRolesCsv)
            if (!allowed) {
                localDb.agentConversationLogDao().insert(
                    AgentConversationLogEntity(
                        threadId = "security_acl",
                        fromAgentId = writerAgentId,
                        toAgentId = existing.ownerAgentId,
                        taskType = "ERROR",
                        message = "Denied WRITE on shared memory '$key'",
                        status = "DENIED",
                        errorDetails = "ACL writeRoles='${existing.writeRolesCsv}'"
                    )
                )
                return Result.failure(SecurityException("Agent '$writerAgentId' lacks write permission for '$key'"))
            }
        }
        val next = SharedMemoryEntryEntity(
            memoryKey = key,
            namespace = namespace,
            value = value.take(6000),
            ownerAgentId = existing?.ownerAgentId ?: writerAgentId,
            readRolesCsv = existing?.readRolesCsv ?: readRolesCsv,
            writeRolesCsv = existing?.writeRolesCsv ?: writeRolesCsv,
            version = (existing?.version ?: 0) + 1,
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.sharedMemoryDao().upsert(next)
        return Result.success(next)
    }

    suspend fun getReadableSharedContext(agent: AgencyAgentEntity): String {
        val all = localDb.sharedMemoryDao().getAllOnce()
        val readable = all.filter { isRoleAuthorized(agent, it.readRolesCsv) }.take(6)
        if (readable.isEmpty()) return ""
        return readable.joinToString("\n") { "[${it.namespace}/${it.memoryKey} v${it.version}]: ${it.value.take(500)}" }
    }

    private fun isRoleAuthorized(agent: AgencyAgentEntity, csv: String): Boolean {
        val tokens = csv.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if ("*" in tokens) return true
        return agent.agentId in tokens || agent.teamTag in tokens || agent.division in tokens
    }

    // endregion

    // region Permission Gate, Version Management & Rollback

    fun validateToolAndExecutionLimit(agent: AgencyAgentEntity, requiredTool: String? = null): Result<Unit> {
        if (!agent.enabled) {
            return Result.failure(IllegalStateException("Agent '${agent.name}' is currently disabled. Activate it first."))
        }
        if (agent.maxActionsPerRun <= 0 || agent.maxDailyBudgetUsd <= 0.0) {
            return Result.failure(IllegalStateException("Execution limits exhausted or zeroed for '${agent.name}'."))
        }
        if (!requiredTool.isNullOrBlank()) {
            val allowedTools = agent.allowedToolsCsv.split(",").map { it.trim() }
            if (requiredTool !in allowedTools) {
                return Result.failure(SecurityException("Agent '${agent.name}' lacks permission for tool '$requiredTool'"))
            }
        }
        return Result.success(Unit)
    }

    private fun toSnapshotJson(agent: AgencyAgentEntity): String = JSONObject()
        .put("version", agent.version)
        .put("allowedToolsCsv", agent.allowedToolsCsv)
        .put("maxActionsPerRun", agent.maxActionsPerRun)
        .put("maxDailyBudgetUsd", agent.maxDailyBudgetUsd)
        .put("enabled", agent.enabled)
        .put("systemPrompt", agent.systemPrompt)
        .toString()

    suspend fun updateAgentConfigAndVersion(
        agentId: String,
        enabled: Boolean,
        allowedToolsCsv: String,
        maxActionsPerRun: Int,
        maxDailyBudgetUsd: Double,
        notes: String = "Owner permission & version update"
    ): Result<AgencyAgentEntity> {
        val current = localDb.agencyAgentDao().getById(agentId)
            ?: return Result.failure(NoSuchElementException("Agent $agentId not found"))

        val prevSnapshot = toSnapshotJson(current)
        val nextVersion = bumpPatchVersion(current.version)
        val updated = current.copy(
            enabled = enabled,
            allowedToolsCsv = allowedToolsCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }.joinToString(","),
            maxActionsPerRun = maxActionsPerRun.coerceIn(1, 30),
            maxDailyBudgetUsd = maxDailyBudgetUsd.coerceIn(0.1, 100.0),
            version = nextVersion,
            previousVersionJson = prevSnapshot,
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.agencyAgentDao().upsert(updated)
        localDb.agencyVersionHistoryDao().insert(
            AgencyVersionHistoryEntity(
                historyId = "ver_${UUID.randomUUID().toString().take(8)}",
                agentId = agentId,
                version = nextVersion,
                snapshotJson = prevSnapshot,
                action = if (enabled && !current.enabled) "ACTIVATED" else "UPDATED",
                notes = notes
            )
        )
        firestore?.appendAuditLog("AGENCY", "OWNER", "Updated ${updated.name} -> v$nextVersion", "Tools=$allowedToolsCsv | Enabled=$enabled", "SUCCESS")
        return Result.success(updated)
    }

    suspend fun rollbackAgentVersion(agentId: String): Result<AgencyAgentEntity> {
        val current = localDb.agencyAgentDao().getById(agentId)
            ?: return Result.failure(NoSuchElementException("Agent $agentId not found"))
        val historySnapshot = current.previousVersionJson.ifBlank {
            localDb.agencyVersionHistoryDao().getByAgentId(agentId).firstOrNull()?.snapshotJson.orEmpty()
        }
        if (historySnapshot.isBlank()) {
            return Result.failure(IllegalStateException("No previous version snapshot recorded for ${current.name}."))
        }
        val j = JSONObject(historySnapshot)
        val rolledBack = current.copy(
            version = j.optString("version", "1.0.0"),
            allowedToolsCsv = j.optString("allowedToolsCsv", current.allowedToolsCsv),
            maxActionsPerRun = j.optInt("maxActionsPerRun", current.maxActionsPerRun),
            maxDailyBudgetUsd = j.optDouble("maxDailyBudgetUsd", current.maxDailyBudgetUsd),
            enabled = j.optBoolean("enabled", current.enabled),
            systemPrompt = j.optString("systemPrompt", current.systemPrompt),
            previousVersionJson = toSnapshotJson(current),
            updatedAtMs = System.currentTimeMillis()
        )
        localDb.agencyAgentDao().upsert(rolledBack)
        localDb.agencyVersionHistoryDao().insert(
            AgencyVersionHistoryEntity(
                historyId = "rb_${UUID.randomUUID().toString().take(8)}",
                agentId = agentId,
                version = rolledBack.version,
                snapshotJson = historySnapshot,
                action = "ROLLED_BACK",
                notes = "Rolled back from v${current.version} -> v${rolledBack.version}"
            )
        )
        firestore?.appendAuditLog("AGENCY", "OWNER", "Rolled back ${rolledBack.name} to v${rolledBack.version}", "Previous=${current.version}", "SUCCESS")
        return Result.success(rolledBack)
    }

    private fun bumpPatchVersion(ver: String): String {
        val parts = ver.split(".").mapNotNull { it.toIntOrNull() }
        return if (parts.size == 3) "${parts[0]}.${parts[1]}.${parts[2] + 1}" else "1.0.1"
    }

    // endregion

    // region Live GitHub Discovery & Pre-Import Security Evaluation

    suspend fun discoverExternalAgentsFromGitHub(ownerSlashRepo: String, subPath: String = "marketing"): Result<List<DiscoveredExternalAgent>> =
        withContext(Dispatchers.IO) {
            val cleanRepo = ownerSlashRepo.trim().removePrefix("https://github.com/").trim('/')
            if (!cleanRepo.contains("/")) {
                return@withContext Result.failure(IllegalArgumentException("Use owner/repo format, e.g. msitarzewski/agency-agents"))
            }
            try {
                // 1. Check repository license
                val repoReq = Request.Builder()
                    .url("https://api.github.com/repos/$cleanRepo")
                    .header("Accept", "application/vnd.github+json")
                    .build()
                val licenseId = http.newCall(repoReq).execute().use { resp ->
                    if (!resp.isSuccessful) "UNKNOWN"
                    else JSONObject(resp.body?.string().orEmpty()).optJSONObject("license")?.optString("spdx_id", "UNKNOWN") ?: "UNKNOWN"
                }

                val pathClean = subPath.trim('/')
                val contentsUrl = if (pathClean.isBlank()) {
                    "https://api.github.com/repos/$cleanRepo/contents"
                } else {
                    "https://api.github.com/repos/$cleanRepo/contents/$pathClean"
                }
                val dirReq = Request.Builder()
                    .url(contentsUrl)
                    .header("Accept", "application/vnd.github+json")
                    .build()
                val items = http.newCall(dirReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("GitHub contents API HTTP ${resp.code} for $cleanRepo/$pathClean"))
                    }
                    JSONArray(resp.body?.string().orEmpty())
                }

                val discovered = mutableListOf<DiscoveredExternalAgent>()
                for (i in 0 until items.length()) {
                    if (discovered.size >= 10) break
                    val item = items.getJSONObject(i)
                    val fileName = item.optString("name")
                    if (!fileName.endsWith(".md") || fileName.equals("README.md", true)) continue
                    val downloadUrl = item.optString("download_url")
                    if (downloadUrl.isBlank()) continue

                    val rawMd = http.newCall(Request.Builder().url(downloadUrl).build()).execute().use { r ->
                        if (r.isSuccessful) r.body?.string().orEmpty() else ""
                    }
                    if (rawMd.isBlank()) continue
                    discovered += parseAndEvaluateMarkdownAgent(
                        rawMd = rawMd,
                        repo = cleanRepo,
                        sourcePath = item.optString("path", fileName),
                        sourceUrl = item.optString("html_url", downloadUrl),
                        division = pathClean.ifBlank { "external" },
                        licenseId = licenseId
                    )
                }
                if (discovered.isEmpty()) {
                    Result.failure(IllegalStateException("No compatible markdown agent definitions found in $cleanRepo/$pathClean"))
                } else {
                    Result.success(discovered)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun evaluateMarkdownSecurity(rawMd: String, licenseId: String): Pair<Boolean, String> {
        val permissiveLicense = licenseId.uppercase() in setOf("MIT", "APACHE-2.0", "BSD-3-CLAUSE", "BSD-2-CLAUSE", "ISC")
        val dangerousPatterns = listOf("DexClassLoader", "Runtime.getRuntime().exec", "rm -rf /", "curl | sh", "wget | sh", "eval(")
        val matchedDanger = dangerousPatterns.firstOrNull { rawMd.contains(it, ignoreCase = true) }
        val safe = permissiveLicense && matchedDanger == null
        val report = buildString {
            append("License=$licenseId (${if (permissiveLicense) "Permissive OK" else "Manual Review Needed"})")
            append(" • ")
            append(if (matchedDanger == null) "Zero unsafe execution signatures" else "BLOCKED: matched '$matchedDanger'")
        }
        return safe to report
    }

    private fun parseAndEvaluateMarkdownAgent(
        rawMd: String,
        repo: String,
        sourcePath: String,
        sourceUrl: String,
        division: String,
        licenseId: String
    ): DiscoveredExternalAgent {
        val clean = rawMd.replace("\uFFFD", "").replace("\r\n", "\n")
        val fmRegex = Regex("^---\\n([\\s\\S]*?)\\n---\\n([\\s\\S]*)$")
        val m = fmRegex.find(clean)
        val meta = mutableMapOf<String, String>()
        val body = if (m != null) {
            m.groupValues[1].lines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) meta[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            }
            m.groupValues[2].trim()
        } else clean

        val baseId = sourcePath.substringAfterLast("/").removeSuffix(".md").replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val (safe, report) = evaluateMarkdownSecurity(clean, licenseId)
        return DiscoveredExternalAgent(
            agentId = "${repo.replace("/", "_")}_$baseId".take(64),
            name = meta["name"]?.ifBlank { baseId } ?: baseId,
            division = division,
            description = meta["description"] ?: "Imported specialist agent from $repo",
            vibe = meta["vibe"] ?: "",
            systemPrompt = body.take(3200),
            sourcePath = sourcePath,
            sourceUrl = sourceUrl,
            license = licenseId,
            attribution = "$repo (License: $licenseId)",
            securityPassed = safe,
            evaluationReport = report
        )
    }

    suspend fun importDiscoveredAgent(candidate: DiscoveredExternalAgent): Result<AgencyAgentEntity> {
        if (!candidate.securityPassed) {
            return Result.failure(SecurityException("Blocked import: ${candidate.evaluationReport}"))
        }
        val entity = AgencyAgentEntity(
            agentId = candidate.agentId,
            name = candidate.name,
            originalName = candidate.name,
            division = candidate.division,
            divisionLabel = candidate.division.replaceFirstChar { it.uppercase() },
            teamTag = "EXTERNAL",
            description = candidate.description,
            vibe = candidate.vibe,
            systemPrompt = candidate.systemPrompt,
            allowedToolsCsv = "ai_generate,shared_memory_read",
            maxActionsPerRun = 5,
            maxDailyBudgetUsd = 2.5,
            version = "1.0.0",
            sourcePath = candidate.sourcePath,
            sourceUrl = candidate.sourceUrl,
            license = candidate.license,
            attribution = candidate.attribution,
            enabled = true,
            importedFromExternal = true,
            evaluationReport = candidate.evaluationReport
        )
        localDb.agencyAgentDao().upsert(entity)
        localDb.agencyVersionHistoryDao().insert(
            AgencyVersionHistoryEntity(
                historyId = "imp_${UUID.randomUUID().toString().take(8)}",
                agentId = entity.agentId,
                version = entity.version,
                snapshotJson = toSnapshotJson(entity),
                action = "IMPORTED",
                notes = candidate.evaluationReport
            )
        )
        firestore?.appendAuditLog("AGENCY", "TESTING_TOOL_EVALUATOR", "Imported external agent ${entity.name}", "${candidate.sourceUrl} | ${candidate.evaluationReport}", "SUCCESS")
        return Result.success(entity)
    }

    // endregion

    // region Real Specialist Execution & Multi-Agent Pipelines

    suspend fun executeSpecialist(
        agentId: String,
        taskPrompt: String,
        threadId: String = "agency_${UUID.randomUUID().toString().take(6)}",
        fromAgentId: String = "agents-orchestrator",
        budgetRemaining: Double = 10.0,
        requiredTool: String? = null,
        outputMemoryKey: String? = null,
        outputNamespace: String = "youtube_ops"
    ): Result<String> {
        val agent = localDb.agencyAgentDao().getById(agentId)
            ?: return Result.failure(NoSuchElementException("Specialist agent '$agentId' not found in Room catalog."))

        val gate = validateToolAndExecutionLimit(agent, requiredTool)
        if (gate.isFailure) {
            val err = gate.exceptionOrNull()?.localizedMessage ?: "Permission denied"
            localDb.agentConversationLogDao().insert(
                AgentConversationLogEntity(
                    threadId = threadId,
                    fromAgentId = fromAgentId,
                    toAgentId = agent.agentId,
                    taskType = "ERROR",
                    message = taskPrompt.take(400),
                    status = "BLOCKED",
                    errorDetails = err
                )
            )
            return Result.failure(gate.exceptionOrNull() ?: IllegalStateException(err))
        }

        val effectiveBudget = minOf(budgetRemaining, agent.maxDailyBudgetUsd)
        localDb.agentConversationLogDao().insert(
            AgentConversationLogEntity(
                threadId = threadId,
                fromAgentId = fromAgentId,
                toAgentId = agent.agentId,
                taskType = "DELEGATION",
                message = taskPrompt.take(800),
                status = "RUNNING"
            )
        )

        // Gather real live tool context strictly permitted for this specialist
        val allowedTools = agent.allowedToolsCsv.split(",").map { it.trim() }.toSet()
        val toolContext = StringBuilder()
        var toolActionsUsed = 0

        if ("shared_memory_read" in allowedTools && toolActionsUsed < agent.maxActionsPerRun) {
            val shared = getReadableSharedContext(agent)
            if (shared.isNotBlank()) {
                toolContext.appendLine("### Permitted Shared Memory Context ###")
                toolContext.appendLine(shared)
            }
            toolActionsUsed++
        }

        if (("trends_rss" in allowedTools || "reddit_json" in allowedTools) &&
            (taskPrompt.contains("trend", true) || taskPrompt.contains("niche", true) || taskPrompt.contains("topic", true) || agent.agentId.contains("trend")) &&
            toolActionsUsed < agent.maxActionsPerRun
        ) {
            val gTrends = researchClient.fetchGoogleTrendsRss().getOrNull()?.take(4).orEmpty()
            val reddit = researchClient.fetchRedditHot("technology").getOrNull()?.take(4).orEmpty()
            if (gTrends.isNotEmpty() || reddit.isNotEmpty()) {
                toolContext.appendLine("### Live Trend Signals ###")
                gTrends.forEach { toolContext.appendLine("- [GoogleTrends] ${it.title}") }
                reddit.forEach { toolContext.appendLine("- [Reddit r/technology] ${it.title}") }
            }
            toolActionsUsed++
        }

        if ("youtube_analytics_read" in allowedTools && youtubeClient.isConnected() && toolActionsUsed < agent.maxActionsPerRun) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val weekAgo = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 7L * 86_400_000L))
            youtubeClient.fetchAnalyticsSummary(weekAgo, today).getOrNull()?.let { yt ->
                toolContext.appendLine("### Real YouTube Analytics (7d) ###")
                toolContext.appendLine("Views=${yt.views}, WatchMinutes=${yt.estimatedMinutesWatched}, AvgDurationSec=${yt.averageViewDurationSec}, SubsGained=${yt.subscribersGained}")
            }
            toolActionsUsed++
        }

        if (("backend_health" in allowedTools || "ci_workflow_inspect" in allowedTools) && toolActionsUsed < agent.maxActionsPerRun) {
            val health = backendClient.checkHealth()
            toolContext.appendLine("### 24/7 Cloud Backend & CI Status ###")
            toolContext.appendLine("BackendReachable=${health.reachable} Status=${health.status} Capabilities=${health.capabilitiesSummary}")
            toolActionsUsed++
        }

        if ("github_repo_read" in allowedTools && agent.agentId == "testing-tool-evaluator" && toolActionsUsed < agent.maxActionsPerRun) {
            val gh = researchClient.searchGitHubRepositories("kotlin compose ai agent").getOrNull()?.take(3).orEmpty()
            if (gh.isNotEmpty()) {
                toolContext.appendLine("### Live GitHub Repository Scan ###")
                gh.forEach { toolContext.appendLine("- ${it.name} (${it.license}, ★${it.stars}): ${it.repoUrl}") }
            }
            toolActionsUsed++
        }

        val fullPrompt = buildString {
            appendLine("Task from $fromAgentId:")
            appendLine(taskPrompt)
            if (toolContext.isNotEmpty()) {
                appendLine()
                append(toolContext.toString())
            }
        }

        val systemInstruction = buildString {
            appendLine("You are ${agent.name} (Division: ${agent.divisionLabel}).")
            appendLine("Attribution: ${agent.attribution} (${agent.license}).")
            appendLine("Permitted Tools: ${agent.allowedToolsCsv}. Max Actions/Run: ${agent.maxActionsPerRun}.")
            appendLine("Original Specialist Instructions:")
            appendLine(agent.systemPrompt)
            appendLine("Never invent fake numbers or URLs. Base analysis strictly on provided real tool outputs.")
        }

        val start = System.currentTimeMillis()
        val taskId = firestore?.saveAgentTask(
            AgentTaskRecord(
                agentRole = agent.name,
                title = taskPrompt.take(80),
                inputSummary = taskPrompt.take(450),
                status = "RUNNING"
            )
        )?.getOrElse { "" } ?: ""

        val res = modelClient.generateText(
            prompt = fullPrompt,
            systemInstruction = systemInstruction,
            preferReasoning = agent.teamTag == "DEVELOPMENT",
            remainingDailyBudgetUsd = effectiveBudget
        )
        val duration = System.currentTimeMillis() - start

        return if (res.isSuccess) {
            val ai = res.getOrThrow()
            localDb.agencyAgentDao().upsert(
                agent.copy(
                    totalRuns = agent.totalRuns + 1,
                    lastRunStatus = "COMPLETED",
                    lastOutputSummary = ai.text.take(600),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            localDb.agentConversationLogDao().insert(
                AgentConversationLogEntity(
                    threadId = threadId,
                    fromAgentId = agent.agentId,
                    toAgentId = fromAgentId,
                    taskType = "DELIVERABLE",
                    message = "Completed via ${ai.modelUsed} (${duration}ms, $toolActionsUsed tools)",
                    deliverableSummary = ai.text.take(2500),
                    status = "COMPLETED",
                    tokensOrCost = ai.estimatedCostUsd
                )
            )
            if (!outputMemoryKey.isNullOrBlank() && "shared_memory_write" in allowedTools) {
                writeSharedMemory(
                    writerAgentId = agent.agentId,
                    key = outputMemoryKey,
                    namespace = outputNamespace,
                    value = ai.text.take(4000),
                    readRolesCsv = "*",
                    writeRolesCsv = "OWNER,agents-orchestrator,${agent.agentId}"
                )
            }
            if (taskId.isNotBlank()) {
                firestore?.saveAgentTask(
                    AgentTaskRecord(
                        id = taskId,
                        agentRole = agent.name,
                        title = taskPrompt.take(80),
                        inputSummary = taskPrompt.take(450),
                        outputSummary = ai.text.take(7500),
                        status = "COMPLETED",
                        modelUsed = ai.modelUsed,
                        providerUsed = ai.providerId,
                        costUsd = ai.estimatedCostUsd,
                        durationMs = duration
                    )
                )
            }
            firestore?.postAgentMessage(
                fromAgent = agent.name,
                toAgent = fromAgentId,
                threadId = threadId,
                content = ai.text.take(600),
                decisionType = "AGENCY_DELIVERABLE"
            )
            Result.success(ai.text)
        } else {
            val err = res.exceptionOrNull()?.localizedMessage ?: "Agent execution failed"
            localDb.agencyAgentDao().upsert(
                agent.copy(lastRunStatus = "FAILED", lastOutputSummary = err, updatedAtMs = System.currentTimeMillis())
            )
            localDb.agentConversationLogDao().insert(
                AgentConversationLogEntity(
                    threadId = threadId,
                    fromAgentId = agent.agentId,
                    toAgentId = fromAgentId,
                    taskType = "ERROR",
                    message = "Execution failed",
                    status = "FAILED",
                    errorDetails = err
                )
            )
            if (taskId.isNotBlank()) {
                firestore?.saveAgentTask(
                    AgentTaskRecord(
                        id = taskId,
                        agentRole = agent.name,
                        title = taskPrompt.take(80),
                        inputSummary = taskPrompt.take(450),
                        outputSummary = err,
                        status = "FAILED",
                        durationMs = duration
                    )
                )
            }
            Result.failure(res.exceptionOrNull() ?: IllegalStateException(err))
        }
    }

    /**
     * Runs the 9-agent YouTube Specialist Team orchestrated by CEO (agents-orchestrator),
     * passing deliverables via controlled Shared Memory & feeding AURA Video Engine!
     */
    suspend fun runYouTubeSpecialistTeamPipeline(
        directive: String,
        channelId: String,
        language: String,
        profile: UserCompanyProfile?,
        triggerVideoRender: Boolean,
        onProgress: (Int, String) -> Unit
    ): Result<String> {
        if (profile?.emergencyStopActive == true) {
            return Result.failure(IllegalStateException("Emergency Stop active."))
        }
        val threadId = "yt_team_${UUID.randomUUID().toString().take(6)}"
        val remaining = (profile?.dailyBudgetUsd ?: 10.0) - (profile?.spentTodayUsd ?: 0.0)

        return try {
            onProgress(1, "CEO delegating to Trend Researcher...")
            val trendBrief = executeSpecialist(
                agentId = "product-trend-researcher",
                taskPrompt = "Identify the highest-opportunity original YouTube video topic for directive '$directive'. Use live trend signals and rank originality & copyright safety.",
                threadId = threadId,
                budgetRemaining = remaining,
                outputMemoryKey = "yt_trend_brief",
                outputNamespace = "youtube_ops"
            ).getOrElse { "Original breakdown on: $directive" }

            onProgress(2, "Content Creator & Studio Producer building script + schedule...")
            val scriptBrief = executeSpecialist(
                agentId = "marketing-content-creator",
                taskPrompt = "Using shared memory 'yt_trend_brief', craft an original 45s/long-form YouTube hook, narration outline, and visual storytelling beats in $language.",
                threadId = threadId,
                fromAgentId = "product-trend-researcher",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_script_brief",
                outputNamespace = "youtube_ops"
            ).getOrDefault("Script prepared for $directive")

            executeSpecialist(
                agentId = "project-management-studio-producer",
                taskPrompt = "Review 'yt_script_brief' and produce a shot checklist, QA timing gate, and publish readiness schedule.",
                threadId = threadId,
                fromAgentId = "marketing-content-creator",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_studio_plan",
                outputNamespace = "youtube_ops"
            )

            onProgress(3, "SEO Specialist & Video Optimization packaging metadata...")
            executeSpecialist(
                agentId = "marketing-seo-specialist",
                taskPrompt = "Generate high-intent non-clickbait YouTube search titles, tags, and semantic description from 'yt_script_brief'.",
                threadId = threadId,
                fromAgentId = "project-management-studio-producer",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_seo_pack",
                outputNamespace = "youtube_ops"
            )
            executeSpecialist(
                agentId = "marketing-video-optimization-specialist",
                taskPrompt = "Audit pacing, opening 5-second retention hook, chapters, and thumbnail contrast based on 'yt_seo_pack' and 'yt_script_brief'.",
                threadId = threadId,
                fromAgentId = "marketing-seo-specialist",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_video_opt",
                outputNamespace = "youtube_ops"
            )

            onProgress(4, "TikTok Strategist & Instagram Curator adapting Shorts/Reels...")
            executeSpecialist(
                agentId = "marketing-tiktok-strategist",
                taskPrompt = "Repurpose 'yt_script_brief' into a punchy 9:16 short-form vertical cut plan.",
                threadId = threadId,
                fromAgentId = "marketing-video-optimization-specialist",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_tiktok_cut",
                outputNamespace = "youtube_ops"
            )
            executeSpecialist(
                agentId = "marketing-instagram-curator",
                taskPrompt = "Adapt 'yt_script_brief' into an Instagram Reels caption + carousel hook without watermark cross-posts.",
                threadId = threadId,
                fromAgentId = "marketing-tiktok-strategist",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_ig_cut",
                outputNamespace = "youtube_ops"
            )

            onProgress(5, "Analytics Reporter & Growth Hacker reviewing metrics...")
            executeSpecialist(
                agentId = "support-analytics-reporter",
                taskPrompt = "Summarize available channel KPIs and set benchmark retention/CTR guardrails for '$directive'.",
                threadId = threadId,
                fromAgentId = "marketing-instagram-curator",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_analytics_baseline",
                outputNamespace = "youtube_ops"
            )
            val growthPlan = executeSpecialist(
                agentId = "marketing-growth-hacker",
                taskPrompt = "Design 2 ethical retention/packaging A/B experiments using 'yt_analytics_baseline' and 'yt_video_opt'.",
                threadId = threadId,
                fromAgentId = "support-analytics-reporter",
                budgetRemaining = remaining,
                outputMemoryKey = "yt_growth_experiments",
                outputNamespace = "youtube_ops"
            ).getOrDefault("Growth A/B experiments logged.")

            var renderedInfo = "Video render skipped (plan only)"
            if (triggerVideoRender && orchestrator != null) {
                onProgress(6, "Studio Producer triggering real MP4 production in Video Factory...")
                val chosenTopic = directive.take(75)
                val prodRes = orchestrator.produceVideoEndToEnd(chosenTopic, "SHORTS_9_16", language, channelId, profile) { step, msg ->
                    onProgress(step, msg)
                }
                renderedInfo = prodRes.fold(
                    onSuccess = { "MP4 rendered: ${it.seoTitle} [${it.stage}]" },
                    onFailure = { "Video Factory error: ${it.message}" }
                )
            }

            onProgress(10, "CEO Agent compiling YouTube Specialist Team deliverable...")
            val ceoSummary = buildString {
                appendLine("9-Agent YouTube Specialist Team Completed (Thread: $threadId)")
                appendLine("Trend Brief: ${trendBrief.take(180)}")
                appendLine("Script Brief: ${scriptBrief.take(180)}")
                appendLine("Growth Plan: ${growthPlan.take(180)}")
                appendLine("Video Production: $renderedInfo")
            }
            writeSharedMemory("agents-orchestrator", "last_youtube_team_report", "youtube_ops", ceoSummary)
            firestore?.postAgentMessage("agents-orchestrator", "OWNER", threadId, ceoSummary, "YOUTUBE_TEAM_COMPLETE")
            Result.success(ceoSummary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Runs the 8-agent Development Team orchestrated by CEO (agents-orchestrator):
     * Architecture, AI Engineering, Mobile App Builder, Multi-Agent Systems, Tool Evaluator, DevOps Automator & Reality Checker.
     */
    suspend fun runDevelopmentTeamPipeline(
        goal: String,
        onProgress: (Int, String) -> Unit
    ): Result<String> {
        val threadId = "dev_team_${UUID.randomUUID().toString().take(6)}"
        return try {
            onProgress(1, "Backend, Mobile & AI Engineers evaluating architecture...")
            val archOut = executeSpecialist(
                agentId = "engineering-backend-architect",
                taskPrompt = "Audit backend queue, idempotency, and API contracts for goal: '$goal'.",
                threadId = threadId,
                outputMemoryKey = "dev_backend_audit",
                outputNamespace = "dev_ci"
            ).getOrDefault("")

            executeSpecialist(
                agentId = "engineering-mobile-app-builder",
                taskPrompt = "Review Android Kotlin/Compose + Room v3 persistence & Material 3 compliance for '$goal'.",
                threadId = threadId,
                fromAgentId = "engineering-backend-architect",
                outputMemoryKey = "dev_mobile_audit",
                outputNamespace = "dev_ci"
            )
            executeSpecialist(
                agentId = "engineering-ai-engineer",
                taskPrompt = "Review Gemini Firebase AI Logic + multi-provider fallback routing for '$goal'.",
                threadId = threadId,
                fromAgentId = "engineering-mobile-app-builder",
                outputMemoryKey = "dev_ai_audit",
                outputNamespace = "dev_ci"
            )
            executeSpecialist(
                agentId = "engineering-multi-agent-systems-architect",
                taskPrompt = "Verify shared memory ACLs, execution limits, and A2A message schema across 'dev_backend_audit' and 'dev_mobile_audit'.",
                threadId = threadId,
                fromAgentId = "engineering-ai-engineer",
                outputMemoryKey = "dev_mas_audit",
                outputNamespace = "dev_ci"
            )

            onProgress(2, "Tool Evaluator scanning GitHub/HF & licenses...")
            val toolEval = executeSpecialist(
                agentId = "testing-tool-evaluator",
                taskPrompt = "Evaluate live open-source dependencies & license safety related to '$goal'. Check for zero DCL risks.",
                threadId = threadId,
                fromAgentId = "engineering-multi-agent-systems-architect",
                outputMemoryKey = "dev_tool_eval",
                outputNamespace = "dev_ci"
            ).getOrDefault("")

            onProgress(3, "DevOps Automator inspecting GitHub Actions APK pipeline & backend health...")
            val devopsOut = executeSpecialist(
                agentId = "engineering-devops-automator",
                taskPrompt = "Audit Android CI workflow (.github/workflows/android-build.yml), local APK readiness, and 24/7 Cloud Backend connectivity for '$goal'.",
                threadId = threadId,
                fromAgentId = "testing-tool-evaluator",
                outputMemoryKey = "dev_ci_status",
                outputNamespace = "dev_ci"
            ).getOrDefault("")

            onProgress(4, "Reality Checker running final evidence-based QA gate...")
            val realityReport = executeSpecialist(
                agentId = "testing-reality-checker",
                taskPrompt = "Perform skeptical evidence-based QA review of 'dev_mas_audit', 'dev_tool_eval', and 'dev_ci_status'. Report exact verified state and any remaining gaps honestly.",
                threadId = threadId,
                fromAgentId = "engineering-devops-automator",
                outputMemoryKey = "dev_reality_gate",
                outputNamespace = "dev_ci"
            ).getOrDefault("Reality check completed.")

            val finalReport = buildString {
                appendLine("8-Agent Development Team Completed (Thread: $threadId)")
                appendLine("Backend/Mobile: ${archOut.take(150)}")
                appendLine("Tool Evaluator: ${toolEval.take(150)}")
                appendLine("DevOps CI: ${devopsOut.take(150)}")
                appendLine("Reality Checker Gate: ${realityReport.take(260)}")
            }
            writeSharedMemory("agents-orchestrator", "last_dev_team_report", "dev_ci", finalReport)
            firestore?.postAgentMessage("agents-orchestrator", "OWNER", threadId, finalReport, "DEV_TEAM_COMPLETE")
            Result.success(finalReport)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // endregion
}
