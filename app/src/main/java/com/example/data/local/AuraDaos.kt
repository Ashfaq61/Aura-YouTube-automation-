package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderConfigDao {
    @Query("SELECT * FROM provider_configs ORDER BY priorityOrder ASC")
    fun observeAll(): Flow<List<ProviderConfigEntity>>

    @Query("SELECT * FROM provider_configs ORDER BY priorityOrder ASC")
    suspend fun getAllOnce(): List<ProviderConfigEntity>

    @Query("SELECT * FROM provider_configs WHERE providerId = :id LIMIT 1")
    suspend fun getById(id: String): ProviderConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ProviderConfigEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(entities: List<ProviderConfigEntity>)

    @Query("UPDATE provider_configs SET lastStatus = :status, lastLatencyMs = :latencyMs, lastError = :error, availableModelsCsv = :modelsCsv, updatedAtMs = :now WHERE providerId = :id")
    suspend fun updateHealth(id: String, status: String, latencyMs: Long, error: String, modelsCsv: String, now: Long)

    @Query("UPDATE provider_configs SET totalRequests = totalRequests + 1, totalTokensOrUnits = totalTokensOrUnits + :units, totalSpendUsd = totalSpendUsd + :cost, updatedAtMs = :now WHERE providerId = :id")
    suspend fun recordUsage(id: String, units: Long, cost: Double, now: Long)

    @Query("UPDATE provider_configs SET defaultModel = :model, enabled = :enabled, baseUrl = :baseUrl, updatedAtMs = :now WHERE providerId = :id")
    suspend fun updateSettings(id: String, model: String, enabled: Boolean, baseUrl: String, now: Long)
}

@Dao
interface LocalJobQueueDao {
    @Query("SELECT * FROM local_job_queue ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<LocalJobQueueEntity>>

    @Query("SELECT * FROM local_job_queue WHERE status IN ('RUNNING', 'PAUSED', 'FAILED') ORDER BY updatedAtMs DESC LIMIT 1")
    suspend fun getLatestRecoverableJob(): LocalJobQueueEntity?

    @Query("SELECT * FROM local_job_queue WHERE idempotencyKey = :key LIMIT 1")
    suspend fun findByIdempotencyKey(key: String): LocalJobQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: LocalJobQueueEntity)

    @Query("DELETE FROM local_job_queue WHERE jobId = :jobId")
    suspend fun deleteById(jobId: String)
}

@Dao
interface ScreenActionLogDao {
    @Query("SELECT * FROM screen_action_logs ORDER BY createdAtMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<ScreenActionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: ScreenActionLogEntity)

    @Query("DELETE FROM screen_action_logs")
    suspend fun clearAll()
}

@Dao
interface LocalAnalyticsDao {
    @Query("SELECT * FROM local_analytics_snapshots ORDER BY recordedAtMs DESC")
    fun observeAll(): Flow<List<LocalAnalyticsSnapshotEntity>>

    @Query("SELECT * FROM local_analytics_snapshots WHERE channelId = :channelId ORDER BY recordedAtMs DESC")
    fun observeByChannel(channelId: String): Flow<List<LocalAnalyticsSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: LocalAnalyticsSnapshotEntity)
}

@Dao
interface ChannelScheduleDao {
    @Query("SELECT * FROM channel_schedules ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<ChannelScheduleEntity>>

    @Query("SELECT * FROM channel_schedules WHERE channelId = :channelId LIMIT 1")
    suspend fun getByChannelId(channelId: String): ChannelScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(schedule: ChannelScheduleEntity)
}

@Dao
interface ToolUpgradeHistoryDao {
    @Query("SELECT * FROM tool_upgrade_history ORDER BY createdAtMs DESC LIMIT 100")
    fun observeAll(): Flow<List<ToolUpgradeHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ToolUpgradeHistoryEntity)
}

@Dao
interface AgencyAgentDao {
    @Query("SELECT * FROM agency_agents ORDER BY enabled DESC, CASE teamTag WHEN 'YOUTUBE_SPECIALIST' THEN 0 WHEN 'DEVELOPMENT' THEN 1 WHEN 'EXTERNAL' THEN 2 ELSE 3 END, name ASC")
    fun observeAll(): Flow<List<AgencyAgentEntity>>

    @Query("SELECT * FROM agency_agents WHERE agentId = :agentId LIMIT 1")
    suspend fun getById(agentId: String): AgencyAgentEntity?

    @Query("SELECT COUNT(*) FROM agency_agents")
    suspend fun countAll(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(list: List<AgencyAgentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AgencyAgentEntity)
}

@Dao
interface AgencyVersionHistoryDao {
    @Query("SELECT * FROM agency_version_history ORDER BY createdAtMs DESC LIMIT 100")
    fun observeAll(): Flow<List<AgencyVersionHistoryEntity>>

