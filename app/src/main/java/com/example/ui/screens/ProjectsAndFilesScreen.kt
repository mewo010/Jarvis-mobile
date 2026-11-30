package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ProjectFileEntity
import com.example.data.local.ProjectWithFiles
import com.example.ui.components.EmptyStateHudCard
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HudAmbientBackdrop
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanHairline
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ProjectsAndFilesScreen(
    projects: List<ProjectWithFiles>,
    allFiles: List<ProjectFileEntity>,
    selectedProjectId: Long?,
    initialShowFilesTab: Boolean,
    onSelectProject: (Long?) -> Unit,
    onCreateProject: (name: String, language: String) -> Unit,
    onDeleteProject: (Long) -> Unit,
    onSaveFileContent: (ProjectFileEntity, String) -> Unit,
    onAddFile: (projectId: Long, path: String, content: String) -> Unit,
    onDeleteFile: (Long) -> Unit,
    onExportZip: (ProjectWithFiles) -> Unit,
    onExportBackup: () -> Unit,
    onPreviewHtml: (ProjectWithFiles) -> Unit,
    onNavigateDeveloper: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var showFilesMode by rememberSaveable(initialShowFilesTab, selectedProjectId) {
        mutableStateOf(initialShowFilesTab || selectedProjectId != null)
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFileId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isEditingFile by rememberSaveable { mutableStateOf(false) }
    var editedText by rememberSaveable { mutableStateOf("") }

    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showAddFileDialog by remember { mutableStateOf(false) }

    val selectedProject = projects.firstOrNull { it.project.id == selectedProjectId }
    val displayedFiles = remember(selectedProject, allFiles, searchQuery) {
        val base = selectedProject?.files ?: allFiles
        if (searchQuery.isBlank()) base
        else base.filter {
            it.path.contains(searchQuery, ignoreCase = true) ||
                it.content.contains(searchQuery, ignoreCase = true)
        }
    }
    val activeFile = displayedFiles.firstOrNull { it.id == activeFileId }
        ?: allFiles.firstOrNull { it.id == activeFileId }

    if (activeFile != null) {
        BackHandler {
            activeFileId = null
            isEditingFile = false
        }
    } else if (showFilesMode && selectedProjectId != null) {
        BackHandler {
            onSelectProject(null)
            showFilesMode = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
            .imePadding()
    ) {
        HudAmbientBackdrop(reducedMotion = reducedMotion)

        Column(modifier = Modifier.fillMaxSize()) {
            // Segmented HUD Mode Switcher
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !showFilesMode,
                        onClick = {
                            showFilesMode = false
                            activeFileId = null
                        },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = ElectricCyan.copy(alpha = 0.2f),
                            activeContentColor = ElectricCyan,
                            inactiveContainerColor = DarkNavyPanel,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("tab_projects")
                    ) {
                        Text("PROJECTS (${projects.size})")
                    }
                    SegmentedButton(
                        selected = showFilesMode,
                        onClick = { showFilesMode = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        colors = SegmentedButtonDefaults.colors(
                            activeContainerColor = ElectricCyan.copy(alpha = 0.2f),
                            activeContentColor = ElectricCyan,
                            inactiveContainerColor = DarkNavyPanel,
                            inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("tab_files")
                    ) {
                        Text("FILES (${displayedFiles.size})")
                    }
                }
            }

            if (activeFile != null) {
                // Code Viewer & Editor
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    GlassHudCard(showCornerTicks = false) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                IconButton(
                                    onClick = {
                                        activeFileId = null
                                        isEditingFile = false
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to file list")
                                }
                                Column {
                                    Text(
                                        text = activeFile.path,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = ElectricCyan
                                    )
                                    if (activeFile.description.isNotBlank()) {
                                        Text(
                                            text = activeFile.description,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText(activeFile.path, activeFile.content))
                                        Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy code")
                                }
                                if (isEditingFile) {
                                    IconButton(
                                        onClick = {
                                            onSaveFileContent(activeFile, editedText)
                                            isEditingFile = false
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("save_file_button")
                                    ) {
                                        Icon(Icons.Filled.Save, contentDescription = "Save file", tint = EmeraldOnline)
                                    }
                                } else {
                                    IconButton(
                                        onClick = {
                                            editedText = activeFile.content
                                            isEditingFile = true
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("edit_file_button")
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit file", tint = ElectricCyan)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    if (isEditingFile) {
                        OutlinedTextField(
                            value = editedText,
                            onValueChange = { editedText = it },
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 13.sp,
                                lineHeight = 19.sp
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = GlassBorderCyan,
                                focusedContainerColor = ElevatedNavy,
                                unfocusedContainerColor = ElevatedNavy
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .testTag("code_editor_textfield")
                        )
                    } else {
                        GlassHudCard(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 12.dp),
                            showCornerTicks = false
                        ) {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                val lines = activeFile.content.lines()
                                items(lines.indices.toList()) { idx ->
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "${idx + 1}".padStart(3, ' '),
                                            style = TextStyle(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 11.5.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.width(36.dp)
                                        )
                                        Text(
                                            text = lines[idx],
                                            style = TextStyle(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (!showFilesMode) {
                // Projects Library
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        HudSectionHeader(
                            title = "PROJECT LIBRARY",
                            subtitle = "Manage locally saved codebases, preview HTML builds, or export ZIP archives",
                            icon = Icons.Filled.Folder
                        )
                    }

                    item {
                        GlassHudCard(borderColor = AmberWorking.copy(alpha = 0.65f)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(
                                    Icons.Filled.Info,
                                    contentDescription = null,
                                    tint = AmberWorking,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.local_storage_warning),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWorking
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search projects by name or stack...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = GlassBorderCyan,
                                focusedContainerColor = ElevatedNavy,
                                unfocusedContainerColor = ElevatedNavy
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showNewProjectDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = DeepSpaceBlack
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("new_project_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("New Project")
                            }
                            OutlinedButton(
                                onClick = onExportBackup,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("export_backup_button")
                            ) {
                                Icon(Icons.Filled.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Backup JSON")
                            }
                        }
                    }

                    val filteredProjects = projects.filter {
                        searchQuery.isBlank() ||
                            it.project.name.contains(searchQuery, ignoreCase = true) ||
                            it.project.language.contains(searchQuery, ignoreCase = true)
                    }

                    if (filteredProjects.isEmpty()) {
                        item {
                            EmptyStateHudCard(
                                icon = Icons.Filled.Folder,
                                title = if (projects.isEmpty()) "No Saved Projects Yet" else "No Matching Projects",
                                description = if (projects.isEmpty()) {
                                    "Ask JARVIS Developer to build a Python, HTML, Kotlin, or React project—or tap New Project above."
                                } else {
                                    "Try clearing your search filter to view all saved projects."
                                },
                                actionLabel = if (projects.isEmpty()) "Open Developer Workspace" else null,
                                onAction = if (projects.isEmpty()) onNavigateDeveloper else null
                            )
                        }
                    } else {
                        items(filteredProjects, key = { it.project.id }) { pwf ->
                            val proj = pwf.project
                            val hasHtml = pwf.files.any { it.path.endsWith(".html", ignoreCase = true) }
                            GlassHudCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = proj.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ElectricCyan,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(text = proj.language)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = proj.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = "${pwf.files.size} files",
                                        accentColor = EmeraldOnline
                                    )
                                    if (proj.requiresDesktopToRun) {
                                        StatusPill(
                                            text = "External Runtime",
                                            accentColor = AmberWorking
                                        )
                                    } else if (hasHtml) {
                                        StatusPill(
                                            text = "WebView Ready",
                                            accentColor = EmeraldOnline
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = {
                                            onSelectProject(proj.id)
                                            showFilesMode = true
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Text("Files")
                                    }
                                    OutlinedButton(
                                        onClick = { onExportZip(pwf) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("ZIP")
                                    }
                                    if (hasHtml) {
                                        IconButton(
                                            onClick = { onPreviewHtml(pwf) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = "Preview HTML", tint = EmeraldOnline)
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteProject(proj.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete project", tint = CrimsonAlert)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // File Explorer
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        HudSectionHeader(
                            title = selectedProject?.project?.name ?: "WORKSPACE FILE EXPLORER",
                            subtitle = if (selectedProject != null) "Tap any file below to read or edit its source code" else "Viewing files across all saved projects",
                            icon = Icons.Filled.Terminal,
                            trailingBadge = if (selectedProject != null) {
                                {
                                    TextButton(onClick = { onSelectProject(null) }) {
                                        Text("All")
                                    }
                                }
                            } else null
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Filter files by path or code...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = GlassBorderCyan,
                                focusedContainerColor = ElevatedNavy,
                                unfocusedContainerColor = ElevatedNavy
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (selectedProject != null) {
                        val hasHtml = selectedProject.files.any { it.path.endsWith(".html", ignoreCase = true) }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showAddFileDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add File")
                                }
                                Button(
                                    onClick = { onExportZip(selectedProject) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = DeepSpaceBlack
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Export ZIP")
                                }
                            }
                            if (hasHtml) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = { onPreviewHtml(selectedProject) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldOnline,
                                        contentColor = DeepSpaceBlack
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Preview HTML")
                                }
                            }
                        }
                    }

                    if (displayedFiles.isEmpty()) {
                        item {
                            EmptyStateHudCard(
                                icon = Icons.Filled.Description,
                                title = "No Files Found",
                                description = "Create a project in Developer Workspace or add a new file to start editing code."
                            )
                        }
                    } else {
                        items(displayedFiles, key = { it.id }) { file ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ElevatedNavy.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, CyanHairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        activeFileId = file.id
                                        isEditingFile = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Icon(
                                            Icons.Filled.Description,
                                            contentDescription = null,
                                            tint = ElectricCyan
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = file.path,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${file.content.lines().size} lines · ${file.content.length} chars",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteFile(file.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "Delete file",
                                            tint = CrimsonAlert.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewProjectDialog) {
        var name by remember { mutableStateOf("") }
        var lang by remember { mutableStateOf("Python") }
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            containerColor = DarkNavyPanel,
            title = { Text("Create Empty Project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Project Name") }
                    )
                    OutlinedTextField(
                        value = lang,
                        onValueChange = { lang = it },
                        label = { Text("Language") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateProject(name, lang)
                        showNewProjectDialog = false
                    },
                    enabled = name.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewProjectDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddFileDialog && selectedProject != null) {
        var path by remember { mutableStateOf("src/main.py") }
        var content by remember { mutableStateOf("# New file\n") }
        AlertDialog(
            onDismissRequest = { showAddFileDialog = false },
            containerColor = DarkNavyPanel,
            title = { Text("Add File to ${selectedProject.project.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it },
                        label = { Text("Relative Path (e.g. src/app.js)") }
                    )
                    OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        label = { Text("Initial Content") },
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddFile(selectedProject.project.id, path, content)
                        showAddFileDialog = false
                    },
                    enabled = path.isNotBlank()
                ) {
                    Text("Add File")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddFileDialog = false }) { Text("Cancel") }
            }
        )
    }
}
