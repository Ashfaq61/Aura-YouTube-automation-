package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AuraAutomationController
import com.example.data.model.UiState
import com.example.ui.AuraViewModel
import com.example.ui.signOutUser
import java.util.Locale

@Composable
fun ScreenAutomationScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val autoStatus by AuraAutomationController.status.collectAsStateWithLifecycle()
    val screenLogs by viewModel.screenLogs.collectAsStateWithLifecycle()
    var targetQuery by remember { mutableStateOf("") }
    var textValue by remember { mutableStateOf("") }
    var pwUrl by remember { mutableStateOf("https://studio.youtube.com") }
    var pwGoal by remember { mutableStateOf("Verify channel studio page title & DOM accessibility tree") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Computer Use & Screen Control",
                subtitle = "Transparent Android AccessibilityService with persistent indicator, OCR/node reader, tap/swipe/input, Pause & Emergency Stop, plus Cloud Playwright.",
                icon = Icons.Filled.TouchApp
            )
        }

        item {
            StudioCard(highlightColor = if (autoStatus.serviceConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Accessibility Service", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        label = if (autoStatus.serviceConnected) "CONNECTED" else "PERMISSION NEEDED",
                        color = if (autoStatus.serviceConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    )
                }
                Text("State: ${autoStatus.currentActionLabel} • Visible UI Nodes: ${autoStatus.detectedNodesCount}", style = MaterialTheme.typography.bodySmall)
                if (autoStatus.lastScreenTextPreview.isNotBlank()) {
                    Text("Live Screen OCR/Nodes: ${autoStatus.lastScreenTextPreview}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { AuraAutomationController.openAccessibilitySettings(context) },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("open_accessibility_settings_button")
                    ) {
                        Text("Accessibility Settings")
                    }
                    OutlinedButton(
                        onClick = {
                            if (autoStatus.paused) AuraAutomationController.resumeAutomation() else AuraAutomationController.pauseAutomation()
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(if (autoStatus.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = null)
                        Text(if (autoStatus.paused) " Resume" else " Pause")
                    }
                    Button(
                        onClick = { AuraAutomationController.emergencyStop() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Filled.StopCircle, contentDescription = "Stop")
                    }
                }

                if (autoStatus.serviceConnected) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { AuraAutomationController.getService()?.readScreenElements() },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Read Screen") }
                        OutlinedButton(
                            onClick = { AuraAutomationController.getService()?.performSwipe("UP") },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Swipe Up") }
                        OutlinedButton(
                            onClick = { AuraAutomationController.getService()?.performSwipe("DOWN") },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) { Text("Swipe Down") }
                    }
                    OutlinedTextField(value = targetQuery, onValueChange = { targetQuery = it }, label = { Text("Input Field Hint") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = textValue, onValueChange = { textValue = it }, label = { Text("Text to Type") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { AuraAutomationController.getService()?.performInputTextByMatch(targetQuery, textValue) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) { Text("Dispatch Type Action") }
                }
            }
        }

        item {
            StudioCard {
                Text("Cloud Browser Agent (Playwright DOM & Screenshot)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = pwUrl, onValueChange = { pwUrl = it }, label = { Text("Target Authorized URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = pwGoal, onValueChange = { pwGoal = it }, label = { Text("Inspection / Workflow Goal") }, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = { viewModel.dispatchCloudPlaywright(pwUrl, pwGoal) },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Execute Verified Browser Step")
                }
            }
        }

        items(screenLogs, key = { it.id }) { log ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${log.actionType} • ${log.targetLabel}", style = MaterialTheme.typography.titleSmall)
                    StatusPill(log.outcome)
                }
                Text(log.details, style = MaterialTheme.typography.bodySmall)
                if (log.screenshotSummary.isNotBlank()) {
                    Text(log.screenshotSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun BudgetManagerScreen(viewModel: AuraViewModel) {
    val profileState by viewModel.companyProfileState.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val profile = (profileState as? UiState.Success)?.data
    var budgetText by remember(profile?.dailyBudgetUsd) { mutableStateOf((profile?.dailyBudgetUsd ?: 10.0).toString()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Budget & Quota Controller",
                subtitle = "Enforce daily spending caps, track per-provider costs & protect YouTube Data API quota.",
                icon = Icons.Filled.AttachMoney
            )
        }
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.secondary) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Daily Cap", String.format(Locale.US, "$%.2f", profile?.dailyBudgetUsd ?: 10.0), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    MetricTile("Spent Today", String.format(Locale.US, "$%.4f", profile?.spentTodayUsd ?: 0.0), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    MetricTile("YT Quota", "${viewModel.youtubeClient.getDailyQuotaUsed()}/10k", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                }
                OutlinedTextField(
                    value = budgetText,
                    onValueChange = { budgetText = it },
                    label = { Text("Max Daily Spend Limit (USD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.updateCompanyGuardrails(
                            companyName = profile?.companyName ?: "AURA Autonomous Media",
                            automationEnabled = profile?.automationEnabled ?: false,
                            dailyVideoLimit = profile?.dailyVideoLimit ?: 2,
                            dailyBudgetUsd = budgetText.toDoubleOrNull() ?: 10.0,
                            publishingMode = profile?.publishingMode ?: "APPROVAL_REQUIRED",
                            preferredHoursCsv = profile?.preferredPublishHours?.joinToString(",") ?: "9,15,20",
                            categoriesCsv = profile?.allowedCategories?.joinToString(",") ?: "Education"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) { Text("Update Daily Spend Limit") }
            }
        }
        items(providers, key = { it.providerId }) { p ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(p.displayName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text(String.format(Locale.US, "$%.4f", p.totalSpendUsd), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
                }
                Text("Requests: ${p.totalRequests} • Units/Tokens: ${p.totalTokensOrUnits}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun ExecutionHistoryScreen(viewModel: AuraViewModel) {
    val logsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val logs = (logsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Immutable Execution & Audit History",
                subtitle = "Every workflow step, API call, upload, budget guard & security event.",
                icon = Icons.Filled.History
            )
        }
        if (logs.isEmpty()) {
            item { EmptyStateCard(Icons.Filled.History, "No Audit Logs Yet", "Run any workflow or agent action to inspect execution history.") }
        }
        items(logs, key = { it.id }) { log ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${log.category} • ${log.actor}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    StatusPill(log.status, if (log.status == "FAILURE" || log.status == "STOPPED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                }
                Text(log.action, style = MaterialTheme.typography.titleSmall)
                if (log.details.isNotBlank()) {
                    Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun SystemDiagnosticsScreen(viewModel: AuraViewModel) {
    val queue by viewModel.localJobQueue.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val backendHealth by viewModel.backendHealth.collectAsStateWithLifecycle()
    val backendJobs by viewModel.backendJobs.collectAsStateWithLifecycle()

    var backendUrl by remember { mutableStateOf(viewModel.backendClient.getConfiguredUrl().ifBlank { "http://10.0.2.2:8787" }) }
    var backendToken by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "System Diagnostics & 24/7 Cloud Backend",
                subtitle = "Hardware capabilities, MediaCodec H.264+AAC, 24/7 Cloud Worker sync & persistent Room job crash recovery.",
                icon = Icons.Filled.HealthAndSafety
            )
        }
        item {
            val diag by com.example.core.FirebaseDiagnostics.state.collectAsStateWithLifecycle()
            val context = LocalContext.current
            StudioCard {
                Text("Device, Firebase & Engine Health", style = MaterialTheme.typography.titleMedium)
                Text("Package ID: ${diag.packageName.ifBlank { context.packageName }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text("FirebaseApp: ${if (diag.firebaseAppInitialized) "INITIALIZED (${diag.firebaseProjectId})" else "NOT INITIALIZED"}", style = MaterialTheme.typography.bodySmall)
                Text("Firebase App Check: ${diag.appCheckMode} • Firestore DB: ${if (diag.firestoreReady) "READY" else "OFFLINE/LOCAL"}", style = MaterialTheme.typography.bodySmall)
                Text("Google Auth Client: ${if (diag.webClientIdConfigured) diag.webClientIdPreview else "Missing default_web_client_id"} • Signed In: ${diag.authSignedIn}", style = MaterialTheme.typography.bodySmall)
                if (diag.lastInitError.isNotBlank()) {
                    Text("Init Note: ${diag.lastInitError}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                }
                Text("Android SDK: ${Build.VERSION.SDK_INT} (${Build.MODEL})", style = MaterialTheme.typography.bodySmall)
                Text("Video Renderer: MediaCodec H.264 + AAC Muxer (On-Device)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                Text("Providers Healthy: ${providers.count { it.lastStatus in setOf("CONNECTED", "BUILT_IN", "LOCAL_READY") }} / ${providers.size}", style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            StudioCard(highlightColor = if (backendHealth.reachable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("24/7 Autonomous Cloud Backend", style = MaterialTheme.typography.titleMedium)
                    StatusPill(backendHealth.status, if (backendHealth.reachable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary)
                }
                Text(backendHealth.message, style = MaterialTheme.typography.bodySmall)
                if (backendHealth.capabilitiesSummary.isNotBlank()) {
                    Text(backendHealth.capabilitiesSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(value = backendUrl, onValueChange = { backendUrl = it }, label = { Text("Cloud Worker URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = backendToken, onValueChange = { backendToken = it }, label = { Text("Bearer Auth Token (Encrypted in Vault)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.saveBackendConfig(backendUrl, backendToken) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text("Save & Connect") }
                    OutlinedButton(
                        onClick = { viewModel.refreshBackendStatus() },
                        modifier = Modifier.height(48.dp)
                    ) { Text("Refresh") }
                }
                if (backendJobs.isNotEmpty()) {
                    Text("Cloud Queue (${backendJobs.size} jobs):", style = MaterialTheme.typography.labelMedium)
                    backendJobs.take(4).forEach { bj ->
                        Text("• ${bj.type} [${bj.status}] step ${bj.step}/${bj.totalSteps} — ${bj.summary.take(60)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        items(queue, key = { it.jobId }) { job ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(job.workflowName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    StatusPill("${job.status} (${job.currentStep}/${job.totalSteps})")
                }
                if (job.lastError.isNotBlank()) {
                    Text(job.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (job.status in setOf("FAILED", "PAUSED", "RUNNING")) {
                    OutlinedButton(
                        onClick = { viewModel.recoverLocalJob(job) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Resume / Recover From Checkpoint (Retry #${job.retryCount + 1})")
                    }
                }
            }
        }
    }
}

@Composable
fun SecurityAndPermissionsScreen(
    viewModel: AuraViewModel,
    isGuestMode: Boolean = false,
    onSignedOut: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
    val profileState by viewModel.companyProfileState.collectAsStateWithLifecycle()
    val profile = (profileState as? UiState.Success)?.data

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.showBanner(if (granted) "Notification permission granted." else "Notification permission denied.")
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { viewModel.exportBackup(it) }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importBackup(it) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Security, Permissions & Backup",
                subtitle = "Owner identity, Keystore vault, emergency stop, SAF backup/restore & least-privilege permissions.",
                icon = Icons.Filled.Security
            )
        }

        item {
            StudioCard {
                Text("Owner Workspace Account", style = MaterialTheme.typography.titleMedium)
                Text("Signed in UID: ${viewModel.currentUserId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(
                    if (isGuestMode) "Mode: Local Guest Studio (Cloud Firestore sync disabled)" else "Email: ${profile?.email ?: "Authenticated"}",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = {
                        signOutUser(
                            credentialManager = credentialManager,
                            scope = scope,
                            context = context,
                            onSignOutComplete = onSignedOut
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button")
                ) {
                    Icon(Icons.Filled.Logout, contentDescription = null)
                    Text(if (isGuestMode) "  Switch to Google Sign-In" else "  Sign Out of Google Workspace")
                }
            }
        }

        item {
            StudioCard {
                Text("Backup & Restore (Storage Access Framework)", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { exportLauncher.launch("aura_ai_backup.json") },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.Backup, contentDescription = null)
                        Text(" Export")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json")) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Restore JSON")
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    OutlinedButton(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Grant Automation Status Notifications")
                    }
                }
            }
        }
    }
}
