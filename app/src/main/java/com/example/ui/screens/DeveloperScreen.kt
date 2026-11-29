package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ProjectWithFiles
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline

private val SUPPORTED_LANGUAGES = listOf(
    "Python", "HTML", "JavaScript", "TypeScript", "React", "CSS", "Kotlin", "Java"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperScreen(
    isWorking: Boolean,
    stageLabel: String,
    latestProject: ProjectWithFiles?,
    lastError: String?,
    isQuotaExceeded: Boolean,
    onGenerateProject: (prompt: String, language: String) -> Unit,
    onCancelBuild: () -> Unit,
    onDismissError: () -> Unit,
    onOpenProjectFiles: (Long) -> Unit,
    onExportZip: (ProjectWithFiles) -> Unit,
    onPreviewHtml: (ProjectWithFiles) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedLanguage by rememberSaveable { mutableStateOf("Python") }
    var promptText by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            HudSectionHeader(
                title = "AI SOFTWARE DEVELOPER",
                subtitle = "Plan, architect, code, document, and package ZIP archives on mobile",
                icon = Icons.Filled.Code
            )
        }

        item {
            GlassHudCard {
                Text(
                    text = "TARGET LANGUAGE / STACK",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SUPPORTED_LANGUAGES.forEach { lang ->
                        FilterChip(
                            selected = selectedLanguage == lang,
                            onClick = { selectedLanguage = lang },
                            label = { Text(lang) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.2f),
                                selectedLabelColor = ElectricCyan
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    label = { Text("Describe what JARVIS should build") },
                    placeholder = { Text("e.g. Create a complete Python game with an AI opponent") },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("developer_prompt_input")
                )
                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "QUICK BLUEPRINTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                val blueprints = listOf(
                    "Python" to "Create a complete Python strategy game with an AI opponent, difficulty levels, and README",
                    "HTML" to "Build an interactive neon cyberpunk Space Dodger game in HTML5 Canvas with score tracking",
                    "Kotlin" to "Create a clean Kotlin expense ledger CLI package with unit-testable domain models",
                    "React" to "Create a responsive React + TypeScript Pomodoro focus timer app"
                )
                blueprints.forEach { (lang, bp) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ElevatedNavy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clickable {
                                selectedLanguage = lang
                                promptText = bp
                            }
                    ) {
                        Text(
                            text = "[$lang] $bp",
                            style = MaterialTheme.typography.bodySmall,
                            color = ElectricCyan,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (isWorking) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = AmberWorking
                        )
                        Text(
                            text = stageLabel.ifBlank { "Generating project architecture & source files..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = AmberWorking
                        )
                        OutlinedButton(
                            onClick = onCancelBuild,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cancel Generation")
                        }
                    }
                } else {
                    Button(
                        onClick = { onGenerateProject(promptText, selectedLanguage) },
                        enabled = promptText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = DeepSpaceBlack
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_project_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Generate Complete Project & Save")
                    }
                }
            }
        }

        if (lastError != null) {
            item {
                ErrorRetryBanner(
                    message = lastError,
                    isQuotaExceeded = isQuotaExceeded,
                    onRetry = { onGenerateProject(promptText, selectedLanguage) },
                    onDismiss = onDismissError
                )
            }
        }

        if (latestProject != null) {
            item {
                val proj = latestProject.project
                val hasHtml = latestProject.files.any { it.path.endsWith(".html", ignoreCase = true) }
                GlassHudCard(borderColor = EmeraldOnline) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = proj.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = ElectricCyan,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(text = proj.language, accentColor = EmeraldOnline)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = proj.summary, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Architecture: ${proj.architecturePlan}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (proj.requiresDesktopToRun) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmberWorking.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Runtime Notice: ${proj.language} requires a desktop or external compiler/runtime to execute. Code is generated as source files (not executed/tested on device) and ready for ZIP download.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberWorking,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Generated Files (${latestProject.files.size}): ${latestProject.files.joinToString(", ") { it.path }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onOpenProjectFiles(proj.id) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_generated_files_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Browse Files")
                        }
                        OutlinedButton(
                            onClick = { onExportZip(latestProject) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_generated_zip_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("ZIP")
                        }
                    }
                    if (hasHtml) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onPreviewHtml(latestProject) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldOnline,
                                contentColor = DeepSpaceBlack
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("preview_generated_html_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Run Sandboxed HTML Preview")
                        }
                    }
                }
            }
        }
    }
}
