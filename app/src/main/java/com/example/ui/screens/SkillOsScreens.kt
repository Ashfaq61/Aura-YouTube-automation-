package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.skills.AuraSkillOsEngine
import com.example.ui.AuraViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkillOsDashboardScreen(viewModel: AuraViewModel) {
    val skills by viewModel.skillsCatalog.collectAsStateWithLifecycle()
    val discovered by viewModel.discoveredSkills.collectAsStateWithLifecycle()
    val workflows by viewModel.skillWorkflows.collectAsStateWithLifecycle()
    val agentProfiles by viewModel.agentSkillProfiles.collectAsStateWithLifecycle()
    val benchmarks by viewModel.skillBenchmarkLogs.collectAsStateWithLifecycle()
    val knowledgeNodes by viewModel.knowledgeGraphNodes.collectAsStateWithLifecycle()
    val searchNodes by viewModel.knowledgeSearchResults.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetryMetrics.collectAsStateWithLifecycle()
    val glossary by viewModel.localizationGlossary.collectAsStateWithLifecycle()
    val securityFindings by viewModel.securityAuditFindings.collectAsStateWithLifecycle()
    val lastOutput by viewModel.lastSkillOutput.collectAsStateWithLifecycle()
    val lastQaReport by viewModel.lastQaReport.collectAsStateWithLifecycle()
    val lastWorkflowExport by viewModel.lastWorkflowExport.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Marketplace", "Creator & QA", "Workflows", "Memory & Ops")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 960.dp)
    ) {
        PrimaryScrollableTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("skill_os_tab_$index")
                )
            }
        }

        when (selectedTab) {
            0 -> MarketplaceAndDiscoveryTab(
                skills = skills,
                discovered = discovered,
                lastOutput = lastOutput,
                onDiscover = { viewModel.discoverSkills(it) },
                onInstallCandidate = { viewModel.installDiscoveredCandidate(it) },
                onToggleSkill = { id, en -> viewModel.toggleSkillEnabled(id, en) },
                onInstallSkill = { viewModel.installVerifiedSkill(it) },
                onUpgradeSkill = { viewModel.upgradeSkill(it) },
                onRollbackSkill = { viewModel.rollbackSkill(it) },
                onExecuteSkill = { id, inp -> viewModel.executeSkill(id, inp) }
            )
            1 -> CreatorAndBenchmarksTab(
                benchmarks = benchmarks,
                agentProfilesCount = agentProfiles.size,
                lastQaReport = lastQaReport,
                onCreateSkill = { name, cat, desc, runtime, lic, perms, code, tests, agents, auto ->
                    viewModel.createAndTestCustomSkill(name, cat, desc, runtime, lic, perms, code, tests, agents, auto)
                },
                onRunBenchmark = { agentId, prompt, simMissing ->
                    viewModel.runAgentBenchmark(agentId, prompt, simMissing)
                },
                onAutoSyncAgents = { viewModel.autoSyncAgentSkills() },
                onRunQaCycle = { viewModel.runQaImprovementLoop(it) }
            )
            2 -> WorkflowComposerTab(
                workflows = workflows,
                lastWorkflowExport = lastWorkflowExport,
                onCompose = { n, obj, mode, cron, reqApp ->
                    viewModel.composeWorkflow(n, obj, mode, cron, reqApp)
                },
                onRun = { id, approved -> viewModel.runWorkflow(id, approved) },
                onDuplicate = { viewModel.duplicateWorkflow(it) },
                onExport = { viewModel.exportWorkflow(it) }
            )
            3 -> MemoryLocaleResourcesTab(
                knowledgeNodes = if (searchNodes.isNotEmpty()) searchNodes else knowledgeNodes,
                telemetry = telemetry,
                glossary = glossary,
                securityFindings = securityFindings,
                onRefreshTelemetry = { viewModel.refreshResourceTelemetry() },
                onRunSecurityAudit = { viewModel.runSecurityAudit() },
                onSearchKnowledge = { viewModel.searchKnowledgeGraph(it) },
                onAddKnowledge = { t, c, body, cit -> viewModel.addKnowledgeNode(t, c, body, cit) },
                onDeleteKnowledge = { viewModel.deleteKnowledgeNode(it) },
                onAddGlossary = { src, lang, tr, pron -> viewModel.addLocalizationTerm(src, lang, tr, pron) }
            )
        }
    }
}

