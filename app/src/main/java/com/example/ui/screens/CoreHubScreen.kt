package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.data.local.JarvisPreferences
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskStepEntity
import com.example.data.local.TaskWithSteps
import com.example.research.ResearchSource
import com.example.ui.StorageStats
import com.example.update.AppUpdateState
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline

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
    firebaseInitState: com.example.ai.FirebaseInitState,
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
    onCheckForUpdates: (String?) -> Unit = {},
    onStartInAppUpdate: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallDownloadedUpdate: (String) -> Unit = {},
    onDeleteDownloadedUpdate: () -> Unit = {},
    onToggleAutoCheckUpdates: (Boolean) -> Unit = {},
    onSelectModel: (String) -> Unit,
    onCreatePwaCloudflareKit: () -> Unit,
    onExportBackup: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
    ) {
        ScrollableTabRow(
            selectedTabIndex = activeSubTab.ordinal,
            containerColor = ElevatedNavy,
            contentColor = ElectricCyan,
            edgePadding = 12.dp
        ) {
            HubSubTab.entries.forEach { tab ->
                Tab(
                    selected = activeSubTab == tab,
                    onClick = { onSelectSubTab(tab) },
                    text = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                    modifier = Modifier.testTag("hub_tab_${tab.name.lowercase()}")
                )
            }
        }

        when (activeSubTab) {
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
                onExportBackup = onExportBackup
            )
        }
    }
}

