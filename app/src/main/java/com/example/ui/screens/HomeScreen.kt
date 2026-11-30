package com.example.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.FREE_GEMINI_MODELS
import com.example.ai.FirebaseInitState
import com.example.ai.OrbState
import com.example.data.local.ChatMessageEntity
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HolographicLoader
import com.example.ui.components.HudAmbientBackdrop
import com.example.ui.components.JarvisOrb
import com.example.ui.components.StatusPill
import com.example.ui.components.hudPressScale
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.AmberWorking
import com.example.ui.theme.CobaltBlue
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanHairline
import com.example.ui.theme.DarkNavyPanel
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
import com.example.ui.theme.GlassBorderCyan
import com.example.ui.theme.TealHud
import java.util.Calendar
import java.util.Locale

data class ModuleQuickLink(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector
)

private data class AttachedFileSnippet(
    val name: String,
    val content: String,
    val sizeBytes: Int
)

private data class StarterPromptItem(
    val title: String,
    val description: String,
    val prompt: String
)

private const val MAX_ATTACHMENT_BYTES = 24 * 1024

@OptIn(ExperimentalLayoutApi::class)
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
    firebaseInitState: FirebaseInitState = FirebaseInitState.Uninitialized,
    isOnline: Boolean = true,
    batteryPercent: Int? = null,
    isCharging: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var input by rememberSaveable { mutableStateOf("") }
    var attachedFile by remember { mutableStateOf<AttachedFileSnippet?>(null) }
    val listState = rememberLazyListState()

    val attachFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val fileName = resolveDisplayName(context, uri) ?: "attachment.txt"
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.readNBytes(MAX_ATTACHMENT_BYTES + 1)
            } ?: ByteArray(0)

            val truncated = rawBytes.size > MAX_ATTACHMENT_BYTES
            val usableBytes = if (truncated) rawBytes.copyOf(MAX_ATTACHMENT_BYTES) else rawBytes
            val text = usableBytes.toString(Charsets.UTF_8)
            if (text.isBlank()) {
                Toast.makeText(context, "Selected file is empty or unreadable.", Toast.LENGTH_SHORT).show()
            } else {
                attachedFile = AttachedFileSnippet(
                    name = fileName,
                    content = if (truncated) "$text\n[...truncated at 24 KB]" else text,
                    sizeBytes = usableBytes.size
                )
            }
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Could not read file: ${e.localizedMessage ?: "Unsupported format"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    val modules = remember {
        listOf(
            ModuleQuickLink("voice", "Voice", "Hands-free STT & TTS", Icons.Filled.Mic),
            ModuleQuickLink("developer", "Developer", "Generate codebases", Icons.Filled.Code),
            ModuleQuickLink("projects", "Projects", "Saved apps & ZIPs", Icons.Filled.Folder),
            ModuleQuickLink("files", "Files", "Inspect & edit code", Icons.Filled.Terminal),
            ModuleQuickLink("tasks", "Tasks", "Step-by-step plans", Icons.Filled.TaskAlt),
            ModuleQuickLink("memory", "Memory", "Saved context", Icons.Filled.Memory),
            ModuleQuickLink("research", "Research", "Free web lookups", Icons.Filled.Public),
            ModuleQuickLink("system", "System", "Model & diagnostics", Icons.Filled.Settings)
        )
    }

    val activeModelLabel = remember(selectedModelId) {
        FREE_GEMINI_MODELS.firstOrNull { it.id == selectedModelId }?.displayName ?: selectedModelId
    }

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val statusHeadline = when (orbState) {
        OrbState.IDLE -> if (isOnline) "$greeting. Systems are ready." else "$greeting. Offline mode — local workspace ready."
        OrbState.LISTENING -> "Listening..."
        OrbState.THINKING -> "Processing your request..."
        OrbState.WORKING -> "Preparing your project..."
        OrbState.SPEAKING -> "Speaking response..."
        OrbState.ERROR -> "Something interrupted that request. Ready to retry."
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex + 3)
        }
    }

    fun submitCurrentCommand() {
        val text = input.trim()
        val file = attachedFile
        if (text.isBlank() && file == null) return

        val finalPrompt = if (file != null) {
            buildString {
                if (text.isNotBlank()) {
                    appendLine(text)
                    appendLine()
                } else {
                    appendLine("Please analyze this attached file:")
                    appendLine()
                }
                appendLine("[Attached File: ${file.name}]")
                appendLine("```")
                appendLine(file.content)
                append("```")
            }
        } else {
            text
        }
        input = ""
        attachedFile = null
        onSendPrompt(finalPrompt)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
            .imePadding()
    ) {
        HudAmbientBackdrop(reducedMotion = reducedMotion)

        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero Holographic Command Center
                item {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = DarkNavyPanel.copy(alpha = 0.85f),
                        border = BorderStroke(
                            1.dp,
                            Brush.linearGradient(
                                listOf(ElectricCyan.copy(alpha = 0.65f), CobaltBlue.copy(alpha = 0.35f))
                            )
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Image(
                                painter = painterResource(id = R.drawable.img_hud_backdrop_1795981965451),
                                contentDescription = stringResource(R.string.hud_backdrop_description),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .matchParentSize()
                                    .alpha(0.24f)
                            )
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                DeepSpaceBlack.copy(alpha = 0.30f),
                                                DeepSpaceBlack.copy(alpha = 0.90f)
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
                                // Telemetry Status Strip
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    StatusPill(
                                        text = "$0 FREE TIER",
                                        accentColor = EmeraldOnline,
                                        showPulseDot = true
                                    )
                                    StatusPill(
                                        text = activeModelLabel.uppercase(Locale.US),
                                        accentColor = ElectricCyan,
                                        modifier = Modifier.clickable { onNavigateModule("system") }
                                    )
                                    val fbReady = firebaseInitState is FirebaseInitState.Ready
                                    StatusPill(
                                        text = when {
                                            !fbReady -> "FIREBASE SETUP"
                                            isOnline -> "CLOUD AI READY"
                                            else -> "OFFLINE"
                                        },
                                        accentColor = when {
                                            !fbReady -> AmberWorking
                                            isOnline -> TealHud
                                            else -> AmberWorking
                                        },
                                        showPulseDot = fbReady && isOnline,
                                        modifier = Modifier.clickable { onNavigateModule("system") }
                                    )
                                    if (batteryPercent != null) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = ElevatedNavy.copy(alpha = 0.85f),
                                            border = BorderStroke(1.dp, CyanHairline)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                                                    contentDescription = "Battery $batteryPercent%",
                                                    tint = if (batteryPercent <= 15) AmberWorking else ElectricCyan,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = "$batteryPercent%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                // Central Interactive Holographic Orb
                                val orbInteraction = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .hudPressScale(orbInteraction, reducedMotion)
                                        .clickable(
                                            interactionSource = orbInteraction,
                                            indication = null,
                                            role = Role.Button,
                                            onClickLabel = "Open Voice Interface",
                                            onClick = { onNavigateModule("voice") }
                                        )
                                        .padding(4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    JarvisOrb(
                                        orbState = orbState,
                                        rmsLevel = rmsLevel,
                                        size = 152.dp
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = statusHeadline,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isThinking) {
                                        "Streaming live answer · Tap Stop below anytime"
                                    } else {
                                        "Tap the core orb for voice, or enter a command below"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                // Quick Module Launcher Strip
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(modules, key = { it.id }) { mod ->
                            val interaction = remember { MutableInteractionSource() }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ElevatedNavy.copy(alpha = 0.88f),
                                border = BorderStroke(1.dp, GlassBorderCyan.copy(alpha = 0.75f)),
                                modifier = Modifier
                                    .testTag("quick_module_${mod.id}")
                                    .hudPressScale(interaction, reducedMotion)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(interactionSource = interaction, indication = null) {
                                        onNavigateModule(mod.id)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = ElectricCyan.copy(alpha = 0.14f),
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = mod.icon,
                                                contentDescription = mod.label,
                                                tint = ElectricCyan,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = mod.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = mod.subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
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
                        val starters = remember {
                            listOf(
                                StarterPromptItem(
                                    title = "Free Cloud Architecture",
                                    description = "Learn how Cloudflare Workers protect secrets on a $0 plan.",
                                    prompt = "Explain how Cloudflare Workers protect API keys on a $0 tier"
                                ),
                                StarterPromptItem(
                                    title = "Build a Game Concept",
                                    description = "Draft a Python strategy game with a smart AI opponent.",
                                    prompt = "Plan a Python text RPG with an AI opponent"
                                ),
                                StarterPromptItem(
                                    title = "Mobile Engineering",
                                    description = "Review clean architecture patterns for offline-first Android apps.",
                                    prompt = "Summarize best practices for Android offline-first apps"
                                )
                            )
                        }
                        GlassHudCard {
                            Text(
                                text = "COMMAND SUGGESTIONS",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Choose a starter prompt or attach a code/text file below to begin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            starters.forEach { starter ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ElevatedNavy.copy(alpha = 0.9f),
                                    border = BorderStroke(1.dp, CyanHairline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSendPrompt(starter.prompt) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = starter.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = ElectricCyan
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = starter.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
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
                                text = "CONVERSATION (${messages.size})",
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
                        val borderCol = when {
                            msg.isError -> CrimsonAlert
                            isUser -> TealHud.copy(alpha = 0.7f)
                            else -> GlassBorderCyan
                        }

                        AnimatedVisibility(
                            visible = true,
                            enter = if (reducedMotion) fadeIn() else fadeIn() + slideInVertically { it / 6 }
                        ) {
                            GlassHudCard(
                                borderColor = borderCol,
                                containerColor = if (isUser) {
                                    ElevatedNavy.copy(alpha = 0.85f)
                                } else {
                                    DarkNavyPanel.copy(alpha = 0.92f)
                                },
                                showCornerTicks = !isUser
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = if (isUser) "YOU" else "JARVIS · ${msg.modelUsed.ifBlank { selectedModelId }}",
                                        accentColor = if (isUser) TealHud else ElectricCyan
                                    )
                                    if (!isUser && msg.content.isNotBlank() && !msg.isError) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { onSpeakMessage(msg.content) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.VolumeUp,
                                                    contentDescription = "Speak response",
                                                    tint = ElectricCyan,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onSaveToMemory(msg.content) },
                                                modifier = Modifier.size(48.dp)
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
                                Spacer(modifier = Modifier.height(8.dp))
                                if (msg.content.isBlank() && isThinking && !isUser) {
                                    HolographicLoader(label = "Thinking & streaming response...")
                                } else {
                                    Text(
                                        text = msg.content,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Command Dock
            Surface(
                color = DarkNavyPanel.copy(alpha = 0.96f),
                tonalElevation = 8.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = CyanHairline)
                    AnimatedVisibility(visible = attachedFile != null) {
                        attachedFile?.let { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ElevatedNavy,
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Description,
                                            contentDescription = null,
                                            tint = ElectricCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${file.name} (${(file.sizeBytes / 1024f).coerceAtLeast(0.1f).let { String.format(Locale.US, "%.1f", it) }} KB)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricCyan,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Remove attached file",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable { attachedFile = null }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                attachFileLauncher.launch(
                                    arrayOf("text/*", "application/json", "application/xml", "application/javascript")
                                )
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_attach_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AttachFile,
                                contentDescription = "Attach text or code file",
                                tint = if (attachedFile != null) EmeraldOnline else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { onNavigateModule("voice") },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("home_voice_shortcut")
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
                            maxLines = 4,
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
                                    containerColor = CrimsonAlert,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_stop_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = "Stop generating")
                            }
                        } else {
                            val canSend = input.isNotBlank() || attachedFile != null
                            FilledIconButton(
                                onClick = ::submitCurrentCommand,
                                enabled = canSend,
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
    }
}

private fun resolveDisplayName(context: android.content.Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    } catch (_: Exception) {
        null
    }
}
