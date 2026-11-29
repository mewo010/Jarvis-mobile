package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.OrbState
import com.example.data.local.ChatMessageEntity
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.JarvisOrb
import com.example.ui.components.StatusPill
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.GlassBorderCyan

data class ModuleQuickLink(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@Composable
fun HomeScreen(
    orbState: OrbState,
    rmsLevel: Float,
    selectedModelId: String,
    messages: List<ChatMessageEntity>,
    isThinking: Boolean,
    lastError: String?,
    isQuotaExceeded: Boolean,
    onSendPrompt: (String) -> Unit,
    onStopAi: () -> Unit,
    onRetryLast: () -> Unit,
    onDismissError: () -> Unit,
    onClearChat: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onSaveToMemory: (String) -> Unit,
    onNavigateModule: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val modules = listOf(
        ModuleQuickLink("voice", "VOICE", Icons.Filled.Mic),
        ModuleQuickLink("developer", "DEVELOPER", Icons.Filled.Code),
        ModuleQuickLink("projects", "PROJECTS", Icons.Filled.Folder),
        ModuleQuickLink("files", "FILES", Icons.Filled.Terminal),
        ModuleQuickLink("tasks", "TASKS", Icons.Filled.TaskAlt),
        ModuleQuickLink("memory", "MEMORY", Icons.Filled.Memory),
        ModuleQuickLink("research", "RESEARCH", Icons.Filled.Public),
        ModuleQuickLink("system", "SYSTEM", Icons.Filled.Settings)
    )

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(DarkNavyPanel)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_hud_backdrop_1795981965451),
                        contentDescription = stringResource(R.string.hud_backdrop_description),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                            .alpha(0.32f)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        DeepSpaceBlack.copy(alpha = 0.85f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(text = "$0 FREE TIER", accentColor = EmeraldOnline)
                            StatusPill(text = selectedModelId.uppercase(), accentColor = ElectricCyan)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        JarvisOrb(
                            orbState = orbState,
                            rmsLevel = rmsLevel,
                            size = 132.dp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Good day. All phone-local systems are nominal.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(modules, key = { it.id }) { mod ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ElevatedNavy,
                            border = androidx.compose.foundation.BorderStroke(1.dp, GlassBorderCyan),
                            modifier = Modifier
                                .testTag("quick_module_${mod.id}")
                                .clickable { onNavigateModule(mod.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = mod.icon,
                                    contentDescription = mod.label,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = mod.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            if (lastError != null) {
                item {
                    ErrorRetryBanner(
                        message = lastError,
                        isQuotaExceeded = isQuotaExceeded,
                        onRetry = onRetryLast,
                        onDismiss = onDismissError
                    )
                }
            }

            if (messages.isEmpty()) {
                item {
                    GlassHudCard {
                        Text(
                            text = "JARVIS COMMAND CONSOLE",
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Ask technical questions, plan multi-step projects, or tap a prompt below to get started:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        val starters = listOf(
                            "Explain how Cloudflare Workers protect API keys on a $0 tier",
                            "Plan a Python text RPG with an AI opponent",
                            "Summarize best practices for Android offline-first apps"
                        )
                        starters.forEach { starter ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ElevatedNavy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable { onSendPrompt(starter) }
                            ) {
                                Text(
                                    text = "› $starter",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ElectricCyan,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CONVERSATION LOG (${messages.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onClearChat) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                }

                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    GlassHudCard(
                        borderColor = when {
                            msg.isError -> MaterialTheme.colorScheme.error
                            isUser -> MaterialTheme.colorScheme.secondary
                            else -> GlassBorderCyan
                        }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isUser) "YOU" else "JARVIS · ${msg.modelUsed.ifBlank { selectedModelId }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isUser) MaterialTheme.colorScheme.secondary else ElectricCyan
                            )
                            if (!isUser && msg.content.isNotBlank() && !msg.isError) {
                                Row {
                                    IconButton(
                                        onClick = { onSpeakMessage(msg.content) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.VolumeUp,
                                            contentDescription = "Speak response",
                                            tint = ElectricCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onSaveToMemory(msg.content) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.BookmarkAdd,
                                            contentDescription = "Save insight to Memory",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = msg.content.ifBlank { if (isThinking) "Thinking..." else "" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Bottom prompt bar
        Surface(
            color = DarkNavyPanel,
            tonalElevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onNavigateModule("voice") },
                    modifier = Modifier.testTag("home_voice_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = "Open Voice Assistant",
                        tint = ElectricCyan
                    )
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = {
                        Text(
                            "Ask JARVIS anything...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = GlassBorderCyan,
                        focusedContainerColor = ElevatedNavy,
                        unfocusedContainerColor = ElevatedNavy
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_chat_input")
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (isThinking) {
                    FilledIconButton(
                        onClick = onStopAi,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("home_stop_button")
                    ) {
                        Icon(Icons.Filled.Stop, contentDescription = "Stop generating")
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            if (input.isNotBlank()) {
                                val text = input
                                input = ""
                                onSendPrompt(text)
                            }
                        },
                        enabled = input.isNotBlank(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = ElectricCyan,
                            contentColor = DeepSpaceBlack
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("home_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt")
                    }
                }
            }
        }
    }
}
