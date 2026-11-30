package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class AppCheckInitResult(
    val configured: Boolean,
    val mode: String,
    val message: String
)

fun configureAppCheck(context: Context, intent: Intent?): AppCheckInitResult {
    return try {
        val appCtx = context.applicationContext
        if (FirebaseApp.getApps(appCtx).isEmpty()) {
            FirebaseApp.initializeApp(appCtx)
        }
        if (FirebaseApp.getApps(appCtx).isEmpty()) {
            val msg = "FirebaseApp is not initialized (missing google-services.json); App Check skipped."
            Log.w(TAG, msg)
            FirebaseDiagnostics.recordAppCheckResult(false, "SKIPPED_NO_FIREBASE", msg)
            return AppCheckInitResult(false, "SKIPPED_NO_FIREBASE", msg)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = appCtx.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.d(TAG, "No FIREBASE_APPCHECK_DEBUG_TOKEN intent extra supplied; using default DebugAppCheckProviderFactory.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            FirebaseDiagnostics.recordAppCheckResult(true, "DEBUG_PROVIDER")
            AppCheckInitResult(true, "DEBUG_PROVIDER", "DebugAppCheckProviderFactory active")
        } else {
            val resId = appCtx.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                appCtx.packageName
            )
            if (resId != 0) {
                val siteKey = appCtx.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    FirebaseDiagnostics.recordAppCheckResult(true, "RECAPTCHA_ENTERPRISE")
                    return AppCheckInitResult(true, "RECAPTCHA_ENTERPRISE", "RecaptchaAppCheckProviderFactory active")
                }
            }
            val msg = "recaptcha_site_key string resource not found or blank."
            Log.e(TAG, msg)
            FirebaseDiagnostics.recordAppCheckResult(false, "MISSING_RECAPTCHA_KEY", msg)
            AppCheckInitResult(false, "MISSING_RECAPTCHA_KEY", msg)
        }
    } catch (t: Throwable) {
        val msg = "Failed to initialize Firebase App Check: ${t.localizedMessage ?: t.message}"
        Log.e(TAG, msg, t)
        FirebaseDiagnostics.recordAppCheckResult(false, "ERROR", msg)
        AppCheckInitResult(false, "ERROR", msg)
    }
}
