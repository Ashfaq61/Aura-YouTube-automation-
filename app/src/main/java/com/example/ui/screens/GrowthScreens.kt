package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScheduleSend
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.AuraViewModel
import java.util.Locale

@Composable
fun PublishingCalendarScreen(viewModel: AuraViewModel) {
    val profileState by viewModel.companyProfileState.collectAsStateWithLifecycle()
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val jobs = (productionsState as? UiState.Success)?.data.orEmpty()

    var dailyLimitText by remember(profile?.dailyVideoLimit) { mutableStateOf((profile?.dailyVideoLimit ?: 2).toString()) }
    var hoursCsv by remember(profile?.preferredPublishHours) { mutableStateOf(profile?.preferredPublishHours?.joinToString(",") ?: "9,15,20") }
    var pubMode by remember(profile?.publishingMode) { mutableStateOf(profile?.publishingMode ?: "APPROVAL_REQUIRED") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Autonomous Publishing Calendar",
                subtitle = "Daily publishing limits, preferred hours, scheduled queue & upload verification.",
                icon = Icons.Filled.CalendarMonth
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                Text("Publishing Policy & Guardrails", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("AUTONOMOUS", "APPROVAL_REQUIRED", "DRAFT_ONLY").forEach { m ->
                        FilterChip(
                            selected = pubMode == m,
                            onClick = { pubMode = m },
                            label = { Text(m.replace("_", " ")) }
                        )
                    }
                }
                OutlinedTextField(
                    value = dailyLimitText,
                    onValueChange = { dailyLimitText = it },
                    label = { Text("Videos Per Day (1-20)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = hoursCsv,
                    onValueChange = { hoursCsv = it },
                    label = { Text("Preferred UTC Hours (comma-separated, e.g. 9,15,20)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.updateCompanyGuardrails(
                            companyName = profile?.companyName ?: "AURA Autonomous Media",
                            automationEnabled = pubMode == "AUTONOMOUS",
                            dailyVideoLimit = dailyLimitText.toIntOrNull() ?: 2,
                            dailyBudgetUsd = profile?.dailyBudgetUsd ?: 10.0,
                            publishingMode = pubMode,
                            preferredHoursCsv = hoursCsv,
                            categoriesCsv = profile?.allowedCategories?.joinToString(",") ?: "Education,Tech"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Save Publishing Schedule")
                }
            }
        }

        if (jobs.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.CalendarMonth, "Upload Queue Empty", "Videos produced in AI Video Factory appear here for scheduled or immediate upload.")
            }
        }

        items(jobs, key = { it.id }) { job ->
            var visibility by remember(job.id, job.visibility) { mutableStateOf(job.visibility.ifBlank { "PRIVATE" }) }
            var publishAt by remember(job.id, job.scheduledPublishAt) { mutableStateOf(job.scheduledPublishAt) }
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(job.seoTitle.ifBlank { job.topic }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(job.stage)
                }
                if (job.youtubeVideoId.isNotBlank()) {
                    Text("YouTube Video ID: ${job.youtubeVideoId}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("PRIVATE", "UNLISTED", "PUBLIC").forEach { vis ->
                        FilterChip(selected = visibility == vis, onClick = { visibility = vis }, label = { Text(vis) })
                    }
                }
                OutlinedTextField(
                    value = publishAt,
                    onValueChange = { publishAt = it },
                    label = { Text("Optional Schedule ISO-8601 (e.g. 2026-12-01T15:00:00Z)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.publishJobToYouTube(job, visibility, publishAt.ifBlank { null }) },
                    enabled = !isBusy && job.localMp4Path.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.ScheduleSend, contentDescription = null)
                    Text("  Upload & Verify Status")
                }
            }
        }
    }
}

@Composable
fun GrowthAnalyticsScreen(viewModel: AuraViewModel) {
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val snapshots by viewModel.analyticsSnapshots.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Real Channel Growth Engine",
                subtitle = "Genuine YouTube Analytics & evidence-based hook, retention, thumbnail, and topic improvements.",
                icon = Icons.Filled.Analytics
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.tertiary) {
                Text("Zero Fake Engagement Guarantee", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary)
                Text(
                    "AURA strictly analyzes real viewer metrics (AVD, watch hours, retention, traffic sources) and never uses bots, view farms, or artificial engagement.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = { viewModel.refreshGrowthAnalytics(activeChannel) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Text("  Sync YouTube Analytics & Generate Strategy")
                }
            }
        }

        if (snapshots.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.Analytics, "No Analytics Snapshots Yet", "Sync YouTube Analytics or generate an organic growth strategy above.")
            }
        }

        items(snapshots, key = { it.snapshotId }) { snap ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Snapshot ${snap.dateLabel}", style = MaterialTheme.typography.titleMedium)
                    StatusPill("${snap.views} Views")
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Watch Hrs", String.format(Locale.US, "%.1f", snap.watchHours), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    MetricTile("AVD", "${snap.avgViewDurationSec}s", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    MetricTile("Sub Conv", String.format(Locale.US, "%.2f%%", snap.subscriberConversionPercent), MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                }
                if (snap.strategyRecommendation.isNotBlank()) {
                    Text(snap.strategyRecommendation, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun CommunityManagerScreen(viewModel: AuraViewModel) {
    val commentsState by viewModel.commentsState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull()

    var manualAuthor by remember { mutableStateOf("") }
    var manualComment by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "AI Community Manager",
                subtitle = "Classify audience feedback, filter spam, draft helpful replies & convert questions into video topics.",
                icon = Icons.Filled.Forum
            )
        }

        item {
            StudioCard {
                Button(
                    onClick = { viewModel.syncAndAnalyzeComments(activeChannel) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Text("  Fetch & Analyze YouTube Comments")
                }
                OutlinedTextField(
                    value = manualAuthor,
                    onValueChange = { manualAuthor = it },
                    label = { Text("Viewer Name (for manual comment triage)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = manualComment,
                    onValueChange = { manualComment = it },
                    label = { Text("Paste Viewer Comment or Question") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        viewModel.analyzeManualComment(manualAuthor, manualComment, activeChannel?.id.orEmpty())
                        manualAuthor = ""
                        manualComment = ""
                    },
                    enabled = !isBusy && manualComment.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.Comment, contentDescription = null)
                    Text("  Analyze Comment & Draft Reply")
                }
            }
        }

        val list = (commentsState as? UiState.Success)?.data.orEmpty()
        if (list.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.Forum, "No Comments Queued", "Sync comments from your connected channel or paste a viewer question above.")
            }
        }

        items(list, key = { it.id }) { item ->
            StudioCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(item.authorName, style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(item.category, if (item.category == "SPAM") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        StatusPill(item.replyStatus, MaterialTheme.colorScheme.secondary)
                    }
                }
                Text(item.commentText, style = MaterialTheme.typography.bodyMedium)
                if (item.suggestedReply.isNotBlank()) {
                    Text("Draft Reply: ${item.suggestedReply}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
                if (item.suggestedTopic.isNotBlank()) {
                    Text("Video Idea: ${item.suggestedTopic}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
                if (item.replyStatus == "PENDING") {
                    Button(
                        onClick = { viewModel.postApprovedReply(item) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Text("Approve & Post Reply")
                    }
                }
            }
        }
    }
}
