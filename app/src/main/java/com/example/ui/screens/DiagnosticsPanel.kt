package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.FirebaseDiagnosticSnapshot
import com.example.core.FirebaseDiagnostics
import com.example.data.local.ProviderConfigEntity

@Composable
fun LiveInfrastructureDiagnosticsPanel(
    diag: FirebaseDiagnosticSnapshot,
    packageName: String,
    providers: List<ProviderConfigEntity>,
    isBusy: Boolean,
    onTestAgain: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioCard(highlightColor = if (diag.firebaseConnected && diag.geminiConnected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Live Service Health", style = MaterialTheme.typography.titleMedium)
                StatusPill(
                    label = if (diag.lastDiagnosticsRunMs > 0L) "VERIFIED" else "PENDING PROBE",
                    color = if (diag.lastDiagnosticsRunMs > 0L) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary
                )
            }
            Text(
                "Package: ${diag.packageName.ifBlank { packageName }} • Target Firebase: ${diag.expectedProjectId}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "Detected Firebase: ${diag.firebaseProjectId.ifBlank { "None (google-services.json missing)" }} • Last Check: ${FirebaseDiagnostics.formatTimestamp(diag.lastDiagnosticsRunMs)}",
                style = MaterialTheme.typography.bodySmall
            )
            if (diag.firebaseProjectId.isNotBlank() && !diag.projectMatchesTarget) {
                Text(
                    "Warning: Bundled google-services.json points to '${diag.firebaseProjectId}' instead of '${diag.expectedProjectId}'. Replace app/google-services.json for production.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Button(
                onClick = onTestAgain,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("diagnostics_test_again_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Test Again")
                Text(if (isBusy) "  Running Live Probes..." else "  Test Again")
            }
        }

        DiagnosticServiceRowCard(
            title = "1. Firebase & Cloud Firestore",
            status = diag.firebaseProbeStatus,
            positive = diag.firebaseConnected,
            detail = "${diag.firebaseProbeDetail}\nCRUD Probe [${diag.firestoreWriteStatus}]: ${diag.firestoreWriteDetail}",
            lastSuccessMs = diag.firebaseLastSuccessMs,
            extra = buildString {
                append("FirebaseApp: ${if (diag.firebaseAppInitialized) "Initialized" else "Not Initialized"}")
                append(" • DB: ${diag.firestoreDatabaseId.ifBlank { "(default)" }} (${diag.firestoreRegion})")
                if (diag.syncedCollectionCounts.isNotEmpty()) {
                    val summary = diag.syncedCollectionCounts.entries.joinToString(", ") { "${it.key}=${it.value}" }
                    append("\nSynced Collections: $summary")
                }
            }
        )

        DiagnosticServiceRowCard(
            title = "2. Google Login (Credential Manager)",
            status = if (diag.authSignedIn) "SIGNED_IN" else diag.googleLoginStatus,
            positive = diag.googleLoginStatus == "CONFIGURED" || diag.authSignedIn,
            detail = diag.googleLoginDetail,
            lastSuccessMs = 0L,
            extra = if (diag.authSignedIn) "Active user: ${diag.authUserEmail.ifBlank { "Authenticated" }}" else "Guest / Local Studio Mode available"
        )

        DiagnosticServiceRowCard(
            title = "3. Gemini AI (Firebase AI Logic & Direct API)",
            status = diag.geminiProbeStatus,
            positive = diag.geminiConnected,
            detail = diag.geminiProbeDetail,
            lastSuccessMs = diag.geminiLastSuccessMs,
            extra = "App Check: ${diag.appCheckMode} • Firebase AI Ready: ${diag.firebaseAiReady}"
        )

        DiagnosticServiceRowCard(
            title = "4. Ollama Local AI (/api/tags & /api/chat)",
            status = diag.ollamaProbeStatus,
            positive = diag.ollamaConnected,
            detail = diag.ollamaProbeDetail,
            lastSuccessMs = diag.ollamaLastSuccessMs,
            extra = "Supports Emulator 10.0.2.2, Local 127.0.0.1, LAN IP, or HTTPS host"
        )

        DiagnosticServiceRowCard(
            title = "5. Encrypted API Key Vault",
            status = diag.apiKeysStatus,
            positive = diag.apiKeysConfiguredCount > 0,
            detail = diag.apiKeysDetail,
            lastSuccessMs = 0L,
            extra = "Healthy providers: ${providers.count { it.lastStatus in setOf("CONNECTED", "BUILT_IN", "LOCAL_READY") }} / ${providers.size}"
        )

        DiagnosticServiceRowCard(
            title = "6. Device Network & Runtime",
            status = diag.networkStatus,
            positive = diag.networkOnline,
            detail = "Transport: ${diag.networkTransport.ifBlank { "None" }}",
            lastSuccessMs = 0L,
            extra = "Android SDK ${Build.VERSION.SDK_INT} (${Build.MODEL}) • MediaCodec H.264+AAC"
        )

        DiagnosticServiceRowCard(
            title = "7. Google Drive OAuth & Pipeline",
            status = diag.driveAuthStatus,
            positive = diag.driveConnected,
            detail = if (diag.driveConnected) "Google Drive OAuth session active (Browse, PDF extract, SHA-256 download & upload)." else "Google Drive disconnected. Connect in Drive Reels Studio.",
            lastSuccessMs = 0L,
            extra = "Least-privilege scopes: drive.readonly (opt-in drive.file for uploads)"
        )

        DiagnosticServiceRowCard(
            title = "8. MoneyPrinterTurbo Autonomous Video Server",
            status = diag.mptStatus,
            positive = diag.mptConnected,
            detail = diag.mptDetail,
            lastSuccessMs = 0L,
            extra = if (diag.mptConfigured) "Server URL saved in encrypted Keystore" else "Configure Docker/LAN URL in Video Factory -> MoneyPrinterTurbo"
        )

        StudioCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("APK Signing & OAuth Troubleshooting", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StatusPill(
                    label = diag.signingCertificateRole,
                    color = when (diag.signingCertificateRole) {
                        "PRODUCTION_VERIFIED" -> MaterialTheme.colorScheme.tertiary
                        "DEBUG_CERT" -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.error
                    }
                )
            }
            if (diag.apkSha1.isNotBlank()) {
                Text("Runtime APK SHA-1: ${diag.apkSha1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text("Approved Release SHA-1: ${diag.expectedProductionSha1}", style = MaterialTheme.typography.labelSmall)
            Text("Expected Debug SHA-1: ${diag.expectedDebugSha1}", style = MaterialTheme.typography.labelSmall)
            if (diag.apkSha256.isNotBlank()) {
                Text("Runtime APK SHA-256: ${diag.apkSha256}", style = MaterialTheme.typography.labelSmall)
            }
            if (diag.lastInitError.isNotBlank()) {
                Text("Last Init Note: ${diag.lastInitError}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Text(
                "• Google Login / Signing Lock: Production release builds require the original upload keystore (${diag.expectedProductionSha1}) in CI secrets (ANDROID_KEYSTORE_BASE64). Debug builds use the locked debug cert (${diag.expectedDebugSha1}).\n" +
                    "• Gemini AI fix: Add Firebase App Check debug/Play Integrity token or enter a Gemini Direct API key in API Key Center.\n" +
                    "• Ollama fix: Start Ollama with OLLAMA_HOST=0.0.0.0:11434 for LAN/emulator access, run 'ollama pull qwen2.5:7b', and tap Test.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        StudioCard {
            Text("Redacted Diagnostic Logs (${diag.diagnosticLogs.size})", style = MaterialTheme.typography.titleMedium)
            if (diag.diagnosticLogs.isEmpty()) {
                Text("Tap 'Test Again' above to capture live connection probe logs.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                diag.diagnosticLogs.take(15).forEach { entry ->
                    Text(entry, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DiagnosticServiceRowCard(
    title: String,
    status: String,
    positive: Boolean,
    detail: String,
    lastSuccessMs: Long,
    extra: String
) {
    val accent = when {
        positive -> MaterialTheme.colorScheme.tertiary
        status in setOf("DISCONNECTED", "OFFLINE", "ERROR") -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondary
    }
    StudioCard(highlightColor = accent) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            StatusPill(label = status, color = accent)
        }
        Text(detail, style = MaterialTheme.typography.bodySmall)
        Text(extra, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lastSuccessMs > 0L) {
            Text(
                "Last successful connection: ${FirebaseDiagnostics.formatTimestamp(lastSuccessMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
    }
}
