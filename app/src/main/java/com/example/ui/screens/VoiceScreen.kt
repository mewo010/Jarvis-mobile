package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.OrbState
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisPreferences
import com.example.ui.components.ErrorRetryBanner
import com.example.ui.components.GlassHudCard
import com.example.ui.components.HudSectionHeader
import com.example.ui.components.JarvisOrb
import com.example.ui.components.StatusPill
import com.example.ui.components.WaveformVisualizer
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.DeepSpaceBlack
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldOnline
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

@Composable
fun VoiceScreen(
    orbState: OrbState,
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showVoicePicker by remember { mutableStateOf(false) }
    var permissionDeniedNote by remember { mutableStateOf(false) }
    var fallbackText by rememberSaveable { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedNote = false
            onStartListening()
        } else {
            permissionDeniedNote = true
        }
    }

    fun triggerMic() {
        if (isListening) {
            onStopListening()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedNote = false
            onStartListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(DeepSpaceBlack),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            HudSectionHeader(
                title = "VOICE INTERFACE",
                subtitle = "Streaming STT → Gemini → Sentence-by-Sentence TTS",
                icon = Icons.Filled.GraphicEq
            )
        }

        item {
            GlassHudCard {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusPill(
                            text = if (isRecognitionAvailable) "MIC STT READY" else "STT UNAVAILABLE",
                            accentColor = if (isRecognitionAvailable) EmeraldOnline else CrimsonAlert
                        )
                        StatusPill(
                            text = if (ttsReady) "TTS READY" else "TTS LOADING",
                            accentColor = if (ttsReady) ElectricCyan else MaterialTheme.colorScheme.tertiary
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    JarvisOrb(
                        orbState = orbState,
                        rmsLevel = rmsLevel,
                        size = 188.dp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    WaveformVisualizer(
                        isListening = isListening,
                        isSpeaking = isSpeaking,
                        rmsLevel = rmsLevel
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    if (partialTranscript.isNotBlank()) {
                        Text(
                            text = "\"$partialTranscript\"",
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricCyan
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = ::triggerMic,
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (isListening) EmeraldOnline else ElectricCyan,
                                contentColor = DeepSpaceBlack
                            ),
                            modifier = Modifier
                                .size(72.dp)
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

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = when {
                            isListening && preferences.handsFreeVoiceLoop ->
                                "Hands-free loop active — speak clearly into your microphone."
                            isListening -> "Listening... Speak clearly into your phone microphone."
                            isThinking -> "Streaming response with ${preferences.selectedModelId}... Tap Mic to interrupt."
                            isSpeaking -> "JARVIS is speaking. Tap Mic to barge in or Interrupt."
                            else -> "Tap the microphone to start a voice turn."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (lastVoiceMetrics != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        val speakPart = lastVoiceMetrics.speakStartSeconds?.let {
                            " · First audio: ${String.format(Locale.US, "%.2fs", it)}"
                        }.orEmpty()
                        val thoughtPart = if (lastVoiceMetrics.hiddenThoughtChars > 0) {
                            " · Filtered ${lastVoiceMetrics.hiddenThoughtChars}c"
                        } else {
                            ""
                        }
                        StatusPill(
                            text = "First word: ${String.format(Locale.US, "%.2fs", lastVoiceMetrics.firstWordSeconds)}$speakPart · Total: ${String.format(Locale.US, "%.2fs", lastVoiceMetrics.totalThinkSeconds)}$thoughtPart",
                            accentColor = ElectricCyan
                        )
                    }
                }
            }
        }

        if (permissionDeniedNote) {
            item {
                GlassHudCard(borderColor = CrimsonAlert) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.MicOff, contentDescription = null, tint = CrimsonAlert)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Microphone permission was denied. Grant microphone access in Android Settings or use the text/keyboard mic box below.",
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

        // Android Keyboard Mic / Text Fallback
        item {
            GlassHudCard {
                Text(
                    text = "FALLBACK / KEYBOARD DICTATION",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricCyan
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "If Google Speech service is unavailable on your device, tap the field below and use your Android keyboard's built-in mic, or type directly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = fallbackText,
                        onValueChange = { fallbackText = it },
                        placeholder = { Text("Speak via keyboard mic or type...") },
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
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send voice fallback")
                    }
                }
            }
        }

        // Voice Personality, Multilingual & Pipeline Settings
        item {
            GlassHudCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, tint = ElectricCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Auto-Speak Replies", style = MaterialTheme.typography.titleMedium)
                    }
                    Switch(
                        checked = preferences.autoSpeakInVoiceMode,
                        onCheckedChange = onAutoSpeakChange,
                        modifier = Modifier.testTag("auto_speak_switch")
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Follow Reply Language", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Switch TTS voice when replies use another script",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.followSpeechLanguage,
                        onCheckedChange = onFollowLanguageChange,
                        modifier = Modifier.testTag("follow_language_switch")
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hands-Free Voice Loop", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Automatically listen again after JARVIS finishes speaking",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.handsFreeVoiceLoop,
                        onCheckedChange = onHandsFreeLoopChange,
                        modifier = Modifier.testTag("hands_free_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Microphone Speech Language",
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

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showVoicePicker = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("select_voice_button")
                ) {
                    val activeLabel = availableVoices.firstOrNull { it.name == preferences.preferredVoiceName }?.label
                        ?: availableVoices.firstOrNull { it.isBritish }?.label
                        ?: "System Default (British en-GB preferred)"
                    Text("Voice: $activeLabel")
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Speech Speed: ${String.format(Locale.US, "%.2fx", preferences.speechRate)}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = preferences.speechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.6f..1.6f
                )
                Text(
                    text = "Vocal Pitch: ${String.format(Locale.US, "%.2f", preferences.speechPitch)}",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = preferences.speechPitch,
                    onValueChange = onSpeechPitchChange,
                    valueRange = 0.7f..1.3f
                )
            }
        }

        if (recentMessages.isNotEmpty()) {
            item {
                Text(
                    text = "RECENT VOICE EXCHANGES",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(recentMessages.takeLast(6).reversed(), key = { it.id }) { msg ->
                GlassHudCard {
                    Text(
                        text = if (msg.role == "user") "YOU" else "JARVIS",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (msg.role == "user") MaterialTheme.colorScheme.secondary else ElectricCyan
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = msg.content, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (showVoicePicker) {
        AlertDialog(
            onDismissRequest = { showVoicePicker = false },
            containerColor = ElevatedNavy,
            title = { Text("Select Installed Device Voice") },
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
                                        showVoicePicker = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = preferences.preferredVoiceName == option.name,
                                    onClick = {
                                        onPreferredVoiceChange(option.name)
                                        showVoicePicker = false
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
                TextButton(onClick = { showVoicePicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}
