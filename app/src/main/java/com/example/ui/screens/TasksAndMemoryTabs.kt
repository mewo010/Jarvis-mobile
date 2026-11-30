package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskStepEntity
import com.example.data.local.TaskWithSteps
import com.example.ui.components.EmptyStateHudCard
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HolographicLoader
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.GlassBorderCyan

@Composable
internal fun TasksTab(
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
                title = "TASK PLANNER",
                subtitle = "Break big goals into actionable checklists stored locally on your device",
                icon = Icons.Filled.TaskAlt
            )
        }

        item {
            GlassHudCard {
                OutlinedTextField(
                    value = goalInput,
                    onValueChange = { goalInput = it },
                    label = { Text("Goal or task to break down") },
                    placeholder = { Text("e.g. Plan a 7-day Kotlin learning roadmap on my phone") },
                    minLines = 2,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = GlassBorderCyan,
                        focusedContainerColor = ElevatedNavy,
                        unfocusedContainerColor = ElevatedNavy
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_goal_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tasks run while the app is open and persist locally in Room SQLite.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (isThinking) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HolographicLoader(label = "Generating structured steps...")
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        OutlinedButton(
                            onClick = onCancelTask,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = DeepSpaceBlack
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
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
                EmptyStateHudCard(
                    icon = Icons.Filled.TaskAlt,
                    title = "No Tracked Tasks Yet",
                    description = "Enter a goal above and JARVIS will organize it into clear checkable steps."
                )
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
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill(
                            text = "${task.status} · $done/$total",
                            accentColor = accent,
                            showPulseDot = task.status == "RUNNING"
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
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
                        IconButton(
                            onClick = { onDeleteTask(task.id) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = "Delete task", tint = CrimsonAlert)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemoryTab(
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
                subtitle = "Save preferences, stack rules, and instructions so JARVIS remembers them automatically",
                icon = Icons.Filled.Memory
            )
        }

        item {
            Button(
                onClick = { showCreateDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = DeepSpaceBlack
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("add_memory_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Local Memory")
            }
        }

        if (memories.isEmpty()) {
            item {
                EmptyStateHudCard(
                    icon = Icons.Filled.Memory,
                    title = "Memory Bank Empty",
                    description = "Store preferred programming languages, formatting rules, or project notes so every answer stays personalized."
                )
            }
        } else {
            items(memories, key = { it.id }) { mem ->
                GlassHudCard(
                    borderColor = if (mem.isEnabled) GlassBorderCyan else GlassBorderCyan.copy(alpha = 0.35f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = mem.category,
                            accentColor = if (mem.isEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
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
                        IconButton(
                            onClick = { editingMemory = mem },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit memory", tint = ElectricCyan)
                        }
                        IconButton(
                            onClick = { onDeleteMemory(mem.id) },
                            modifier = Modifier.size(48.dp)
                        ) {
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
            containerColor = DarkNavyPanel,
            title = { Text(if (target == null) "New Memory" else "Edit Memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        categories.forEach { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.replace("_", " "), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Title") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Details to remember") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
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
