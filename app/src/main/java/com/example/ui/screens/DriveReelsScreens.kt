package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Publish
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.VideoSettings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.data.remote.DriveAccountInfo
import com.example.data.remote.DriveFileCategory
import com.example.data.remote.DriveFileItem
import com.example.data.remote.DriveFolderItem
import com.example.data.remote.DriveSortField
import com.example.data.remote.SortOrder
import com.example.media.DriveToYouTubeFactory
import com.example.ui.AuraViewModel

// Premium Studio Colors
private val NavyBackground = Color(0xFF070B19)
private val NavySurface = Color(0xFF0D172E)
private val NavyCard = Color(0xFF13203E)
private val NavyBorder = Color(0xFF1E325C)
private val CyanAccent = Color(0xFF00E5FF)
private val TurquoiseAccent = Color(0xFF00B4D8)
private val EmeraldSuccess = Color(0xFF00E676)
private val AmberWarning = Color(0xFFFFB300)
private val CoralError = Color(0xFFFF5252)

@Composable
fun DriveReelsFactoryScreen(viewModel: AuraViewModel) {
    val driveConnected by viewModel.driveConnected.collectAsStateWithLifecycle()
    val driveAuthStatus by viewModel.driveAuthStatus.collectAsStateWithLifecycle()
    val driveAccountInfo by viewModel.driveAccountInfo.collectAsStateWithLifecycle()
    val driveFolders by viewModel.driveFolders.collectAsStateWithLifecycle()
    val driveCurrentFolder by viewModel.driveCurrentFolder.collectAsStateWithLifecycle()
    val breadcrumbs by viewModel.driveFolderBreadcrumbs.collectAsStateWithLifecycle()
    val driveFiles by viewModel.driveFiles.collectAsStateWithLifecycle()
    val selectedFileIds by viewModel.driveSelectedFileIds.collectAsStateWithLifecycle()
    val searchQuery by viewModel.driveSearchQuery.collectAsStateWithLifecycle()
    val categoryFilter by viewModel.driveCategoryFilter.collectAsStateWithLifecycle()
    val sortField by viewModel.driveSortField.collectAsStateWithLifecycle()
    val sortOrder by viewModel.driveSortOrder.collectAsStateWithLifecycle()
    val downloadProgressMap by viewModel.downloadProgressMap.collectAsStateWithLifecycle()
    val monitoringEnabled by viewModel.driveMonitoringEnabled.collectAsStateWithLifecycle()
    val monitoredFolderId by viewModel.driveMonitoredFolderId.collectAsStateWithLifecycle()
    val monitoredFolderName by viewModel.driveMonitoredFolderName.collectAsStateWithLifecycle()
    val exclusionRules by viewModel.driveExclusionPatterns.collectAsStateWithLifecycle()
    val pdfMetadataMap by viewModel.pdfMetadataMap.collectAsStateWithLifecycle()

    val driveJobs by viewModel.driveVideoJobs.collectAsStateWithLifecycle()
    val extractedLinks by viewModel.extractedPdfLinks.collectAsStateWithLifecycle()
    val extractedPdfText by viewModel.extractedPdfText.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val channels = (channelsState as? UiState.Success)?.data.orEmpty()

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Drive Files", "Manual & PDF Ingest", "Edit & SEO", "Calendar & Publish")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NavyBackground)
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            edgePadding = 12.dp,
            containerColor = NavySurface,
            contentColor = CyanAccent
        ) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            text = label,
                            fontWeight = if (selectedTab == idx) FontWeight.Bold else FontWeight.Normal,
                            color = if (selectedTab == idx) CyanAccent else Color(0xFFB0BEC5)
                        )
                    },
                    modifier = Modifier.testTag("drive_tab_$idx")
                )
            }
        }

        when (selectedTab) {
            0 -> DriveFilesTab(
                viewModel = viewModel,
                driveConnected = driveConnected,
                driveAuthStatus = driveAuthStatus,
                accountInfo = driveAccountInfo,
                folders = driveFolders,
                currentFolder = driveCurrentFolder,
                breadcrumbs = breadcrumbs,
                files = driveFiles,
                selectedIds = selectedFileIds,
                searchQuery = searchQuery,
                categoryFilter = categoryFilter,
                sortField = sortField,
                sortOrder = sortOrder,
                downloadProgressMap = downloadProgressMap,
                monitoringEnabled = monitoringEnabled,
                monitoredFolderId = monitoredFolderId,
                monitoredFolderName = monitoredFolderName,
                exclusionRules = exclusionRules
            )

            1 -> ManualPdfIngestTab(
                viewModel = viewModel,
                extractedLinks = extractedLinks,
                extractedPdfText = extractedPdfText,
                pdfMetadataMap = pdfMetadataMap
            )

            2 -> EditAndSeoTab(
                viewModel = viewModel,
                driveJobs = driveJobs,
                channels = channels
            )

            3 -> CalendarPublishTab(
                viewModel = viewModel,
                driveJobs = driveJobs
            )
        }
    }
}

