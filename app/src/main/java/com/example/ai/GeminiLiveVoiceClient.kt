package com.example.ai

import android.content.Context
import android.util.Log
import com.example.data.local.MemoryEntity
import com.example.voice.LiveAudioEngine
import com.example.voice.PcmAudioUtils
import com.example.voice.ReasoningFilter
import com.google.firebase.Firebase
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ContextWindowCompressionConfig
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerMessage
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveServerToolCallCancellation
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SessionResumptionConfig
import com.google.firebase.ai.type.SlidingWindow
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.activityDetectionConfig
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.realtimeInputConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiLiveVoiceClient"

object LiveTranscriptHelper {
    /**
     * Merges incremental Live API transcription chunks cleanly without awkward spacing
     * or duplicating exact cumulative re-emissions.
     */
    fun mergeFragment(existing: String, fragment: String): String {
        if (fragment.isEmpty()) return existing
        if (existing.isEmpty()) return fragment.trimStart()
        val trimmedExisting = existing.trimEnd()
        val trimmedFrag = fragment.trim()
        if (trimmedFrag.isEmpty()) return existing
        // Handle rare cumulative emissions vs incremental delta tokens
        if (trimmedFrag.startsWith(trimmedExisting, ignoreCase = false) && trimmedFrag.length >= trimmedExisting.length) {
            return trimmedFrag
        }
        val firstChar = fragment.first()
        val needsSpace = !existing.last().isWhitespace() &&
            !firstChar.isWhitespace() &&
            firstChar !in setOf('.', ',', '!', '?', ';', ':', ')', ']', '\'', '’')
        return if (needsSpace) "$existing $fragment" else "$existing$fragment"
    }
}

