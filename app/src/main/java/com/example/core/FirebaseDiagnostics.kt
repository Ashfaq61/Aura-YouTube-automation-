package com.example.core

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.data.local.ProviderConfigDao
import com.example.data.remote.AuraFirestoreRepository
import com.example.data.remote.GoogleDriveClient
import com.example.data.remote.ModelProviderClient
import com.example.data.remote.MoneyPrinterTurboClient
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FirebaseDiagnosticSnapshot(
    val packageName: String = "",
    val firebaseAppInitialized: Boolean = false,
    val firebaseProjectId: String = "",
    val firebaseAppId: String = "",
    val firestoreDatabaseId: String = "",
    val expectedProjectId: String = FirebaseDiagnostics.EXPECTED_FIREBASE_PROJECT_ID,
    val expectedAppId: String = FirebaseDiagnostics.EXPECTED_FIREBASE_APP_ID,
    val projectMatchesTarget: Boolean = false,
    val webClientIdConfigured: Boolean = false,
    val webClientIdPreview: String = "",
    val appCheckConfigured: Boolean = false,
    val appCheckMode: String = "NOT_INITIALIZED",
    val authSignedIn: Boolean = false,
    val authUserEmail: String = "",
    val firestoreReady: Boolean = false,
    val firebaseAiReady: Boolean = false,
    val lastInitError: String = "",
    // Real live-probed service statuses (never marked connected without an actual test)
    val firebaseConnected: Boolean = false,
    val firebaseProbeStatus: String = "UNVERIFIED",
    val firebaseProbeDetail: String = "Tap 'Test Again' to run a real Firebase connectivity probe.",
    val firebaseLastSuccessMs: Long = 0L,
    val googleLoginStatus: String = "NOT_CONFIGURED",
    val googleLoginDetail: String = "Google Sign-In status not checked yet.",
    val geminiConnected: Boolean = false,
    val geminiProbeStatus: String = "UNVERIFIED",
    val geminiProbeDetail: String = "Tap 'Test Again' to test Gemini AI connectivity.",
    val geminiLastSuccessMs: Long = 0L,
    val ollamaConnected: Boolean = false,
    val ollamaProbeStatus: String = "UNVERIFIED",
    val ollamaProbeDetail: String = "Tap 'Test Again' to check Ollama (/api/tags & /api/chat).",
    val ollamaLastSuccessMs: Long = 0L,
    val apiKeysConfiguredCount: Int = 0,
    val apiKeysStatus: String = "MISSING",
    val apiKeysDetail: String = "No encrypted API keys saved in vault yet.",
    val networkOnline: Boolean = false,
    val networkStatus: String = "UNKNOWN",
    val networkTransport: String = "",
    val apkSha1: String = "",
    val apkSha256: String = "",
    val expectedProductionSha1: String = FirebaseDiagnostics.APPROVED_PRODUCTION_SHA1,
    val expectedDebugSha1: String = FirebaseDiagnostics.EXPECTED_DEBUG_SHA1,
    val signingCertificateRole: String = "UNAVAILABLE",
    val driveConnected: Boolean = false,
    val driveAuthStatus: String = "DISCONNECTED",
    val mptConfigured: Boolean = false,
    val mptConnected: Boolean = false,
    val mptStatus: String = "UNVERIFIED",
    val mptDetail: String = "Tap 'Test Again' to check MoneyPrinterTurbo backend.",
    val firestoreRegion: String = FirebaseDiagnostics.EXPECTED_FIRESTORE_REGION,
    val firestoreWriteVerified: Boolean = false,
    val firestoreWriteStatus: String = "UNVERIFIED",
    val firestoreWriteDetail: String = "Sign in with Google and run probe to verify Firestore CRUD.",
    val syncedCollectionCounts: Map<String, Int> = emptyMap(),
    val diagnosticLogs: List<String> = emptyList(),
    val lastDiagnosticsRunMs: Long = 0L
)

object FirebaseDiagnostics {
    private const val TAG = "FirebaseDiagnostics"
    private const val PREFS_NAME = "aura_diagnostics_timestamps_v1"
    private const val KEY_FB_LAST_OK = "fb_last_ok_ms"
    private const val KEY_GEMINI_LAST_OK = "gemini_last_ok_ms"
    private const val KEY_OLLAMA_LAST_OK = "ollama_last_ok_ms"

