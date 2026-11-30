package com.example.ai

data class FreeLiveModelOption(
    val id: String,
    val displayName: String,
    val description: String,
    val costLabel: String = "$0 Free Tier"
)

data class JarvisLiveVoiceOption(
    val voiceName: String,
    val label: String,
    val description: String,
    val isDefault: Boolean = false
)

val FREE_LIVE_MODELS = listOf(
    FreeLiveModelOption(
        id = "gemini-2.5-flash-native-audio-preview-12-2025",
        displayName = "Gemini 2.5 Flash Live Audio",
        description = "Official Firebase AI Logic bidirectional native audio model (16kHz in / 24kHz out, VAD barge-in, function calling). Free tier eligible."
    ),
    FreeLiveModelOption(
        id = "gemini-3.1-flash-live-preview",
        displayName = "Gemini 3.1 Flash Live (Preview)",
        description = "Latest Gemini 3.x bidirectional Live audio preview model with expanded language support. Free tier eligible."
    )
)

val JARVIS_LIVE_VOICES = listOf(
    JarvisLiveVoiceOption(
        voiceName = "Charon",
        label = "Charon · Calm & Informative",
        description = "Measured, articulate male register — default JARVIS persona.",
        isDefault = true
    ),
    JarvisLiveVoiceOption(
        voiceName = "Orus",
        label = "Orus · Firm & Confident",
        description = "Crisp, steady, authoritative male cadence."
    ),
    JarvisLiveVoiceOption(
        voiceName = "Iapetus",
        label = "Iapetus · Clear & Balanced",
        description = "Clean, composed articulation for technical dialogue."
    ),
    JarvisLiveVoiceOption(
        voiceName = "Rasalgethi",
        label = "Rasalgethi · Refined Informative",
        description = "Thoughtful, calm conversational tone."
    ),
    JarvisLiveVoiceOption(
        voiceName = "Alnilam",
        label = "Alnilam · Crisp & Direct",
        description = "Focused male voice with clear phrasing."
    ),
    JarvisLiveVoiceOption(
        voiceName = "Gacrux",
        label = "Gacrux · Mature & Composed",
        description = "Warm, poised female assistant voice."
    ),
    JarvisLiveVoiceOption(
        voiceName = "Kore",
        label = "Kore · Firm & Clear",
        description = "Structured, confident female voice."
    ),
    JarvisLiveVoiceOption(
        voiceName = "Puck",
        label = "Puck · Upbeat (SDK Default)",
        description = "Energetic conversational voice."
    )
)

object LiveModelPolicy {
    const val DEFAULT_LIVE_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"
    const val PREVIEW_LIVE_MODEL = "gemini-3.1-flash-live-preview"
    const val DEFAULT_LIVE_VOICE = "Charon"

    private val allowedFreeLiveModels = setOf(
        DEFAULT_LIVE_MODEL,
        PREVIEW_LIVE_MODEL
    )

    private val allowedVoices = JARVIS_LIVE_VOICES.map { it.voiceName }.toSet()

    fun getSafeFreeLiveModelId(requestedId: String): String {
        val normalized = requestedId.trim()
        return if (normalized in allowedFreeLiveModels) normalized else DEFAULT_LIVE_MODEL
    }

    fun getSafeLiveVoiceName(requestedVoice: String): String {
        val normalized = requestedVoice.trim()
        return if (normalized in allowedVoices) normalized else DEFAULT_LIVE_VOICE
    }
}

enum class LiveSessionStatus(val badgeText: String, val helperText: String) {
    DISCONNECTED("DISCONNECTED", "Tap Start Live Session to speak continuously with JARVIS."),
    CONNECTING("CONNECTING", "Establishing encrypted Gemini Live audio channel..."),
    LISTENING("LIVE • LISTENING", "Microphone open — speak naturally or interrupt anytime."),
    THINKING("LIVE • THINKING", "Processing your speech..."),
    SPEAKING("LIVE • SPEAKING", "JARVIS is speaking. Speak naturally or tap Interrupt to cut in."),
    INTERRUPTED("INTERRUPTED", "Response interrupted cleanly. Listening to your latest request..."),
    PAUSED("MIC MUTED / PAUSED", "Live session stays warm while microphone input is paused."),
    FALLBACK("STANDARD VOICE (FALLBACK)", "Using SpeechRecognizer + sentence-by-sentence Android TTS fallback."),
    ERROR("LIVE CONNECTION ISSUE", "Live voice encountered an issue. Retry Live or use Standard Fallback.")
}

data class LiveToolConfirmationRequest(
    val id: String,
    val toolName: String,
    val summary: String,
    val args: Map<String, String>
)

data class LiveVoiceUiState(
    val status: LiveSessionStatus = LiveSessionStatus.DISCONNECTED,
    val activeModelId: String = LiveModelPolicy.DEFAULT_LIVE_MODEL,
    val activeVoiceName: String = LiveModelPolicy.DEFAULT_LIVE_VOICE,
    val isSessionConnected: Boolean = false,
    val isMicMuted: Boolean = false,
    val isUserSpeaking: Boolean = false,
    val isAssistantSpeaking: Boolean = false,
    val micRms: Float = 0f,
    val playbackRms: Float = 0f,
    val liveUserTranscript: String = "",
    val liveAssistantTranscript: String = "",
    val lastInterruptionCount: Int = 0,
    val sessionDurationSeconds: Long = 0L,
    val resumptionActive: Boolean = false,
    val statusNotice: String? = null,
    val errorMessage: String? = null,
    val isQuotaExceeded: Boolean = false,
    val pendingToolConfirmation: LiveToolConfirmationRequest? = null
)
