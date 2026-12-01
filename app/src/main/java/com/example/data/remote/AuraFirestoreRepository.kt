package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.core.LocalStudioStore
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
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AuraFirestoreRepository(
    private val db: FirebaseFirestore?,
    private val auth: FirebaseAuth? = null,
    private val localStudioStore: LocalStudioStore? = null
) {
    constructor(context: Context) : this(
        db = resolveFirestoreInstance(context),
        auth = if (runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)) {
            runCatching { Firebase.auth }.getOrNull()
        } else null
    )

    private fun useLocalGuestStore(): Boolean = localStudioStore != null && auth?.currentUser == null

    private fun requireDb(): FirebaseFirestore {
        return db ?: throw IllegalStateException("Cloud Firestore is not configured in this build.")
    }

    private fun requireUserId(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun userDoc(uid: String) = requireDb().collection("users").document(uid)

    private fun <T> observeUserSubcollection(
        subcollection: String,
        clazz: Class<T>,
        orderByField: String = "createdAt",
        limitCount: Long = 100
    ): Flow<List<T>> = flow {
        if (db == null || auth?.currentUser == null) {
            emit(emptyList())
            return@flow
        }
        val uid = requireUserId()
        val path = "users/$uid/$subcollection"
        emitAll(
            userDoc(uid).collection(subcollection)
                .orderBy(orderByField, Query.Direction.DESCENDING)
                .limit(limitCount)
                .snapshots()
                .map { snap ->
                    snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCompanyProfile(): Flow<UserCompanyProfile?> =
        localStudioStore?.let { store ->
            if (auth?.currentUser == null || db == null) {
                store.observeProfile()
            } else {
                observeCloudCompanyProfile()
            }
        } ?: observeCloudCompanyProfile()

    private fun observeCloudCompanyProfile(): Flow<UserCompanyProfile?> = flow {
        if (db == null || auth?.currentUser == null) {
            emit(null)
            return@flow
        }
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserCompanyProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeChannels(): Flow<List<ManagedChannel>> =
        if (useLocalGuestStore()) localStudioStore!!.observeChannels()
        else observeUserSubcollection("channels", ManagedChannel::class.java)

    fun observeTrends(): Flow<List<TrendOpportunity>> =
        if (useLocalGuestStore()) localStudioStore!!.observeTrends()
        else observeUserSubcollection("trends", TrendOpportunity::class.java)

    fun observeCompetitors(): Flow<List<CompetitorProfile>> =
        if (useLocalGuestStore()) localStudioStore!!.observeCompetitors()
        else observeUserSubcollection("competitors", CompetitorProfile::class.java)

    fun observeProductions(): Flow<List<VideoProductionJob>> =
        if (useLocalGuestStore()) localStudioStore!!.observeProductions()
        else observeUserSubcollection("productions", VideoProductionJob::class.java)

    fun observeAgentTasks(): Flow<List<AgentTaskRecord>> =
        if (useLocalGuestStore()) localStudioStore!!.observeAgentTasks()
        else observeUserSubcollection("agent_tasks", AgentTaskRecord::class.java, limitCount = 120)

    fun observeAgentMessages(): Flow<List<AgentMessageRecord>> =
        if (useLocalGuestStore()) localStudioStore!!.observeAgentMessages()
        else observeUserSubcollection("agent_messages", AgentMessageRecord::class.java, limitCount = 150)

    fun observeCommunityComments(): Flow<List<CommunityCommentItem>> =
        if (useLocalGuestStore()) localStudioStore!!.observeComments()
        else observeUserSubcollection("community_comments", CommunityCommentItem::class.java)

    fun observeDiscoveredTools(): Flow<List<DiscoveredToolItem>> =
        if (useLocalGuestStore()) localStudioStore!!.observeTools()
        else observeUserSubcollection("discovered_tools", DiscoveredToolItem::class.java)

    fun observeAuditLogs(): Flow<List<AuditLogItem>> =
        if (useLocalGuestStore()) localStudioStore!!.observeAuditLogs()
        else observeUserSubcollection("audit_logs", AuditLogItem::class.java, limitCount = 150)

    fun observeAutomationSettings(): Flow<List<AutomationSettingRecord>> =
        if (useLocalGuestStore()) localStudioStore!!.observeAutomationSettings()
        else observeUserSubcollection("automation_settings", AutomationSettingRecord::class.java, limitCount = 80)

    fun observeFeatureRequests(): Flow<List<FeatureRequestRecord>> =
        if (useLocalGuestStore()) localStudioStore!!.observeFeatureRequests()
        else observeUserSubcollection("feature_requests", FeatureRequestRecord::class.java, limitCount = 100)

    fun observeToolInstallations(): Flow<List<ToolInstallationRecord>> =
        if (useLocalGuestStore()) localStudioStore!!.observeToolInstallations()
        else observeUserSubcollection("tool_installations", ToolInstallationRecord::class.java, limitCount = 120)

    fun observeUpdateHistory(): Flow<List<UpdateHistoryRecord>> =
        if (useLocalGuestStore()) localStudioStore!!.observeUpdateHistory()
        else observeUserSubcollection("update_history", UpdateHistoryRecord::class.java, limitCount = 80)

    suspend fun ensureCompanyProfileInitialized(): Result<Unit> {
        if (useLocalGuestStore()) return Result.success(Unit)
        if (db == null) return Result.failure(IllegalStateException("Cloud Firestore is not configured"))
        val uid = auth?.currentUser?.uid ?: return Result.failure(IllegalStateException("Unauthenticated"))
        val path = "users/$uid"
        return try {
            val snap = userDoc(uid).get().await()
            if (!snap.exists()) {
                val user = auth.currentUser
                val payload = mapOf(
                    "userId" to uid,
                    "email" to (user?.email ?: "").take(200),
                    "displayName" to (user?.displayName ?: "Owner").take(100),
                    "companyName" to "AURA Autonomous Media",
                    "automationEnabled" to false,
                    "dailyVideoLimit" to 2,
                    "dailyBudgetUsd" to 10.0,
                    "spentTodayUsd" to 0.0,
                    "preferredPublishHours" to listOf(9, 15, 20),
                    "allowedCategories" to listOf("Education", "Technology", "Science", "Explainers"),
                    "publishingMode" to "APPROVAL_REQUIRED",
                    "emergencyStopActive" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDoc(uid).set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCompanySettings(
        companyName: String? = null,
        automationEnabled: Boolean? = null,
        dailyVideoLimit: Int? = null,
        dailyBudgetUsd: Double? = null,
        spentTodayUsd: Double? = null,
        publishingMode: String? = null,
        emergencyStopActive: Boolean? = null,
        preferredPublishHours: List<Int>? = null,
        allowedCategories: List<String>? = null
    ): Result<Unit> {
        if (useLocalGuestStore()) {
            localStudioStore!!.updateProfile(
                companyName = companyName,
                automationEnabled = automationEnabled,
                dailyVideoLimit = dailyVideoLimit,
                dailyBudgetUsd = dailyBudgetUsd,
                spentTodayUsd = spentTodayUsd,
                publishingMode = publishingMode,
                emergencyStopActive = emergencyStopActive,
                preferredPublishHours = preferredPublishHours,
                allowedCategories = allowedCategories
            )
            return Result.success(Unit)
        }
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            if (!userDoc(uid).get().await().exists()) {
                ensureCompanyProfileInitialized().getOrThrow()
            }
            val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp()
            )
            companyName?.let { updates["companyName"] = it.trim().take(100).ifBlank { "AURA Media" } }
            automationEnabled?.let { updates["automationEnabled"] = it }
            dailyVideoLimit?.let { updates["dailyVideoLimit"] = it.coerceIn(1, 20) }
            dailyBudgetUsd?.let { updates["dailyBudgetUsd"] = it.coerceIn(0.0, 5000.0) }
            spentTodayUsd?.let { updates["spentTodayUsd"] = it.coerceAtLeast(0.0) }
            publishingMode?.let {
                if (it in setOf("AUTONOMOUS", "APPROVAL_REQUIRED", "DRAFT_ONLY")) {
                    updates["publishingMode"] = it
                }
            }
            emergencyStopActive?.let { updates["emergencyStopActive"] = it }
            preferredPublishHours?.let { updates["preferredPublishHours"] = it.take(24) }
            allowedCategories?.let { updates["allowedCategories"] = it.take(30) }
            userDoc(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveChannel(channel: ManagedChannel): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveChannel(channel))
        }
        var path = "users/unknown/channels"
        return try {
            val uid = requireUserId()
            val ref = if (channel.id.isBlank()) {
                userDoc(uid).collection("channels").document()
            } else {
                userDoc(uid).collection("channels").document(channel.id)
            }
            path = ref.path
            if (channel.id.isBlank()) {
                val payload = mapOf(
                    "userId" to uid,
                    "channelTitle" to channel.channelTitle.trim().take(120).ifBlank { "Untitled Channel" },
                    "niche" to channel.niche.trim().take(120).ifBlank { "General Education" },
                    "handle" to channel.handle.trim().take(80),
                    "description" to channel.description.take(5000),
                    "keywords" to channel.keywords.take(40),
                    "youtubeChannelId" to channel.youtubeChannelId.take(128),
                    "connectionStatus" to channel.connectionStatus,
                    "subscriberCount" to channel.subscriberCount,
                    "viewCount" to channel.viewCount,
                    "videoCount" to channel.videoCount,
                    "targetLanguage" to channel.targetLanguage.take(40),
                    "brandPaletteHex" to channel.brandPaletteHex.take(20),
                    "playlists" to channel.playlists.take(30),
                    "setupStepsCompleted" to channel.setupStepsCompleted.take(20),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            } else {
                val updates = mapOf(
                    "channelTitle" to channel.channelTitle.trim().take(120).ifBlank { "Untitled Channel" },
                    "niche" to channel.niche.trim().take(120).ifBlank { "General Education" },
                    "handle" to channel.handle.trim().take(80),
                    "description" to channel.description.take(5000),
                    "keywords" to channel.keywords.take(40),
                    "youtubeChannelId" to channel.youtubeChannelId.take(128),
                    "connectionStatus" to channel.connectionStatus,
                    "subscriberCount" to channel.subscriberCount,
                    "viewCount" to channel.viewCount,
                    "videoCount" to channel.videoCount,
                    "targetLanguage" to channel.targetLanguage.take(40),
                    "brandPaletteHex" to channel.brandPaletteHex.take(20),
                    "playlists" to channel.playlists.take(30),
                    "setupStepsCompleted" to channel.setupStepsCompleted.take(20),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.update(updates).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveTrend(trend: TrendOpportunity): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveTrend(trend))
        }
        var path = "users/unknown/trends"
        return try {
            val uid = requireUserId()
            val ref = if (trend.id.isBlank()) {
                userDoc(uid).collection("trends").document()
            } else {
                userDoc(uid).collection("trends").document(trend.id)
            }
            path = ref.path
            if (trend.id.isBlank()) {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "channelId" to trend.channelId.take(128),
                        "topic" to trend.topic.trim().take(240).ifBlank { "Trending Topic" },
                        "source" to trend.source.take(60).ifBlank { "YOUTUBE" },
                        "format" to trend.format.take(40).ifBlank { "SHORTS_9_16" },
                        "momentumScore" to trend.momentumScore,
                        "competitionScore" to trend.competitionScore,
                        "demandScore" to trend.demandScore,
                        "originalityScore" to trend.originalityScore,
                        "estimatedCostUsd" to trend.estimatedCostUsd,
                        "copyrightRiskScore" to trend.copyrightRiskScore,
                        "relevanceScore" to trend.relevanceScore,
                        "overallRankScore" to trend.overallRankScore,
                        "summary" to trend.summary.take(2000),
                        "status" to trend.status,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "status" to trend.status,
                        "overallRankScore" to trend.overallRankScore,
                        "summary" to trend.summary.take(2000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCompetitor(competitor: CompetitorProfile): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveCompetitor(competitor))
        }
        var path = "users/unknown/competitors"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("competitors").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "channelId" to competitor.channelId.take(128),
                    "competitorName" to competitor.competitorName.trim().take(120).ifBlank { "Channel" },
                    "competitorYtId" to competitor.competitorYtId.take(128),
                    "niche" to competitor.niche.trim().take(120).ifBlank { "General" },
                    "uploadFrequency" to competitor.uploadFrequency.take(80),
                    "avgDurationSec" to competitor.avgDurationSec,
                    "engagementRate" to competitor.engagementRate,
                    "popularTopics" to competitor.popularTopics.take(25),
                    "thumbnailPatterns" to competitor.thumbnailPatterns.take(1000),
                    "contentGaps" to competitor.contentGaps.take(25),
                    "originalStrategy" to competitor.originalStrategy.take(3000),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveProduction(job: VideoProductionJob): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveProduction(job))
        }
        var path = "users/unknown/productions"
        return try {
            val uid = requireUserId()
            val ref = if (job.id.isBlank()) {
                userDoc(uid).collection("productions").document()
            } else {
                userDoc(uid).collection("productions").document(job.id)
            }
            path = ref.path
            val common = mapOf(
                "channelId" to job.channelId.take(128),
                "topic" to job.topic.trim().take(240).ifBlank { "Untitled Video" },
                "format" to job.format.take(40).ifBlank { "SHORTS_9_16" },
                "language" to job.language.take(40).ifBlank { "English" },
                "stage" to job.stage,
                "hook" to job.hook.take(1000),
                "script" to job.script.take(20000),
                "storyboardJson" to job.storyboardJson.take(20000),
                "factCheckNotes" to job.factCheckNotes.take(4000),
                "seoTitle" to job.seoTitle.take(140),
                "seoDescription" to job.seoDescription.take(5000),
                "seoTags" to job.seoTags.take(40),
                "seoHashtags" to job.seoHashtags.take(20),
                "chaptersText" to job.chaptersText.take(3000),
                "pinnedComment" to job.pinnedComment.take(1000),
                "thumbnailText" to job.thumbnailText.take(120),
                "abTitleVariants" to job.abTitleVariants.take(10),
                "localMp4Path" to job.localMp4Path.take(500),
                "localThumbnailPath" to job.localThumbnailPath.take(500),
                "youtubeVideoId" to job.youtubeVideoId.take(128),
                "visibility" to job.visibility.take(30),
                "scheduledPublishAt" to job.scheduledPublishAt.take(64),
                "qaPassed" to job.qaPassed,
                "copyrightRiskNotes" to job.copyrightRiskNotes.take(2000),
                "costUsd" to job.costUsd,
                "errorMessage" to job.errorMessage.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (job.id.isBlank()) {
                ref.set(
                    common + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAgentTask(task: AgentTaskRecord): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveAgentTask(task))
        }
        var path = "users/unknown/agent_tasks"
        return try {
            val uid = requireUserId()
            val ref = if (task.id.isBlank()) {
                userDoc(uid).collection("agent_tasks").document()
            } else {
                userDoc(uid).collection("agent_tasks").document(task.id)
            }
            path = ref.path
            val common = mapOf(
                "agentRole" to task.agentRole.take(80),
                "title" to task.title.take(200).ifBlank { "Agent Task" },
                "inputSummary" to task.inputSummary.take(3000),
                "outputSummary" to task.outputSummary.take(8000),
                "status" to task.status,
                "modelUsed" to task.modelUsed.take(100),
                "providerUsed" to task.providerUsed.take(60),
                "costUsd" to task.costUsd,
                "durationMs" to task.durationMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (task.id.isBlank()) {
                ref.set(
                    common + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun postAgentMessage(
        fromAgent: String,
        toAgent: String,
        threadId: String,
        content: String,
        decisionType: String = "MESSAGE"
    ): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.postAgentMessage(fromAgent, toAgent, threadId, content, decisionType))
        }
        var path = "users/unknown/agent_messages"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("agent_messages").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "fromAgent" to fromAgent.take(80).ifBlank { "AURA" },
                    "toAgent" to toAgent.take(80).ifBlank { "USER" },
                    "threadId" to threadId.take(128).ifBlank { "aura_main" },
                    "content" to content.take(8000).ifBlank { "..." },
                    "decisionType" to decisionType.take(60),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCommunityComment(comment: CommunityCommentItem): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveComment(comment))
        }
        var path = "users/unknown/community_comments"
        return try {
            val uid = requireUserId()
            val ref = if (comment.id.isBlank()) {
                userDoc(uid).collection("community_comments").document()
            } else {
                userDoc(uid).collection("community_comments").document(comment.id)
            }
            path = ref.path
            val common = mapOf(
                "channelId" to comment.channelId.take(128),
                "videoId" to comment.videoId.take(128),
                "ytCommentId" to comment.ytCommentId.take(128),
                "authorName" to comment.authorName.take(120).ifBlank { "Viewer" },
                "commentText" to comment.commentText.take(3000).ifBlank { "-" },
                "category" to comment.category,
                "suggestedReply" to comment.suggestedReply.take(2000),
                "suggestedTopic" to comment.suggestedTopic.take(240),
                "replyStatus" to comment.replyStatus,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (comment.id.isBlank()) {
                ref.set(
                    common + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveDiscoveredTool(tool: DiscoveredToolItem): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveTool(tool))
        }
        var path = "users/unknown/discovered_tools"
        return try {
            val uid = requireUserId()
            val ref = if (tool.id.isBlank()) {
                userDoc(uid).collection("discovered_tools").document()
            } else {
                userDoc(uid).collection("discovered_tools").document(tool.id)
            }
            path = ref.path
            val common = mapOf(
                "name" to tool.name.take(140).ifBlank { "Tool" },
                "sourcePlatform" to tool.sourcePlatform,
                "repoUrl" to tool.repoUrl.take(500).ifBlank { "https://github.com" },
                "license" to tool.license.take(80),
                "stars" to tool.stars,
                "hardwareReq" to tool.hardwareReq.take(300),
                "securityStatus" to tool.securityStatus,
                "compatibilityResult" to tool.compatibilityResult.take(2000),
                "technicalReport" to tool.technicalReport.take(6000),
                "enabled" to tool.enabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (tool.id.isBlank()) {
                ref.set(
                    common + mapOf(
                        "userId" to uid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun appendAuditLog(
        category: String,
        actor: String,
        action: String,
        details: String = "",
        status: String = "SUCCESS",
        costUsd: Double = 0.0
    ): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.appendAuditLog(category, actor, action, details, status, costUsd))
        }
        var path = "users/unknown/audit_logs"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("audit_logs").document()
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "category" to category.take(60).ifBlank { "SYSTEM" },
                    "actor" to actor.take(80).ifBlank { "AURA" },
                    "action" to action.take(240).ifBlank { "Action" },
                    "details" to details.take(4000),
                    "status" to if (status in setOf("SUCCESS", "WARNING", "FAILURE", "STOPPED")) status else "SUCCESS",
                    "costUsd" to costUsd,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAutomationSetting(setting: AutomationSettingRecord): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveAutomationSetting(setting))
        }
        var path = "users/unknown/automation_settings"
        return try {
            val uid = requireUserId()
            val sanitizedId = setting.id.ifBlank { setting.settingKey }
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(120)
            val col = userDoc(uid).collection("automation_settings")
            val ref = if (sanitizedId.isBlank()) col.document() else col.document(sanitizedId)
            path = ref.path
            val safeKey = setting.settingKey.trim().take(100).ifBlank { ref.id }
            val safeScope = if (setting.scope in setOf("GLOBAL", "CHANNEL", "DRIVE", "BACKEND", "MPT", "DIAGNOSTICS")) {
                setting.scope
            } else "GLOBAL"
            val safeMode = if (setting.publishingMode in setOf("AUTONOMOUS", "APPROVAL_REQUIRED", "DRAFT_ONLY")) {
                setting.publishingMode
            } else "APPROVAL_REQUIRED"
            val common = mapOf(
                "settingKey" to safeKey,
                "scope" to safeScope,
                "enabled" to setting.enabled,
                "publishingMode" to safeMode,
                "dailyVideoLimit" to setting.dailyVideoLimit.coerceIn(1, 20),
                "dailyBudgetUsd" to setting.dailyBudgetUsd.coerceIn(0.0, 5000.0),
                "monitoredFolderId" to setting.monitoredFolderId.take(200),
                "monitoredFolderName" to setting.monitoredFolderName.take(200),
                "excludePatterns" to setting.excludePatterns.take(500),
                "scheduleCron" to setting.scheduleCron.take(80),
                "preferredHoursCsv" to setting.preferredHoursCsv.take(80),
                "notes" to setting.notes.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val isCreate = sanitizedId.isBlank() || !ref.get().await().exists()
            if (isCreate) {
                ref.set(common + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveFeatureRequest(request: FeatureRequestRecord): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveFeatureRequest(request))
        }
        var path = "users/unknown/feature_requests"
        return try {
            val uid = requireUserId()
            val sanitizedId = request.id.ifBlank { request.featureKey }
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(120)
            val col = userDoc(uid).collection("feature_requests")
            val ref = if (sanitizedId.isBlank()) col.document() else col.document(sanitizedId)
            path = ref.path
            val safePriority = if (request.priority in setOf("HIGH", "MEDIUM", "LOW")) request.priority else "MEDIUM"
            val safeStatus = if (request.status in setOf("REQUESTED", "PLANNED", "IN_PROGRESS", "COMPLETED", "REJECTED")) {
                request.status
            } else "REQUESTED"
            val safeTestStatus = if (request.testStatus in setOf("PENDING", "PASSED", "FAILED")) {
                request.testStatus
            } else "PENDING"
            val common = mapOf(
                "featureKey" to request.featureKey.trim().take(100).ifBlank { ref.id },
                "title" to request.title.trim().take(200).ifBlank { "Feature Request" },
                "description" to request.description.take(4000),
                "category" to request.category.trim().take(80).ifBlank { "AUTOMATION" },
                "priority" to safePriority,
                "status" to safeStatus,
                "testStatus" to safeTestStatus,
                "notes" to request.notes.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val isCreate = sanitizedId.isBlank() || !ref.get().await().exists()
            if (isCreate) {
                ref.set(common + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveToolInstallation(record: ToolInstallationRecord): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveToolInstallation(record))
        }
        var path = "users/unknown/tool_installations"
        return try {
            val uid = requireUserId()
            val sanitizedId = record.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            val col = userDoc(uid).collection("tool_installations")
            val ref = if (sanitizedId.isBlank()) col.document() else col.document(sanitizedId)
            path = ref.path
            val safePlatform = if (record.sourcePlatform in setOf("GITHUB", "HUGGING_FACE", "MCP", "LOCAL_CREATED", "BUILT_IN")) {
                record.sourcePlatform
            } else "LOCAL_CREATED"
            val safeStatus = if (record.installStatus in setOf("INSTALLED", "ENABLED", "DISABLED", "UPGRADED", "ROLLED_BACK", "UNINSTALLED")) {
                record.installStatus
            } else "INSTALLED"
            val safeSec = if (record.securityStatus in setOf("VERIFIED", "INSPECTED_SAFE", "NEEDS_REVIEW", "BLOCKED")) {
                record.securityStatus
            } else "VERIFIED"
            val common = mapOf(
                "toolId" to record.toolId.trim().take(128).ifBlank { ref.id },
                "toolName" to record.toolName.trim().take(140).ifBlank { "Tool" },
                "sourcePlatform" to safePlatform,
                "version" to record.version.trim().take(60).ifBlank { "1.0.0" },
                "category" to record.category.trim().take(80).ifBlank { "Productivity" },
                "installStatus" to safeStatus,
                "license" to record.license.take(80),
                "securityStatus" to safeSec,
                "rollbackVersion" to record.rollbackVersion.take(60),
                "notes" to record.notes.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val isCreate = sanitizedId.isBlank() || !ref.get().await().exists()
            if (isCreate) {
                ref.set(common + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUpdateHistory(record: UpdateHistoryRecord): Result<String> {
        if (useLocalGuestStore()) {
            return Result.success(localStudioStore!!.saveUpdateHistory(record))
        }
        var path = "users/unknown/update_history"
        return try {
            val uid = requireUserId()
            val sanitizedId = record.id.ifBlank { record.updateId }
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(120)
            val col = userDoc(uid).collection("update_history")
            val ref = if (sanitizedId.isBlank()) col.document() else col.document(sanitizedId)
            path = ref.path
            val safeStatus = if (record.status in setOf("CHECKED", "VERIFIED", "PROMPTED_INSTALL", "REJECTED", "ROLLED_BACK", "INSTALLED")) {
                record.status
            } else "CHECKED"
            val common = mapOf(
                "updateId" to record.updateId.trim().take(128).ifBlank { ref.id },
                "packageId" to record.packageId.trim().take(140).ifBlank { "com.aistudio.auraai.ytkmpq" },
                "versionTag" to record.versionTag.trim().take(80).ifBlank { "1.0" },
                "versionCode" to record.versionCode.coerceAtLeast(0),
                "apkSha256" to record.apkSha256.take(128),
                "signatureMatched" to record.signatureMatched,
                "backupPath" to record.backupPath.take(500),
                "status" to safeStatus,
                "notes" to record.notes.take(2000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val isCreate = sanitizedId.isBlank() || !ref.get().await().exists()
            if (isCreate) {
                ref.set(common + mapOf("userId" to uid, "createdAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.update(common).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Genuine authenticated CRUD verification against Firebase Cloud Firestore:
     * creates, server-reads, updates, and cleans up `users/{uid}/automation_settings/diagnostics_probe`.
     * Never writes without an authenticated user and leaves zero lingering probe documents.
     */
    suspend fun verifyAuthenticatedRoundTripProbe(): Result<String> {
        if (db == null) return Result.failure(IllegalStateException("Cloud Firestore is not configured in this build."))
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.failure(IllegalStateException("Sign in with Google required for authenticated Firestore read/write verification."))
        val ref = userDoc(uid).collection("automation_settings").document("diagnostics_probe")
        val path = ref.path
        return try {
            val createPayload = mapOf(
                "userId" to uid,
                "settingKey" to "diagnostics_probe",
                "scope" to "DIAGNOSTICS",
                "enabled" to true,
                "publishingMode" to "APPROVAL_REQUIRED",
                "dailyVideoLimit" to 1,
                "dailyBudgetUsd" to 0.0,
                "notes" to "Authenticated Firestore CRUD health probe",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            withTimeout(6_000L) { ref.set(createPayload).await() }
            val fetched = withTimeout(6_000L) { ref.get(Source.SERVER).await() }
            if (!fetched.exists()) {
                return Result.failure(IllegalStateException("Firestore probe write did not verify on server at $path."))
            }
            withTimeout(6_000L) {
                ref.update(
                    mapOf(
                        "notes" to "Verified update",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            withTimeout(6_000L) { ref.delete().await() }
            Result.success("Verified authenticated Firestore create, server-read, update, and delete on ${db.app.options.projectId}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDocument(subcollection: String, docId: String): Result<Unit> {
        if (useLocalGuestStore()) {
            localStudioStore!!.deleteItem(subcollection, docId)
            return Result.success(Unit)
        }
        var path = "users/unknown/$subcollection/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank())
            val ref = userDoc(uid).collection(subcollection).document(docId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    companion object {
        fun resolveFirestoreInstance(context: Context): FirebaseFirestore? {
            val appCtx = context.applicationContext
            val hasFirebase = runCatching { FirebaseApp.getApps(appCtx).isNotEmpty() }.getOrDefault(false)
            if (!hasFirebase) return null
            return runCatching {
                val configuredDbId = appCtx.getString(R.string.firestore_database_id).trim()
                val projectId = runCatching { FirebaseApp.getInstance().options.projectId.orEmpty() }.getOrDefault("")
                val effectiveDbId = if (projectId == "aura-ai-c127c" && configuredDbId.startsWith("ai-studio-android-")) {
                    "(default)"
                } else {
                    configuredDbId.ifBlank { "(default)" }
                }
                FirebaseFirestore.getInstance(effectiveDbId)
            }.getOrNull()
        }
    }
}
