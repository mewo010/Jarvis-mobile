package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ProjectFileEntity
import com.example.data.local.ProjectWithFiles
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
    ) {
        // Top segmented toggle between PROJECTS and FILES
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !showFilesMode,
                    onClick = {
                        showFilesMode = false
                        activeFileId = null
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("tab_projects")
                ) {
                    Text("PROJECTS (${projects.size})")
                }
                SegmentedButton(
                    selected = showFilesMode,
                    onClick = { showFilesMode = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("tab_files")
                ) {
                    Text("FILES (${displayedFiles.size})")
                }
            }
        }

        if (activeFile != null) {
            // File Code Viewer / Editor
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = {
                            activeFileId = null
                            isEditingFile = false
                        }) {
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
                        IconButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText(activeFile.path, activeFile.content))
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy code")
                        }
                        if (isEditingFile) {
                            IconButton(
                                onClick = {
                                    onSaveFileContent(activeFile, editedText)
                                    isEditingFile = false
                                },
                                modifier = Modifier.testTag("save_file_button")
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = "Save file", tint = EmeraldOnline)
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    editedText = activeFile.content
                                    isEditingFile = true
                                },
                                modifier = Modifier.testTag("edit_file_button")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit file", tint = ElectricCyan)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                if (isEditingFile) {
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .testTag("code_editor_textfield")
                    )
                } else {
                    GlassHudCard(modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 12.dp)) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            val lines = activeFile.content.lines()
                            items(lines.indices.toList()) { idx ->
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "${idx + 1}".padStart(3, ' '),
                                        style = TextStyle(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier.width(34.dp)
                                    )
                                    Text(
                                        text = lines[idx],
                                        style = TextStyle(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp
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
            // PROJECTS LIBRARY VIEW
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    HudSectionHeader(
                        title = "PROJECT LIBRARY",
                        subtitle = "Local persistent repository & ZIP archive exporter",
                        icon = Icons.Filled.Folder
                    )
                }

                item {
                    GlassHudCard(borderColor = AmberWorking.copy(alpha = 0.7f)) {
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search projects...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showNewProjectDialog = true },
                            modifier = Modifier
                                .weight(1f)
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
                        GlassHudCard {
                            Text("No saved projects yet.", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Ask JARVIS Developer to build a full Python, HTML, Kotlin, or React project—or tap New Project above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = onNavigateDeveloper) {
                                Text("Open AI Developer")
                            }
                        }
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
                            Spacer(modifier = Modifier.height(8.dp))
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
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        onSelectProject(proj.id)
                                        showFilesMode = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Files")
                                }
                                OutlinedButton(
                                    onClick = { onExportZip(pwf) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("ZIP")
                                }
                                if (hasHtml) {
                                    IconButton(onClick = { onPreviewHtml(pwf) }) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = "Preview HTML", tint = EmeraldOnline)
                                    }
                                }
                                IconButton(onClick = { onDeleteProject(proj.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete project", tint = CrimsonAlert)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // FILES BROWSER VIEW
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedProject?.project?.name ?: "ALL WORKSPACE FILES",
                                style = MaterialTheme.typography.titleLarge,
                                color = ElectricCyan
                            )
                            Text(
                                text = if (selectedProject != null) "Tap any file to inspect or edit" else "Showing files across all projects",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selectedProject != null) {
                            Row {
                                OutlinedButton(onClick = { showAddFileDialog = true }) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("File")
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(onClick = { onSelectProject(null) }) {
                                    Text("All")
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Filter files by path or code...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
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
                            Button(
                                onClick = { onExportZip(selectedProject) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = DeepSpaceBlack
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Project ZIP")
                            }
                            if (hasHtml) {
                                Button(
                                    onClick = { onPreviewHtml(selectedProject) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldOnline,
                                        contentColor = DeepSpaceBlack
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Preview HTML")
                                }
                            }
                        }
                    }
                }

                if (displayedFiles.isEmpty()) {
                    item {
                        GlassHudCard {
                            Text("No files found.", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                } else {
                    items(displayedFiles, key = { it.id }) { file ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ElevatedNavy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeFileId = file.id
                                    isEditingFile = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(
                                        Icons.Filled.Description,
                                        contentDescription = null,
                                        tint = ElectricCyan
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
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
                                IconButton(onClick = { onDeleteFile(file.id) }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Delete file",
                                        tint = CrimsonAlert.copy(alpha = 0.8f)
                                    )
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
            containerColor = ElevatedNavy,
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
            containerColor = ElevatedNavy,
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
