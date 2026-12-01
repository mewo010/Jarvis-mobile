package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.FirebaseInitState
import com.example.ai.configureAppCheck
import com.example.export.ZipExporter
import com.example.ui.JarvisViewModel
import com.example.ui.components.SandboxedHtmlPreviewDialog
import com.example.ui.components.SensitivePromptDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.rememberReducedMotion
import com.example.ui.screens.CoreHubScreen
import com.example.ui.screens.DeveloperScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HubSubTab
import com.example.ui.screens.ProjectsAndFilesScreen
import com.example.ui.screens.VoiceScreen
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CyanHairline
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.JarvisTheme
import com.example.ui.theme.TealHud
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateState
import java.io.File
import java.util.Locale

enum class PrimaryDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Filled.Home),
    VOICE("voice", "Voice", Icons.Filled.Mic),
    DEVELOPER("developer", "Dev", Icons.Filled.Code),
    PROJECTS("projects", "Projects", Icons.Filled.Folder),
    HUB("hub", "Core", Icons.Filled.Hub)
}

private data class DeviceBatteryStatus(
    val percent: Int?,
    val isCharging: Boolean
)

@Composable
private fun rememberDeviceBatteryStatus(): DeviceBatteryStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(readBatteryIntent(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                status = readBatteryIntent(intent)
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        try {
            context.registerReceiver(receiver, filter)
        } catch (_: Exception) {
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) {
            }
        }
    }
    return status
}