    const val EXPECTED_FIREBASE_PROJECT_ID = "gen-lang-client-0893344263"
    const val EXPECTED_FIREBASE_PROJECT_NUMBER = "415743510022"
    const val EXPECTED_FIREBASE_APP_ID = "1:415743510022:android:32dc5e24234caebbd16587"
    const val EXPECTED_PACKAGE_NAME = "com.aistudio.auraai.ytkmpq"
    const val EXPECTED_FIRESTORE_REGION = "asia-east1"
    const val APPROVED_PRODUCTION_SHA1 = "27:77:F8:0E:12:19:A3:DD:F9:CD:F2:37:6C:05:3D:A4:63:7F:DC:AB"
    const val EXPECTED_DEBUG_SHA1 = "8E:2D:92:B5:55:8D:53:59:A9:5F:6D:9A:75:59:2F:B0:3C:A2:34:54"
    const val OBSERVED_EPHEMERAL_SHA1 = "1A:A2:8F:CB:9C:16:F0:42:A9:AF:F8:2E:51:C6:8D:E8:A6:1F:CA:03"

    private val _state = MutableStateFlow(FirebaseDiagnosticSnapshot())
    val state: StateFlow<FirebaseDiagnosticSnapshot> = _state.asStateFlow()

    @Volatile
    private var lastAppCheckMode: String = "NOT_INITIALIZED"

    @Volatile
    private var lastAppCheckConfigured: Boolean = false

    @Volatile
    private var lastError: String = ""

    @Volatile
    private var lastFirebaseConnected: Boolean = false

    @Volatile
    private var lastFirebaseStatus: String = "UNVERIFIED"

    @Volatile
    private var lastFirebaseDetail: String = "Tap 'Test Again' to run a real Firebase connectivity probe."

    @Volatile
    private var lastGeminiConnected: Boolean = false

    @Volatile
    private var lastGeminiStatus: String = "UNVERIFIED"

    @Volatile
    private var lastGeminiDetail: String = "Tap 'Test Again' to test Gemini AI connectivity."

    @Volatile
    private var lastOllamaConnected: Boolean = false

    @Volatile
    private var lastOllamaStatus: String = "UNVERIFIED"

    @Volatile
    private var lastOllamaDetail: String = "Tap 'Test Again' to check Ollama (/api/tags & /api/chat)."

    @Volatile
    private var lastMptConnected: Boolean = false

    @Volatile
    private var lastMptStatus: String = "UNVERIFIED"

    @Volatile
    private var lastMptDetail: String = "Tap 'Test Again' to check MoneyPrinterTurbo backend."

    @Volatile
    private var lastDiagnosticsRunAtMs: Long = 0L

    @Volatile
    private var lastFirestoreWriteVerified: Boolean = false

    @Volatile
    private var lastFirestoreWriteStatus: String = "UNVERIFIED"

    @Volatile
    private var lastFirestoreWriteDetail: String = "Sign in with Google and run probe to verify Firestore CRUD."

    @Volatile
    private var latestSyncCounts: Map<String, Int> = emptyMap()

    private val logBuffer = ArrayDeque<String>(45)

    fun updateSyncCounts(counts: Map<String, Int>) {
        latestSyncCounts = counts
        _state.value = _state.value.copy(syncedCollectionCounts = counts)
    }

