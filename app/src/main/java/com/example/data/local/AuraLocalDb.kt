package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

import org.json.JSONObject

@Database(
    entities = [
        ProviderConfigEntity::class,
        LocalJobQueueEntity::class,
        ScreenActionLogEntity::class,
        LocalAnalyticsSnapshotEntity::class,
        ChannelScheduleEntity::class,
        ToolUpgradeHistoryEntity::class,
        AgencyAgentEntity::class,
        AgencyVersionHistoryEntity::class,
        SharedMemoryEntryEntity::class,
        AgentConversationLogEntity::class,
        BuildRepairHistoryEntity::class,
        SkillEntity::class,
        SkillVersionHistoryEntity::class,
        SkillWorkflowEntity::class,
        AgentSkillProfileEntity::class,
        SkillBenchmarkLogEntity::class,
        KnowledgeGraphNodeEntity::class,
        TelemetryMetricEntity::class,
        LocalizationGlossaryEntity::class,
        A2AAgentMessageEntity::class,
        GlobalScheduleEntity::class,
        ApkUpdateRecordEntity::class,
        BusinessOperationEntity::class,
        SyncedDeviceEntity::class,
        DriveVideoJobEntity::class,
        FeatureAcceptanceEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AuraLocalDb : RoomDatabase() {
    abstract fun providerConfigDao(): ProviderConfigDao
    abstract fun localJobQueueDao(): LocalJobQueueDao
    abstract fun screenActionLogDao(): ScreenActionLogDao
    abstract fun localAnalyticsDao(): LocalAnalyticsDao
    abstract fun channelScheduleDao(): ChannelScheduleDao
    abstract fun toolUpgradeHistoryDao(): ToolUpgradeHistoryDao
    abstract fun agencyAgentDao(): AgencyAgentDao
    abstract fun agencyVersionHistoryDao(): AgencyVersionHistoryDao
    abstract fun sharedMemoryDao(): SharedMemoryDao
    abstract fun agentConversationLogDao(): AgentConversationLogDao
    abstract fun buildRepairHistoryDao(): BuildRepairHistoryDao
    abstract fun skillDao(): SkillDao
    abstract fun skillVersionHistoryDao(): SkillVersionHistoryDao
    abstract fun skillWorkflowDao(): SkillWorkflowDao
    abstract fun agentSkillProfileDao(): AgentSkillProfileDao
    abstract fun skillBenchmarkLogDao(): SkillBenchmarkLogDao
    abstract fun knowledgeGraphDao(): KnowledgeGraphDao
    abstract fun telemetryMetricDao(): TelemetryMetricDao
    abstract fun localizationGlossaryDao(): LocalizationGlossaryDao
    abstract fun a2aAgentMessageDao(): A2AAgentMessageDao
    abstract fun globalScheduleDao(): GlobalScheduleDao
    abstract fun apkUpdateRecordDao(): ApkUpdateRecordDao
    abstract fun businessOperationDao(): BusinessOperationDao
    abstract fun syncedDeviceDao(): SyncedDeviceDao
    abstract fun driveVideoJobDao(): DriveVideoJobDao
    abstract fun featureAcceptanceDao(): FeatureAcceptanceDao

    companion object {
        @Volatile
        private var INSTANCE: AuraLocalDb? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `channel_schedules` (
                        `channelId` TEXT NOT NULL,
                        `channelTitle` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `videosPerDay` INTEGER NOT NULL,
                        `publishHoursCsv` TEXT NOT NULL,
                        `allowedTopicsCsv` TEXT NOT NULL,
                        `autoPublish` INTEGER NOT NULL,
                        `maxDailyBudgetUsd` REAL NOT NULL,
                        `timezone` TEXT NOT NULL,
                        `lastRunAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`channelId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tool_upgrade_history` (
                        `upgradeId` TEXT NOT NULL,
                        `toolName` TEXT NOT NULL,
                        `platform` TEXT NOT NULL,
                        `previousStateJson` TEXT NOT NULL,
                        `newStateJson` TEXT NOT NULL,
                        `sandboxReport` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`upgradeId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agency_agents` (
                        `agentId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `originalName` TEXT NOT NULL,
                        `division` TEXT NOT NULL,
                        `divisionLabel` TEXT NOT NULL,
                        `teamTag` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `vibe` TEXT NOT NULL,
                        `systemPrompt` TEXT NOT NULL,
                        `allowedToolsCsv` TEXT NOT NULL,
                        `maxActionsPerRun` INTEGER NOT NULL,
                        `maxDailyBudgetUsd` REAL NOT NULL,
                        `version` TEXT NOT NULL,
                        `previousVersionJson` TEXT NOT NULL,
                        `sourcePath` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `license` TEXT NOT NULL,
                        `attribution` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `importedFromExternal` INTEGER NOT NULL,
                        `evaluationReport` TEXT NOT NULL,
                        `totalRuns` INTEGER NOT NULL,
                        `lastRunStatus` TEXT NOT NULL,
                        `lastOutputSummary` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`agentId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agency_version_history` (
                        `historyId` TEXT NOT NULL,
                        `agentId` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `snapshotJson` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`historyId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `shared_memory_entries` (
                        `memoryKey` TEXT NOT NULL,
                        `namespace` TEXT NOT NULL,
                        `value` TEXT NOT NULL,
                        `ownerAgentId` TEXT NOT NULL,
                        `readRolesCsv` TEXT NOT NULL,
                        `writeRolesCsv` TEXT NOT NULL,
                        `version` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`memoryKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_conversation_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `fromAgentId` TEXT NOT NULL,
                        `toAgentId` TEXT NOT NULL,
                        `taskType` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `deliverableSummary` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `errorDetails` TEXT NOT NULL,
                        `tokensOrCost` REAL NOT NULL,
                        `createdAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `build_repair_history` (
                        `recordId` TEXT NOT NULL,
                        `repoFullName` TEXT NOT NULL,
                        `workflowRunId` INTEGER NOT NULL,
                        `runNumber` INTEGER NOT NULL,
                        `branch` TEXT NOT NULL,
                        `commitSha` TEXT NOT NULL,
                        `errorCategory` TEXT NOT NULL,
                        `diagnosis` TEXT NOT NULL,
                        `proposedFixSummary` TEXT NOT NULL,
                        `repairAttemptCount` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `artifactUrl` TEXT NOT NULL,
                        `apkSha256` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`recordId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `aura_skills` (
                        `skillId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `author` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `runtimeType` TEXT NOT NULL,
                        `sourcePlatform` TEXT NOT NULL,
                        `sourceUrl` TEXT NOT NULL,
                        `license` TEXT NOT NULL,
                        `dependenciesCsv` TEXT NOT NULL,
                        `permissionsCsv` TEXT NOT NULL,
                        `inputSchemaJson` TEXT NOT NULL,
                        `outputSchemaJson` TEXT NOT NULL,
                        `implementationCode` TEXT NOT NULL,
                        `unitTestsCode` TEXT NOT NULL,
                        `documentationMd` TEXT NOT NULL,
                        `testPassed` INTEGER NOT NULL,
                        `securityStatus` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `installed` INTEGER NOT NULL,
                        `previousSnapshotJson` TEXT NOT NULL,
                        `usageCount` INTEGER NOT NULL,
                        `successCount` INTEGER NOT NULL,
                        `failureCount` INTEGER NOT NULL,
                        `avgLatencyMs` INTEGER NOT NULL,
                        `assignedAgentIdsCsv` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`skillId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `skill_version_history` (
                        `historyId` TEXT NOT NULL,
                        `skillId` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `snapshotJson` TEXT NOT NULL,
                        `testOutput` TEXT NOT NULL,
                        `securityNotes` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`historyId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `skill_workflows` (
                        `workflowId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `objectivePrompt` TEXT NOT NULL,
                        `mode` TEXT NOT NULL,
                        `stepsJson` TEXT NOT NULL,
                        `scheduleCron` TEXT NOT NULL,
                        `webhookTriggerUrl` TEXT NOT NULL,
                        `version` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `lastCheckpointStep` INTEGER NOT NULL,
                        `lastRunSummary` TEXT NOT NULL,
                        `executionLogsJson` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`workflowId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_skill_profiles` (
                        `agentId` TEXT NOT NULL,
                        `installedSkillsCsv` TEXT NOT NULL,
                        `requiredSkillsCsv` TEXT NOT NULL,
                        `successfulTasks` INTEGER NOT NULL,
                        `failedTasks` INTEGER NOT NULL,
                        `avgExecutionMs` INTEGER NOT NULL,
                        `qualityScore` REAL NOT NULL,
                        `benchmarkStatus` TEXT NOT NULL,
                        `lastFailureAnalysis` TEXT NOT NULL,
                        `lastAutoLearnedSkillId` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`agentId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `skill_benchmark_logs` (
                        `benchmarkId` TEXT NOT NULL,
                        `agentId` TEXT NOT NULL,
                        `skillId` TEXT NOT NULL,
                        `taskPrompt` TEXT NOT NULL,
                        `beforeScore` REAL NOT NULL,
                        `afterScore` REAL NOT NULL,
                        `beforeSuccessRate` REAL NOT NULL,
                        `afterSuccessRate` REAL NOT NULL,
                        `latencyMs` INTEGER NOT NULL,
                        `passed` INTEGER NOT NULL,
                        `evidenceSummary` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`benchmarkId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `knowledge_graph_nodes` (
                        `nodeId` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `sourceCitationsCsv` TEXT NOT NULL,
                        `confidenceScore` REAL NOT NULL,
                        `relatedNodeIdsCsv` TEXT NOT NULL,
                        `allowedRolesCsv` TEXT NOT NULL,
                        `version` INTEGER NOT NULL,
                        `retentionDays` INTEGER NOT NULL,
                        `retrievalCount` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`nodeId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `resource_telemetry_logs` (
                        `metricId` TEXT NOT NULL,
                        `environment` TEXT NOT NULL,
                        `cpuLoadPercent` REAL NOT NULL,
                        `ramUsedMb` INTEGER NOT NULL,
                        `ramTotalMb` INTEGER NOT NULL,
                        `storageFreeMb` INTEGER NOT NULL,
                        `networkStatus` TEXT NOT NULL,
                        `activeWorkerCount` Int NOT NULL,
                        `apiQuotaRemaining` INTEGER NOT NULL,
                        `avgModelLatencyMs` INTEGER NOT NULL,
                        `avgRenderTimeMs` INTEGER NOT NULL,
                        `cloudExpenseUsd` REAL NOT NULL,
                        `routedTarget` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `recordedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`metricId`)
                    )
                    """.trimIndent().replace("`activeWorkerCount` Int NOT NULL", "`activeWorkerCount` INTEGER NOT NULL")
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `localization_glossary` (
                        `termId` TEXT NOT NULL,
                        `sourceTerm` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `translatedTerm` TEXT NOT NULL,
                        `pronunciationHint` TEXT NOT NULL,
                        `rtlRequired` INTEGER NOT NULL,
                        `contextNotes` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`termId`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `a2a_agent_messages` (
                        `messageId` TEXT NOT NULL,
                        `threadId` TEXT NOT NULL,
                        `protocol` TEXT NOT NULL,
                        `fromAgentId` TEXT NOT NULL,
                        `toAgentId` TEXT NOT NULL,
                        `messageType` TEXT NOT NULL,
                        `topic` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `confidenceScore` REAL NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`messageId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `global_schedules` (
                        `scheduleId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `priority` TEXT NOT NULL,
                        `cronExpression` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `lastCheckpointJson` TEXT NOT NULL,
                        `runsCount` INTEGER NOT NULL,
                        `lastRunAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`scheduleId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `apk_update_records` (
                        `updateId` TEXT NOT NULL,
                        `versionTag` TEXT NOT NULL,
                        `versionCode` INTEGER NOT NULL,
                        `packageId` TEXT NOT NULL,
                        `apkSha256` TEXT NOT NULL,
                        `signatureMatched` INTEGER NOT NULL,
                        `localApkPath` TEXT NOT NULL,
                        `backupPath` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`updateId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_operations` (
                        `itemId` TEXT NOT NULL,
                        `operationType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `projectedRevenueUsd` REAL NOT NULL,
                        `estimatedCostUsd` REAL NOT NULL,
                        `isFinancialCommitment` INTEGER NOT NULL,
                        `ownerApproved` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`itemId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `synced_devices` (
                        `deviceId` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `platform` TEXT NOT NULL,
                        `tokenFingerprint` TEXT NOT NULL,
                        `stateVersion` INTEGER NOT NULL,
                        `revoked` INTEGER NOT NULL,
                        `lastSyncAtMs` INTEGER NOT NULL,
                        `registeredAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`deviceId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `drive_video_jobs` (
                        `jobId` TEXT NOT NULL,
                        `driveFileId` TEXT NOT NULL,
                        `sourcePdfFileId` TEXT NOT NULL,
                        `sourceDownloadUrl` TEXT NOT NULL,
                        `originalFilename` TEXT NOT NULL,
                        `sourceSha256` TEXT NOT NULL,
                        `localSourcePath` TEXT NOT NULL,
                        `detectedCategory` TEXT NOT NULL,
                        `assignedChannelId` TEXT NOT NULL,
                        `assignedPlaylistId` TEXT NOT NULL,
                        `editedFilePath` TEXT NOT NULL,
                        `thumbnailPath` TEXT NOT NULL,
                        `subtitleFilePath` TEXT NOT NULL,
                        `editingOpsSummary` TEXT NOT NULL,
                        `hookText` TEXT NOT NULL,
                        `copyrightRiskFlag` INTEGER NOT NULL,
                        `rightsAuthorized` INTEGER NOT NULL,
                        `seoTitle` TEXT NOT NULL,
                        `seoDescription` TEXT NOT NULL,
                        `hashtagsCsv` TEXT NOT NULL,
                        `visibility` TEXT NOT NULL,
                        `scheduledPublishIso` TEXT NOT NULL,
                        `youtubeVideoId` TEXT NOT NULL,
                        `youtubeUrl` TEXT NOT NULL,
                        `uploadStatus` TEXT NOT NULL,
                        `viewsCount` INTEGER NOT NULL,
                        `watchTimeMinutes` REAL NOT NULL,
                        `retentionPercent` REAL NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`jobId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `feature_acceptance_states` (
                        `featureKey` TEXT NOT NULL,
                        `moduleRange` TEXT NOT NULL,
                        `featureName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `testStatus` TEXT NOT NULL,
                        `lastSuccessAtMs` INTEGER NOT NULL,
                        `requiredPermissions` TEXT NOT NULL,
                        `dependenciesCsv` TEXT NOT NULL,
                        `knownLimitations` TEXT NOT NULL,
                        PRIMARY KEY(`featureKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AuraLocalDb {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuraLocalDb::class.java,
                    "aura_ai_company_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { INSTANCE = it }
            }
        }

        suspend fun seedDefaultProvidersIfNeeded(db: AuraLocalDb) {
            val defaults = listOf(
                ProviderConfigEntity(
                    providerId = "firebase_gemini",
                    displayName = "Google Gemini (Firebase AI Logic)",
                    category = "TEXT",
                    baseUrl = "firebase://ai-logic",
                    defaultModel = "gemini-3.8-flash",
                    availableModelsCsv = "gemini-3.8-flash,gemini-3.5-flash-lite,gemini-4-argon,gemini-nano-banana-2.1,gemini-3.1-flash-tts-preview",
                    requiresApiKey = false,
                    enabled = true,
                    priorityOrder = 1,
                    estimatedCostPer1kUnits = 0.0,
                    lastStatus = "BUILT_IN"
                ),
                ProviderConfigEntity(
                    providerId = "firebase_gemini_image",
                    displayName = "Gemini Nano Banana 2.1 (Image)",
                    category = "IMAGE",
                    baseUrl = "firebase://ai-logic-image",
                    defaultModel = "gemini-nano-banana-2.1",
                    availableModelsCsv = "gemini-nano-banana-2.1,gemini-3-pro-image,gemini-3.1-flash-lite-image",
                    requiresApiKey = false,
                    enabled = true,
                    priorityOrder = 2,
                    estimatedCostPer1kUnits = 0.02,
                    lastStatus = "BUILT_IN"
                ),
                ProviderConfigEntity(
                    providerId = "android_tts_local",
                    displayName = "On-Device Multilingual Voice + MediaCodec MP4",
                    category = "VOICE",
                    baseUrl = "local://android-tts-mediacodec",
                    defaultModel = "android-tts-en-ur-hi",
                    availableModelsCsv = "android-tts-en-ur-hi,gemini-3.1-flash-tts-preview",
                    requiresApiKey = false,
                    enabled = true,
                    priorityOrder = 3,
                    estimatedCostPer1kUnits = 0.0,
                    lastStatus = "LOCAL_READY"
                ),
                ProviderConfigEntity(
                    providerId = "gemini_direct",
                    displayName = "Google Gemini Direct API (Optional Key)",
                    category = "TEXT",
                    baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                    defaultModel = "gemini-2.5-flash",
                    availableModelsCsv = "gemini-2.5-flash,gemini-2.5-flash-lite,gemini-2.5-pro",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 4,
                    estimatedCostPer1kUnits = 0.0004
                ),
                ProviderConfigEntity(
                    providerId = "openrouter",
                    displayName = "OpenRouter Multi-Model Gateway",
                    category = "TEXT",
                    baseUrl = "https://openrouter.ai/api/v1",
                    defaultModel = "google/gemini-2.5-flash",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 5,
                    estimatedCostPer1kUnits = 0.001
                ),
                ProviderConfigEntity(
                    providerId = "deepseek",
                    displayName = "DeepSeek API",
                    category = "TEXT",
                    baseUrl = "https://api.deepseek.com/v1",
                    defaultModel = "deepseek-chat",
                    availableModelsCsv = "deepseek-chat,deepseek-reasoner",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 5,
                    estimatedCostPer1kUnits = 0.0005
                ),
                ProviderConfigEntity(
                    providerId = "groq",
                    displayName = "Groq Cloud (Fast LPU Inference)",
                    category = "TEXT",
                    baseUrl = "https://api.groq.com/openai/v1",
                    defaultModel = "llama-3.3-70b-versatile",
                    availableModelsCsv = "llama-3.3-70b-versatile,llama-3.1-8b-instant,mixtral-8x7b-32768",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 6,
                    estimatedCostPer1kUnits = 0.0002
                ),
                ProviderConfigEntity(
                    providerId = "huggingface",
                    displayName = "Hugging Face Inference (Wan 2.2 / LTX / FLUX / Kokoro)",
                    category = "VIDEO",
                    baseUrl = "https://router.huggingface.co/hf-inference/models",
                    defaultModel = "Wan-AI/Wan2.2-T2V-A14B",
                    availableModelsCsv = "Wan-AI/Wan2.2-T2V-A14B,Lightricks/LTX-Video,tencent/HunyuanVideo,black-forest-labs/FLUX.1-schnell,hexgrad/Kokoro-82M",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 6,
                    estimatedCostPer1kUnits = 0.05
                ),
                ProviderConfigEntity(
                    providerId = "openai_compat",
                    displayName = "OpenAI / Compatible API",
                    category = "TEXT",
                    baseUrl = "https://api.openai.com/v1",
                    defaultModel = "gpt-4o-mini",
                    availableModelsCsv = "gpt-4o-mini,gpt-4o,o3-mini",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 7,
                    estimatedCostPer1kUnits = 0.002
                ),
                ProviderConfigEntity(
                    providerId = "qwen",
                    displayName = "Alibaba Qwen (DashScope API)",
                    category = "TEXT",
                    baseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
                    defaultModel = "qwen-plus",
                    availableModelsCsv = "qwen-plus,qwen-max,qwen-turbo",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 8,
                    estimatedCostPer1kUnits = 0.0012
                ),
                ProviderConfigEntity(
                    providerId = "moonshot",
                    displayName = "Moonshot AI / Kimi API",
                    category = "TEXT",
                    baseUrl = "https://api.moonshot.cn/v1",
                    defaultModel = "moonshot-v1-8k",
                    availableModelsCsv = "moonshot-v1-8k,moonshot-v1-32k",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 9,
                    estimatedCostPer1kUnits = 0.0015
                ),
                ProviderConfigEntity(
                    providerId = "azure_openai",
                    displayName = "Azure OpenAI Service",
                    category = "TEXT",
                    baseUrl = "https://YOUR_RESOURCE.openai.azure.com/openai/deployments/YOUR_DEPLOYMENT",
                    defaultModel = "gpt-4o-mini",
                    availableModelsCsv = "gpt-4o-mini,gpt-4o",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 10,
                    estimatedCostPer1kUnits = 0.002
                ),
                ProviderConfigEntity(
                    providerId = "ollama_local",
                    displayName = "Ollama Local / LAN Server (No Key)",
                    category = "TEXT",
                    baseUrl = "http://127.0.0.1:11434",
                    defaultModel = "llama3.2",
                    requiresApiKey = false,
                    enabled = false,
                    priorityOrder = 11,
                    estimatedCostPer1kUnits = 0.0
                ),
                ProviderConfigEntity(
                    providerId = "edge_tts",
                    displayName = "Edge TTS Multilingual Neural Voices (Free via MPT)",
                    category = "VOICE",
                    baseUrl = "mpt://edge-tts",
                    defaultModel = "en-US-AndrewMultilingualNeural",
                    availableModelsCsv = "en-US-AndrewMultilingualNeural,ur-PK-AsadNeural,ur-PK-UzmaNeural,hi-IN-MadhurNeural,ar-SA-HamedNeural",
                    requiresApiKey = false,
                    enabled = true,
                    priorityOrder = 12,
                    estimatedCostPer1kUnits = 0.0,
                    lastStatus = "LOCAL_READY"
                ),
                ProviderConfigEntity(
                    providerId = "pexels",
                    displayName = "Pexels Stock Video & Photo API",
                    category = "STOCK",
                    baseUrl = "https://api.pexels.com",
                    defaultModel = "pexels-v1-videos",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 13,
                    estimatedCostPer1kUnits = 0.0
                ),
                ProviderConfigEntity(
                    providerId = "pixabay",
                    displayName = "Pixabay Stock Video & Audio API",
                    category = "STOCK",
                    baseUrl = "https://pixabay.com/api",
                    defaultModel = "pixabay-videos-v1",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 14,
                    estimatedCostPer1kUnits = 0.0
                ),
                ProviderConfigEntity(
                    providerId = "moneyprinter_turbo",
                    displayName = "MoneyPrinterTurbo Docker Video Backend (MIT)",
                    category = "VIDEO",
                    baseUrl = "http://10.0.2.2:8080",
                    defaultModel = "moneyprinter-turbo-fastapi",
                    availableModelsCsv = "moneyprinter-turbo-fastapi,edge-tts,pexels,pixabay",
                    requiresApiKey = false,
                    enabled = true,
                    priorityOrder = 15,
                    estimatedCostPer1kUnits = 0.0
                ),
                ProviderConfigEntity(
                    providerId = "youtube_oauth",
                    displayName = "YouTube Data v3 & Analytics OAuth 2.0",
                    category = "YOUTUBE",
                    baseUrl = "https://www.googleapis.com/youtube/v3",
                    defaultModel = "youtube-data-v3",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 16,
                    estimatedCostPer1kUnits = 0.0
                )
            )
            db.providerConfigDao().insertAllIfMissing(defaults)
        }

        suspend fun seedAgencyAgentsFromAssets(context: Context, db: AuraLocalDb) {
            runCatching {
                val raw = context.assets.open("agency_agents_catalog.json").bufferedReader().use { it.readText() }
                val root = JSONObject(raw)
                val arr = root.getJSONArray("agents")
                val list = ArrayList<AgencyAgentEntity>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val teamTag = o.optString("teamTag", "MARKETPLACE")
                    val isCore = teamTag == "YOUTUBE_SPECIALIST" || teamTag == "DEVELOPMENT"
                    list += AgencyAgentEntity(
                        agentId = o.getString("agentId"),
                        name = o.getString("name"),
                        originalName = o.optString("originalName", o.getString("name")),
                        division = o.optString("division", "specialized"),
                        divisionLabel = o.optString("divisionLabel", "Specialized"),
                        teamTag = teamTag,
                        description = o.optString("description"),
                        vibe = o.optString("vibe"),
                        systemPrompt = o.optString("systemPrompt"),
                        allowedToolsCsv = o.optString("allowedToolsCsv", "ai_generate,shared_memory_read"),
                        maxActionsPerRun = o.optInt("maxActionsPerRun", if (isCore) 8 else 4),
                        maxDailyBudgetUsd = o.optDouble("maxDailyBudgetUsd", if (isCore) 5.0 else 2.0),
                        version = o.optString("version", "1.0.0"),
                        sourcePath = o.optString("sourcePath"),
                        sourceUrl = o.optString("sourceUrl"),
                        license = o.optString("license", "MIT"),
                        attribution = o.optString("attribution", "msitarzewski/agency-agents — Copyright (c) 2025 AgentLand Contributors"),
                        enabled = isCore,
                        importedFromExternal = false
                    )
                }
                db.agencyAgentDao().insertAllIfMissing(list)
                if (db.sharedMemoryDao().getByKey("company_charter") == null) {
                    db.sharedMemoryDao().upsert(
                        SharedMemoryEntryEntity(
                            memoryKey = "company_charter",
                            namespace = "strategy",
                            value = "AURA AI Autonomous YouTube & Engineering Company. Powered by msitarzewski/agency-agents (MIT). Zero fake metrics, zero copyright infringement.",
                            ownerAgentId = "agents-orchestrator",
                            readRolesCsv = "*",
                            writeRolesCsv = "OWNER,agents-orchestrator"
                        )
                    )
                }
            }
        }

        suspend fun seedSkillOsCatalogIfNeeded(db: AuraLocalDb) {
            val coreSkills = listOf(
                SkillEntity(
                    skillId = "skill_discovery_engine",
                    name = "GitHub, HuggingFace & MCP Skill Discovery",
                    category = "Agent Management",
                    description = "Searches GitHub, HuggingFace, and MCP catalogs, detects duplicates, inspects licenses/dependencies/CVEs, and plans isolated installation.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "NETWORK_READ,GITHUB_API,SKILL_INSTALL",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "agents-orchestrator,engineering-tool-evaluator"
                ),
                SkillEntity(
                    skillId = "skill_creator_engineer",
                    name = "Autonomous Skill Creator & Test Harness",
                    category = "Software Development",
                    description = "Designs architecture, schemas, docs, and unit tests for new Python/JS/TS/Kotlin/MCP skills and blocks unverified registration.",
                    runtimeType = "NODE_SANDBOX",
                    permissionsCsv = "AI_GENERATE,SANDBOX_TEST,SKILL_REGISTER",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "engineering-ai-engineer,engineering-backend-architect"
                ),
                SkillEntity(
                    skillId = "skill_computer_use_a11y",
                    name = "Universal Computer Use (Visual Grounding + A11y)",
                    category = "Computer Use",
                    description = "Inspects accessibility trees, grounds target controls before tap/type/swipe, verifies state changes, and blocks MFA/CAPTCHA bypasses.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "ACCESSIBILITY_SERVICE,SCREEN_READ",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "engineering-mobile-app-builder,testing-reality-checker"
                ),
                SkillEntity(
                    skillId = "skill_web_deep_research",
                    name = "Deep Multi-Source Web Intelligence",
                    category = "Research",
                    description = "Runs deep web & RSS research with multi-source fact checking, robots compliance, citation URLs, retrieval dates, and confidence scoring.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "NETWORK_READ,KNOWLEDGE_WRITE",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "product-trend-researcher"
                ),
                SkillEntity(
                    skillId = "skill_video_director_pro",
                    name = "Video Director Pro (Storyboarding, Diffusion & MediaCodec)",
                    category = "Video",
                    description = "Plans hooks, retention pacing, scene storyboards, AI scenes/video synthesis, subtitles, multi-aspect exports, and QA inspection.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "AI_GENERATE,MEDIA_RENDER,MEDIA_QA",
                    dependenciesCsv = "skill_voice_multilingual_tts",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "marketing-content-creator,design-studio-producer"
                ),
                SkillEntity(
                    skillId = "skill_voice_multilingual_tts",
                    name = "Multilingual Voice Engineer & Pronunciation Dict",
                    category = "Voice",
                    description = "Synthesizes Urdu, Roman Urdu, English, Hindi & Arabic narration with emotion pacing, pronunciation dictionary, and consent-only voice licensing.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "AUDIO_TTS,GLOSSARY_READ",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "marketing-content-creator,design-studio-producer"
                ),
                SkillEntity(
                    skillId = "skill_audio_enhancer",
                    name = "Audio Mastering, Separation & SFX Mixer",
                    category = "Audio",
                    description = "Manages WAV/AAC normalization, noise gate presets, background music ducking profiles, and podcast/audiobook timing.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "MEDIA_RENDER",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "design-studio-producer"
                ),
                SkillEntity(
                    skillId = "skill_image_thumbnail_lab",
                    name = "Nano Banana 2.1 Image & Thumbnail Designer",
                    category = "Image",
                    description = "Generates high-contrast 16:9 thumbnails, channel branding art, and A/B visual hook variants.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "AI_GENERATE",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "marketing-content-creator,marketing-instagram-curator"
                ),
                SkillEntity(
                    skillId = "skill_animation_kenburns",
                    name = "Motion Graphics & Kinetic Subtitle Animator",
                    category = "Animation",
                    description = "Renders hardware-accelerated Ken Burns pan/zoom motion, crossfade scene transitions, and animated lower-thirds.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "MEDIA_RENDER",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "design-studio-producer"
                ),
                SkillEntity(
                    skillId = "skill_web_automation_pw",
                    name = "Authorized Browser & DOM Automation",
                    category = "Web Automation",
                    description = "Automates authorized dashboards and price/availability checks via companion Playwright with visual confirmation.",
                    runtimeType = "API_CONNECTOR",
                    permissionsCsv = "BACKEND_SYNC,NETWORK_READ",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "engineering-devops-automator"
                ),
                SkillEntity(
                    skillId = "skill_youtube_growth_seo",
                    name = "YouTube Autopilot, SEO & Optimization",
                    category = "YouTube",
                    description = "Researches video gaps, optimizes titles/chapters/tags, schedules compliant Data API v3 uploads, and tracks CTR & retention.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "YOUTUBE_OAUTH,AI_GENERATE",
                    dependenciesCsv = "skill_web_deep_research",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "marketing-seo-specialist,marketing-growth-hacker"
                ),
                SkillEntity(
                    skillId = "skill_social_omni_repurpose",
                    name = "Shorts, TikTok & Instagram Repurposing Engine",
                    category = "Social Media",
                    description = "Adapts long-form topics into vertical 9:16 clips, carousels, captions, and platform-specific hashtag graphs.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "AI_GENERATE",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "marketing-tiktok-strategist,marketing-instagram-curator"
                ),
                SkillEntity(
                    skillId = "skill_android_ci_release",
                    name = "Android & GitHub Actions APK Release Engineer",
                    category = "Android Development",
                    description = "Diagnoses Gradle/Kotlin CI failures, enforces bounded retries, verifies APK manifests/SHA-256, and manages signed releases.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "GITHUB_API,CI_INSPECT",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "engineering-mobile-app-builder,engineering-devops-automator"
                ),
                SkillEntity(
                    skillId = "skill_ai_reasoning_rag",
                    name = "Multi-Step Reasoning, Planning & RAG Engine",
                    category = "AI and Reasoning",
                    description = "Decomposes complex objectives, selects optimal models by cost/quality, runs self-reflection, and grounds answers in verified memory.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "AI_GENERATE,KNOWLEDGE_READ,KNOWLEDGE_WRITE",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "agents-orchestrator,engineering-ai-engineer"
                ),
                SkillEntity(
                    skillId = "skill_business_intel",
                    name = "Legitimate Business, SaaS & Proposal Strategist",
                    category = "Business",
                    description = "Researches digital products, affiliate programs, freelance RFPs, invoices & roadmaps while gating financial commitments on owner approval.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "NETWORK_READ,AI_GENERATE,OWNER_APPROVAL_REQUIRED",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "agents-orchestrator"
                ),
                SkillEntity(
                    skillId = "skill_data_analytics_csv",
                    name = "Analytics Warehouse, Forecasting & CSV Exporter",
                    category = "Data",
                    description = "Aggregates channel metrics, detects performance anomalies, computes trends, and exports clean CSV/JSON datasets.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "ANALYTICS_READ,EXPORT_DATA",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "analytics-reporter"
                ),
                SkillEntity(
                    skillId = "skill_cyber_secret_scanner",
                    name = "Defensive Security, Secret Leak & Dependency Auditor",
                    category = "Cybersecurity",
                    description = "Scans workspaces for leaked tokens/keystores, audits manifests/permissions, checks licenses, and blocks unsafe code patterns.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "SECURITY_AUDIT,CI_INSPECT",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "engineering-devops-automator,testing-reality-checker"
                ),
                SkillEntity(
                    skillId = "skill_multilingual_globalizer",
                    name = "Multilingual Localization (Urdu, Roman Urdu, EN, HI, AR+)",
                    category = "Translation",
                    description = "Translates scripts, subtitles, and metadata across 10+ languages with RTL awareness and shared glossary consistency.",
                    runtimeType = "KOTLIN_ENGINE",
                    permissionsCsv = "AI_GENERATE,GLOSSARY_READ,GLOSSARY_WRITE",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "marketing-content-creator,marketing-seo-specialist"
                ),
                SkillEntity(
                    skillId = "skill_workflow_composer",
                    name = "Autonomous Workflow Composer & Recovery Engine",
                    category = "Productivity",
                    description = "Compiles natural-language goals into conditional/parallel/sequential workflows with checkpoints, webhooks, and human-approval gates.",
                    runtimeType = "WORKFLOW_TEMPLATE",
                    permissionsCsv = "WORKFLOW_EXEC,CHECKPOINT_WRITE",
                    testPassed = true,
                    securityStatus = "VERIFIED",
                    enabled = true,
                    installed = true,
                    assignedAgentIdsCsv = "agents-orchestrator,engineering-devops-automator"
                )
            )
            db.skillDao().insertAllIfMissing(coreSkills)

            val starterGlossary = listOf(
                LocalizationGlossaryEntity("gl_ur_ai", "Artificial Intelligence", "ur", "مصنوعی ذہانت", "masnoo-ee zahaanat", rtlRequired = true, contextNotes = "Formal Urdu tech broadcasts"),
                LocalizationGlossaryEntity("gl_ru_ai", "Artificial Intelligence", "ur-Latn", "Masnooi Zahaanat / AI", "mas-noo-ee za-haa-nat", rtlRequired = false, contextNotes = "Roman Urdu Shorts & Hinglish hooks"),
                LocalizationGlossaryEntity("gl_hi_ai", "Artificial Intelligence", "hi", "कृत्रिम बुद्धिमत्ता", "kritrim buddhimatta", rtlRequired = false, contextNotes = "Formal Hindi scripts"),
                LocalizationGlossaryEntity("gl_ar_ai", "Artificial Intelligence", "ar", "الذكاء الاصطناعي", "ath-thakaa al-istinaa-ee", rtlRequired = true, contextNotes = "Arabic localization"),
                LocalizationGlossaryEntity("gl_ur_sub", "Subscribe to the channel", "ur", "چینل کو سبسکرائب کریں", "channel ko subscribe karein", rtlRequired = true, contextNotes = "Call to action")
            )
            db.localizationGlossaryDao().insertAllIfMissing(starterGlossary)

            val starterNodes = listOf(
                KnowledgeGraphNodeEntity(
                    nodeId = "kg_aura_charter",
                    category = "PROJECT_KNOWLEDGE",
                    title = "AURA Skill OS Architecture",
                    content = "Self-extending multi-agent ecosystem (Modules 26-45) requiring passing unit tests & security inspection prior to skill registration.",
                    sourceCitationsCsv = "internal://aura-skill-os",
                    confidenceScore = 1.0,
                    relatedNodeIdsCsv = "kg_yt_policy,kg_security_gate",
                    allowedRolesCsv = "*"
                ),
                KnowledgeGraphNodeEntity(
                    nodeId = "kg_security_gate",
                    category = "TOOL_CONFIG",
                    title = "Zero-Leak Secret & License Policy",
                    content = "All discovered or generated skills must pass static secret/DCL checks and license validation (MIT/Apache-2.0/BSD) before activation.",
                    sourceCitationsCsv = "internal://security-policy",
                    confidenceScore = 1.0,
                    relatedNodeIdsCsv = "kg_aura_charter",
                    allowedRolesCsv = "*"
                ),
                KnowledgeGraphNodeEntity(
                    nodeId = "kg_yt_policy",
                    category = "VIDEO_KNOWLEDGE",
                    title = "YouTube Retention & Originality Standard",
                    content = "Every generated video enforces 3-second hook framing, visual scene pacing, original voiceover narration, and zero copied third-party media.",
                    sourceCitationsCsv = "internal://youtube-qa",
                    confidenceScore = 0.96,
                    relatedNodeIdsCsv = "kg_aura_charter",
                    allowedRolesCsv = "YOUTUBE_SPECIALIST,DEVELOPMENT,agents-orchestrator"
                )
            )
            db.knowledgeGraphDao().insertAllIfMissing(starterNodes)
        }

        suspend fun seedEnterpriseV6CatalogIfNeeded(db: AuraLocalDb) {
            val defaultSchedules = listOf(
                GlobalScheduleEntity("sched_research", "Continuous Niche & Trend Research", "RESEARCH", "HIGH", "0 */4 * * *", true),
                GlobalScheduleEntity("sched_standup", "Daily Multi-Agent Standup & Consensus", "AGENT_MEETING", "HIGH", "0 8 * * *", true),
                GlobalScheduleEntity("sched_drive_reels", "Google Drive to YouTube Reels Scan", "DRIVE_REELS", "HIGH", "0 10,16 * * *", true),
                GlobalScheduleEntity("sched_repo_ci", "GitHub Repository & CI Monitor", "DEVOPS_CI", "NORMAL", "*/30 * * * *", true),
                GlobalScheduleEntity("sched_weekly_qa", "Weekly QA & Improvement Report", "REPORT", "NORMAL", "0 9 * * 1", true),
                GlobalScheduleEntity("sched_monthly_sec", "Monthly Security & Dependency Audit", "SECURITY", "LOW", "0 2 1 * *", true)
            )
            db.globalScheduleDao().insertAllIfMissing(defaultSchedules)

            val defaultAcceptance = listOf(
                FeatureAcceptanceEntity("cloud_brain", "M46", "24/7 Cloud Autonomous Brain", "TESTING", "PENDING", requiredPermissions = "INTERNET", dependenciesCsv = "BackendSyncClient"),
                FeatureAcceptanceEntity("a2a_network", "M47", "Global A2A Agent Intelligence Network", "TESTING", "PENDING", requiredPermissions = "INTERNET", dependenciesCsv = "AgencyAgentEngine,EnterpriseOperationsEngine"),
                FeatureAcceptanceEntity("model_router", "M48", "Universal API & Model Router", "TESTING", "PENDING", requiredPermissions = "INTERNET", dependenciesCsv = "ModelProviderClient"),
                FeatureAcceptanceEntity("credential_vault", "M49", "Encrypted Credential & Identity Vault", "TESTING", "PENDING", requiredPermissions = "ANDROID_KEYSTORE", dependenciesCsv = "CryptoVault"),
                FeatureAcceptanceEntity("apk_self_update", "M50", "Production APK Self-Update Engine", "TESTING", "PENDING", requiredPermissions = "REQUEST_INSTALL_PACKAGES", dependenciesCsv = "ApkSelfUpdateManager"),
                FeatureAcceptanceEntity("github_devops", "M51", "Autonomous GitHub DevOps Factory", "TESTING", "PENDING", requiredPermissions = "INTERNET", dependenciesCsv = "GitHubClient,BuildEngineerAgent"),
                FeatureAcceptanceEntity("youtube_growth", "M52", "YouTube Growth Intelligence Engine", "TESTING", "PENDING", requiredPermissions = "INTERNET", dependenciesCsv = "YouTubeApiClient,AuraVideoEngine"),
                FeatureAcceptanceEntity("global_scheduler", "M53", "Global Autonomous Task Scheduler", "TESTING", "PENDING", requiredPermissions = "BACKGROUND_EXEC", dependenciesCsv = "GlobalScheduleDao"),
                FeatureAcceptanceEntity("disaster_recovery", "M54", "Disaster Recovery & Self-Healing", "TESTING", "PENDING", requiredPermissions = "BACKUP_EXPORT", dependenciesCsv = "BackupManager"),
                FeatureAcceptanceEntity("monitoring_center", "M55", "Central Monitoring & Audit Center", "TESTING", "PENDING", requiredPermissions = "AUDIT_LOG", dependenciesCsv = "AuraLocalDb"),
                FeatureAcceptanceEntity("business_ops", "M56", "Autonomous Business Operations (Approval Gated)", "TESTING", "PENDING", requiredPermissions = "OWNER_APPROVAL", dependenciesCsv = "EnterpriseOperationsEngine"),
                FeatureAcceptanceEntity("multi_device_sync", "M57", "Multi-Device Synchronization & Revocation", "TESTING", "PENDING", requiredPermissions = "INTERNET", dependenciesCsv = "SyncedDeviceDao"),
                FeatureAcceptanceEntity("drive_to_youtube", "M58", "Google Drive to YouTube Reels Factory", "TESTING", "PENDING", requiredPermissions = "INTERNET,DRIVE_OAUTH,YOUTUBE_OAUTH", dependenciesCsv = "GoogleDriveClient,DriveToYouTubeFactory")
            )
            db.featureAcceptanceDao().insertAllIfMissing(defaultAcceptance)
        }
    }
}
