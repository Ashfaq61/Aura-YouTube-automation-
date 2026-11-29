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
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.AuraViewModel
import java.util.Locale

@Composable
fun TrendDiscoveryScreen(
    viewModel: AuraViewModel,
    onNavigateToFactory: () -> Unit
) {
    val trendsState by viewModel.trendsState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull()

    var nicheQuery by remember { mutableStateOf(activeChannel?.niche ?: "Artificial Intelligence") }
    var subredditInput by remember { mutableStateOf("technology") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Autonomous Trend Discovery",
                subtitle = "Live Google Trends RSS, Reddit JSON, Google News & AI synthesis scoring momentum, copyright risk & demand.",
                icon = Icons.Filled.TrendingUp
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                OutlinedTextField(
                    value = nicheQuery,
                    onValueChange = { nicheQuery = it },
                    label = { Text("Niche / Topic Seed") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("trend_niche_input")
                )
                OutlinedTextField(
                    value = subredditInput,
                    onValueChange = { subredditInput = it },
                    label = { Text("Reddit Community (e.g. technology, science)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.scanLiveTrends(nicheQuery, subredditInput, activeChannel?.id.orEmpty()) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scan_trends_button")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null)
                    Text("  Scan Live Trends & Score Opportunities")
                }
            }
        }

        item {
            UiStateGate(trendsState) { trends ->
                if (trends.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.TrendingUp,
                        title = "Opportunity Database Empty",
                        description = "Run a live multi-source scan above to rank emerging YouTube topics."
                    )
                }
            }
        }

        val list = (trendsState as? UiState.Success)?.data.orEmpty().sortedByDescending { it.overallRankScore }
        items(list, key = { it.id }) { trend ->
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill("${trend.source} • ${trend.format}")
                    StatusPill(
                        label = String.format(Locale.US, "RANK %.1f", trend.overallRankScore),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Text(trend.topic, style = MaterialTheme.typography.titleMedium)
                Text(trend.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Momentum", "${trend.momentumScore.toInt()}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    MetricTile("Demand", "${trend.demandScore.toInt()}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                    MetricTile("Originality", "${trend.originalityScore.toInt()}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                    MetricTile("CopyRisk", "${trend.copyrightRiskScore.toInt()}%", MaterialTheme.colorScheme.error, Modifier.weight(1f))
                }
                Button(
                    onClick = {
                        viewModel.produceVideo(
                            topic = trend.topic,
                            format = trend.format,
                            language = activeChannel?.targetLanguage ?: "English",
                            channelId = activeChannel?.id.orEmpty()
                        )
                        onNavigateToFactory()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Filled.MovieCreation, contentDescription = null)
                    Text("  Send to AI Video Factory")
                }
            }
        }
    }
}

@Composable
fun CompetitorResearchScreen(viewModel: AuraViewModel) {
    val competitorsState by viewModel.competitorsState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val activeChannel = (channelsState as? UiState.Success)?.data?.firstOrNull()

    var compName by remember { mutableStateOf("") }
    var niche by remember { mutableStateOf(activeChannel?.niche ?: "Tech Explainers") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Competitor Intelligence",
                subtitle = "Analyze public upload cadence, thumbnail patterns, audience questions & content gaps for original strategy.",
                icon = Icons.Filled.Groups
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.secondary) {
                OutlinedTextField(
                    value = compName,
                    onValueChange = { compName = it },
                    label = { Text("Competitor Channel Name or Topic Leader") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("competitor_name_input")
                )
                OutlinedTextField(
                    value = niche,
                    onValueChange = { niche = it },
                    label = { Text("Niche") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { viewModel.analyzeCompetitor(compName, niche, activeChannel?.id.orEmpty()) },
                    enabled = !isBusy && compName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_competitor_button")
                ) {
                    Text("Analyze Public Strategy & Content Gaps")
                }
            }
        }

        item {
            UiStateGate(competitorsState) { list ->
                if (list.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.Groups,
                        title = "No Competitor Reports Yet",
                        description = "Enter a creator name above to uncover underserved viewer questions and original angles."
                    )
                }
            }
        }

        val list = (competitorsState as? UiState.Success)?.data.orEmpty()
        items(list, key = { it.id }) { comp ->
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(comp.competitorName, style = MaterialTheme.typography.titleLarge)
                        Text("${comp.niche} • ${comp.uploadFrequency} • ~${comp.avgDurationSec}s", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill("${comp.engagementRate}% Eng.")
                }
                if (comp.thumbnailPatterns.isNotBlank()) {
                    Text("Thumbnail Pattern: ${comp.thumbnailPatterns}", style = MaterialTheme.typography.bodySmall)
                }
                if (comp.contentGaps.isNotEmpty()) {
                    Text("Audience Content Gaps:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    comp.contentGaps.forEach { gap ->
                        Text("• $gap", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (comp.originalStrategy.isNotBlank()) {
                    Text("Original AURA Strategy:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                    Text(comp.originalStrategy, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
