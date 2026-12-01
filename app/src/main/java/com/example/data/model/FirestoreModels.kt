package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AgentRole(val displayName: String, val department: String, val summary: String) {
    CEO_AGENT("CEO Agent", "Executive", "Sets strategy, resolves priorities, enforces guardrails & daily workflow."),
    RESEARCH_DIRECTOR("Research Director", "Research", "Coordinates trend, news, Reddit & audience demand pipelines."),
    TREND_HUNTER("Trend Hunter", "Research", "Scans YouTube, Google Trends & Shorts for breakout momentum."),
    COMPETITOR_ANALYST("Competitor Analyst", "Research", "Extracts competitor upload cadence, hooks & content gaps."),
    SCRIPT_WRITER("Script Writer", "Production", "Crafts original hooks, multi-language scripts & retention arcs."),
    FACT_CHECKER("Fact Checker", "Production", "Verifies claims, citations, dates & technical accuracy."),
    VIDEO_DIRECTOR("Video Director", "Production", "Builds scene-by-scene storyboards, pacing & visual prompts."),
    VOICE_ARTIST("Voice Artist", "Production", "Synthesizes natural multilingual voiceovers (EN/UR/HI)."),
    IMAGE_GENERATOR("Image Generator", "Production", "Creates original scene artwork via Nano Banana & FLUX."),
    VIDEO_EDITOR("Video Editor", "Production", "Renders 9:16 & 16:9 MP4s with Ken Burns, music & subtitles."),
    THUMBNAIL_DESIGNER("Thumbnail Designer", "Creative", "Designs high-CTR thumbnail art & A/B title/visual concepts."),
    SEO_EXPERT("SEO Expert", "Growth", "Generates titles, descriptions, tags, hashtags, chapters & pinned comments."),
    CHANNEL_MANAGER("Channel Manager", "Operations", "Manages channel branding, descriptions, keywords & playlists."),
    PUBLISHING_MANAGER("Publishing Manager", "Operations", "Schedules, uploads, verifies status & recovers failed uploads."),
    ANALYTICS_EXPERT("Analytics Expert", "Growth", "Tracks CTR, AVD, retention, watch hours & traffic sources."),
    GROWTH_STRATEGIST("Growth Strategist", "Growth", "Turns analytics into hook upgrades & evidence-based strategy."),
    COMMUNITY_MANAGER("Community Manager", "Audience", "Classifies comments, filters spam & drafts helpful replies."),
    COPYRIGHT_INSPECTOR("Copyright Inspector", "Compliance", "Audits scripts & media for originality and copyright risk."),
    QA_AGENT("Quality Assurance Agent", "Compliance", "Verifies audio/video specs, metadata completeness & Play rules."),
    BUDGET_CONTROLLER("Budget Controller", "Finance", "Enforces daily spend caps, quota limits & cheapest model routing.");

    companion object {
        fun fromRaw(raw: String): AgentRole =
            entries.firstOrNull { it.name == raw } ?: CEO_AGENT
    }
}

