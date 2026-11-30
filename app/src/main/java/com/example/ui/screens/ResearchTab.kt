package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.research.ResearchSource
import com.example.ui.components.EmptyStateHudCard
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HolographicLoader
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.GlassBorderCyan

@Composable
internal fun ResearchTab(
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
                subtitle = "Search free public sources (Wikipedia, Hacker News, GitHub) and synthesize a report",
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = GlassBorderCyan,
                        focusedContainerColor = ElevatedNavy,
                        unfocusedContainerColor = ElevatedNavy
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("research_query_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { onRunResearch(query) },
                    enabled = query.isNotBlank() && !isResearching,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = DeepSpaceBlack
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("run_research_button")
                ) {
                    Text(if (isResearching) "Searching Free Sources..." else "Fetch Sources & Synthesize Report")
                }
                if (isResearching) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HolographicLoader(label = "Querying public endpoints & synthesizing...")
                    Spacer(modifier = Modifier.height(6.dp))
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
        } else if (!isResearching && report.isBlank()) {
            item {
                EmptyStateHudCard(
                    icon = Icons.Filled.Public,
                    title = "No Research Run Yet",
                    description = "Enter any technical topic above to gather live articles and synthesize a grounded report you can save to Projects."
                )
            }
        }
    }
}
