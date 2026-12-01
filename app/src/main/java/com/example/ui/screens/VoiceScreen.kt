package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.FREE_LIVE_MODELS
import com.example.ai.JARVIS_LIVE_VOICES
import com.example.ai.LiveSessionStatus
import com.example.ai.LiveToolConfirmationRequest
import com.example.ai.LiveVoiceUiState
import com.example.ai.OrbState
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisPreferences
import com.example.ui.components.EmptyStateHudCard
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HolographicLoader
import com.example.ui.components.HudAmbientBackdrop
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.JarvisOrb
import com.example.ui.components.StatusPill
import com.example.ui.components.WaveformVisualizer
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
import com.example.voice.VoiceOption
import com.example.voice.VoiceTurnMetrics
import java.util.Locale

private val SPEECH_LOCALE_PRESETS = listOf(
    "" to "Auto",
    "en-GB" to "English UK",
    "en-US" to "English US",
    "he-IL" to "עברית",
    "ar-SA" to "العربية",
    "es-ES" to "Español",
    "fr-FR" to "Français",
    "de-DE" to "Deutsch",
    "tr-TR" to "Türkçe",
    "ja-JP" to "日本語"
)

private enum class PendingPermissionAction {
    LIVE,
    FALLBACK
}

private fun formatDurationMmSs(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceScreen(
    orbState: OrbState,
    liveVoiceState: LiveVoiceUiState,
    pendingToolConfirmation: LiveToolConfirmationRequest?,
    isListening: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    rmsLevel: Float,
    partialTranscript: String,
    voiceError: String?,
    isRecognitionAvailable: Boolean,
    ttsReady: Boolean,
    availableVoices: List<VoiceOption>,
    preferences: JarvisPreferences,
    lastVoiceMetrics: VoiceTurnMetrics?,
    recentMessages: List<ChatMessageEntity>,
    lastError: String?,
    isQuotaExceeded: Boolean,
    onStartLiveSession: (forceRefreshAppCheck: Boolean) -> Unit,
    onToggleLiveMute: () -> Unit,
    onInterruptLive: () -> Unit,
    onEndLiveSession: () -> Unit,
    onSwitchToFallbackMode: () -> Unit,
    onSwitchToLiveMode: () -> Unit,
    onClearLiveError: () -> Unit,
    onApproveLiveTool: () -> Unit,
    onDismissLiveTool: () -> Unit,
    onLiveVoiceChange: (String) -> Unit,
    onLiveModelChange: (String) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onInterruptSpeech: () -> Unit,
    onSendVoiceTextFallback: (String) -> Unit,
    onRetryLast: () -> Unit,
    onDismissError: () -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onPreferredVoiceChange: (String) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onFollowLanguageChange: (Boolean) -> Unit,
    onHandsFreeLoopChange: (Boolean) -> Unit,
    onSpeechLocaleChange: (String) -> Unit,
    onSwitchToOfflineJarvisVoice: () -> Unit = {},
    piperReady: Boolean = false,
    piperModelInstalled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var showTtsVoicePicker by remember { mutableStateOf(false) }
    var showLiveVoicePicker by remember { mutableStateOf(false) }
    var permissionDeniedNote by remember { mutableStateOf(false) }
    var settingsExpanded by rememberSaveable { mutableStateOf(false) }
    var fallbackText by rememberSaveable { mutableStateOf("") }
    var pendingPermissionAction by remember { mutableStateOf(PendingPermissionAction.LIVE) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedNote = false
            when (pendingPermissionAction) {
                PendingPermissionAction.LIVE -> onStartLiveSession(false)
                PendingPermissionAction.FALLBACK -> onStartListening()
            }
        } else {
            permissionDeniedNote = true
        }
    }

    fun requestMicAndRun(action: PendingPermissionAction, onGranted: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedNote = false
            onGranted()
        } else {
            pendingPermissionAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val isLiveMode = preferences.useLiveVoiceMode

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack)
            .imePadding()
    ) {
        HudAmbientBackdrop(reducedMotion = reducedMotion)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HudSectionHeader(
                    title = "VOICE INTERFACE",
                    subtitle = if (isLiveMode) {
                        "Full-duplex Gemini Live native audio conversation with instant barge-in interruption"
                    } else if (piperModelInstalled) {
                        "J.A.R.V.I.S. Voice: SpeechRecognizer + streaming text + offline Piper ONNX synthesis"
                    } else {
                        "Standard Fallback Mode: SpeechRecognizer + Streaming Text + Android TTS"
                    },
                    icon = Icons.Filled.GraphicEq
                )
            }

            // Mode Switcher Bar (Live AI Voice vs Standard Fallback)
            item {
                GlassHudCard(borderColor = if (isLiveMode) ElectricCyan else AmberWorking) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = isLiveMode,
                            onClick = onSwitchToLiveMode,
                            label = { Text("LIVE AI VOICE") },
                            leadingIcon = {
                                Icon(Icons.Filled.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                selectedLabelColor = ElectricCyan,
                                selectedLeadingIconColor = ElectricCyan
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_live_chip")
                        )
                        FilterChip(
                            selected = !isLiveMode,
                            onClick = onSwitchToOfflineJarvisVoice,
                            label = { Text("J.A.R.V.I.S. VOICE") },
                            leadingIcon = {
                                Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberWorking.copy(alpha = 0.22f),
                                selectedLabelColor = AmberWorking,
                                selectedLeadingIconColor = AmberWorking
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("mode_fallback_chip")
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = when {
                            !piperModelInstalled ->
                                "Offline J.A.R.V.I.S. voice model not downloaded — using Android system TTS. Download it in Core → System."
                            piperReady ->
                                "Offline Piper ONNX voice ready on-device (free, no cloud TTS)."
                            else ->
                                "Offline J.A.R.V.I.S. voice downloaded — the ONNX session loads on first reply."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (piperModelInstalled) EmeraldOnline else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Main Interactive HUD Card
            item {
                if (isLiveMode) {
                    val liveAccent = when (liveVoiceState.status) {
                        LiveSessionStatus.LISTENING, LiveSessionStatus.INTERRUPTED -> EmeraldOnline
                        LiveSessionStatus.SPEAKING -> ElectricCyan
                        LiveSessionStatus.CONNECTING, LiveSessionStatus.THINKING -> CobaltBlue
                        LiveSessionStatus.PAUSED -> AmberWorking
                        LiveSessionStatus.ERROR -> CrimsonAlert
                        else -> GlassBorderCyan
                    }
                    GlassHudCard(borderColor = liveAccent) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                StatusPill(
                                    text = liveVoiceState.status.badgeText,
                                    accentColor = liveAccent,
                                    showPulseDot = liveVoiceState.isSessionConnected ||
                                        liveVoiceState.status == LiveSessionStatus.CONNECTING
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(
                                        text = "VOICE: ${preferences.liveVoiceName.uppercase(Locale.US)}",
                                        accentColor = TealHud
                                    )
                                    if (liveVoiceState.isSessionConnected || liveVoiceState.sessionDurationSeconds > 0L) {
                                        StatusPill(
                                            text = formatDurationMmSs(liveVoiceState.sessionDurationSeconds),
                                            accentColor = ElectricCyan
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            JarvisOrb(
                                orbState = orbState,
                                rmsLevel = rmsLevel,
                                size = 192.dp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            WaveformVisualizer(
                                isListening = liveVoiceState.isSessionConnected && !liveVoiceState.isMicMuted && !liveVoiceState.isAssistantSpeaking,
                                isSpeaking = liveVoiceState.isAssistantSpeaking,
                                rmsLevel = rmsLevel
                            )
                            Spacer(modifier = Modifier.height(12.dp))

                            // Live User Transcription Bubble
                            AnimatedVisibility(visible = liveVoiceState.liveUserTranscript.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ElevatedNavy,
                                    border = BorderStroke(1.dp, EmeraldOnline.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "YOU (LIVE TRANSCRIPT)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = EmeraldOnline
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = liveVoiceState.liveUserTranscript,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            // Live Assistant Transcription Bubble
                            AnimatedVisibility(visible = liveVoiceState.liveAssistantTranscript.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ElevatedNavy,
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "JARVIS (LIVE RESPONSE)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ElectricCyan
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = liveVoiceState.liveAssistantTranscript,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            if (liveVoiceState.status == LiveSessionStatus.CONNECTING) {
                                HolographicLoader(
                                    label = "Connecting to ${preferences.liveModelId}...",
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                            }

                            // Session Primary Controls
                            when {
                                liveVoiceState.status == LiveSessionStatus.CONNECTING -> {
                                    OutlinedButton(
                                        onClick = onEndLiveSession,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("cancel_live_connect_button")
                                    ) {
                                        Icon(Icons.Filled.Stop, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Cancel Connection")
                                    }
                                }

                                !liveVoiceState.isSessionConnected -> {
                                    val startInteraction = remember { MutableInteractionSource() }
                                    Button(
                                        onClick = {
                                            requestMicAndRun(PendingPermissionAction.LIVE) {
                                                onStartLiveSession(false)
                                            }
                                        },
                                        interactionSource = startInteraction,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricCyan,
                                            contentColor = DeepSpaceBlack
                                        ),
                                        shape = RoundedCornerShape(28.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(56.dp)
                                            .hudPressScale(startInteraction, reducedMotion)
                                            .testTag("start_live_voice_button")
                                    ) {
                                        Icon(Icons.Filled.Mic, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Start Live Voice Session",
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }

                                else -> {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        // Pause / Mute or Resume Mic
                                        Button(
                                            onClick = onToggleLiveMute,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (liveVoiceState.isMicMuted) EmeraldOnline else ElevatedNavy,
                                                contentColor = if (liveVoiceState.isMicMuted) DeepSpaceBlack else ElectricCyan
                                            ),
                                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                                            modifier = Modifier
                                                .height(50.dp)
                                                .testTag("live_mute_toggle_button")
                                        ) {
                                            Icon(
                                                imageVector = if (liveVoiceState.isMicMuted) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                                contentDescription = null
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (liveVoiceState.isMicMuted) "Resume Mic" else "Mute Mic")
                                        }

                                        // Explicit Instant Barge-In / Interrupt
                                        if (liveVoiceState.isAssistantSpeaking) {
                                            Button(
                                                onClick = onInterruptLive,
                                                colors = ButtonDefaults.buttonColors(containerColor = AmberWorking, contentColor = DeepSpaceBlack),
                                                modifier = Modifier
                                                    .height(50.dp)
                                                    .testTag("live_interrupt_button")
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = null)
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Interrupt")
                                            }
                                        }

                                        // End Live Session
                                        Button(
                                            onClick = onEndLiveSession,
                                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert, contentColor = DeepSpaceBlack),
                                            modifier = Modifier
                                                .height(50.dp)
                                                .testTag("live_end_session_button")
                                        ) {
                                            Icon(Icons.Filled.CallEnd, contentDescription = null)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("End")
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = liveVoiceState.statusNotice ?: liveVoiceState.status.helperText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            if (liveVoiceState.lastInterruptionCount > 0 || liveVoiceState.resumptionActive) {
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (liveVoiceState.lastInterruptionCount > 0) {
                                        StatusPill(
                                            text = "Barge-ins handled: ${liveVoiceState.lastInterruptionCount}",
                                            accentColor = TealHud
                                        )
                                    }
                                    if (liveVoiceState.resumptionActive) {
                                        StatusPill(
                                            text = "Session Resumption Ready",
                                            accentColor = EmeraldOnline
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // STANDARD FALLBACK VOICE CARD (Preserved intact!)
                    GlassHudCard(
                        borderColor = when {
                            isListening -> EmeraldOnline
                            isSpeaking -> ElectricCyan
                            else -> AmberWorking
                        }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatusPill(
                                    text = if (isRecognitionAvailable) "FALLBACK • STT READY" else "STT UNAVAILABLE",
                                    accentColor = if (isRecognitionAvailable) AmberWorking else CrimsonAlert,
                                    showPulseDot = isRecognitionAvailable && isListening
                                )
                                StatusPill(
                                    text = if (ttsReady) "ANDROID TTS READY" else "TTS LOADING",
                                    accentColor = if (ttsReady) ElectricCyan else MaterialTheme.colorScheme.tertiary,
                                    showPulseDot = ttsReady && isSpeaking
                                )
                            }

                            Spacer(modifier = Modifier.height(14.dp))
                            JarvisOrb(
                                orbState = orbState,
                                rmsLevel = rmsLevel,
                                size = 186.dp
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            WaveformVisualizer(
                                isListening = isListening,
                                isSpeaking = isSpeaking,
                                rmsLevel = rmsLevel
                            )
                            Spacer(modifier = Modifier.height(12.dp))

                            AnimatedVisibility(visible = partialTranscript.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = ElevatedNavy,
                                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp)
                                ) {
                                    Text(
                                        text = "\"$partialTranscript\"",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = ElectricCyan,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            if (isThinking) {
                                HolographicLoader(
                                    label = "Streaming answer with ${preferences.selectedModelId}...",
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val micInteraction = remember { MutableInteractionSource() }
                                FilledIconButton(
                                    onClick = {
                                        if (isListening) {
                                            onStopListening()
                                        } else {
                                            requestMicAndRun(PendingPermissionAction.FALLBACK, onStartListening)
                                        }
                                    },
                                    shape = CircleShape,
                                    interactionSource = micInteraction,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = if (isListening) EmeraldOnline else ElectricCyan,
                                        contentColor = DeepSpaceBlack
                                    ),
                                    modifier = Modifier
                                        .size(76.dp)
                                        .hudPressScale(micInteraction, reducedMotion)
                                        .testTag("voice_mic_button")
                                ) {
                                    Icon(
                                        imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                        contentDescription = if (isListening) "Stop listening" else "Start listening",
                                        modifier = Modifier.size(34.dp)
                                    )
                                }

                                if (isSpeaking) {
                                    Button(
                                        onClick = onInterruptSpeech,
                                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonAlert),
                                        modifier = Modifier
                                            .height(52.dp)
                                            .testTag("interrupt_speech_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.VolumeOff, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Interrupt")
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = when {
                                    isListening && preferences.handsFreeVoiceLoop ->
                                        "Standard hands-free loop active — speak clearly."
                                    isListening -> "Listening... Speak clearly into your microphone."
                                    isThinking -> "Processing your voice command... Tap Mic to interrupt."
                                    isSpeaking -> "Speaking fallback TTS response. Tap Mic or Interrupt."
                                    else -> "Tap Mic for fallback SpeechRecognizer voice turn, or switch back to Live AI Voice above."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            if (lastVoiceMetrics != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                val speakPart = lastVoiceMetrics.speakStartSeconds?.let {
                                    " · Audio ${String.format(Locale.US, "%.2fs", it)}"
                                }.orEmpty()
                                StatusPill(
                                    text = "First word ${String.format(Locale.US, "%.2fs", lastVoiceMetrics.firstWordSeconds)}$speakPart · Total ${String.format(Locale.US, "%.2fs", lastVoiceMetrics.totalThinkSeconds)}",
                                    accentColor = TealHud
                                )
                            }
                        }
                    }
                }
            }

            // Confirmation-Gated Tool Card for Mutating Actions requested during Live Voice
            if (pendingToolConfirmation != null) {
                item {
                    GlassHudCard(borderColor = AmberWorking) {
                        Text(
                            text = "CONFIRM VOICE ACTION",
                            style = MaterialTheme.typography.labelMedium,
                            color = AmberWorking
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = pendingToolConfirmation.summary,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "JARVIS never modifies tasks, memories, or projects from voice without your explicit tap confirmation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onApproveLiveTool,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldOnline,
                                    contentColor = DeepSpaceBlack
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("approve_live_tool_button")
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Approve")
                            }
                            OutlinedButton(
                                onClick = onDismissLiveTool,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dismiss_live_tool_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Decline")
                            }
                        }
                    }
                }
            }

            // Live API Error Card with Retry + Switch to Standard Fallback
            if (!liveVoiceState.errorMessage.isNullOrBlank()) {
                item {
                    val isAppCheckErr = liveVoiceState.errorMessage.contains("App Check", ignoreCase = true)
                    GlassHudCard(borderColor = if (liveVoiceState.isQuotaExceeded) AmberWorking else CrimsonAlert) {
                        Text(
                            text = if (liveVoiceState.isQuotaExceeded) "LIVE FREE-TIER LIMIT" else "LIVE VOICE NOTICE",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (liveVoiceState.isQuotaExceeded) AmberWorking else CrimsonAlert
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = liveVoiceState.errorMessage,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onStartLiveSession(isAppCheckErr) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = DeepSpaceBlack
                                ),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry Live")
                            }
                            OutlinedButton(
                                onClick = onSwitchToFallbackMode,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("switch_fallback_from_error_button")
                            ) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Use Standard Fallback")
                            }
                            TextButton(
                                onClick = onClearLiveError,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            if (permissionDeniedNote) {
                item {
                    GlassHudCard(borderColor = CrimsonAlert) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.MicOff, contentDescription = null, tint = CrimsonAlert)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                "Microphone permission was denied. Enable microphone access in Android Settings or type/dictate using the fallback field below.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            if (!voiceError.isNullOrBlank()) {
                item {
                    GlassHudCard(borderColor = MaterialTheme.colorScheme.tertiary) {
                        Text(
                            text = voiceError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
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

            // Keyboard Dictation / Text Input Fallback
            item {
                GlassHudCard {
                    Text(
                        text = "KEYBOARD DICTATION OR TEXT",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Prefer typing or your keyboard's built-in mic? Send a prompt below and JARVIS will reply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = fallbackText,
                            onValueChange = { fallbackText = it },
                            placeholder = { Text("Speak via keyboard mic or type...") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricCyan,
                                unfocusedBorderColor = GlassBorderCyan,
                                focusedContainerColor = ElevatedNavy,
                                unfocusedContainerColor = ElevatedNavy
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("voice_fallback_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = {
                                if (fallbackText.isNotBlank()) {
                                    val text = fallbackText
                                    fallbackText = ""
                                    onSendVoiceTextFallback(text)
                                }
                            },
                            enabled = fallbackText.isNotBlank(),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = ElectricCyan,
                                contentColor = DeepSpaceBlack
                            ),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send voice fallback")
                        }
                    }
                }
            }

            // Collapsible Voice Settings Card (Live API Personas + Fallback TTS Settings)
            item {
                GlassHudCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { settingsExpanded = !settingsExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Tune, contentDescription = null, tint = ElectricCyan)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("VOICE PERSONA & SETTINGS", style = MaterialTheme.typography.titleSmall, color = ElectricCyan)
                                Text(
                                    text = if (settingsExpanded) "Tap to collapse" else "Gemini Live voice (${preferences.liveVoiceName}), model & fallback options",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = if (settingsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (settingsExpanded) "Collapse voice settings" else "Expand voice settings",
                            tint = ElectricCyan
                        )
                    }

                    AnimatedVisibility(
                        visible = settingsExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            HorizontalDivider(color = CyanHairline)
                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "GEMINI LIVE VOICE PERSONA ($0 FREE TIER)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { showLiveVoicePicker = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("select_live_voice_button")
                            ) {
                                val currentPersona = JARVIS_LIVE_VOICES.firstOrNull { it.voiceName == preferences.liveVoiceName }
                                Text("Live Voice: ${currentPersona?.label ?: preferences.liveVoiceName}")
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "LIVE AUDIO MODEL ($0 FREE TIER)",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            FREE_LIVE_MODELS.forEach { option ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onLiveModelChange(option.id) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = preferences.liveModelId == option.id,
                                        onClick = { onLiveModelChange(option.id) }
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(option.displayName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            option.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            HorizontalDivider(color = CyanHairline)
                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "STANDARD FALLBACK (ANDROID TTS & STT)",
                                style = MaterialTheme.typography.labelMedium,
                                color = TealHud
                            )
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = ElectricCyan)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Auto-Speak Replies", style = MaterialTheme.typography.titleSmall)
                                }
                                Switch(
                                    checked = preferences.autoSpeakInVoiceMode,
                                    onCheckedChange = onAutoSpeakChange,
                                    modifier = Modifier.testTag("auto_speak_switch")
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-Follow Reply Language", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Automatically match the fallback TTS voice when a reply uses another language",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = preferences.followSpeechLanguage,
                                    onCheckedChange = onFollowLanguageChange,
                                    modifier = Modifier.testTag("follow_language_switch")
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Fallback Hands-Free Loop", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Listen again automatically after fallback TTS finishes speaking",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = preferences.handsFreeVoiceLoop,
                                    onCheckedChange = onHandsFreeLoopChange,
                                    modifier = Modifier.testTag("hands_free_switch")
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Fallback Speech Language",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(SPEECH_LOCALE_PRESETS, key = { it.first }) { (tag, label) ->
                                    FilterChip(
                                        selected = preferences.speechLocaleTag == tag,
                                        onClick = { onSpeechLocaleChange(tag) },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                                            selectedLabelColor = ElectricCyan
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedButton(
                                onClick = { showTtsVoicePicker = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("select_voice_button")
                            ) {
                                val activeLabel = availableVoices.firstOrNull { it.name == preferences.preferredVoiceName }?.label
                                    ?: availableVoices.firstOrNull { it.isBritish }?.label
                                    ?: "System Default (British en-GB preferred)"
                                Text("Fallback TTS Voice: $activeLabel")
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Fallback Speech Speed: ${String.format(Locale.US, "%.2fx", preferences.speechRate)}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = preferences.speechRate,
                                onValueChange = onSpeechRateChange,
                                valueRange = 0.6f..1.6f
                            )
                            Text(
                                text = "Fallback Vocal Pitch: ${String.format(Locale.US, "%.2f", preferences.speechPitch)}",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = preferences.speechPitch,
                                onValueChange = onSpeechPitchChange,
                                valueRange = 0.7f..1.3f
                            )
                        }
                    }
                }
            }

            if (recentMessages.isEmpty()) {
                item {
                    EmptyStateHudCard(
                        icon = Icons.Filled.RecordVoiceOver,
                        title = "No Voice Transcripts Yet",
                        description = "Start a Live Voice session above and both spoken turns will be saved here."
                    )
                }
            } else {
                item {
                    Text(
                        text = "RECENT VOICE EXCHANGES",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(recentMessages.takeLast(8).reversed(), key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    GlassHudCard(
                        borderColor = if (isUser) TealHud.copy(alpha = 0.65f) else GlassBorderCyan
                    ) {
                        StatusPill(
                            text = if (isUser) "YOU" else "JARVIS",
                            accentColor = if (isUser) TealHud else ElectricCyan
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = msg.content, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    if (showLiveVoicePicker) {
        AlertDialog(
            onDismissRequest = { showLiveVoicePicker = false },
            containerColor = DarkNavyPanel,
            title = { Text("Select JARVIS Live Voice") },
            text = {
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(JARVIS_LIVE_VOICES, key = { it.voiceName }) { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onLiveVoiceChange(option.voiceName)
                                    showLiveVoicePicker = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preferences.liveVoiceName == option.voiceName,
                                onClick = {
                                    onLiveVoiceChange(option.voiceName)
                                    showLiveVoicePicker = false
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(option.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLiveVoicePicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showTtsVoicePicker) {
        AlertDialog(
            onDismissRequest = { showTtsVoicePicker = false },
            containerColor = DarkNavyPanel,
            title = { Text("Select Fallback Device TTS Voice") },
            text = {
                if (availableVoices.isEmpty()) {
                    Text("No TTS voices detected yet. Using system default voice.")
                } else {
                    LazyColumn(modifier = Modifier.height(280.dp)) {
                        items(availableVoices, key = { it.name }) { option ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPreferredVoiceChange(option.name)
                                        showTtsVoicePicker = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.preferredVoiceName == option.name,
                                    onClick = {
                                        onPreferredVoiceChange(option.name)
                                        showTtsVoicePicker = false
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(option.label, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTtsVoicePicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}
