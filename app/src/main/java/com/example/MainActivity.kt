package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import com.example.ai.configureAppCheck
import com.example.export.ZipExporter
import com.example.ui.JarvisViewModel
import com.example.ui.components.SandboxedHtmlPreviewDialog
import com.example.ui.components.SensitivePromptDialog
import com.example.ui.components.StatusPill
import com.example.update.AppUpdateState
import com.example.ui.screens.CoreHubScreen
import com.example.ui.screens.DeveloperScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HubSubTab
import com.example.ui.screens.ProjectsAndFilesScreen
import com.example.ui.screens.VoiceScreen
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.JarvisTheme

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

    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val isRecognitionAvailable by viewModel.isRecognitionAvailable.collectAsStateWithLifecycle()
    val ttsReady by viewModel.ttsReady.collectAsStateWithLifecycle()
    val lastVoiceMetrics by viewModel.lastVoiceMetrics.collectAsStateWithLifecycle()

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
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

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
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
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
                        if (updateState is AppUpdateState.UpdateAvailable) {
                            StatusPill(
                                text = "UPDATE",
                                accentColor = ElectricCyan,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .clickable { viewModel.openUpdateDialog() }
                                    .testTag("topbar_update_pill")
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = DarkNavyPanel,
                        titleContentColor = ElectricCyan
                    )
                )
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
                                    indicatorColor = ElectricCyan.copy(alpha = 0.16f)
                                ),
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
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
                                    indicatorColor = ElectricCyan.copy(alpha = 0.16f)
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentTab) {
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
                            onNavigateModule = ::navigateModule
                        )

                        PrimaryDestination.VOICE -> VoiceScreen(
                            orbState = orbState,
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
                            onSpeechLocaleChange = { viewModel.setSpeechLocaleTag(it) }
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
                            isOnline = viewModel.isNetworkAvailable(),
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
                            onCheckForUpdates = { viewModel.checkForAppUpdates(it) },
                            onToggleAutoCheckUpdates = { viewModel.setAutoCheckUpdates(it) },
                            onSelectModel = { viewModel.setSelectedModel(it) },
                            onCreatePwaCloudflareKit = {
                                viewModel.createPwaCloudflareKitProject()
                                openFilesOnProjects = true
                                currentTab = PrimaryDestination.PROJECTS
                            },
                            onExportBackup = { viewModel.exportWorkspaceBackup() }
                        )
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

    val availableUpdate = updateState as? AppUpdateState.UpdateAvailable
    if (showUpdateDialog && availableUpdate != null) {
        val release = availableUpdate.release
        val targetUrl = release.apkDownloadUrl ?: release.htmlUrl
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            title = { Text("Update Available: ${release.tagName}") },
            text = {
                Column {
                    Text(
                        text = "Installed: v${availableUpdate.currentVersion} (#${availableUpdate.currentBuild}) → New: ${release.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = ElectricCyan
                    )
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
                        viewModel.dismissUpdateDialog()
                        if (targetUrl.isNotBlank()) {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Unable to open browser.", Toast.LENGTH_SHORT).show()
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
                    Text("Update Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissUpdateDialog() }) {
                    Text("Later")
                }
            }
        )
    }
}
