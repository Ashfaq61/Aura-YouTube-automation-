package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.UiState
import com.example.ui.AuraViewModel
import java.util.Locale

@Composable
fun OverviewScreen(
    viewModel: AuraViewModel,
    onNavigate: (String) -> Unit
) {
    val profileState by viewModel.companyProfileState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val trendsState by viewModel.trendsState.collectAsStateWithLifecycle()
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val workflow by viewModel.workflowState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val selectedChannelId by viewModel.selectedChannelId.collectAsStateWithLifecycle()
    val backendHealth by viewModel.backendHealth.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val trends = (trendsState as? UiState.Success)?.data.orEmpty()
    val productions = (productionsState as? UiState.Success)?.data.orEmpty()
    var operatorDirective by remember { mutableStateOf("Create and grow my YouTube channel about AI technology") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(20.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_aura_studio_banner),
                    contentDescription = "AURA AI Command Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        label = if (profile?.emergencyStopActive == true) "EMERGENCY STOP" else "AUTONOMOUS ENGINE READY",
                        color = if (profile?.emergencyStopActive == true) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
                    )
                    Text(
                        text = profile?.companyName ?: "AURA Autonomous Media",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "20 AI Agents • Mode: ${profile?.publishingMode ?: "APPROVAL_REQUIRED"} • Quota: ${viewModel.youtubeClient.getDailyQuotaUsed()}/10000",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricTile("Channels", "${channels.size}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MetricTile("Trends", "${trends.size}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                MetricTile("Videos", "${productions.size}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                MetricTile(
                    "Spent",
                    String.format(Locale.US, "$%.2f", profile?.spentTodayUsd ?: 0.0),
                    MaterialTheme.colorScheme.primary,
                    Modifier.weight(1f)
                )
            }
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("15-Step Autonomous Daily Workflow", style = MaterialTheme.typography.titleLarge)
                    StatusPill("Step ${workflow.currentStep}/15")
                }
                Text(workflow.statusMessage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(
                    progress = { (workflow.currentStep / 15f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.runAutonomousDailyWorkflow() },
                        enabled = !isBusy && !workflow.running && profile?.emergencyStopActive != true,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("run_daily_workflow_button")
                    ) {
                        Icon(Icons.Filled.PlayCircle, contentDescription = null)
                        Text("  Run Daily Cycle")
                    }
                    Button(
                        onClick = {
                            val currentlyStopped = profile?.emergencyStopActive == true
                            viewModel.triggerEmergencyStop(!currentlyStopped)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (profile?.emergencyStopActive == true) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("emergency_stop_button")
                    ) {
                        Icon(Icons.Filled.StopCircle, contentDescription = null)
                        Text(if (profile?.emergencyStopActive == true) " Resume" else " E-Stop")
                    }
                }
                if (workflow.dailyReport.isNotBlank()) {
                    Text("Daily Report:", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(workflow.dailyReport, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (channels.isNotEmpty()) {
            item {
                StudioCard {
                    Text("Active Operating Channel (${channels.size} total)", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        channels.forEachIndexed { idx, ch ->
                            val isSelected = selectedChannelId == ch.id || (selectedChannelId == null && idx == 0)
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectChannel(ch.id) },
                                label = { Text("${ch.channelTitle} (${ch.connectionStatus})") }
                            )
                        }
                    }
                }
            }
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.secondary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Autonomous Channel Operator", style = MaterialTheme.typography.titleMedium)
                    StatusPill(if (backendHealth.reachable) "24/7 CLOUD READY" else "ON-DEVICE READY")
                }
                OutlinedTextField(
                    value = operatorDirective,
                    onValueChange = { operatorDirective = it },
                    label = { Text("Owner Directive (niche, language, goal)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("operator_directive_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.runAutonomousOperator(operatorDirective) },
                        enabled = !isBusy && operatorDirective.isNotBlank() && profile?.emergencyStopActive != true,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("run_operator_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Text("  Operate Now")
                    }
                    OutlinedButton(
                        onClick = {
                            if (viewModel.backendClient.isConfigured()) {
                                viewModel.dispatchCloudOperatorJob(operatorDirective)
                            } else {
                                onNavigate("diagnostics")
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text(if (viewModel.backendClient.isConfigured()) "Queue 24/7 Cloud" else "Setup Cloud")
                    }
                }
            }
        }

        item {
            StudioCard {
                Text("Quick Studio Navigation", style = MaterialTheme.typography.titleMedium)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onNavigate("channels") }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Channels")
                    }
                    OutlinedButton(onClick = { onNavigate("video_factory") }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Video Factory")
                    }
                    OutlinedButton(onClick = { onNavigate("api_keys") }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("API Keys")
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onNavigate("agents") }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("20 Agents")
                    }
                    OutlinedButton(onClick = { onNavigate("screen_auto") }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Screen Ctrl")
                    }
                    OutlinedButton(onClick = { onNavigate("diagnostics") }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Diagnostics")
                    }
                }
            }
        }

        item {
            StudioCard {
                Text("Active Model Providers (${providers.count { it.enabled }})", style = MaterialTheme.typography.titleMedium)
                providers.take(4).forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(p.displayName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        StatusPill(p.lastStatus, if (p.lastStatus == "ERROR") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelManagerScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val activity = context as? Activity
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val schedules by viewModel.channelSchedules.collectAsStateWithLifecycle()
    val brandBitmap by viewModel.generatedBrandImage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val youTubeAuth by viewModel.youTubeAuthState.collectAsStateWithLifecycle()

    var nicheInput by remember { mutableStateOf("") }
    var languageInput by remember { mutableStateOf("English") }
    var apiKeyInput by remember { mutableStateOf(viewModel.youtubeClient.getApiKey().orEmpty()) }
    var webClientIdInput by remember { mutableStateOf(viewModel.youtubeClient.getGoogleWebClientId()) }
    var playlistInput by remember { mutableStateOf("") }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null && activity != null) {
            viewModel.handleYouTubeAuthorizationResultIntent(activity, result.data!!)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Channel Creation & YouTube Engine",
                subtitle = "Configure YouTube Data API Key, Google Web OAuth Client ID, and authorize YouTube uploads via Google Identity.",
                icon = Icons.Filled.Tv
            )
        }

        // Section 1A: YouTube Data API Key (Public read-only intelligence)
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("1. YouTube Data API v3 Key", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Public read-only endpoints (Trending videos, competitor stats, video search). No user login required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        label = if (youTubeAuth.isApiKeyConfigured) "KEY CONFIGURED" else "NOT CONFIGURED",
                        color = if (youTubeAuth.isApiKeyConfigured) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    )
                }

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text("YouTube Data API v3 Key") },
                    placeholder = { Text("AIzaSy...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().testTag("youtube_api_key_input")
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { viewModel.saveYouTubeApiKey(apiKeyInput) },
                        enabled = !isBusy && apiKeyInput.isNotBlank(),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("save_youtube_api_key_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Text(" Save Key")
                    }
                    OutlinedButton(
                        onClick = { viewModel.testYouTubeApiKey() },
                        enabled = !isBusy && (apiKeyInput.isNotBlank() || youTubeAuth.isApiKeyConfigured),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("test_youtube_api_key_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Text(" Test Public API")
                    }
                }
            }
        }

        // Section 1B: Web Application OAuth Client ID (stored as googleWebClientId)
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.secondary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2. Google Web OAuth Client ID", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Stored as googleWebClientId in Keystore. Required for Google Credential Manager & Identity Services.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        label = if (youTubeAuth.webClientIdConfigured) "ID SAVED" else "MISSING",
                        color = if (youTubeAuth.webClientIdConfigured) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                    )
                }

                OutlinedTextField(
                    value = webClientIdInput,
                    onValueChange = { webClientIdInput = it },
                    label = { Text("Web Application OAuth Client ID (*.apps.googleusercontent.com)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("google_web_client_id_input")
                )

                Button(
                    onClick = { viewModel.saveGoogleWebClientId(webClientIdInput) },
                    enabled = !isBusy && webClientIdInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_google_web_client_id_button")
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null)
                    Text(" Save Web Client ID")
                }
            }
        }

        // Section 1C: YouTube Account Authorization (Uploads & Private Channel Ops)
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.tertiary) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("3. YouTube Channel Authorization", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Google Credential Manager + Identity AuthorizationClient for channel uploads & analytics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill(
                        label = when {
                            youTubeAuth.reauthorizationRequired -> "REAUTHORIZE"
                            youTubeAuth.isConnected -> "CONNECTED"
                            else -> "DISCONNECTED"
                        },
                        color = when {
                            youTubeAuth.reauthorizationRequired -> MaterialTheme.colorScheme.error
                            youTubeAuth.isConnected -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.secondary
                        }
                    )
                }

                if (youTubeAuth.reauthorizationRequired) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            "OAuth token expired or revoked. Please tap Connect with Google below to reauthorize.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                if (youTubeAuth.isConnected && !youTubeAuth.userEmail.isNullOrBlank()) {
                    Text(
                        "Authorized Account: ${youTubeAuth.userEmail}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    "Verified OAuth Scopes: youtube.upload • youtube.force-ssl • yt-analytics.readonly",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    "Quota Usage Today: ${youTubeAuth.quotaUsedToday} units (Limit: 10,000 / day)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (activity != null) {
                                viewModel.startYouTubeAccountAuthorization(activity) { intentSenderRequest ->
                                    intentSenderLauncher.launch(intentSenderRequest)
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp).testTag("connect_youtube_oauth_button")
                    ) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null)
                        Text(if (youTubeAuth.isConnected) " Reauthorize" else " Connect with Google")
                    }
                    if (youTubeAuth.isConnected) {
                        OutlinedButton(
                            onClick = { viewModel.syncConnectedYouTubeChannel() },
                            enabled = !isBusy,
                            modifier = Modifier.height(48.dp).testTag("sync_youtube_channel_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null)
                            Text(" Sync")
                        }
                        OutlinedButton(
                            onClick = { viewModel.disconnectYouTube() },
                            enabled = !isBusy,
                            modifier = Modifier.height(48.dp).testTag("disconnect_youtube_button")
                        ) {
                            Icon(Icons.Filled.LinkOff, contentDescription = null)
                            Text(" Disconnect")
                        }
                    }
                }
            }
        }

        item {
            StudioCard {
                Text("2. Autonomous Channel Research & Creation", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = nicheInput,
                    onValueChange = { nicheInput = it },
                    label = { Text("Target Niche (e.g., AI Tools, Science Explainers)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("channel_niche_input")
                )
                OutlinedTextField(
                    value = languageInput,
                    onValueChange = { languageInput = it },
                    label = { Text("Primary Language (English, Urdu, Roman Urdu, Hindi)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.createOrResearchChannel(nicheInput, languageInput) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("research_create_channel_button")
                ) {
                    Icon(Icons.Filled.AddCircle, contentDescription = null)
                    Text("  Research Niche & Draft Channel")
                }
            }
        }

        brandBitmap?.let { bmp ->
            item {
                StudioCard {
                    Text("Generated Brand Artwork (Nano Banana 2.1)", style = MaterialTheme.typography.titleMedium)
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Generated channel brand asset",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(14.dp))
                    )
                }
            }
        }

        item {
            UiStateGate(channelsState) { channels ->
                if (channels.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.AccountTree,
                        title = "No Channels Configured Yet",
                        description = "Connect your YouTube account via OAuth or draft a new niche channel above."
                    )
                }
            }
        }

        val channelsList = (channelsState as? UiState.Success)?.data.orEmpty()
        items(channelsList, key = { it.id }) { channel ->
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(channel.channelTitle, style = MaterialTheme.typography.titleLarge)
                        Text("${channel.handle} • ${channel.niche} • ${channel.targetLanguage}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(channel.connectionStatus)
                }
                if (channel.description.isNotBlank()) {
                    Text(channel.description, style = MaterialTheme.typography.bodySmall)
                }
                if (channel.keywords.isNotEmpty()) {
                    Text("Keywords: ${channel.keywords.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (channel.playlists.isNotEmpty()) {
                    Text("Playlists: ${channel.playlists.joinToString(" | ")}", style = MaterialTheme.typography.labelSmall)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.generateBrandArtwork(channel.channelTitle, channel.niche, isBanner = false) },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Logo")
                    }
                    OutlinedButton(
                        onClick = { viewModel.generateBrandArtwork(channel.channelTitle, channel.niche, isBanner = true) },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.Palette, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(" Banner")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = playlistInput,
                        onValueChange = { playlistInput = it },
                        label = { Text("New Playlist") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (playlistInput.isNotBlank()) {
                                viewModel.createYouTubePlaylist(channel, playlistInput)
                                playlistInput = ""
                            }
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Filled.PlaylistAdd, contentDescription = "Add Playlist")
                    }
                }

                val sched = schedules.firstOrNull { it.channelId == channel.id }
                var schedEnabled by remember(channel.id, sched?.enabled) { mutableStateOf(sched?.enabled ?: false) }
                var schedAutoPub by remember(channel.id, sched?.autoPublish) { mutableStateOf(sched?.autoPublish ?: false) }
                var schedVideos by remember(channel.id, sched?.videosPerDay) { mutableStateOf((sched?.videosPerDay ?: 1).toString()) }
                var schedHours by remember(channel.id, sched?.publishHoursCsv) { mutableStateOf(sched?.publishHoursCsv ?: "9,15,20") }
                var schedBudget by remember(channel.id, sched?.maxDailyBudgetUsd) { mutableStateOf((sched?.maxDailyBudgetUsd ?: 5.0).toString()) }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Independent Channel Schedule", style = MaterialTheme.typography.titleSmall)
                    Switch(checked = schedEnabled, onCheckedChange = { schedEnabled = it })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = schedVideos, onValueChange = { schedVideos = it }, label = { Text("Videos/day") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = schedHours, onValueChange = { schedHours = it }, label = { Text("UTC Hours") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = schedBudget, onValueChange = { schedBudget = it }, label = { Text("Budget $") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Allow Auto-Publish Within Caps", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = schedAutoPub, onCheckedChange = { schedAutoPub = it })
                }
                OutlinedButton(
                    onClick = {
                        viewModel.saveChannelSchedule(
                            channel = channel,
                            enabled = schedEnabled,
                            videosPerDay = schedVideos.toIntOrNull() ?: 1,
                            publishHoursCsv = schedHours,
                            allowedTopicsCsv = channel.niche,
                            autoPublish = schedAutoPub,
                            maxBudgetUsd = schedBudget.toDoubleOrNull() ?: 5.0
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Save Channel Schedule & Limits")
                }
            }
        }
    }
}
