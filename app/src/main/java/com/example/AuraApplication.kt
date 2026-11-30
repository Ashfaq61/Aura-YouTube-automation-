package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.core.FirebaseDiagnostics
import com.example.core.configureAppCheck
import com.google.firebase.FirebaseApp
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AuraApplication : Application() {

    override fun onCreate() {
        installCrashHandler(this)
        super.onCreate()
        // Initialize only core FirebaseApp in Application.onCreate() so providers/WorkManager never hit
        // "Default FirebaseApp is not initialized". App Check MUST run in MainActivity.onCreate(intent).
        safeInitializeFirebaseAppOnly(this)
    }

    companion object {
        private const val TAG = "AuraApplication"
        private const val CRASH_FILE_NAME = "last_crash.txt"
        private val initLock = Any()

        private fun installCrashHandler(context: Context) {
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())
                    val report = buildString {
                        appendLine("=== AURA AI CRASH REPORT ===")
                        appendLine("Time: $timestamp")
                        appendLine("Thread: ${thread.name}")
                        appendLine("Exception: ${throwable::class.java.name}: ${throwable.message}")
                        appendLine()
                        appendLine(Log.getStackTraceString(throwable))
                    }
                    File(context.filesDir, CRASH_FILE_NAME).writeText(report, Charsets.UTF_8)
                } catch (ioError: Throwable) {
                    Log.e(TAG, "Failed to persist crash report", ioError)
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
        }

        fun isFirebaseConfigured(context: Context): Boolean {
            return try {
                FirebaseApp.getApps(context.applicationContext).isNotEmpty()
            } catch (t: Throwable) {
                Log.w(TAG, "FirebaseApp check failed: ${t.message}")
                false
            }
        }

        /**
         * Thread-safe core FirebaseApp initialization without touching App Check.
         * Safe to invoke from Application.onCreate() and background helpers.
         */
        fun safeInitializeFirebaseAppOnly(context: Context): Boolean {
            val appCtx = context.applicationContext
            return synchronized(initLock) {
                try {
                    if (FirebaseApp.getApps(appCtx).isEmpty()) {
                        FirebaseApp.initializeApp(appCtx)
                    }
                    val initialized = FirebaseApp.getApps(appCtx).isNotEmpty()
                    if (!initialized) {
                        val msg = "FirebaseApp not initialized (google-services.json missing or unconfigured). Running in local-capable mode."
                        Log.w(TAG, msg)
                        FirebaseDiagnostics.recordInitError(msg)
                    }
                    FirebaseDiagnostics.refresh(appCtx)
                    initialized
                } catch (t: Throwable) {
                    val msg = "Firebase initialization skipped safely: ${t.message}"
                    Log.w(TAG, msg, t)
                    FirebaseDiagnostics.recordInitError(msg)
                    FirebaseDiagnostics.refresh(appCtx)
                    false
                }
            }
        }

        /**
         * Initializes FirebaseApp and installs Firebase App Check using Activity Intent.
         * Must ONLY be called from Activity.onCreate()/onNewIntent() before Firebase.ai / Firestore / Auth usage.
         */
        fun safeInitializeFirebase(context: Context, intent: Intent? = null): Boolean {
            val appCtx = context.applicationContext
            return synchronized(initLock) {
                val initialized = safeInitializeFirebaseAppOnly(appCtx)
                if (initialized) {
                    try {
                        configureAppCheck(appCtx, intent)
                    } catch (t: Throwable) {
                        val msg = "App Check initialization error: ${t.message}"
                        Log.w(TAG, msg, t)
                        FirebaseDiagnostics.recordAppCheckResult(false, "ERROR", msg)
                    }
                }
                FirebaseDiagnostics.refresh(appCtx)
                initialized
            }
        }

        fun readLastCrash(context: Context): String? {
            return try {
                val file = File(context.filesDir, CRASH_FILE_NAME)
                if (file.exists() && file.length() > 0L) {
                    file.readText(Charsets.UTF_8).take(32_000)
                } else {
                    null
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to read last crash file: ${t.message}")
                null
            }
        }

        fun clearLastCrash(context: Context) {
            try {
                val file = File(context.filesDir, CRASH_FILE_NAME)
                if (file.exists()) {
                    file.delete()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to delete last crash file: ${t.message}")
            }
        }
    }
}