    @Query("SELECT * FROM agency_version_history WHERE agentId = :agentId ORDER BY createdAtMs DESC LIMIT 20")
    suspend fun getByAgentId(agentId: String): List<AgencyVersionHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AgencyVersionHistoryEntity)
}

@Dao
interface SharedMemoryDao {
    @Query("SELECT * FROM shared_memory_entries ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<SharedMemoryEntryEntity>>

    @Query("SELECT * FROM shared_memory_entries WHERE memoryKey = :key LIMIT 1")
    suspend fun getByKey(key: String): SharedMemoryEntryEntity?

    @Query("SELECT * FROM shared_memory_entries ORDER BY updatedAtMs DESC")
    suspend fun getAllOnce(): List<SharedMemoryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SharedMemoryEntryEntity)
}

@Dao
interface AgentConversationLogDao {
    @Query("SELECT * FROM agent_conversation_logs ORDER BY createdAtMs DESC LIMIT 250")
    fun observeRecent(): Flow<List<AgentConversationLogEntity>>

    @Query("SELECT * FROM agent_conversation_logs WHERE threadId = :threadId ORDER BY createdAtMs ASC")
    suspend fun getByThread(threadId: String): List<AgentConversationLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: AgentConversationLogEntity)
}

@Dao
interface BuildRepairHistoryDao {
    @Query("SELECT * FROM build_repair_history ORDER BY createdAtMs DESC LIMIT 100")
    fun observeAll(): Flow<List<BuildRepairHistoryEntity>>

    @Query("SELECT COUNT(*) FROM build_repair_history WHERE repoFullName = :repo AND commitSha = :sha AND status IN ('PATCH_PUSHED', 'RETRIED')")
    suspend fun countRetriesForCommit(repo: String, sha: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: BuildRepairHistoryEntity)
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM aura_skills ORDER BY installed DESC, enabled DESC, usageCount DESC, name ASC")
    fun observeAll(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM aura_skills ORDER BY installed DESC, name ASC")
    suspend fun getAllOnce(): List<SkillEntity>

    @Query("SELECT * FROM aura_skills WHERE skillId = :skillId LIMIT 1")
    suspend fun getById(skillId: String): SkillEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(list: List<SkillEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SkillEntity)

    @Query("DELETE FROM aura_skills WHERE skillId = :skillId")
    suspend fun deleteById(skillId: String)
}

@Dao
interface SkillVersionHistoryDao {
    @Query("SELECT * FROM skill_version_history ORDER BY createdAtMs DESC LIMIT 150")
    fun observeAll(): Flow<List<SkillVersionHistoryEntity>>

    @Query("SELECT * FROM skill_version_history WHERE skillId = :skillId ORDER BY createdAtMs DESC LIMIT 20")
    suspend fun getBySkillId(skillId: String): List<SkillVersionHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: SkillVersionHistoryEntity)
}

@Dao
interface SkillWorkflowDao {
    @Query("SELECT * FROM skill_workflows ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<SkillWorkflowEntity>>

    @Query("SELECT * FROM skill_workflows WHERE workflowId = :workflowId LIMIT 1")
    suspend fun getById(workflowId: String): SkillWorkflowEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(workflow: SkillWorkflowEntity)

    @Query("DELETE FROM skill_workflows WHERE workflowId = :workflowId")
    suspend fun deleteById(workflowId: String)
}

@Dao
interface AgentSkillProfileDao {
    @Query("SELECT * FROM agent_skill_profiles ORDER BY qualityScore DESC, successfulTasks DESC")
    fun observeAll(): Flow<List<AgentSkillProfileEntity>>

    @Query("SELECT * FROM agent_skill_profiles WHERE agentId = :agentId LIMIT 1")
    suspend fun getByAgentId(agentId: String): AgentSkillProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: AgentSkillProfileEntity)
}

@Dao
interface SkillBenchmarkLogDao {
    @Query("SELECT * FROM skill_benchmark_logs ORDER BY createdAtMs DESC LIMIT 120")
    fun observeAll(): Flow<List<SkillBenchmarkLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: SkillBenchmarkLogEntity)
}

@Dao
interface KnowledgeGraphDao {
    @Query("SELECT * FROM knowledge_graph_nodes ORDER BY updatedAtMs DESC LIMIT 200")
    fun observeAll(): Flow<List<KnowledgeGraphNodeEntity>>

    @Query("SELECT * FROM knowledge_graph_nodes ORDER BY updatedAtMs DESC")
    suspend fun getAllOnce(): List<KnowledgeGraphNodeEntity>