@Composable
private fun MarketplaceAndDiscoveryTab(
    skills: List<com.example.data.local.SkillEntity>,
    discovered: List<com.example.skills.DiscoveredSkillCandidate>,
    lastOutput: String,
    onDiscover: (String) -> Unit,
    onInstallCandidate: (com.example.skills.DiscoveredSkillCandidate) -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onInstallSkill: (String) -> Unit,
    onUpgradeSkill: (String) -> Unit,
    onRollbackSkill: (String) -> Unit,
    onExecuteSkill: (String, String) -> Unit
) {
    var discoveryQuery by remember { mutableStateOf("youtube automation mcp") }
    var selectedCategory by remember { mutableStateOf("All") }
    var runInputText by remember { mutableStateOf("AI Shorts monetization strategy") }

    val filtered = remember(skills, selectedCategory) {
        if (selectedCategory == "All") skills else skills.filter { it.category == selectedCategory }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Universal Skill OS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "${skills.count { it.installed && it.enabled }} active / ${skills.size} verified across 19 categories",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Filled.Extension, contentDescription = "Skill OS", tint = MaterialTheme.colorScheme.primary)
                    }

                    OutlinedTextField(
                        value = discoveryQuery,
                        onValueChange = { discoveryQuery = it },
                        label = { Text("Discover GitHub / Hugging Face / MCP Skills") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("skill_discovery_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onDiscover(discoveryQuery) },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("discover_skills_button")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Discover")
                            Spacer(Modifier.padding(4.dp))
                            Text("Discover & Scan")
                        }
                        OutlinedTextField(
                            value = runInputText,
                            onValueChange = { runInputText = it },
                            label = { Text("Run Input") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (lastOutput.isNotBlank()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Last Skill Execution Output", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(lastOutput, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        if (discovered.isNotEmpty()) {
            item {
                Text("Discovered External Candidates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            items(discovered, key = { it.candidateId }) { cand ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${cand.name} (${cand.sourcePlatform})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            AssistChip(
                                onClick = {},
                                label = { Text(if (cand.isDuplicate) "Duplicate" else "${(cand.compatibilityScore * 100).toInt()}% Fit") }
                            )
                        }
                        Text(cand.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "License: ${cand.license} • ${cand.securitySummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Button(
                            onClick = { onInstallCandidate(cand) },
                            enabled = !cand.isDuplicate,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = "Verify and Install")
                            Spacer(Modifier.padding(4.dp))
                            Text(if (cand.isDuplicate) "Already Installed" else "Verify, Test & Install")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == "All",
                    onClick = { selectedCategory = "All" },
                    label = { Text("All (${skills.size})") }
                )
                AuraSkillOsEngine.SKILL_CATEGORIES.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }
        }

        items(filtered, key = { it.skillId }) { skill ->
            Card(modifier = Modifier.fillMaxWidth().testTag("skill_card_${skill.skillId}")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(skill.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${skill.category} • v${skill.version} • ${skill.runtimeType} • ${skill.license}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Switch(
                            checked = skill.enabled,
                            onCheckedChange = { onToggleSkill(skill.skillId, it) },
                            modifier = Modifier.testTag("toggle_skill_${skill.skillId}")
                        )
                    }
                    Text(skill.description, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Permissions: ${skill.permissionsCsv} | Uses: ${skill.usageCount} (OK ${skill.successCount}) | Security: ${skill.securityStatus}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!skill.installed) {
                            Button(
                                onClick = { onInstallSkill(skill.skillId) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) { Text("Install") }
                        } else {
                            Button(
                                onClick = { onExecuteSkill(skill.skillId, runInputText) },
                                enabled = skill.enabled,
                                modifier = Modifier.minimumInteractiveComponentSize().testTag("run_skill_${skill.skillId}")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Execute Skill")
                                Spacer(Modifier.padding(2.dp))
                                Text("Execute")
                            }
                        }
                        OutlinedButton(
                            onClick = { onUpgradeSkill(skill.skillId) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Filled.Upgrade, contentDescription = "Upgrade")
                            Spacer(Modifier.padding(2.dp))
                            Text("Upgrade")
                        }
                        if (skill.previousSnapshotJson.isNotBlank()) {
                            OutlinedButton(
                                onClick = { onRollbackSkill(skill.skillId) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Filled.History, contentDescription = "Rollback")
                                Spacer(Modifier.padding(2.dp))
                                Text("Rollback")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatorAndBenchmarksTab(
    benchmarks: List<com.example.data.local.SkillBenchmarkLogEntity>,
    agentProfilesCount: Int,
    lastQaReport: String,
    onCreateSkill: (String, String, String, String, String, String, String, String, String, Boolean) -> Unit,
    onRunBenchmark: (String, String, Boolean) -> Unit,
    onAutoSyncAgents: () -> Unit,
    onRunQaCycle: (String) -> Unit
) {
    var name by remember { mutableStateOf("Revenue Margin Analyzer") }
    var category by remember { mutableStateOf("Business") }
    var description by remember { mutableStateOf("Computes net campaign margin after production costs.") }
    var implCode by remember { mutableStateOf("fun calcMargin(rev: Double, cost: Double): Double { return rev - cost }") }
    var testCode by remember { mutableStateOf("assertEquals(60.0, calcMargin(100.0, 40.0))") }
    var license by remember { mutableStateOf("MIT") }
    var autoInstall by remember { mutableStateOf(true) }

    var benchAgentId by remember { mutableStateOf("engineering-ai-engineer") }
    var benchTask by remember { mutableStateOf("Synthesize weekly trend comparison CSV") }
    var simulateMissing by remember { mutableStateOf(true) }
    var qaTarget by remember { mutableStateOf("YouTube Video Production & Skill Safety") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Module 27: Test-Gated Skill Creator", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Security scan + unit tests must pass before any skill is registered or installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Skill Name") }, modifier = Modifier.fillMaxWidth().testTag("create_skill_name"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = license, onValueChange = { license = it }, label = { Text("License") }, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = implCode,
                        onValueChange = { implCode = it },
                        label = { Text("Implementation Code") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("create_skill_code")
                    )
                    OutlinedTextField(
                        value = testCode,
                        onValueChange = { testCode = it },
                        label = { Text("Mandatory Unit Tests") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("create_skill_tests")
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Auto-install only if all tests pass", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = autoInstall, onCheckedChange = { autoInstall = it })
                    }
                    Button(
                        onClick = {
                            onCreateSkill(name, category, description, "KOTLIN_ENGINE", license, "SANDBOX_EXEC", implCode, testCode, "agents-orchestrator", autoInstall)
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("create_and_test_skill_button")
                    ) {
                        Icon(Icons.Filled.Science, contentDescription = "Verify & Create")
                        Spacer(Modifier.padding(4.dp))
                        Text("Run Security Scan, Execute Tests & Register")
                    }
                }
            }
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Module 44: Agent Skill Training & Benchmarks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("$agentProfilesCount agent skill profiles tracked", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = onAutoSyncAgents) { Text("Auto-Sync Agents") }
                    }
                    OutlinedTextField(value = benchAgentId, onValueChange = { benchAgentId = it }, label = { Text("Target Agent ID") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = benchTask, onValueChange = { benchTask = it }, label = { Text("Benchmark Task") }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Failure-driven auto-learn missing skill", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = simulateMissing, onCheckedChange = { simulateMissing = it })
                    }
                    Button(
                        onClick = { onRunBenchmark(benchAgentId, benchTask, simulateMissing) },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("run_benchmark_button")
                    ) {
                        Icon(Icons.Filled.Psychology, contentDescription = "Run Benchmark")
                        Spacer(Modifier.padding(4.dp))
                        Text("Run Benchmark & Auto-Learn Loop")
                    }
                }
            }
        }

        items(benchmarks.take(8), key = { it.benchmarkId }) { b ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${b.agentId} • ${b.skillId}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(if (b.passed) "PASSED" else "FAILED", color = if (b.passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    }
                    Text(
                        "Score: ${(b.beforeScore * 100).toInt()}% -> ${(b.afterScore * 100).toInt()}% • Latency ${b.latencyMs}ms",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(b.evidenceSummary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Module 39: 8-Stage Independent QA & Self-Improvement", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = qaTarget, onValueChange = { qaTarget = it }, label = { Text("Target Improvement Area") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { onRunQaCycle(qaTarget) },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("run_qa_loop_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = "Run QA Loop")
                        Spacer(Modifier.padding(4.dp))
                        Text("Execute OBSERVE -> MONITOR QA Cycle")
                    }
                    if (lastQaReport.isNotBlank()) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                            Text(lastQaReport, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkflowComposerTab(
    workflows: List<com.example.data.local.SkillWorkflowEntity>,
    lastWorkflowExport: String,
    onCompose: (String, String, String, String, Boolean) -> Unit,
    onRun: (String, Boolean) -> Unit,
    onDuplicate: (String) -> Unit,
    onExport: (com.example.data.local.SkillWorkflowEntity) -> Unit
) {
    var wfName by remember { mutableStateOf("Autonomous Research & Data Sync") }
    var objective by remember { mutableStateOf("Research AI video tools, run security audit, and compile CSV metrics") }
    var mode by remember { mutableStateOf("SEQUENTIAL") }
    var cron by remember { mutableStateOf("0 9 * * *") }
    var requireApproval by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Module 41: Autonomous Workflow Composer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = wfName, onValueChange = { wfName = it }, label = { Text("Workflow Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = objective,
                        onValueChange = { objective = it },
                        label = { Text("Natural-Language Objective") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("workflow_objective_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("SEQUENTIAL", "PARALLEL", "CONDITIONAL").forEach { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m) })
                        }
                    }
                    OutlinedTextField(value = cron, onValueChange = { cron = it }, label = { Text("Cron Schedule (optional)") }, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Gate final step with Human Approval", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = requireApproval, onCheckedChange = { requireApproval = it })
                    }
                    Button(
                        onClick = { onCompose(wfName, objective, mode, cron, requireApproval) },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize().testTag("compose_workflow_button")
                    ) {
                        Icon(Icons.Filled.AccountTree, contentDescription = "Compose Workflow")
                        Spacer(Modifier.padding(4.dp))
                        Text("Compose Multi-Step Workflow")
                    }
                }
            }
        }

        if (lastWorkflowExport.isNotBlank()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Exported Workflow JSON", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(lastWorkflowExport, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }

        items(workflows, key = { it.workflowId }) { wf ->
            Card(modifier = Modifier.fillMaxWidth().testTag("workflow_card_${wf.workflowId}")) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${wf.name} (v${wf.version})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        AssistChip(onClick = {}, label = { Text(wf.status) })
                    }
                    Text(wf.objectivePrompt, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "Mode: ${wf.mode} • Checkpoint Step: ${wf.lastCheckpointStep} • Cron: ${wf.scheduleCron.ifBlank { "Manual" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (wf.lastRunSummary.isNotBlank()) {
                        Text(wf.lastRunSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (wf.status == "PAUSED_APPROVAL") {
                            Button(onClick = { onRun(wf.workflowId, true) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Approve")
                                Spacer(Modifier.padding(2.dp))
                                Text("Approve & Resume")
                            }
                        } else {
                            Button(onClick = { onRun(wf.workflowId, false) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Run")
                                Spacer(Modifier.padding(2.dp))
                                Text("Execute / Resume")
                            }
                        }
                        OutlinedButton(onClick = { onDuplicate(wf.workflowId) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate")
                            Spacer(Modifier.padding(2.dp))
                            Text("Duplicate")
                        }
                        OutlinedButton(onClick = { onExport(wf) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                            Text("Export JSON")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryLocaleResourcesTab(
    knowledgeNodes: List<com.example.data.local.KnowledgeGraphNodeEntity>,
    telemetry: List<com.example.data.local.TelemetryMetricEntity>,
    glossary: List<com.example.data.local.LocalizationGlossaryEntity>,
    securityFindings: List<com.example.skills.SecurityAuditFinding>,
    onRefreshTelemetry: () -> Unit,
    onRunSecurityAudit: () -> Unit,
    onSearchKnowledge: (String) -> Unit,
    onAddKnowledge: (String, String, String, String) -> Unit,
    onDeleteKnowledge: (String) -> Unit,
    onAddGlossary: (String, String, String, String) -> Unit
) {
    var kgQuery by remember { mutableStateOf("") }
    var kgTitle by remember { mutableStateOf("") }
    var kgContent by remember { mutableStateOf("") }
    var kgCitation by remember { mutableStateOf("https://youtube.com/creators") }

    var srcTerm by remember { mutableStateOf("") }
    var targetLang by remember { mutableStateOf("ur") }
    var translatedTerm by remember { mutableStateOf("") }

    val latestTel = telemetry.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Module 43 Live Resource Telemetry
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Memory, contentDescription = "Telemetry", tint = MaterialTheme.colorScheme.primary)
                            Text("Module 43: Live Resource & Routing Manager", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onRefreshTelemetry, modifier = Modifier.minimumInteractiveComponentSize().testTag("refresh_telemetry_button")) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh Telemetry")
                        }
                    }
                    if (latestTel != null) {
                        Text(
                            "RAM: ${latestTel.ramUsedMb}/${latestTel.ramTotalMb} MB • Free Disk: ${latestTel.storageFreeMb} MB • CPU Load: ${"%.1f".format(latestTel.cpuLoadPercent)}%",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Network: ${latestTel.networkStatus} • Avg Latency: ${latestTel.avgModelLatencyMs}ms • Routed Target: ${latestTel.routedTarget}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text("Tap refresh to sample device CPU/RAM/storage/network telemetry.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Module 36 Cybersecurity Audit
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Security, contentDescription = "Cybersecurity", tint = MaterialTheme.colorScheme.primary)
                            Text("Module 36: Defensive Security & License Audit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onRunSecurityAudit, modifier = Modifier.minimumInteractiveComponentSize().testTag("run_security_audit_button")) {
                            Text("Run Audit")
                        }
                    }
                    securityFindings.forEach { finding ->
                        Text(
                            "[${finding.severity}] ${finding.title}: ${finding.details}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (finding.severity == "BLOCKED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Module 38 Knowledge Graph
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Module 38: Persistent Knowledge Graph (ACLs & Citations)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = kgQuery, onValueChange = { kgQuery = it }, label = { Text("Semantic Search") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = { onSearchKnowledge(kgQuery) }, modifier = Modifier.minimumInteractiveComponentSize()) { Text("Search") }
                    }
                    HorizontalDivider()
                    OutlinedTextField(value = kgTitle, onValueChange = { kgTitle = it }, label = { Text("New Knowledge Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = kgContent, onValueChange = { kgContent = it }, label = { Text("Verified Fact / Finding") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = kgCitation, onValueChange = { kgCitation = it }, label = { Text("Source Citation URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            onAddKnowledge(kgTitle, "PROJECT_KNOWLEDGE", kgContent, kgCitation)
                            kgTitle = ""
                            kgContent = ""
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                    ) { Text("Index Knowledge Node") }
                }
            }
        }

        items(knowledgeNodes.take(10), key = { it.nodeId }) { node ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${node.title} (v${node.version})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(node.content, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${node.category} • Confidence ${(node.confidenceScore * 100).toInt()}% • Roles: ${node.allowedRolesCsv} • Src: ${node.sourceCitationsCsv}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { onDeleteKnowledge(node.nodeId) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete Knowledge Node")
                    }
                }
            }
        }

        // Module 37 Multilingual Glossary
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Translate, contentDescription = "Multilingual", tint = MaterialTheme.colorScheme.primary)
                        Text("Module 37: Urdu, Roman Urdu & Global Glossary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        listOf("ur" to "Urdu", "ur-Latn" to "Roman Urdu", "en" to "EN", "hi" to "HI", "ar" to "AR", "es" to "ES", "fr" to "FR").forEach { (code, lbl) ->
                            FilterChip(selected = targetLang == code, onClick = { targetLang = code }, label = { Text(lbl) })
                        }
                    }
                    OutlinedTextField(value = srcTerm, onValueChange = { srcTerm = it }, label = { Text("Source Term or Phrase") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = translatedTerm, onValueChange = { translatedTerm = it }, label = { Text("Translation (leave blank to auto-translate)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            onAddGlossary(srcTerm, targetLang, translatedTerm, "")
                            srcTerm = ""
                            translatedTerm = ""
                        },
                        modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                    ) { Text("Translate & Save to Glossary") }
                }
            }
        }

        items(glossary.take(10), key = { it.termId }) { g ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${g.sourceTerm} -> ${g.translatedTerm}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Lang: ${g.languageCode} • RTL: ${g.rtlRequired} • Pronunciation: ${g.pronunciationHint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
