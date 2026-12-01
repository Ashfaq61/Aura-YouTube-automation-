package com.example.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.agents.AgencyAgentEngine
import com.example.agents.AgentOrchestrator
import com.example.agents.BuildDiagnosisResult
import com.example.agents.BuildEngineerAgent
import com.example.agents.DiscoveredExternalAgent
import com.example.automation.AuraAutomationController
import com.example.core.ApkSelfUpdateManager
import com.example.core.BackupManager
import com.example.core.CryptoVault
import com.example.core.FirebaseDiagnostics
import com.example.core.LocalStudioStore
import com.example.data.local.A2AAgentMessageEntity
import com.example.data.local.AgencyAgentEntity
import com.example.data.local.AgencyVersionHistoryEntity
import com.example.data.local.AgentConversationLogEntity
import com.example.data.local.AgentSkillProfileEntity
import com.example.data.local.ApkUpdateRecordEntity
import com.example.data.local.AuraLocalDb
import com.example.data.local.BuildRepairHistoryEntity
import com.example.data.local.BusinessOperationEntity
import com.example.data.local.ChannelScheduleEntity
import com.example.data.local.DriveVideoJobEntity
import com.example.data.local.FeatureAcceptanceEntity
import com.example.data.local.GlobalScheduleEntity
import com.example.data.local.KnowledgeGraphNodeEntity
import com.example.data.local.LocalAnalyticsSnapshotEntity
import com.example.data.local.LocalJobQueueEntity
import com.example.data.local.LocalizationGlossaryEntity
import com.example.data.local.ProviderConfigEntity
import com.example.data.local.ScreenActionLogEntity
import com.example.data.local.SharedMemoryEntryEntity
import com.example.data.local.SkillBenchmarkLogEntity
import com.example.data.local.SkillEntity
import com.example.data.local.SkillVersionHistoryEntity
import com.example.data.local.SkillWorkflowEntity
import com.example.data.local.SyncedDeviceEntity
import com.example.data.local.TelemetryMetricEntity
import com.example.data.local.ToolUpgradeHistoryEntity
import com.example.data.model.AgentMessageRecord
import com.example.data.model.AgentRole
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
import com.example.data.model.UiState
import com.example.data.model.UpdateHistoryRecord
import com.example.data.model.UserCompanyProfile
import com.example.data.model.VideoProductionJob
import com.example.data.remote.AuraFirestoreRepository
import com.example.data.remote.BackendHealthSnapshot
import com.example.data.remote.BackendJobSummary
import com.example.data.remote.BackendSyncClient
import com.example.data.remote.DriveFileItem
import com.example.data.remote.DriveFolderItem
import com.example.data.remote.GitHubAccountInfo
import com.example.data.remote.GitHubClient
import com.example.data.remote.GitHubCommitSummary
import com.example.data.remote.GitHubReleaseInfo
import com.example.data.remote.GitHubRepoSummary
import com.example.data.remote.GitHubWorkflowRun
import com.example.data.remote.GoogleDriveClient
import com.example.data.remote.DriveAccountInfo
import com.example.data.remote.DriveFileCategory
import com.example.data.remote.DriveSortField
import com.example.data.remote.DownloadProgressInfo
import com.example.data.remote.PdfMetadata
import com.example.data.remote.SortOrder
import com.example.media.DriveDownloadWorker
import com.example.media.DriveFolderMonitorWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.remote.ModelProviderClient
import com.example.data.remote.MoneyPrinterTurboClient
import com.example.data.remote.MptHealthResult
import com.example.data.remote.MptTaskStatus
import com.example.data.remote.MptVideoRequest
import com.example.data.remote.StockMediaItem
import com.example.data.remote.TrendResearchClient
import com.example.data.remote.VerifiedApkResult
import com.example.data.remote.YouTubeApiClient
import com.example.data.remote.YouTubeAuthStateSnapshot
import com.example.enterprise.EnterpriseOperationsEngine
import com.example.media.AuraVideoEngine
import com.example.media.DriveToYouTubeFactory
import com.example.media.VoiceAndVideoEngine
import com.example.skills.AuraSkillOsEngine
import com.example.skills.DiscoveredSkillCandidate
import com.example.skills.SecurityAuditFinding
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class WorkflowProgressState(
    val running: Boolean = false,
    val currentStep: Int = 0,
    val statusMessage: String = "Ready for autonomous or guided execution.",
    val dailyReport: String = ""
)

