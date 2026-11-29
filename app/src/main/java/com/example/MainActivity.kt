package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.core.configureAppCheck
import com.example.ui.AuraAppRoot
import com.example.ui.theme.AuraTheme

class MainActivity : ComponentActivity() {
    private var pendingOAuthUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST be configured before any Firebase service call
        configureAppCheck(this, intent)
        captureOAuthIntent(intent)
        enableEdgeToEdge()
        setContent {
            AuraTheme {
                AuraAppRoot(
                    oauthUri = pendingOAuthUri,
                    onConsumeOAuthUri = { pendingOAuthUri = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureOAuthIntent(intent)
    }

    private fun captureOAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "com.aistudio.auraai.ytkmpq" && data.host == "oauth2redirect") {
            pendingOAuthUri = data
        }
    }
}