// ----------------------------------------------------------------------------
// TAB 0: Drive Files & Manager
// ----------------------------------------------------------------------------

@Composable
private fun DriveFilesTab(
    viewModel: AuraViewModel,
    driveConnected: Boolean,
    driveAuthStatus: String,
    accountInfo: DriveAccountInfo?,
    folders: List<DriveFolderItem>,
    currentFolder: DriveFolderItem?,
    breadcrumbs: List<DriveFolderItem>,
    files: List<DriveFileItem>,
    selectedIds: Set<String>,
    searchQuery: String,
    categoryFilter: DriveFileCategory,
    sortField: DriveSortField,
    sortOrder: SortOrder,
    downloadProgressMap: Map<String, com.example.data.remote.DownloadProgressInfo>,
    monitoringEnabled: Boolean,
    monitoredFolderId: String?,
    monitoredFolderName: String,
    exclusionRules: String
) {
    var oauthClientOverride by remember { mutableStateOf(viewModel.getDriveOAuthClientId()) }
    var includeUploadScope by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Section Header
        item {
            ScreenSectionHeader(
                title = "Google Drive File Manager",
                subtitle = "Browse folders, resumable video downloads, multi-select, and automated sync",
                icon = Icons.Filled.FolderOpen
            )
        }

        // Connection & Account Card
        item {
            DriveConnectionCard(
                driveConnected = driveConnected,
                driveAuthStatus = driveAuthStatus,
                accountInfo = accountInfo,
                oauthClientOverride = oauthClientOverride,
                includeUploadScope = includeUploadScope,
                onIncludeUploadScopeChange = { includeUploadScope = it },
                onOauthClientChange = {
                    oauthClientOverride = it
                    viewModel.setDriveOAuthClientId(it)
                },
                onConnect = { viewModel.launchDriveOAuth(oauthClientOverride, includeUploadScope) },
                onReconnect = { viewModel.reconnectDrive(includeUploadScope) },
                onDisconnect = { viewModel.disconnectDrive() },
                onRefresh = { viewModel.refreshDriveWorkspace() }
            )
        }

        if (driveConnected) {
            // Automatic Drive Monitoring Card
            item {
                DriveMonitoringCard(
                    monitoringEnabled = monitoringEnabled,
                    monitoredFolderName = monitoredFolderName,
                    exclusionRules = exclusionRules,
                    currentFolder = currentFolder,
                    onToggleMonitoring = { enabled, rules ->
                        viewModel.setDriveMonitoring(
                            enabled = enabled,
                            folderId = currentFolder?.id,
                            folderName = currentFolder?.name ?: "My Drive",
                            exclusionRules = rules
                        )
                    },
                    onSyncNow = { viewModel.runManualFolderSync() }
                )
            }

            // Breadcrumbs Navigation Bar
            item {
                BreadcrumbsBar(
                    breadcrumbs = breadcrumbs,
                    currentFolder = currentFolder,
                    onNavigateUp = { viewModel.navigateUpFolder() },
                    onNavigateToCrumb = { viewModel.navigateToBreadcrumb(it) }
                )
            }

            // Subfolder Scroll Row
            if (folders.isNotEmpty()) {
                item {
                    SubfoldersRow(
                        folders = folders,
                        currentFolderId = currentFolder?.id,
                        onSelectFolder = { viewModel.navigateIntoFolder(it) }
                    )
                }
            }

            // Search, Filter & Sort Bar
            item {
                SearchAndFilterBar(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { viewModel.setDriveSearchQuery(it) },
                    selectedCategory = categoryFilter,
                    onSelectCategory = { viewModel.setDriveCategoryFilter(it) },
                    sortField = sortField,
                    sortOrder = sortOrder,
                    onSelectSort = { field, order -> viewModel.setDriveSort(field, order) }
                )
            }

            // Multi-Select Action Row
            item {
                MultiSelectActionRow(
                    totalFilesCount = files.size,
                    selectedCount = selectedIds.size,
                    onSelectAll = { viewModel.selectAllFiles() },
                    onDeselectAll = { viewModel.deselectAllFiles() },
                    onDownloadSelected = { viewModel.downloadAndQueueSelectedFiles() }
                )
            }

            // Empty State or Files List
            if (files.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Filled.Folder,
                        title = "No files found in ${currentFolder?.name ?: "this folder"}",
                        description = if (searchQuery.isNotBlank()) "No files match '$searchQuery'" else "Upload or move MP4 videos or PDFs to this folder on Google Drive."
                    )
                }
            } else {
                items(files, key = { it.id }) { file ->
                    val isSelected = selectedIds.contains(file.id)
                    val progressInfo = downloadProgressMap.values.firstOrNull { it.driveFileId == file.id }

                    DriveFileItemCard(
                        file = file,
                        isSelected = isSelected,
                        progressInfo = progressInfo,
                        onToggleSelect = { viewModel.toggleFileSelection(file.id) },
                        onQueueVideo = { viewModel.queueDriveVideoItem(file, currentFolder?.name ?: "") },
                        onInspectPdf = { viewModel.inspectPdfDetails(file) }
                    )
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// Connection Card Component
// ----------------------------------------------------------------------------

@Composable
private fun DriveConnectionCard(
    driveConnected: Boolean,
    driveAuthStatus: String,
    accountInfo: DriveAccountInfo?,
    oauthClientOverride: String,
    includeUploadScope: Boolean,
    onIncludeUploadScopeChange: (Boolean) -> Unit,
    onOauthClientChange: (String) -> Unit,
    onConnect: () -> Unit,
    onReconnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavyCard),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, NavyBorder, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header row with status badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(NavySurface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (driveConnected) Icons.Filled.CloudSync else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = if (driveConnected) CyanAccent else Color.Gray,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "Google Drive Connection",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }

                ConnectionStatusBadge(driveAuthStatus)
            }

            // Connected Account details (if connected)
            if (driveConnected && accountInfo != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NavySurface, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = accountInfo.displayName.ifBlank { "Connected Account" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = accountInfo.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = CyanAccent
                        )
                    }

                    if (accountInfo.storageTotalBytes > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Storage Quota: ${accountInfo.formattedStorageUsed} of ${accountInfo.formattedStorageTotal}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFB0BEC5)
                            )
                            Text(
                                text = "${accountInfo.storagePercentUsed}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (accountInfo.storagePercentUsed > 90) CoralError else TurquoiseAccent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { accountInfo.storagePercentUsed / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = if (accountInfo.storagePercentUsed > 90) CoralError else TurquoiseAccent,
                            trackColor = NavyBorder
                        )
                    }
                }
            }

            // OAuth Client ID Input
            OutlinedTextField(
                value = oauthClientOverride,
                onValueChange = onOauthClientChange,
                label = { Text("Google Drive OAuth Client ID") },
                placeholder = { Text("xxxx-yyyy.apps.googleusercontent.com") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_oauth_client_id_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CyanAccent,
                    unfocusedBorderColor = NavyBorder,
                    focusedLabelColor = CyanAccent,
                    unfocusedLabelColor = Color(0xFFB0BEC5),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Allow Video Upload Scope (drive.file)", color = Color.White, style = MaterialTheme.typography.bodySmall)
                    Text("Off = least-privilege read-only (drive.readonly)", color = Color(0xFFB0BEC5), style = MaterialTheme.typography.labelSmall)
                }
                Switch(
                    checked = includeUploadScope,
                    onCheckedChange = onIncludeUploadScopeChange,
                    colors = SwitchDefaults.colors(checkedThumbColor = CyanAccent)
                )
            }

            // Buttons row
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = if (driveConnected) onReconnect else onConnect,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("connect_drive_oauth_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = NavyBackground)
                ) {
                    Text(
                        text = if (driveConnected) "Reconnect" else "Connect Google Drive",
                        fontWeight = FontWeight.Bold
                    )
                }

                if (driveConnected) {
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("refresh_drive_btn"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CyanAccent),
                        border = ButtonDefaults.outlinedButtonBorder.copy(brush = androidx.compose.ui.graphics.SolidColor(CyanAccent))
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh")
                    }

                    OutlinedButton(
                        onClick = onDisconnect,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("disconnect_drive_btn"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                        border = ButtonDefaults.outlinedButtonBorder.copy(brush = androidx.compose.ui.graphics.SolidColor(CoralError))
                    ) {
                        Text("Disconnect")
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusBadge(status: String) {
    val (label, bg, fg, icon) = when (status) {
        "CONNECTED" -> Quad("CONNECTED", EmeraldSuccess.copy(alpha = 0.2f), EmeraldSuccess, Icons.Filled.CheckCircle)
        "CONNECTING" -> Quad("CONNECTING...", CyanAccent.copy(alpha = 0.2f), CyanAccent, Icons.Filled.Sync)
        "AUTH_EXPIRED" -> Quad("AUTH EXPIRED", AmberWarning.copy(alpha = 0.2f), AmberWarning, Icons.Filled.Warning)
        "ERROR" -> Quad("ERROR", CoralError.copy(alpha = 0.2f), CoralError, Icons.Filled.Error)
        else -> Quad("DISCONNECTED", Color.Gray.copy(alpha = 0.2f), Color.LightGray, Icons.Filled.CloudOff)
    }

    Row(
        modifier = Modifier
            .background(bg, RoundedCornerShape(12.dp))
            .border(1.dp, fg.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text = label, color = fg, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

// ----------------------------------------------------------------------------
// Automatic Drive Monitoring Card
// ----------------------------------------------------------------------------

@Composable
private fun DriveMonitoringCard(
    monitoringEnabled: Boolean,
    monitoredFolderName: String,
    exclusionRules: String,
    currentFolder: DriveFolderItem?,
    onToggleMonitoring: (Boolean, String) -> Unit,
    onSyncNow: () -> Unit
) {
    var rules by remember { mutableStateOf(exclusionRules) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavyCard),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, NavyBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Automatic Folder Monitoring",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Monitors '${currentFolder?.name ?: monitoredFolderName}' for new video uploads via WorkManager",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFB0BEC5)
                    )
                }
                Switch(
                    checked = monitoringEnabled,
                    onCheckedChange = { onToggleMonitoring(it, rules) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = CyanAccent,
                        checkedTrackColor = TurquoiseAccent.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.testTag("drive_monitor_switch")
                )
            }

            AnimatedVisibility(visible = monitoringEnabled) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = rules,
                        onValueChange = {
                            rules = it
                            onToggleMonitoring(true, it)
                        },
                        label = { Text("Exclusion Patterns (comma-separated)") },
                        placeholder = { Text("*draft*, *raw*, *temp*") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = NavyBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSyncNow,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sync_folder_now_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = TurquoiseAccent, contentColor = NavyBackground)
                        ) {
                            Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sync Folder Now", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// Breadcrumbs Bar & Subfolders Component
// ----------------------------------------------------------------------------

@Composable
private fun BreadcrumbsBar(
    breadcrumbs: List<DriveFolderItem>,
    currentFolder: DriveFolderItem?,
    onNavigateUp: () -> Unit,
    onNavigateToCrumb: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavySurface, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (breadcrumbs.isNotEmpty()) {
            IconButton(onClick = onNavigateUp, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Up",
                    tint = CyanAccent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "My Drive",
                color = if (breadcrumbs.isEmpty()) CyanAccent else Color(0xFF90A4AE),
                fontWeight = if (breadcrumbs.isEmpty()) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier
                    .clickable { onNavigateToCrumb(-1) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                fontSize = 13.sp
            )

            breadcrumbs.forEachIndexed { idx, crumb ->
                Text(text = " > ", color = Color(0xFF546E7A), fontSize = 12.sp)
                val isLast = idx == breadcrumbs.size - 1
                Text(
                    text = crumb.name,
                    color = if (isLast) CyanAccent else Color(0xFF90A4AE),
                    fontWeight = if (isLast) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clickable { onNavigateToCrumb(idx) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun SubfoldersRow(
    folders: List<DriveFolderItem>,
    currentFolderId: String?,
    onSelectFolder: (DriveFolderItem) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        folders.forEach { folder ->
            FilterChip(
                selected = currentFolderId == folder.id,
                onClick = { onSelectFolder(folder) },
                label = { Text(folder.name) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        tint = if (currentFolderId == folder.id) NavyBackground else CyanAccent,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = CyanAccent,
                    selectedLabelColor = NavyBackground,
                    containerColor = NavyCard,
                    labelColor = Color.White
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = currentFolderId == folder.id,
                    borderColor = NavyBorder,
                    selectedBorderColor = CyanAccent
                )
            )
        }
    }
}

// ----------------------------------------------------------------------------
// Search, Filter & Sort Bar Component
// ----------------------------------------------------------------------------

@Composable
private fun SearchAndFilterBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedCategory: DriveFileCategory,
    onSelectCategory: (DriveFileCategory) -> Unit,
    sortField: DriveSortField,
    sortOrder: SortOrder,
    onSelectSort: (DriveSortField, SortOrder) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Search Input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search files by name...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = CyanAccent) },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Filled.Cancel, contentDescription = "Clear", tint = Color.Gray)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drive_search_input"),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CyanAccent,
                unfocusedBorderColor = NavyBorder,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            singleLine = true
        )

        // Category Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DriveFileCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(cat.name) },
                    leadingIcon = {
                        val icon = when (cat) {
                            DriveFileCategory.VIDEO -> Icons.Filled.VideoFile
                            DriveFileCategory.PDF -> Icons.Filled.PictureAsPdf
                            DriveFileCategory.IMAGE -> Icons.Filled.Image
                            DriveFileCategory.AUDIO -> Icons.Filled.Audiotrack
                            DriveFileCategory.ALL -> Icons.Filled.FolderOpen
                        }
                        Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = TurquoiseAccent,
                        selectedLabelColor = NavyBackground,
                        containerColor = NavyCard,
                        labelColor = Color(0xFFCFD8DC)
                    )
                )
            }
        }

        // Sort Selector Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Sort, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Sort: ", style = MaterialTheme.typography.labelSmall, color = Color(0xFF90A4AE))

            listOf(DriveSortField.DATE to "Date", DriveSortField.NAME to "Name", DriveSortField.SIZE to "Size").forEach { (field, label) ->
                val isSelected = sortField == field
                Text(
                    text = "$label ${if (isSelected) (if (sortOrder == SortOrder.DESC) "↓" else "↑") else ""}",
                    color = if (isSelected) CyanAccent else Color(0xFF90A4AE),
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clickable {
                            val nextOrder = if (isSelected) {
                                if (sortOrder == SortOrder.DESC) SortOrder.ASC else SortOrder.DESC
                            } else SortOrder.DESC
                            onSelectSort(field, nextOrder)
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    fontSize = 12.sp
                )
            }
        }
    }
}