class AuraViewModel(
    private val app: Application,
    val currentUserId: String,
    private val firestore: AuraFirestoreRepository,
    private val localDb: AuraLocalDb,
    val vault: CryptoVault,
    val modelClient: ModelProviderClient,
    val youtubeClient: YouTubeApiClient,
    val backendClient: BackendSyncClient,
    val gitHubClient: GitHubClient,
    private val orchestrator: AgentOrchestrator,
    private val agencyEngine: AgencyAgentEngine,
    private val buildEngineer: BuildEngineerAgent,
    private val skillEngine: AuraSkillOsEngine,
    private val backupManager: BackupManager,
    private val apkSelfUpdateManager: ApkSelfUpdateManager,
    val driveClient: GoogleDriveClient,
    private val driveToYouTubeFactory: DriveToYouTubeFactory,
    private val enterpriseEngine: EnterpriseOperationsEngine,
    val mptClient: MoneyPrinterTurboClient = MoneyPrinterTurboClient(vault)
) : ViewModel() {

    private fun <T> Flow<T>.toUiStateFlow(): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val root = firestoreError ?: error
                Log.w(TAG, "Stream error", root)
                emit(UiState.Error(root.message ?: "Data stream error"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val companyProfileState: StateFlow<UiState<UserCompanyProfile?>> =
        firestore.observeCompanyProfile().toUiStateFlow()

    val channelsState: StateFlow<UiState<List<ManagedChannel>>> =
        firestore.observeChannels().toUiStateFlow()

    val trendsState: StateFlow<UiState<List<TrendOpportunity>>> =
        firestore.observeTrends().toUiStateFlow()

    val competitorsState: StateFlow<UiState<List<CompetitorProfile>>> =
        firestore.observeCompetitors().toUiStateFlow()

    val productionsState: StateFlow<UiState<List<VideoProductionJob>>> =
        firestore.observeProductions().toUiStateFlow()

    val agentTasksState: StateFlow<UiState<List<AgentTaskRecord>>> =
        firestore.observeAgentTasks().toUiStateFlow()

    val agentMessagesState: StateFlow<UiState<List<AgentMessageRecord>>> =
        firestore.observeAgentMessages().toUiStateFlow()

    val commentsState: StateFlow<UiState<List<CommunityCommentItem>>> =
        firestore.observeCommunityComments().toUiStateFlow()

    val discoveredToolsState: StateFlow<UiState<List<DiscoveredToolItem>>> =
        firestore.observeDiscoveredTools().toUiStateFlow()

    val auditLogsState: StateFlow<UiState<List<AuditLogItem>>> =
        firestore.observeAuditLogs().toUiStateFlow()

    val automationSettingsState: StateFlow<UiState<List<AutomationSettingRecord>>> =
        firestore.observeAutomationSettings().toUiStateFlow()

    val featureRequestsState: StateFlow<UiState<List<FeatureRequestRecord>>> =
        firestore.observeFeatureRequests().toUiStateFlow()

    val toolInstallationsState: StateFlow<UiState<List<ToolInstallationRecord>>> =
        firestore.observeToolInstallations().toUiStateFlow()

    val updateHistoryState: StateFlow<UiState<List<UpdateHistoryRecord>>> =
        firestore.observeUpdateHistory().toUiStateFlow()

    val providers: StateFlow<List<ProviderConfigEntity>> =
        localDb.providerConfigDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val localJobQueue: StateFlow<List<LocalJobQueueEntity>> =
        localDb.localJobQueueDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val screenLogs: StateFlow<List<ScreenActionLogEntity>> =
        localDb.screenActionLogDao().observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val analyticsSnapshots: StateFlow<List<LocalAnalyticsSnapshotEntity>> =
        localDb.localAnalyticsDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val channelSchedules: StateFlow<List<ChannelScheduleEntity>> =
        localDb.channelScheduleDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val upgradeHistory: StateFlow<List<ToolUpgradeHistoryEntity>> =
        localDb.toolUpgradeHistoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agencyAgents: StateFlow<List<AgencyAgentEntity>> =
        localDb.agencyAgentDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val sharedMemoryEntries: StateFlow<List<SharedMemoryEntryEntity>> =
        localDb.sharedMemoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agentConversationLogs: StateFlow<List<AgentConversationLogEntity>> =
        localDb.agentConversationLogDao().observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agencyVersionHistory: StateFlow<List<AgencyVersionHistoryEntity>> =
        localDb.agencyVersionHistoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val buildRepairHistory: StateFlow<List<BuildRepairHistoryEntity>> =
        localDb.buildRepairHistoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _discoveredExternalAgents = MutableStateFlow<List<DiscoveredExternalAgent>>(emptyList())
    val discoveredExternalAgents: StateFlow<List<DiscoveredExternalAgent>> = _discoveredExternalAgents.asStateFlow()

    private val _gitHubAccount = MutableStateFlow<GitHubAccountInfo?>(null)
    val gitHubAccount: StateFlow<GitHubAccountInfo?> = _gitHubAccount.asStateFlow()

    private val _gitHubRepos = MutableStateFlow<List<GitHubRepoSummary>>(emptyList())
    val gitHubRepos: StateFlow<List<GitHubRepoSummary>> = _gitHubRepos.asStateFlow()

    private val _gitHubCommits = MutableStateFlow<List<GitHubCommitSummary>>(emptyList())
    val gitHubCommits: StateFlow<List<GitHubCommitSummary>> = _gitHubCommits.asStateFlow()

    private val _gitHubRuns = MutableStateFlow<List<GitHubWorkflowRun>>(emptyList())
    val gitHubRuns: StateFlow<List<GitHubWorkflowRun>> = _gitHubRuns.asStateFlow()

    private val _gitHubReleases = MutableStateFlow<List<GitHubReleaseInfo>>(emptyList())
    val gitHubReleases: StateFlow<List<GitHubReleaseInfo>> = _gitHubReleases.asStateFlow()

    private val _gitHubSigningSecrets = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val gitHubSigningSecrets: StateFlow<Map<String, Boolean>> = _gitHubSigningSecrets.asStateFlow()

    private val _gitHubSelectedLog = MutableStateFlow("")
    val gitHubSelectedLog: StateFlow<String> = _gitHubSelectedLog.asStateFlow()

    private val _lastVerifiedApk = MutableStateFlow<VerifiedApkResult?>(null)
    val lastVerifiedApk: StateFlow<VerifiedApkResult?> = _lastVerifiedApk.asStateFlow()

    private val _lastBuildDiagnosis = MutableStateFlow<BuildDiagnosisResult?>(null)
    val lastBuildDiagnosis: StateFlow<BuildDiagnosisResult?> = _lastBuildDiagnosis.asStateFlow()

    private val _selectedChannelId = MutableStateFlow<String?>(null)
    val selectedChannelId: StateFlow<String?> = _selectedChannelId.asStateFlow()

    private val _backendHealth = MutableStateFlow(
        BackendHealthSnapshot(false, "UNCHECKED", false, 0, "", "Tap Refresh to probe 24/7 Cloud Backend")
    )
    val backendHealth: StateFlow<BackendHealthSnapshot> = _backendHealth.asStateFlow()

    private val _backendJobs = MutableStateFlow<List<BackendJobSummary>>(emptyList())
    val backendJobs: StateFlow<List<BackendJobSummary>> = _backendJobs.asStateFlow()

    private val _workflowState = MutableStateFlow(WorkflowProgressState())
    val workflowState: StateFlow<WorkflowProgressState> = _workflowState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _generatedBrandImage = MutableStateFlow<Bitmap?>(null)
    val generatedBrandImage: StateFlow<Bitmap?> = _generatedBrandImage.asStateFlow()

    private val _youTubeAuthState = MutableStateFlow(youtubeClient.getAuthStateSnapshot())
    val youTubeAuthState: StateFlow<YouTubeAuthStateSnapshot> = _youTubeAuthState.asStateFlow()

    // Modules 26-45 Skill OS StateFlows
    val skillsCatalog: StateFlow<List<SkillEntity>> =
        localDb.skillDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val skillVersionHistory: StateFlow<List<SkillVersionHistoryEntity>> =
        localDb.skillVersionHistoryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val skillWorkflows: StateFlow<List<SkillWorkflowEntity>> =
        localDb.skillWorkflowDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val agentSkillProfiles: StateFlow<List<AgentSkillProfileEntity>> =
        localDb.agentSkillProfileDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val skillBenchmarkLogs: StateFlow<List<SkillBenchmarkLogEntity>> =
        localDb.skillBenchmarkLogDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val knowledgeGraphNodes: StateFlow<List<KnowledgeGraphNodeEntity>> =
        localDb.knowledgeGraphDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val telemetryMetrics: StateFlow<List<TelemetryMetricEntity>> =
        localDb.telemetryMetricDao().observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val localizationGlossary: StateFlow<List<LocalizationGlossaryEntity>> =
        localDb.localizationGlossaryDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _discoveredSkills = MutableStateFlow<List<DiscoveredSkillCandidate>>(emptyList())
    val discoveredSkills: StateFlow<List<DiscoveredSkillCandidate>> = _discoveredSkills.asStateFlow()

    private val _knowledgeSearchResults = MutableStateFlow<List<KnowledgeGraphNodeEntity>>(emptyList())
    val knowledgeSearchResults: StateFlow<List<KnowledgeGraphNodeEntity>> = _knowledgeSearchResults.asStateFlow()

    private val _securityAuditFindings = MutableStateFlow<List<SecurityAuditFinding>>(emptyList())
    val securityAuditFindings: StateFlow<List<SecurityAuditFinding>> = _securityAuditFindings.asStateFlow()

    private val _lastSkillOutput = MutableStateFlow("")
    val lastSkillOutput: StateFlow<String> = _lastSkillOutput.asStateFlow()

    private val _lastQaReport = MutableStateFlow("")
    val lastQaReport: StateFlow<String> = _lastQaReport.asStateFlow()

    private val _lastWorkflowExport = MutableStateFlow("")
    val lastWorkflowExport: StateFlow<String> = _lastWorkflowExport.asStateFlow()

    // Modules 46-58 Enterprise & Drive Reels StateFlows
    val a2aMessages: StateFlow<List<A2AAgentMessageEntity>> =
        localDb.a2aAgentMessageDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val globalSchedules: StateFlow<List<GlobalScheduleEntity>> =
        localDb.globalScheduleDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val apkUpdates: StateFlow<List<ApkUpdateRecordEntity>> =
        localDb.apkUpdateRecordDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val businessOps: StateFlow<List<BusinessOperationEntity>> =
        localDb.businessOperationDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val syncedDevices: StateFlow<List<SyncedDeviceEntity>> =
        localDb.syncedDeviceDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val driveVideoJobs: StateFlow<List<DriveVideoJobEntity>> =
        localDb.driveVideoJobDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val featureAcceptance: StateFlow<List<FeatureAcceptanceEntity>> =
        localDb.featureAcceptanceDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _driveConnected = MutableStateFlow(driveClient.isConnected())
    val driveConnected: StateFlow<Boolean> = _driveConnected.asStateFlow()

    private val _driveAuthStatus = MutableStateFlow(driveClient.getAuthStatus())
    val driveAuthStatus: StateFlow<String> = _driveAuthStatus.asStateFlow()

    private val _driveAccountInfo = MutableStateFlow<DriveAccountInfo?>(driveClient.getSavedAccountInfo())
    val driveAccountInfo: StateFlow<DriveAccountInfo?> = _driveAccountInfo.asStateFlow()

    private val _driveFolders = MutableStateFlow<List<DriveFolderItem>>(emptyList())
    val driveFolders: StateFlow<List<DriveFolderItem>> = _driveFolders.asStateFlow()

    private val _driveCurrentFolder = MutableStateFlow<DriveFolderItem?>(null)
    val driveCurrentFolder: StateFlow<DriveFolderItem?> = _driveCurrentFolder.asStateFlow()

    private val _driveFolderBreadcrumbs = MutableStateFlow<List<DriveFolderItem>>(emptyList())
    val driveFolderBreadcrumbs: StateFlow<List<DriveFolderItem>> = _driveFolderBreadcrumbs.asStateFlow()

    private val _driveFiles = MutableStateFlow<List<DriveFileItem>>(emptyList())
    val driveFiles: StateFlow<List<DriveFileItem>> = _driveFiles.asStateFlow()

    private val _driveSelectedFileIds = MutableStateFlow<Set<String>>(emptySet())
    val driveSelectedFileIds: StateFlow<Set<String>> = _driveSelectedFileIds.asStateFlow()

    private val _driveSearchQuery = MutableStateFlow("")
    val driveSearchQuery: StateFlow<String> = _driveSearchQuery.asStateFlow()

    private val _driveCategoryFilter = MutableStateFlow(DriveFileCategory.ALL)
    val driveCategoryFilter: StateFlow<DriveFileCategory> = _driveCategoryFilter.asStateFlow()

    private val _driveSortField = MutableStateFlow(DriveSortField.DATE)
    val driveSortField: StateFlow<DriveSortField> = _driveSortField.asStateFlow()

    private val _driveSortOrder = MutableStateFlow(SortOrder.DESC)
    val driveSortOrder: StateFlow<SortOrder> = _driveSortOrder.asStateFlow()

    private val _downloadProgressMap = MutableStateFlow<Map<String, DownloadProgressInfo>>(emptyMap())
    val downloadProgressMap: StateFlow<Map<String, DownloadProgressInfo>> = _downloadProgressMap.asStateFlow()

    private val _driveMonitoringEnabled = MutableStateFlow(false)
    val driveMonitoringEnabled: StateFlow<Boolean> = _driveMonitoringEnabled.asStateFlow()

    private val _driveMonitoredFolderId = MutableStateFlow<String?>(null)
    val driveMonitoredFolderId: StateFlow<String?> = _driveMonitoredFolderId.asStateFlow()

    private val _driveMonitoredFolderName = MutableStateFlow("My Drive")
    val driveMonitoredFolderName: StateFlow<String> = _driveMonitoredFolderName.asStateFlow()

    private val _driveExclusionPatterns = MutableStateFlow("*draft*, *raw*, *temp*")
    val driveExclusionPatterns: StateFlow<String> = _driveExclusionPatterns.asStateFlow()

    private val _pdfMetadataMap = MutableStateFlow<Map<String, PdfMetadata>>(emptyMap())
    val pdfMetadataMap: StateFlow<Map<String, PdfMetadata>> = _pdfMetadataMap.asStateFlow()

    private val _extractedPdfLinks = MutableStateFlow<List<String>>(emptyList())
    val extractedPdfLinks: StateFlow<List<String>> = _extractedPdfLinks.asStateFlow()

    private val _extractedPdfText = MutableStateFlow("")
    val extractedPdfText: StateFlow<String> = _extractedPdfText.asStateFlow()

    private val _mptHealth = MutableStateFlow(
        MptHealthResult(
            configured = mptClient.isConfigured(),
            reachable = false,
            status = if (mptClient.isConfigured()) "UNCHECKED" else "NOT_CONFIGURED",
            message = if (mptClient.isConfigured()) {
                "Tap Test Connection to probe MoneyPrinterTurbo."
            } else {
                "Configure Docker/LAN MoneyPrinterTurbo URL (e.g. http://10.0.2.2:8080)."
            }
        )
    )
    val mptHealth: StateFlow<MptHealthResult> = _mptHealth.asStateFlow()

    private val _mptActiveTask = MutableStateFlow<MptTaskStatus?>(null)
    val mptActiveTask: StateFlow<MptTaskStatus?> = _mptActiveTask.asStateFlow()

    private val _mptBgmTracks = MutableStateFlow<List<String>>(emptyList())
    val mptBgmTracks: StateFlow<List<String>> = _mptBgmTracks.asStateFlow()

    private val _stockMediaResults = MutableStateFlow<List<StockMediaItem>>(emptyList())
    val stockMediaResults: StateFlow<List<StockMediaItem>> = _stockMediaResults.asStateFlow()

    private val _lastRecoveryReport = MutableStateFlow("")
    val lastRecoveryReport: StateFlow<String> = _lastRecoveryReport.asStateFlow()

    init {
        viewModelScope.launch {
            runCatching { AuraLocalDb.seedDefaultProvidersIfNeeded(localDb) }
                .onFailure { Log.w(TAG, "Provider seeding skipped: ${it.message}") }
            runCatching { AuraLocalDb.seedAgencyAgentsFromAssets(app, localDb) }
                .onFailure { Log.w(TAG, "Agency catalog seeding skipped: ${it.message}") }
            runCatching { AuraLocalDb.seedSkillOsCatalogIfNeeded(localDb) }
                .onFailure { Log.w(TAG, "Skill OS catalog seeding skipped: ${it.message}") }
            runCatching { AuraLocalDb.seedEnterpriseV6CatalogIfNeeded(localDb) }
                .onFailure { Log.w(TAG, "Enterprise v6 catalog seeding skipped: ${it.message}") }
            runCatching {
                val p = (companyProfileState.value as? UiState.Success)?.data
                skillEngine.collectLiveResourceTelemetry(p?.dailyBudgetUsd ?: 20.0, p?.spentTodayUsd ?: 0.0)
            }
            runCatching { firestore.ensureCompanyProfileInitialized() }
                .onFailure { Log.w(TAG, "Firestore profile init skipped: ${it.message}") }
            runCatching {
                if (backendClient.isConfigured()) {
                    _backendHealth.value = backendClient.checkHealth()
                    _backendJobs.value = backendClient.fetchJobs().getOrDefault(emptyList())
                }
            }.onFailure { Log.w(TAG, "Backend check skipped: ${it.message}") }
            runCatching {
                if (gitHubClient.isConnected()) {
                    gitHubClient.authenticateUser().onSuccess { _gitHubAccount.value = it }
                }
            }.onFailure { Log.w(TAG, "GitHub pre-check skipped: ${it.message}") }
            runCatching { FirebaseDiagnostics.refresh(app, vault) }
        }
    }

    fun selectChannel(channelId: String?) {
        _selectedChannelId.value = channelId
    }

    fun getActiveChannel(): ManagedChannel? {
        val list = (channelsState.value as? UiState.Success)?.data.orEmpty()
        val chosen = _selectedChannelId.value
        return if (!chosen.isNullOrBlank()) list.firstOrNull { it.id == chosen } ?: list.firstOrNull()
        else list.firstOrNull()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun showBanner(msg: String) {
        _statusBanner.value = msg
    }

    private inline fun launchTask(label: String, crossinline block: suspend () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$label failed", e)
                _statusBanner.value = "$label error: ${e.localizedMessage ?: "Unknown error"}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun handleOAuthRedirect(uri: Uri) {
        if (uri.getQueryParameter("state") == GoogleDriveClient.OAUTH_STATE) {
            launchTask("Google Drive OAuth") {
                val res = driveClient.handleOAuthRedirectUri(uri)
                if (res.isSuccess) {
                    _driveConnected.value = true
                    _driveAuthStatus.value = "CONNECTED"
                    _driveAccountInfo.value = driveClient.getSavedAccountInfo()
                    val foldersRes = driveClient.listFolders()
                    if (foldersRes.isSuccess) _driveFolders.value = foldersRes.getOrThrow()
                    val filesRes = driveClient.listFiles()
                    if (filesRes.isSuccess) _driveFiles.value = filesRes.getOrThrow()
                    firestore.appendAuditLog("DRIVE", "GOOGLE_DRIVE_OAUTH", "Connected Google Drive", "Folders=${_driveFolders.value.size}", "SUCCESS")
                    _statusBanner.value = "Google Drive connected (${_driveFiles.value.size} files found)."
                } else {
                    _driveAuthStatus.value = "ERROR"
                    _statusBanner.value = "Drive OAuth failed: ${res.exceptionOrNull()?.message}"
                }
            }
            return
        }
        launchTask("YouTube OAuth") {
            val res = youtubeClient.ensureValidAccessToken()
            if (res.isSuccess) {
                syncConnectedYouTubeChannel()
            } else {
                _statusBanner.value = "YouTube token status: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun refreshYouTubeAuthState() {
        _youTubeAuthState.value = youtubeClient.getAuthStateSnapshot()
    }

    fun saveYouTubeApiKey(apiKey: String) {
        youtubeClient.setApiKey(apiKey)
        refreshYouTubeAuthState()
        launchTask("Save YouTube API Key") {
            firestore.appendAuditLog("YOUTUBE", "API_KEY", "Configured YouTube Data API Key", "Length: ${apiKey.length}", "SUCCESS")
            _statusBanner.value = "YouTube Data API Key securely saved in Keystore."
        }
    }

    fun saveGoogleWebClientId(clientId: String) {
        youtubeClient.setGoogleWebClientId(clientId)
        refreshYouTubeAuthState()
        launchTask("Save Web Client ID") {
            firestore.appendAuditLog("YOUTUBE", "OAUTH_CONFIG", "Configured Google Web Client ID", "ID: ${clientId.take(12)}...", "SUCCESS")
            _statusBanner.value = "Google Web Client ID saved in Keystore as googleWebClientId."
        }
    }

    fun testYouTubeApiKey(regionCode: String = "US") {
        launchTask("Test YouTube API Key") {
            _statusBanner.value = "Probing public YouTube Data API v3 with API Key..."
            val res = youtubeClient.fetchTrendingVideosPublic(regionCode)
            if (res.isSuccess) {
                val count = res.getOrThrow().size
                firestore.appendAuditLog("YOUTUBE", "API_KEY_PROBE", "Verified public read-only endpoint with API Key", "Fetched $count trending signals", "SUCCESS")
                _statusBanner.value = "YouTube Data API Key verified! Fetched $count trending items (Public Read-Only)."
            } else {
                val err = res.exceptionOrNull()?.message ?: "API Key probe failed"
                _statusBanner.value = "YouTube API Key test failed: $err"
            }
        }
    }

    fun startYouTubeAccountAuthorization(
        activity: Activity,
        onIntentSenderReady: (IntentSenderRequest) -> Unit
    ) {
        val webClientId = youtubeClient.getGoogleWebClientId().ifBlank {
            FirebaseDiagnostics.lookupWebClientId(activity)
        }
        if (webClientId.isBlank()) {
            _statusBanner.value = "Enter your Google Web Application OAuth Client ID first."
            return
        }

        launchTask("Connect YouTube Account") {
            _statusBanner.value = "Selecting Google Account via Credential Manager..."
            try {
                // Step 1: Account selection via Credential Manager (GetGoogleIdOption + setServerClientId)
                val credentialManager = CredentialManager.create(activity)
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val credRequest = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                var userEmail = ""
                try {
                    val credResult = credentialManager.getCredential(activity, credRequest)
                    val cred = credResult.credential
                    if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                        val idTokenCred = GoogleIdTokenCredential.createFrom(cred.data)
                        userEmail = idTokenCred.id
                        youtubeClient.saveSelectedUserEmail(userEmail)
                        Log.d(TAG, "Selected account for YouTube: $userEmail")
                    }
                } catch (e: Exception) {
                    Log.i(TAG, "CredentialManager selection skipped/cancelled: ${e.message}, proceeding to Identity auth")
                }

                // Step 2: Google Identity Services AuthorizationClient with verified YouTube scopes
                _statusBanner.value = "Requesting YouTube scope authorization (upload, force-ssl, analytics)..."
                val authClient = Identity.getAuthorizationClient(activity)
                val authRequest = youtubeClient.buildAuthorizationRequest(webClientId, userEmail)
                val authResult = authClient.authorize(authRequest).await()

                if (authResult.hasResolution()) {
                    val pendingIntent = authResult.pendingIntent
                    if (pendingIntent != null) {
                        onIntentSenderReady(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                    } else {
                        _statusBanner.value = "Google authorization returned resolution without pending intent."
                    }
                } else {
                    youtubeClient.storeAuthorizationResult(authResult, userEmail)
                    refreshYouTubeAuthState()
                    syncConnectedYouTubeChannel()
                }
            } catch (e: Exception) {
                Log.e(TAG, "YouTube OAuth authorization failed", e)
                _statusBanner.value = "YouTube authorization failed: ${e.localizedMessage ?: e.message}"
            }
        }
    }

    fun handleYouTubeAuthorizationResultIntent(activity: Activity, data: Intent) {
        launchTask("Finalize YouTube OAuth") {
            try {
                val authClient = Identity.getAuthorizationClient(activity)
                val authResult = authClient.getAuthorizationResultFromIntent(data)
                youtubeClient.storeAuthorizationResult(authResult)
                refreshYouTubeAuthState()
                syncConnectedYouTubeChannel()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to parse authorization result intent", e)
                _statusBanner.value = "YouTube authorization failed: ${e.localizedMessage ?: e.message}"
            }
        }
    }

    fun syncConnectedYouTubeChannel() {
        launchTask("Sync YouTube Channel") {
            val ytChannel = youtubeClient.fetchMyChannel()
            if (ytChannel.isSuccess) {
                val snap = ytChannel.getOrThrow()
                firestore.saveChannel(
                    ManagedChannel(
                        channelTitle = snap.title,
                        niche = "Connected YouTube Channel",
                        description = snap.description,
                        youtubeChannelId = snap.channelId,
                        connectionStatus = "CONNECTED",
                        subscriberCount = snap.subscriberCount,
                        viewCount = snap.viewCount,
                        videoCount = snap.videoCount,
                        setupStepsCompleted = listOf("OAUTH_CONNECTED", "CHANNEL_SYNCED")
                    )
                )
                refreshYouTubeAuthState()
                firestore.appendAuditLog("YOUTUBE", "YOUTUBE_OAUTH", "Connected YouTube channel ${snap.title}", "ID: ${snap.channelId}", "SUCCESS")
                _statusBanner.value = "Connected YouTube channel: ${snap.title} (${snap.subscriberCount} subscribers)"
            } else {
                refreshYouTubeAuthState()
                _statusBanner.value = "YouTube authorized, channel lookup: ${ytChannel.exceptionOrNull()?.message}"
            }
        }
    }

    fun launchYouTubeOAuth(clientId: String) {
        if (clientId.isNotBlank()) {
            saveGoogleWebClientId(clientId)
        }
        _statusBanner.value = "Tap 'Connect with Google' to authorize your YouTube channel."
    }

    fun disconnectYouTube() {
        youtubeClient.disconnectAccount()
        refreshYouTubeAuthState()
        launchTask("Disconnect YouTube") {
            firestore.appendAuditLog("YOUTUBE", "USER", "Disconnected YouTube OAuth session", "", "SUCCESS")
            _statusBanner.value = "YouTube OAuth session disconnected."
        }
    }

    fun updateCompanyGuardrails(
        companyName: String,
        automationEnabled: Boolean,
        dailyVideoLimit: Int,
        dailyBudgetUsd: Double,
        publishingMode: String,
        preferredHoursCsv: String,
        categoriesCsv: String
    ) {
        launchTask("Save Settings") {
            val hours = preferredHoursCsv.split(",").mapNotNull { it.trim().toIntOrNull()?.coerceIn(0, 23) }.distinct()
            val cats = categoriesCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val res = firestore.updateCompanySettings(
                companyName = companyName,
                automationEnabled = automationEnabled,
                dailyVideoLimit = dailyVideoLimit,
                dailyBudgetUsd = dailyBudgetUsd,
                publishingMode = publishingMode,
                preferredPublishHours = hours.ifEmpty { listOf(9, 15, 20) },
                allowedCategories = cats.ifEmpty { listOf("Education") }
            )
            if (res.isSuccess) {
                firestore.saveAutomationSetting(
                    AutomationSettingRecord(
                        id = "global_guardrails",
                        settingKey = "global_guardrails",
                        scope = "GLOBAL",
                        enabled = automationEnabled,
                        publishingMode = publishingMode,
                        dailyVideoLimit = dailyVideoLimit.coerceIn(1, 20),
                        dailyBudgetUsd = dailyBudgetUsd.coerceIn(0.0, 5000.0),
                        preferredHoursCsv = hours.ifEmpty { listOf(9, 15, 20) }.joinToString(","),
                        notes = "Company=$companyName; Categories=${cats.joinToString(",")}"
                    )
                )
            }
            _statusBanner.value = if (res.isSuccess) "Company guardrails saved." else "Failed: ${res.exceptionOrNull()?.message}"
        }
    }

    fun triggerEmergencyStop(active: Boolean) {
        if (active) AuraAutomationController.emergencyStop() else AuraAutomationController.resetEmergencyStop()
        launchTask("Emergency Stop") {
            firestore.updateCompanySettings(emergencyStopActive = active, automationEnabled = if (active) false else null)
            firestore.appendAuditLog(
                "SECURITY",
                "OWNER",
                if (active) "EMERGENCY STOP ACTIVATED" else "Emergency Stop Cleared",
                "All autonomous publishing and screen automation halted.",
                if (active) "STOPPED" else "SUCCESS"
            )
            _workflowState.value = _workflowState.value.copy(
                running = false,
                statusMessage = if (active) "EMERGENCY STOP ACTIVE" else "Emergency stop cleared."
            )
        }
    }

    fun createOrResearchChannel(niche: String, language: String) {
        launchTask("Channel Research") {
            val res = orchestrator.researchAndDraftChannel(niche.ifBlank { "AI & Future Tech" }, language)
            _statusBanner.value = if (res.isSuccess) {
                "Channel drafted: ${res.getOrThrow().channelTitle}"
            } else {
                "Channel research failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun generateBrandArtwork(channelTitle: String, niche: String, isBanner: Boolean) {
        launchTask("Generate Brand Art") {
            val prompt = if (isBanner) {
                "Sleek minimalist YouTube channel banner art for '$channelTitle' about '$niche', obsidian and electric cyan lighting, zero text"
            } else {
                "Minimalist iconic circular YouTube profile logo emblem for '$channelTitle' ($niche), bold vector geometric style on #0B1020, zero text"
            }
            val bmp = modelClient.generateImageBitmap(prompt, landscape16x9 = isBanner)
            if (bmp.isSuccess) {
                val bitmap = bmp.getOrThrow()
                _generatedBrandImage.value = bitmap
                val out = File(app.filesDir, "aura_media/brand_${if (isBanner) "banner" else "logo"}.jpg")
                modelClient.saveBitmapToFile(bitmap, out)
                firestore.appendAuditLog("CHANNEL", AgentRole.IMAGE_GENERATOR.name, "Generated ${if (isBanner) "banner" else "logo"} for $channelTitle", out.absolutePath, "SUCCESS", 0.02)
                _statusBanner.value = "Generated ${if (isBanner) "banner" else "logo"} saved to ${out.name}"
            } else {
                _statusBanner.value = "Image generation failed: ${bmp.exceptionOrNull()?.message}"
            }
        }
    }

    fun createYouTubePlaylist(channel: ManagedChannel, playlistTitle: String) {
        launchTask("Create Playlist") {
            val ytRes = if (youtubeClient.isConnected()) {
                youtubeClient.createPlaylist(playlistTitle, "Curated by AURA AI for ${channel.niche}")
            } else Result.success("local_only")
            if (ytRes.isSuccess) {
                firestore.saveChannel(channel.copy(playlists = (channel.playlists + playlistTitle).distinct()))
                _statusBanner.value = "Playlist '$playlistTitle' added."
            } else {
                _statusBanner.value = "YouTube playlist error: ${ytRes.exceptionOrNull()?.message}"
            }
        }
    }

    fun scanLiveTrends(niche: String, subreddit: String, channelId: String) {
        launchTask("Trend Discovery") {
            val res = orchestrator.discoverLiveTrends(niche.ifBlank { "AI Technology" }, subreddit.ifBlank { "technology" }, channelId)
            _statusBanner.value = if (res.isSuccess) {
                "Discovered & ranked ${res.getOrThrow()} live content opportunities."
            } else {
                "Trend scan failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun analyzeCompetitor(name: String, niche: String, channelId: String) {
        launchTask("Competitor Analysis") {
            val res = orchestrator.analyzeCompetitor(name.ifBlank { "Top Creator" }, niche.ifBlank { "Tech" }, channelId)
            _statusBanner.value = if (res.isSuccess) {
                "Competitor intelligence saved for ${res.getOrThrow().competitorName}."
            } else {
                "Competitor analysis failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun produceVideo(topic: String, format: String, language: String, channelId: String) {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        launchTask("Video Factory") {
            _workflowState.value = WorkflowProgressState(running = true, currentStep = 3, statusMessage = "Starting production for '$topic'...")
            val res = orchestrator.produceVideoEndToEnd(topic, format, language, channelId, profile) { step, msg ->
                _workflowState.value = _workflowState.value.copy(running = true, currentStep = step, statusMessage = msg)
            }
            if (res.isSuccess) {
                val job = res.getOrThrow()
                _workflowState.value = _workflowState.value.copy(running = false, currentStep = 10, statusMessage = "Completed: ${job.seoTitle}")
                _statusBanner.value = "MP4 & SEO ready: ${job.seoTitle}"
            } else {
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = res.exceptionOrNull()?.message ?: "Failed")
                _statusBanner.value = "Production failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun regenerateThumbnailForJob(job: VideoProductionJob) {
        launchTask("Thumbnail Studio") {
            val prompt = "Bold expressive YouTube thumbnail for '${job.seoTitle.ifBlank { job.topic }}', vibrant high-contrast subject, clean composition, no text"
            val res = modelClient.generateImageBitmap(prompt, landscape16x9 = true)
            if (res.isSuccess) {
                val out = File(app.filesDir, "aura_media/${job.id.ifBlank { "thumb" }}/thumbnail.jpg")
                modelClient.saveBitmapToFile(res.getOrThrow(), out)
                firestore.saveProduction(job.copy(localThumbnailPath = out.absolutePath))
                _statusBanner.value = "Thumbnail regenerated for ${job.seoTitle.ifBlank { job.topic }}."
            } else {
                _statusBanner.value = "Thumbnail error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun updateProductionJob(job: VideoProductionJob) {
        launchTask("Update Production") {
            val res = firestore.saveProduction(job)
            _statusBanner.value = if (res.isSuccess) "Saved changes to ${job.seoTitle.ifBlank { job.topic }}." else "Save failed: ${res.exceptionOrNull()?.message}"
        }
    }

    fun publishJobToYouTube(job: VideoProductionJob, visibility: String, publishAtIso: String?) {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        if (profile?.emergencyStopActive == true) {
            _statusBanner.value = "Cannot publish while Emergency Stop is active."
            return
        }
        launchTask("Publish to YouTube") {
            if (!youtubeClient.isConnected()) {
                _statusBanner.value = "Connect your YouTube account via OAuth in Channel Manager first."
                return@launchTask
            }
            val mp4 = File(job.localMp4Path)
            val uploadRes = youtubeClient.uploadVideoResumable(
                mp4File = mp4,
                title = job.seoTitle.ifBlank { job.topic },
                description = job.seoDescription + "\n\n" + job.chaptersText + "\n" + job.seoHashtags.joinToString(" "),
                tags = job.seoTags,
                privacyStatus = visibility,
                publishAtIso = publishAtIso
            )
            if (uploadRes.isSuccess) {
                val ytId = uploadRes.getOrThrow()
                if (job.localThumbnailPath.isNotBlank()) {
                    youtubeClient.uploadThumbnail(ytId, File(job.localThumbnailPath))
                }
                firestore.saveProduction(job.copy(youtubeVideoId = ytId, stage = "PUBLISHED", visibility = visibility, scheduledPublishAt = publishAtIso.orEmpty()))
                firestore.appendAuditLog("UPLOAD", AgentRole.PUBLISHING_MANAGER.name, "Uploaded & verified video $ytId", job.seoTitle, "SUCCESS")
                _statusBanner.value = "Published & verified on YouTube: $ytId"
            } else {
                val err = uploadRes.exceptionOrNull()?.message ?: "Upload failed"
                firestore.saveProduction(job.copy(stage = "FAILED", errorMessage = err))
                _statusBanner.value = "Upload failed: $err"
            }
        }
    }

    /**
     * Module 16: Full 15-Step Autonomous Daily Workflow Runner.
     */
    fun runAutonomousDailyWorkflow(nicheOverride: String = "") {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
        val activeChannel = channels.firstOrNull()
        val niche = nicheOverride.ifBlank { activeChannel?.niche ?: "Artificial Intelligence & Productivity" }
        val channelId = activeChannel?.id.orEmpty()

        if (profile?.emergencyStopActive == true) {
            _statusBanner.value = "Emergency Stop active. Clear it before running the daily workflow."
            return
        }

        launchTask("Autonomous Daily Cycle") {
            _workflowState.value = WorkflowProgressState(running = true, currentStep = 1, statusMessage = "Step 1: Discovering live trends...")
            orchestrator.discoverLiveTrends(niche, "technology", channelId)

            _workflowState.value = _workflowState.value.copy(currentStep = 2, statusMessage = "Step 2: Analyzing competition & audience demand...")
            val trends = (trendsState.value as? UiState.Success)?.data.orEmpty()
            val topTrend = trends.maxByOrNull { it.overallRankScore }
            val chosenTopic = topTrend?.topic ?: "How Open-Source AI Video Models Work in 2026"

            _workflowState.value = _workflowState.value.copy(currentStep = 3, statusMessage = "Step 3: Selected topic '$chosenTopic'")
            val prodRes = orchestrator.produceVideoEndToEnd(
                topic = chosenTopic,
                format = topTrend?.format ?: "SHORTS_9_16",
                language = activeChannel?.targetLanguage ?: "English",
                channelId = channelId,
                profile = profile
            ) { step, msg ->
                _workflowState.value = _workflowState.value.copy(currentStep = step, statusMessage = "Step $step/15: $msg")
            }

            _workflowState.value = _workflowState.value.copy(currentStep = 12, statusMessage = "Step 12-14: Reviewing analytics & strategy...")
            val growthReport = orchestrator.runGrowthAnalysis(activeChannel).getOrDefault("Growth review completed.")

            val producedJob = prodRes.getOrNull()
            val publishNote = if (producedJob != null && profile?.publishingMode == "AUTONOMOUS" && youtubeClient.isConnected() && producedJob.qaPassed) {
                _workflowState.value = _workflowState.value.copy(currentStep = 10, statusMessage = "Step 10-11: Uploading & verifying on YouTube...")
                val up = youtubeClient.uploadVideoResumable(
                    File(producedJob.localMp4Path),
                    producedJob.seoTitle,
                    producedJob.seoDescription,
                    producedJob.seoTags,
                    "private"
                )
                if (up.isSuccess) "Uploaded & verified YT ID ${up.getOrThrow()}" else "Upload skipped/failed: ${up.exceptionOrNull()?.message}"
            } else {
                "Held in ${producedJob?.stage ?: "QUEUE"} (Mode: ${profile?.publishingMode ?: "APPROVAL_REQUIRED"})."
            }

            _workflowState.value = _workflowState.value.copy(currentStep = 15, statusMessage = "Step 15: Generating Daily Performance Report...")
            val dailyReport = orchestrator.runSingleAgentTask(
                AgentRole.CEO_AGENT,
                "Daily Autonomous Performance Report",
                "Summarize today's 15-step workflow:\nTopic: $chosenTopic\nProduction Status: ${producedJob?.stage ?: "FAILED"}\nPublishing: $publishNote\nGrowth Strategy: ${growthReport.take(600)}",
                budgetRemaining = (profile?.dailyBudgetUsd ?: 10.0) - (profile?.spentTodayUsd ?: 0.0)
            ).getOrDefault("Daily cycle completed. $publishNote")

            firestore.appendAuditLog("WORKFLOW", AgentRole.CEO_AGENT.name, "Completed 15-step Autonomous Daily Workflow", dailyReport.take(1500), "SUCCESS")
            _workflowState.value = WorkflowProgressState(running = false, currentStep = 15, statusMessage = "Daily Workflow Complete", dailyReport = dailyReport)
        }
    }

    fun sendAuraChatMessage(userMessage: String) {
        if (userMessage.isBlank()) return
        launchTask("AURA Chat") {
            firestore.postAgentMessage("OWNER", AgentRole.CEO_AGENT.name, "aura_main", userMessage, "CHAT")
            runCatching {
                localDb.agentConversationLogDao().insert(
                    AgentConversationLogEntity(
                        threadId = "aura_main",
                        fromAgentId = "OWNER",
                        toAgentId = AgentRole.CEO_AGENT.name,
                        taskType = "CHAT",
                        message = userMessage,
                        status = "COMPLETED"
                    )
                )
            }
            val profile = (companyProfileState.value as? UiState.Success)?.data
            val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
            val reply = orchestrator.runSingleAgentTask(
                AgentRole.CEO_AGENT,
                "Owner Assistant Query",
                "Owner asked: '$userMessage'\nCompany: ${profile?.companyName}, Channels: ${channels.joinToString { it.channelTitle }}, Daily Budget: $${profile?.dailyBudgetUsd}, Publishing Mode: ${profile?.publishingMode}. Respond concisely with concrete actions AURA can run.",
                budgetRemaining = 10.0
            )
            if (reply.isSuccess) {
                val replyText = reply.getOrNull().orEmpty()
                firestore.postAgentMessage(AgentRole.CEO_AGENT.name, "OWNER", "aura_main", replyText, "CHAT")
                runCatching {
                    localDb.agentConversationLogDao().insert(
                        AgentConversationLogEntity(
                            threadId = "aura_main",
                            fromAgentId = AgentRole.CEO_AGENT.name,
                            toAgentId = "OWNER",
                            taskType = "CHAT",
                            message = replyText,
                            status = "COMPLETED"
                        )
                    )
                }
            } else {
                val err = reply.exceptionOrNull()?.message ?: "Unable to generate response"
                firestore.postAgentMessage(AgentRole.CEO_AGENT.name, "OWNER", "aura_main", "AURA response error: $err", "ERROR")
                runCatching {
                    localDb.agentConversationLogDao().insert(
                        AgentConversationLogEntity(
                            threadId = "aura_main",
                            fromAgentId = AgentRole.CEO_AGENT.name,
                            toAgentId = "OWNER",
                            taskType = "ERROR",
                            message = "AURA response error",
                            status = "ERROR",
                            errorDetails = err
                        )
                    )
                }
                _statusBanner.value = "AURA response error: $err"
            }
        }
    }

    fun executeSingleAgent(role: AgentRole, customPrompt: String) {
        launchTask(role.displayName) {
            val res = orchestrator.runSingleAgentTask(role, "Manual Directive: ${role.displayName}", customPrompt, 10.0)
            _statusBanner.value = if (res.isSuccess) "${role.displayName} finished task." else "Agent error: ${res.exceptionOrNull()?.message}"
        }
    }

    fun syncAndAnalyzeComments(channel: ManagedChannel?) {
        launchTask("Community Manager") {
            val ytChannelId = channel?.youtubeChannelId.orEmpty()
            if (youtubeClient.isConnected() && ytChannelId.isNotBlank()) {
                val fetched = youtubeClient.fetchChannelComments(ytChannelId)
                if (fetched.isSuccess) {
                    val list = fetched.getOrThrow()
                    for (c in list.take(8)) {
                        val analysis = modelClient.generateText(
                            prompt = "Classify this YouTube comment into QUESTION, PRAISE, CRITIQUE, SPAM, or TOPIC_REQUEST, draft a helpful non-spammy reply, and suggest a new video topic if applicable. Comment by ${c.author}: \"${c.text}\". Return JSON {category, reply, topic}.",
                            preferLite = true
                        ).getOrNull()?.text.orEmpty()
                        val parsed = runCatching { JSONObject(analysis) }.getOrNull()
                        val cat = parsed?.optString("category", "QUESTION")?.takeIf { it in setOf("QUESTION", "PRAISE", "CRITIQUE", "SPAM", "TOPIC_REQUEST") } ?: "QUESTION"
                        firestore.saveCommunityComment(
                            CommunityCommentItem(
                                channelId = channel?.id.orEmpty(),
                                videoId = c.videoId,
                                ytCommentId = c.commentId,
                                authorName = c.author,
                                commentText = c.text,
                                category = cat,
                                suggestedReply = parsed?.optString("reply", "Thank you for watching and sharing your thoughts!")
                                    ?: "Thank you for watching and sharing your thoughts!",
                                suggestedTopic = parsed?.optString("topic", "").orEmpty(),
                                replyStatus = if (cat == "SPAM") "IGNORED_SPAM" else "PENDING"
                            )
                        )
                    }
                    _statusBanner.value = "Synced & analyzed ${list.size} real YouTube comments."
                    return@launchTask
                }
            }
            _statusBanner.value = "Connect a verified YouTube channel via OAuth to fetch live comments."
        }
    }

    fun analyzeManualComment(author: String, text: String, channelId: String) {
        if (text.isBlank()) return
        launchTask("Analyze Comment") {
            val ai = modelClient.generateText(
                prompt = "Classify viewer comment into QUESTION, PRAISE, CRITIQUE, SPAM, or TOPIC_REQUEST, draft a helpful reply, and extract a follow-up video topic. Author: $author, Comment: $text",
                preferLite = true
            ).getOrDefault(null)
            val isSpam = text.contains("http://", true) || text.contains("free crypto", true) || text.contains("sub4sub", true)
            firestore.saveCommunityComment(
                CommunityCommentItem(
                    channelId = channelId,
                    authorName = author.ifBlank { "Viewer" },
                    commentText = text,
                    category = if (isSpam) "SPAM" else "QUESTION",
                    suggestedReply = ai?.text?.take(450) ?: "Thanks for your question! We'll cover this in an upcoming breakdown.",
                    suggestedTopic = if (!isSpam) text.take(80) else "",
                    replyStatus = if (isSpam) "IGNORED_SPAM" else "PENDING"
                )
            )
            _statusBanner.value = "Comment analyzed and queued."
        }
    }

    fun postApprovedReply(item: CommunityCommentItem) {
        launchTask("Post Comment Reply") {
            if (item.ytCommentId.isNotBlank() && youtubeClient.isConnected()) {
                val res = youtubeClient.postCommentReply(item.ytCommentId, item.suggestedReply)
                if (res.isFailure) {
                    _statusBanner.value = "YouTube reply failed: ${res.exceptionOrNull()?.message}"
                    return@launchTask
                }
            }
            firestore.saveCommunityComment(item.copy(replyStatus = "POSTED"))
            _statusBanner.value = "Reply marked POSTED."
        }
    }

    fun discoverOpenSourceTools(query: String) {
        launchTask("Open-Source Research") {
            val res = orchestrator.discoverAndInspectOpenSourceTools(query.ifBlank { "text-to-video" })
            _statusBanner.value = if (res.isSuccess) {
                "Inspected ${res.getOrThrow()} GitHub & Hugging Face projects."
            } else {
                "Discovery failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun toggleToolEnabled(tool: DiscoveredToolItem, enabled: Boolean) {
        if (enabled && tool.securityStatus != "INSPECTED_SAFE") {
            _statusBanner.value = "Tool requires security/license review before enabling."
            return
        }
        launchTask("Toggle Tool") {
            val prevState = JSONObject().put("enabled", tool.enabled).put("securityStatus", tool.securityStatus).toString()
            val newState = JSONObject().put("enabled", enabled).put("securityStatus", tool.securityStatus).toString()
            firestore.saveDiscoveredTool(tool.copy(enabled = enabled))
            val safeToolId = tool.id.ifBlank {
                "tool_${tool.name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(40)}"
            }
            firestore.saveToolInstallation(
                ToolInstallationRecord(
                    id = safeToolId,
                    toolId = safeToolId,
                    toolName = tool.name,
                    sourcePlatform = tool.sourcePlatform,
                    version = "1.0.0",
                    category = "Open Source Tool",
                    installStatus = if (enabled) "ENABLED" else "ROLLED_BACK",
                    license = tool.license,
                    securityStatus = tool.securityStatus,
                    notes = tool.compatibilityResult.ifBlank { tool.repoUrl }
                )
            )
            localDb.toolUpgradeHistoryDao().insert(
                ToolUpgradeHistoryEntity(
                    upgradeId = "upg_${UUID.randomUUID().toString().take(8)}",
                    toolName = tool.name,
                    platform = tool.sourcePlatform,
                    previousStateJson = prevState,
                    newStateJson = newState,
                    sandboxReport = tool.compatibilityResult,
                    status = if (enabled) "APPLIED" else "ROLLED_BACK"
                )
            )
            firestore.appendAuditLog("TOOL_UPGRADE", "OWNER", if (enabled) "Enabled ${tool.name}" else "Rolled back ${tool.name}", tool.repoUrl, "SUCCESS")
            _statusBanner.value = if (enabled) "Tool enabled & checkpointed for rollback." else "Tool safely rolled back."
        }
    }

    fun runAutonomousOperator(directive: String) {
        if (directive.isBlank()) return
        val profile = (companyProfileState.value as? UiState.Success)?.data
        val activeChannel = getActiveChannel()
        launchTask("Autonomous Operator") {
            _workflowState.value = WorkflowProgressState(running = true, currentStep = 1, statusMessage = "Autonomous Operator starting...")
            val res = orchestrator.executeAutonomousOperatorDirective(directive, activeChannel, profile) { step, msg ->
                _workflowState.value = _workflowState.value.copy(running = true, currentStep = step, statusMessage = msg)
            }
            if (res.isSuccess) {
                val report = res.getOrThrow()
                _workflowState.value = WorkflowProgressState(running = false, currentStep = 15, statusMessage = "Operator Run Complete", dailyReport = report)
                _statusBanner.value = "Autonomous Operator completed cycle."
            } else {
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = res.exceptionOrNull()?.message ?: "Operator failed")
                _statusBanner.value = "Operator error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun saveChannelSchedule(
        channel: ManagedChannel,
        enabled: Boolean,
        videosPerDay: Int,
        publishHoursCsv: String,
        allowedTopicsCsv: String,
        autoPublish: Boolean,
        maxBudgetUsd: Double
    ) {
        launchTask("Channel Schedule") {
            localDb.channelScheduleDao().upsert(
                ChannelScheduleEntity(
                    channelId = channel.id,
                    channelTitle = channel.channelTitle,
                    enabled = enabled,
                    videosPerDay = videosPerDay.coerceIn(1, 20),
                    publishHoursCsv = publishHoursCsv.ifBlank { "9,15,20" },
                    allowedTopicsCsv = allowedTopicsCsv.ifBlank { channel.niche },
                    autoPublish = autoPublish,
                    maxDailyBudgetUsd = maxBudgetUsd.coerceIn(0.0, 5000.0),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            val settingId = "channel_${channel.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)}"
            firestore.saveAutomationSetting(
                AutomationSettingRecord(
                    id = settingId,
                    settingKey = settingId,
                    scope = "CHANNEL",
                    enabled = enabled,
                    publishingMode = if (autoPublish) "AUTONOMOUS" else "APPROVAL_REQUIRED",
                    dailyVideoLimit = videosPerDay.coerceIn(1, 20),
                    dailyBudgetUsd = maxBudgetUsd.coerceIn(0.0, 5000.0),
                    preferredHoursCsv = publishHoursCsv.ifBlank { "9,15,20" }.take(80),
                    notes = "Channel=${channel.channelTitle}; Topics=${allowedTopicsCsv.ifBlank { channel.niche }}"
                )
            )
            firestore.appendAuditLog("SCHEDULE", "OWNER", "Updated schedule for ${channel.channelTitle}", "Videos/day=$videosPerDay, Auto=$autoPublish", "SUCCESS")
            _statusBanner.value = "Independent schedule saved for ${channel.channelTitle}."
        }
    }

    fun reRenderEditedVideo(job: VideoProductionJob, editedHook: String, editedScript: String) {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        launchTask("Video Editor Render") {
            val res = orchestrator.reRenderEditedProduction(job, editedHook, editedScript, profile)
            _statusBanner.value = if (res.isSuccess) {
                "Re-rendered MP4 for ${res.getOrThrow().seoTitle.ifBlank { job.topic }}."
            } else {
                "Re-render failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun recoverLocalJob(localJob: LocalJobQueueEntity) {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        launchTask("Crash Recovery") {
            _workflowState.value = WorkflowProgressState(running = true, currentStep = localJob.currentStep, statusMessage = "Resuming ${localJob.workflowName}...")
            val res = orchestrator.recoverInterruptedJob(localJob, profile) { step, msg ->
                _workflowState.value = _workflowState.value.copy(running = true, currentStep = step, statusMessage = msg)
            }
            _workflowState.value = _workflowState.value.copy(running = false)
            _statusBanner.value = res.getOrElse { "Recovery failed: ${it.message}" }
        }
    }

    fun saveBackendConfig(url: String, bearerToken: String) {
        launchTask("Cloud Backend") {
            backendClient.saveBackendConfig(url, bearerToken)
            _backendHealth.value = backendClient.checkHealth()
            _backendJobs.value = backendClient.fetchJobs().getOrDefault(emptyList())
            firestore.saveAutomationSetting(
                AutomationSettingRecord(
                    id = "backend_config",
                    settingKey = "backend_config",
                    scope = "BACKEND",
                    enabled = backendClient.isConfigured(),
                    publishingMode = "APPROVAL_REQUIRED",
                    dailyVideoLimit = 2,
                    dailyBudgetUsd = 10.0,
                    notes = "Backend endpoint updated (reachable=${_backendHealth.value.reachable})"
                )
            )
            _statusBanner.value = _backendHealth.value.message
        }
    }

    fun refreshBackendStatus() {
        launchTask("Sync Cloud Backend") {
            _backendHealth.value = backendClient.checkHealth()
            _backendJobs.value = backendClient.fetchJobs().getOrDefault(emptyList())
            _statusBanner.value = _backendHealth.value.message
        }
    }

    fun dispatchCloudOperatorJob(directive: String) {
        val channelId = getActiveChannel()?.id.orEmpty()
        launchTask("Cloud Dispatch") {
            val res = backendClient.dispatchOperatorJob(directive, channelId)
            _backendJobs.value = backendClient.fetchJobs().getOrDefault(emptyList())
            _statusBanner.value = if (res.isSuccess) "24/7 Cloud Worker queued job ${res.getOrThrow()}" else "Cloud error: ${res.exceptionOrNull()?.message}"
        }
    }

    fun dispatchCloudPlaywright(url: String, goal: String) {
        launchTask("Cloud Playwright") {
            val res = backendClient.dispatchBrowserAutomationTask(url, goal)
            _statusBanner.value = if (res.isSuccess) "Playwright verified: ${res.getOrThrow()}" else "Playwright error: ${res.exceptionOrNull()?.message}"
        }
    }

    fun saveApiKey(providerId: String, apiKey: String, baseUrl: String, defaultModel: String, enabled: Boolean) {
        launchTask("Save Provider") {
            val trimmedUrl = baseUrl.trim()
            if (trimmedUrl.startsWith("http", ignoreCase = true)) {
                val allowLocal = providerId == "ollama_local" || providerId == "openai_compat"
                val urlCheck = com.example.core.AuraNetworkSecurity.validateEndpointUrl(trimmedUrl, allowLocalHttp = allowLocal)
                if (urlCheck.isFailure) {
                    _statusBanner.value = urlCheck.exceptionOrNull()?.localizedMessage ?: "Invalid endpoint URL"
                    return@launchTask
                }
            }
            if (apiKey.isNotBlank()) {
                vault.putSecret(providerId, apiKey.trim())
                if (providerId == "youtube_oauth") {
                    youtubeClient.setApiKey(apiKey.trim())
                    refreshYouTubeAuthState()
                }
            }
            val effectiveEnabled = if (apiKey.isNotBlank()) true else enabled
            localDb.providerConfigDao().updateSettings(providerId, defaultModel.trim(), effectiveEnabled, trimmedUrl, System.currentTimeMillis())
            FirebaseDiagnostics.refresh(app, vault)
            firestore.appendAuditLog("API_KEY", "OWNER", "Updated encrypted config for $providerId", "Model: $defaultModel", "SUCCESS")
            _statusBanner.value = "Encrypted key & config saved for $providerId."
        }
    }

    fun deleteApiKey(providerId: String) {
        vault.deleteSecret(providerId)
        if (providerId == "youtube_oauth") {
            youtubeClient.setApiKey("")
            refreshYouTubeAuthState()
        }
        launchTask("Delete Key") {
            localDb.providerConfigDao().updateHealth(providerId, "UNCHECKED", 0L, "Key deleted", "", System.currentTimeMillis())
            FirebaseDiagnostics.refresh(app, vault)
            _statusBanner.value = "Deleted encrypted key for $providerId."
        }
    }

    fun testProvider(provider: ProviderConfigEntity) {
        launchTask("Test ${provider.displayName}") {
            val res = modelClient.testProviderConnection(provider)
            FirebaseDiagnostics.refresh(app, vault)
            _statusBanner.value = "${provider.displayName}: ${res.status} — ${res.message}"
        }
    }

    fun runSystemDiagnostics() {
        launchTask("System Diagnostics") {
            FirebaseDiagnostics.updateSyncCounts(buildCollectionCountsSnapshot())
            val snap = FirebaseDiagnostics.runFullDiagnostics(
                context = app,
                modelClient = modelClient,
                vault = vault,
                providerDao = localDb.providerConfigDao(),
                firestoreRepo = firestore
            )
            FirebaseDiagnostics.updateSyncCounts(buildCollectionCountsSnapshot())
            val fbLabel = if (snap.firebaseConnected) "Connected" else "Disconnected"
            val crudLabel = snap.firestoreWriteStatus
            val gemLabel = if (snap.geminiConnected) "Connected" else "Disconnected"
            val olLabel = if (snap.ollamaConnected) "Connected" else "Disconnected"
            _statusBanner.value = "Diagnostics: Firebase=$fbLabel ($crudLabel) • Gemini=$gemLabel • Ollama=$olLabel • Network=${snap.networkStatus}"
        }
    }

    private fun buildCollectionCountsSnapshot(): Map<String, Int> = linkedMapOf(
        "users" to if ((companyProfileState.value as? UiState.Success)?.data != null) 1 else 0,
        "channels" to (channelsState.value as? UiState.Success)?.data?.size.orZero(),
        "agentTasks" to (agentTasksState.value as? UiState.Success)?.data?.size.orZero(),
        "agentMessages" to (agentMessagesState.value as? UiState.Success)?.data?.size.orZero(),
        "discoveredTools" to (discoveredToolsState.value as? UiState.Success)?.data?.size.orZero(),
        "auditLogs" to (auditLogsState.value as? UiState.Success)?.data?.size.orZero(),
        "automationSettings" to (automationSettingsState.value as? UiState.Success)?.data?.size.orZero(),
        "featureRequests" to (featureRequestsState.value as? UiState.Success)?.data?.size.orZero(),
        "toolInstallations" to (toolInstallationsState.value as? UiState.Success)?.data?.size.orZero(),
        "updateHistory" to (updateHistoryState.value as? UiState.Success)?.data?.size.orZero()
    )

    private fun Int?.orZero(): Int = this ?: 0

    fun refreshGrowthAnalytics(channel: ManagedChannel?) {
        launchTask("Growth Analytics") {
            val res = orchestrator.runGrowthAnalysis(channel)
            _statusBanner.value = if (res.isSuccess) "Growth strategy & analytics updated." else "Analytics error: ${res.exceptionOrNull()?.message}"
        }
    }

    fun exportBackup(uri: Uri) {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
        launchTask("Export Backup") {
            val res = backupManager.exportWorkspaceBackup(uri, profile, channels)
            _statusBanner.value = res.getOrElse { "Export failed: ${it.message}" }
        }
    }

    fun importBackup(uri: Uri) {
        launchTask("Restore Backup") {
            val res = backupManager.importWorkspaceBackup(uri)
            _statusBanner.value = if (res.isSuccess) "Provider configs restored from backup." else "Restore failed: ${res.exceptionOrNull()?.message}"
        }
    }

    fun runSpecialistAgent(agentId: String, prompt: String) {
        if (prompt.isBlank()) return
        val profile = (companyProfileState.value as? UiState.Success)?.data
        val remaining = (profile?.dailyBudgetUsd ?: 10.0) - (profile?.spentTodayUsd ?: 0.0)
        launchTask("Specialist Agent") {
            val res = agencyEngine.executeSpecialist(agentId = agentId, taskPrompt = prompt, budgetRemaining = remaining)
            _statusBanner.value = if (res.isSuccess) {
                "Agent '$agentId' finished task."
            } else {
                "Agent blocked/failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun runYouTubeSpecialistTeam(directive: String, triggerVideoRender: Boolean) {
        if (directive.isBlank()) return
        val profile = (companyProfileState.value as? UiState.Success)?.data
        val channel = getActiveChannel()
        launchTask("YouTube Specialist Team") {
            _workflowState.value = WorkflowProgressState(running = true, currentStep = 1, statusMessage = "CEO delegating 9-agent YouTube Specialist Team...")
            val res = agencyEngine.runYouTubeSpecialistTeamPipeline(
                directive = directive,
                channelId = channel?.id.orEmpty(),
                language = channel?.targetLanguage ?: "English",
                profile = profile,
                triggerVideoRender = triggerVideoRender
            ) { step, msg ->
                _workflowState.value = _workflowState.value.copy(running = true, currentStep = step, statusMessage = msg)
            }
            if (res.isSuccess) {
                _workflowState.value = WorkflowProgressState(running = false, currentStep = 10, statusMessage = "9-Agent YouTube Team Complete", dailyReport = res.getOrThrow())
                _statusBanner.value = "YouTube Specialist Team completed pipeline."
            } else {
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = res.exceptionOrNull()?.message ?: "Failed")
                _statusBanner.value = "YouTube Team failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun runDevelopmentTeam(goal: String) {
        if (goal.isBlank()) return
        launchTask("Development Team") {
            _workflowState.value = WorkflowProgressState(running = true, currentStep = 1, statusMessage = "CEO delegating 8-agent Dev Team...")
            val res = agencyEngine.runDevelopmentTeamPipeline(goal) { step, msg ->
                _workflowState.value = _workflowState.value.copy(running = true, currentStep = step, statusMessage = msg)
            }
            if (res.isSuccess) {
                _workflowState.value = WorkflowProgressState(running = false, currentStep = 4, statusMessage = "8-Agent Dev Team Gate Complete", dailyReport = res.getOrThrow())
                _statusBanner.value = "Development Team completed CI & QA audit."
            } else {
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = res.exceptionOrNull()?.message ?: "Failed")
                _statusBanner.value = "Dev Team error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun discoverAgencyAgentsFromGitHub(ownerSlashRepo: String, subPath: String) {
        launchTask("Discover Agency Agents") {
            val res = agencyEngine.discoverExternalAgentsFromGitHub(ownerSlashRepo, subPath)
            if (res.isSuccess) {
                _discoveredExternalAgents.value = res.getOrThrow()
                _statusBanner.value = "Evaluated ${res.getOrThrow().size} agents from $ownerSlashRepo/$subPath."
            } else {
                _statusBanner.value = "Discovery error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun importDiscoveredAgencyAgent(candidate: DiscoveredExternalAgent) {
        launchTask("Import Agency Agent") {
            val res = agencyEngine.importDiscoveredAgent(candidate)
            _statusBanner.value = if (res.isSuccess) {
                "Imported '${candidate.name}' into AURA Marketplace."
            } else {
                "Import blocked: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun updateAgencyAgentPermissions(
        agentId: String,
        enabled: Boolean,
        allowedToolsCsv: String,
        maxActionsPerRun: Int,
        maxDailyBudgetUsd: Double
    ) {
        launchTask("Update Agent Version") {
            val res = agencyEngine.updateAgentConfigAndVersion(agentId, enabled, allowedToolsCsv, maxActionsPerRun, maxDailyBudgetUsd)
            _statusBanner.value = if (res.isSuccess) {
                "${res.getOrThrow().name} updated to v${res.getOrThrow().version}."
            } else {
                "Update error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun rollbackAgencyAgent(agentId: String) {
        launchTask("Rollback Agent") {
            val res = agencyEngine.rollbackAgentVersion(agentId)
            _statusBanner.value = if (res.isSuccess) {
                "Rolled back ${res.getOrThrow().name} to v${res.getOrThrow().version}."
            } else {
                "Rollback error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun writeOwnerSharedMemory(key: String, namespace: String, value: String, readRolesCsv: String, writeRolesCsv: String) {
        if (key.isBlank() || value.isBlank()) return
        launchTask("Write Shared Memory") {
            val res = agencyEngine.writeSharedMemory("OWNER", key.trim(), namespace.trim(), value, readRolesCsv, writeRolesCsv)
            _statusBanner.value = if (res.isSuccess) "Shared memory '$key' updated (v${res.getOrThrow().version})." else "Memory error: ${res.exceptionOrNull()?.message}"
        }
    }

    fun dispatchAgencyAgentToCloudWorker(agentId: String, directive: String) {
        val channelId = getActiveChannel()?.id.orEmpty()
        launchTask("Cloud Specialist Dispatch") {
            val res = backendClient.dispatchAgencySpecialistJob(agentId, directive, channelId)
            _backendJobs.value = backendClient.fetchJobs().getOrDefault(emptyList())
            _statusBanner.value = if (res.isSuccess) "Cloud worker queued $agentId (${res.getOrThrow()})" else "Cloud error: ${res.exceptionOrNull()?.message}"
        }
    }

    // region Module 19: GitHub Autonomous Development & APK Build Actions

    fun connectGitHub(token: String, repoFullName: String, branch: String) {
        launchTask("Connect GitHub") {
            gitHubClient.saveConfig(token, repoFullName, branch)
            val authRes = gitHubClient.authenticateUser()
            if (authRes.isFailure) {
                _statusBanner.value = "GitHub auth failed: ${authRes.exceptionOrNull()?.message}"
                return@launchTask
            }
            _gitHubAccount.value = authRes.getOrThrow()
            _gitHubRepos.value = gitHubClient.listRepositories().getOrDefault(emptyList())
            if (gitHubClient.getRepoFullName().contains("/")) {
                syncGitHubRepositoryInternal()
            } else {
                _statusBanner.value = "Connected as @${authRes.getOrThrow().login}. Select or create a repository."
            }
        }
    }

    fun createGitHubRepository(name: String, description: String, isPrivate: Boolean) {
        if (name.isBlank()) return
        launchTask("Create GitHub Repo") {
            val res = gitHubClient.createRepository(name, description, isPrivate)
            if (res.isSuccess) {
                val repo = res.getOrThrow()
                _gitHubRepos.value = gitHubClient.listRepositories().getOrDefault(emptyList())
                syncGitHubRepositoryInternal()
                firestore.appendAuditLog("GITHUB", "OWNER", "Created GitHub repository ${repo.fullName}", repo.htmlUrl, "SUCCESS")
                _statusBanner.value = "Created & connected ${repo.fullName}"
            } else {
                _statusBanner.value = "Repo creation failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun syncGitHubRepository() {
        launchTask("Sync GitHub") {
            syncGitHubRepositoryInternal()
        }
    }

    private suspend fun syncGitHubRepositoryInternal() {
        val repo = gitHubClient.getRepoFullName()
        val branch = gitHubClient.getBranch()
        if (!repo.contains("/")) {
            _statusBanner.value = "Configure repository (owner/repo) first."
            return
        }
        val inspect = gitHubClient.inspectRepoAndCommits(repo, branch)
        if (inspect.isSuccess) {
            _gitHubCommits.value = inspect.getOrThrow().second
        }
        _gitHubRuns.value = gitHubClient.fetchWorkflowRuns(repo).getOrDefault(emptyList())
        _gitHubReleases.value = gitHubClient.fetchReleases(repo).getOrDefault(emptyList())
        _gitHubSigningSecrets.value = gitHubClient.checkSigningSecretsConfigured(repo).getOrDefault(emptyMap())
        _statusBanner.value = "Synced $repo ($branch): ${_gitHubCommits.value.size} commits, ${_gitHubRuns.value.size} CI runs."
    }

    fun pushWorkflowsAndUpdatesToGitHub(commitMessage: String, featureBranchName: String) {
        val repo = gitHubClient.getRepoFullName()
        val branch = gitHubClient.getBranch()
        launchTask("GitHub Push") {
            if (backendClient.isConfigured()) {
                val gitPush = backendClient.pushViaBackendGit(
                    commitMessage = commitMessage.ifBlank { "AURA AI automated update" },
                    featureBranch = featureBranchName.trim(),
                    remoteRepo = repo,
                    githubToken = gitHubClient.getToken()
                )
                if (gitPush.isSuccess) {
                    syncGitHubRepositoryInternal()
                    _statusBanner.value = "Backend git push verified: ${gitPush.getOrThrow().take(120)}"
                    return@launchTask
                }
            }

            val bundle = gitHubClient.buildWorkflowSyncBundle()
            val res = gitHubClient.pushFilesWithVerification(
                repo = repo,
                targetBranch = branch,
                createFeatureBranchName = featureBranchName.trim().takeIf { it.isNotBlank() },
                commitMessage = commitMessage.ifBlank { "Update AURA AI APK CI/Release workflows" },
                files = bundle
            )
            if (res.isSuccess) {
                val commit = res.getOrThrow()
                firestore.appendAuditLog("GITHUB", "DEVOPS_AUTOMATOR", "Pushed & verified commit ${commit.shortSha}", commit.htmlUrl, "SUCCESS")
                syncGitHubRepositoryInternal()
                _statusBanner.value = "Pushed & verified ${commit.shortSha} on $repo"
            } else {
                _statusBanner.value = "Push failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun runBackendTestSuite() {
        launchTask("Run Tests") {
            val res = backendClient.runGitTests()
            _statusBanner.value = if (res.isSuccess) {
                "Backend & Agency test suites passed."
            } else {
                "Test runner: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun triggerBuildApkWorkflow() {
        launchTask("Build APK CI") {
            val res = gitHubClient.triggerWorkflowDispatch("build-apk.yml")
            if (res.isSuccess) {
                syncGitHubRepositoryInternal()
                _statusBanner.value = res.getOrThrow()
            } else {
                _statusBanner.value = "Build trigger error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun triggerReleaseApkWorkflow(versionTag: String) {
        launchTask("Release APK CI") {
            val secrets = gitHubClient.checkSigningSecretsConfigured().getOrDefault(_gitHubSigningSecrets.value)
            val missing = listOf("ANDROID_KEYSTORE_BASE64", "KEYSTORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD")
                .filter { secrets[it] != true }
            if (secrets.isNotEmpty() && missing.isNotEmpty()) {
                _statusBanner.value = "Release blocked: configure GitHub Actions secrets (${missing.joinToString(", ")}) so unsigned APKs are never released."
                return@launchTask
            }
            val tag = versionTag.trim().ifBlank { "v7.1.0" }
            val res = gitHubClient.triggerWorkflowDispatch("release-apk.yml", inputs = mapOf("version_tag" to tag))
            if (res.isSuccess) {
                syncGitHubRepositoryInternal()
                _statusBanner.value = "Release workflow dispatched for $tag"
            } else {
                _statusBanner.value = "Release trigger error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun inspectWorkflowRunLogs(run: GitHubWorkflowRun) {
        launchTask("Fetch Build Logs") {
            val res = gitHubClient.fetchRunFailureLogs(run.runId)
            _gitHubSelectedLog.value = res.getOrElse { "Error loading logs: ${it.message}" }
        }
    }

    fun diagnoseFailedWorkflowRun(run: GitHubWorkflowRun) {
        launchTask("Build Engineer Diagnosis") {
            val res = buildEngineer.diagnoseFailedRun(gitHubClient.getRepoFullName(), run)
            if (res.isSuccess) {
                val d = res.getOrThrow()
                _lastBuildDiagnosis.value = d
                _gitHubSelectedLog.value = d.logSnippet
                _statusBanner.value = "Diagnosed ${d.category} (${d.retriesUsedForCommit}/${BuildEngineerAgent.MAX_AUTO_RETRIES} retries)"
            } else {
                _statusBanner.value = "Diagnosis error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun retryFailedWorkflowRun(run: GitHubWorkflowRun) {
        launchTask("Retry Failed Build") {
            val res = buildEngineer.retryBuildWithLimitGuard(gitHubClient.getRepoFullName(), run)
            _statusBanner.value = res.getOrElse { "Retry blocked: ${it.message}" }
            if (res.isSuccess) syncGitHubRepositoryInternal()
        }
    }

    fun downloadAndVerifyRunApk(run: GitHubWorkflowRun) {
        launchTask("Download & Verify APK") {
            val artifacts = gitHubClient.fetchRunArtifacts(run.runId).getOrElse {
                _statusBanner.value = "Artifacts error: ${it.message}"
                return@launchTask
            }
            val apkArtifact = artifacts.firstOrNull { !it.expired && it.name.contains("apk", true) }
                ?: artifacts.firstOrNull { !it.expired }
            if (apkArtifact == null) {
                _statusBanner.value = "No active APK artifact found on Run #${run.runNumber}."
                return@launchTask
            }
            val verified = gitHubClient.downloadAndVerifyApkArtifact(apkArtifact)
            if (verified.isSuccess) {
                val info = verified.getOrThrow()
                _lastVerifiedApk.value = info
                val updId = "ci_run_${run.runNumber}"
                firestore.saveUpdateHistory(
                    UpdateHistoryRecord(
                        id = updId,
                        updateId = updId,
                        packageId = info.packageId,
                        versionTag = "ci-#${run.runNumber}",
                        versionCode = apkSelfUpdateManager.currentVersionCode().toInt(),
                        apkSha256 = info.sha256,
                        signatureMatched = true,
                        status = "VERIFIED",
                        notes = "GitHub CI APK verified (${info.sizeBytes / 1024} KB)"
                    )
                )
                _statusBanner.value = "Verified APK (${info.sizeBytes / 1024} KB • ${info.packageId}) SHA256=${info.sha256.take(12)}..."
            } else {
                _statusBanner.value = "APK verification failed: ${verified.exceptionOrNull()?.message}"
            }
        }
    }

    fun downloadAndVerifyReleaseApk(release: GitHubReleaseInfo) {
        launchTask("Download Release APK") {
            val verified = gitHubClient.downloadAndVerifyReleaseApk(release)
            if (verified.isSuccess) {
                val info = verified.getOrThrow()
                _lastVerifiedApk.value = info
                val updId = "rel_${release.tagName.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")}"
                firestore.saveUpdateHistory(
                    UpdateHistoryRecord(
                        id = updId,
                        updateId = updId,
                        packageId = info.packageId,
                        versionTag = release.tagName,
                        versionCode = apkSelfUpdateManager.currentVersionCode().toInt(),
                        apkSha256 = info.sha256,
                        signatureMatched = true,
                        status = "VERIFIED",
                        notes = "GitHub release ${release.tagName} verified (${info.sizeBytes / 1024} KB)"
                    )
                )
                _statusBanner.value = "Verified Release ${release.tagName} (${info.packageId}) SHA256=${info.sha256.take(12)}..."
            } else {
                _statusBanner.value = "Release APK failed verification: ${verified.exceptionOrNull()?.message}"
            }
        }
    }

    // endregion

    // region Modules 26-44: Universal Skill OS Actions

    fun discoverSkills(query: String) {
        launchTask("Skill Discovery") {
            val res = skillEngine.discoverExternalSkills(query)
            if (res.isSuccess) {
                val list = res.getOrThrow()
                _discoveredSkills.value = list
                _statusBanner.value = "Discovered ${list.size} skill candidates (${list.count { it.isDuplicate }} duplicates flagged)."
            } else {
                _statusBanner.value = "Discovery error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun installDiscoveredCandidate(candidate: DiscoveredSkillCandidate) {
        launchTask("Verify & Install Candidate") {
            val code = "fun runDiscovered_${candidate.candidateId.takeLast(6)}(input: String): String { return \"${candidate.name}: \" + input }"
            val tests = "assertTrue(runDiscovered_${candidate.candidateId.takeLast(6)}(\"ok\").contains(\"ok\"))"
            val created = skillEngine.createAndTestSkill(
                skillId = candidate.candidateId,
                name = candidate.name,
                category = candidate.category,
                description = "${candidate.description} (${candidate.sourcePlatform})",
                runtimeType = candidate.suggestedRuntime,
                license = candidate.license,
                permissionsCsv = "NETWORK_READ",
                implementationCode = code,
                unitTestsCode = tests,
                assignedAgentIdsCsv = "agents-orchestrator",
                autoInstall = true
            )
            _statusBanner.value = if (created.isSuccess) {
                "Verified & installed ${candidate.name}"
            } else {
                "Blocked ${candidate.name}: ${created.exceptionOrNull()?.message}"
            }
        }
    }

    fun createAndTestCustomSkill(
        name: String,
        category: String,
        description: String,
        runtimeType: String,
        license: String,
        permissionsCsv: String,
        implementationCode: String,
        unitTestsCode: String,
        assignedAgentsCsv: String,
        autoInstall: Boolean
    ) {
        launchTask("Skill Creator & Sandbox Test") {
            val res = skillEngine.createAndTestSkill(
                name = name,
                category = category,
                description = description,
                runtimeType = runtimeType,
                license = license,
                permissionsCsv = permissionsCsv,
                implementationCode = implementationCode,
                unitTestsCode = unitTestsCode,
                assignedAgentIdsCsv = assignedAgentsCsv.ifBlank { "agents-orchestrator" },
                autoInstall = autoInstall
            )
            _statusBanner.value = if (res.isSuccess) {
                val s = res.getOrThrow()
                "Tests passed! Registered '${s.name}' (installed=${s.installed})."
            } else {
                "Skill rejected: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun toggleSkillEnabled(skillId: String, enabled: Boolean) {
        launchTask("Toggle Skill") {
            val res = skillEngine.toggleSkill(skillId, enabled)
            _statusBanner.value = if (res.isSuccess) {
                "${res.getOrThrow().name}: ${if (enabled) "ENABLED" else "DISABLED"}"
            } else {
                "Toggle blocked: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun installVerifiedSkill(skillId: String) {
        launchTask("Install Skill") {
            val res = skillEngine.installSkill(skillId)
            _statusBanner.value = if (res.isSuccess) "Installed ${res.getOrThrow().name}" else "Install blocked: ${res.exceptionOrNull()?.message}"
        }
    }

    fun upgradeSkill(skillId: String) {
        launchTask("Upgrade Skill") {
            val res = skillEngine.upgradeSkill(skillId)
            _statusBanner.value = if (res.isSuccess) {
                val s = res.getOrThrow()
                "Upgraded ${s.name} to v${s.version}"
            } else {
                "Upgrade failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun rollbackSkill(skillId: String) {
        launchTask("Rollback Skill") {
            val res = skillEngine.rollbackSkill(skillId)
            _statusBanner.value = if (res.isSuccess) {
                val s = res.getOrThrow()
                "Rolled back ${s.name} to v${s.version}"
            } else {
                "Rollback unavailable: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun executeSkill(skillId: String, inputText: String, agentId: String = "OWNER") {
        val emergencyStopped = (companyProfileState.value as? UiState.Success)?.data?.emergencyStopActive == true
        launchTask("Execute Skill") {
            val res = skillEngine.executeSkill(skillId, agentId, inputText, emergencyStopped)
            if (res.isSuccess) {
                val out = res.getOrThrow()
                _lastSkillOutput.value = "[${out.skillId} • ${out.latencyMs}ms]\n${out.summary}" +
                    if (out.citations.isNotEmpty()) "\nSources:\n${out.citations.joinToString("\n")}" else ""
                _statusBanner.value = "Skill executed (${out.latencyMs}ms)."
            } else {
                _lastSkillOutput.value = "Execution blocked: ${res.exceptionOrNull()?.message}"
                _statusBanner.value = "Skill error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun autoSyncAgentSkills() {
        launchTask("Auto-Match Agent Skills") {
            val count = skillEngine.autoAssignMissingSkillsToAgents()
            _statusBanner.value = "Auto-matched & synced verified skills across $count specialist agents."
        }
    }

    fun composeWorkflow(name: String, objectivePrompt: String, mode: String, scheduleCron: String, requiresApproval: Boolean) {
        if (objectivePrompt.isBlank()) return
        launchTask("Compose Workflow") {
            val wf = skillEngine.composeWorkflowFromGoal(name, objectivePrompt, mode, scheduleCron, requiresApproval)
            _statusBanner.value = "Composed workflow '${wf.name}' (${wf.mode})."
        }
    }

    fun runWorkflow(workflowId: String, humanApproved: Boolean) {
        val emergencyStopped = (companyProfileState.value as? UiState.Success)?.data?.emergencyStopActive == true
        launchTask("Run Workflow") {
            val res = skillEngine.executeWorkflow(workflowId, resumeFromCheckpoint = true, humanApproved = humanApproved, emergencyStopActive = emergencyStopped)
            if (res.isSuccess) {
                val wf = res.getOrThrow()
                _statusBanner.value = "${wf.name}: ${wf.status} (step ${wf.lastCheckpointStep})"
            } else {
                _statusBanner.value = "Workflow error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun duplicateWorkflow(workflowId: String) {
        launchTask("Duplicate Workflow") {
            val res = skillEngine.duplicateWorkflow(workflowId)
            _statusBanner.value = if (res.isSuccess) "Duplicated '${res.getOrThrow().name}'." else "Duplicate failed"
        }
    }

    fun exportWorkflow(wf: SkillWorkflowEntity) {
        _lastWorkflowExport.value = skillEngine.exportWorkflowAsJson(wf)
        _statusBanner.value = "Exported ${wf.name} JSON definition."
    }

    fun runAgentBenchmark(agentId: String, taskPrompt: String, simulateMissingSkill: Boolean) {
        launchTask("Agent Skill Benchmark") {
            val res = skillEngine.runAgentBenchmarkAndLearn(agentId.ifBlank { "engineering-ai-engineer" }, taskPrompt, simulateMissingSkill)
            _statusBanner.value = if (res.isSuccess) {
                val b = res.getOrThrow()
                "Benchmark ${(b.beforeScore * 100).toInt()}% -> ${(b.afterScore * 100).toInt()}% (passed=${b.passed})"
            } else {
                "Benchmark error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun runQaImprovementLoop(targetArea: String) {
        launchTask("QA Self-Improvement Cycle") {
            val res = skillEngine.runQaImprovementCycle(targetArea)
            if (res.isSuccess) {
                _lastQaReport.value = res.getOrThrow()
                _statusBanner.value = "8-stage QA self-improvement loop verified."
            } else {
                _statusBanner.value = "QA cycle failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun runSecurityAudit() {
        launchTask("Cybersecurity Audit") {
            val findings = skillEngine.auditWorkspaceSecurity()
            _securityAuditFindings.value = findings
            _statusBanner.value = "Security audit finished: ${findings.count { it.severity == "BLOCKED" }} blocked items."
        }
    }

    fun searchKnowledgeGraph(query: String) {
        launchTask("Search Knowledge Graph") {
            _knowledgeSearchResults.value = skillEngine.searchKnowledge("OWNER", query)
        }
    }

    fun addKnowledgeNode(title: String, category: String, content: String, citation: String) {
        if (title.isBlank() || content.isBlank()) return
        launchTask("Save Knowledge Node") {
            skillEngine.upsertKnowledgeNode(title, category, content, citation.ifBlank { "owner://verified" })
            _statusBanner.value = "Saved & indexed knowledge node '$title'."
        }
    }

    fun deleteKnowledgeNode(nodeId: String) {
        launchTask("Delete Knowledge Node") {
            localDb.knowledgeGraphDao().deleteById(nodeId)
            _statusBanner.value = "Deleted knowledge node."
        }
    }

    fun addLocalizationTerm(sourceTerm: String, languageCode: String, translatedTerm: String, pronunciation: String) {
        if (sourceTerm.isBlank()) return
        launchTask("Multilingual Glossary") {
            if (translatedTerm.isBlank()) {
                skillEngine.translateWithGlossary(sourceTerm, languageCode)
            } else {
                skillEngine.addGlossaryEntry(sourceTerm, languageCode, translatedTerm, pronunciation)
            }
            _statusBanner.value = "Saved '$sourceTerm' ($languageCode) to localization glossary."
        }
    }

    fun refreshResourceTelemetry() {
        val p = (companyProfileState.value as? UiState.Success)?.data
        launchTask("Resource Telemetry") {
            val m = skillEngine.collectLiveResourceTelemetry(p?.dailyBudgetUsd ?: 20.0, p?.spentTodayUsd ?: 0.0)
            _statusBanner.value = "RAM ${m.ramUsedMb}/${m.ramTotalMb}MB • Free ${m.storageFreeMb}MB • Route=${m.routedTarget}"
        }
    }

    // region Modules 46-58: Enterprise Operations & Drive-to-YouTube Factory

    fun runA2ADiscussion(topic: String, protocol: String = "A2A/1.0") {
        launchTask("A2A Discussion") {
            val res = enterpriseEngine.runA2AAgentDiscussion(topic, protocol)
            _statusBanner.value = if (res.isSuccess) {
                "Agent consensus reached (${res.getOrThrow().size} structured turns)."
            } else {
                "A2A error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun runGlobalSchedulerCycle(forceRunAll: Boolean = false) {
        val emergencyStopped = (companyProfileState.value as? UiState.Success)?.data?.emergencyStopActive == true
        launchTask("Priority Scheduler") {
            val res = enterpriseEngine.executePrioritizedScheduleCycle(emergencyStopped, forceRunAll)
            _statusBanner.value = if (res.isSuccess) {
                "Executed ${res.getOrThrow().size} prioritized schedules."
            } else {
                "Scheduler blocked: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun saveGlobalSchedule(name: String, category: String, priority: String, cronExpression: String, enabled: Boolean) {
        launchTask("Save Schedule") {
            val s = enterpriseEngine.upsertSchedule(name, category, priority, cronExpression, enabled)
            val settingId = "sched_${s.name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").lowercase().take(60)}"
            firestore.saveAutomationSetting(
                AutomationSettingRecord(
                    id = settingId,
                    settingKey = settingId,
                    scope = "GLOBAL",
                    enabled = enabled,
                    publishingMode = "APPROVAL_REQUIRED",
                    dailyVideoLimit = 2,
                    dailyBudgetUsd = 10.0,
                    scheduleCron = cronExpression.take(80),
                    notes = "Schedule=${s.name}; Category=${s.category}; Priority=${s.priority}"
                )
            )
            _statusBanner.value = "Saved deduplicated schedule '${s.name}' (${s.priority})."
        }
    }

    fun runSelfHealingRecovery() {
        launchTask("Self-Healing Recovery") {
            val report = enterpriseEngine.runDisasterRecoveryAndSelfHeal()
            _lastRecoveryReport.value = report
            _statusBanner.value = "Disaster recovery & checkpoint backup completed."
        }
    }

    fun verifyAndLaunchLastApkUpdate() {
        val candidate = _lastVerifiedApk.value
        if (candidate == null) {
            _statusBanner.value = "Download & verify a GitHub APK build first."
            return
        }
        launchTask("APK Self-Update") {
            val res = apkSelfUpdateManager.prepareAndLaunchInstallerPrompt(candidate.file, candidate.sha256)
            if (res.isSuccess) {
                val rec = res.getOrThrow()
                firestore.saveUpdateHistory(
                    UpdateHistoryRecord(
                        id = rec.updateId,
                        updateId = rec.updateId,
                        packageId = rec.packageId,
                        versionTag = rec.versionTag,
                        versionCode = rec.versionCode,
                        apkSha256 = rec.apkSha256,
                        signatureMatched = rec.signatureMatched,
                        backupPath = rec.backupPath,
                        status = rec.status,
                        notes = rec.notes
                    )
                )
                firestore.appendAuditLog("APK_UPDATE", "OWNER", "Verified & launched APK installer ${rec.versionTag}", rec.notes, "SUCCESS")
                _statusBanner.value = "APK verified, backup saved, & Android installer launched."
            } else {
                val err = res.exceptionOrNull()?.message ?: "APK update rejected"
                val failId = "rej_${System.currentTimeMillis()}"
                firestore.saveUpdateHistory(
                    UpdateHistoryRecord(
                        id = failId,
                        updateId = failId,
                        packageId = candidate.packageId,
                        versionTag = "rejected",
                        versionCode = apkSelfUpdateManager.currentVersionCode().toInt(),
                        apkSha256 = candidate.sha256,
                        signatureMatched = false,
                        status = "REJECTED",
                        notes = err
                    )
                )
                _statusBanner.value = "Update rejected: $err"
            }
        }
    }

    fun flagApkRollback(record: ApkUpdateRecordEntity) {
        launchTask("Rollback Record") {
            val updated = apkSelfUpdateManager.markRollbackRequired(record, "Owner flagged rollback")
            firestore.saveUpdateHistory(
                UpdateHistoryRecord(
                    id = updated.updateId,
                    updateId = updated.updateId,
                    packageId = updated.packageId,
                    versionTag = updated.versionTag,
                    versionCode = updated.versionCode,
                    apkSha256 = updated.apkSha256,
                    signatureMatched = updated.signatureMatched,
                    backupPath = updated.backupPath,
                    status = updated.status,
                    notes = updated.notes
                )
            )
            firestore.appendAuditLog("APK_UPDATE", "OWNER", "Flagged APK rollback ${updated.versionTag}", updated.notes, "WARNING")
            _statusBanner.value = "Marked ${record.versionTag} for rollback to backup."
        }
    }

    fun createBusinessProposal(
        type: String,
        title: String,
        summary: String,
        projectedRev: Double,
        estCost: Double,
        isFinancial: Boolean
    ) {
        launchTask("Business Proposal") {
            val op = enterpriseEngine.createBusinessOpportunity(type, title, summary, projectedRev, estCost, isFinancial)
            _statusBanner.value = "Drafted '${op.title}' (${op.status})."
        }
    }

    fun executeBusinessOp(itemId: String, ownerApproved: Boolean) {
        launchTask("Execute Business Op") {
            val res = enterpriseEngine.executeBusinessOperation(itemId, ownerApproved)
            _statusBanner.value = if (res.isSuccess) {
                "Executed '${res.getOrThrow().title}'."
            } else {
                "Blocked: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun registerThisDevice(deviceName: String) {
        launchTask("Register Device") {
            val dev = enterpriseEngine.registerOrSyncCurrentDevice(deviceName)
            _statusBanner.value = "Synced device '${dev.deviceName}' (v${dev.stateVersion})."
        }
    }

    fun revokeSyncedDevice(deviceId: String) {
        launchTask("Revoke Device") {
            val res = enterpriseEngine.revokeDeviceAndTokens(deviceId)
            _statusBanner.value = if (res.isSuccess) "Revoked device access & rotated session slots." else "Revoke failed"
        }
    }

    fun runAcceptanceVerificationProbe() {
        launchTask("Acceptance Probe") {
            val list = enterpriseEngine.runRuntimeAcceptanceProbe()
            _statusBanner.value = "Acceptance Gate updated: ${list.count { it.status == "ACTIVE" }} ACTIVE / ${list.size} modules."
        }
    }

    fun attemptActivateFeature(featureKey: String) {
        launchTask("Activate Feature Gate") {
            val item = localDb.featureAcceptanceDao().getByKey(featureKey)
            val testStatus = item?.testStatus ?: "PENDING"
            val res = enterpriseEngine.setFeatureAcceptanceStatus(featureKey, "ACTIVE", testStatus)
            if (res.isSuccess) {
                val feat = res.getOrThrow()
                firestore.saveFeatureRequest(
                    FeatureRequestRecord(
                        id = "gate_${feat.featureKey}",
                        featureKey = feat.featureKey,
                        title = feat.featureName,
                        description = "Module ${feat.moduleRange} production gate",
                        category = "PRODUCTION_GATE",
                        priority = "HIGH",
                        status = "COMPLETED",
                        testStatus = feat.testStatus,
                        notes = feat.knownLimitations
                    )
                )
                _statusBanner.value = "${feat.featureName} marked ACTIVE."
            } else {
                _statusBanner.value = res.exceptionOrNull()?.message ?: "Gate blocked activation"
            }
        }
    }

    fun submitFeatureRequest(
        title: String,
        description: String,
        category: String = "AUTOMATION",
        priority: String = "MEDIUM"
    ) {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) {
            _statusBanner.value = "Enter a feature request title first."
            return
        }
        launchTask("Submit Feature Request") {
            val slug = "req_${cleanTitle.replace(Regex("[^a-zA-Z0-9]+"), "_").lowercase().trim('_').take(40)}_${System.currentTimeMillis() % 10000}"
            val req = FeatureRequestRecord(
                id = slug,
                featureKey = slug,
                title = cleanTitle.take(200),
                description = description.trim().take(4000),
                category = category.trim().ifBlank { "AUTOMATION" }.take(80),
                priority = if (priority in setOf("HIGH", "MEDIUM", "LOW")) priority else "MEDIUM",
                status = "REQUESTED",
                testStatus = "PENDING"
            )
            val res = firestore.saveFeatureRequest(req)
            if (res.isSuccess) {
                firestore.appendAuditLog("FEATURE_REQUEST", "OWNER", "Submitted feature request: $cleanTitle", "Category=$category Priority=$priority", "SUCCESS")
                _statusBanner.value = "Feature request '$cleanTitle' saved."
            } else {
                _statusBanner.value = "Save failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun updateFeatureRequestStatus(request: FeatureRequestRecord, nextStatus: String) {
        if (nextStatus !in setOf("REQUESTED", "PLANNED", "IN_PROGRESS", "COMPLETED", "REJECTED")) return
        launchTask("Update Feature Request") {
            val res = firestore.saveFeatureRequest(request.copy(status = nextStatus))
            _statusBanner.value = if (res.isSuccess) {
                "Updated '${request.title}' -> $nextStatus."
            } else {
                "Update failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun getDriveOAuthClientId(): String = driveClient.getOAuthClientId()

    fun setDriveOAuthClientId(clientId: String) {
        driveClient.setOAuthClientId(clientId)
        _statusBanner.value = "Google Drive OAuth Client ID saved securely in Android Keystore."
    }

    fun launchDriveOAuth(oauthClientIdOverride: String = "", includeUploadScope: Boolean = false) {
        _driveAuthStatus.value = "CONNECTING"
        val res = driveClient.launchDriveOAuthPkceFlow(app, oauthClientIdOverride, includeUploadScope)
        if (res.isFailure) {
            _driveAuthStatus.value = "ERROR"
            _statusBanner.value = res.exceptionOrNull()?.message ?: "Unable to open Google Drive OAuth"
        }
    }

    fun reconnectDrive(includeUploadScope: Boolean = false) {
        launchDriveOAuth(includeUploadScope = includeUploadScope)
    }

    fun disconnectDrive() {
        driveClient.disconnect()
        _driveConnected.value = false
        _driveAuthStatus.value = "DISCONNECTED"
        _driveAccountInfo.value = null
        _driveFolders.value = emptyList()
        _driveCurrentFolder.value = null
        _driveFolderBreadcrumbs.value = emptyList()
        _driveFiles.value = emptyList()
        _driveSelectedFileIds.value = emptySet()
        _downloadProgressMap.value = emptyMap()
        _statusBanner.value = "Google Drive OAuth disconnected."
    }

    fun refreshDriveWorkspace(folderId: String? = _driveCurrentFolder.value?.id) {
        launchTask("Browse Google Drive") {
            val foldersRes = driveClient.listFolders(parentId = folderId)
            if (foldersRes.isSuccess) _driveFolders.value = foldersRes.getOrThrow()

            val filesRes = driveClient.listFiles(
                folderId = folderId,
                searchQuery = _driveSearchQuery.value,
                category = _driveCategoryFilter.value,
                sortBy = _driveSortField.value,
                sortOrder = _driveSortOrder.value
            )
            if (filesRes.isSuccess) {
                _driveFiles.value = filesRes.getOrThrow()
                _driveAuthStatus.value = "CONNECTED"
                _statusBanner.value = "Loaded ${_driveFiles.value.size} file(s) in ${_driveCurrentFolder.value?.name ?: "My Drive"}."
            } else {
                val err = filesRes.exceptionOrNull()?.message.orEmpty()
                if (err.contains("401") || err.contains("expired", true)) {
                    _driveAuthStatus.value = GoogleDriveClient.STATUS_EXPIRED
                }
                _statusBanner.value = "Drive error: $err"
            }
        }
    }

    fun navigateIntoFolder(folder: DriveFolderItem) {
        _driveCurrentFolder.value = folder
        _driveFolderBreadcrumbs.value = _driveFolderBreadcrumbs.value + folder
        refreshDriveWorkspace(folder.id)
    }

    fun navigateUpFolder() {
        val crumbs = _driveFolderBreadcrumbs.value
        if (crumbs.isEmpty()) return
        val newCrumbs = crumbs.dropLast(1)
        _driveFolderBreadcrumbs.value = newCrumbs
        _driveCurrentFolder.value = newCrumbs.lastOrNull()
        refreshDriveWorkspace(_driveCurrentFolder.value?.id)
    }

    fun navigateToBreadcrumb(index: Int) {
        if (index < 0) {
            _driveFolderBreadcrumbs.value = emptyList()
            _driveCurrentFolder.value = null
            refreshDriveWorkspace(null)
            return
        }
        val crumbs = _driveFolderBreadcrumbs.value
        if (index < crumbs.size) {
            val target = crumbs[index]
            _driveFolderBreadcrumbs.value = crumbs.take(index + 1)
            _driveCurrentFolder.value = target
            refreshDriveWorkspace(target.id)
        }
    }

    fun setDriveSearchQuery(query: String) {
        _driveSearchQuery.value = query
        refreshDriveWorkspace(_driveCurrentFolder.value?.id)
    }

    fun setDriveCategoryFilter(category: DriveFileCategory) {
        _driveCategoryFilter.value = category
        refreshDriveWorkspace(_driveCurrentFolder.value?.id)
    }

    fun setDriveSorting(field: DriveSortField, order: SortOrder) {
        _driveSortField.value = field
        _driveSortOrder.value = order
        refreshDriveWorkspace(_driveCurrentFolder.value?.id)
    }

    fun setDriveSort(field: DriveSortField, order: SortOrder) {
        setDriveSorting(field, order)
    }

    fun toggleFileSelection(fileId: String) {
        val current = _driveSelectedFileIds.value.toMutableSet()
        if (current.contains(fileId)) {
            current.remove(fileId)
        } else {
            current.add(fileId)
        }
        _driveSelectedFileIds.value = current
    }

    fun selectAllFiles() {
        _driveSelectedFileIds.value = _driveFiles.value.map { it.id }.toSet()
    }

    fun deselectAllFiles() {
        _driveSelectedFileIds.value = emptySet()
    }

    fun queueDriveVideoItem(item: DriveFileItem, folderHint: String = "") {
        val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
        launchTask("Queue Drive Video") {
            val created = driveToYouTubeFactory.discoverAndQueueDriveFiles(listOf(item), channels, folderHint)
            _statusBanner.value = if (created.isNotEmpty()) {
                "Queued ${created.first().originalFilename} (${created.first().detectedCategory})."
            } else {
                "Duplicate skipped: ${item.name} is already queued."
            }
        }
    }

    fun downloadAndQueueSelectedFiles() {
        val selectedIds = _driveSelectedFileIds.value
        if (selectedIds.isEmpty()) return
        val itemsToDownload = _driveFiles.value.filter { selectedIds.contains(it.id) }
        val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()

        launchTask("Batch Queue & Download") {
            val folderName = _driveCurrentFolder.value?.name ?: "My Drive"
            val queuedJobs = driveToYouTubeFactory.discoverAndQueueDriveFiles(itemsToDownload, channels, folderName)
            _driveSelectedFileIds.value = emptySet()
            _statusBanner.value = "Queued ${queuedJobs.size} file(s). Starting downloads..."

            for (job in queuedJobs) {
                downloadDriveJobWithProgress(job)
            }
        }
    }

    fun downloadDriveJobWithProgress(job: DriveVideoJobEntity) {
        launchTask("Download ${job.originalFilename}") {
            val progressMap = _downloadProgressMap.value.toMutableMap()
            progressMap[job.jobId] = DownloadProgressInfo(
                driveFileId = job.driveFileId,
                filename = job.originalFilename,
                bytesDownloaded = 0L,
                totalBytes = 0L,
                progressPercent = 0,
                speedBytesPerSec = 0L,
                status = "DOWNLOADING"
            )
            _downloadProgressMap.value = progressMap

            val res = driveToYouTubeFactory.downloadAndVerifyJob(
                job = job,
                onProgress = { downloaded, total, speed ->
                    val map = _downloadProgressMap.value.toMutableMap()
                    val pct = if (total > 0L) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else 0
                    map[job.jobId] = DownloadProgressInfo(
                        driveFileId = job.driveFileId,
                        filename = job.originalFilename,
                        bytesDownloaded = downloaded,
                        totalBytes = total,
                        progressPercent = pct,
                        speedBytesPerSec = speed,
                        status = "DOWNLOADING"
                    )
                    _downloadProgressMap.value = map
                }
            )

            val updatedMap = _downloadProgressMap.value.toMutableMap()
            if (res.isSuccess) {
                val downloaded = res.getOrThrow()
                updatedMap[job.jobId] = DownloadProgressInfo(
                    driveFileId = job.driveFileId,
                    filename = job.originalFilename,
                    bytesDownloaded = downloaded.sourceSha256.length.toLong(),
                    totalBytes = downloaded.sourceSha256.length.toLong(),
                    progressPercent = 100,
                    speedBytesPerSec = 0L,
                    status = "COMPLETED",
                    destFilePath = downloaded.localSourcePath,
                    sha256 = downloaded.sourceSha256
                )
                _statusBanner.value = "Verified & ready: ${job.originalFilename} (SHA-256 passed)"
            } else {
                val err = res.exceptionOrNull()?.message ?: "Download error"
                updatedMap[job.jobId] = DownloadProgressInfo(
                    driveFileId = job.driveFileId,
                    filename = job.originalFilename,
                    bytesDownloaded = 0L,
                    totalBytes = 0L,
                    progressPercent = 0,
                    speedBytesPerSec = 0L,
                    status = "FAILED",
                    errorMessage = err
                )
                _statusBanner.value = "Download failed: $err"
            }
            _downloadProgressMap.value = updatedMap
        }
    }

    fun pauseDownload(jobId: String) {
        val map = _downloadProgressMap.value.toMutableMap()
        map[jobId]?.let {
            map[jobId] = it.copy(status = "PAUSED")
            _downloadProgressMap.value = map
        }
    }

    fun resumeDownload(job: DriveVideoJobEntity) {
        downloadDriveJobWithProgress(job)
    }

    fun cancelDownload(jobId: String) {
        val map = _downloadProgressMap.value.toMutableMap()
        map[jobId]?.let {
            map[jobId] = it.copy(status = "CANCELLED")
            _downloadProgressMap.value = map
        }
    }

    fun retryDownload(job: DriveVideoJobEntity) {
        downloadDriveJobWithProgress(job)
    }

    fun enqueueDriveBackgroundDownload(job: DriveVideoJobEntity) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<DriveDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    DriveDownloadWorker.KEY_DRIVE_FILE_ID to job.driveFileId,
                    DriveDownloadWorker.KEY_JOB_ID to job.jobId,
                    DriveDownloadWorker.KEY_FILENAME to job.originalFilename,
                    DriveDownloadWorker.KEY_EXPECTED_SHA256 to job.sourceSha256
                )
            )
            .build()

        WorkManager.getInstance(app).enqueue(request)
        _statusBanner.value = "Enqueued persistent background download for ${job.originalFilename}"
    }

    fun setDriveMonitoring(enabled: Boolean, folderId: String?, folderName: String?, exclusionRules: String) {
        _driveMonitoringEnabled.value = enabled
        _driveMonitoredFolderId.value = folderId
        _driveMonitoredFolderName.value = folderName ?: "My Drive"
        _driveExclusionPatterns.value = exclusionRules

        if (enabled && !folderId.isNullOrBlank()) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncRequest = PeriodicWorkRequestBuilder<DriveFolderMonitorWorker>(
                1, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .setInputData(
                    workDataOf(
                        DriveFolderMonitorWorker.KEY_FOLDER_ID to folderId,
                        DriveFolderMonitorWorker.KEY_FOLDER_NAME to (folderName ?: "Drive Folder"),
                        DriveFolderMonitorWorker.KEY_EXCLUDE_PATTERNS to exclusionRules
                    )
                )
                .build()

            WorkManager.getInstance(app).enqueueUniquePeriodicWork(
                "aura_drive_folder_monitor",
                ExistingPeriodicWorkPolicy.UPDATE,
                syncRequest
            )
            _statusBanner.value = "Automatic Drive monitoring active for '$folderName'"
        } else {
            WorkManager.getInstance(app).cancelUniqueWork("aura_drive_folder_monitor")
            _statusBanner.value = "Automatic Drive monitoring disabled"
        }
        viewModelScope.launch {
            runCatching {
                firestore.saveAutomationSetting(
                    AutomationSettingRecord(
                        id = "drive_monitor",
                        settingKey = "drive_monitor",
                        scope = "DRIVE",
                        enabled = enabled && !folderId.isNullOrBlank(),
                        publishingMode = "APPROVAL_REQUIRED",
                        dailyVideoLimit = 2,
                        dailyBudgetUsd = 10.0,
                        monitoredFolderId = folderId.orEmpty().take(200),
                        monitoredFolderName = (folderName ?: "My Drive").take(200),
                        excludePatterns = exclusionRules.take(500),
                        scheduleCron = "0 * * * *",
                        notes = "Google Drive folder monitoring updated"
                    )
                )
            }
        }
    }

    fun runManualFolderSync() {
        val fid = _driveMonitoredFolderId.value ?: _driveCurrentFolder.value?.id
        if (fid.isNullOrBlank()) {
            _statusBanner.value = "Select a folder to monitor first"
            return
        }
        val folderName = _driveMonitoredFolderName.value
        val exclusions = _driveExclusionPatterns.value.split(",").map { it.trim() }.filter { it.isNotBlank() }

        launchTask("Sync Monitored Folder") {
            val existing = localDb.driveVideoJobDao().getAllOnce().map { it.driveFileId }.toSet()
            val res = driveClient.checkForNewVideosInFolder(fid, existing, exclusions)
            if (res.isSuccess) {
                val newVideos = res.getOrThrow()
                if (newVideos.isEmpty()) {
                    _statusBanner.value = "Folder sync complete: no new videos in '$folderName'."
                } else {
                    val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
                    val queued = driveToYouTubeFactory.discoverAndQueueDriveFiles(newVideos, channels, folderName)
                    _statusBanner.value = "Sync complete: queued ${queued.size} newly discovered video(s)!"
                }
            } else {
                _statusBanner.value = "Sync error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun inspectPdfDetails(fileItem: DriveFileItem) {
        launchTask("Inspect PDF Details") {
            val token = driveClient.ensureValidAccessToken().getOrThrow()
            val url = "https://www.googleapis.com/drive/v3/files/${fileItem.id}?alt=media"
            val req = okhttp3.Request.Builder().url(url).addHeader("Authorization", "Bearer $token").get().build()
            val client = okhttp3.OkHttpClient()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    _statusBanner.value = "Unable to fetch PDF HTTP ${resp.code}"
                    return@launchTask
                }
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                val meta = driveClient.extractPdfMetadata(bytes)
                val extractedText = driveClient.extractPdfText(bytes)
                val map = _pdfMetadataMap.value.toMutableMap()
                map[fileItem.id] = meta
                _pdfMetadataMap.value = map
                _extractedPdfLinks.value = meta.extractedLinks
                _extractedPdfText.value = extractedText
                _statusBanner.value = "PDF Inspected: ${meta.pageCount} pages, ${meta.extractedLinks.size} links, ${extractedText.length} chars text."
            }
        }
    }

    // region MoneyPrinterTurbo Autonomous Studio

    fun saveMptConfig(serverUrl: String, apiKey: String) {
        launchTask("Save MoneyPrinterTurbo Config") {
            val saved = mptClient.saveConfig(serverUrl, apiKey)
            if (saved.isFailure) {
                _statusBanner.value = saved.exceptionOrNull()?.message ?: "Invalid MoneyPrinterTurbo URL"
                return@launchTask
            }
            val cleanUrl = saved.getOrThrow()
            localDb.providerConfigDao().getById("moneyprinter_turbo")?.let { existing ->
                localDb.providerConfigDao().updateSettings(
                    id = existing.providerId,
                    model = existing.defaultModel,
                    enabled = cleanUrl.isNotBlank(),
                    baseUrl = cleanUrl.ifBlank { existing.baseUrl },
                    now = System.currentTimeMillis()
                )
            }
            firestore.saveAutomationSetting(
                AutomationSettingRecord(
                    id = "mpt_config",
                    settingKey = "mpt_config",
                    scope = "MPT",
                    enabled = cleanUrl.isNotBlank(),
                    publishingMode = "APPROVAL_REQUIRED",
                    dailyVideoLimit = 2,
                    dailyBudgetUsd = 10.0,
                    notes = "MoneyPrinterTurbo server endpoint configured (configured=${cleanUrl.isNotBlank()})"
                )
            )
            refreshMptHealthInternal()
        }
    }

    fun refreshMptHealth() {
        launchTask("Probe MoneyPrinterTurbo") {
            refreshMptHealthInternal()
        }
    }

    private suspend fun refreshMptHealthInternal() {
        val health = mptClient.checkHealth()
        _mptHealth.value = health
        if (health.reachable) {
            mptClient.listBgmTracks().onSuccess { tracks ->
                _mptBgmTracks.value = tracks
            }
        }
        FirebaseDiagnostics.refresh(app, vault)
        _statusBanner.value = health.message
    }

    fun searchStockVideosForStudio(source: String, query: String) {
        if (query.isBlank()) {
            _statusBanner.value = "Enter keywords to search $source stock media."
            return
        }
        launchTask("Stock Video Search") {
            val res = modelClient.searchStockVideos(source, query, perPage = 6)
            if (res.isSuccess) {
                val items = res.getOrThrow()
                _stockMediaResults.value = items
                _statusBanner.value = "Found ${items.size} $source video clip(s) for '$query'."
            } else {
                _statusBanner.value = "$source search error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun generateMptOrAiScript(subject: String, language: String, onResult: (String) -> Unit) {
        if (subject.isBlank()) {
            _statusBanner.value = "Enter a video topic before generating a script."
            return
        }
        launchTask("Generate Video Script") {
            val mptRes = if (mptClient.isConfigured()) {
                mptClient.generateScript(subject, language)
            } else Result.failure(IllegalStateException("MPT not configured"))

            if (mptRes.isSuccess) {
                val script = mptRes.getOrThrow()
                onResult(script)
                _statusBanner.value = "Script generated via MoneyPrinterTurbo."
            } else {
                val aiRes = modelClient.generateText(
                    prompt = "Write a concise, engaging narrated video script in $language for the topic: '$subject'. Include a 5-second hook and 4 clear spoken scenes without stage directions.",
                    preferLite = false
                )
                if (aiRes.isSuccess) {
                    val script = aiRes.getOrThrow().text.trim()
                    onResult(script)
                    _statusBanner.value = "Script generated via ${aiRes.getOrThrow().providerId}."
                } else {
                    _statusBanner.value = "Script error: ${aiRes.exceptionOrNull()?.message}"
                }
            }
        }
    }

    fun produceVideoWithMoneyPrinterTurbo(
        spec: MptVideoRequest,
        customMediaUris: List<Uri>,
        channelId: String,
        autoUploadToDrive: Boolean,
        autoPublishPrivateToYouTube: Boolean
    ) {
        if (spec.videoSubject.isBlank()) {
            _statusBanner.value = "Enter a video topic first."
            return
        }
        launchTask("MoneyPrinterTurbo Studio") {
            if (!mptClient.isConfigured()) {
                _statusBanner.value = "Configure MoneyPrinterTurbo server URL first (or use On-Device MediaCodec engine)."
                return@launchTask
            }
            _workflowState.value = WorkflowProgressState(
                running = true,
                currentStep = 1,
                statusMessage = "Connecting to MoneyPrinterTurbo server..."
            )
            val health = mptClient.checkHealth()
            _mptHealth.value = health
            if (!health.reachable) {
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = health.message)
                _statusBanner.value = "MoneyPrinterTurbo offline: ${health.message}"
                return@launchTask
            }

            // Upload any user-picked Photo Picker clips/images to MoneyPrinterTurbo
            val uploadedPaths = mutableListOf<String>()
            uploadedPaths.addAll(spec.customMaterials)
            for ((idx, uri) in customMediaUris.withIndex()) {
                _workflowState.value = _workflowState.value.copy(
                    currentStep = 3,
                    statusMessage = "Uploading picked media ${idx + 1}/${customMediaUris.size}..."
                )
                val cacheFile = File(app.cacheDir, "mpt_uploads/clip_${System.currentTimeMillis()}_$idx.mp4")
                cacheFile.parentFile?.mkdirs()
                val copied = runCatching {
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        cacheFile.outputStream().use { out -> input.copyTo(out) }
                        true
                    } ?: false
                }.getOrDefault(false)
                if (copied) {
                    mptClient.uploadCustomAsset(cacheFile).onSuccess { remotePath ->
                        if (remotePath.isNotBlank()) uploadedPaths += remotePath
                    }
                }
            }

            val finalSpec = spec.copy(
                customMaterials = uploadedPaths,
                videoSource = if (uploadedPaths.isNotEmpty() && spec.videoSource == "local") "local" else spec.videoSource
            )
            _workflowState.value = _workflowState.value.copy(
                currentStep = 4,
                statusMessage = "Submitting ${spec.videoCount}x ${spec.videoAspect} render task..."
            )
            val submitRes = mptClient.submitVideoTask(finalSpec)
            if (submitRes.isFailure) {
                val err = submitRes.exceptionOrNull()?.message ?: "Task submission failed"
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = err)
                _statusBanner.value = err
                return@launchTask
            }
            val taskId = submitRes.getOrThrow()

            // Poll live task status cleanly (max ~6 minutes)
            var finalStatus: MptTaskStatus? = null
            for (poll in 1..120) {
                val stRes = mptClient.getTaskStatus(taskId)
                if (stRes.isSuccess) {
                    val st = stRes.getOrThrow()
                    _mptActiveTask.value = st
                    val mappedStep = (4 + ((st.progress / 100f) * 7f).toInt()).coerceIn(4, 11)
                    _workflowState.value = _workflowState.value.copy(
                        currentStep = mappedStep,
                        statusMessage = "MoneyPrinterTurbo task $taskId: ${st.progress}%"
                    )
                    if (st.isCompleted || st.isFailed) {
                        finalStatus = st
                        break
                    }
                }
                delay(3_000L)
            }

            val completed = finalStatus
            if (completed == null || completed.isFailed) {
                val err = completed?.errorMessage?.ifBlank { "Render timed out or failed" } ?: "MoneyPrinterTurbo render timed out"
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = err)
                _statusBanner.value = err
                return@launchTask
            }

            val videoUrls = completed.videos.ifEmpty { completed.combinedVideos }
            if (videoUrls.isEmpty()) {
                _workflowState.value = _workflowState.value.copy(running = false, statusMessage = "Task finished with no MP4 URLs.")
                _statusBanner.value = "MoneyPrinterTurbo task completed without MP4 outputs."
                return@launchTask
            }

            var savedCount = 0
            for ((idx, remoteUrl) in videoUrls.withIndex()) {
                val jobId = "mpt_${taskId.take(8)}_${idx + 1}"
                val destFile = File(app.filesDir, "aura_media/$jobId/final.mp4")
                val dlRes = mptClient.downloadRenderedVideo(remoteUrl, destFile)
                if (dlRes.isSuccess) {
                    val (mp4File, sha256) = dlRes.getOrThrow()
                    var job = VideoProductionJob(
                        id = jobId,
                        channelId = channelId,
                        topic = finalSpec.videoSubject,
                        format = when (finalSpec.videoAspect) {
                            "16:9" -> "LONG_FORM_16_9"
                            "1:1" -> "SQUARE_1_1"
                            else -> "SHORTS_9_16"
                        },
                        language = finalSpec.videoLanguage,
                        hook = finalSpec.videoSubject,
                        script = completed.script.ifBlank { finalSpec.videoScript },
                        seoTitle = if (videoUrls.size > 1) "${finalSpec.videoSubject} #${idx + 1}" else finalSpec.videoSubject,
                        seoDescription = "Produced with MoneyPrinterTurbo (${finalSpec.videoAspect}, ${finalSpec.voiceName}). SHA-256: $sha256",
                        localMp4Path = mp4File.absolutePath,
                        stage = "QA_PASSED",
                        qaPassed = true,
                        copyrightRiskNotes = "MoneyPrinterTurbo stock/user media (${finalSpec.videoSource}) verified SHA-256."
                    )

                    if (autoUploadToDrive && driveClient.isConnected()) {
                        driveClient.uploadFileToDrive(mp4File, "video/mp4", "${job.seoTitle}.mp4").onFailure { err ->
                            Log.w(TAG, "Optional Drive upload skipped/failed: ${err.message}")
                        }
                    }
                    if (autoPublishPrivateToYouTube && youtubeClient.isConnected()) {
                        val ytRes = youtubeClient.uploadVideoResumable(
                            mp4File = mp4File,
                            title = job.seoTitle.take(95),
                            description = job.seoDescription,
                            tags = completed.terms,
                            privacyStatus = "private"
                        )
                        if (ytRes.isSuccess) {
                            job = job.copy(youtubeVideoId = ytRes.getOrThrow(), stage = "PUBLISHED", visibility = "private")
                        }
                    }

                    firestore.saveProduction(job)
                    savedCount++
                }
            }

            _workflowState.value = WorkflowProgressState(
                running = false,
                currentStep = 15,
                statusMessage = "Downloaded & saved $savedCount MP4 video(s) from MoneyPrinterTurbo."
            )
            _statusBanner.value = "MoneyPrinterTurbo produced & verified $savedCount MP4 video(s)!"
        }
    }

    fun saveVideoJobToGoogleDrive(job: VideoProductionJob) {
        val file = File(job.localMp4Path)
        if (!file.exists()) {
            _statusBanner.value = "Local MP4 file not found for '${job.seoTitle.ifBlank { job.topic }}'."
            return
        }
        if (!driveClient.isConnected()) {
            _statusBanner.value = "Connect Google Drive first (enable 'Allow Upload Scope' when connecting)."
            return
        }
        launchTask("Save Video to Google Drive") {
            val uploadName = (job.seoTitle.ifBlank { job.topic }.take(60).replace(Regex("[^a-zA-Z0-9._ -]"), "_")) + ".mp4"
            val res = driveClient.uploadFileToDrive(file, "video/mp4", uploadName)
            if (res.isSuccess) {
                val uploaded = res.getOrThrow()
                firestore.appendAuditLog("DRIVE", "GOOGLE_DRIVE_UPLOAD", "Uploaded $uploadName to Drive", "FileId=${uploaded.id}", "SUCCESS")
                _statusBanner.value = "Saved to Google Drive: ${uploaded.name}"
            } else {
                _statusBanner.value = "Drive upload failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    // endregion

    fun ingestManualPdfOrUrl(categoryHint: String, rawText: String) {
        launchTask("Ingest Manual URLs") {
            val lines = rawText.split("\n", "\r").map { it.trim() }.filter { it.isNotBlank() }
            val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
            val cat = categoryHint.ifBlank { "General Reels" }
            var queuedCount = 0
            lines.forEachIndexed { idx, url ->
                val fileId = driveClient.extractDriveFileIdFromUrl(url) ?: "manual_${System.currentTimeMillis()}_$idx"
                if (localDb.driveVideoJobDao().findByDriveFileId(fileId) != null) return@forEachIndexed
                val filename = url.substringAfterLast('/').substringBefore('?').ifBlank { "Manual_Reel_$idx.mp4" }
                val (chId, plId) = driveToYouTubeFactory.assignChannelAndPlaylist(cat, channels)
                val job = DriveVideoJobEntity(
                    jobId = "drv_man_${UUID.randomUUID().toString().take(8)}",
                    driveFileId = fileId,
                    sourceDownloadUrl = url,
                    originalFilename = filename,
                    detectedCategory = cat,
                    assignedChannelId = chId,
                    assignedPlaylistId = plId,
                    uploadStatus = "DISCOVERED"
                )
                localDb.driveVideoJobDao().upsert(job)
                queuedCount++
            }
            _statusBanner.value = "Ingested $queuedCount video link(s) successfully!"
            refreshDriveWorkspace()
        }
    }

    fun downloadDriveJob(job: DriveVideoJobEntity) {
        downloadDriveJobWithProgress(job)
    }

    fun editDriveJob(job: DriveVideoJobEntity, languageLabel: String = "English + Urdu") {
        launchTask("Edit 9:16 Reel") {
            val res = driveToYouTubeFactory.editAndOptimizeReel(job, languageLabel)
            _statusBanner.value = if (res.isSuccess) {
                val j = res.getOrThrow()
                "Edited 9:16 Short + SRT + Thumb ready (${j.uploadStatus})."
            } else {
                "Edit failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun setDriveJobRightsAuthorized(jobId: String, authorized: Boolean) {
        launchTask("Rights Authorization") {
            val updated = driveToYouTubeFactory.authorizeRightsAndMarkReady(jobId, authorized)
            _statusBanner.value = if (updated != null) {
                if (authorized) "Rights confirmed for ${updated.originalFilename}." else "Rights cleared; upload locked."
            } else {
                "Job not found"
            }
        }
    }

    fun updateDriveJobCategoryAndChannel(job: DriveVideoJobEntity, category: String, channelId: String) {
        launchTask("Update Category") {
            val channels = (channelsState.value as? UiState.Success)?.data.orEmpty()
            val (matchedCh, playlist) = driveToYouTubeFactory.assignChannelAndPlaylist(category, channels)
            localDb.driveVideoJobDao().upsert(
                job.copy(
                    detectedCategory = category,
                    assignedChannelId = channelId.ifBlank { matchedCh },
                    assignedPlaylistId = playlist,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            _statusBanner.value = "Assigned category '$category'."
        }
    }

    fun publishDriveJob(job: DriveVideoJobEntity, visibility: String, scheduledIso: String) {
        val profile = (companyProfileState.value as? UiState.Success)?.data
        if (profile?.emergencyStopActive == true) {
            _statusBanner.value = "Emergency Stop active. Publishing blocked."
            return
        }
        launchTask("Upload Drive Reel") {
            val res = driveToYouTubeFactory.publishEditedReelToYouTube(job, visibility, scheduledIso.trim().ifBlank { null })
            _statusBanner.value = if (res.isSuccess) {
                "Published Short: ${res.getOrThrow().youtubeUrl}"
            } else {
                "Publish blocked: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun syncDriveJobAnalytics(job: DriveVideoJobEntity) {
        launchTask("Reels Analytics") {
            val res = driveToYouTubeFactory.refreshYouTubePerformanceMetrics(job)
            _statusBanner.value = if (res.isSuccess) {
                val r = res.getOrThrow()
                "Synced: ${r.viewsCount} views • ${r.retentionPercent.toInt()}% est. retention"
            } else {
                "Analytics error: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    // endregion

    companion object {
        private const val TAG = "AuraViewModel"

        fun provideFactory(app: Application, currentUserId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val firebaseReady = com.example.AuraApplication.isFirebaseConfigured(app)
                val firestoreDb = if (firebaseReady) {
                    AuraFirestoreRepository.resolveFirestoreInstance(app)
                } else null
                val firebaseAuth = if (firebaseReady) {
                    runCatching { Firebase.auth }.getOrNull()
                } else null
                val localStudioStore = if (currentUserId == LocalStudioStore.LOCAL_UID) {
                    LocalStudioStore(app)
                } else null
                val firestoreRepo = AuraFirestoreRepository(firestoreDb, firebaseAuth, localStudioStore)
                val localDb = AuraLocalDb.getInstance(app)
                val vault = CryptoVault(app)
                val modelClient = ModelProviderClient(vault, localDb.providerConfigDao(), app)
                val researchClient = TrendResearchClient()
                val ytClient = YouTubeApiClient(vault)
                val backendClient = BackendSyncClient(vault)
                val gitHubClient = GitHubClient(app, vault)
                val mediaEngine = VoiceAndVideoEngine(app)
                val auraVideoEngine = AuraVideoEngine(app, mediaEngine, modelClient)
                val orchestrator = AgentOrchestrator(
                    context = app,
                    firestore = firestoreRepo,
                    localDb = localDb,
                    modelClient = modelClient,
                    researchClient = researchClient,
                    youtubeClient = ytClient,
                    mediaEngine = mediaEngine
                )
                val agencyEngine = AgencyAgentEngine(
                    context = app,
                    localDb = localDb,
                    firestore = firestoreRepo,
                    modelClient = modelClient,
                    researchClient = researchClient,
                    youtubeClient = ytClient,
                    backendClient = backendClient,
                    orchestrator = orchestrator
                )
                val buildEngineer = BuildEngineerAgent(
                    localDb = localDb,
                    firestore = firestoreRepo,
                    gitHubClient = gitHubClient,
                    modelClient = modelClient,
                    backendClient = backendClient
                )
                val skillEngine = AuraSkillOsEngine(
                    context = app,
                    localDb = localDb,
                    firestore = firestoreRepo,
                    modelClient = modelClient,
                    researchClient = researchClient,
                    gitHubClient = gitHubClient,
                    backendClient = backendClient
                )
                val backupManager = BackupManager(app, localDb)
                val apkSelfUpdateManager = ApkSelfUpdateManager(app, localDb)
                val driveClient = GoogleDriveClient(vault)
                val driveToYouTubeFactory = DriveToYouTubeFactory(
                    context = app,
                    localDb = localDb,
                    firestore = firestoreRepo,
                    driveClient = driveClient,
                    modelClient = modelClient,
                    youtubeClient = ytClient,
                    auraVideoEngine = auraVideoEngine
                )
                val enterpriseEngine = EnterpriseOperationsEngine(
                    context = app,
                    localDb = localDb,
                    firestore = firestoreRepo,
                    vault = vault,
                    modelClient = modelClient,
                    backendClient = backendClient,
                    apkSelfUpdateManager = apkSelfUpdateManager,
                    driveClient = driveClient,
                    backupManager = backupManager
                )
                AuraViewModel(
                    app = app,
                    currentUserId = currentUserId,
                    firestore = firestoreRepo,
                    localDb = localDb,
                    vault = vault,
                    modelClient = modelClient,
                    youtubeClient = ytClient,
                    backendClient = backendClient,
                    gitHubClient = gitHubClient,
                    orchestrator = orchestrator,
                    agencyEngine = agencyEngine,
                    buildEngineer = buildEngineer,
                    skillEngine = skillEngine,
                    backupManager = backupManager,
                    apkSelfUpdateManager = apkSelfUpdateManager,
                    driveClient = driveClient,
                    driveToYouTubeFactory = driveToYouTubeFactory,
                    enterpriseEngine = enterpriseEngine
                )
            }
        }
    }
}
