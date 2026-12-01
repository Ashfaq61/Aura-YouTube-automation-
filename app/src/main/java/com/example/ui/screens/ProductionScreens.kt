package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.data.model.UiState
import com.example.data.remote.MoneyPrinterTurboClient
import com.example.data.remote.MptSubtitleStyle
import com.example.data.remote.MptVideoRequest
import com.example.ui.AuraViewModel
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoFactoryScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val trendsState by viewModel.trendsState.collectAsStateWithLifecycle()
    val workflow by viewModel.workflowState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val selectedChannelId by viewModel.selectedChannelId.collectAsStateWithLifecycle()
    val mptHealth by viewModel.mptHealth.collectAsStateWithLifecycle()
    val mptActiveTask by viewModel.mptActiveTask.collectAsStateWithLifecycle()
    val mptBgmTracks by viewModel.mptBgmTracks.collectAsStateWithLifecycle()
    val stockResults by viewModel.stockMediaResults.collectAsStateWithLifecycle()

    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val activeChannel = channels.firstOrNull { it.id == selectedChannelId } ?: channels.firstOrNull()
    val trends = (trendsState as? UiState.Success)?.data.orEmpty().take(5)

    var useMptEngine by remember { mutableStateOf(viewModel.mptClient.isConfigured()) }
    var showServerConfig by remember { mutableStateOf(!viewModel.mptClient.isConfigured()) }
    var mptUrlInput by remember {
        mutableStateOf(viewModel.mptClient.getServerUrl().ifBlank { "http://10.0.2.2:8080" })
    }
    var mptApiKeyInput by remember { mutableStateOf("") }

    var topic by remember { mutableStateOf("") }
    var scriptDraft by remember { mutableStateOf("") }
    var keywordsInput by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("9:16") }
    var language by remember { mutableStateOf(activeChannel?.targetLanguage ?: "English") }
    var batchCount by remember { mutableIntStateOf(1) }
    var voicePreset by remember { mutableStateOf(MoneyPrinterTurboClient.VOICE_PRESETS.first().first) }
    var videoSource by remember { mutableStateOf("pexels") }
    var stockSearchQuery by remember { mutableStateOf("") }
    var selectedStockUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var pickedMediaUris by remember { mutableStateOf<List<Uri>>(emptyList()) }

    var subtitleEnabled by remember { mutableStateOf(true) }
    var subtitlePosition by remember { mutableStateOf("bottom") }
    var subtitleFontSize by remember { mutableIntStateOf(56) }
    var subtitleColor by remember { mutableStateOf("#FFFFFF") }
    var subtitleStroke by remember { mutableStateOf("#000000") }
    var bgmType by remember { mutableStateOf("random") }
    var selectedBgmFile by remember { mutableStateOf("") }
    var bgmVolume by remember { mutableDoubleStateOf(0.20) }
    var autoSaveToDrive by remember { mutableStateOf(false) }
    var autoPublishYouTube by remember { mutableStateOf(false) }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris ->
        if (uris.isNotEmpty()) {
            pickedMediaUris = (pickedMediaUris + uris).distinct()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "AI & MoneyPrinterTurbo Video Studio",
                subtitle = "21-feature autonomous pipeline: Edge TTS voices, Pexels/Pixabay stock, Photo Picker media, styled subtitles, BGM & MP4 rendering.",
                icon = Icons.Filled.Movie
            )
        }

        // Engine & MoneyPrinterTurbo Backend Card
        item {
            StudioCard(
                highlightColor = if (mptHealth.reachable) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Render Engine", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        label = if (useMptEngine) mptHealth.status else "ON-DEVICE MEDIACODEC",
                        color = if (!useMptEngine || mptHealth.reachable) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.secondary
                        }
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = useMptEngine,
                        onClick = { useMptEngine = true },
                        label = { Text("MoneyPrinterTurbo Server") },
                        modifier = Modifier.testTag("engine_mpt_chip")
                    )
                    FilterChip(
                        selected = !useMptEngine,
                        onClick = { useMptEngine = false },
                        label = { Text("On-Device MediaCodec") },
                        modifier = Modifier.testTag("engine_local_chip")
                    )
                    OutlinedButton(
                        onClick = { showServerConfig = !showServerConfig },
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = null)
                        Text(if (showServerConfig) " Hide Config" else " Server Config")
                    }
                }

                AnimatedVisibility(visible = showServerConfig) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(mptHealth.message, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = mptUrlInput,
                            onValueChange = { mptUrlInput = it },
                            label = { Text("MoneyPrinterTurbo URL (Docker / LAN / HTTPS)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("mpt_server_url_input")
                        )
                        OutlinedTextField(
                            value = mptApiKeyInput,
                            onValueChange = { mptApiKeyInput = it },
                            label = { Text("Optional X-API-Key (Keystore Encrypted)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("mpt_api_key_input")
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.saveMptConfig(mptUrlInput, mptApiKeyInput) },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("mpt_save_test_btn")
                            ) {
                                Icon(Icons.Filled.NetworkCheck, contentDescription = null)
                                Text(" Save & Test")
                            }
                            OutlinedButton(
                                onClick = { viewModel.refreshMptHealth() },
                                enabled = !isBusy,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("Probe /ping")
                            }
                        }
                    }
                }
            }
        }

        // Video Creation Studio Form
        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text("Video Topic / Subject") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("video_topic_input")
                )

                if (trends.isNotEmpty()) {
                    Text("Quick-Pick from Live Trends:", style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        trends.forEach { trend ->
                            FilterChip(
                                selected = topic == trend.topic,
                                onClick = { topic = trend.topic },
                                label = { Text(trend.topic.take(28)) }
                            )
                        }
                    }
                }

                // Inline Script Generation & Editing
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.generateMptOrAiScript(topic, language) { generated ->
                                scriptDraft = generated
                            }
                        },
                        enabled = !isBusy && topic.isNotBlank(),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("generate_script_btn")
                    ) {
                        Icon(Icons.Filled.Description, contentDescription = null)
                        Text(" Generate Script First")
                    }
                }
                OutlinedTextField(
                    value = scriptDraft,
                    onValueChange = { scriptDraft = it },
                    label = { Text("Narration Script (Optional — edit before render)") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("video_script_input")
                )

                Text("Aspect Ratio & Format", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "9:16" to "9:16 Shorts",
                        "16:9" to "16:9 Long-Form",
                        "1:1" to "1:1 Square"
                    ).forEach { (aspect, label) ->
                        FilterChip(
                            selected = format == aspect,
                            onClick = { format = aspect },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Language", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("English", "Urdu", "Roman Urdu", "Hindi", "Arabic").forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang) }
                        )
                    }
                }

                if (useMptEngine) {
                    Text("Batch Count (1–5)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { count ->
                            FilterChip(
                                selected = batchCount == count,
                                onClick = { batchCount = count },
                                label = { Text("${count}x") }
                            )
                        }
                    }

                    Text("Voice Preset (Edge TTS Free Neural)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MoneyPrinterTurboClient.VOICE_PRESETS.forEach { (voiceId, label) ->
                            FilterChip(
                                selected = voicePreset == voiceId,
                                onClick = { voicePreset = voiceId },
                                label = { Text(label.substringBefore(" •")) }
                            )
                        }
                    }

                    Text("Stock & Custom Media Source", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("pexels" to "Pexels Stock", "pixabay" to "Pixabay Stock", "local" to "Picked Media").forEach { (src, lbl) ->
                            FilterChip(
                                selected = videoSource == src,
                                onClick = { videoSource = src },
                                label = { Text(lbl) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = keywordsInput,
                        onValueChange = { keywordsInput = it },
                        label = { Text("Stock Search Keywords (comma-separated, optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = stockSearchQuery,
                            onValueChange = { stockSearchQuery = it },
                            label = { Text("Live Pexels/Pixabay Clip Search") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val src = if (videoSource == "pixabay") "pixabay" else "pexels"
                                viewModel.searchStockVideosForStudio(src, stockSearchQuery.ifBlank { topic })
                            },
                            enabled = !isBusy,
                            modifier = Modifier.height(54.dp)
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search Stock Clips")
                        }
                    }

                    if (stockResults.isNotEmpty()) {
                        Text("Tap clips to attach (${selectedStockUrls.size} selected):", style = MaterialTheme.typography.labelSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            stockResults.forEach { item ->
                                val isPicked = item.url in selectedStockUrls
                                FilterChip(
                                    selected = isPicked,
                                    onClick = {
                                        selectedStockUrls = if (isPicked) {
                                            selectedStockUrls - item.url
                                        } else {
                                            selectedStockUrls + item.url
                                        }
                                    },
                                    label = { Text("${item.author.take(12)} (${item.durationSec}s)") }
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            mediaPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_custom_media_btn")
                    ) {
                        Icon(Icons.Filled.PermMedia, contentDescription = null)
                        Text(" Pick Local Clips/Photos (${pickedMediaUris.size} selected)")
                    }

                    // Subtitle Styling Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Burned-in Subtitles & Styling", style = MaterialTheme.typography.labelMedium)
                        Switch(checked = subtitleEnabled, onCheckedChange = { subtitleEnabled = it })
                    }
                    if (subtitleEnabled) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("top", "center", "bottom").forEach { pos ->
                                FilterChip(
                                    selected = subtitlePosition == pos,
                                    onClick = { subtitlePosition = pos },
                                    label = { Text("Pos: $pos") }
                                )
                            }
                            listOf(42, 56, 72).forEach { sz ->
                                FilterChip(
                                    selected = subtitleFontSize == sz,
                                    onClick = { subtitleFontSize = sz },
                                    label = { Text("${sz}px") }
                                )
                            }
                            listOf("#FFFFFF" to "White", "#FFE600" to "Yellow", "#00E5FF" to "Cyan").forEach { (hex, name) ->
                                FilterChip(
                                    selected = subtitleColor == hex,
                                    onClick = { subtitleColor = hex },
                                    label = { Text(name) }
                                )
                            }
                        }
                    }

                    // BGM Controls
                    Text("Background Music (BGM)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("random" to "Random BGM", "custom" to "Server Track", "none" to "No BGM").forEach { (t, lbl) ->
                            FilterChip(
                                selected = bgmType == t,
                                onClick = { bgmType = t },
                                label = { Text(lbl) }
                            )
                        }
                        listOf(0.15, 0.25, 0.40).forEach { vol ->
                            FilterChip(
                                selected = bgmVolume == vol,
                                onClick = { bgmVolume = vol },
                                label = { Text("Vol ${(vol * 100).toInt()}%") }
                            )
                        }
                    }
                    if (bgmType == "custom" && mptBgmTracks.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            mptBgmTracks.take(6).forEach { track ->
                                FilterChip(
                                    selected = selectedBgmFile == track,
                                    onClick = { selectedBgmFile = track },
                                    label = { Text(track.take(22)) }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Save MP4 to Google Drive", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = autoSaveToDrive, onCheckedChange = { autoSaveToDrive = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Upload Private Draft to YouTube", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = autoPublishYouTube, onCheckedChange = { autoPublishYouTube = it })
                    }
                }

                if (workflow.running || mptActiveTask != null) {
                    val activeTask = mptActiveTask
                    val progressFraction = if (activeTask != null && useMptEngine && workflow.running) {
                        (activeTask.progress / 100f).coerceIn(0f, 1f)
                    } else {
                        (workflow.currentStep / 15f).coerceIn(0f, 1f)
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(workflow.statusMessage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }

                Button(
                    onClick = {
                        if (topic.isNotBlank()) {
                            if (useMptEngine) {
                                viewModel.produceVideoWithMoneyPrinterTurbo(
                                    spec = MptVideoRequest(
                                        videoSubject = topic.trim(),
                                        videoScript = scriptDraft.trim(),
                                        videoTerms = keywordsInput.trim(),
                                        videoAspect = format,
                                        videoCount = batchCount,
                                        videoSource = videoSource,
                                        videoLanguage = language,
                                        voiceName = voicePreset,
                                        bgmType = bgmType,
                                        bgmFile = if (bgmType == "custom") selectedBgmFile else "",
                                        bgmVolume = bgmVolume,
                                        subtitleStyle = MptSubtitleStyle(
                                            enabled = subtitleEnabled,
                                            position = subtitlePosition,
                                            fontSize = subtitleFontSize,
                                            textForeColor = subtitleColor,
                                            strokeColor = subtitleStroke
                                        ),
                                        customMaterials = selectedStockUrls
                                    ),
                                    customMediaUris = pickedMediaUris,
                                    channelId = activeChannel?.id.orEmpty(),
                                    autoUploadToDrive = autoSaveToDrive,
                                    autoPublishPrivateToYouTube = autoPublishYouTube
                                )
                            } else {
                                val legacyFmt = when (format) {
                                    "16:9" -> "LONG_FORM_16_9"
                                    "1:1" -> "EXPLAINER"
                                    else -> "SHORTS_9_16"
                                }
                                viewModel.produceVideo(topic, legacyFmt, language, activeChannel?.id.orEmpty())
                            }
                        }
                    },
                    enabled = !isBusy && topic.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("produce_video_button")
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                    Text(
                        if (useMptEngine) {
                            "  Render ${batchCount}x Video via MoneyPrinterTurbo"
                        } else {
                            "  Produce Full Video & Render MP4"
                        }
                    )
                }
            }
        }

        val jobs = (productionsState as? UiState.Success)?.data.orEmpty()
        if (jobs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Movie,
                    title = "No Video Productions Yet",
                    description = "Enter a topic above to generate script, voiceover, scene art, MP4 render, thumbnail, and SEO."
                )
            }
        }

        items(jobs, key = { it.id }) { job ->
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(job.seoTitle.ifBlank { job.topic }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    StatusPill(
                        label = job.stage,
                        color = when (job.stage) {
                            "PUBLISHED", "QA_PASSED" -> MaterialTheme.colorScheme.tertiary
                            "FAILED" -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.secondary
                        }
                    )
                }
                Text("${job.format} • ${job.language} • Cost: $${String.format("%.3f", job.costUsd)}", style = MaterialTheme.typography.labelSmall)
                if (job.copyrightRiskNotes.isNotBlank()) {
                    Text("QA & Policy: ${job.copyrightRiskNotes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (job.errorMessage.isNotBlank()) {
                    Text("Error: ${job.errorMessage}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val mp4Exists = job.localMp4Path.isNotBlank() && File(job.localMp4Path).exists()
                    if (mp4Exists) {
                        OutlinedButton(
                            onClick = {
                                val file = File(job.localMp4Path)
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "video/mp4")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Text(" Play")
                        }
                        OutlinedButton(
                            onClick = { viewModel.saveVideoJobToGoogleDrive(job) },
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.Backup, contentDescription = null)
                            Text(" Drive")
                        }
                    }
                    Button(
                        onClick = { viewModel.publishJobToYouTube(job, "private", null) },
                        enabled = !isBusy && mp4Exists,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null)
                        Text(" YouTube")
                    }
                }
            }
        }
    }
}