    @Query("SELECT * FROM knowledge_graph_nodes WHERE nodeId = :nodeId LIMIT 1")
    suspend fun getById(nodeId: String): KnowledgeGraphNodeEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(nodes: List<KnowledgeGraphNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(node: KnowledgeGraphNodeEntity)

    @Query("DELETE FROM knowledge_graph_nodes WHERE nodeId = :nodeId")
    suspend fun deleteById(nodeId: String)
}

@Dao
interface TelemetryMetricDao {
    @Query("SELECT * FROM resource_telemetry_logs ORDER BY recordedAtMs DESC LIMIT 50")
    fun observeRecent(): Flow<List<TelemetryMetricEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(metric: TelemetryMetricEntity)
}

@Dao
interface LocalizationGlossaryDao {
    @Query("SELECT * FROM localization_glossary ORDER BY languageCode ASC, sourceTerm ASC")
    fun observeAll(): Flow<List<LocalizationGlossaryEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(entries: List<LocalizationGlossaryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: LocalizationGlossaryEntity)
}

@Dao
interface A2AAgentMessageDao {
    @Query("SELECT * FROM a2a_agent_messages ORDER BY createdAtMs DESC LIMIT 200")
    fun observeAll(): Flow<List<A2AAgentMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(msg: A2AAgentMessageEntity)
}

@Dao
interface GlobalScheduleDao {
    @Query("SELECT * FROM global_schedules ORDER BY CASE priority WHEN 'HIGH' THEN 0 WHEN 'NORMAL' THEN 1 ELSE 2 END, name ASC")
    fun observeAll(): Flow<List<GlobalScheduleEntity>>

    @Query("SELECT * FROM global_schedules WHERE scheduleId = :id LIMIT 1")
    suspend fun getById(id: String): GlobalScheduleEntity?

    @Query("SELECT * FROM global_schedules WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): GlobalScheduleEntity?

    @Query("SELECT * FROM global_schedules WHERE enabled = 1 ORDER BY CASE priority WHEN 'HIGH' THEN 0 WHEN 'NORMAL' THEN 1 ELSE 2 END")
    suspend fun getEnabledOnce(): List<GlobalScheduleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(list: List<GlobalScheduleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(schedule: GlobalScheduleEntity)
}

@Dao
interface ApkUpdateRecordDao {
    @Query("SELECT * FROM apk_update_records ORDER BY createdAtMs DESC LIMIT 40")
    fun observeAll(): Flow<List<ApkUpdateRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: ApkUpdateRecordEntity)
}

@Dao
interface BusinessOperationDao {
    @Query("SELECT * FROM business_operations ORDER BY createdAtMs DESC LIMIT 100")
    fun observeAll(): Flow<List<BusinessOperationEntity>>

    @Query("SELECT * FROM business_operations WHERE itemId = :itemId LIMIT 1")
    suspend fun getById(itemId: String): BusinessOperationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BusinessOperationEntity)
}

@Dao
interface SyncedDeviceDao {
    @Query("SELECT * FROM synced_devices ORDER BY revoked ASC, lastSyncAtMs DESC")
    fun observeAll(): Flow<List<SyncedDeviceEntity>>

    @Query("SELECT * FROM synced_devices WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getById(deviceId: String): SyncedDeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: SyncedDeviceEntity)
}

@Dao
interface DriveVideoJobDao {
    @Query("SELECT * FROM drive_video_jobs ORDER BY updatedAtMs DESC LIMIT 200")
    fun observeAll(): Flow<List<DriveVideoJobEntity>>

    @Query("SELECT * FROM drive_video_jobs ORDER BY updatedAtMs DESC")
    suspend fun getAllOnce(): List<DriveVideoJobEntity>

    @Query("SELECT * FROM drive_video_jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getById(jobId: String): DriveVideoJobEntity?

    @Query("SELECT * FROM drive_video_jobs WHERE driveFileId = :driveFileId LIMIT 1")
    suspend fun findByDriveFileId(driveFileId: String): DriveVideoJobEntity?

    @Query("SELECT * FROM drive_video_jobs WHERE sourceSha256 = :sha256 AND sourceSha256 != '' LIMIT 1")
    suspend fun findBySha256(sha256: String): DriveVideoJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: DriveVideoJobEntity)
}

@Dao
interface FeatureAcceptanceDao {
    @Query("SELECT * FROM feature_acceptance_states ORDER BY moduleRange ASC")
    fun observeAll(): Flow<List<FeatureAcceptanceEntity>>

    @Query("SELECT * FROM feature_acceptance_states ORDER BY moduleRange ASC")
    suspend fun getAllOnce(): List<FeatureAcceptanceEntity>

    @Query("SELECT * FROM feature_acceptance_states WHERE featureKey = :key LIMIT 1")
    suspend fun getByKey(key: String): FeatureAcceptanceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(items: List<FeatureAcceptanceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: FeatureAcceptanceEntity)
}


