package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ai.FREE_GEMINI_MODELS
import com.example.ai.FirebaseInitState
import com.example.data.local.JarvisPreferences
import com.example.ui.StorageStats
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HolographicLoader
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.GlassBorderCyan
import com.example.update.ApkDiagnosticReport
import com.example.update.AppUpdateState
import com.example.voice.PiperModelState
import com.example.voice.PiperVoiceAvailability
import java.util.Locale

@Composable
internal fun SystemDashboardTab(
    preferences: JarvisPreferences,
    storageStats: StorageStats,
    firebaseInitState: FirebaseInitState,
    appCheckDebugToken: String?,
    updateState: AppUpdateState,
    updateDiagnostics: ApkDiagnosticReport? = null,
    isOnline: Boolean,
    isRecognitionAvailable: Boolean,
    ttsReady: Boolean,
    onUpdateAppCheckDebugToken: (String) -> Unit,
    onCheckForUpdates: (String?) -> Unit,
    onStartInAppUpdate: () -> Unit,
    onCancelUpdateDownload: () -> Unit,
    onInstallDownloadedUpdate: (String) -> Unit,
    onDeleteDownloadedUpdate: () -> Unit,
    onToggleAutoCheckUpdates: (Boolean) -> Unit,
    onSelectModel: (String) -> Unit,
    onCreatePwaCloudflareKit: () -> Unit,
    onExportBackup: () -> Unit,
    piperModelState: PiperModelState = PiperModelState.NotDownloaded,
    piperReady: Boolean = false,
    piperError: String? = null,
    onDownloadPiperModel: () -> Unit = {},
    onDeletePiperModel: () -> Unit = {},
    onTestPiperVoice: () -> Unit = {},
    onSelectTtsEngine: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var customTokenInput by rememberSaveable { mutableStateOf("") }
    var repoInput by rememberSaveable(preferences.updateRepoSlug) {
        mutableStateOf(preferences.updateRepoSlug.ifBlank { BuildConfig.GITHUB_REPO })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HudSectionHeader(
                title = "SYSTEM & DIAGNOSTICS",
                subtitle = "Manage updates, free-tier AI models, App Check tokens, storage, and service health",
                icon = Icons.Filled.Security
            )
        }

        // 1. App Updates & Version
        item {
            GlassHudCard(borderColor = ElectricCyan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = ElectricCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("APP VERSION & UPDATES", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(
                        text = "v${BuildConfig.VERSION_NAME} (#${BuildConfig.BUILD_NUMBER})",
                        accentColor = ElectricCyan
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("GitHub Repository (owner/repo)") },
                    placeholder = { Text("username/jarvis-mobile") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = GlassBorderCyan,
                        focusedContainerColor = ElevatedNavy,
                        unfocusedContainerColor = ElevatedNavy
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_repo_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Auto-check on launch",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Switch(
                        checked = preferences.autoCheckUpdates,
                        onCheckedChange = onToggleAutoCheckUpdates,
                        modifier = Modifier.testTag("auto_check_updates_switch")
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onCheckForUpdates(repoInput) },
                    enabled = updateState !is AppUpdateState.Checking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = DeepSpaceBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("check_updates_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (updateState is AppUpdateState.Checking) "Checking GitHub Releases..." else "Check for Updates")
                }

                when (updateState) {
                    is AppUpdateState.Checking -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        HolographicLoader(label = "Checking GitHub Releases...")
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    is AppUpdateState.UpToDate -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        StatusPill(
                            text = buildString {
                                append("Up to date (${updateState.checkedRepo})")
                                updateState.latestTag?.let { append(" · Latest: $it") }
                            },
                            accentColor = EmeraldOnline
                        )
                    }

                    is AppUpdateState.UpdateAvailable -> {
                        val release = updateState.release
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ElevatedNavy,
                            border = BorderStroke(1.dp, EmeraldOnline.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                StatusPill(
                                    text = "UPDATE AVAILABLE: ${release.tagName}",
                                    accentColor = EmeraldOnline,
                                    showPulseDot = true
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(text = release.title, style = MaterialTheme.typography.titleSmall)
                                val metaParts = listOfNotNull(
                                    release.apkFileName,
                                    release.apkSizeBytes?.let { "${String.format(Locale.US, "%.1f", it / (1024.0 * 1024.0))} MB" },
                                    release.publishedAt.takeIf { it.isNotBlank() }
                                )
                                if (metaParts.isNotEmpty()) {
                                    Text(
                                        text = metaParts.joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (release.releaseNotes.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = release.releaseNotes.take(280),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!release.apkDownloadUrl.isNullOrBlank()) {
                                        Button(
                                            onClick = onStartInAppUpdate,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = EmeraldOnline,
                                                contentColor = DeepSpaceBlack
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("download_update_button")
                                        ) {
                                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Download & Install")
                                        }
                                    }
                                    if (release.htmlUrl.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                try {
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                                                } catch (_: Exception) {
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Release Notes")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is AppUpdateState.Downloading -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        val progress = updateState.progress
                        val downloadedMb = String.format(Locale.US, "%.1f", updateState.bytesDownloaded / (1024.0 * 1024.0))
                        val totalLabel = if (updateState.totalBytes > 0L) {
                            " / ${String.format(Locale.US, "%.1f", updateState.totalBytes / (1024.0 * 1024.0))} MB"
                        } else {
                            " MB"
                        }
                        Text(
                            text = "Downloading temp APK (${updateState.release.tagName}): $downloadedMb$totalLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElectricCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onCancelUpdateDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel Download")
                        }
                    }

                    is AppUpdateState.ReadyToInstall -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ElevatedNavy,
                            border = BorderStroke(1.dp, EmeraldOnline.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                StatusPill(
                                    text = "TEMP APK READY (${updateState.release.tagName})",
                                    accentColor = EmeraldOnline
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Temporary APK downloaded. Android's installer will install the update, and the temp APK will be deleted automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onInstallDownloadedUpdate(updateState.apkFilePath) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = EmeraldOnline,
                                            contentColor = DeepSpaceBlack
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Install Now")
                                    }
                                    OutlinedButton(
                                        onClick = onDeleteDownloadedUpdate,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Delete Temp")
                                    }
                                }
                            }
                        }
                    }

                    is AppUpdateState.Installing -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ElevatedNavy,
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                StatusPill(
                                    text = "INSTALLING ${updateState.release.tagName}",
                                    accentColor = ElectricCyan,
                                    showPulseDot = true
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Handing validated APK to Android PackageInstaller. Accept the system prompt to complete the update (your existing data stays intact).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }

                    is AppUpdateState.Error -> {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWorking
                        )
                        val hint = updateState.diagnostics?.remediationHint
                        if (!hint.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!updateState.fallbackReleasesUrl.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateState.fallbackReleasesUrl)))
                                    } catch (_: Exception) {
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open GitHub Releases in Browser")
                            }
                        }
                    }

                    AppUpdateState.Idle -> Unit
                }

                if (updateDiagnostics != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    UpdateDiagnosticsCard(diagnostics = updateDiagnostics)
                }
            }
        }

        // 2. Billing Policy
        item {
            GlassHudCard(borderColor = EmeraldOnline) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("BILLING POLICY", style = MaterialTheme.typography.titleMedium)
                    StatusPill(text = "$0.00 / FREE TIER ONLY", accentColor = EmeraldOnline)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Paid Gemini models, paid databases, and paid cloud servers are strictly disabled. No client-side API keys are stored in APK code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 3. J.A.R.V.I.S. Offline Voice (Piper ONNX)
        item {
            val downloaded = piperModelState is PiperModelState.Ready
            GlassHudCard(borderColor = if (downloaded) EmeraldOnline else ElectricCyan) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = ElectricCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("J.A.R.V.I.S. OFFLINE VOICE", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusPill(
                        text = when (piperModelState) {
                            is PiperModelState.Ready -> "READY · ${piperModelState.sampleRate} Hz"
                            is PiperModelState.Downloading -> "DOWNLOADING"
                            is PiperModelState.Error -> "ERROR"
                            PiperModelState.NotDownloaded -> "NOT DOWNLOADED"
                        },
                        accentColor = when (piperModelState) {
                            is PiperModelState.Ready -> EmeraldOnline
                            is PiperModelState.Error -> CrimsonAlert
                            else -> AmberWorking
                        }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Piper VITS voice (jgkawell/jarvis, en_GB) synthesised fully on-device by ONNX Runtime. " +
                        "The ~63 MB model is downloaded on demand into app storage — no model weights ship inside the APK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                when (piperModelState) {
                    is PiperModelState.Downloading -> {
                        val doneMb = String.format(Locale.US, "%.1f", piperModelState.bytesDownloaded / (1024.0 * 1024.0))
                        val totalMb = String.format(Locale.US, "%.1f", piperModelState.totalBytes / (1024.0 * 1024.0))
                        Text(
                            "Downloading voice model: $doneMb / $totalMb MB",
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { piperModelState.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is PiperModelState.Ready -> {
                        Text(
                            "On disk: ${String.format(Locale.US, "%.1f", piperModelState.bytesOnDisk / (1024.0 * 1024.0))} MB · " +
                                "${piperModelState.sampleRate} Hz mono PCM · ${if (piperReady) "session loaded" else "loads on first use"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldOnline
                        )
                    }

                    is PiperModelState.Error -> {
                        Text(
                            piperModelState.message,
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonAlert
                        )
                    }

                    PiperModelState.NotDownloaded -> {
                        Text(
                            "Not downloaded. Android system TTS is used until the model is installed.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (piperModelState !is PiperModelState.Downloading) {
                    piperError?.let { error ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(error, style = MaterialTheme.typography.labelSmall, color = AmberWorking)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onDownloadPiperModel,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = DeepSpaceBlack
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("download_piper_voice_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (downloaded) "Update Voice Model" else "Download Voice Model")
                        }
                        OutlinedButton(
                            onClick = onTestPiperVoice,
                            enabled = downloaded,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("test_piper_voice_button")
                        ) {
                            Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Test Voice")
                        }
                    }
                    if (downloaded) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onDeletePiperModel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("delete_piper_voice_button")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete Voice Model")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("TTS ENGINE", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                val selectedEngine = preferences.resolvedTtsEngine()
                listOf(
                    PiperVoiceAvailability.ENGINE_PIPER to "Piper J.A.R.V.I.S. (Offline)",
                    PiperVoiceAvailability.ENGINE_ANDROID to "Android System TTS"
                ).forEach { (engine, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectTtsEngine(engine) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedEngine == engine,
                            onClick = { onSelectTtsEngine(engine) },
                            modifier = Modifier.testTag("tts_engine_${engine.lowercase(Locale.US)}")
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            if (engine == PiperVoiceAvailability.ENGINE_PIPER && !downloaded) {
                                Text(
                                    "Download the voice model to enable this engine.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberWorking
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Free-Tier Gemini Model Picker
        item {
            GlassHudCard {
                Text("FREE-TIER GEMINI MODEL", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(modifier = Modifier.height(6.dp))
                FREE_GEMINI_MODELS.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectModel(option.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = preferences.selectedModelId == option.id,
                            onClick = { onSelectModel(option.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(option.displayName, style = MaterialTheme.typography.titleSmall)
                                StatusPill(text = option.costLabel, accentColor = EmeraldOnline)
                            }
                            Text(
                                option.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (firebaseInitState is FirebaseInitState.ConfigurationError) {
            item {
                GlassHudCard(borderColor = CrimsonAlert) {
                    Text(
                        text = "FIREBASE CONFIGURATION NOTICE",
                        style = MaterialTheme.typography.titleSmall,
                        color = CrimsonAlert
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = firebaseInitState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (BuildConfig.DEBUG && firebaseInitState is FirebaseInitState.Ready) {
            item {
                val projectId = firebaseInitState.projectId
                GlassHudCard(borderColor = ElectricCyan) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Key, contentDescription = null, tint = ElectricCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "APP CHECK PHONE DEBUG TOKEN",
                            style = MaterialTheme.typography.titleSmall,
                            color = ElectricCyan
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Debug APKs installed directly on a phone must register this token in Firebase Console → App Check → Apps → com.aistudio.jarvismobile.jrv4xk → Manage debug tokens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!appCheckDebugToken.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ElevatedNavy,
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = appCheckDebugToken,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = ElectricCyan,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(appCheckDebugToken))
                                    Toast.makeText(context, "Debug token copied", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("copy_appcheck_token_system")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Copy Token")
                            }
                            if (projectId != "configured") {
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            val url = "https://console.firebase.google.com/project/$projectId/appcheck/apps"
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        } catch (_: Exception) {
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Console")
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = customTokenInput,
                        onValueChange = { customTokenInput = it },
                        label = { Text("Or paste a registered debug token UUID") },
                        placeholder = { Text("xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_appcheck_token_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onUpdateAppCheckDebugToken(customTokenInput)
                            customTokenInput = ""
                        },
                        enabled = customTokenInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("apply_appcheck_token_button")
                    ) {
                        Text("Apply Debug Token")
                    }
                }
            }
        }

        // 4. Connected Services
        item {
            GlassHudCard {
                Text("CONNECTED SERVICES & STATUS", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(modifier = Modifier.height(8.dp))
                val readyProjectId = (firebaseInitState as? FirebaseInitState.Ready)?.projectId
                ServiceStatusRow(
                    name = "Gemini Free Tier (Firebase AI Logic + App Check)",
                    status = when {
                        readyProjectId == null -> "Configuration Missing (Check google-services.json)"
                        isOnline -> "Online · Ready ($readyProjectId)"
                        else -> "Offline (Requires Internet)"
                    },
                    ok = readyProjectId != null && isOnline
                )
                ServiceStatusRow(
                    name = "Gemini Live Native Audio (${preferences.liveVoiceName})",
                    status = when {
                        readyProjectId == null -> "Needs google-services.json"
                        isOnline -> "${preferences.liveModelId} ($0 Free Tier)"
                        else -> "Offline (Fallback TTS available)"
                    },
                    ok = readyProjectId != null && isOnline
                )
                ServiceStatusRow(
                    name = "Android SpeechRecognizer (Fallback STT)",
                    status = if (isRecognitionAvailable) "Available (Requires Internet/OS)" else "Unavailable (Use Keyboard Mic)",
                    ok = isRecognitionAvailable
                )
                ServiceStatusRow(
                    name = "Android TextToSpeech (Fallback TTS)",
                    status = if (ttsReady) "Ready (On-Device Free)" else "Initializing",
                    ok = ttsReady
                )
                ServiceStatusRow(
                    name = "J.A.R.V.I.S. Piper ONNX (Offline TTS)",
                    status = when (piperModelState) {
                        is PiperModelState.Ready ->
                            "Ready · ${piperModelState.sampleRate} Hz on-device (${String.format(Locale.US, "%.1f", piperModelState.bytesOnDisk / (1024.0 * 1024.0))} MB)"
                        is PiperModelState.Downloading -> "Downloading voice model…"
                        is PiperModelState.Error -> "Load error (Android TTS active)"
                        PiperModelState.NotDownloaded -> "Model not downloaded (Android TTS active)"
                    },
                    ok = piperModelState is PiperModelState.Ready
                )
                ServiceStatusRow(
                    name = "Room SQLite Local Persistence",
                    status = "Active (Offline, Free)",
                    ok = true
                )
                ServiceStatusRow(
                    name = "Web Research (Wikipedia / HN / GitHub APIs)",
                    status = if (isOnline) "Ready ($0 Public Endpoints)" else "Offline (Requires Internet)",
                    ok = isOnline
                )
            }
        }

        // 5. Storage Telemetry
        item {
            GlassHudCard {
                Text("DEVICE STORAGE TELEMETRY", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Projects: ${storageStats.projectCount}  ·  Files: ${storageStats.fileCount}  ·  Memories: ${storageStats.memoryCount}  ·  Tasks: ${storageStats.taskCount}  ·  Chat Messages: ${storageStats.messageCount}",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Estimated Stored Content Size: ~${storageStats.estimatedKb} KB (On-device SQLite)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onExportBackup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Export Full Workspace Backup (.json)")
                }
            }
        }

        // 6. Companion PWA Kit
        item {
            GlassHudCard(borderColor = ElectricCyan) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.RocketLaunch, contentDescription = null, tint = ElectricCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("PHONE-ONLY PWA + CLOUDFLARE KIT", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Generate a companion web PWA starter repo for Cloudflare Pages + Workers ($0 free plan) inside Projects and export its ZIP.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onCreatePwaCloudflareKit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = DeepSpaceBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_pwa_kit_button")
                ) {
                    Text("Generate PWA + Cloudflare Kit Project")
                }
            }
        }
    }
}

@Composable
private fun ServiceStatusRow(name: String, status: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.CloudOff,
                contentDescription = null,
                tint = if (ok) EmeraldOnline else AmberWorking,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(name, style = MaterialTheme.typography.bodySmall)
                Text(
                    status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (ok) EmeraldOnline else AmberWorking
                )
            }
        }
        Icon(
            imageVector = Icons.Filled.CloudQueue,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun UpdateDiagnosticsCard(diagnostics: ApkDiagnosticReport) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ElevatedNavy,
        border = BorderStroke(
            1.dp,
            when (diagnostics.signingMatch) {
                false -> CrimsonAlert.copy(alpha = 0.7f)
                true -> EmeraldOnline.copy(alpha = 0.45f)
                null -> GlassBorderCyan
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("update_diagnostics_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = "INSTALL DIAGNOSTICS",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricCyan
            )
            Text(
                text = "Download: ${diagnostics.downloadStatus}",
                style = MaterialTheme.typography.labelSmall
            )
            diagnostics.apkFileSizeBytes?.let { size ->
                val expectedNote = diagnostics.expectedSizeBytes?.let { " / expected ${String.format(Locale.US, "%.1f MB", it / (1024.0 * 1024.0))}" }.orEmpty()
                Text(
                    text = "APK Size: ${String.format(Locale.US, "%.2f MB", size / (1024.0 * 1024.0))} ($size B$expectedNote)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Package ID: ${diagnostics.downloadedPackageName ?: "n/a"} (installed: ${diagnostics.installedPackageName})",
                style = MaterialTheme.typography.labelSmall,
                color = if (diagnostics.downloadedPackageName == null || diagnostics.downloadedPackageName == diagnostics.installedPackageName) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    CrimsonAlert
                }
            )
            if (diagnostics.installedVersionCode != null || diagnostics.downloadedVersionCode != null) {
                Text(
                    text = "Version Code: installed #${diagnostics.installedVersionCode ?: "?"} → downloaded #${diagnostics.downloadedVersionCode ?: "?"} (${diagnostics.downloadedVersionName ?: "n/a"})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val certStatus = when (diagnostics.signingMatch) {
                true -> "MATCHED (${diagnostics.downloadedCertSha256Prefix.orEmpty()}…)"
                false -> "MISMATCH (installed ${diagnostics.installedCertSha256Prefix ?: "?"}… vs APK ${diagnostics.downloadedCertSha256Prefix ?: "?"}…)"
                null -> "Unavailable before install"
            }
            Text(
                text = "Signing Cert: $certStatus",
                style = MaterialTheme.typography.labelSmall,
                color = when (diagnostics.signingMatch) {
                    true -> EmeraldOnline
                    false -> CrimsonAlert
                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            diagnostics.installerLaunchMethod?.let { method ->
                Text(
                    text = "Installer Method: $method",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (diagnostics.installerStatusLabel != null || diagnostics.installerRawMessage != null) {
                Text(
                    text = "Installer Status: ${diagnostics.installerStatusLabel ?: "n/a"}${diagnostics.installerRawMessage?.let { " · $it" }.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = if (diagnostics.installerStatusLabel == "STATUS_SUCCESS") EmeraldOnline else AmberWorking
                )
            }
            if (diagnostics.validationSummary.isNotBlank()) {
                Text(
                    text = diagnostics.validationSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