// ----------------------------------------------------------------------------
// Multi-Select Action Bar Component
// ----------------------------------------------------------------------------

@Composable
private fun MultiSelectActionRow(
    totalFilesCount: Int,
    selectedCount: Int,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onDownloadSelected: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(NavySurface, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "$selectedCount / $totalFilesCount selected",
                style = MaterialTheme.typography.bodySmall,
                color = if (selectedCount > 0) CyanAccent else Color(0xFFB0BEC5),
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (selectedCount == totalFilesCount && totalFilesCount > 0) "Deselect" else "Select All",
                color = TurquoiseAccent,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.clickable {
                    if (selectedCount == totalFilesCount && totalFilesCount > 0) onDeselectAll() else onSelectAll()
                }
            )
        }

        if (selectedCount > 0) {
            Button(
                onClick = onDownloadSelected,
                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = NavyBackground),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.testTag("batch_download_btn")
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Queue & Download ($selectedCount)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

// ----------------------------------------------------------------------------
// Drive File Item Card Component
// ----------------------------------------------------------------------------

@Composable
private fun DriveFileItemCard(
    file: DriveFileItem,
    isSelected: Boolean,
    progressInfo: com.example.data.remote.DownloadProgressInfo?,
    onToggleSelect: () -> Unit,
    onQueueVideo: () -> Unit,
    onInspectPdf: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = if (isSelected) NavyCard.copy(alpha = 0.95f) else NavyCard),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) CyanAccent else NavyBorder,
                shape = RoundedCornerShape(14.dp)
            )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = CyanAccent,
                        checkmarkColor = NavyBackground,
                        uncheckedColor = Color(0xFF78909C)
                    ),
                    modifier = Modifier.size(24.dp)
                )

                val fileIcon = when {
                    file.isVideo -> Icons.Filled.VideoFile
                    file.isPdf -> Icons.Filled.PictureAsPdf
                    file.isImage -> Icons.Filled.Image
                    file.isAudio -> Icons.Filled.Audiotrack
                    else -> Icons.Filled.FolderOpen
                }
                val iconTint = when {
                    file.isVideo -> CyanAccent
                    file.isPdf -> CoralError
                    file.isImage -> AmberWarning
                    file.isAudio -> EmeraldSuccess
                    else -> Color.LightGray
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .background(NavySurface, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(fileIcon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = "${file.formattedSize} • ${file.modifiedTime.take(10)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF90A4AE)
                    )
                }

                val typeLabel = when {
                    file.isVideo -> "VIDEO"
                    file.isPdf -> "PDF"
                    file.isImage -> "IMAGE"
                    file.isAudio -> "AUDIO"
                    else -> "FILE"
                }
                StatusPill(typeLabel)
            }

            // Real-time Download Progress Bar
            if (progressInfo != null && progressInfo.status == "DOWNLOADING") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Downloading • ${progressInfo.progressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanAccent,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = progressInfo.formattedSpeed,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB0BEC5)
                        )
                    }
                    LinearProgressIndicator(
                        progress = { progressInfo.progressPercent / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = CyanAccent,
                        trackColor = NavyBorder
                    )
                }
            } else if (progressInfo != null && progressInfo.status == "COMPLETED") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmeraldSuccess.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Downloaded & Integrity Verified (${progressInfo.sha256.take(12)}...)",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldSuccess,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else if (progressInfo != null && progressInfo.status == "FAILED") {
                Text(
                    text = "Download Failed: ${progressInfo.errorMessage}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralError
                )
            }

            // Action Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (file.isVideo) {
                    Button(
                        onClick = onQueueVideo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("queue_video_btn_${file.id}"),
                        colors = ButtonDefaults.buttonColors(containerColor = TurquoiseAccent, contentColor = NavyBackground)
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Queue for AI Editing & Upload", fontWeight = FontWeight.Bold)
                    }
                } else if (file.isPdf) {
                    OutlinedButton(
                        onClick = onInspectPdf,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inspect_pdf_btn_${file.id}"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                        border = ButtonDefaults.outlinedButtonBorder.copy(brush = androidx.compose.ui.graphics.SolidColor(CoralError))
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Inspect & Extract Video Links", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// TAB 1: Manual & PDF Link Ingest
// ----------------------------------------------------------------------------

@Composable
private fun ManualPdfIngestTab(
    viewModel: AuraViewModel,
    extractedLinks: List<String>,
    extractedPdfText: String,
    pdfMetadataMap: Map<String, com.example.data.remote.PdfMetadata>
) {
    var collectionHint by remember { mutableStateOf("Tech & AI Reels") }
    var rawUrlsText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Authorized PDF & Manual Link Ingest",
                subtitle = "Extract video links from PDF spreadsheets, Google Drive shares, or direct MP4 URLs",
                icon = Icons.Filled.Link
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NavyBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Paste Authorized Links or Sheet URLs",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    OutlinedTextField(
                        value = collectionHint,
                        onValueChange = { collectionHint = it },
                        label = { Text("Category / Niche Hint") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = NavyBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    OutlinedTextField(
                        value = rawUrlsText,
                        onValueChange = { rawUrlsText = it },
                        label = { Text("Paste Google Drive / MP4 Links (one per line)") },
                        placeholder = { Text("https://drive.google.com/file/d/1ZxYvWuTsRqPoNmLk/view\nhttps://...") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_drive_links_input"),
                        minLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = NavyBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    Button(
                        onClick = {
                            if (rawUrlsText.isNotBlank()) {
                                viewModel.ingestManualPdfOrUrl(collectionHint, rawUrlsText)
                                rawUrlsText = ""
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("extract_and_queue_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = NavyBackground)
                    ) {
                        Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Extract URLs & Queue Reels", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Extracted Links Preview Card
        if (extractedLinks.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TurquoiseAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Extracted Video URLs (${extractedLinks.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = CyanAccent
                            )
                            StatusPill("PARSED")
                        }

                        extractedLinks.forEachIndexed { idx, url ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(NavySurface, RoundedCornerShape(8.dp))
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${idx + 1}.", color = CyanAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(url, color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 1, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Inspected PDF Metadata Cards
        if (pdfMetadataMap.isNotEmpty()) {
            item {
                Text(
                    text = "PDF Inspection Details",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            items(pdfMetadataMap.entries.toList(), key = { it.key }) { (fileId, meta) ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NavyBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("PDF Title: ${meta.title.ifBlank { "Untitled" }}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("Author: ${meta.author.ifBlank { "Unknown" }} • Pages: ${meta.pageCount}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB0BEC5))
                        Text("Extracted Links: ${meta.extractedLinks.size}", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                    }
                }
            }
        }

        if (extractedPdfText.isNotBlank()) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, TurquoiseAccent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted PDF Text", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = CyanAccent)
                            StatusPill("${extractedPdfText.length} CHARS")
                        }
                        Text(
                            text = extractedPdfText.take(1600),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// TAB 2: Edit & SEO Pipeline
// ----------------------------------------------------------------------------

@Composable
private fun EditAndSeoTab(
    viewModel: AuraViewModel,
    driveJobs: List<com.example.data.local.DriveVideoJobEntity>,
    channels: List<com.example.data.model.ManagedChannel>
) {
    var languageChoice by remember { mutableStateOf("English + Urdu") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Reels Enhancement & Rights Gate",
                subtitle = "12-category detection, non-cropped 9:16 vertical render, bilingual SRT subtitles, and copyright gate",
                icon = Icons.Filled.VideoSettings
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NavyBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Target Subtitle & Narration Language", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("English + Urdu", "English", "Urdu", "Hindi", "Arabic", "Spanish").forEach { lang ->
                            FilterChip(
                                selected = languageChoice == lang,
                                onClick = { languageChoice = lang },
                                label = { Text(lang) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanAccent,
                                    selectedLabelColor = NavyBackground,
                                    containerColor = NavySurface,
                                    labelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }
        }

        if (driveJobs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.VideoSettings,
                    title = "No Drive Reels Queued Yet",
                    description = "Browse Google Drive in the 'Drive Files' tab or paste download links in 'Manual & PDF Ingest' to start."
                )
            }
        } else {
            items(driveJobs, key = { it.jobId }) { job ->
                val assignedChannel = channels.firstOrNull { it.id == job.assignedChannelId }?.channelTitle
                    ?: "Default YouTube Channel"

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = 1.dp,
                            color = if (job.copyrightRiskFlag && !job.rightsAuthorized) CoralError else NavyBorder,
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(job.originalFilename, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
                            StatusPill(job.uploadStatus)
                        }

                        // Category Filter Chips
                        Text("Category: ${job.detectedCategory}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = CyanAccent)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DriveToYouTubeFactory.SUPPORTED_CATEGORIES.forEach { cat ->
                                FilterChip(
                                    selected = job.detectedCategory == cat,
                                    onClick = { viewModel.updateDriveJobCategoryAndChannel(job, cat, job.assignedChannelId) },
                                    label = { Text(cat, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = TurquoiseAccent,
                                        selectedLabelColor = NavyBackground,
                                        containerColor = NavySurface,
                                        labelColor = Color(0xFFCFD8DC)
                                    )
                                )
                            }
                        }

                        Text("Assigned Channel: $assignedChannel • Playlist: ${job.assignedPlaylistId}", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB0BEC5))

                        if (job.seoTitle.isNotBlank()) {
                            Text("SEO Title: ${job.seoTitle}", style = MaterialTheme.typography.bodySmall, color = Color.White)
                            Text("Hook: ${job.hookText}", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                        }

                        if (job.sourceSha256.isNotBlank()) {
                            Text("SHA-256: ${job.sourceSha256}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF78909C), maxLines = 1)
                        }

                        // Copyright & Usage Rights Gate
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (job.copyrightRiskFlag && !job.rightsAuthorized) CoralError.copy(alpha = 0.15f) else NavySurface, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = job.rightsAuthorized,
                                onCheckedChange = { viewModel.setDriveJobRightsAuthorized(job.jobId, it) },
                                colors = CheckboxDefaults.colors(checkedColor = CyanAccent, checkmarkColor = NavyBackground)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (job.copyrightRiskFlag) "Watermark/Copyright Warning — Confirm Licensed Rights" else "Owner confirms usage rights for YouTube distribution",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (job.copyrightRiskFlag && !job.rightsAuthorized) CoralError else Color.White
                            )
                        }

                        // Edit / Render Button
                        Button(
                            onClick = { viewModel.editDriveJob(job, languageChoice) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("edit_reel_btn_${job.jobId}"),
                            colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = NavyBackground)
                        ) {
                            Icon(Icons.Filled.VideoSettings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (job.editedFilePath.isBlank()) "Enhance to 9:16 Vertical + SRT + SEO" else "Re-Render 9:16 Reel",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------------
// TAB 3: Calendar & YouTube Publish
// ----------------------------------------------------------------------------

@Composable
private fun CalendarPublishTab(
    viewModel: AuraViewModel,
    driveJobs: List<com.example.data.local.DriveVideoJobEntity>
) {
    var visibility by remember { mutableStateOf("private") }
    var scheduledIso by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "YouTube Shorts Publishing",
                subtitle = "Upload rendered Reels directly to your connected YouTube channel using existing verified OAuth",
                icon = Icons.Filled.Publish
            )
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavyCard),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NavyBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("YouTube Publishing Visibility", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("private", "unlisted", "public").forEach { vis ->
                            FilterChip(
                                selected = visibility == vis,
                                onClick = { visibility = vis },
                                label = { Text(vis.uppercase()) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanAccent,
                                    selectedLabelColor = NavyBackground,
                                    containerColor = NavySurface,
                                    labelColor = Color.White
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = scheduledIso,
                        onValueChange = { scheduledIso = it },
                        label = { Text("Scheduled Publish Time (ISO-8601, optional)") },
                        placeholder = { Text("2026-12-05T15:00:00Z") },
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanAccent,
                            unfocusedBorderColor = NavyBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                }
            }
        }

        if (driveJobs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Publish,
                    title = "No Rendered Reels to Publish",
                    description = "Edit and verify videos in the 'Edit & SEO' tab before publishing to YouTube."
                )
            }
        } else {
            items(driveJobs, key = { it.jobId }) { job ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavyCard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, NavyBorder, RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = job.seoTitle.ifBlank { job.originalFilename },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(job.uploadStatus)
                        }

                        if (job.youtubeUrl.isNotBlank()) {
                            Text("YouTube: ${job.youtubeUrl}", style = MaterialTheme.typography.bodySmall, color = CyanAccent)
                            Text("Views: ${job.viewsCount} • Watch Minutes: ${job.watchTimeMinutes} • Retention: ${job.retentionPercent.toInt()}%", style = MaterialTheme.typography.labelSmall, color = EmeraldSuccess)
                        }

                        if (job.lastError.isNotBlank()) {
                            Text("Upload Error: ${job.lastError}", style = MaterialTheme.typography.labelSmall, color = CoralError)
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.publishDriveJob(job, visibility, scheduledIso) },
                                enabled = job.editedFilePath.isNotBlank() && job.rightsAuthorized,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("publish_youtube_btn_${job.jobId}"),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = NavyBackground)
                            ) {
                                Icon(Icons.Filled.Publish, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (job.uploadStatus == "FAILED") "Retry Upload" else "Upload to YouTube Channel",
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (job.youtubeVideoId.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { viewModel.syncDriveJobAnalytics(job) },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TurquoiseAccent),
                                    border = ButtonDefaults.outlinedButtonBorder.copy(brush = androidx.compose.ui.graphics.SolidColor(TurquoiseAccent))
                                ) {
                                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sync Metrics")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
