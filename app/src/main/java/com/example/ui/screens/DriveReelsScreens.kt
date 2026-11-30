package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material3.Button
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
import com.example.media.DriveToYouTubeFactory
import com.example.ui.AuraViewModel

@Composable
fun DriveReelsFactoryScreen(viewModel: AuraViewModel) {
    val driveConnected by viewModel.driveConnected.collectAsStateWithLifecycle()
    val driveFolders by viewModel.driveFolders.collectAsStateWithLifecycle()
    val driveFiles by viewModel.driveFiles.collectAsStateWithLifecycle()
    val driveJobs by viewModel.driveVideoJobs.collectAsStateWithLifecycle()
    val extractedLinks by viewModel.extractedPdfLinks.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val channels = (channelsState as? UiState.Success)?.data.orEmpty()

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Drive & PDF", "Edit & SEO", "Calendar & Publish")

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label) },
                    modifier = Modifier.testTag("drive_tab_$idx")
                )
            }
        }

        when (selectedTab) {
            0 -> {
                var oauthClientOverride by remember { mutableStateOf("") }
                var selectedFolderId by remember { mutableStateOf<String?>(null) }
                var selectedFolderName by remember { mutableStateOf("All Accessible Files") }
                var manualPdfTitle by remember { mutableStateOf("Islamic Reels Collection") }
                var manualUrlText by remember { mutableStateOf("") }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ScreenSectionHeader(
                            title = "Drive to YouTube Reels Factory",
                            subtitle = "Module 58: Google Drive OAuth, PDF link extraction, resumable download, & SHA-256 verification",
                            icon = Icons.Filled.FolderOpen
                        )
                    }

                    item {
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Google Drive Connection", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                StatusPill(
                                    label = if (driveConnected) "DRIVE OAUTH CONNECTED" else "NOT CONNECTED",
                                    color = if (driveConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                                )
                            }
                            OutlinedTextField(
                                value = oauthClientOverride,
                                onValueChange = { oauthClientOverride = it },
                                label = { Text("Google OAuth Client ID (optional if saved in API Keys)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.launchDriveOAuth(oauthClientOverride) },
                                    modifier = Modifier.weight(1f).testTag("connect_drive_oauth_btn")
                                ) {
                                    Text(if (driveConnected) "Reconnect Drive" else "Connect Google Drive")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.refreshDriveWorkspace(selectedFolderId) },
                                    enabled = driveConnected,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Browse Drive")
                                }
                            }
                            if (driveConnected) {
                                OutlinedButton(
                                    onClick = { viewModel.disconnectDrive() },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Disconnect Google Drive")
                                }
                            }
                        }
                    }

                    if (driveFolders.isNotEmpty()) {
                        item {
                            StudioCard {
                                Text("Accessible Drive Folders ($selectedFolderName)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = selectedFolderId == null,
                                        onClick = {
                                            selectedFolderId = null
                                            selectedFolderName = "All Accessible Files"
                                            viewModel.refreshDriveWorkspace(null)
                                        },
                                        label = { Text("All Files") }
                                    )
                                    driveFolders.forEach { folder ->
                                        FilterChip(
                                            selected = selectedFolderId == folder.id,
                                            onClick = {
                                                selectedFolderId = folder.id
                                                selectedFolderName = folder.name
                                                viewModel.refreshDriveWorkspace(folder.id)
                                            },
                                            label = { Text(folder.name) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(driveFiles, key = { it.id }) { file ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("${file.mimeType} • ${file.sizeBytes / 1024} KB", style = MaterialTheme.typography.bodySmall)
                                }
                                StatusPill(if (file.isPdf) "PDF" else if (file.isVideo) "VIDEO" else "FILE")
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (file.isVideo) {
                                    Button(
                                        onClick = { viewModel.queueDriveVideoItem(file, selectedFolderName) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Queue & Detect Category")
                                    }
                                } else if (file.isPdf) {
                                    Button(
                                        onClick = { viewModel.ingestDrivePdf(file) },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Extract Video URLs from PDF")
                                    }
                                }
                            }
                        }
                    }

                    item {
                        StudioCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Manual Authorized PDF / Drive Link Ingest", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedTextField(
                                value = manualPdfTitle,
                                onValueChange = { manualPdfTitle = it },
                                label = { Text("Collection / Category Hint") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = manualUrlText,
                                onValueChange = { manualUrlText = it },
                                label = { Text("Paste Authorized Drive/MP4 Download Links") },
                                modifier = Modifier.fillMaxWidth(),
                                minLines = 2
                            )
                            Button(
                                onClick = {
                                    if (manualUrlText.isNotBlank()) {
                                        viewModel.ingestManualPdfOrUrl(manualPdfTitle, manualUrlText)
                                        manualUrlText = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("ingest_drive_links_btn")
                            ) {
                                Text("Extract URLs & Queue Reels")
                            }
                            if (extractedLinks.isNotEmpty()) {
                                Text("Extracted URLs (${extractedLinks.size}):\n${extractedLinks.joinToString("\n")}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (driveJobs.isNotEmpty()) {
                        item {
                            Text("Discovered & Downloaded Queue (${driveJobs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }

                    items(driveJobs, key = { it.jobId }) { job ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(job.originalFilename, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(job.uploadStatus)
                            }
                            Text("Category: ${job.detectedCategory}", style = MaterialTheme.typography.bodySmall)
                            if (job.sourceSha256.isNotBlank()) {
                                Text("SHA-256: ${job.sourceSha256.take(20)}...", style = MaterialTheme.typography.labelSmall)
                            }
                            if (job.localSourcePath.isBlank()) {
                                OutlinedButton(
                                    onClick = { viewModel.downloadDriveJob(job) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.CloudDownload, contentDescription = null)
                                    Text("  Download & Verify Integrity")
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                var languageChoice by remember { mutableStateOf("English + Urdu") }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ScreenSectionHeader(
                            title = "Reels Editor, SEO & Rights Gate",
                            subtitle = "12-category detection, non-cropped 9:16 MediaCodec rendering, bilingual SRT, and copyright check",
                            icon = Icons.Filled.VideoSettings
                        )
                    }
                    item {
                        StudioCard {
                            Text("Subtitle & Narration Language", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("English + Urdu", "English", "Urdu", "Hindi").forEach { lang ->
                                    FilterChip(
                                        selected = languageChoice == lang,
                                        onClick = { languageChoice = lang },
                                        label = { Text(lang) }
                                    )
                                }
                            }
                        }
                    }

                    if (driveJobs.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Filled.VideoSettings,
                                title = "No Drive Reels Queued Yet",
                                description = "Connect Google Drive or paste authorized download links in the 'Drive & PDF' tab first."
                            )
                        }
                    }

                    items(driveJobs, key = { it.jobId }) { job ->
                        val assignedChannel = channels.firstOrNull { it.id == job.assignedChannelId }?.channelTitle
                            ?: "Default Connected Channel"

                        StudioCard(highlightColor = if (job.copyrightRiskFlag && !job.rightsAuthorized) MaterialTheme.colorScheme.error else null) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(job.originalFilename, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(job.uploadStatus)
                            }
                            Text("Detected Category: ${job.detectedCategory}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DriveToYouTubeFactory.SUPPORTED_CATEGORIES.forEach { cat ->
                                    FilterChip(
                                        selected = job.detectedCategory == cat,
                                        onClick = { viewModel.updateDriveJobCategoryAndChannel(job, cat, job.assignedChannelId) },
                                        label = { Text(cat) }
                                    )
                                }
                            }
                            Text("Channel: $assignedChannel • Playlist: ${job.assignedPlaylistId}", style = MaterialTheme.typography.labelSmall)
                            if (job.seoTitle.isNotBlank()) {
                                Text("SEO Title: ${job.seoTitle}", style = MaterialTheme.typography.bodySmall)
                                Text("Hook: ${job.hookText}", style = MaterialTheme.typography.labelSmall)
                            }
                            if (job.editingOpsSummary.isNotBlank()) {
                                Text("Pipeline: ${job.editingOpsSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = job.rightsAuthorized,
                                    onCheckedChange = { checked -> viewModel.setDriveJobRightsAuthorized(job.jobId, checked) }
                                )
                                Text(
                                    text = if (job.copyrightRiskFlag) "Copyright Risk Flagged — Confirm Licensed Rights"
                                    else "Owner Verifies Usage & Distribution Rights",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Button(
                                onClick = { viewModel.editDriveJob(job, languageChoice) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (job.editedFilePath.isBlank()) "Edit 9:16 Vertical + SRT + SEO" else "Re-Render 9:16 Reel")
                            }
                        }
                    }
                }
            }

            else -> {
                var visibility by remember { mutableStateOf("private") }
                var scheduledIso by remember { mutableStateOf("") }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ScreenSectionHeader(
                            title = "Reels Publishing & Analytics",
                            subtitle = "OAuth YouTube Shorts upload, visibility controls, retry recovery, and retention metrics",
                            icon = Icons.Filled.Publish
                        )
                    }
                    item {
                        StudioCard {
                            Text("Publishing Policy Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("private", "unlisted", "public").forEach { vis ->
                                    FilterChip(
                                        selected = visibility == vis,
                                        onClick = { visibility = vis },
                                        label = { Text(vis.uppercase()) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = scheduledIso,
                                onValueChange = { scheduledIso = it },
                                label = { Text("Optional Schedule ISO-8601 (e.g. 2026-12-01T15:00:00Z)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    items(driveJobs, key = { it.jobId }) { job ->
                        StudioCard {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(job.seoTitle.ifBlank { job.originalFilename }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(job.uploadStatus)
                            }
                            if (job.youtubeUrl.isNotBlank()) {
                                Text("YouTube URL: ${job.youtubeUrl}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                Text("Views: ${job.viewsCount} • Watch Min: ${job.watchTimeMinutes} • Retention: ${job.retentionPercent.toInt()}%", style = MaterialTheme.typography.labelSmall)
                            }
                            if (job.lastError.isNotBlank()) {
                                Text("Last Error (Retries=${job.retryCount}): ${job.lastError}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.publishDriveJob(job, visibility, scheduledIso) },
                                    enabled = job.editedFilePath.isNotBlank() && job.rightsAuthorized,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (job.uploadStatus == "FAILED") "Retry Upload" else "Upload to YouTube")
                                }
                                if (job.youtubeVideoId.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { viewModel.syncDriveJobAnalytics(job) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Sync Analytics")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
