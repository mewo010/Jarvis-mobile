package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val META_PREFS_NAME = "jarvis_appcheck_meta"
private const val META_MANUAL_OVERRIDE_KEY = "manual_debug_token_override"

object AppCheckState {
    private val _debugToken = MutableStateFlow<String?>(null)
    val debugToken: StateFlow<String?> = _debugToken.asStateFlow()

    @Volatile
    internal var appCheckInstalled: Boolean = false

    internal fun setDebugToken(token: String?) {
        _debugToken.value = token
    }

    internal fun resetForTesting() {
        appCheckInstalled = false
        _debugToken.value = null
    }
}

fun configureAppCheck(context: Context, intent: Intent?): FirebaseInitState {
    val appContext = context.applicationContext ?: context
    val initState = FirebaseBootstrap.ensureInitialized(appContext)
    if (initState !is FirebaseInitState.Ready) {
        Log.e(TAG, "Skipping App Check setup because FirebaseApp is not ready: $initState")
        return initState
    }

    return try {
        val firebaseApp = FirebaseApp.getInstance()
        val appCheck = FirebaseAppCheck.getInstance()

        if (BuildConfig.DEBUG) {
            val prefs = appContext.getSharedPreferences(
                "$DEBUG_STORE_PREFIX${firebaseApp.persistenceKey}",
                Context.MODE_PRIVATE
            )
            val metaPrefs = appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
            val intentToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
            val buildToken = BuildConfig.APPCHECK_DEBUG_TOKEN.trim()
            val existingSecret = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()
            val hasManualOverride = metaPrefs.getBoolean(META_MANUAL_OVERRIDE_KEY, false)

            val resolvedToken = when {
                !intentToken.isNullOrEmpty() -> {
                    if (intentToken != existingSecret) {
                        // Synchronous commit() ensures debug token is stored before provider init
                        prefs.edit().putString(DEBUG_SECRET_KEY, intentToken).commit()
                    }
                    Log.d(TAG, "App Check debug secret configured from Intent extra.")
                    intentToken
                }

                buildToken.isNotEmpty() && !hasManualOverride -> {
                    if (buildToken != existingSecret) {
                        prefs.edit().putString(DEBUG_SECRET_KEY, buildToken).commit()
                    }
                    Log.d(TAG, "App Check debug secret configured from build environment.")
                    buildToken
                }

                !existingSecret.isNullOrEmpty() -> {
                    Log.d(TAG, "Using persisted App Check debug secret.")
                    existingSecret
                }

                else -> {
                    // Pre-generate and commit synchronously so the user on a phone-only build
                    // can immediately view/copy the exact UUID without adb logcat.
                    val generated = UUID.randomUUID().toString()
                    prefs.edit().putString(DEBUG_SECRET_KEY, generated).commit()
                    Log.w(TAG, "No debug token in Intent; generated persisted device debug token.")
                    generated
                }
            }

            AppCheckState.setDebugToken(resolvedToken)

            if (!AppCheckState.appCheckInstalled || !intentToken.isNullOrEmpty()) {
                appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                AppCheckState.appCheckInstalled = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
        } else {
            if (!AppCheckState.appCheckInstalled) {
                val resId = appContext.resources.getIdentifier(
                    RECAPTCHA_SITE_KEY_RES,
                    "string",
                    appContext.packageName
                )
                if (resId != 0) {
                    val siteKey = appContext.getString(resId)
                    if (siteKey.isNotBlank()) {
                        appCheck.installAppCheckProviderFactory(
                            RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                        )
                        AppCheckState.appCheckInstalled = true
                        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    } else {
                        Log.e(TAG, "recaptcha_site_key resource string is blank.")
                    }
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                }
            }
        }
        initState
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
        FirebaseInitState.ConfigurationError(
            "Firebase App Check initialization failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
        )
    }
}

fun getAppCheckDebugToken(context: Context): String? {
    if (!BuildConfig.DEBUG) return null
    val appContext = context.applicationContext ?: context
    val initState = FirebaseBootstrap.ensureInitialized(appContext)
    if (initState !is FirebaseInitState.Ready) return null

    return try {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = appContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val stored = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()
        if (!stored.isNullOrEmpty()) {
            AppCheckState.setDebugToken(stored)
            stored
        } else {
            AppCheckState.debugToken.value
        }
    } catch (e: Exception) {
        Log.e(TAG, "Unable to read App Check debug token", e)
        null
    }
}

fun applyCustomDebugToken(context: Context, rawToken: String): Result<String> {
    if (!BuildConfig.DEBUG) {
        return Result.failure(IllegalStateException("Debug tokens only apply to debug builds."))
    }
    val cleaned = rawToken.trim()
    if (cleaned.length < 16 || cleaned.any { it.isWhitespace() }) {
        return Result.failure(
            IllegalArgumentException("Enter a valid Firebase App Check debug token UUID (e.g. xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx).")
        )
    }

    val appContext = context.applicationContext ?: context
    val initState = FirebaseBootstrap.ensureInitialized(appContext)
    if (initState !is FirebaseInitState.Ready) {
        return Result.failure(IllegalStateException("Firebase is not initialized yet."))
    }

    return try {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = appContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val metaPrefs = appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)

        val committed = prefs.edit().putString(DEBUG_SECRET_KEY, cleaned).commit()
        metaPrefs.edit().putBoolean(META_MANUAL_OVERRIDE_KEY, true).commit()

        if (!committed) {
            return Result.failure(IllegalStateException("Failed to save debug token to SharedPreferences."))
        }

        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            DebugAppCheckProviderFactory.getInstance()
        )
        AppCheckState.appCheckInstalled = true
        AppCheckState.setDebugToken(cleaned)
        Log.d(TAG, "Applied custom App Check debug token.")
        Result.success(cleaned)
    } catch (e: Exception) {
        Log.e(TAG, "Failed to apply custom debug token", e)
        Result.failure(e)
    }
}

suspend fun fetchAppCheckToken(forceRefresh: Boolean = false): Result<String> {
    return try {
        val tokenResult = kotlinx.coroutines.withTimeout(10_000L) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                FirebaseAppCheck.getInstance()
                    .getAppCheckToken(forceRefresh)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) {
                            cont.resume(result.token) {}
                        }
                    }
                    .addOnFailureListener { exc ->
                        if (cont.isActive) {
                            cont.resumeWith(Result.failure(exc))
                        }
                    }
            }
        }
        Result.success(tokenResult)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "App Check token fetch failed (forceRefresh=$forceRefresh)", e)
        Result.failure(e)
    }
}

