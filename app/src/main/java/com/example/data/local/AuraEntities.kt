package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "provider_configs")
data class ProviderConfigEntity(
    @PrimaryKey val providerId: String,
    val displayName: String,
    val category: String, // TEXT, IMAGE, VIDEO, VOICE, STOCK, YOUTUBE
    val baseUrl: String,
    val defaultModel: String,
    val availableModelsCsv: String = "",
    val requiresApiKey: Boolean = true,
    val enabled: Boolean = true,
    val priorityOrder: Int = 10,
    val estimatedCostPer1kUnits: Double = 0.0,
    val lastStatus: String = "UNCHECKED", // CONNECTED, RATE_LIMITED, ERROR, BUILT_IN, LOCAL_READY, UNCHECKED
    val lastLatencyMs: Long = 0L,
    val lastError: String = "",
    val totalRequests: Int = 0,
    val totalTokensOrUnits: Long = 0L,
    val totalSpendUsd: Double = 0.0,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_job_queue")
data class LocalJobQueueEntity(
    @PrimaryKey val jobId: String,
    val workflowName: String,
    val channelId: String,
    val currentStep: Int, // 1..15 for Autonomous Daily Workflow
    val totalSteps: Int = 15,
    val status: String, // PENDING, RUNNING, PAUSED, COMPLETED, FAILED, STOPPED
    val idempotencyKey: String,
    val checkpointJson: String = "{}",
    val retryCount: Int = 0,
    val lastError: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "screen_action_logs")
data class ScreenActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val actionType: String, // TAP, SWIPE, SCROLL, SET_TEXT, READ_SCREEN, OPEN_APP, GLOBAL_BACK
    val targetLabel: String,
    val details: String,
    val outcome: String, // SUCCESS, FAILED, PAUSED, STOPPED
    val screenshotSummary: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_analytics_snapshots")
data class LocalAnalyticsSnapshotEntity(
    @PrimaryKey val snapshotId: String,
    val channelId: String,
    val dateLabel: String,
    val ctrPercent: Double,
    val avgViewDurationSec: Int,
    val retentionPercent: Double,
    val watchHours: Double,
    val returningViewers: Int,
    val subscriberConversionPercent: Double,
    val searchTrafficPercent: Double,
    val suggestedTrafficPercent: Double,
    val views: Long,
    val spendUsd: Double,
    val strategyRecommendation: String = "",
    val recordedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "channel_schedules")
data class ChannelScheduleEntity(
    @PrimaryKey val channelId: String,
    val channelTitle: String,
    val enabled: Boolean = false,
    val videosPerDay: Int = 1,
    val publishHoursCsv: String = "9,15,20",
    val allowedTopicsCsv: String = "AI,Technology,Explainers",
    val autoPublish: Boolean = false,
    val maxDailyBudgetUsd: Double = 5.0,
    val timezone: String = "UTC",
    val lastRunAtMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "tool_upgrade_history")
data class ToolUpgradeHistoryEntity(
    @PrimaryKey val upgradeId: String,
    val toolName: String,
    val platform: String,
    val previousStateJson: String,
    val newStateJson: String,
    val sandboxReport: String,
    val status: String, // APPLIED, ROLLED_BACK, REJECTED
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "agency_agents")
data class AgencyAgentEntity(
    @PrimaryKey val agentId: String,
    val name: String,
    val originalName: String,
    val division: String,
    val divisionLabel: String,
    val teamTag: String, // YOUTUBE_SPECIALIST, DEVELOPMENT, MARKETPLACE, EXTERNAL
    val description: String,
    val vibe: String = "",
    val systemPrompt: String,
    val allowedToolsCsv: String,
    val maxActionsPerRun: Int = 6,
    val maxDailyBudgetUsd: Double = 3.0,
    val version: String = "1.0.0",
    val previousVersionJson: String = "",
    val sourcePath: String = "",
    val sourceUrl: String = "",
    val license: String = "MIT",
    val attribution: String = "msitarzewski/agency-agents — Copyright (c) 2025 AgentLand Contributors",
    val enabled: Boolean = false,
    val importedFromExternal: Boolean = false,
    val evaluationReport: String = "MIT License verified • Static prompt inspection passed",
    val totalRuns: Int = 0,
    val lastRunStatus: String = "READY",
    val lastOutputSummary: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "agency_version_history")
data class AgencyVersionHistoryEntity(
    @PrimaryKey val historyId: String,
    val agentId: String,
    val version: String,
    val snapshotJson: String,
    val action: String, // IMPORTED, UPDATED, ROLLED_BACK, ACTIVATED
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "shared_memory_entries")
data class SharedMemoryEntryEntity(
    @PrimaryKey val memoryKey: String,
    val namespace: String, // youtube_ops, dev_ci, strategy, global
    val value: String,
    val ownerAgentId: String,
    val readRolesCsv: String, // "*" or comma-separated agentIds / teamTags
    val writeRolesCsv: String, // comma-separated agentIds / OWNER
    val version: Int = 1,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_conversation_logs")
data class AgentConversationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val threadId: String,
    val fromAgentId: String,
    val toAgentId: String,
    val taskType: String, // DELEGATION, A2A_HANDOFF, DELIVERABLE, MEMORY_WRITE, TOOL_AUDIT, ERROR
    val message: String,
    val deliverableSummary: String = "",
    val status: String = "COMPLETED",
    val errorDetails: String = "",
    val tokensOrCost: Double = 0.0,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "build_repair_history")
data class BuildRepairHistoryEntity(
    @PrimaryKey val recordId: String,
    val repoFullName: String,
    val workflowRunId: Long,
    val runNumber: Int,
    val branch: String,
    val commitSha: String,
    val errorCategory: String, // GRADLE_ERROR, KOTLIN_COMPILE, DEPENDENCY_CONFLICT, ANDROID_SDK, SIGNING_ERROR, TEST_FAILURE, CLEAN
    val diagnosis: String,
    val proposedFixSummary: String,
    val repairAttemptCount: Int,
    val status: String, // DIAGNOSED, PATCH_PUSHED, RETRIED, SUCCEEDED, LIMIT_REACHED
    val artifactUrl: String = "",
    val apkSha256: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "aura_skills")
data class SkillEntity(
    @PrimaryKey val skillId: String,
    val name: String,
    val category: String,
    val version: String = "1.0.0",
    val author: String = "AURA Skill OS",
    val description: String,
    val runtimeType: String = "KOTLIN_ENGINE", // KOTLIN_ENGINE, NODE_SANDBOX, PYTHON_SCRIPT, SHELL_SANDBOX, API_CONNECTOR, MCP_TOOL, AGENT_TEMPLATE, WORKFLOW_TEMPLATE
    val sourcePlatform: String = "BUILT_IN", // BUILT_IN, GITHUB, HUGGING_FACE, MCP, LOCAL_CREATED
    val sourceUrl: String = "",
    val license: String = "MIT",
    val dependenciesCsv: String = "",
    val permissionsCsv: String = "NETWORK_READ",
    val inputSchemaJson: String = "{\"type\":\"object\"}",
    val outputSchemaJson: String = "{\"type\":\"object\"}",
    val implementationCode: String = "",
    val unitTestsCode: String = "",
    val documentationMd: String = "",
    val testPassed: Boolean = false,
    val securityStatus: String = "PENDING_TEST", // VERIFIED, BLOCKED, PENDING_TEST
    val enabled: Boolean = false,
    val installed: Boolean = false,
    val previousSnapshotJson: String = "",
    val usageCount: Int = 0,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val avgLatencyMs: Long = 0L,
    val assignedAgentIdsCsv: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "skill_version_history")
data class SkillVersionHistoryEntity(
    @PrimaryKey val historyId: String,
    val skillId: String,
    val version: String,
    val action: String, // DISCOVERED, CREATED, TESTED, INSTALLED, UPGRADED, ROLLED_BACK, ENABLED, DISABLED, UNINSTALLED
    val snapshotJson: String,
    val testOutput: String = "",
    val securityNotes: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "skill_workflows")
data class SkillWorkflowEntity(
    @PrimaryKey val workflowId: String,
    val name: String,
    val objectivePrompt: String,
    val mode: String = "SEQUENTIAL", // SEQUENTIAL, PARALLEL, CONDITIONAL
    val stepsJson: String = "[]",
    val scheduleCron: String = "",
    val webhookTriggerUrl: String = "",
    val version: String = "1.0.0",
    val status: String = "READY", // READY, RUNNING, PAUSED_APPROVAL, COMPLETED, FAILED, ROLLED_BACK
    val lastCheckpointStep: Int = 0,
    val lastRunSummary: String = "",
    val executionLogsJson: String = "[]",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "agent_skill_profiles")
data class AgentSkillProfileEntity(
    @PrimaryKey val agentId: String,
    val installedSkillsCsv: String = "",
    val requiredSkillsCsv: String = "",
    val successfulTasks: Int = 0,
    val failedTasks: Int = 0,
    val avgExecutionMs: Long = 0L,
    val qualityScore: Double = 0.0,
    val benchmarkStatus: String = "UNBENCHMARKED",
    val lastFailureAnalysis: String = "",
    val lastAutoLearnedSkillId: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "skill_benchmark_logs")
data class SkillBenchmarkLogEntity(
    @PrimaryKey val benchmarkId: String,
    val agentId: String,
    val skillId: String,
    val taskPrompt: String,
    val beforeScore: Double,
    val afterScore: Double,
    val beforeSuccessRate: Double,
    val afterSuccessRate: Double,
    val latencyMs: Long,
    val passed: Boolean,
    val evidenceSummary: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "knowledge_graph_nodes")
data class KnowledgeGraphNodeEntity(
    @PrimaryKey val nodeId: String,
    val category: String, // USER_PREFS, PROJECT_KNOWLEDGE, AGENT_SKILLS, TASK_HISTORY, SUCCESS_WORKFLOW, FAILED_WORKFLOW, TOOL_CONFIG, RESEARCH_FINDING, REPOSITORY_INFO, VIDEO_KNOWLEDGE, BUSINESS_KNOWLEDGE
    val title: String,
    val content: String,
    val sourceCitationsCsv: String = "",
    val confidenceScore: Double = 0.85,
    val relatedNodeIdsCsv: String = "",
    val allowedRolesCsv: String = "*",
    val version: Int = 1,
    val retentionDays: Int = 365,
    val retrievalCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "resource_telemetry_logs")
data class TelemetryMetricEntity(
    @PrimaryKey val metricId: String,
    val environment: String, // ANDROID_LOCAL, CLOUD_BACKEND
    val cpuLoadPercent: Double,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val storageFreeMb: Long,
    val networkStatus: String,
    val activeWorkerCount: Int,
    val apiQuotaRemaining: Int,
    val avgModelLatencyMs: Long,
    val avgRenderTimeMs: Long,
    val cloudExpenseUsd: Double,
    val routedTarget: String, // ANDROID_LOCAL, CLOUD_BACKEND, PAUSED_BUDGET
    val notes: String = "",
    val recordedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "localization_glossary")
data class LocalizationGlossaryEntity(
    @PrimaryKey val termId: String,
    val sourceTerm: String,
    val languageCode: String, // ur, ur-Latn, en, hi, ar, es, fr, de, zh, ja
    val translatedTerm: String,
    val pronunciationHint: String = "",
    val rtlRequired: Boolean = false,
    val contextNotes: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "a2a_agent_messages")
data class A2AAgentMessageEntity(
    @PrimaryKey val messageId: String,
    val threadId: String,
    val protocol: String = "A2A/1.0", // A2A/1.0, MCP/1.0, AGNTCY/1.0
    val fromAgentId: String,
    val toAgentId: String,
    val messageType: String = "PROPOSAL", // PROPOSAL, EVALUATION, DELEGATION, CONSENSUS
    val topic: String,
    val content: String,
    val confidenceScore: Double = 0.9,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "global_schedules")
data class GlobalScheduleEntity(
    @PrimaryKey val scheduleId: String,
    val name: String,
    val category: String, // RESEARCH, AGENT_MEETING, VIDEO_PRODUCTION, DRIVE_REELS, DEVOPS_CI, SECURITY, REPORT
    val priority: String = "NORMAL", // HIGH, NORMAL, LOW
    val cronExpression: String,
    val enabled: Boolean = true,
    val lastCheckpointJson: String = "{}",
    val runsCount: Int = 0,
    val lastRunAtMs: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "apk_update_records")
data class ApkUpdateRecordEntity(
    @PrimaryKey val updateId: String,
    val versionTag: String,
    val versionCode: Int,
    val packageId: String,
    val apkSha256: String,
    val signatureMatched: Boolean,
    val localApkPath: String,
    val backupPath: String = "",
    val status: String, // VERIFIED, PROMPTED_INSTALL, ROLLED_BACK, REJECTED
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "business_operations")
data class BusinessOperationEntity(
    @PrimaryKey val itemId: String,
    val operationType: String, // OPPORTUNITY, SAAS, FREELANCE_PROPOSAL, PORTFOLIO, AFFILIATE, EXPENSE
    val title: String,
    val summary: String,
    val projectedRevenueUsd: Double = 0.0,
    val estimatedCostUsd: Double = 0.0,
    val isFinancialCommitment: Boolean = false,
    val ownerApproved: Boolean = false,
    val status: String = "READY", // READY, AWAITING_OWNER_APPROVAL, EXECUTED
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "synced_devices")
data class SyncedDeviceEntity(
    @PrimaryKey val deviceId: String,
    val deviceName: String,
    val platform: String = "ANDROID", // ANDROID, DESKTOP, CLOUD_DASHBOARD, WEB
    val tokenFingerprint: String = "",
    val stateVersion: Int = 1,
    val revoked: Boolean = false,
    val lastSyncAtMs: Long = System.currentTimeMillis(),
    val registeredAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "drive_video_jobs")
data class DriveVideoJobEntity(
    @PrimaryKey val jobId: String,
    val driveFileId: String,
    val sourcePdfFileId: String = "",
    val sourceDownloadUrl: String = "",
    val originalFilename: String,
    val sourceSha256: String = "",
    val localSourcePath: String = "",
    val detectedCategory: String = "Educational Videos",
    val assignedChannelId: String = "",
    val assignedPlaylistId: String = "",
    val editedFilePath: String = "",
    val thumbnailPath: String = "",
    val subtitleFilePath: String = "",
    val editingOpsSummary: String = "",
    val hookText: String = "",
    val copyrightRiskFlag: Boolean = false,
    val rightsAuthorized: Boolean = false,
    val seoTitle: String = "",
    val seoDescription: String = "",
    val hashtagsCsv: String = "",
    val visibility: String = "private",
    val scheduledPublishIso: String = "",
    val youtubeVideoId: String = "",
    val youtubeUrl: String = "",
    val uploadStatus: String = "DISCOVERED", // DISCOVERED, DOWNLOADING, DOWNLOADED, EDITED, AWAITING_RIGHTS, SCHEDULED, PUBLISHED, FAILED
    val viewsCount: Long = 0L,
    val watchTimeMinutes: Double = 0.0,
    val retentionPercent: Double = 0.0,
    val retryCount: Int = 0,
    val lastError: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "feature_acceptance_states")
data class FeatureAcceptanceEntity(
    @PrimaryKey val featureKey: String,
    val moduleRange: String,
    val featureName: String,
    val status: String, // NOT_IMPLEMENTED, IN_PROGRESS, TESTING, ACTIVE, FAILED, DISABLED
    val testStatus: String, // PENDING, PASSED, FAILED
    val lastSuccessAtMs: Long = 0L,
    val requiredPermissions: String = "",
    val dependenciesCsv: String = "",
    val knownLimitations: String = ""
)


