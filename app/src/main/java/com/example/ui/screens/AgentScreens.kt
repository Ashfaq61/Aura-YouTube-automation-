package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.UiState
import com.example.ui.AuraViewModel

@Composable
fun AgentNetworkScreen(viewModel: AuraViewModel) {
    val agencyAgents by viewModel.agencyAgents.collectAsStateWithLifecycle()
    val discoveredExternal by viewModel.discoveredExternalAgents.collectAsStateWithLifecycle()
    val workflow by viewModel.workflowState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf("YOUTUBE") } // YOUTUBE, DEV, MARKETPLACE, IMPORT
    var searchQuery by remember { mutableStateOf("") }
    var selectedAgentId by remember { mutableStateOf("product-trend-researcher") }
    var specialistPrompt by remember { mutableStateOf("") }
    var teamDirective by remember { mutableStateOf("AI Tools & Autonomous Systems 2026") }
    var renderMp4InTeamRun by remember { mutableStateOf(false) }

    var repoInput by remember { mutableStateOf("msitarzewski/agency-agents") }
    var subPathInput by remember { mutableStateOf("research") }

    val selectedAgent = agencyAgents.firstOrNull { it.agentId == selectedAgentId } ?: agencyAgents.firstOrNull()

    val filteredAgents = remember(agencyAgents, selectedTab, searchQuery) {
        val byTab = when (selectedTab) {
            "YOUTUBE" -> agencyAgents.filter { it.teamTag == "YOUTUBE_SPECIALIST" }
            "DEV" -> agencyAgents.filter { it.teamTag == "DEVELOPMENT" }
            else -> agencyAgents
        }
        val q = searchQuery.trim()
        val matching = if (q.isBlank()) byTab else byTab.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.divisionLabel.contains(q, ignoreCase = true) ||
                it.description.contains(q, ignoreCase = true)
        }
        matching.take(60)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Agency Agents Company",
                subtitle = "${agencyAgents.size} MIT-licensed specialists from msitarzewski/agency-agents • Persistent execution, tool permissions & rollback.",
                icon = Icons.Filled.Hub
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedTab == "YOUTUBE",
                        onClick = { selectedTab = "YOUTUBE" },
                        label = { Text("YouTube Team (${agencyAgents.count { it.teamTag == "YOUTUBE_SPECIALIST" }})") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedTab == "DEV",
                        onClick = { selectedTab = "DEV" },
                        label = { Text("Dev Team (${agencyAgents.count { it.teamTag == "DEVELOPMENT" }})") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedTab == "MARKETPLACE",
                        onClick = { selectedTab = "MARKETPLACE" },
                        label = { Text("Marketplace (${agencyAgents.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = selectedTab == "IMPORT",
                        onClick = { selectedTab = "IMPORT" },
                        label = { Text("GitHub Import") }
                    )
                }
            }
        }

        // CEO Multi-Agent Team Orchestration Card
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                Text("CEO Orchestrator & Team Pipelines", style = MaterialTheme.typography.titleMedium)
                Text(workflow.statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = teamDirective,
                    onValueChange = { teamDirective = it },
                    label = { Text("YouTube / Engineering Directive") },
                    modifier = Modifier.fillMaxWidth().testTag("agency_team_directive_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = renderMp4InTeamRun,
                        onCheckedChange = { renderMp4InTeamRun = it }
                    )
                    Text("Also render real H.264 MP4 via Studio Producer", style = MaterialTheme.typography.bodySmall)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.runYouTubeSpecialistTeam(teamDirective, renderMp4InTeamRun) },
                        enabled = !isBusy && teamDirective.isNotBlank(),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("run_youtube_team_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Text(" YouTube 9-Team")
                    }
                    OutlinedButton(
                        onClick = { viewModel.runDevelopmentTeam(teamDirective) },
                        enabled = !isBusy && teamDirective.isNotBlank(),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("run_dev_team_button")
                    ) {
                        Icon(Icons.Filled.Build, contentDescription = null)
                        Text(" Dev 8-Team QA")
                    }
                }
                if (workflow.dailyReport.isNotBlank()) {
                    Text(workflow.dailyReport, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (selectedTab == "IMPORT") {
            item {
                StudioCard(highlightColor = MaterialTheme.colorScheme.secondary) {
                    Text("Discover & Evaluate Live GitHub Agents", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Inspects repository SPDX license & scans Markdown definitions for unsafe shell/DCL patterns before allowing Marketplace import.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        label = { Text("GitHub Repo (owner/repo)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("agency_discover_repo_input")
                    )
                    OutlinedTextField(
                        value = subPathInput,
                        onValueChange = { subPathInput = it },
                        label = { Text("Division / Subfolder (e.g. research, game-development, security)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("agency_discover_path_input")
                    )
                    Button(
                        onClick = { viewModel.discoverAgencyAgentsFromGitHub(repoInput, subPathInput) },
                        enabled = !isBusy && repoInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("discover_github_agents_button")
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                        Text("  Fetch & Evaluate GitHub Agents")
                    }
                }
            }

            items(discoveredExternal, key = { it.agentId }) { cand ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cand.name, style = MaterialTheme.typography.titleMedium)
                            Text("${cand.division} • ${cand.attribution}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        StatusPill(
                            label = if (cand.securityPassed) "SAFE (${cand.license})" else "BLOCKED",
                            color = if (cand.securityPassed) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                        )
                    }
                    Text(cand.description, style = MaterialTheme.typography.bodySmall)
                    Text(cand.evaluationReport, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = { viewModel.importDiscoveredAgencyAgent(cand) },
                        enabled = !isBusy && cand.securityPassed,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null)
                        Text("  Import into AURA Marketplace")
                    }
                }
            }
        } else {
            // Selected Specialist Runner Card
            if (selectedAgent != null) {
                item {
                    StudioCard(highlightColor = MaterialTheme.colorScheme.tertiary) {
                        Text("Run Specialist: ${selectedAgent.name}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${selectedAgent.divisionLabel} • v${selectedAgent.version} • Tools: ${selectedAgent.allowedToolsCsv}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = specialistPrompt,
                            onValueChange = { specialistPrompt = it },
                            label = { Text("Specialist Task Input") },
                            modifier = Modifier.fillMaxWidth().testTag("specialist_prompt_input")
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    viewModel.runSpecialistAgent(selectedAgent.agentId, specialistPrompt)
                                    specialistPrompt = ""
                                },
                                enabled = !isBusy && specialistPrompt.isNotBlank(),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("run_specialist_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                Text(" Run Local")
                            }
                            OutlinedButton(
                                onClick = {
                                    viewModel.dispatchAgencyAgentToCloudWorker(selectedAgent.agentId, specialistPrompt)
                                    specialistPrompt = ""
                                },
                                enabled = !isBusy && specialistPrompt.isNotBlank(),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.CloudUpload, contentDescription = null)
                                Text(" 24/7 Cloud")
                            }
                        }
                    }
                }
            }

            if (selectedTab == "MARKETPLACE") {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search all ${agencyAgents.size} catalog specialists (division or name)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("agency_search_input")
                    )
                }
            }

            items(filteredAgents, key = { it.agentId }) { agent ->
                var toolsEdit by remember(agent.agentId, agent.allowedToolsCsv) { mutableStateOf(agent.allowedToolsCsv) }
                var enabledEdit by remember(agent.agentId, agent.enabled) { mutableStateOf(agent.enabled) }
                var showPermissions by remember(agent.agentId) { mutableStateOf(false) }

                StudioCard(highlightColor = if (selectedAgentId == agent.agentId) MaterialTheme.colorScheme.primary else null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(agent.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${agent.divisionLabel} • ${agent.teamTag} • v${agent.version} • Runs: ${agent.totalRuns}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = enabledEdit,
                            onCheckedChange = {
                                enabledEdit = it
                                viewModel.updateAgencyAgentPermissions(
                                    agent.agentId, it, toolsEdit, agent.maxActionsPerRun, agent.maxDailyBudgetUsd
                                )
                            }
                        )
                    }

                    Text(agent.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(agent.license, MaterialTheme.colorScheme.tertiary)
                        StatusPill("Max ${agent.maxActionsPerRun} tools / $${agent.maxDailyBudgetUsd}")
                        StatusPill(agent.lastRunStatus)
                    }
                    Text(
                        "Attribution: ${agent.attribution}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (agent.lastOutputSummary.isNotBlank()) {
                        Text("Last Output: ${agent.lastOutputSummary.take(220)}", style = MaterialTheme.typography.bodySmall)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { selectedAgentId = agent.agentId },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text(if (selectedAgentId == agent.agentId) "Selected" else "Select")
                        }
                        OutlinedButton(
                            onClick = { showPermissions = !showPermissions },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text(if (showPermissions) "Hide Perms" else "Permissions")
                        }
                        OutlinedButton(
                            onClick = { viewModel.rollbackAgencyAgent(agent.agentId) },
                            enabled = !isBusy && agent.previousVersionJson.isNotBlank(),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Filled.History, contentDescription = "Rollback Agent Version")
                        }
                    }

                    if (showPermissions) {
                        OutlinedTextField(
                            value = toolsEdit,
                            onValueChange = { toolsEdit = it },
                            label = { Text("Allowed Tools CSV (least-privilege)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.updateAgencyAgentPermissions(
                                    agent.agentId, enabledEdit, toolsEdit, agent.maxActionsPerRun, agent.maxDailyBudgetUsd
                                )
                            },
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Save Permissions & Bump Version")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AgentConversationsScreen(viewModel: AuraViewModel) {
    val messagesState by viewModel.agentMessagesState.collectAsStateWithLifecycle()
    val a2aLogs by viewModel.agentConversationLogs.collectAsStateWithLifecycle()
    val sharedMemory by viewModel.sharedMemoryEntries.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var chatInput by remember { mutableStateOf("") }
    var activeSubView by remember { mutableStateOf("A2A") } // A2A or MEMORY
    var memKey by remember { mutableStateOf("") }
    var memValue by remember { mutableStateOf("") }
    var memReadRoles by remember { mutableStateOf("YOUTUBE_SPECIALIST,DEVELOPMENT,agents-orchestrator") }

    val cloudMessages = (messagesState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "A2A History & Shared Memory",
                subtitle = "Complete inter-agent delegations, deliverables, errors & controlled-access Shared Memory ACLs.",
                icon = Icons.Filled.Chat
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_aura_agent_emblem),
                        contentDescription = "AURA Assistant",
                        modifier = Modifier.size(40.dp).clip(CircleShape)
                    )
                    Text("Ask AURA AI / CEO Agent", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedTextField(
                    value = chatInput,
                    onValueChange = { chatInput = it },
                    label = { Text("Instruct AURA CEO") },
                    modifier = Modifier.fillMaxWidth().testTag("aura_chat_input")
                )
                Button(
                    onClick = {
                        viewModel.sendAuraChatMessage(chatInput)
                        chatInput = ""
                    },
                    enabled = !isBusy && chatInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("aura_chat_send_button")
                ) {
                    Icon(Icons.Filled.Send, contentDescription = null)
                    Text("  Send to AURA CEO")
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = activeSubView == "A2A",
                    onClick = { activeSubView = "A2A" },
                    label = { Text("A2A Logs (${a2aLogs.size + cloudMessages.size})") }
                )
                FilterChip(
                    selected = activeSubView == "MEMORY",
                    onClick = { activeSubView = "MEMORY" },
                    label = { Text("Shared Memory (${sharedMemory.size})") }
                )
            }
        }

        if (activeSubView == "MEMORY") {
            item {
                StudioCard(highlightColor = MaterialTheme.colorScheme.secondary) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text("Write Controlled Shared Memory", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedTextField(
                        value = memKey,
                        onValueChange = { memKey = it },
                        label = { Text("Memory Key (e.g. q3_channel_focus)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("shared_mem_key_input")
                    )
                    OutlinedTextField(
                        value = memValue,
                        onValueChange = { memValue = it },
                        label = { Text("Memory Value / Guideline") },
                        modifier = Modifier.fillMaxWidth().testTag("shared_mem_value_input")
                    )
                    OutlinedTextField(
                        value = memReadRoles,
                        onValueChange = { memReadRoles = it },
                        label = { Text("Read ACL Roles (* or CSV)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.writeOwnerSharedMemory(memKey, "strategy", memValue, memReadRoles, "OWNER,agents-orchestrator")
                            memKey = ""
                            memValue = ""
                        },
                        enabled = !isBusy && memKey.isNotBlank() && memValue.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_shared_mem_button")
                    ) {
                        Text("Save Shared Memory Entry")
                    }
                }
            }

            items(sharedMemory, key = { it.memoryKey }) { entry ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${entry.namespace}/${entry.memoryKey}", style = MaterialTheme.typography.titleSmall)
                        StatusPill("v${entry.version}")
                    }
                    Text(entry.value, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Owner: ${entry.ownerAgentId} • Read ACL: ${entry.readRolesCsv} • Write ACL: ${entry.writeRolesCsv}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            if (a2aLogs.isEmpty() && cloudMessages.isEmpty()) {
                item {
                    EmptyStateCard(Icons.Filled.Chat, "No Agent History Yet", "Run a specialist or team pipeline in Agency Network to inspect live A2A logs.")
                }
            }

            items(a2aLogs, key = { "local_${it.id}" }) { log ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${log.fromAgentId} → ${log.toAgentId}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        StatusPill(
                            label = "${log.taskType} • ${log.status}",
                            color = if (log.status == "FAILED" || log.status == "DENIED" || log.status == "BLOCKED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Text(log.message, style = MaterialTheme.typography.bodySmall)
                    if (log.deliverableSummary.isNotBlank()) {
                        Text("Deliverable: ${log.deliverableSummary.take(350)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (log.errorDetails.isNotBlank()) {
                        Text("Error: ${log.errorDetails}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            items(cloudMessages, key = { "cloud_${it.id}" }) { msg ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${msg.fromAgent} → ${msg.toAgent}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        StatusPill(msg.decisionType)
                    }
                    Text(msg.content, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
