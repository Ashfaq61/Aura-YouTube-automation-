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
        BuildRepairHistoryEntity::class
    ],
    version = 4,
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

        fun getInstance(context: Context): AuraLocalDb {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuraLocalDb::class.java,
                    "aura_ai_company_local.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
                    providerId = "openrouter",
                    displayName = "OpenRouter Multi-Model Gateway",
                    category = "TEXT",
                    baseUrl = "https://openrouter.ai/api/v1",
                    defaultModel = "google/gemini-2.5-flash",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 4,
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
                    displayName = "OpenAI-Compatible Endpoint",
                    category = "TEXT",
                    baseUrl = "https://api.openai.com/v1",
                    defaultModel = "gpt-4o-mini",
                    requiresApiKey = true,
                    enabled = false,
                    priorityOrder = 7,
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
                    priorityOrder = 8,
                    estimatedCostPer1kUnits = 0.0
                ),
                ProviderConfigEntity(
                    providerId = "pexels",
                    displayName = "Pexels Stock Video & Photo API",
                    category = "STOCK",
                    baseUrl = "https://api.pexels.com",
                    defaultModel = "pexels-v1-videos",
                    requiresApiKey = true,
                    enabled = true,
                    priorityOrder = 9,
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
                    priorityOrder = 10,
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
    }
}
