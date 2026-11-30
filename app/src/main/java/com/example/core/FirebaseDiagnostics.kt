package com.example.core

import android.content.Context
import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FirebaseDiagnosticSnapshot(
    val packageName: String = "",
    val firebaseAppInitialized: Boolean = false,
    val firebaseProjectId: String = "",
    val firestoreDatabaseId: String = "",
    val webClientIdConfigured: Boolean = false,
    val webClientIdPreview: String = "",
    val appCheckConfigured: Boolean = false,
    val appCheckMode: String = "NOT_INITIALIZED",
    val authSignedIn: Boolean = false,
    val authUserEmail: String = "",
    val firestoreReady: Boolean = false,
    val firebaseAiReady: Boolean = false,
    val lastInitError: String = ""
)

object FirebaseDiagnostics {
    private const val TAG = "FirebaseDiagnostics"

    private val _state = MutableStateFlow(FirebaseDiagnosticSnapshot())
    val state: StateFlow<FirebaseDiagnosticSnapshot> = _state.asStateFlow()

    @Volatile
    private var lastAppCheckMode: String = "NOT_INITIALIZED"

    @Volatile
    private var lastAppCheckConfigured: Boolean = false

    @Volatile
    private var lastError: String = ""

    fun lookupWebClientId(context: Context): String {
        return try {
            val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
            if (id != 0) context.getString(id).trim() else ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun lookupFirestoreDatabaseId(context: Context): String {
        return try {
            val id = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
            if (id != 0) context.getString(id).trim() else ""
        } catch (_: Throwable) {
            ""
        }
    }

    fun recordAppCheckResult(configured: Boolean, mode: String, error: String = "") {
        lastAppCheckConfigured = configured
        lastAppCheckMode = mode
        if (error.isNotBlank()) {
            lastError = error
        }
    }

    fun recordInitError(error: String) {
        lastError = error
        Log.w(TAG, error)
    }

    fun refresh(context: Context): FirebaseDiagnosticSnapshot {
        val appCtx = context.applicationContext
        val firebaseInitialized = runCatching { FirebaseApp.getApps(appCtx).isNotEmpty() }.getOrDefault(false)
        val projectId = if (firebaseInitialized) {
            runCatching { FirebaseApp.getInstance().options.projectId.orEmpty() }.getOrDefault("")
        } else ""
        val dbId = lookupFirestoreDatabaseId(appCtx)
        val webClientId = lookupWebClientId(appCtx)
        val preview = if (webClientId.length > 18) {
            webClientId.take(12) + "..." + webClientId.takeLast(14)
        } else webClientId
        val currentUser = if (firebaseInitialized) {
            runCatching { Firebase.auth.currentUser }.getOrNull()
        } else null

        val snap = FirebaseDiagnosticSnapshot(
            packageName = appCtx.packageName,
            firebaseAppInitialized = firebaseInitialized,
            firebaseProjectId = projectId,
            firestoreDatabaseId = dbId,
            webClientIdConfigured = webClientId.isNotBlank(),
            webClientIdPreview = preview,
            appCheckConfigured = lastAppCheckConfigured,
            appCheckMode = lastAppCheckMode,
            authSignedIn = currentUser != null,
            authUserEmail = currentUser?.email.orEmpty(),
            firestoreReady = firebaseInitialized && dbId.isNotBlank(),
            firebaseAiReady = firebaseInitialized && lastAppCheckConfigured,
            lastInitError = lastError
        )
        _state.value = snap
        return snap
    }

    fun mapAuthErrorMessage(context: Context, error: Throwable): String {
        val raw = error.localizedMessage ?: error.message ?: error::class.java.simpleName
        return when {
            error is GetCredentialCancellationException ->
                "Sign-in was cancelled. Tap Retry or choose a Google account."
            error is NoCredentialException ->
                "No authorized Google account found on this device. Ensure a Google account is signed into the device AND that this APK's SHA-1 & SHA-256 fingerprints are registered in Firebase Console for ${context.packageName}."
            error is GetCredentialProviderConfigurationException ->
                "Google Credential Manager provider is unavailable. Update Google Play Services or continue in Local Studio Mode."
            error is FirebaseNetworkException || raw.contains("network", ignoreCase = true) ->
                "Network error communicating with Google Authentication. Check internet connectivity and tap Retry."
            error is FirebaseAuthException ->
                "Firebase Auth error [${error.errorCode}]: ${error.localizedMessage ?: raw}"
            raw.contains("DEVELOPER_ERROR", ignoreCase = true) || raw.contains("10:") ->
                "OAuth configuration mismatch (DEVELOPER_ERROR). Verify package '${context.packageName}', Web Client ID, and SHA-1/SHA-256 fingerprints in Firebase Console."
            else -> raw
        }
    }
}
