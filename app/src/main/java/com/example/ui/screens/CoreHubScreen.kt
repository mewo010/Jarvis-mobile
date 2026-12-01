package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.FirebaseInitState
import com.example.data.local.JarvisPreferences
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskStepEntity
import com.example.data.local.TaskWithSteps
import com.example.research.ResearchSource
import com.example.ui.StorageStats
import com.example.ui.components.HudAmbientBackdrop
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.CyanHairline
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.update.ApkDiagnosticReport
import com.example.update.AppUpdateState
import com.example.voice.PiperModelState

enum class HubSubTab(val label: String) {
    TASKS("TASKS"),
    MEMORY("MEMORY"),
    RESEARCH("RESEARCH"),
    SYSTEM("SYSTEM")
}

@Composable
fun CoreHubScreen(
    activeSubTab: HubSubTab,
    onSelectSubTab: (HubSubTab) -> Unit,
    tasks: List<TaskWithSteps>,
    memories: List<MemoryEntity>,
    isThinking: Boolean,
    isResearching: Boolean,
    researchSources: List<ResearchSource>,
    researchReport: String,
    researchWarnings: List<String>,
    preferences: JarvisPreferences,
    storageStats: StorageStats,
    firebaseInitState: FirebaseInitState,
    isOnline: Boolean,
    isRecognitionAvailable: Boolean,
    ttsReady: Boolean,
    lastError: String?,
    isQuotaExceeded: Boolean,
    onDismissError: () -> Unit,
    // Task actions
    onCreateTask: (String) -> Unit,
    onCancelTask: () -> Unit,
    onRetryTask: (TaskWithSteps) -> Unit,
    onToggleTaskStep: (TaskStepEntity) -> Unit,
    onDeleteTask: (Long) -> Unit,
    // Memory actions
    onSaveMemory: (id: Long, category: String, title: String, content: String) -> Unit,
    onToggleMemory: (MemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    // Research actions
    onRunResearch: (String) -> Unit,
    onSaveResearchToProject: () -> Unit,
    // System actions
    appCheckDebugToken: String? = null,
    onUpdateAppCheckDebugToken: (String) -> Unit = {},
    updateState: AppUpdateState = AppUpdateState.Idle,
    updateDiagnostics: ApkDiagnosticReport? = null,
    onCheckForUpdates: (String?) -> Unit = {},
    onStartInAppUpdate: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallDownloadedUpdate: (String) -> Unit = {},
    onDeleteDownloadedUpdate: () -> Unit = {},
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    onSelectModel: (String) -> Unit,
    onCreatePwaCloudflareKit: () -> Unit,
    onExportBackup: () -> Unit,
    piperModelState: PiperModelState = PiperModelState.NotDownloaded,
    piperReady: Boolean = false,
    piperError: String? = null,
    onDownloadPiperModel: () -> Unit = {},
    onDeletePiperModel: () -> Unit = {},
    onTestPiperVoice: () -> Unit = {},
    onSelectTtsEngine: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
            .imePadding()
    ) {
        HudAmbientBackdrop(reducedMotion = reducedMotion)

        Column(modifier = Modifier.fillMaxSize()) {
            ScrollableTabRow(
                selectedTabIndex = activeSubTab.ordinal,
                containerColor = DarkNavyPanel,
                contentColor = ElectricCyan,
                edgePadding = 12.dp,
                divider = { HorizontalDivider(color = CyanHairline) },
                indicator = { tabPositions ->
                    if (activeSubTab.ordinal < tabPositions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[activeSubTab.ordinal]),
                            color = ElectricCyan
                        )
                    }
                }
            ) {
                HubSubTab.entries.forEach { tab ->
                    Tab(
                        selected = activeSubTab == tab,
                        onClick = { onSelectSubTab(tab) },
                        selectedContentColor = ElectricCyan,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                        modifier = Modifier.testTag("hub_tab_${tab.name.lowercase()}")
                    )
                }
            }

            AnimatedContent(
                targetState = activeSubTab,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(initialAlpha = 1f) togetherWith fadeOut(targetAlpha = 1f)
                    } else {
                        fadeIn() togetherWith fadeOut()
                    }
                },
                label = "hub_subtab_transition",
                modifier = Modifier.weight(1f)
            ) { tab ->
                when (tab) {
                    HubSubTab.TASKS -> TasksTab(
                        tasks = tasks,
                        isThinking = isThinking,
                        lastError = lastError,
                        isQuotaExceeded = isQuotaExceeded,
                        onDismissError = onDismissError,
                        onCreateTask = onCreateTask,
                        onCancelTask = onCancelTask,
                        onRetryTask = onRetryTask,
                        onToggleStep = onToggleTaskStep,
                        onDeleteTask = onDeleteTask
                    )

                    HubSubTab.MEMORY -> MemoryTab(
                        memories = memories,
                        onSaveMemory = onSaveMemory,
                        onToggleMemory = onToggleMemory,
                        onDeleteMemory = onDeleteMemory
                    )

                    HubSubTab.RESEARCH -> ResearchTab(
                        isResearching = isResearching,
                        sources = researchSources,
                        report = researchReport,
                        warnings = researchWarnings,
                        lastError = lastError,
                        isQuotaExceeded = isQuotaExceeded,
                        onDismissError = onDismissError,
                        onRunResearch = onRunResearch,
                        onSaveToProject = onSaveResearchToProject
                    )

                    HubSubTab.SYSTEM -> SystemDashboardTab(
                        preferences = preferences,
                        storageStats = storageStats,
                        firebaseInitState = firebaseInitState,
                        appCheckDebugToken = appCheckDebugToken,
                        updateState = updateState,
                        updateDiagnostics = updateDiagnostics,
                        isOnline = isOnline,
                        isRecognitionAvailable = isRecognitionAvailable,
                        ttsReady = ttsReady,
                        onUpdateAppCheckDebugToken = onUpdateAppCheckDebugToken,
                        onCheckForUpdates = onCheckForUpdates,
                        onStartInAppUpdate = onStartInAppUpdate,
                        onCancelUpdateDownload = onCancelUpdateDownload,
                        onInstallDownloadedUpdate = onInstallDownloadedUpdate,
                        onDeleteDownloadedUpdate = onDeleteDownloadedUpdate,
                        onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
                        onSelectModel = onSelectModel,
                        onCreatePwaCloudflareKit = onCreatePwaCloudflareKit,
                        onExportBackup = onExportBackup,
                        piperModelState = piperModelState,
                        piperReady = piperReady,
                        piperError = piperError,
                        onDownloadPiperModel = onDownloadPiperModel,
                        onDeletePiperModel = onDeletePiperModel,
                        onTestPiperVoice = onTestPiperVoice,
                        onSelectTtsEngine = onSelectTtsEngine
                    )
                }
            }
        }
    }
}