    fun appendDiagnosticLog(message: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val safe = CryptoVault.redactSecretsForLogs(message.trim())
        synchronized(logBuffer) {
            if (logBuffer.size >= 40) logBuffer.removeFirst()
            logBuffer.addLast("[$ts] $safe")
        }
        Log.d(TAG, safe)
    }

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
            appendDiagnosticLog("App Check [$mode]: $error")
        } else {
            appendDiagnosticLog("App Check [$mode]: configured=$configured")
        }
    }

    fun recordInitError(error: String) {
        lastError = error
        appendDiagnosticLog("Init warning: $error")
        Log.w(TAG, error)
    }

    fun checkNetworkStatus(context: Context): Triple<Boolean, String, String> {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return Triple(false, "OFFLINE", "ConnectivityManager unavailable")
            val network = cm.activeNetwork ?: return Triple(false, "OFFLINE", "No active network")
            val caps = cm.getNetworkCapabilities(network) ?: return Triple(false, "OFFLINE", "No network capabilities")
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Other"
            }
            when {
                hasInternet && validated -> Triple(true, "ONLINE", "$transport (Validated)")
                hasInternet -> Triple(true, "ONLINE", "$transport (Connected)")
                else -> Triple(false, "OFFLINE", "$transport (No Internet)")
            }
        } catch (t: Throwable) {
            Triple(false, "OFFLINE", t.localizedMessage ?: "Check failed")
        }
    }

    fun classifySigningCertificateRole(sha1: String): String {
        val clean = sha1.trim()
        return when {
            clean.equals(APPROVED_PRODUCTION_SHA1, ignoreCase = true) -> "PRODUCTION_VERIFIED"
            clean.equals(EXPECTED_DEBUG_SHA1, ignoreCase = true) -> "DEBUG_CERT"
            clean.equals(OBSERVED_EPHEMERAL_SHA1, ignoreCase = true) -> "EPHEMERAL_MISMATCH"
            clean.isNotBlank() -> "UNAPPROVED_CERT"
            else -> "UNAVAILABLE"
        }
    }

    @Suppress("DEPRECATION")
    fun detectApkSigningFingerprints(context: Context): Pair<String, String> {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo
                val sig = signingInfo?.apkContentsSigners?.firstOrNull()
                    ?: signingInfo?.signingCertificateHistory?.firstOrNull()
                sig?.toByteArray()
            } else {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (certBytes == null) return "" to ""
            val sha1 = MessageDigest.getInstance("SHA-1").digest(certBytes)
                .joinToString(":") { "%02X".format(it) }
            val sha256 = MessageDigest.getInstance("SHA-256").digest(certBytes)
                .joinToString(":") { "%02X".format(it) }
            sha1 to sha256
        } catch (_: Throwable) {
            "" to ""
        }
    }

    fun refresh(
        context: Context,
        vault: CryptoVault? = null
    ): FirebaseDiagnosticSnapshot {
        val appCtx = context.applicationContext
        val firebaseInitialized = runCatching { FirebaseApp.getApps(appCtx).isNotEmpty() }.getOrDefault(false)
        val options = if (firebaseInitialized) {
            runCatching { FirebaseApp.getInstance().options }.getOrNull()
        } else null
        val projectId = options?.projectId.orEmpty()
        val appId = options?.applicationId.orEmpty()
        val dbId = lookupFirestoreDatabaseId(appCtx)
        val webClientId = lookupWebClientId(appCtx)
        val preview = if (webClientId.length > 18) {
            webClientId.take(12) + "..." + webClientId.takeLast(14)
        } else webClientId
        val currentUser = if (firebaseInitialized) {
            runCatching { Firebase.auth.currentUser }.getOrNull()
        } else null
        val credAvailable = runCatching { CredentialManager.create(appCtx) }.isSuccess

        val (googleStatus, googleDetail) = when {
            !firebaseInitialized ->
                "NOT_CONFIGURED" to "FirebaseApp is not initialized. Place valid google-services.json in app/google-services.json."
            webClientId.isBlank() ->
                "NOT_CONFIGURED" to "Missing default_web_client_id. Your google-services.json oauth_client array is empty — register SHA-1/SHA-256 and Web OAuth Client ID."
            !credAvailable ->
                "NOT_CONFIGURED" to "Google Play Services Credential Manager is unavailable on this device."
            else ->
                "CONFIGURED" to "Web Client ID (${preview}) + FirebaseAuth + CredentialManager ready."
        }

        val (netOnline, netStatus, netTransport) = checkNetworkStatus(appCtx)
        val (sha1, sha256) = detectApkSigningFingerprints(appCtx)
        val certRole = classifySigningCertificateRole(sha1)
        val effectiveVault = vault ?: runCatching { CryptoVault(appCtx) }.getOrNull()
        val configuredKeys = effectiveVault?.listConfiguredKeys()?.filter { key ->
            key in TRACKED_KEY_SLOTS && effectiveVault.hasSecret(key)
        }.orEmpty()
        val driveClientSnapshot = effectiveVault?.let { runCatching { GoogleDriveClient(it) }.getOrNull() }
        val driveIsConnected = driveClientSnapshot?.isConnected() ?: false
        val driveStatus = driveClientSnapshot?.getAuthStatus() ?: "DISCONNECTED"
        val mptConfigured = effectiveVault?.let {
            runCatching { MoneyPrinterTurboClient(it).isConfigured() }.getOrDefault(false)
        } ?: false

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fbLastOk = prefs.getLong(KEY_FB_LAST_OK, 0L)
        val geminiLastOk = prefs.getLong(KEY_GEMINI_LAST_OK, 0L)
        val ollamaLastOk = prefs.getLong(KEY_OLLAMA_LAST_OK, 0L)
        val logsCopy = synchronized(logBuffer) { logBuffer.toList().reversed() }

        val effectiveFbDetail = if (!firebaseInitialized) {
            "Disconnected: FirebaseApp not initialized (google-services.json missing or mismatched)."
        } else lastFirebaseDetail

        val snap = FirebaseDiagnosticSnapshot(
            packageName = appCtx.packageName,
            firebaseAppInitialized = firebaseInitialized,
            firebaseProjectId = projectId,
            firebaseAppId = appId,
            firestoreDatabaseId = dbId,
            projectMatchesTarget = projectId == EXPECTED_FIREBASE_PROJECT_ID && appId == EXPECTED_FIREBASE_APP_ID,
            webClientIdConfigured = webClientId.isNotBlank(),
            webClientIdPreview = preview,
            appCheckConfigured = lastAppCheckConfigured,
            appCheckMode = lastAppCheckMode,
            authSignedIn = currentUser != null,
            authUserEmail = currentUser?.email.orEmpty(),
            firestoreReady = firebaseInitialized && dbId.isNotBlank(),
            firebaseAiReady = firebaseInitialized && lastAppCheckConfigured,
            lastInitError = lastError,
            firebaseConnected = firebaseInitialized && lastFirebaseConnected,
            firebaseProbeStatus = if (firebaseInitialized) lastFirebaseStatus else "DISCONNECTED",
            firebaseProbeDetail = effectiveFbDetail,
            firebaseLastSuccessMs = fbLastOk,
            googleLoginStatus = googleStatus,
            googleLoginDetail = googleDetail,
            geminiConnected = lastGeminiConnected,
            geminiProbeStatus = lastGeminiStatus,
            geminiProbeDetail = lastGeminiDetail,
            geminiLastSuccessMs = geminiLastOk,
            ollamaConnected = lastOllamaConnected,
            ollamaProbeStatus = lastOllamaStatus,
            ollamaProbeDetail = lastOllamaDetail,
            ollamaLastSuccessMs = ollamaLastOk,
            apiKeysConfiguredCount = configuredKeys.size,
            apiKeysStatus = if (configuredKeys.isNotEmpty()) "CONFIGURED" else "MISSING",
            apiKeysDetail = if (configuredKeys.isNotEmpty()) {
                "${configuredKeys.size} encrypted key(s) in Android Keystore: ${configuredKeys.joinToString(", ")}"
            } else {
                "No user API keys stored yet. Add keys in API Key Center."
            },
            networkOnline = netOnline,
            networkStatus = netStatus,
            networkTransport = netTransport,
            apkSha1 = sha1,
            apkSha256 = sha256,
            expectedProductionSha1 = APPROVED_PRODUCTION_SHA1,
            expectedDebugSha1 = EXPECTED_DEBUG_SHA1,
            signingCertificateRole = certRole,
            driveConnected = driveIsConnected,
            driveAuthStatus = driveStatus,
            mptConfigured = mptConfigured,
            mptConnected = lastMptConnected,
            mptStatus = lastMptStatus,
            mptDetail = lastMptDetail,
            firestoreRegion = EXPECTED_FIRESTORE_REGION,
            firestoreWriteVerified = lastFirestoreWriteVerified,
            firestoreWriteStatus = lastFirestoreWriteStatus,
            firestoreWriteDetail = lastFirestoreWriteDetail,
            syncedCollectionCounts = latestSyncCounts,
            diagnosticLogs = logsCopy,
            lastDiagnosticsRunMs = lastDiagnosticsRunAtMs
        )
        _state.value = snap
        return snap
    }

    suspend fun runFullDiagnostics(
        context: Context,
        modelClient: ModelProviderClient,
        vault: CryptoVault,
        providerDao: ProviderConfigDao,
        firestoreRepo: AuraFirestoreRepository? = null
    ): FirebaseDiagnosticSnapshot = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        lastDiagnosticsRunAtMs = now
        appendDiagnosticLog("Starting full live infrastructure diagnostics...")

        // 1. Network check
        val (netOnline, netStatus, netTransport) = checkNetworkStatus(appCtx)
        appendDiagnosticLog("Network: $netStatus ($netTransport)")

        // 2. Firebase & Firestore real server probe
        val firebaseInitialized = runCatching { FirebaseApp.getApps(appCtx).isNotEmpty() }.getOrDefault(false)
        if (!firebaseInitialized) {
            lastFirebaseConnected = false
            lastFirebaseStatus = "DISCONNECTED"
            lastFirebaseDetail = "FirebaseApp is not initialized. Ensure app/google-services.json matches $EXPECTED_PACKAGE_NAME."
            lastFirestoreWriteVerified = false
            lastFirestoreWriteStatus = "DISCONNECTED"
            lastFirestoreWriteDetail = "FirebaseApp is not initialized."
            appendDiagnosticLog("Firebase: DISCONNECTED (FirebaseApp not initialized)")
        } else {
            val db = AuraFirestoreRepository.resolveFirestoreInstance(appCtx)
            val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            if (db == null) {
                lastFirebaseConnected = false
                lastFirebaseStatus = "DISCONNECTED"
                lastFirebaseDetail = "Firestore instance unavailable."
                lastFirestoreWriteVerified = false
                lastFirestoreWriteStatus = "DISCONNECTED"
                lastFirestoreWriteDetail = "Firestore instance unavailable."
                appendDiagnosticLog("Firebase: DISCONNECTED (Firestore instance null)")
            } else {
                try {
                    val targetPath = if (currentUser != null) {
                        db.collection("users").document(currentUser.uid)
                    } else {
                        db.collection("health_probes").document("ping")
                    }
                    withTimeout(6_000L) {
                        targetPath.get(Source.SERVER).await()
                    }
                    lastFirebaseConnected = true
                    lastFirebaseStatus = "CONNECTED"
                    lastFirebaseDetail = if (currentUser != null) {
                        "Verified live Firestore server read for ${currentUser.email ?: currentUser.uid}."
                    } else {
                        "Firestore backend reachable."
                    }
                    prefs.edit().putLong(KEY_FB_LAST_OK, System.currentTimeMillis()).apply()
                    appendDiagnosticLog("Firebase: CONNECTED ($lastFirebaseDetail)")
                } catch (e: Exception) {
                    val fse = generateSequence(e as Throwable) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fse?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && currentUser == null) {
                        // Server actively rejected unauthenticated access per zero-trust rules -> confirms live reachability
                        lastFirebaseConnected = true
                        lastFirebaseStatus = "CONNECTED"
                        lastFirebaseDetail = "Firebase backend reachable (Zero-trust rules active; sign in with Google for cloud workspace sync)."
                        prefs.edit().putLong(KEY_FB_LAST_OK, System.currentTimeMillis()).apply()
                        appendDiagnosticLog("Firebase: CONNECTED (Zero-trust rules enforced by server)")
                    } else {
                        lastFirebaseConnected = false
                        lastFirebaseStatus = "DISCONNECTED"
                        lastFirebaseDetail = fse?.let { "${it.code}: ${it.localizedMessage}" }
                            ?: (e.localizedMessage ?: "Firebase probe timed out or unreachable")
                        appendDiagnosticLog("Firebase: DISCONNECTED ($lastFirebaseDetail)")
                    }
                }

                // 2b. Authenticated Firestore CRUD verification (set -> server get -> update -> delete)
                if (currentUser == null) {
                    lastFirestoreWriteVerified = false
                    lastFirestoreWriteStatus = "AUTH_REQUIRED"
                    lastFirestoreWriteDetail = "Sign in with Google required to verify authenticated Firestore read/write/delete."
                    appendDiagnosticLog("Firestore CRUD Probe: skipped (Google Sign-In required)")
                } else {
                    val probeRepo = firestoreRepo ?: AuraFirestoreRepository(appCtx)
                    val writeRes = probeRepo.verifyAuthenticatedRoundTripProbe()
                    if (writeRes.isSuccess) {
                        lastFirestoreWriteVerified = true
                        lastFirestoreWriteStatus = "VERIFIED"
                        lastFirestoreWriteDetail = writeRes.getOrThrow()
                        appendDiagnosticLog("Firestore CRUD Probe: VERIFIED (${lastFirestoreWriteDetail})")
                    } else {
                        lastFirestoreWriteVerified = false
                        lastFirestoreWriteStatus = "FAILED"
                        lastFirestoreWriteDetail = writeRes.exceptionOrNull()?.localizedMessage
                            ?: "Firestore CRUD verification failed."
                        appendDiagnosticLog("Firestore CRUD Probe: FAILED ($lastFirestoreWriteDetail)")
                    }
                }
            }
        }

        // 3. Gemini real probe (prefer gemini_direct if key exists, otherwise firebase_gemini)
        val geminiDirect = providerDao.getById("gemini_direct")
        val firebaseGemini = providerDao.getById("firebase_gemini")
        val hasDirectKey = vault.hasSecret("gemini_direct")
        val geminiTarget = when {
            hasDirectKey && geminiDirect != null -> geminiDirect
            firebaseGemini != null -> firebaseGemini
            else -> null
        }
        if (geminiTarget == null) {
            lastGeminiConnected = false
            lastGeminiStatus = "DISCONNECTED"
            lastGeminiDetail = "Gemini provider configuration missing."
        } else {
            val probe = modelClient.testProviderConnection(geminiTarget)
            val ok = probe.status in setOf("CONNECTED", "BUILT_IN", "LOCAL_READY")
            lastGeminiConnected = ok
            lastGeminiStatus = if (ok) "CONNECTED" else "DISCONNECTED"
            lastGeminiDetail = "${geminiTarget.providerId}: ${probe.message}"
            if (ok) {
                prefs.edit().putLong(KEY_GEMINI_LAST_OK, System.currentTimeMillis()).apply()
            }
            appendDiagnosticLog("Gemini (${geminiTarget.providerId}): $lastGeminiStatus — ${probe.message}")
        }

        // 4. Ollama real probe (/api/tags + /api/chat)
        val ollama = providerDao.getById("ollama_local")
        if (ollama == null) {
            lastOllamaConnected = false
            lastOllamaStatus = "DISCONNECTED"
            lastOllamaDetail = "Ollama provider config missing."
        } else {
            val probe = modelClient.testProviderConnection(ollama)
            val ok = probe.status in setOf("CONNECTED", "LOCAL_READY")
            lastOllamaConnected = ok
            lastOllamaStatus = if (ok) "CONNECTED" else "DISCONNECTED"
            lastOllamaDetail = "${ollama.baseUrl}: ${probe.message}"
            if (ok) {
                prefs.edit().putLong(KEY_OLLAMA_LAST_OK, System.currentTimeMillis()).apply()
            }
            appendDiagnosticLog("Ollama: $lastOllamaStatus — ${probe.message}")
        }

        // 5. MoneyPrinterTurbo backend real probe
        val mptClient = MoneyPrinterTurboClient(vault)
        val mptProbe = mptClient.checkHealth()
        lastMptConnected = mptProbe.reachable
        lastMptStatus = mptProbe.status
        lastMptDetail = mptProbe.message
        appendDiagnosticLog("MoneyPrinterTurbo: ${mptProbe.status} — ${mptProbe.message}")

        return@withContext refresh(appCtx, vault)
    }

    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "Never verified"
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))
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

    private val TRACKED_KEY_SLOTS = setOf(
        "gemini_direct",
        "openrouter",
        "groq",
        "deepseek",
        "qwen",
        "moonshot",
        "azure_openai",
        "huggingface",
        "openai_compat",
        "pexels",
        "pixabay",
        "moneyprinter_api_key",
        "aura_cloud_backend_token",
        "gdrive_oauth_client_id",
        "youtube_oauth_client_id",
        "github_pat_token"
    )
}