private fun readBatteryIntent(intent: Intent?): DeviceBatteryStatus {
    if (intent == null) return DeviceBatteryStatus(percent = null, isCharging = false)
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else null
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = plugged == BatteryManager.BATTERY_STATUS_CHARGING || plugged == BatteryManager.BATTERY_STATUS_FULL
    return DeviceBatteryStatus(percent = pct, isCharging = charging)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize FirebaseApp (once, via applicationContext) and App Check BEFORE Compose UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            JarvisTheme {
                JarvisRootApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisRootApp(
    viewModel: JarvisViewModel = viewModel()
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    val batteryStatus = rememberDeviceBatteryStatus()

    var currentTab by rememberSaveable { mutableStateOf(PrimaryDestination.HOME) }
    var hubSubTab by rememberSaveable { mutableStateOf(HubSubTab.TASKS) }
    var openFilesOnProjects by rememberSaveable { mutableStateOf(false) }

    val orbState by viewModel.orbState.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val allFiles by viewModel.allFiles.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()

    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val isWorking by viewModel.isWorking.collectAsStateWithLifecycle()
    val devStageLabel by viewModel.devStageLabel.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val isQuotaExceeded by viewModel.lastQuotaExceeded.collectAsStateWithLifecycle()
    val sensitiveWarning by viewModel.pendingSensitiveWarning.collectAsStateWithLifecycle()

    val liveVoiceState by viewModel.liveVoiceState.collectAsStateWithLifecycle()
    val pendingLiveToolConfirmation by viewModel.pendingLiveToolConfirmation.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val isRecognitionAvailable by viewModel.isRecognitionAvailable.collectAsStateWithLifecycle()
    val ttsReady by viewModel.ttsReady.collectAsStateWithLifecycle()
    val lastVoiceMetrics by viewModel.lastVoiceMetrics.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val latestGeneratedProjectId by viewModel.latestGeneratedProjectId.collectAsStateWithLifecycle()
    val previewHtml by viewModel.previewHtmlContent.collectAsStateWithLifecycle()
    val exportResult by viewModel.exportResult.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()

    val isResearching by viewModel.isResearching.collectAsStateWithLifecycle()
    val researchSources by viewModel.researchSources.collectAsStateWithLifecycle()
    val researchReport by viewModel.researchReport.collectAsStateWithLifecycle()
    val researchWarnings by viewModel.researchWarnings.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val firebaseInitState by viewModel.firebaseInitState.collectAsStateWithLifecycle()
    val appCheckDebugToken by viewModel.appCheckDebugToken.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val updateDiagnostics by viewModel.updateDiagnostics.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val piperModelState by viewModel.piperModelState.collectAsStateWithLifecycle()
    val piperReady by viewModel.piperReady.collectAsStateWithLifecycle()
    val piperError by viewModel.piperError.collectAsStateWithLifecycle()

    val isOnline = viewModel.isNetworkAvailable()

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingApkToInstall by remember { mutableStateOf<File?>(null) }
    var activeFallbackApk by remember { mutableStateOf<File?>(null) }
    var autoLaunchedApkPath by remember { mutableStateOf<String?>(null) }

    val confirmPackageInstallLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        pendingApkToInstall = null
        // Do NOT delete the temp APK here — PackageInstaller BroadcastReceiver handles terminal STATUS_SUCCESS / STATUS_FAILURE_*.
    }

    val fallbackActionViewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val file = activeFallbackApk
        activeFallbackApk = null
        pendingApkToInstall = null
        if (file != null) {
            viewModel.onFallbackInstallerClosed(file, result.resultCode)
        }
    }

    fun launchApkInstaller(apkFile: File) {
        if (!apkFile.exists()) {
            Toast.makeText(context, "Update file missing; please download again.", Toast.LENGTH_SHORT).show()
            viewModel.cleanupDownloadedUpdate()
            return
        }
        viewModel.dismissUpdateDialog()
        viewModel.installDownloadedApk(
            apkFile = apkFile,
            onUserConfirmationRequired = { confirmIntent ->
                try {
                    confirmPackageInstallLauncher.launch(confirmIntent)
                } catch (e: Exception) {
                    Toast.makeText(
                        context,
                        "Unable to open install confirmation: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onFallbackActionViewRequired = { fallbackFile ->
                try {
                    activeFallbackApk = fallbackFile
                    val installIntent = AppUpdateChecker.buildInstallIntent(context, fallbackFile)
                    fallbackActionViewLauncher.launch(installIntent)
                } catch (e: Exception) {
                    activeFallbackApk = null
                    Toast.makeText(
                        context,
                        "Unable to launch fallback installer: ${e.localizedMessage}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val file = pendingApkToInstall
        if (file != null && viewModel.canRequestPackageInstalls()) {
            pendingApkToInstall = null
            launchApkInstaller(file)
        } else if (file != null) {
            Toast.makeText(context, "Enable 'Allow from this source' to install updates.", Toast.LENGTH_LONG).show()
        }
    }

    fun triggerApkInstall(apkFile: File) {
        if (!viewModel.canRequestPackageInstalls()) {
            pendingApkToInstall = apkFile
            Toast.makeText(context, "Allow installing updates from Jarvis Mobile, then press Back.", Toast.LENGTH_LONG).show()
            unknownSourcesLauncher.launch(viewModel.buildUnknownSourcesSettingsIntent())
        } else {
            launchApkInstaller(apkFile)
        }
    }

    LaunchedEffect(updateState) {
        val ready = updateState as? AppUpdateState.ReadyToInstall
        if (ready != null && autoLaunchedApkPath != ready.apkFilePath) {
            autoLaunchedApkPath = ready.apkFilePath
            triggerApkInstall(File(ready.apkFilePath))
        } else if (updateState !is AppUpdateState.ReadyToInstall && updateState !is AppUpdateState.Installing) {
            autoLaunchedApkPath = null
        }
    }

    LaunchedEffect(statusBanner, exportResult) {
        val banner = statusBanner ?: return@LaunchedEffect
        val pendingExport = exportResult
        val actionLabel = if (pendingExport != null) "Share" else null
        val res = snackbarHostState.showSnackbar(
            message = banner,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Long
        )
        if (res == SnackbarResult.ActionPerformed && pendingExport != null) {
            val mime = if (pendingExport.fileName.endsWith(".zip")) "application/zip" else "application/json"
            ZipExporter.launchShareIntent(context, pendingExport.shareUri, mime, "Share ${pendingExport.fileName}")
        }
        viewModel.dismissBanner()
        viewModel.clearExportResult()
    }

    if (currentTab != PrimaryDestination.HOME) {
        BackHandler {
            currentTab = PrimaryDestination.HOME
        }
    }

    fun navigateModule(moduleId: String) {
        when (moduleId) {
            "home" -> currentTab = PrimaryDestination.HOME
            "voice" -> currentTab = PrimaryDestination.VOICE
            "developer" -> currentTab = PrimaryDestination.DEVELOPER
            "projects" -> {
                openFilesOnProjects = false
                currentTab = PrimaryDestination.PROJECTS
            }
            "files" -> {
                openFilesOnProjects = true
                currentTab = PrimaryDestination.PROJECTS
            }
            "tasks" -> {
                hubSubTab = HubSubTab.TASKS
                currentTab = PrimaryDestination.HUB
            }
            "memory" -> {
                hubSubTab = HubSubTab.MEMORY
                currentTab = PrimaryDestination.HUB
            }
            "research" -> {
                hubSubTab = HubSubTab.RESEARCH
                currentTab = PrimaryDestination.HUB
            }
            "system" -> {
                hubSubTab = HubSubTab.SYSTEM
                currentTab = PrimaryDestination.HUB
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = DeepSpaceBlack,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = ElectricCyan.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                                    modifier = Modifier.size(10.dp)
                                ) {}
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "J.A.R.V.I.S",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = ElectricCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(text = "$0", accentColor = EmeraldOnline)
                            }
                        },
                        actions = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(end = 12.dp)
                            ) {
                                if (liveVoiceState.isSessionConnected) {
                                    StatusPill(
                                        text = if (liveVoiceState.isMicMuted) "PAUSED" else "LIVE",
                                        accentColor = if (liveVoiceState.isMicMuted) AmberWorking else EmeraldOnline,
                                        showPulseDot = !liveVoiceState.isMicMuted,
                                        modifier = Modifier
                                            .clickable { currentTab = PrimaryDestination.VOICE }
                                            .testTag("topbar_live_pill")
                                    )
                                }
                                Icon(
                                    imageVector = if (isOnline) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                                    contentDescription = if (isOnline) "Network online" else "Network offline",
                                    tint = if (isOnline) TealHud else AmberWorking,
                                    modifier = Modifier.size(16.dp)
                                )
                                if (batteryStatus.percent != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (batteryStatus.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                                            contentDescription = "Battery ${batteryStatus.percent}%",
                                            tint = if (batteryStatus.percent <= 15) AmberWorking else ElectricCyan,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "${batteryStatus.percent}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                when (updateState) {
                                    is AppUpdateState.UpdateAvailable,
                                    is AppUpdateState.Downloading,
                                    is AppUpdateState.ReadyToInstall,
                                    is AppUpdateState.Installing -> {
                                        val badgeText = when (updateState) {
                                            is AppUpdateState.Downloading -> "DL..."
                                            is AppUpdateState.ReadyToInstall -> "INSTALL"
                                            is AppUpdateState.Installing -> "INST..."
                                            else -> "UPDATE"
                                        }
                                        StatusPill(
                                            text = badgeText,
                                            accentColor = ElectricCyan,
                                            showPulseDot = true,
                                            modifier = Modifier
                                                .clickable { viewModel.openUpdateDialog() }
                                                .testTag("topbar_update_pill")
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = DarkNavyPanel,
                            titleContentColor = ElectricCyan
                        )
                    )
                    HorizontalDivider(color = CyanHairline)
                }
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = DarkNavyPanel,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        actionColor = ElectricCyan
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    Column {
                        HorizontalDivider(color = CyanHairline)
                        NavigationBar(
                            containerColor = DarkNavyPanel,
                            tonalElevation = 8.dp
                        ) {
                            PrimaryDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = currentTab == dest,
                                    onClick = {
                                        if (dest == PrimaryDestination.PROJECTS) openFilesOnProjects = false
                                        currentTab = dest
                                    },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = ElectricCyan,
                                        selectedTextColor = ElectricCyan,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = ElectricCyan.copy(alpha = 0.18f)
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = DarkNavyPanel) {
                        PrimaryDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = currentTab == dest,
                                onClick = {
                                    if (dest == PrimaryDestination.PROJECTS) openFilesOnProjects = false
                                    currentTab = dest
                                },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = ElectricCyan,
                                    selectedTextColor = ElectricCyan,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = ElectricCyan.copy(alpha = 0.18f)
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(initialAlpha = 1f) togetherWith fadeOut(targetAlpha = 1f)
                            } else {
                                fadeIn() togetherWith fadeOut()
                            }
                        },
                        label = "primary_tab_transition"
                    ) { tab ->
                        when (tab) {
                            PrimaryDestination.HOME -> HomeScreen(
                                orbState = orbState,
                                rmsLevel = rmsLevel,
                                selectedModelId = preferences.selectedModelId,
                                messages = chatMessages,
                                isThinking = isThinking,
                                lastError = lastError,
                                isQuotaExceeded = isQuotaExceeded,
                                onSendPrompt = { viewModel.sendChatMessage(it) },
                                onStopAi = { viewModel.stopActiveAiOperation() },
                                onRetryLast = { viewModel.retryLastChat() },
                                onDismissError = { viewModel.dismissError() },
                                onClearChat = { viewModel.clearChatHistory() },
                                onSpeakMessage = { viewModel.speakText(it) },
                                onSaveToMemory = { snippet ->
                                    viewModel.saveMemory(
                                        category = "PROJECT_DETAIL",
                                        title = "Saved Insight",
                                        content = snippet.take(360)
                                    )
                                },
                                onNavigateModule = ::navigateModule,
                                firebaseInitState = firebaseInitState,
                                isOnline = isOnline,
                                batteryPercent = batteryStatus.percent,
                                isCharging = batteryStatus.isCharging
                            )

                            PrimaryDestination.VOICE -> VoiceScreen(
                                orbState = orbState,
                                liveVoiceState = liveVoiceState,
                                pendingToolConfirmation = pendingLiveToolConfirmation,
                                isListening = isListening,
                                isSpeaking = isSpeaking,
                                isThinking = isThinking,
                                rmsLevel = rmsLevel,
                                partialTranscript = partialTranscript,
                                voiceError = voiceError,
                                isRecognitionAvailable = isRecognitionAvailable,
                                ttsReady = ttsReady,
                                availableVoices = availableVoices,
                                preferences = preferences,
                                lastVoiceMetrics = lastVoiceMetrics,
                                recentMessages = chatMessages,
                                lastError = lastError,
                                isQuotaExceeded = isQuotaExceeded,
                                onStartLiveSession = { forceRefresh -> viewModel.startLiveVoiceSession(forceRefresh) },
                                onToggleLiveMute = { viewModel.toggleLiveMicMute() },
                                onInterruptLive = { viewModel.interruptLiveVoice() },
                                onEndLiveSession = { viewModel.endLiveVoiceSession() },
                                onSwitchToFallbackMode = { viewModel.switchToStandardVoiceFallback() },
                                onSwitchToLiveMode = { viewModel.switchToLiveVoiceMode() },
                                onClearLiveError = { viewModel.clearLiveVoiceError() },
                                onApproveLiveTool = { viewModel.approvePendingLiveTool() },
                                onDismissLiveTool = { viewModel.dismissPendingLiveTool() },
                                onLiveVoiceChange = { viewModel.setLiveVoiceName(it) },
                                onLiveModelChange = { viewModel.setLiveModelId(it) },
                                onStartListening = { viewModel.startVoiceConversation() },
                                onStopListening = { viewModel.stopVoiceListening() },
                                onInterruptSpeech = { viewModel.interruptSpeech() },
                                onSendVoiceTextFallback = { viewModel.sendChatMessage(it, speakReply = true) },
                                onRetryLast = { viewModel.retryLastChat() },
                                onDismissError = { viewModel.dismissError() },
                                onSpeechRateChange = { viewModel.setSpeechRate(it) },
                                onSpeechPitchChange = { viewModel.setSpeechPitch(it) },
                                onPreferredVoiceChange = { viewModel.setPreferredVoice(it) },
                                onAutoSpeakChange = { viewModel.setAutoSpeak(it) },
                                onFollowLanguageChange = { viewModel.setFollowSpeechLanguage(it) },
                                onHandsFreeLoopChange = { viewModel.setHandsFreeVoiceLoop(it) },
                                onSpeechLocaleChange = { viewModel.setSpeechLocaleTag(it) },
                                onSwitchToOfflineJarvisVoice = { viewModel.startOfflineJarvisVoiceMode() },
                                piperReady = piperReady,
                                piperModelInstalled = piperModelState is com.example.voice.PiperModelState.Ready
                            )

                            PrimaryDestination.DEVELOPER -> DeveloperScreen(
                                isWorking = isWorking,
                                stageLabel = devStageLabel,
                                latestProject = projects.firstOrNull { it.project.id == latestGeneratedProjectId },
                                lastError = lastError,
                                isQuotaExceeded = isQuotaExceeded,
                                onGenerateProject = { prompt, lang -> viewModel.buildSoftwareProject(prompt, lang) },
                                onCancelBuild = { viewModel.stopActiveAiOperation() },
                                onDismissError = { viewModel.dismissError() },
                                onOpenProjectFiles = { id ->
                                    viewModel.selectProject(id)
                                    openFilesOnProjects = true
                                    currentTab = PrimaryDestination.PROJECTS
                                },
                                onExportZip = { viewModel.exportProjectZip(it) },
                                onPreviewHtml = { viewModel.openHtmlPreview(it) }
                            )

                            PrimaryDestination.PROJECTS -> ProjectsAndFilesScreen(
                                projects = projects,
                                allFiles = allFiles,
                                selectedProjectId = selectedProjectId,
                                initialShowFilesTab = openFilesOnProjects,
                                onSelectProject = { viewModel.selectProject(it) },
                                onCreateProject = { name, lang -> viewModel.createBlankProject(name, lang) },
                                onDeleteProject = { viewModel.deleteProject(it) },
                                onSaveFileContent = { file, text -> viewModel.updateFileContent(file, text) },
                                onAddFile = { pid, path, content -> viewModel.addFileToProject(pid, path, content) },
                                onDeleteFile = { viewModel.deleteFile(it) },
                                onExportZip = { viewModel.exportProjectZip(it) },
                                onExportBackup = { viewModel.exportWorkspaceBackup() },
                                onPreviewHtml = { viewModel.openHtmlPreview(it) },
                                onNavigateDeveloper = { currentTab = PrimaryDestination.DEVELOPER }
                            )

                            PrimaryDestination.HUB -> CoreHubScreen(
                                activeSubTab = hubSubTab,
                                onSelectSubTab = { hubSubTab = it },
                                tasks = tasks,
                                memories = memories,
                                isThinking = isThinking,
                                isResearching = isResearching,
                                researchSources = researchSources,
                                researchReport = researchReport,
                                researchWarnings = researchWarnings,
                                preferences = preferences,
                                storageStats = storageStats,
                                firebaseInitState = firebaseInitState,
                                isOnline = isOnline,
                                isRecognitionAvailable = isRecognitionAvailable,
                                ttsReady = ttsReady,
                                lastError = lastError,
                                isQuotaExceeded = isQuotaExceeded,
                                onDismissError = { viewModel.dismissError() },
                                onCreateTask = { viewModel.createAiTask(it) },
                                onCancelTask = { viewModel.stopActiveAiOperation() },
                                onRetryTask = { viewModel.retryTask(it) },
                                onToggleTaskStep = { viewModel.toggleTaskStep(it) },
                                onDeleteTask = { viewModel.deleteTask(it) },
                                onSaveMemory = { id, cat, title, content -> viewModel.saveMemory(id, cat, title, content) },
                                onToggleMemory = { viewModel.toggleMemoryEnabled(it) },
                                onDeleteMemory = { viewModel.deleteMemory(it) },
                                onRunResearch = { viewModel.runWebResearch(it) },
                                onSaveResearchToProject = { viewModel.saveResearchAsProject() },
                                appCheckDebugToken = appCheckDebugToken,
                                onUpdateAppCheckDebugToken = { viewModel.updateAppCheckDebugToken(it) },
                                updateState = updateState,
                                updateDiagnostics = updateDiagnostics,
                                onCheckForUpdates = { viewModel.checkForAppUpdates(it) },
                                onStartInAppUpdate = { viewModel.startInAppUpdate() },
                                onCancelUpdateDownload = { viewModel.cancelUpdateDownload() },
                                onInstallDownloadedUpdate = { path -> triggerApkInstall(File(path)) },
                                onDeleteDownloadedUpdate = { viewModel.cleanupDownloadedUpdate(showBanner = true) },
                                onToggleAutoCheckUpdates = { viewModel.setAutoCheckUpdates(it) },
                                onSelectModel = { viewModel.setSelectedModel(it) },
                                onCreatePwaCloudflareKit = {
                                    viewModel.createPwaCloudflareKitProject()
                                    openFilesOnProjects = true
                                    currentTab = PrimaryDestination.PROJECTS
                                },
                                onExportBackup = { viewModel.exportWorkspaceBackup() },
                                piperModelState = piperModelState,
                                piperReady = piperReady,
                                piperError = piperError,
                                onDownloadPiperModel = { viewModel.downloadJarvisVoice() },
                                onDeletePiperModel = { viewModel.deleteJarvisVoice() },
                                onTestPiperVoice = { viewModel.testJarvisVoice() },
                                onSelectTtsEngine = { viewModel.setTtsEngine(it) }
                            )
                        }
                    }
                }
            }
        }
    }

    sensitiveWarning?.let { warning ->
        SensitivePromptDialog(
            warning = warning,
            onRedactAndSend = { viewModel.resolveSensitiveWarning(redact = true) },
            onSendAnyway = { viewModel.resolveSensitiveWarning(redact = false) },
            onCancel = { viewModel.dismissSensitiveWarning() }
        )
    }

    previewHtml?.let { (name, html) ->
        SandboxedHtmlPreviewDialog(
            projectName = name,
            htmlContent = html,
            onDismiss = { viewModel.closeHtmlPreview() }
        )
    }

    if (showUpdateDialog) {
        when (val state = updateState) {
            is AppUpdateState.UpdateAvailable -> {
                val release = state.release
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkNavyPanel,
                    title = { Text("Update Available: ${release.tagName}") },
                    text = {
                        Column {
                            Text(
                                text = "Installed: v${state.currentVersion} (#${state.currentBuild}) → New: ${release.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ElectricCyan
                            )
                            val sizeNote = release.apkSizeBytes?.let {
                                "APK size: ${String.format(Locale.US, "%.1f", it / (1024.0 * 1024.0))} MB (temp file cleaned after install)"
                            }
                            if (sizeNote != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = sizeNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (release.releaseNotes.isNotBlank()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = release.releaseNotes.take(400),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (!release.apkDownloadUrl.isNullOrBlank()) {
                                    viewModel.startInAppUpdate()
                                } else if (release.htmlUrl.isNotBlank()) {
                                    viewModel.dismissUpdateDialog()
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.htmlUrl)))
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldOnline,
                                contentColor = DeepSpaceBlack
                            ),
                            modifier = Modifier.testTag("dialog_update_now_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Download & Install")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                            Text("Later")
                        }
                    }
                )
            }

            is AppUpdateState.Downloading -> {
                val downloadedMb = String.format(Locale.US, "%.1f", state.bytesDownloaded / (1024.0 * 1024.0))
                val totalLabel = if (state.totalBytes > 0L) {
                    " / ${String.format(Locale.US, "%.1f", state.totalBytes / (1024.0 * 1024.0))} MB"
                } else {
                    " MB"
                }
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkNavyPanel,
                    title = { Text("Downloading ${state.release.tagName}") },
                    text = {
                        Column {
                            Text(
                                text = "Downloading temporary APK inside app ($downloadedMb$totalLabel)...",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            val progress = state.progress
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                            Text("Background")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            viewModel.cancelUpdateDownload()
                            viewModel.dismissUpdateDialog()
                        }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            is AppUpdateState.ReadyToInstall -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkNavyPanel,
                    title = { Text("Ready to Install ${state.release.tagName}") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Verified APK is ready (${state.diagnostics.downloadedPackageName ?: BuildConfig.APPLICATION_ID} #${state.diagnostics.downloadedVersionCode ?: "?"}). Your projects, memories, and chats remain intact.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (state.diagnostics.validationSummary.isNotBlank()) {
                                Text(
                                    state.diagnostics.validationSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldOnline
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { triggerApkInstall(File(state.apkFilePath)) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldOnline,
                                contentColor = DeepSpaceBlack
                            )
                        ) {
                            Text("Install Now")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            viewModel.cleanupDownloadedUpdate(showBanner = true)
                            viewModel.dismissUpdateDialog()
                        }) {
                            Text("Delete Temp")
                        }
                    }
                )
            }

            is AppUpdateState.Installing -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkNavyPanel,
                    title = { Text("Installing ${state.release.tagName}") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Handing APK to Android PackageInstaller. Confirm the system dialog to complete updating in place.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                            Text("Hide")
                        }
                    }
                )
            }

            is AppUpdateState.Error -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissUpdateDialog() },
                    containerColor = DarkNavyPanel,
                    title = { Text("Update Issue") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(state.message, style = MaterialTheme.typography.bodySmall, color = AmberWorking)
                            state.diagnostics?.remediationHint?.let { hint ->
                                Text(hint, style = MaterialTheme.typography.labelSmall)
                            }
                            state.diagnostics?.installerRawMessage?.let { raw ->
                                Text("OS detail: $raw", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            viewModel.dismissUpdateDialog()
                            navigateModule("system")
                        }) {
                            Text("Open Diagnostics")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                            Text("Close")
                        }
                    }
                )
            }

            else -> Unit
        }
    }
}