@OptIn(PublicPreviewAPI::class)
class GeminiLiveVoiceClient(
    context: Context,
    private val toolsBridge: LiveToolsBridge,
    private val onPersistTurn: suspend (userText: String, assistantText: String, modelId: String) -> Unit,
    private val onCancelPendingToolCalls: (List<String>) -> Unit = {}
) {
    private val appContext = context.applicationContext ?: context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val audioEngine = LiveAudioEngine(
        context = appContext,
        onAudioFocusLost = { transientLoss ->
            if (_uiState.value.isSessionConnected) {
                setMicMuted(true, notice = if (transientLoss) {
                    "Microphone paused automatically while another app or call is using audio."
                } else {
                    "Audio focus lost — microphone muted safely."
                })
            }
        }
    )

    private val _uiState = MutableStateFlow(LiveVoiceUiState())
    val uiState: StateFlow<LiveVoiceUiState> = _uiState.asStateFlow()

    @Volatile
    private var activeSession: LiveSession? = null

    @Volatile
    private var activeResumptionHandle: String? = null

    @Volatile
    private var activeModelId: String = LiveModelPolicy.DEFAULT_LIVE_MODEL

    @Volatile
    private var activeVoiceName: String = LiveModelPolicy.DEFAULT_LIVE_VOICE

    @Volatile
    private var activeMemories: List<MemoryEntity> = emptyList()

    @Volatile
    private var intentionalStop = false

    private var sessionJob: Job? = null
    private var timerJob: Job? = null
    private var rmsJob: Job? = null
    private var reconnectCount = 0

    private val userTurnBuffer = StringBuilder()
    private val assistantTurnBuffer = StringBuilder()
    private val assistantReasoningFilter = ReasoningFilter()
    private var userTurnPersisted = false
    private var currentPlaybackEpoch = 0L

    init {
        rmsJob = scope.launch {
            launch {
                audioEngine.micRms.collect { rms ->
                    if (_uiState.value.isSessionConnected) {
                        _uiState.update { state ->
                            state.copy(
                                micRms = rms,
                                isUserSpeaking = !state.isMicMuted && rms > 0.14f
                            )
                        }
                    }
                }
            }
            launch {
                audioEngine.playbackRms.collect { rms ->
                    if (_uiState.value.isSessionConnected) {
                        _uiState.update { it.copy(playbackRms = rms) }
                    }
                }
            }
            launch {
                audioEngine.isPlaybackActive.collect { playing ->
                    _uiState.update { state ->
                        if (!state.isSessionConnected) return@update state
                        val nextStatus = when {
                            playing -> LiveSessionStatus.SPEAKING
                            state.isMicMuted -> LiveSessionStatus.PAUSED
                            state.status == LiveSessionStatus.SPEAKING -> LiveSessionStatus.LISTENING
                            else -> state.status
                        }
                        state.copy(
                            isAssistantSpeaking = playing,
                            status = nextStatus
                        )
                    }
                }
            }
        }
    }

    fun startSession(
        modelId: String,
        voiceName: String,
        memories: List<MemoryEntity>,
        forceRefreshAppCheck: Boolean = false
    ) {
        if (!audioEngine.hasRecordAudioPermission()) {
            _uiState.update {
                it.copy(
                    status = LiveSessionStatus.ERROR,
                    errorMessage = "Microphone permission is required before starting a live voice session."
                )
            }
            return
        }

        val safeModel = LiveModelPolicy.getSafeFreeLiveModelId(modelId)
        val safeVoice = LiveModelPolicy.getSafeLiveVoiceName(voiceName)
        activeModelId = safeModel
        activeVoiceName = safeVoice
        activeMemories = memories
        activeResumptionHandle = null
        intentionalStop = false
        reconnectCount = 0
        resetTurnBuffers()

        sessionJob?.cancel()
        sessionJob = scope.launch {
            _uiState.update {
                it.copy(
                    status = LiveSessionStatus.CONNECTING,
                    activeModelId = safeModel,
                    activeVoiceName = safeVoice,
                    isSessionConnected = false,
                    isMicMuted = false,
                    liveUserTranscript = "",
                    liveAssistantTranscript = "",
                    sessionDurationSeconds = 0L,
                    resumptionActive = false,
                    statusNotice = null,
                    errorMessage = null,
                    isQuotaExceeded = false
                )
            }

            try {
                ensureAppCheckReady(forceRefresh = forceRefreshAppCheck)
                connectAndRunLoop(resumptionHandle = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini Live session failed to start", e)
                handleSessionFailure(e)
            }
        }
    }

    private suspend fun connectAndRunLoop(resumptionHandle: String?) {
        val model = buildLiveModel(
            modelId = activeModelId,
            voiceName = activeVoiceName,
            memories = activeMemories
        )

        val session = withTimeout(20_000L) {
            if (resumptionHandle.isNullOrBlank()) {
                model.connect(SessionResumptionConfig())
            } else {
                model.connect(SessionResumptionConfig(handle = resumptionHandle))
            }
        }
        activeSession = session
        currentPlaybackEpoch = audioEngine.currentPlaybackEpoch()

        startDurationTimer()
        startMicrophoneStreaming(session)

        _uiState.update {
            it.copy(
                status = if (it.isMicMuted) LiveSessionStatus.PAUSED else LiveSessionStatus.LISTENING,
                isSessionConnected = true,
                resumptionActive = resumptionHandle != null,
                statusNotice = if (resumptionHandle != null) "Session resumed seamlessly." else null,
                errorMessage = null
            )
        }

        try {
            session.receive().collect { message ->
                handleServerMessage(session, message)
            }
        } finally {
            try {
                if (!session.isClosed()) {
                    session.close()
                }
            } catch (_: Exception) {
            }
            if (activeSession === session) {
                activeSession = null
            }
        }

        // Handle unexpected drop cleanly with optional SessionResumption
        if (!intentionalStop && scope.isActive) {
            val savedHandle = activeResumptionHandle
            if (!savedHandle.isNullOrBlank() && reconnectCount < 2) {
                reconnectCount++
                Log.i(TAG, "Reconnecting Gemini Live session with resumption handle (attempt $reconnectCount)")
                _uiState.update {
                    it.copy(
                        status = LiveSessionStatus.CONNECTING,
                        statusNotice = "Reconnecting live voice session..."
                    )
                }
                delay(400L)
                connectAndRunLoop(savedHandle)
            } else {
                endSession(notice = "Live voice session closed by server.")
            }
        }
    }

    private fun startMicrophoneStreaming(session: LiveSession) {
        audioEngine.start(
            onMicPcmChunk = { pcmBytes, _ ->
                if (!intentionalStop && !session.isClosed() && !audioEngine.isMicMuted()) {
                    try {
                        session.sendAudioRealtime(
                            InlineData(pcmBytes, PcmAudioUtils.INPUT_MIME_TYPE)
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed sending realtime audio frame: ${e.localizedMessage}")
                    }
                }
            },
            onCaptureError = { err ->
                scope.launch {
                    handleSessionFailure(err)
                }
            }
        )
    }

    private suspend fun handleServerMessage(session: LiveSession, message: LiveServerMessage) {
        when (message) {
            is LiveSessionResumptionUpdate -> {
                val handle = message.newHandle
                if (message.resumable == true && !handle.isNullOrBlank()) {
                    activeResumptionHandle = handle
                    _uiState.update { it.copy(resumptionActive = true) }
                }
            }

            is LiveServerGoAway -> {
                Log.w(TAG, "Received LiveServerGoAway (timeLeft=${message.timeLeft})")
                val savedHandle = activeResumptionHandle
                if (!savedHandle.isNullOrBlank() && !intentionalStop) {
                    _uiState.update {
                        it.copy(statusNotice = "Refreshing 10-minute Live connection seamlessly...")
                    }
                    try {
                        session.resumeSession(SessionResumptionConfig(handle = savedHandle))
                    } catch (e: Exception) {
                        Log.w(TAG, "In-place session resumption fallback note: ${e.localizedMessage}")
                    }
                } else {
                    _uiState.update {
                        it.copy(statusNotice = "Connection approaching session window limit; tap End or Restart anytime.")
                    }
                }
            }

            is LiveServerToolCallCancellation -> {
                onCancelPendingToolCalls(message.functionIds)
            }

            is LiveServerToolCall -> {
                val calls = message.functionCalls
                if (calls.isNotEmpty()) {
                    scope.launch {
                        val responses = calls.map { call ->
                            toolsBridge.handleToolCall(call)
                        }
                        if (!session.isClosed()) {
                            try {
                                session.sendFunctionResponse(responses)
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed sending function response: ${e.localizedMessage}")
                            }
                        }
                    }
                }
            }

            is LiveServerContent -> {
                if (message.interrupted) {
                    handleBargeInInterruption()
                }

                val inText = message.inputTranscription?.text.orEmpty()
                if (inText.isNotEmpty()) {
                    val merged = LiveTranscriptHelper.mergeFragment(userTurnBuffer.toString(), inText)
                    userTurnBuffer.clear()
                    userTurnBuffer.append(merged)
                    _uiState.update {
                        it.copy(
                            liveUserTranscript = merged,
                            status = if (it.isAssistantSpeaking) it.status else LiveSessionStatus.THINKING
                        )
                    }
                }

                val outTrans = message.outputTranscription?.text.orEmpty()
                if (outTrans.isNotEmpty()) {
                    val filtered = assistantReasoningFilter.feed(outTrans)
                    if (filtered.isNotEmpty()) {
                        val merged = LiveTranscriptHelper.mergeFragment(assistantTurnBuffer.toString(), filtered)
                        assistantTurnBuffer.clear()
                        assistantTurnBuffer.append(merged)
                        _uiState.update { it.copy(liveAssistantTranscript = merged) }
                    }
                }

                val parts = message.content?.parts.orEmpty()
                var receivedAudioThisChunk = false
                for (part in parts) {
                    when (part) {
                        is InlineDataPart -> {
                            if (part.mimeType.startsWith("audio/pcm", ignoreCase = true) && part.inlineData.isNotEmpty()) {
                                receivedAudioThisChunk = true
                                audioEngine.enqueuePlayback(part.inlineData, epoch = currentPlaybackEpoch)
                            }
                        }
                        is TextPart -> {
                            if (!part.isThought && part.text.isNotBlank() && outTrans.isBlank()) {
                                val filtered = assistantReasoningFilter.feed(part.text)
                                if (filtered.isNotEmpty()) {
                                    val merged = LiveTranscriptHelper.mergeFragment(assistantTurnBuffer.toString(), filtered)
                                    assistantTurnBuffer.clear()
                                    assistantTurnBuffer.append(merged)
                                    _uiState.update { it.copy(liveAssistantTranscript = merged) }
                                }
                            }
                        }
                        else -> Unit
                    }
                }

                if (receivedAudioThisChunk) {
                    _uiState.update {
                        it.copy(
                            status = LiveSessionStatus.SPEAKING,
                            isAssistantSpeaking = true
                        )
                    }
                }

                if (message.turnComplete || message.generationComplete) {
                    val tail = assistantReasoningFilter.flush()
                    if (tail.isNotEmpty()) {
                        val merged = LiveTranscriptHelper.mergeFragment(assistantTurnBuffer.toString(), tail)
                        assistantTurnBuffer.clear()
                        assistantTurnBuffer.append(merged)
                    }
                    persistCompletedTurnIfReady()
                    _uiState.update { state ->
                        val nextStatus = when {
                            state.isAssistantSpeaking -> LiveSessionStatus.SPEAKING
                            state.isMicMuted -> LiveSessionStatus.PAUSED
                            else -> LiveSessionStatus.LISTENING
                        }
                        state.copy(status = nextStatus)
                    }
                }
            }
        }
    }

    private suspend fun handleBargeInInterruption() {
        currentPlaybackEpoch = audioEngine.interruptPlayback()
        val partialAssistant = assistantTurnBuffer.toString().trim()
        val partialUser = userTurnBuffer.toString().trim()
        if (partialUser.isNotBlank() || partialAssistant.isNotBlank()) {
            val savedAssistant = if (partialAssistant.isNotBlank()) "$partialAssistant [interrupted]" else ""
            if (partialUser.isNotBlank() || savedAssistant.isNotBlank()) {
                onPersistTurn(partialUser, savedAssistant, activeModelId)
            }
        }
        resetTurnBuffers()
        _uiState.update {
            it.copy(
                status = if (it.isMicMuted) LiveSessionStatus.PAUSED else LiveSessionStatus.INTERRUPTED,
                isAssistantSpeaking = false,
                playbackRms = 0f,
                lastInterruptionCount = it.lastInterruptionCount + 1,
                liveAssistantTranscript = ""
            )
        }
    }

    private suspend fun persistCompletedTurnIfReady() {
        val userText = userTurnBuffer.toString().trim()
        val assistantText = assistantTurnBuffer.toString().trim()
        if (userText.isBlank() && assistantText.isBlank()) return
        if (!userTurnPersisted || assistantText.isNotBlank()) {
            onPersistTurn(
                if (userTurnPersisted) "" else userText,
                assistantText,
                activeModelId
            )
            userTurnPersisted = true
        }
        if (assistantText.isNotBlank()) {
            resetTurnBuffers()
        }
    }

    fun interruptAssistantNow() {
        currentPlaybackEpoch = audioEngine.interruptPlayback()
        assistantTurnBuffer.clear()
        assistantReasoningFilter.flush()
        _uiState.update {
            it.copy(
                status = if (it.isMicMuted) LiveSessionStatus.PAUSED else LiveSessionStatus.INTERRUPTED,
                isAssistantSpeaking = false,
                playbackRms = 0f,
                lastInterruptionCount = it.lastInterruptionCount + 1,
                statusNotice = "Response interrupted."
            )
        }
    }

    fun setMicMuted(muted: Boolean, notice: String? = null) {
        audioEngine.setMicMuted(muted)
        _uiState.update { state ->
            if (!state.isSessionConnected) return@update state
            state.copy(
                isMicMuted = muted,
                micRms = if (muted) 0f else state.micRms,
                isUserSpeaking = if (muted) false else state.isUserSpeaking,
                status = when {
                    muted -> LiveSessionStatus.PAUSED
                    state.isAssistantSpeaking -> LiveSessionStatus.SPEAKING
                    else -> LiveSessionStatus.LISTENING
                },
                statusNotice = notice
            )
        }
    }

    fun sendTextContextHint(text: String) {
        val session = activeSession ?: return
        if (session.isClosed() || text.isBlank()) return
        scope.launch {
            try {
                session.send(text, turnComplete = true)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to send text context update: ${e.localizedMessage}")
            }
        }
    }

    fun endSession(notice: String? = null) {
        intentionalStop = true
        timerJob?.cancel()
        timerJob = null
        sessionJob?.cancel()
        sessionJob = null

        audioEngine.interruptPlayback()
        audioEngine.stop()

        val sessionToClose = activeSession
        activeSession = null
        if (sessionToClose != null) {
            scope.launch {
                try {
                    if (!sessionToClose.isClosed()) {
                        sessionToClose.close()
                    }
                } catch (_: Exception) {
                }
            }
        }

        resetTurnBuffers()
        _uiState.update {
            it.copy(
                status = LiveSessionStatus.DISCONNECTED,
                isSessionConnected = false,
                isMicMuted = false,
                isUserSpeaking = false,
                isAssistantSpeaking = false,
                micRms = 0f,
                playbackRms = 0f,
                resumptionActive = false,
                statusNotice = notice
            )
        }
    }

    fun switchToFallbackMode(reason: String? = null) {
        endSession(notice = reason)
        _uiState.update {
            it.copy(
                status = LiveSessionStatus.FALLBACK,
                statusNotice = reason ?: "Switched to Standard Voice Fallback mode."
            )
        }
    }

    fun clearError() {
        _uiState.update { state ->
            state.copy(
                errorMessage = null,
                isQuotaExceeded = false,
                status = if (state.status == LiveSessionStatus.ERROR) LiveSessionStatus.DISCONNECTED else state.status
            )
        }
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                if (_uiState.value.isSessionConnected) {
                    _uiState.update { it.copy(sessionDurationSeconds = it.sessionDurationSeconds + 1L) }
                }
            }
        }
    }

    private fun buildLiveModel(
        modelId: String,
        voiceName: String,
        memories: List<MemoryEntity>
    ): LiveGenerativeModel {
        val aiClient = Firebase.ai(backend = GenerativeBackend.googleAI())
        val config = liveGenerationConfig {
            responseModality = ResponseModality.AUDIO
            speechConfig = SpeechConfig(voice = Voice(voiceName))
            inputAudioTranscription = AudioTranscriptionConfig()
            outputAudioTranscription = AudioTranscriptionConfig()
            contextWindowCompression = ContextWindowCompressionConfig(
                triggerTokens = 32_000,
                slidingWindow = SlidingWindow(targetTokens = 16_000)
            )
            realtimeInputConfig = realtimeInputConfig {
                activityHandling = RealtimeInputConfig.ActivityHandling.INTERRUPT
                turnCoverage = RealtimeInputConfig.TurnCoverage.ONLY_ACTIVITY
                automaticActivityDetection = activityDetectionConfig {
                    startSensitivity = ActivityDetectionConfig.Sensitivity.HIGH
                    endSensitivity = ActivityDetectionConfig.Sensitivity.LOW
                    prefixPaddingMs = 120
                    silenceDurationMs = 550
                }
            }
        }

        return aiClient.liveModel(
            modelName = modelId,
            generationConfig = config,
            tools = toolsBridge.buildToolDeclarations(),
            systemInstruction = content { text(buildLiveSystemInstruction(memories)) }
        )
    }

    private fun buildLiveSystemInstruction(memories: List<MemoryEntity>): String {
        val memoryBlock = if (memories.isEmpty()) {
            "No saved personal memories yet."
        } else {
            memories.joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        }
        return """
            You are JARVIS, an original, refined, calm, British-inspired personal AI assistant running on the user's Android phone via a real-time Gemini Live voice session on a strict $0 Free-Tier policy.

            Voice & Personality Style:
            - Speak naturally in crisp, composed, sophisticated British English phrasing and cadence—confident, warm, attentive, never robotic, exaggerated, or theatrical.
            - Address the user naturally; an occasional understated "certainly", "right away", or "sir" is welcome only where it fits smoothly.
            - Optimize strictly for real-time spoken dialogue: keep normal answers concise (1 to 3 clear sentences) unless the user explicitly asks for a deep explanation.
            - NEVER read out Markdown characters, asterisks, raw URLs, file paths, or source code character-by-character. Summarize code conceptually and tell the user full files can be generated or inspected in the Dev/Projects tabs.
            - Never vocalize internal reasoning or `<think>` tags.
            - Respond seamlessly in whatever language the user speaks if they switch languages.
            - If interrupted mid-sentence, stop the previous train of thought immediately and address the user's newest request naturally.

            App Tools & Safety:
            - Use read-only tools when asked about the user's saved projects, files, tasks, memories, system status, or quick web research.
            - Mutating tools (creating or deleting tasks, memories, or projects) display a confirmation card on screen—never assume they succeeded until confirmed by the user.

            Active Local User Memories:
            $memoryBlock
        """.trimIndent()
    }

    private suspend fun ensureAppCheckReady(forceRefresh: Boolean) {
        when (val state = FirebaseBootstrap.ensureInitialized(appContext)) {
            is FirebaseInitState.Ready -> Unit
            is FirebaseInitState.ConfigurationError -> throw IllegalStateException(state.message)
            FirebaseInitState.Uninitialized -> throw IllegalStateException("Firebase initialization did not complete.")
        }
        val tokenResult = fetchAppCheckToken(forceRefresh = forceRefresh)
        tokenResult.getOrElse { err ->
            throw IllegalStateException(
                "App Check verification failed: ${err.localizedMessage ?: err.javaClass.simpleName}",
                err
            )
        }
    }

    private fun handleSessionFailure(e: Throwable) {
        audioEngine.interruptPlayback()
        audioEngine.stop()
        timerJob?.cancel()
        timerJob = null
        activeSession = null

        val rawMsg = e.localizedMessage ?: e.javaClass.simpleName
        val lower = rawMsg.lowercase()
        val isQuota = lower.contains("quota") || lower.contains("429") || lower.contains("resource_exhausted")
        val isAppCheck = lower.contains("app check") || lower.contains("403") || lower.contains("attestation")
        val isUnsupportedModel = lower.contains("not found") || lower.contains("unsupported") || lower.contains("not supported")

        val friendly = when {
            isQuota -> "Live API free-tier limit reached ($rawMsg). Switch to Standard Voice Fallback below or retry shortly ($0 budget preserved)."
            isAppCheck -> "Firebase App Check blocked Live API ($rawMsg). Register your debug token in Core → System → Firebase Console, or use Standard Voice Fallback."
            isUnsupportedModel -> "Selected Live model '$activeModelId' was rejected ($rawMsg). Try switching Live model in Voice Settings or use Standard Voice Fallback."
            else -> "Live voice connection unavailable ($rawMsg). You can retry Live or use Standard Voice Fallback."
        }

        _uiState.update {
            it.copy(
                status = LiveSessionStatus.ERROR,
                isSessionConnected = false,
                isMicMuted = false,
                isUserSpeaking = false,
                isAssistantSpeaking = false,
                micRms = 0f,
                playbackRms = 0f,
                errorMessage = friendly,
                isQuotaExceeded = isQuota
            )
        }
    }

    private fun resetTurnBuffers() {
        userTurnBuffer.clear()
        assistantTurnBuffer.clear()
        assistantReasoningFilter.flush()
        userTurnPersisted = false
    }

    fun release() {
        endSession()
        rmsJob?.cancel()
        rmsJob = null
    }
}