@Composable
private fun TasksTab(
    tasks: List<TaskWithSteps>,
    isThinking: Boolean,
    lastError: String?,
    isQuotaExceeded: Boolean,
    onDismissError: () -> Unit,
    onCreateTask: (String) -> Unit,
    onCancelTask: () -> Unit,
    onRetryTask: (TaskWithSteps) -> Unit,
    onToggleStep: (TaskStepEntity) -> Unit,
    onDeleteTask: (Long) -> Unit
) {
    var goalInput by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HudSectionHeader(
                title = "TASK MANAGER",
                subtitle = "Step-by-step AI planning, local state & foreground execution",
                icon = Icons.Filled.TaskAlt
            )
        }

        item {
            GlassHudCard {
                OutlinedTextField(
                    value = goalInput,
                    onValueChange = { goalInput = it },
                    label = { Text("Task or goal for JARVIS to break down") },
                    placeholder = { Text("e.g. Plan a 7-day Kotlin learning roadmap on my phone") },
                    minLines = 2,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_goal_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "AI-dependent steps run while the app is open and persist locally in Room SQLite.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (isThinking) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                        OutlinedButton(onClick = onCancelTask) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Cancel")
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            if (goalInput.isNotBlank()) {
                                val g = goalInput
                                goalInput = ""
                                onCreateTask(g)
                            }
                        },
                        enabled = goalInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_task_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Break Down & Track Task")
                    }
                }
            }
        }

        if (lastError != null) {
            item {
                ErrorRetryBanner(
                    message = lastError,
                    isQuotaExceeded = isQuotaExceeded,
                    onDismiss = onDismissError
                )
            }
        }

        if (tasks.isEmpty()) {
            item {
                GlassHudCard {
                    Text(
                        "No tracked tasks yet. Create a goal above or generate a project in Developer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(tasks, key = { it.task.id }) { tws ->
                val task = tws.task
                val total = tws.steps.size.coerceAtLeast(1)
                val done = tws.steps.count { it.isCompleted }
                val accent = when (task.status) {
                    "COMPLETED" -> EmeraldOnline
                    "RUNNING" -> AmberWorking
                    "FAILED" -> CrimsonAlert
                    else -> ElectricCyan
                }

                GlassHudCard(borderColor = accent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(text = task.status, accentColor = accent)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { done.toFloat() / total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        color = accent
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    tws.steps.sortedBy { it.stepOrder }.forEach { step ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleStep(step) }
                                .padding(vertical = 2.dp)
                        ) {
                            Checkbox(
                                checked = step.isCompleted,
                                onCheckedChange = { onToggleStep(step) }
                            )
                            Text(
                                text = "${step.stepOrder}. ${step.description}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (task.resultSummary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = task.resultSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = EmeraldOnline
                        )
                    }
                    if (task.errorMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = task.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = CrimsonAlert
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (task.status == "FAILED" || task.status == "CANCELLED") {
                            TextButton(onClick = { onRetryTask(tws) }) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                        IconButton(onClick = { onDeleteTask(task.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete task", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoryTab(
    memories: List<MemoryEntity>,
    onSaveMemory: (id: Long, category: String, title: String, content: String) -> Unit,
    onToggleMemory: (MemoryEntity) -> Unit,
    onDeleteMemory: (Long) -> Unit
) {
    var editingMemory by remember { mutableStateOf<MemoryEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HudSectionHeader(
                title = "PERSISTENT MEMORY",
                subtitle = "On-device preferences, stack decisions & instructions",
                icon = Icons.Filled.Memory
            )
        }

        item {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_memory_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Local Memory")
            }
        }

        if (memories.isEmpty()) {
            item {
                GlassHudCard {
                    Text(
                        "No memories stored yet. Add your preferred languages, coding conventions, or project details so JARVIS tailors every response.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(memories, key = { it.id }) { mem ->
                GlassHudCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(text = mem.category)
                        Switch(
                            checked = mem.isEnabled,
                            onCheckedChange = { onToggleMemory(mem) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = mem.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = mem.content,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = { editingMemory = mem }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit memory", tint = ElectricCyan)
                        }
                        IconButton(onClick = { onDeleteMemory(mem.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete memory", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingMemory != null) {
        val target = editingMemory
        var category by remember(target) { mutableStateOf(target?.category ?: "PREFERENCE") }
        var title by remember(target) { mutableStateOf(target?.title ?: "") }
        var content by remember(target) { mutableStateOf(target?.content ?: "") }
        val categories = listOf("PREFERENCE", "LANGUAGE", "PROJECT_DETAIL", "DECISION", "INSTRUCTION")

        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
                editingMemory = null
            },
            containerColor = ElevatedNavy,
            title = { Text(if (target == null) "New Memory" else "Edit Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        categories.take(3).forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.take(6), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        categories.drop(3).forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.take(8), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") }
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Details to remember") },
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveMemory(target?.id ?: 0L, category, title, content)
                        showCreateDialog = false
                        editingMemory = null
                    },
                    enabled = title.isNotBlank() && content.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    editingMemory = null
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ResearchTab(
    isResearching: Boolean,
    sources: List<ResearchSource>,
    report: String,
    warnings: List<String>,
    lastError: String?,
    isQuotaExceeded: Boolean,
    onDismissError: () -> Unit,
    onRunResearch: (String) -> Unit,
    onSaveToProject: () -> Unit
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HudSectionHeader(
                title = "WEB RESEARCH",
                subtitle = "Real $0 public lookups (Wikipedia, Hacker News, GitHub) + grounded synthesis",
                icon = Icons.Filled.Public
            )
        }

        item {
            GlassHudCard {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Research topic or comparison") },
                    placeholder = { Text("e.g. Cloudflare Workers vs Netlify Edge free tier") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("research_query_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { onRunResearch(query) },
                    enabled = query.isNotBlank() && !isResearching,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_research_button")
                ) {
                    Text(if (isResearching) "Searching Free Sources..." else "Fetch Sources & Synthesize Report")
                }
                if (isResearching) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (warnings.isNotEmpty()) {
            item {
                GlassHudCard(borderColor = AmberWorking) {
                    Text(
                        text = warnings.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWorking
                    )
                }
            }
        }

        if (lastError != null) {
            item {
                ErrorRetryBanner(
                    message = lastError,
                    isQuotaExceeded = isQuotaExceeded,
                    onDismiss = onDismissError
                )
            }
        }

        if (report.isNotBlank()) {
            item {
                GlassHudCard(borderColor = EmeraldOnline) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SYNTHESIZED REPORT",
                            style = MaterialTheme.typography.titleMedium,
                            color = EmeraldOnline
                        )
                        OutlinedButton(onClick = onSaveToProject) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Save Doc")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = report, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (sources.isNotEmpty()) {
            item {
                Text(
                    text = "VERIFIED SOURCES (${sources.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan
                )
            }
            items(sources) { src ->
                GlassHudCard(
                    modifier = Modifier.clickable {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                        } catch (_: Exception) {
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(text = src.provider)
                        if (src.metadata.isNotBlank()) {
                            Text(
                                text = src.metadata,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = src.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open source URL",
                            tint = ElectricCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = src.snippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SystemDashboardTab(
    preferences: JarvisPreferences,
    storageStats: StorageStats,
    firebaseInitState: com.example.ai.FirebaseInitState,
    appCheckDebugToken: String?,
    updateState: AppUpdateState,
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
    onExportBackup: () -> Unit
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
                title = "COST & SECURITY DASHBOARD",
                subtitle = "$0.00 strict free-tier telemetry, model selection & mobile deployment kit",
                icon = Icons.Filled.Security
            )
        }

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
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text("GitHub Repository (owner/repo)") },
                    placeholder = { Text("username/jarvis-mobile") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("update_repo_input")
                )
                Spacer(modifier = Modifier.height(6.dp))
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
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = { onCheckForUpdates(repoInput) },
                    enabled = updateState !is AppUpdateState.Checking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = DeepSpaceBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("check_updates_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (updateState is AppUpdateState.Checking) "Checking GitHub Releases..." else "Check for Updates")
                }

                when (updateState) {
                    is AppUpdateState.Checking -> {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    is AppUpdateState.UpToDate -> {
                        Spacer(modifier = Modifier.height(8.dp))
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
                                    accentColor = EmeraldOnline
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = release.title,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                val metaParts = listOfNotNull(
                                    release.apkFileName,
                                    release.apkSizeBytes?.let { "${String.format(java.util.Locale.US, "%.1f", it / (1024.0 * 1024.0))} MB" },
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
                                            modifier = Modifier.weight(1f)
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
                        val downloadedMb = String.format(java.util.Locale.US, "%.1f", updateState.bytesDownloaded / (1024.0 * 1024.0))
                        val totalLabel = if (updateState.totalBytes > 0L) {
                            " / ${String.format(java.util.Locale.US, "%.1f", updateState.totalBytes / (1024.0 * 1024.0))} MB"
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
                            modifier = Modifier.fillMaxWidth()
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
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Install Now")
                                    }
                                    OutlinedButton(
                                        onClick = onDeleteDownloadedUpdate,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Delete Temp")
                                    }
                                }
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
                        if (!updateState.fallbackReleasesUrl.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(updateState.fallbackReleasesUrl)))
                                    } catch (_: Exception) {
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open GitHub Releases in Browser")
                            }
                        }
                    }

                    AppUpdateState.Idle -> Unit
                }
            }
        }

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
                    "Paid Gemini models (e.g. Gemini 4 Argon / Blaze image generation), paid databases, and paid cloud servers are strictly disabled. No client-side API keys are stored in APK code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            GlassHudCard {
                Text("FREE-TIER GEMINI MODEL", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(modifier = Modifier.height(6.dp))
                FREE_GEMINI_MODELS.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectModel(option.id) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = preferences.selectedModelId == option.id,
                            onClick = { onSelectModel(option.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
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

        if (firebaseInitState is com.example.ai.FirebaseInitState.ConfigurationError) {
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

        if (BuildConfig.DEBUG && firebaseInitState is com.example.ai.FirebaseInitState.Ready) {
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
                                    modifier = Modifier.weight(1f)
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
                            .testTag("apply_appcheck_token_button")
                    ) {
                        Text("Apply Debug Token")
                    }
                }
            }
        }

        item {
            GlassHudCard {
                Text("CONNECTED SERVICES & LIMITATIONS", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Spacer(modifier = Modifier.height(8.dp))
                val fbReady = firebaseInitState is com.example.ai.FirebaseInitState.Ready
                ServiceStatusRow(
                    name = "Gemini Free Tier (Firebase AI Logic + App Check)",
                    status = when {
                        !fbReady -> "Configuration Missing (Check google-services.json)"
                        isOnline -> "Online · Ready (${(firebaseInitState as com.example.ai.FirebaseInitState.Ready).projectId})"
                        else -> "Offline (Requires Internet)"
                    },
                    ok = fbReady && isOnline
                )
                ServiceStatusRow(
                    name = "Android SpeechRecognizer (Voice Input)",
                    status = if (isRecognitionAvailable) "Available (Requires Internet/OS)" else "Unavailable (Use Keyboard Mic)",
                    ok = isRecognitionAvailable
                )
                ServiceStatusRow(
                    name = "Android TextToSpeech (British Preferred)",
                    status = if (ttsReady) "Ready (On-Device Free)" else "Initializing",
                    ok = ttsReady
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
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Export Full Workspace Backup (.json)")
                }
            }
        }

        item {
            GlassHudCard(borderColor = ElectricCyan) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.RocketLaunch, contentDescription = null, tint = ElectricCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("PHONE-ONLY PWA + CLOUDFLARE KIT", style = MaterialTheme.typography.titleMedium, color = ElectricCyan)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Want a companion web PWA deployed on Cloudflare Pages + Workers ($0 free plan) using only your Android phone and GitHub? Generate the full starter repo in Projects and export its ZIP.",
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
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.CloudOff,
                contentDescription = null,
                tint = if (ok) EmeraldOnline else AmberWorking,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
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
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(14.dp)
        )
    }
}
