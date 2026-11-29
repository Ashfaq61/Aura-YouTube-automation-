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

