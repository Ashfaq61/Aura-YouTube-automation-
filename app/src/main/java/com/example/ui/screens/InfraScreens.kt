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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.UiState
import com.example.ui.AuraViewModel

@Composable
fun ToolMarketplaceScreen(viewModel: AuraViewModel) {
    val toolsState by viewModel.discoveredToolsState.collectAsStateWithLifecycle()
    val upgradeHistory by viewModel.upgradeHistory.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    var searchQuery by remember { mutableStateOf("Wan2.2 OR Kokoro TTS OR LTX-Video") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "Autonomous Tool & Upgrade Lab",
                subtitle = "Inspect GitHub & Hugging Face open-source projects for license, security & hardware compatibility. Never runs untrusted code.",
                icon = Icons.Filled.Build
            )
        }

        item {
            StudioCard(highlightColor = MaterialTheme.colorScheme.primary) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("Search GitHub & Hugging Face") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("tool_search_input")
                )
                Button(
                    onClick = { viewModel.discoverOpenSourceTools(searchQuery) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("discover_tools_button")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null)
                    Text("  Inspect Live Repositories & Models")
                }
            }
        }

        val list = (toolsState as? UiState.Success)?.data.orEmpty()
        if (list.isEmpty()) {
            item {
                EmptyStateCard(Icons.Filled.Build, "No Inspected Projects Yet", "Search GitHub and Hugging Face above to generate security & compatibility reports.")
            }
        }

        items(list, key = { it.id }) { tool ->
            StudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(tool.name, style = MaterialTheme.typography.titleMedium)
                        Text("${tool.sourcePlatform} • ${tool.license} • ★ ${tool.stars}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Switch(
                        checked = tool.enabled,
                        onCheckedChange = { viewModel.toggleToolEnabled(tool, it) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        label = tool.securityStatus,
                        color = if (tool.securityStatus == "INSPECTED_SAFE") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    )
                    StatusPill(tool.hardwareReq)
                }
                Text(tool.compatibilityResult, style = MaterialTheme.typography.bodySmall)
                if (tool.technicalReport.isNotBlank()) {
                    Text(tool.technicalReport, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (upgradeHistory.isNotEmpty()) {
            item {
                Text("Upgrade & Rollback History", style = MaterialTheme.typography.titleMedium)
            }
            items(upgradeHistory, key = { it.upgradeId }) { entry ->
                StudioCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${entry.toolName} (${entry.platform})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        StatusPill(entry.status, if (entry.status == "APPLIED") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary)
                    }
                    Text(entry.sandboxReport, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ApiKeyCenterScreen(viewModel: AuraViewModel) {
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val diag by com.example.core.FirebaseDiagnostics.state.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ScreenSectionHeader(
                title = "API Key & Provider Center",
                subtitle = "Android Keystore AES-256-GCM encrypted slots, live connection tests, model discovery, automatic fallback & cost tracking.",
                icon = Icons.Filled.Key
            )
        }

        item {
            StudioCard(highlightColor = if (diag.apiKeysConfiguredCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Encrypted Key Vault Status", style = MaterialTheme.typography.titleMedium)
                    StatusPill(
                        label = "${diag.apiKeysConfiguredCount} KEY(S) STORED",
                        color = if (diag.apiKeysConfiguredCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                    )
                }
                Text(diag.apiKeysDetail, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Auto-Fallback Order: Firebase AI Logic -> Gemini Direct -> Ollama Local -> Groq -> OpenRouter -> DeepSeek -> OpenAI-Compatible. Keys are stored only in Android Keystore and never logged.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(providers, key = { it.providerId }) { provider ->
            var keyInput by remember(provider.providerId) { mutableStateOf("") }
            var baseUrl by remember(provider.providerId, provider.baseUrl) { mutableStateOf(provider.baseUrl) }
            var model by remember(provider.providerId, provider.defaultModel) { mutableStateOf(provider.defaultModel) }
            var enabled by remember(provider.providerId, provider.enabled) { mutableStateOf(provider.enabled) }

            StudioCard(highlightColor = if (provider.lastStatus == "CONNECTED" || provider.lastStatus == "BUILT_IN" || provider.lastStatus == "LOCAL_READY") MaterialTheme.colorScheme.tertiary else null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(provider.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${provider.category} • Requests: ${provider.totalRequests} • Spend: $${String.format("%.4f", provider.totalSpendUsd)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        label = provider.lastStatus,
                        color = when (provider.lastStatus) {
                            "CONNECTED", "BUILT_IN", "LOCAL_READY" -> MaterialTheme.colorScheme.tertiary
                            "RATE_LIMITED" -> MaterialTheme.colorScheme.secondary
                            "ERROR" -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        }
                    )
                    if (provider.requiresApiKey) {
                        StatusPill("Vault: ${viewModel.vault.getMaskedPreview(provider.providerId)}")
                    } else {
                        StatusPill("No API Key Needed")
                    }
                    val pricingLabel = when {
                        provider.estimatedCostPer1kUnits > 0.0 -> "Paid API (~$${String.format("%.4f", provider.estimatedCostPer1kUnits)}/1K)"
                        provider.requiresApiKey -> "Key Quota"
                        else -> "Free / Local"
                    }
                    StatusPill(
                        label = pricingLabel,
                        color = if (provider.estimatedCostPer1kUnits > 0.0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                    )
                }

                if (provider.availableModelsCsv.isNotBlank()) {
                    Text(
                        "Models: ${provider.availableModelsCsv.split(",").take(5).joinToString(", ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (provider.lastError.isNotBlank()) {
                    Text(provider.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                if (provider.requiresApiKey) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("Enter New API Key / Token (Encrypted in Keystore)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("api_key_input_${provider.providerId}")
                    )
                }
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Endpoint URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("provider_url_input_${provider.providerId}")
                )
                if (provider.providerId == "ollama_local") {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { baseUrl = "http://10.0.2.2:11434" },
                            modifier = Modifier.weight(1f).testTag("ollama_preset_emulator")
                        ) { Text("Emulator 10.0.2.2") }
                        OutlinedButton(
                            onClick = { baseUrl = "http://127.0.0.1:11434" },
                            modifier = Modifier.weight(1f).testTag("ollama_preset_localhost")
                        ) { Text("Local 127.0.0.1") }
                        OutlinedButton(
                            onClick = { baseUrl = "http://192.168.1.100:11434" },
                            modifier = Modifier.weight(1f).testTag("ollama_preset_lan")
                        ) { Text("LAN 192.168.x") }
                    }
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Active Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            viewModel.saveApiKey(provider.providerId, keyInput, baseUrl, model, enabled)
                            keyInput = ""
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Text(" Save")
                    }
                    OutlinedButton(
                        onClick = {
                            viewModel.testProvider(
                                provider.copy(
                                    baseUrl = baseUrl.trim(),
                                    defaultModel = model.trim(),
                                    enabled = enabled
                                )
                            )
                        },
                        enabled = !isBusy,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) {
                        Icon(Icons.Filled.NetworkCheck, contentDescription = null)
                        Text(" Test")
                    }
                    if (provider.requiresApiKey && viewModel.vault.hasSecret(provider.providerId)) {
                        OutlinedButton(
                            onClick = { viewModel.deleteApiKey(provider.providerId) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete API Key")
                        }
                    }
                }
            }
        }
    }
}
