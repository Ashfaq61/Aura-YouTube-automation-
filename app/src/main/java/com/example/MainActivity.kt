package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.ui.AuraAppRoot
import com.example.ui.theme.AuraTheme

class MainActivity : ComponentActivity() {
    private var pendingOAuthUri by mutableStateOf<Uri?>(null)
    private var lastCrashReport by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            AuraApplication.safeInitializeFirebase(this, intent)
        } catch (t: Throwable) {
            Log.e(TAG, "Safe Firebase init caught exception on launch", t)
        }
        lastCrashReport = AuraApplication.readLastCrash(this)
        captureOAuthIntent(intent)
        enableEdgeToEdge()
        setContent {
            AuraTheme {
                AuraAppRoot(
                    oauthUri = pendingOAuthUri,
                    onConsumeOAuthUri = { pendingOAuthUri = null }
                )

                val crashText = lastCrashReport
                if (!crashText.isNullOrBlank()) {
                    LastCrashDialog(
                        crashText = crashText,
                        onDismiss = {
                            AuraApplication.clearLastCrash(this@MainActivity)
                            lastCrashReport = null
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra("FIREBASE_APPCHECK_DEBUG_TOKEN")) {
            AuraApplication.safeInitializeFirebase(this, intent)
        }
        captureOAuthIntent(intent)
    }

    private fun captureOAuthIntent(intent: Intent?) {
        try {
            val data = intent?.data ?: return
            if (data.scheme == "com.aistudio.auraai.ytkmpq" && data.host == "oauth2redirect") {
                pendingOAuthUri = data
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to parse OAuth redirect URI: ${t.message}")
        }
    }

    companion object {
        private const val TAG = "MainActivity"
    }
}

@Composable
private fun LastCrashDialog(
    crashText: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Previous Crash Report",
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "AURA AI recorded a crash on the previous launch. Copy and share this log to diagnose it:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                SelectionContainer {
                    Text(
                        text = crashText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    runCatching {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("AURA Crash Log", crashText))
                        Toast.makeText(context, "Crash log copied", Toast.LENGTH_SHORT).show()
                    }
                }
            ) {
                Text("Copy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    )
}