@Keep
@IgnoreExtraProperties
data class UserCompanyProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val companyName: String = "AURA Autonomous Media",
    val automationEnabled: Boolean = false,
    val dailyVideoLimit: Int = 2,
    val dailyBudgetUsd: Double = 10.0,
    val spentTodayUsd: Double = 0.0,
    val preferredPublishHours: List<Int> = listOf(9, 15, 20),
    val allowedCategories: List<String> = listOf("Education", "Technology", "Science", "Explainers"),
    val publishingMode: String = "APPROVAL_REQUIRED", // AUTONOMOUS, APPROVAL_REQUIRED, DRAFT_ONLY
    val emergencyStopActive: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ManagedChannel(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelTitle: String = "",
    val niche: String = "",
    val handle: String = "",
    val description: String = "",
    val keywords: List<String> = emptyList(),
    val youtubeChannelId: String = "",
    val connectionStatus: String = "DRAFT", // DRAFT, CONNECTED, NEEDS_MANUAL_VERIFICATION, DISCONNECTED
    val subscriberCount: Long = 0L,
    val viewCount: Long = 0L,
    val videoCount: Long = 0L,
    val targetLanguage: String = "English",
    val brandPaletteHex: String = "#00E5FF",
    val playlists: List<String> = emptyList(),
    val setupStepsCompleted: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TrendOpportunity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelId: String = "",
    val topic: String = "",
    val source: String = "YOUTUBE",
    val format: String = "SHORTS_9_16",
    val momentumScore: Double = 0.0,
    val competitionScore: Double = 0.0,
    val demandScore: Double = 0.0,
    val originalityScore: Double = 0.0,
    val estimatedCostUsd: Double = 0.0,
    val copyrightRiskScore: Double = 0.0,
    val relevanceScore: Double = 0.0,
    val overallRankScore: Double = 0.0,
    val summary: String = "",
    val status: String = "DISCOVERED",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CompetitorProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelId: String = "",
    val competitorName: String = "",
    val competitorYtId: String = "",
    val niche: String = "",
    val uploadFrequency: String = "",
    val avgDurationSec: Int = 0,
    val engagementRate: Double = 0.0,
    val popularTopics: List<String> = emptyList(),
    val thumbnailPatterns: String = "",
    val contentGaps: List<String> = emptyList(),
    val originalStrategy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VideoProductionJob(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelId: String = "",
    val topic: String = "",
    val format: String = "SHORTS_9_16",
    val language: String = "English",
    val stage: String = "TOPIC_SELECTED",
    val hook: String = "",
    val script: String = "",
    val storyboardJson: String = "",
    val factCheckNotes: String = "",
    val seoTitle: String = "",
    val seoDescription: String = "",
    val seoTags: List<String> = emptyList(),
    val seoHashtags: List<String> = emptyList(),
    val chaptersText: String = "",
    val pinnedComment: String = "",
    val thumbnailText: String = "",
    val abTitleVariants: List<String> = emptyList(),
    val localMp4Path: String = "",
    val localThumbnailPath: String = "",
    val youtubeVideoId: String = "",
    val visibility: String = "PRIVATE",
    val scheduledPublishAt: String = "",
    val qaPassed: Boolean = false,
    val copyrightRiskNotes: String = "",
    val costUsd: Double = 0.0,
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentTaskRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val agentRole: String = AgentRole.CEO_AGENT.name,
    val title: String = "",
    val inputSummary: String = "",
    val outputSummary: String = "",
    val status: String = "PENDING",
    val modelUsed: String = "",
    val providerUsed: String = "",
    val costUsd: Double = 0.0,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AgentMessageRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fromAgent: String = "",
    val toAgent: String = "",
    val threadId: String = "aura_main",
    val content: String = "",
    val decisionType: String = "MESSAGE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CommunityCommentItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val channelId: String = "",
    val videoId: String = "",
    val ytCommentId: String = "",
    val authorName: String = "",
    val commentText: String = "",
    val category: String = "QUESTION",
    val suggestedReply: String = "",
    val suggestedTopic: String = "",
    val replyStatus: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DiscoveredToolItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val sourcePlatform: String = "GITHUB",
    val repoUrl: String = "",
    val license: String = "",
    val stars: Long = 0L,
    val hardwareReq: String = "",
    val securityStatus: String = "NEEDS_REVIEW",
    val compatibilityResult: String = "",
    val technicalReport: String = "",
    val enabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AuditLogItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "WORKFLOW",
    val actor: String = "SYSTEM",
    val action: String = "",
    val details: String = "",
    val status: String = "SUCCESS",
    val costUsd: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AutomationSettingRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val settingKey: String = "",
    val scope: String = "GLOBAL", // GLOBAL, CHANNEL, DRIVE, BACKEND, MPT, DIAGNOSTICS
    val enabled: Boolean = false,
    val publishingMode: String = "APPROVAL_REQUIRED",
    val dailyVideoLimit: Int = 2,
    val dailyBudgetUsd: Double = 10.0,
    val monitoredFolderId: String = "",
    val monitoredFolderName: String = "",
    val excludePatterns: String = "",
    val scheduleCron: String = "",
    val preferredHoursCsv: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FeatureRequestRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val featureKey: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "AUTOMATION",
    val priority: String = "MEDIUM", // HIGH, MEDIUM, LOW
    val status: String = "REQUESTED", // REQUESTED, PLANNED, IN_PROGRESS, COMPLETED, REJECTED
    val testStatus: String = "PENDING", // PENDING, PASSED, FAILED
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ToolInstallationRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val toolId: String = "",
    val toolName: String = "",
    val sourcePlatform: String = "LOCAL_CREATED", // GITHUB, HUGGING_FACE, MCP, LOCAL_CREATED, BUILT_IN
    val version: String = "1.0.0",
    val category: String = "Productivity",
    val installStatus: String = "INSTALLED", // INSTALLED, ENABLED, DISABLED, UPGRADED, ROLLED_BACK, UNINSTALLED
    val license: String = "",
    val securityStatus: String = "VERIFIED", // VERIFIED, INSPECTED_SAFE, NEEDS_REVIEW, BLOCKED
    val rollbackVersion: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UpdateHistoryRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val updateId: String = "",
    val packageId: String = "",
    val versionTag: String = "",
    val versionCode: Int = 0,
    val apkSha256: String = "",
    val signatureMatched: Boolean = false,
    val backupPath: String = "",
    val status: String = "CHECKED", // CHECKED, VERIFIED, PROMPTED_INSTALL, REJECTED, ROLLED_BACK, INSTALLED
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
