package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.ui.AuraViewModel

@Composable
fun GitHubDashboardScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val account by viewModel.gitHubAccount.collectAsStateWithLifecycle()
    val repos by viewModel.gitHubRepos.collectAsStateWithLifecycle()
    val commits by viewModel.gitHubCommits.collectAsStateWithLifecycle()
    val runs by viewModel.gitHubRuns.collectAsStateWithLifecycle()
    val releases by viewModel.gitHubReleases.collectAsStateWithLifecycle()
    val secretsStatus by viewModel.gitHubSigningSecrets.collectAsStateWithLifecycle()
    val selectedLog by viewModel.gitHubSelectedLog.collectAsStateWithLifecycle()
    val verifiedApk by viewModel.lastVerifiedApk.collectAsStateWithLifecycle()
    val diagnosis by viewModel.lastBuildDiagnosis.collectAsStateWithLifecycle()
    val repairHistory by viewModel.buildRepairHistory.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var patInput by remember { mutableStateOf("") }
    var repoInput by remember { mutableStateOf(viewModel.gitHubClient.getRepoFullName()) }
    var branchInput by remember { mutableStateOf(viewModel.gitHubClient.getBranch()) }
    var newRepoName by remember { mutableStateOf("") }
    var newRepoPrivate by remember { mutableStateOf(true) }
    var commitMessage by remember { mutableStateOf("chore(ci): update AURA AI APK build & release workflows") }
    var featureBranch by remember { mutableStateOf("") }
    var releaseTag by remember { mutableStateOf("v7.1.0") }
    var activeTab by remember { mutableStateOf("RUNS") } // RUNS, COMMITS, RELEASES, REPAIRS

    val latestCommit = commits.firstOrNull()
    val latestRelease = releases.firstOrNull()
    val updateAvailable = latestRelease != null &&
        latestRelease.tagName.removePrefix("v") != BuildConfig.VERSION_NAME

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "GitHub CI & APK Delivery",
                subtitle = "Authorized GitHub repo sync, secret-scanned pushes, GitHub Actions APK builds, Build Engineer self-repair & signed releases.",
                icon = Icons.Filled.Code
            )
        }

        // 1. Account, Repo, Signing & Update Status Metrics
        item {
            StudioCard(highlightColor = if (account != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (account != null) "Connected: @${account!!.login}" else "GitHub Account: Disconnected",
                        style = MaterialTheme.typography.titleMedium
                    )
                    StatusPill(
                        label = if (account != null) "AUTHORIZED" else "TOKEN NEEDED",
                        color = if (account != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    )
                }
                Text(
                    "App Version: v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}) • Pkg: ${BuildConfig.APPLICATION_ID}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Latest Commit: ${latestCommit?.shortSha ?: "Not synced"} ${latestCommit?.message?.take(60).orEmpty()}",
                    style = MaterialTheme.typography.bodySmall
                )
                val allSecretsReady = secretsStatus.isNotEmpty() && secretsStatus.values.all { it }
                Text(
                    text = when {
                        secretsStatus.isEmpty() -> "Release Signing: Connect repo to check Actions secrets (ANDROID_KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD)"
                        allSecretsReady -> "Release Signing: Verified Actions secrets configured"
                        else -> "Release Signing Missing: ${secretsStatus.filterValues { !it }.keys.joinToString(", ")}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (allSecretsReady) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                )
                Text(
                    text = if (updateAvailable) "Update Available: ${latestRelease!!.tagName} (tap Releases tab to verify & install)" else "Auto-Update Status: Up to date (OS-confirmed install flow)",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (updateAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2. Connect & Create Repository Card
        item {
            StudioCard {
                Text("1. Connect or Create GitHub Repository", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = patInput,
                    onValueChange = { patInput = it },
                    label = { Text("GitHub Personal Access Token (Encrypted in Vault)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("github_pat_input")
                )
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("Repository (owner/repo)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("github_repo_input")
                )
                OutlinedTextField(
                    value = branchInput,
                    onValueChange = { branchInput = it },
                    label = { Text("Target Branch (e.g. main)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("github_branch_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.connectGitHub(patInput, repoInput, branchInput)
                            patInput = ""
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("connect_github_button")
                    ) {
                        Text("Connect GitHub")
                    }
                    OutlinedButton(
                        onClick = { viewModel.syncGitHubRepository() },
                        enabled = !isBusy && repoInput.contains("/"),
                        modifier = Modifier.height(48.dp).testTag("sync_github_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Text(" Sync")
                    }
                }

                if (repos.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(repos.take(8), key = { it.fullName }) { r ->
                            FilterChip(
                                selected = repoInput == r.fullName,
                                onClick = {
                                    repoInput = r.fullName
                                    branchInput = r.defaultBranch
                                    viewModel.connectGitHub("", r.fullName, r.defaultBranch)
                                },
                                label = { Text(r.fullName) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = newRepoName,
                    onValueChange = { newRepoName = it },
                    label = { Text("Or Create New Repo Name (e.g. aura-ai-youtube-company)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = newRepoPrivate, onCheckedChange = { newRepoPrivate = it })
                        Text("Private Repository", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.createGitHubRepository(newRepoName, "AURA AI Autonomous YouTube Company & APK CI", newRepoPrivate)
                            newRepoName = ""
                        },
                        enabled = !isBusy && newRepoName.isNotBlank(),
                        modifier = Modifier.height(48.dp)
                    ) { Text("Create Repo") }
                }
            }
        }

        // 3. Push, Test, Build APK & Release Actions
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                Text("2. Autonomous Git Push, Tests & APK CI", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = { commitMessage = it },
                    label = { Text("Commit Message") },
                    modifier = Modifier.fillMaxWidth().testTag("github_commit_input")
                )
                OutlinedTextField(
                    value = featureBranch,
                    onValueChange = { featureBranch = it },
                    label = { Text("Optional Feature Branch (leave blank to push target branch)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.pushWorkflowsAndUpdatesToGitHub(commitMessage, featureBranch) },
                        enabled = !isBusy && repoInput.contains("/"),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("push_github_button")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null)
                        Text(" Push Changes")
                    }
                    OutlinedButton(
                        onClick = { viewModel.runBackendTestSuite() },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("run_tests_button")
                    ) {
                        Icon(Icons.Filled.Verified, contentDescription = null)
                        Text(" Run Tests")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.triggerBuildApkWorkflow() },
                        enabled = !isBusy && repoInput.contains("/"),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("build_apk_ci_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Text(" Build APK")
                    }
                    OutlinedTextField(
                        value = releaseTag,
                        onValueChange = { releaseTag = it },
                        label = { Text("Tag") },
                        singleLine = true,
                        modifier = Modifier.weight(0.6f)
                    )
                    OutlinedButton(
                        onClick = { viewModel.triggerReleaseApkWorkflow(releaseTag) },
                        enabled = !isBusy && repoInput.contains("/"),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("create_release_button")
                    ) {
                        Icon(Icons.Filled.NewReleases, contentDescription = null)
                        Text(" Release")
                    }
                }
            }
        }

        // Verified Downloaded APK Panel
        if (verifiedApk != null) {
            val apk = verifiedApk!!
            item {
                StudioCard(highlightColor = MaterialTheme.colorScheme.tertiary) {
                    Text("Verified APK Ready for OS-Confirmed Install", style = MaterialTheme.typography.titleMedium)
                    Text("File: ${apk.file.name} (${apk.sizeBytes / 1024} KB)", style = MaterialTheme.typography.bodySmall)
                    Text("Package ID: ${apk.packageId} • Manifest=${apk.hasAndroidManifest} • Dex=${apk.hasDexClasses}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text("SHA-256: ${apk.sha256}", style = MaterialTheme.typography.labelSmall)
                    Button(
                        onClick = {
                            runCatching {
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk.file)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "application/vnd.android.package-archive")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.onFailure {
                                viewModel.showBanner("Install prompt error: ${it.localizedMessage}")
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("install_verified_apk_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Text("  Open Android Installer Prompt")
                    }
                }
            }
        }

        // Build Engineer Diagnosis / Logs Preview
        if (diagnosis != null || selectedLog.isNotBlank()) {
            item {
                StudioCard(highlightColor = MaterialTheme.colorScheme.error) {
                    Text("Build Engineer Log & Root Cause Analysis", style = MaterialTheme.typography.titleMedium)
                    if (diagnosis != null) {
                        Text(
                            "${diagnosis!!.category} • Retries ${diagnosis!!.retriesUsedForCommit}/3 • ${diagnosis!!.summary}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(diagnosis!!.proposedFix, style = MaterialTheme.typography.bodySmall)
                    }
                    if (selectedLog.isNotBlank()) {
                        Text(selectedLog.takeLast(1400), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Tabs for Runs / Commits / Releases / Repair History
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = activeTab == "RUNS",
                        onClick = { activeTab = "RUNS" },
                        label = { Text("Workflows (${runs.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == "COMMITS",
                        onClick = { activeTab = "COMMITS" },
                        label = { Text("Commits (${commits.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == "RELEASES",
                        onClick = { activeTab = "RELEASES" },
                        label = { Text("Releases (${releases.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = activeTab == "REPAIRS",
                        onClick = { activeTab = "REPAIRS" },
                        label = { Text("Repair Log (${repairHistory.size})") }
                    )
                }
            }
        }

        when (activeTab) {
            "RUNS" -> {
                if (runs.isEmpty()) {
                    item { EmptyStateCard(Icons.Filled.Build, "No Workflow Runs Loaded", "Connect & sync your GitHub repo or trigger Build APK above.") }
                }
                items(runs, key = { it.runId }) { run ->
                    val failed = run.conclusion.equals("failure", true)
                    val succeeded = run.conclusion.equals("success", true)
                    StudioCard(
                        highlightColor = when {
                            succeeded -> MaterialTheme.colorScheme.tertiary
                            failed -> MaterialTheme.colorScheme.error
                            else -> null
                        }
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("#${run.runNumber} ${run.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            StatusPill(
                                label = run.conclusion.ifBlank { run.status }.uppercase(),
                                color = when {
                                    succeeded -> MaterialTheme.colorScheme.tertiary
                                    failed -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                        }
                        Text("Branch: ${run.branch} • Commit: ${run.headSha.take(7)} • ${run.createdAt}", style = MaterialTheme.typography.labelSmall)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.inspectWorkflowRunLogs(run) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Logs") }
                            if (failed) {
                                OutlinedButton(
                                    onClick = { viewModel.diagnoseFailedWorkflowRun(run) },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) { Text("Diagnose") }
                                Button(
                                    onClick = { viewModel.retryFailedWorkflowRun(run) },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) { Text("Retry") }
                            } else if (succeeded) {
                                Button(
                                    onClick = { viewModel.downloadAndVerifyRunApk(run) },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1.4f).height(48.dp)
                                ) { Text("Download & Verify APK") }
                            }
                        }
                    }
                }
            }
            "COMMITS" -> {
                if (commits.isEmpty()) {
                    item { EmptyStateCard(Icons.Filled.Code, "No Commits Loaded", "Sync your repository to inspect remote commit history.") }
                }
                items(commits, key = { it.sha }) { c ->
                    StudioCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(c.shortSha, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text(c.dateIso.take(10), style = MaterialTheme.typography.labelSmall)
                        }
                        Text(c.message, style = MaterialTheme.typography.bodySmall)
                        Text("Author: ${c.authorName} • ${c.htmlUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            "RELEASES" -> {
                if (releases.isEmpty()) {
                    item { EmptyStateCard(Icons.Filled.NewReleases, "No GitHub Releases Yet", "Configure production signing secrets and run Release above.") }
                }
                items(releases, key = { it.releaseId }) { rel ->
                    StudioCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${rel.tagName} • ${rel.name}", style = MaterialTheme.typography.titleMedium)
                            StatusPill(if (rel.apkDownloadUrl.isNotBlank()) "APK ATTACHED" else "NO APK")
                        }
                        if (rel.apkAssetName.isNotBlank()) {
                            Text("Asset: ${rel.apkAssetName} (${rel.apkSizeBytes / 1024} KB)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Text(rel.body.take(240), style = MaterialTheme.typography.bodySmall)
                        if (rel.apkDownloadUrl.isNotBlank()) {
                            Button(
                                onClick = { viewModel.downloadAndVerifyReleaseApk(rel) },
                                enabled = !isBusy,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null)
                                Text("  Download Verified Release APK")
                            }
                        }
                    }
                }
            }
            else -> {
                if (repairHistory.isEmpty()) {
                    item { EmptyStateCard(Icons.Filled.Security, "No Build Repairs Recorded", "Diagnosed CI failures and retry caps appear here.") }
                }
                items(repairHistory, key = { it.recordId }) { rec ->
                    StudioCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Run #${rec.runNumber} • ${rec.errorCategory}", style = MaterialTheme.typography.titleSmall)
                            StatusPill("${rec.status} (${rec.repairAttemptCount}/3)")
                        }
                        Text("${rec.repoFullName} (${rec.commitSha.take(7)})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(rec.diagnosis, style = MaterialTheme.typography.bodySmall)
                        Text(rec.proposedFixSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
