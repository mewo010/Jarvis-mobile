package com.example.ai

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "FirebaseBootstrap"

sealed interface FirebaseInitState {
    data object Uninitialized : FirebaseInitState
    data class Ready(val projectId: String) : FirebaseInitState
    data class ConfigurationError(val message: String) : FirebaseInitState
}

object FirebaseBootstrap {
    private val initLock = Any()

    @Volatile
    private var cachedState: FirebaseInitState = FirebaseInitState.Uninitialized

    private val _state = MutableStateFlow<FirebaseInitState>(FirebaseInitState.Uninitialized)
    val state: StateFlow<FirebaseInitState> = _state.asStateFlow()

    fun ensureInitialized(context: Context): FirebaseInitState {
        val current = cachedState
        if (current is FirebaseInitState.Ready) {
            return current
        }

        synchronized(initLock) {
            val rechecked = cachedState
            if (rechecked is FirebaseInitState.Ready) {
                return rechecked
            }

            val appContext = context.applicationContext ?: context
            val result = try {
                val existingApps = FirebaseApp.getApps(appContext)
                val app = if (existingApps.isNotEmpty()) {
                    FirebaseApp.getInstance()
                } else {
                    val googleAppIdRes = appContext.resources.getIdentifier(
                        "google_app_id",
                        "string",
                        appContext.packageName
                    )
                    if (googleAppIdRes == 0) {
                        null
                    } else {
                        FirebaseApp.initializeApp(appContext)
                    }
                }

                if (app != null) {
                    val projectId = app.options.projectId?.takeIf { it.isNotBlank() } ?: "configured"
                    Log.d(TAG, "FirebaseApp initialized successfully (projectId=$projectId).")
                    FirebaseInitState.Ready(projectId)
                } else {
                    val msg = "Firebase is not configured for ${appContext.packageName}. " +
                        "Make sure app/google-services.json exists in your repository and matches applicationId."
                    Log.e(TAG, msg)
                    FirebaseInitState.ConfigurationError(msg)
                }
            } catch (e: Exception) {
                val msg = "Firebase initialization failed: ${e.localizedMessage ?: e.javaClass.simpleName}. " +
                    "Verify app/google-services.json matches ${appContext.packageName}."
                Log.e(TAG, msg, e)
                FirebaseInitState.ConfigurationError(msg)
            }

            cachedState = result
            _state.value = result
            return result
        }
    }

    internal fun resetForTesting() {
        synchronized(initLock) {
            cachedState = FirebaseInitState.Uninitialized
            _state.value = FirebaseInitState.Uninitialized
        }
    }
}
