package com.example.core

import android.content.Context
import com.example.data.model.AgentMessageRecord
import com.example.data.model.AgentTaskRecord
import com.example.data.model.AuditLogItem
import com.example.data.model.AutomationSettingRecord
import com.example.data.model.CommunityCommentItem
import com.example.data.model.CompetitorProfile
import com.example.data.model.DiscoveredToolItem
import com.example.data.model.FeatureRequestRecord
import com.example.data.model.ManagedChannel
import com.example.data.model.ToolInstallationRecord
import com.example.data.model.TrendOpportunity
import com.example.data.model.UpdateHistoryRecord
import com.example.data.model.UserCompanyProfile
import com.example.data.model.VideoProductionJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Persistent on-device store used exclusively in Guest / Local Studio Mode
 * ("local_owner") when Cloud Firestore / Google Sign-In is unavailable or skipped.
 * Never claims cloud authentication is active.
 */
class LocalStudioStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _profile = MutableStateFlow(loadProfile())
    private val _channels = MutableStateFlow(loadChannels())
    private val _trends = MutableStateFlow(loadTrends())
    private val _competitors = MutableStateFlow(loadCompetitors())
    private val _productions = MutableStateFlow(loadProductions())
    private val _agentTasks = MutableStateFlow(loadAgentTasks())
    private val _agentMessages = MutableStateFlow(loadAgentMessages())
    private val _comments = MutableStateFlow(loadComments())
    private val _tools = MutableStateFlow(loadTools())
    private val _auditLogs = MutableStateFlow(loadAuditLogs())
    private val _automationSettings = MutableStateFlow(loadAutomationSettings())
    private val _featureRequests = MutableStateFlow(loadFeatureRequests())
    private val _toolInstallations = MutableStateFlow(loadToolInstallations())
    private val _updateHistory = MutableStateFlow(loadUpdateHistory())

    fun observeProfile(): Flow<UserCompanyProfile> = _profile.asStateFlow()
    fun observeChannels(): Flow<List<ManagedChannel>> = _channels.asStateFlow()
    fun observeTrends(): Flow<List<TrendOpportunity>> = _trends.asStateFlow()
    fun observeCompetitors(): Flow<List<CompetitorProfile>> = _competitors.asStateFlow()
    fun observeProductions(): Flow<List<VideoProductionJob>> = _productions.asStateFlow()
    fun observeAgentTasks(): Flow<List<AgentTaskRecord>> = _agentTasks.asStateFlow()
    fun observeAgentMessages(): Flow<List<AgentMessageRecord>> = _agentMessages.asStateFlow()
    fun observeComments(): Flow<List<CommunityCommentItem>> = _comments.asStateFlow()
    fun observeTools(): Flow<List<DiscoveredToolItem>> = _tools.asStateFlow()
    fun observeAuditLogs(): Flow<List<AuditLogItem>> = _auditLogs.asStateFlow()
    fun observeAutomationSettings(): Flow<List<AutomationSettingRecord>> = _automationSettings.asStateFlow()
    fun observeFeatureRequests(): Flow<List<FeatureRequestRecord>> = _featureRequests.asStateFlow()
    fun observeToolInstallations(): Flow<List<ToolInstallationRecord>> = _toolInstallations.asStateFlow()
    fun observeUpdateHistory(): Flow<List<UpdateHistoryRecord>> = _updateHistory.asStateFlow()

    @Synchronized
    fun updateProfile(
        companyName: String? = null,
        automationEnabled: Boolean? = null,
        dailyVideoLimit: Int? = null,
        dailyBudgetUsd: Double? = null,
        spentTodayUsd: Double? = null,
        publishingMode: String? = null,
        emergencyStopActive: Boolean? = null,
        preferredPublishHours: List<Int>? = null,
        allowedCategories: List<String>? = null
    ): UserCompanyProfile {
        val cur = _profile.value
        val updated = cur.copy(
            companyName = companyName?.trim()?.take(100)?.ifBlank { "AURA Local Studio" } ?: cur.companyName,
            automationEnabled = automationEnabled ?: cur.automationEnabled,
            dailyVideoLimit = dailyVideoLimit?.coerceIn(1, 20) ?: cur.dailyVideoLimit,
            dailyBudgetUsd = dailyBudgetUsd?.coerceIn(0.0, 5000.0) ?: cur.dailyBudgetUsd,
            spentTodayUsd = spentTodayUsd?.coerceAtLeast(0.0) ?: cur.spentTodayUsd,
            publishingMode = publishingMode?.takeIf {
                it in setOf("AUTONOMOUS", "APPROVAL_REQUIRED", "DRAFT_ONLY")
            } ?: cur.publishingMode,
            emergencyStopActive = emergencyStopActive ?: cur.emergencyStopActive,
            preferredPublishHours = preferredPublishHours?.take(24) ?: cur.preferredPublishHours,
            allowedCategories = allowedCategories?.take(30) ?: cur.allowedCategories
        )
        _profile.value = updated
        saveProfile(updated)
        return updated
    }

    @Synchronized
    fun saveChannel(channel: ManagedChannel): String {
        val id = channel.id.ifBlank { "local_ch_${UUID.randomUUID().toString().take(8)}" }
        val item = channel.copy(id = id, userId = LOCAL_UID)
        val list = _channels.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }
        _channels.value = list
        saveJsonArray(KEY_CHANNELS, list.map { ch ->
            JSONObject().apply {
                put("id", ch.id)
                put("channelTitle", ch.channelTitle)
                put("niche", ch.niche)
                put("handle", ch.handle)
                put("description", ch.description)
                put("keywords", JSONArray(ch.keywords))
                put("youtubeChannelId", ch.youtubeChannelId)
                put("connectionStatus", ch.connectionStatus)
                put("subscriberCount", ch.subscriberCount)
                put("viewCount", ch.viewCount)
                put("videoCount", ch.videoCount)
                put("targetLanguage", ch.targetLanguage)
                put("brandPaletteHex", ch.brandPaletteHex)
                put("playlists", JSONArray(ch.playlists))
                put("setupStepsCompleted", JSONArray(ch.setupStepsCompleted))
            }
        })
        return id
    }

    @Synchronized
    fun saveTrend(trend: TrendOpportunity): String {
        val id = trend.id.ifBlank { "local_tr_${UUID.randomUUID().toString().take(8)}" }
        val item = trend.copy(id = id, userId = LOCAL_UID)
        val list = _trends.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(80)
        _trends.value = list
        saveJsonArray(KEY_TRENDS, list.map { t ->
            JSONObject().apply {
                put("id", t.id)
                put("channelId", t.channelId)
                put("topic", t.topic)
                put("source", t.source)
                put("format", t.format)
                put("momentumScore", t.momentumScore)
                put("competitionScore", t.competitionScore)
                put("demandScore", t.demandScore)
                put("originalityScore", t.originalityScore)
                put("estimatedCostUsd", t.estimatedCostUsd)
                put("copyrightRiskScore", t.copyrightRiskScore)
                put("relevanceScore", t.relevanceScore)
                put("overallRankScore", t.overallRankScore)
                put("summary", t.summary)
                put("status", t.status)
            }
        })
        return id
    }

    @Synchronized
    fun saveCompetitor(competitor: CompetitorProfile): String {
        val id = competitor.id.ifBlank { "local_comp_${UUID.randomUUID().toString().take(8)}" }
        val item = competitor.copy(id = id, userId = LOCAL_UID)
        val list = _competitors.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(40)
        _competitors.value = list
        saveJsonArray(KEY_COMPETITORS, list.map { c ->
            JSONObject().apply {
                put("id", c.id)
                put("channelId", c.channelId)
                put("competitorName", c.competitorName)
                put("competitorYtId", c.competitorYtId)
                put("niche", c.niche)
                put("uploadFrequency", c.uploadFrequency)
                put("avgDurationSec", c.avgDurationSec)
                put("engagementRate", c.engagementRate)
                put("popularTopics", JSONArray(c.popularTopics))
                put("thumbnailPatterns", c.thumbnailPatterns)
                put("contentGaps", JSONArray(c.contentGaps))
                put("originalStrategy", c.originalStrategy)
            }
        })
        return id
    }

    @Synchronized
    fun saveProduction(job: VideoProductionJob): String {
        val id = job.id.ifBlank { "local_prod_${UUID.randomUUID().toString().take(8)}" }
        val item = job.copy(id = id, userId = LOCAL_UID)
        val list = _productions.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(60)
        _productions.value = list
        saveJsonArray(KEY_PRODUCTIONS, list.map { j ->
            JSONObject().apply {
                put("id", j.id)
                put("channelId", j.channelId)
                put("topic", j.topic)
                put("format", j.format)
                put("language", j.language)
                put("stage", j.stage)
                put("hook", j.hook)
                put("script", j.script)
                put("storyboardJson", j.storyboardJson)
                put("factCheckNotes", j.factCheckNotes)
                put("seoTitle", j.seoTitle)
                put("seoDescription", j.seoDescription)
                put("seoTags", JSONArray(j.seoTags))
                put("seoHashtags", JSONArray(j.seoHashtags))
                put("chaptersText", j.chaptersText)
                put("pinnedComment", j.pinnedComment)
                put("thumbnailText", j.thumbnailText)
                put("abTitleVariants", JSONArray(j.abTitleVariants))
                put("localMp4Path", j.localMp4Path)
                put("localThumbnailPath", j.localThumbnailPath)
                put("youtubeVideoId", j.youtubeVideoId)
                put("visibility", j.visibility)
                put("scheduledPublishAt", j.scheduledPublishAt)
                put("qaPassed", j.qaPassed)
                put("copyrightRiskNotes", j.copyrightRiskNotes)
                put("costUsd", j.costUsd)
                put("errorMessage", j.errorMessage)
            }
        })
        return id
    }

    @Synchronized
    fun saveAgentTask(task: AgentTaskRecord): String {
        val id = task.id.ifBlank { "local_task_${UUID.randomUUID().toString().take(8)}" }
        val item = task.copy(id = id, userId = LOCAL_UID)
        val list = _agentTasks.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(100)
        _agentTasks.value = list
        saveJsonArray(KEY_AGENT_TASKS, list.map { t ->
            JSONObject().apply {
                put("id", t.id)
                put("agentRole", t.agentRole)
                put("title", t.title)
                put("inputSummary", t.inputSummary)
                put("outputSummary", t.outputSummary)
                put("status", t.status)
                put("modelUsed", t.modelUsed)
                put("providerUsed", t.providerUsed)
                put("costUsd", t.costUsd)
                put("durationMs", t.durationMs)
            }
        })
        return id
    }

    @Synchronized
    fun postAgentMessage(
        fromAgent: String,
        toAgent: String,
        threadId: String,
        content: String,
        decisionType: String
    ): String {
        val id = "local_msg_${UUID.randomUUID().toString().take(8)}"
        val item = AgentMessageRecord(
            id = id,
            userId = LOCAL_UID,
            fromAgent = fromAgent.take(80).ifBlank { "AURA" },
            toAgent = toAgent.take(80).ifBlank { "OWNER" },
            threadId = threadId.take(128).ifBlank { "aura_main" },
            content = content.take(8000).ifBlank { "..." },
            decisionType = decisionType.take(60)
        )
        val list = (listOf(item) + _agentMessages.value).take(150)
        _agentMessages.value = list
        saveJsonArray(KEY_AGENT_MESSAGES, list.map { m ->
            JSONObject().apply {
                put("id", m.id)
                put("fromAgent", m.fromAgent)
                put("toAgent", m.toAgent)
                put("threadId", m.threadId)
                put("content", m.content)
                put("decisionType", m.decisionType)
            }
        })
        return id
    }

    @Synchronized
    fun saveComment(comment: CommunityCommentItem): String {
        val id = comment.id.ifBlank { "local_cmt_${UUID.randomUUID().toString().take(8)}" }
        val item = comment.copy(id = id, userId = LOCAL_UID)
        val list = _comments.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(80)
        _comments.value = list
        saveJsonArray(KEY_COMMENTS, list.map { c ->
            JSONObject().apply {
                put("id", c.id)
                put("channelId", c.channelId)
                put("videoId", c.videoId)
                put("ytCommentId", c.ytCommentId)
                put("authorName", c.authorName)
                put("commentText", c.commentText)
                put("category", c.category)
                put("suggestedReply", c.suggestedReply)
                put("suggestedTopic", c.suggestedTopic)
                put("replyStatus", c.replyStatus)
            }
        })
        return id
    }

    @Synchronized
    fun saveTool(tool: DiscoveredToolItem): String {
        val id = tool.id.ifBlank { "local_tool_${UUID.randomUUID().toString().take(8)}" }
        val item = tool.copy(id = id, userId = LOCAL_UID)
        val list = _tools.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(80)
        _tools.value = list
        saveJsonArray(KEY_TOOLS, list.map { t ->
            JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("sourcePlatform", t.sourcePlatform)
                put("repoUrl", t.repoUrl)
                put("license", t.license)
                put("stars", t.stars)
                put("hardwareReq", t.hardwareReq)
                put("securityStatus", t.securityStatus)
                put("compatibilityResult", t.compatibilityResult)
                put("technicalReport", t.technicalReport)
                put("enabled", t.enabled)
            }
        })
        return id
    }

    @Synchronized
    fun appendAuditLog(
        category: String,
        actor: String,
        action: String,
        details: String,
        status: String,
        costUsd: Double
    ): String {
        val id = "local_audit_${UUID.randomUUID().toString().take(8)}"
        val item = AuditLogItem(
            id = id,
            userId = LOCAL_UID,
            category = category.take(60).ifBlank { "SYSTEM" },
            actor = actor.take(80).ifBlank { "AURA" },
            action = action.take(240).ifBlank { "Action" },
            details = CryptoVault.redactSecretsForLogs(details.take(4000)),
            status = status,
            costUsd = costUsd
        )
        val list = (listOf(item) + _auditLogs.value).take(150)
        _auditLogs.value = list
        saveJsonArray(KEY_AUDIT_LOGS, list.map { l ->
            JSONObject().apply {
                put("id", l.id)
                put("category", l.category)
                put("actor", l.actor)
                put("action", l.action)
                put("details", l.details)
                put("status", l.status)
                put("costUsd", l.costUsd)
            }
        })
        return id
    }

    @Synchronized
    fun saveAutomationSetting(setting: AutomationSettingRecord): String {
        val id = setting.id.ifBlank { setting.settingKey.ifBlank { "local_set_${UUID.randomUUID().toString().take(8)}" } }
        val item = setting.copy(id = id, userId = LOCAL_UID)
        val list = _automationSettings.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(80)
        _automationSettings.value = list
        saveJsonArray(KEY_AUTOMATION_SETTINGS, list.map { s ->
            JSONObject().apply {
                put("id", s.id)
                put("settingKey", s.settingKey)
                put("scope", s.scope)
                put("enabled", s.enabled)
                put("publishingMode", s.publishingMode)
                put("dailyVideoLimit", s.dailyVideoLimit)
                put("dailyBudgetUsd", s.dailyBudgetUsd)
                put("monitoredFolderId", s.monitoredFolderId)
                put("monitoredFolderName", s.monitoredFolderName)
                put("excludePatterns", s.excludePatterns)
                put("scheduleCron", s.scheduleCron)
                put("preferredHoursCsv", s.preferredHoursCsv)
                put("notes", s.notes)
            }
        })
        return id
    }

    @Synchronized
    fun saveFeatureRequest(request: FeatureRequestRecord): String {
        val id = request.id.ifBlank { request.featureKey.ifBlank { "local_req_${UUID.randomUUID().toString().take(8)}" } }
        val item = request.copy(id = id, userId = LOCAL_UID)
        val list = _featureRequests.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(100)
        _featureRequests.value = list
        saveJsonArray(KEY_FEATURE_REQUESTS, list.map { r ->
            JSONObject().apply {
                put("id", r.id)
                put("featureKey", r.featureKey)
                put("title", r.title)
                put("description", r.description)
                put("category", r.category)
                put("priority", r.priority)
                put("status", r.status)
                put("testStatus", r.testStatus)
                put("notes", r.notes)
            }
        })
        return id
    }

    @Synchronized
    fun saveToolInstallation(record: ToolInstallationRecord): String {
        val id = record.id.ifBlank { "local_inst_${UUID.randomUUID().toString().take(8)}" }
        val item = record.copy(id = id, userId = LOCAL_UID)
        val list = _toolInstallations.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(120)
        _toolInstallations.value = list
        saveJsonArray(KEY_TOOL_INSTALLATIONS, list.map { t ->
            JSONObject().apply {
                put("id", t.id)
                put("toolId", t.toolId)
                put("toolName", t.toolName)
                put("sourcePlatform", t.sourcePlatform)
                put("version", t.version)
                put("category", t.category)
                put("installStatus", t.installStatus)
                put("license", t.license)
                put("securityStatus", t.securityStatus)
                put("rollbackVersion", t.rollbackVersion)
                put("notes", t.notes)
            }
        })
        return id
    }

    @Synchronized
    fun saveUpdateHistory(record: UpdateHistoryRecord): String {
        val id = record.id.ifBlank { record.updateId.ifBlank { "local_upd_${UUID.randomUUID().toString().take(8)}" } }
        val item = record.copy(id = id, userId = LOCAL_UID, updateId = record.updateId.ifBlank { id })
        val list = _updateHistory.value.filterNot { it.id == id }.toMutableList().apply { add(0, item) }.take(80)
        _updateHistory.value = list
        saveJsonArray(KEY_UPDATE_HISTORY, list.map { u ->
            JSONObject().apply {
                put("id", u.id)
                put("updateId", u.updateId)
                put("packageId", u.packageId)
                put("versionTag", u.versionTag)
                put("versionCode", u.versionCode)
                put("apkSha256", u.apkSha256)
                put("signatureMatched", u.signatureMatched)
                put("backupPath", u.backupPath)
                put("status", u.status)
                put("notes", u.notes)
            }
        })
        return id
    }

    @Synchronized
    fun deleteItem(subcollection: String, docId: String) {
        when (subcollection) {
            "channels" -> _channels.value = _channels.value.filterNot { it.id == docId }
            "trends" -> _trends.value = _trends.value.filterNot { it.id == docId }
            "competitors" -> _competitors.value = _competitors.value.filterNot { it.id == docId }
            "productions" -> _productions.value = _productions.value.filterNot { it.id == docId }
            "discovered_tools" -> _tools.value = _tools.value.filterNot { it.id == docId }
            "community_comments" -> _comments.value = _comments.value.filterNot { it.id == docId }
            "automation_settings" -> _automationSettings.value = _automationSettings.value.filterNot { it.id == docId }
            "feature_requests" -> _featureRequests.value = _featureRequests.value.filterNot { it.id == docId }
            "tool_installations" -> _toolInstallations.value = _toolInstallations.value.filterNot { it.id == docId }
            "update_history" -> _updateHistory.value = _updateHistory.value.filterNot { it.id == docId }
        }
    }

    private fun saveProfile(profile: UserCompanyProfile) {
        val o = JSONObject().apply {
            put("companyName", profile.companyName)
            put("automationEnabled", profile.automationEnabled)
            put("dailyVideoLimit", profile.dailyVideoLimit)
            put("dailyBudgetUsd", profile.dailyBudgetUsd)
            put("spentTodayUsd", profile.spentTodayUsd)
            put("preferredPublishHours", JSONArray(profile.preferredPublishHours))
            put("allowedCategories", JSONArray(profile.allowedCategories))
            put("publishingMode", profile.publishingMode)
            put("emergencyStopActive", profile.emergencyStopActive)
        }
        prefs.edit().putString(KEY_PROFILE, o.toString()).commit()
    }

    private fun loadProfile(): UserCompanyProfile {
        val raw = prefs.getString(KEY_PROFILE, null)
            ?: return UserCompanyProfile(
                userId = LOCAL_UID,
                email = "",
                displayName = "Local Studio Owner (Guest)",
                companyName = "AURA Local Studio"
            )
        return runCatching {
            val o = JSONObject(raw)
            UserCompanyProfile(
                userId = LOCAL_UID,
                email = "",
                displayName = "Local Studio Owner (Guest)",
                companyName = o.optString("companyName", "AURA Local Studio"),
                automationEnabled = o.optBoolean("automationEnabled", false),
                dailyVideoLimit = o.optInt("dailyVideoLimit", 2),
                dailyBudgetUsd = o.optDouble("dailyBudgetUsd", 10.0),
                spentTodayUsd = o.optDouble("spentTodayUsd", 0.0),
                preferredPublishHours = o.optJSONArray("preferredPublishHours")?.let { arr ->
                    (0 until arr.length()).map { arr.optInt(it) }
                } ?: listOf(9, 15, 20),
                allowedCategories = o.optJSONArray("allowedCategories")?.let { arr ->
                    (0 until arr.length()).map { arr.optString(it) }
                } ?: listOf("Education", "Technology", "Science"),
                publishingMode = o.optString("publishingMode", "APPROVAL_REQUIRED"),
                emergencyStopActive = o.optBoolean("emergencyStopActive", false)
            )
        }.getOrElse {
            UserCompanyProfile(
                userId = LOCAL_UID,
                displayName = "Local Studio Owner (Guest)",
                companyName = "AURA Local Studio"
            )
        }
    }

    private fun loadChannels(): List<ManagedChannel> = readJsonArray(KEY_CHANNELS).map { o ->
        ManagedChannel(
            id = o.optString("id"),
            userId = LOCAL_UID,
            channelTitle = o.optString("channelTitle"),
            niche = o.optString("niche"),
            handle = o.optString("handle"),
            description = o.optString("description"),
            keywords = jsonStringList(o.optJSONArray("keywords")),
            youtubeChannelId = o.optString("youtubeChannelId"),
            connectionStatus = o.optString("connectionStatus", "DRAFT"),
            subscriberCount = o.optLong("subscriberCount"),
            viewCount = o.optLong("viewCount"),
            videoCount = o.optLong("videoCount"),
            targetLanguage = o.optString("targetLanguage", "English"),
            brandPaletteHex = o.optString("brandPaletteHex", "#00E5FF"),
            playlists = jsonStringList(o.optJSONArray("playlists")),
            setupStepsCompleted = jsonStringList(o.optJSONArray("setupStepsCompleted"))
        )
    }

    private fun loadTrends(): List<TrendOpportunity> = readJsonArray(KEY_TRENDS).map { o ->
        TrendOpportunity(
            id = o.optString("id"),
            userId = LOCAL_UID,
            channelId = o.optString("channelId"),
            topic = o.optString("topic"),
            source = o.optString("source", "YOUTUBE"),
            format = o.optString("format", "SHORTS_9_16"),
            momentumScore = o.optDouble("momentumScore"),
            competitionScore = o.optDouble("competitionScore"),
            demandScore = o.optDouble("demandScore"),
            originalityScore = o.optDouble("originalityScore"),
            estimatedCostUsd = o.optDouble("estimatedCostUsd"),
            copyrightRiskScore = o.optDouble("copyrightRiskScore"),
            relevanceScore = o.optDouble("relevanceScore"),
            overallRankScore = o.optDouble("overallRankScore"),
            summary = o.optString("summary"),
            status = o.optString("status", "DISCOVERED")
        )
    }

    private fun loadCompetitors(): List<CompetitorProfile> = readJsonArray(KEY_COMPETITORS).map { o ->
        CompetitorProfile(
            id = o.optString("id"),
            userId = LOCAL_UID,
            channelId = o.optString("channelId"),
            competitorName = o.optString("competitorName"),
            competitorYtId = o.optString("competitorYtId"),
            niche = o.optString("niche"),
            uploadFrequency = o.optString("uploadFrequency"),
            avgDurationSec = o.optInt("avgDurationSec"),
            engagementRate = o.optDouble("engagementRate"),
            popularTopics = jsonStringList(o.optJSONArray("popularTopics")),
            thumbnailPatterns = o.optString("thumbnailPatterns"),
            contentGaps = jsonStringList(o.optJSONArray("contentGaps")),
            originalStrategy = o.optString("originalStrategy")
        )
    }

    private fun loadProductions(): List<VideoProductionJob> = readJsonArray(KEY_PRODUCTIONS).map { o ->
        VideoProductionJob(
            id = o.optString("id"),
            userId = LOCAL_UID,
            channelId = o.optString("channelId"),
            topic = o.optString("topic"),
            format = o.optString("format", "SHORTS_9_16"),
            language = o.optString("language", "English"),
            stage = o.optString("stage", "IDEA"),
            hook = o.optString("hook"),
            script = o.optString("script"),
            storyboardJson = o.optString("storyboardJson"),
            factCheckNotes = o.optString("factCheckNotes"),
            seoTitle = o.optString("seoTitle"),
            seoDescription = o.optString("seoDescription"),
            seoTags = jsonStringList(o.optJSONArray("seoTags")),
            seoHashtags = jsonStringList(o.optJSONArray("seoHashtags")),
            chaptersText = o.optString("chaptersText"),
            pinnedComment = o.optString("pinnedComment"),
            thumbnailText = o.optString("thumbnailText"),
            abTitleVariants = jsonStringList(o.optJSONArray("abTitleVariants")),
            localMp4Path = o.optString("localMp4Path"),
            localThumbnailPath = o.optString("localThumbnailPath"),
            youtubeVideoId = o.optString("youtubeVideoId"),
            visibility = o.optString("visibility", "PRIVATE"),
            scheduledPublishAt = o.optString("scheduledPublishAt"),
            qaPassed = o.optBoolean("qaPassed", false),
            copyrightRiskNotes = o.optString("copyrightRiskNotes"),
            costUsd = o.optDouble("costUsd", 0.0),
            errorMessage = o.optString("errorMessage")
        )
    }

    private fun loadAgentTasks(): List<AgentTaskRecord> = readJsonArray(KEY_AGENT_TASKS).map { o ->
        AgentTaskRecord(
            id = o.optString("id"),
            userId = LOCAL_UID,
            agentRole = o.optString("agentRole"),
            title = o.optString("title"),
            inputSummary = o.optString("inputSummary"),
            outputSummary = o.optString("outputSummary"),
            status = o.optString("status", "COMPLETED"),
            modelUsed = o.optString("modelUsed"),
            providerUsed = o.optString("providerUsed"),
            costUsd = o.optDouble("costUsd", 0.0),
            durationMs = o.optLong("durationMs", 0L)
        )
    }

    private fun loadAgentMessages(): List<AgentMessageRecord> = readJsonArray(KEY_AGENT_MESSAGES).map { o ->
        AgentMessageRecord(
            id = o.optString("id"),
            userId = LOCAL_UID,
            fromAgent = o.optString("fromAgent"),
            toAgent = o.optString("toAgent"),
            threadId = o.optString("threadId", "aura_main"),
            content = o.optString("content"),
            decisionType = o.optString("decisionType", "MESSAGE")
        )
    }

    private fun loadComments(): List<CommunityCommentItem> = readJsonArray(KEY_COMMENTS).map { o ->
        CommunityCommentItem(
            id = o.optString("id"),
            userId = LOCAL_UID,
            channelId = o.optString("channelId"),
            videoId = o.optString("videoId"),
            ytCommentId = o.optString("ytCommentId"),
            authorName = o.optString("authorName"),
            commentText = o.optString("commentText"),
            category = o.optString("category", "QUESTION"),
            suggestedReply = o.optString("suggestedReply"),
            suggestedTopic = o.optString("suggestedTopic"),
            replyStatus = o.optString("replyStatus", "PENDING")
        )
    }

    private fun loadTools(): List<DiscoveredToolItem> = readJsonArray(KEY_TOOLS).map { o ->
        DiscoveredToolItem(
            id = o.optString("id"),
            userId = LOCAL_UID,
            name = o.optString("name"),
            sourcePlatform = o.optString("sourcePlatform"),
            repoUrl = o.optString("repoUrl"),
            license = o.optString("license"),
            stars = o.optLong("stars"),
            hardwareReq = o.optString("hardwareReq"),
            securityStatus = o.optString("securityStatus", "NEEDS_REVIEW"),
            compatibilityResult = o.optString("compatibilityResult"),
            technicalReport = o.optString("technicalReport"),
            enabled = o.optBoolean("enabled", false)
        )
    }

    private fun loadAuditLogs(): List<AuditLogItem> = readJsonArray(KEY_AUDIT_LOGS).map { o ->
        AuditLogItem(
            id = o.optString("id"),
            userId = LOCAL_UID,
            category = o.optString("category"),
            actor = o.optString("actor"),
            action = o.optString("action"),
            details = o.optString("details"),
            status = o.optString("status", "SUCCESS"),
            costUsd = o.optDouble("costUsd", 0.0)
        )
    }

    private fun loadAutomationSettings(): List<AutomationSettingRecord> = readJsonArray(KEY_AUTOMATION_SETTINGS).map { o ->
        AutomationSettingRecord(
            id = o.optString("id"),
            userId = LOCAL_UID,
            settingKey = o.optString("settingKey"),
            scope = o.optString("scope", "GLOBAL"),
            enabled = o.optBoolean("enabled", false),
            publishingMode = o.optString("publishingMode", "APPROVAL_REQUIRED"),
            dailyVideoLimit = o.optInt("dailyVideoLimit", 2),
            dailyBudgetUsd = o.optDouble("dailyBudgetUsd", 10.0),
            monitoredFolderId = o.optString("monitoredFolderId"),
            monitoredFolderName = o.optString("monitoredFolderName"),
            excludePatterns = o.optString("excludePatterns"),
            scheduleCron = o.optString("scheduleCron"),
            preferredHoursCsv = o.optString("preferredHoursCsv"),
            notes = o.optString("notes")
        )
    }

    private fun loadFeatureRequests(): List<FeatureRequestRecord> = readJsonArray(KEY_FEATURE_REQUESTS).map { o ->
        FeatureRequestRecord(
            id = o.optString("id"),
            userId = LOCAL_UID,
            featureKey = o.optString("featureKey"),
            title = o.optString("title"),
            description = o.optString("description"),
            category = o.optString("category", "AUTOMATION"),
            priority = o.optString("priority", "MEDIUM"),
            status = o.optString("status", "REQUESTED"),
            testStatus = o.optString("testStatus", "PENDING"),
            notes = o.optString("notes")
        )
    }

    private fun loadToolInstallations(): List<ToolInstallationRecord> = readJsonArray(KEY_TOOL_INSTALLATIONS).map { o ->
        ToolInstallationRecord(
            id = o.optString("id"),
            userId = LOCAL_UID,
            toolId = o.optString("toolId"),
            toolName = o.optString("toolName"),
            sourcePlatform = o.optString("sourcePlatform", "LOCAL_CREATED"),
            version = o.optString("version", "1.0.0"),
            category = o.optString("category", "Productivity"),
            installStatus = o.optString("installStatus", "INSTALLED"),
            license = o.optString("license"),
            securityStatus = o.optString("securityStatus", "VERIFIED"),
            rollbackVersion = o.optString("rollbackVersion"),
            notes = o.optString("notes")
        )
    }

    private fun loadUpdateHistory(): List<UpdateHistoryRecord> = readJsonArray(KEY_UPDATE_HISTORY).map { o ->
        UpdateHistoryRecord(
            id = o.optString("id"),
            userId = LOCAL_UID,
            updateId = o.optString("updateId"),
            packageId = o.optString("packageId"),
            versionTag = o.optString("versionTag"),
            versionCode = o.optInt("versionCode", 0),
            apkSha256 = o.optString("apkSha256"),
            signatureMatched = o.optBoolean("signatureMatched", false),
            backupPath = o.optString("backupPath"),
            status = o.optString("status", "CHECKED"),
            notes = o.optString("notes")
        )
    }

    private fun saveJsonArray(key: String, objects: List<JSONObject>) {
        val arr = JSONArray()
        objects.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).commit()
    }

    private fun readJsonArray(key: String): List<JSONObject> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }
    }

    companion object {
        const val LOCAL_UID = "local_owner"
        private const val PREFS_NAME = "aura_local_guest_studio_v1"
        private const val KEY_PROFILE = "profile_json"
        private const val KEY_CHANNELS = "channels_json"
        private const val KEY_TRENDS = "trends_json"
        private const val KEY_COMPETITORS = "competitors_json"
        private const val KEY_PRODUCTIONS = "productions_json"
        private const val KEY_AGENT_TASKS = "agent_tasks_json"
        private const val KEY_AGENT_MESSAGES = "agent_messages_json"
        private const val KEY_COMMENTS = "comments_json"
        private const val KEY_TOOLS = "tools_json"
        private const val KEY_AUDIT_LOGS = "audit_logs_json"
        private const val KEY_AUTOMATION_SETTINGS = "automation_settings_json"
        private const val KEY_FEATURE_REQUESTS = "feature_requests_json"
        private const val KEY_TOOL_INSTALLATIONS = "tool_installations_json"
        private const val KEY_UPDATE_HISTORY = "update_history_json"
    }
}
