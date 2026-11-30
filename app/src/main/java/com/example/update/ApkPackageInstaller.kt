package com.example.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class ApkInstallEvent {
    data class SessionCommitted(val sessionId: Int) : ApkInstallEvent()
    data class UserConfirmationRequired(val confirmIntent: Intent) : ApkInstallEvent()
    data class Succeeded(val statusCode: Int, val rawMessage: String?) : ApkInstallEvent()
    data class Cancelled(val statusCode: Int, val rawMessage: String?) : ApkInstallEvent()
    data class Failed(
        val statusCode: Int,
        val statusLabel: String,
        val rawMessage: String?,
        val friendlyMessage: String,
        val remediationHint: String
    ) : ApkInstallEvent()
}

data class MappedInstallStatus(
    val statusLabel: String,
    val friendlyMessage: String,
    val remediationHint: String
)

class ApkPackageInstaller(context: Context) {
    private val appContext = context.applicationContext ?: context
    private var activeReceiver: BroadcastReceiver? = null

    fun canRequestPackageInstalls(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            android.net.Uri.parse("package:${appContext.packageName}")
        )
    }

    suspend fun installApkViaPackageInstaller(
        apkFile: File,
        onEvent: (ApkInstallEvent) -> Unit
    ) {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            onEvent(
                ApkInstallEvent.Failed(
                    statusCode = PackageInstaller.STATUS_FAILURE_INVALID,
                    statusLabel = "STATUS_FAILURE_INVALID",
                    rawMessage = "APK file missing or empty before PackageInstaller commit.",
                    friendlyMessage = "Temporary APK file is missing or empty.",
                    remediationHint = "Tap Check for Updates and download the update again."
                )
            )
            return
        }

        unregisterActiveReceiver()

        var sessionId = -1
        var session: PackageInstaller.Session? = null
        try {
            withContext(Dispatchers.IO) {
                val installer = appContext.packageManager.packageInstaller
                // Abandon any stale incomplete sessions owned by Jarvis Mobile
                try {
                    installer.mySessions.forEach { info ->
                        runCatching { installer.abandonSession(info.sessionId) }
                    }
                } catch (_: Exception) {
                }

                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(BuildConfig.APPLICATION_ID)
                    setSize(apkFile.length())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
                    }
                }

                sessionId = installer.createSession(params)
                val action = "${BuildConfig.APPLICATION_ID}.APK_INSTALL_RESULT.$sessionId"

                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent == null) return
                        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
                        val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

                        when (status) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                val confirmIntent = IntentCompat.getParcelableExtra(
                                    intent,
                                    Intent.EXTRA_INTENT,
                                    Intent::class.java
                                )
                                if (confirmIntent != null) {
                                    onEvent(ApkInstallEvent.UserConfirmationRequired(confirmIntent))
                                } else {
                                    unregisterActiveReceiver()
                                    onEvent(
                                        ApkInstallEvent.Failed(
                                            statusCode = PackageInstaller.STATUS_FAILURE,
                                            statusLabel = "MISSING_CONFIRM_INTENT",
                                            rawMessage = rawMessage,
                                            friendlyMessage = "Android asked for install confirmation without providing a prompt Intent.",
                                            remediationHint = "Try tapping Install Now again or use the FileProvider fallback."
                                        )
                                    )
                                }
                            }

                            PackageInstaller.STATUS_SUCCESS -> {
                                unregisterActiveReceiver()
                                onEvent(ApkInstallEvent.Succeeded(status, rawMessage))
                            }

                            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                                unregisterActiveReceiver()
                                onEvent(ApkInstallEvent.Cancelled(status, rawMessage))
                            }

                            else -> {
                                unregisterActiveReceiver()
                                val mapped = mapStatusToDiagnostic(status, rawMessage)
                                onEvent(
                                    ApkInstallEvent.Failed(
                                        statusCode = status,
                                        statusLabel = mapped.statusLabel,
                                        rawMessage = rawMessage,
                                        friendlyMessage = mapped.friendlyMessage,
                                        remediationHint = mapped.remediationHint
                                    )
                                )
                            }
                        }
                    }
                }

                activeReceiver = receiver
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    IntentFilter(action),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )

                val createdSession = installer.openSession(sessionId)
                session = createdSession

                createdSession.openWrite("jarvis-update.apk", 0, apkFile.length()).use { out ->
                    apkFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                    createdSession.fsync(out)
                }

                val callbackIntent = Intent(action).setPackage(appContext.packageName)
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    sessionId,
                    callbackIntent,
                    flags
                )

                onEvent(ApkInstallEvent.SessionCommitted(sessionId))
                createdSession.commit(pendingIntent.intentSender)
                createdSession.close()
                session = null
            }
        } catch (e: Exception) {
            runCatching { session?.abandon() }
            if (sessionId >= 0) {
                runCatching { appContext.packageManager.packageInstaller.abandonSession(sessionId) }
            }
            unregisterActiveReceiver()
            throw e
        }
    }

    fun unregisterActiveReceiver() {
        val receiver = activeReceiver ?: return
        activeReceiver = null
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
    }

    companion object {
        fun statusCodeToLabel(statusCode: Int): String = when (statusCode) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> "STATUS_PENDING_USER_ACTION"
            PackageInstaller.STATUS_SUCCESS -> "STATUS_SUCCESS"
            PackageInstaller.STATUS_FAILURE -> "STATUS_FAILURE"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "STATUS_FAILURE_BLOCKED"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "STATUS_FAILURE_ABORTED"
            PackageInstaller.STATUS_FAILURE_INVALID -> "STATUS_FAILURE_INVALID"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "STATUS_FAILURE_CONFLICT"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "STATUS_FAILURE_STORAGE"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "STATUS_FAILURE_INCOMPATIBLE"
            else -> "STATUS_UNKNOWN($statusCode)"
        }

        fun mapStatusToDiagnostic(statusCode: Int, rawMessage: String?): MappedInstallStatus {
            val label = statusCodeToLabel(statusCode)
            val msg = rawMessage.orEmpty()
            val upper = msg.uppercase()

            return when {
                upper.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") ||
                    upper.contains("SIGNATURES") ||
                    statusCode == PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                    val isDowngrade = upper.contains("VERSION_DOWNGRADE")
                    if (isDowngrade) {
                        MappedInstallStatus(
                            statusLabel = label,
                            friendlyMessage = "Android blocked installation because the APK versionCode is older than the installed app ($msg).",
                            remediationHint = "Build a newer GitHub Actions release with a higher versionCode so your data updates in place."
                        )
                    } else {
                        MappedInstallStatus(
                            statusLabel = label,
                            friendlyMessage = "Android blocked updating over the installed app due to a package or signing certificate conflict (${msg.ifBlank { label }}).",
                            remediationHint = "INSTALL_FAILED_UPDATE_INCOMPATIBLE means the new APK is signed with a different key than the installed app, and Android cannot change a signing identity in place. Install a release signed with the same keystore that signed the installed app (DEBUG_KEYSTORE_BASE64 secret or debug.keystore.base64). A one-time reinstall is the only alternative and is never done automatically."
                        )
                    }
                }

                upper.contains("INSTALL_FAILED_VERSION_DOWNGRADE") -> {
                    MappedInstallStatus(
                        statusLabel = label,
                        friendlyMessage = "Android blocked version downgrade ($msg).",
                        remediationHint = "Trigger a newer CI build with a higher GITHUB_RUN_NUMBER / versionCode."
                    )
                }

                statusCode == PackageInstaller.STATUS_FAILURE_STORAGE || upper.contains("INSUFFICIENT_STORAGE") -> {
                    MappedInstallStatus(
                        statusLabel = label,
                        friendlyMessage = "Insufficient device storage to install the update (${msg.ifBlank { label }}).",
                        remediationHint = "Free some storage space on the phone and tap Install Now again."
                    )
                }

                statusCode == PackageInstaller.STATUS_FAILURE_INVALID || upper.contains("PARSE_FAILED") -> {
                    MappedInstallStatus(
                        statusLabel = label,
                        friendlyMessage = "Android rejected the APK as invalid or corrupted (${msg.ifBlank { label }}).",
                        remediationHint = "Re-download the update APK and verify the GitHub Release asset is a complete universal APK."
                    )
                }

                statusCode == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                    MappedInstallStatus(
                        statusLabel = label,
                        friendlyMessage = "APK is incompatible with this device ABI or Android OS version (${msg.ifBlank { label }}).",
                        remediationHint = "Verify minSdk/targetSdk and universal ABI compatibility in app/build.gradle.kts."
                    )
                }

                statusCode == PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                    MappedInstallStatus(
                        statusLabel = label,
                        friendlyMessage = "Installation was blocked by Android security / Play Protect / device policy (${msg.ifBlank { label }}).",
                        remediationHint = "Check Android Unknown App Sources permission and any Play Protect prompt."
                    )
                }

                else -> {
                    MappedInstallStatus(
                        statusLabel = label,
                        friendlyMessage = "Android PackageInstaller reported failure: ${msg.ifBlank { label }}.",
                        remediationHint = "Inspect the diagnostic card below for certificate, versionCode, and PackageInstaller status details."
                    )
                }
            }
        }
    }
}