@Composable
fun ScriptStudioScreen(viewModel: AuraViewModel) {
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val jobs = (productionsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Video Editor & Script Studio",
                subtitle = "Edit opening hooks, refine multi-language narration, inspect fact-checks & re-render playable H.264+AAC MP4s.",
                icon = Icons.Filled.Description
            )
        }
        if (jobs.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.Description, "No Scripts Yet", "Create a production in AI Video Factory to edit scripts and re-render videos here.")
            }
        }
        items(jobs, key = { it.id }) { job ->
            var editedScript by remember(job.id, job.script) { mutableStateOf(job.script) }
            var editedHook by remember(job.id, job.hook) { mutableStateOf(job.hook) }
            StudioCard {
                Text(job.topic, style = MaterialTheme.typography.titleMedium)
                StatusPill("${job.language} • ${job.format} • ${job.stage}")
                if (job.factCheckNotes.isNotBlank()) {
                    Text("Fact Check: ${job.factCheckNotes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
                OutlinedTextField(
                    value = editedHook,
                    onValueChange = { editedHook = it },
                    label = { Text("Opening Hook (0-5s)") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = editedScript,
                    onValueChange = { editedScript = it },
                    label = { Text("Full Narration Script") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.updateProductionJob(job.copy(hook = editedHook, script = editedScript)) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Save Draft")
                    }
                    Button(
                        onClick = { viewModel.reRenderEditedVideo(job, editedHook, editedScript) },
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Text("Re-Render MP4")
                    }
                }
            }
        }
    }
}

@Composable
fun ThumbnailStudioScreen(viewModel: AuraViewModel) {
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val jobs = (productionsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Thumbnail Studio",
                subtitle = "High-contrast Nano Banana 2.1 thumbnails, honest hook text & A/B title testing variants.",
                icon = Icons.Filled.Image
            )
        }
        if (jobs.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.Image, "No Thumbnails Yet", "Start a video job in AI Video Factory to generate custom 16:9 thumbnails.")
            }
        }
        items(jobs, key = { it.id }) { job ->
            StudioCard {
                Text(job.seoTitle.ifBlank { job.topic }, style = MaterialTheme.typography.titleMedium)
                if (job.thumbnailText.isNotBlank()) {
                    StatusPill("Overlay: ${job.thumbnailText}", MaterialTheme.colorScheme.secondary)
                }
                val thumbFile = File(job.localThumbnailPath)
                if (job.localThumbnailPath.isNotBlank() && thumbFile.exists()) {
                    Image(
                        painter = rememberAsyncImagePainter(thumbFile),
                        contentDescription = "Generated YouTube thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))
                    )
                }
                if (job.abTitleVariants.isNotEmpty()) {
                    Text("A/B Test Title Variants:", style = MaterialTheme.typography.labelLarge)
                    job.abTitleVariants.forEachIndexed { i, title ->
                        Text("${i + 1}. $title", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Button(
                    onClick = { viewModel.regenerateThumbnailForJob(job) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Regenerate AI Thumbnail")
                }
            }
        }
    }
}

@Composable
fun SeoStudioScreen(viewModel: AuraViewModel) {
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val jobs = (productionsState as? UiState.Success)?.data.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Autonomous SEO Studio",
                subtitle = "Research-backed titles, descriptions, tags, hashtags, chapters & pinned comment suggestions.",
                icon = Icons.Filled.Tag
            )
        }
        if (jobs.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.Tag, "No SEO Packages Yet", "Run AI Video Factory to populate research-driven SEO packages.")
            }
        }
        items(jobs, key = { it.id }) { job ->
            var title by remember(job.id, job.seoTitle) { mutableStateOf(job.seoTitle) }
            var desc by remember(job.id, job.seoDescription) { mutableStateOf(job.seoDescription) }
            var pinned by remember(job.id, job.pinnedComment) { mutableStateOf(job.pinnedComment) }
            StudioCard {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("SEO Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = pinned, onValueChange = { pinned = it }, label = { Text("Pinned Comment") }, modifier = Modifier.fillMaxWidth())
                if (job.seoTags.isNotEmpty()) {
                    Text("Tags: ${job.seoTags.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (job.chaptersText.isNotBlank()) {
                    Text("Chapters:\n${job.chaptersText}", style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { viewModel.updateProductionJob(job.copy(seoTitle = title, seoDescription = desc, pinnedComment = pinned)) },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Update SEO Metadata")
                }
            }
        }
    }
}
