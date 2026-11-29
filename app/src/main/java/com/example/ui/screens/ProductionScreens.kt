package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.rememberAsyncImagePainter
import com.example.data.model.UiState
import com.example.ui.AuraViewModel
import java.io.File

@Composable
fun VideoFactoryScreen(viewModel: AuraViewModel) {
    val context = LocalContext.current
    val productionsState by viewModel.productionsState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val workflow by viewModel.workflowState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val selectedChannelId by viewModel.selectedChannelId.collectAsStateWithLifecycle()
    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val activeChannel = channels.firstOrNull { it.id == selectedChannelId } ?: channels.firstOrNull()

    var topic by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("SHORTS_9_16") }
    var language by remember { mutableStateOf(activeChannel?.targetLanguage ?: "English") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "AI Video Factory",
                subtitle = "Fact-check, script, voiceover (EN/UR/HI), AI imagery, H.264 MP4 render, subtitles & QA.",
                icon = Icons.Filled.Movie
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text("Original Video Topic") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("video_topic_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SHORTS_9_16", "LONG_FORM_16_9", "EXPLAINER").forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt.replace("_", " ")) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("English", "Urdu", "Roman Urdu", "Hindi").forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang) }
                        )
                    }
                }
                if (workflow.running) {
                    LinearProgressIndicator(
                        progress = { (workflow.currentStep / 15f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(workflow.statusMessage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Button(
                    onClick = {
                        if (topic.isNotBlank()) {
                            viewModel.produceVideo(topic, format, language, activeChannel?.id.orEmpty())
                        }
                    },
                    enabled = !isBusy && topic.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("produce_video_button")
                ) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                    Text("  Produce Full Video & Render MP4")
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
                            Text(" Play MP4")
                        }
                    }
                    Button(
                        onClick = { viewModel.publishJobToYouTube(job, "private", null) },
                        enabled = !isBusy && mp4Exists,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null)
                        Text(" Upload")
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
