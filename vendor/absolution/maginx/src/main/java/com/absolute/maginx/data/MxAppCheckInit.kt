package com.absolute.maginx.data

import android.content.Context
import android.content.Intent
import android.util.Log
import com.absolute.maginx.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "MxAppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val HARNESS_PREFS_NAME = "mx_appcheck_harness_state"
private const val HARNESS_CONFIGURED_KEY = "harness_debug_token_configured"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

object MxAppCheckInit {
    fun configure(context: Context, intent: Intent? = null): Boolean {
        return try {
            val initialized = FirebaseApp.getApps(context).isNotEmpty() ||
                FirebaseApp.initializeApp(context) != null
            if (!initialized) {
                Log.w(TAG, "FirebaseApp unavailable (missing google-services.json in this build).")
                return false
            }

            val harnessPrefs = context.getSharedPreferences(HARNESS_PREFS_NAME, Context.MODE_PRIVATE)
            val debugToken = if (BuildConfig.APPCHECK_DEBUG_FALLBACK) {
                intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            } else null

            val hasHarnessDebugToken = if (BuildConfig.APPCHECK_DEBUG_FALLBACK) {
                if (!debugToken.isNullOrEmpty()) {
                    val persistenceKey = FirebaseApp.getInstance().persistenceKey
                    val prefs = context.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE
                    )
                    prefs.edit().putString(DEBUG_SECRET_KEY, debugToken).commit()
                    harnessPrefs.edit().putBoolean(HARNESS_CONFIGURED_KEY, true).commit()
                    true
                } else {
                    harnessPrefs.getBoolean(HARNESS_CONFIGURED_KEY, false)
                }
            } else false

            if (hasHarnessDebugToken) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
            } else {
                val resId = context.resources.getIdentifier(
                    RECAPTCHA_SITE_KEY_RES,
                    "string",
                    context.packageName
                )
                val siteKey = if (resId != 0) context.getString(resId).trim() else ""
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                } else if (BuildConfig.APPCHECK_DEBUG_FALLBACK) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase / App Check for MAGIN X", e)
            false
        }
    }
}
