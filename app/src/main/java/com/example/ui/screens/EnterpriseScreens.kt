package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.AuraViewModel

@Composable
fun EnterpriseControlScreen(viewModel: AuraViewModel) {
    val a2aMessages by viewModel.a2aMessages.collectAsStateWithLifecycle()
    val schedules by viewModel.globalSchedules.collectAsStateWithLifecycle()
    val apkUpdates by viewModel.apkUpdates.collectAsStateWithLifecycle()
    val cloudUpdateHistoryState by viewModel.updateHistoryState.collectAsStateWithLifecycle()
    val cloudUpdateHistory = (cloudUpdateHistoryState as? UiState.Success)?.data.orEmpty()
    val featureRequestsState by viewModel.featureRequestsState.collectAsStateWithLifecycle()
    val featureRequests = (featureRequestsState as? UiState.Success)?.data.orEmpty()
    val businessOps by viewModel.businessOps.collectAsStateWithLifecycle()
    val devices by viewModel.syncedDevices.collectAsStateWithLifecycle()
    val acceptanceList by viewModel.featureAcceptance.collectAsStateWithLifecycle()
    val lastRecovery by viewModel.lastRecoveryReport.collectAsStateWithLifecycle()
    val backendHealth by viewModel.backendHealth.collectAsStateWithLifecycle()
    val lastApk by viewModel.lastVerifiedApk.collectAsStateWithLifecycle()
    val skills by viewModel.skillsCatalog.collectAsStateWithLifecycle()
    val agents by viewModel.agencyAgents.collectAsStateWithLifecycle()
    val profileState by viewModel.companyProfileState.collectAsStateWithLifecycle()
    val profile = (profileState as? UiState.Success)?.data

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Ops & Devices", "A2A & Business", "Recovery, APK & Gate")

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("enterprise_tab_$idx")
                )
            }
        }

        when (selectedTab) {
            0 -> {
                var newSchedName by remember { mutableStateOf("") }
                var newSchedCron by remember { mutableStateOf("0 */6 * * *") }
                var selectedPriority by remember { mutableStateOf("HIGH") }
                var deviceLabel by remember { mutableStateOf("Owner Android Studio Phone") }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ScreenSectionHeader(
                            title = "M46, M53, M55, M57 Control",
                            subtitle = "Unified monitoring, priority scheduler, 24/7 cloud brain, and multi-device sync",
                            icon = Icons.Filled.CloudDone
                        )
                    }
                    item {
                        StudioCard {
                            Text("Central Monitoring Snapshot (M55)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricTile("Agents", "${agents.size}", modifier = Modifier.weight(1f))
                                MetricTile("Skills", "${skills.count { it.enabled }}/${skills.size}", modifier = Modifier.weight(1f))
                                MetricTile("Devices", "${devices.count { !it.revoked }}", modifier = Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusPill(
                                    label = if (backendHealth.reachable) "CLOUD 24/7 ONLINE" else "LOCAL MODE (${backendHealth.status})",
                                    color = if (backendHealth.reachable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                                )
                                StatusPill(
                                    label = if (profile?.emergencyStopActive == true) "E-STOP ACTIVE" else "AUTONOMY READY",
                                    color = if (profile?.emergencyStopActive == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }

                    item {
                        StudioCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Global Task Scheduler (M53)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.runGlobalSchedulerCycle(forceRunAll = false) },
                                    modifier = Modifier.weight(1f).testTag("run_priority_scheduler_btn")
                                ) {
                                    Text("Run Due Cycle")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.runGlobalSchedulerCycle(forceRunAll = true) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Force Run All")
                                }
                            }
                            OutlinedTextField(
                                value = newSchedName,
                                onValueChange = { newSchedName = it },
                                label = { Text("Schedule Task Name") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newSchedCron,
                                onValueChange = { newSchedCron = it },
                                label = { Text("Cron Expression") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("HIGH", "NORMAL", "LOW").forEach { pr ->
                                    FilterChip(
                                        selected = selectedPriority == pr,
                                        onClick = { selectedPriority = pr },
                                        label = { Text(pr) }
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (newSchedName.isNotBlank()) {
                                        viewModel.saveGlobalSchedule(newSchedName, "RESEARCH", selectedPriority, newSchedCron, true)
                                        newSchedName = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save Deduplicated Schedule")
                            }
                        }
                    }

                    items(schedules, key = { it.scheduleId }) { s ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${s.category} • Cron: ${s.cronExpression} • Runs: ${s.runsCount}", style = MaterialTheme.typography.bodySmall)
                                }
                                StatusPill(
                                    label = s.priority,
                                    color = if (s.priority == "HIGH") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    item {
                        StudioCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Devices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Multi-Device Synchronization (M57)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedTextField(
                                value = deviceLabel,
                                onValueChange = { deviceLabel = it },
                                label = { Text("Device Label") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { viewModel.registerThisDevice(deviceLabel) },
                                modifier = Modifier.fillMaxWidth().testTag("register_device_btn")
                            ) {
                                Text("Register & Sync Current Device")
                            }
                        }
                    }

                    items(devices, key = { it.deviceId }) { d ->
                        StudioCard(highlightColor = if (d.revoked) MaterialTheme.colorScheme.error else null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(d.deviceName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${d.platform} • v${d.stateVersion} • Token=${d.tokenFingerprint}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (d.revoked) {
                                    StatusPill("REVOKED", MaterialTheme.colorScheme.error)
                                } else {
                                    OutlinedButton(onClick = { viewModel.revokeSyncedDevice(d.deviceId) }) {
                                        Text("Revoke")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                var discussionTopic by remember { mutableStateOf("Scale Urdu & English AI Shorts with zero copyright risk") }
                var protocol by remember { mutableStateOf("A2A/1.0") }
                var bizTitle by remember { mutableStateOf("") }
                var bizSummary by remember { mutableStateOf("") }
                var bizRev by remember { mutableStateOf("250") }
                var bizCost by remember { mutableStateOf("25") }
                var bizFinancial by remember { mutableStateOf(true) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ScreenSectionHeader(
                            title = "A2A Network & Business Ops",
                            subtitle = "Module 47 structured agent consensus & Module 56 approval-gated business operations",
                            icon = Icons.Filled.BusinessCenter
                        )
                    }

                    item {
                        StudioCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Global Agent Communication Network (M47)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedTextField(
                                value = discussionTopic,
                                onValueChange = { discussionTopic = it },
                                label = { Text("Agent Collaboration Topic") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("A2A/1.0", "MCP/1.0", "AGNTCY/1.0").forEach { proto ->
                                    FilterChip(
                                        selected = protocol == proto,
                                        onClick = { protocol = proto },
                                        label = { Text(proto) }
                                    )
                                }
                            }
                            Button(
                                onClick = { viewModel.runA2ADiscussion(discussionTopic, protocol) },
                                modifier = Modifier.fillMaxWidth().testTag("run_a2a_discussion_btn")
                            ) {
                                Text("Convene Multi-Agent Consensus")
                            }
                        }
                    }

                    items(a2aMessages.take(9), key = { it.messageId }) { msg ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${msg.fromAgentId} -> ${msg.toAgentId}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                StatusPill("${msg.protocol} • ${msg.messageType}")
                            }
                            Text(msg.topic, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(msg.content, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    item {
                        StudioCard(highlightColor = MaterialTheme.colorScheme.tertiary) {
                            Text("Autonomous Business Operations (M56)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Strict Guardrail: No financial commitment, billing, or paid spend executes without explicit owner confirmation. No guaranteed income claims.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = bizTitle,
                                onValueChange = { bizTitle = it },
                                label = { Text("Proposal / SaaS / Sponsor Draft Title") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = bizSummary,
                                onValueChange = { bizSummary = it },
                                label = { Text("Deliverables & Scope") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = bizRev,
                                    onValueChange = { bizRev = it },
                                    label = { Text("Est. Value ($)") },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = bizCost,
                                    onValueChange = { bizCost = it },
                                    label = { Text("Est. Cost ($)") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = bizFinancial, onCheckedChange = { bizFinancial = it })
                                Text("Requires Financial Commitment / Paid Spend", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(
                                onClick = {
                                    if (bizTitle.isNotBlank()) {
                                        viewModel.createBusinessProposal(
                                            "FREELANCE_PROPOSAL",
                                            bizTitle,
                                            bizSummary.ifBlank { "AI workflow automation proposal" },
                                            bizRev.toDoubleOrNull() ?: 0.0,
                                            bizCost.toDoubleOrNull() ?: 0.0,
                                            bizFinancial
                                        )
                                        bizTitle = ""
                                        bizSummary = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("create_business_proposal_btn")
                            ) {
                                Text("Draft Business Proposal")
                            }
                        }
                    }

                    items(businessOps, key = { it.itemId }) { op ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(op.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(op.status, if (op.status == "EXECUTED") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                            }
                            Text(op.summary, style = MaterialTheme.typography.bodySmall)
                            Text("Projected Value: $${op.projectedRevenueUsd} • Est. Cost: $${op.estimatedCostUsd}", style = MaterialTheme.typography.labelSmall)
                            if (op.status != "EXECUTED") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.executeBusinessOp(op.itemId, ownerApproved = false) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Test Gate (No Approval)")
                                    }
                                    Button(
                                        onClick = { viewModel.executeBusinessOp(op.itemId, ownerApproved = true) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Approve & Execute")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ScreenSectionHeader(
                            title = "Recovery, APK & Production Gate",
                            subtitle = "Module 54 self-healing, Module 50 APK self-update, and Final Production Acceptance Gate",
                            icon = Icons.Filled.VerifiedUser
                        )
                    }

                    item {
                        StudioCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Disaster Recovery & Self-Healing (M54)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                onClick = { viewModel.runSelfHealingRecovery() },
                                modifier = Modifier.fillMaxWidth().testTag("run_self_heal_btn")
                            ) {
                                Text("Diagnose, Recover Checkpoints & Save Backup")
                            }
                            if (lastRecovery.isNotBlank()) {
                                Text(lastRecovery, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    item {
                        StudioCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Production APK Self-Update Engine (M50)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "Preserves package ID & signing cert, creates automatic pre-update backup, verifies SHA-256 + versionCode increase, and launches Android installer prompt (never silent install).",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                if (lastApk != null) "Verified Candidate Ready: ${lastApk!!.file.name} (${lastApk!!.packageId})"
                                else "Download a GitHub CI APK or Release APK in GitHub CI tab first.",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Button(
                                onClick = { viewModel.verifyAndLaunchLastApkUpdate() },
                                enabled = lastApk != null,
                                modifier = Modifier.fillMaxWidth().testTag("launch_apk_self_update_btn")
                            ) {
                                Text("Verify Cert, Backup & Open Android Installer")
                            }
                        }
                    }

                    items(apkUpdates.take(6), key = { it.updateId }) { rec ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${rec.packageId} (vCode ${rec.versionCode})", style = MaterialTheme.typography.titleSmall)
                                StatusPill(rec.status)
                            }
                            Text(rec.notes, style = MaterialTheme.typography.bodySmall)
                            if (rec.status != "ROLLED_BACK") {
                                OutlinedButton(onClick = { viewModel.flagApkRollback(rec) }) {
                                    Text("Flag Rollback")
                                }
                            }
                        }
                    }

                    if (cloudUpdateHistory.isNotEmpty()) {
                        item {
                            StudioCard {
                                Text("Synced Cloud Update History (${cloudUpdateHistory.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                cloudUpdateHistory.take(5).forEach { rec ->
                                    Text(
                                        "• ${rec.versionTag} (${rec.status}) — SHA256=${rec.apkSha256.take(12).ifBlank { "n/a" }}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }

                    item {
                        var reqTitle by remember { mutableStateOf("") }
                        var reqDesc by remember { mutableStateOf("") }
                        var reqPriority by remember { mutableStateOf("MEDIUM") }
                        StudioCard {
                            Text("Feature Requests & Synced Roadmap (${featureRequests.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(
                                value = reqTitle,
                                onValueChange = { reqTitle = it },
                                label = { Text("Feature Title") },
                                modifier = Modifier.fillMaxWidth().testTag("feature_request_title_input")
                            )
                            OutlinedTextField(
                                value = reqDesc,
                                onValueChange = { reqDesc = it },
                                label = { Text("Details & Expected Outcome") },
                                modifier = Modifier.fillMaxWidth().testTag("feature_request_desc_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("HIGH", "MEDIUM", "LOW").forEach { prio ->
                                    FilterChip(
                                        selected = reqPriority == prio,
                                        onClick = { reqPriority = prio },
                                        label = { Text(prio) }
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    viewModel.submitFeatureRequest(reqTitle, reqDesc, "AUTOMATION", reqPriority)
                                    reqTitle = ""
                                    reqDesc = ""
                                },
                                enabled = reqTitle.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().testTag("submit_feature_request_btn")
                            ) {
                                Text("Submit Feature Request")
                            }
                        }
                    }

                    items(featureRequests.take(8), key = { it.id.ifBlank { it.featureKey } }) { req ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(req.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill("${req.priority} • ${req.status}")
                            }
                            if (req.description.isNotBlank()) {
                                Text(req.description, style = MaterialTheme.typography.bodySmall)
                            }
                            if (req.status == "REQUESTED") {
                                OutlinedButton(
                                    onClick = { viewModel.updateFeatureRequestStatus(req, "PLANNED") },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Move to PLANNED")
                                }
                            }
                        }
                    }

                    item {
                        StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Final Production Acceptance Gate", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "Modules cannot become ACTIVE unless automated/runtime verification testStatus == PASSED.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { viewModel.runAcceptanceVerificationProbe() },
                                modifier = Modifier.fillMaxWidth().testTag("run_acceptance_probe_btn")
                            ) {
                                Text("Run Live Acceptance Verification Probe")
                            }
                        }
                    }

                    items(acceptanceList, key = { it.featureKey }) { item ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${item.moduleRange} • ${item.featureName}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("Tests: ${item.testStatus} • Deps: ${item.dependenciesCsv}", style = MaterialTheme.typography.bodySmall)
                                    if (item.knownLimitations.isNotBlank()) {
                                        Text("Note: ${item.knownLimitations}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                StatusPill(
                                    label = item.status,
                                    color = if (item.status == "ACTIVE") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                                )
                            }
                            if (item.status != "ACTIVE") {
                                Spacer(modifier = Modifier.height(4.dp))
                                OutlinedButton(
                                    onClick = { viewModel.attemptActivateFeature(item.featureKey) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.outlinedButtonColors()
                                ) {
                                    Text("Attempt Gate Activation")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
