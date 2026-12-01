package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiGenerationResult
import com.example.ai.AiRepository
import com.example.ai.GeminiLiveVoiceClient
import com.example.ai.GeneratedProjectSpec
import com.example.ai.LiveModelPolicy
import com.example.ai.LiveSessionStatus
import com.example.ai.LiveToolConfirmationRequest
import com.example.ai.LiveToolsBridge
import com.example.ai.LiveVoiceUiState
import com.example.ai.OrbState
import com.example.ai.SensitiveDataGuard
import com.example.data.local.AppDatabase
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JarvisPreferences
import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.ProjectWithFiles
import com.example.data.local.SettingsDataStore
import com.example.data.local.TaskEntity
import com.example.data.local.TaskWithSteps
import com.example.export.ExportResult
import com.example.export.HtmlPreviewSanitizer
import com.example.export.ZipExporter
import com.example.BuildConfig
import com.example.research.ResearchSource
import com.example.research.WebResearchRepository
import com.example.update.ApkDiagnosticReport
import com.example.update.ApkInstallEvent
import com.example.update.ApkPackageInstaller
import com.example.update.AppReleaseInfo
import com.example.update.AppUpdateChecker
import com.example.update.AppUpdateState
import java.io.File
import com.example.voice.JarvisVoiceManager
import com.example.voice.PiperModelState
import com.example.voice.PiperTtsEngine
import com.example.voice.PiperVoiceAvailability
import com.example.voice.PiperVoiceModelManager
import com.example.voice.ReasoningFilter
import com.example.voice.StreamingSentenceSplitter
import com.example.voice.VoiceOption
import com.example.voice.VoiceTurnMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SensitivePromptWarning(
    val originalPrompt: String,
    val reasons: List<String>,
    val fromVoice: Boolean
)

data class StorageStats(
    val projectCount: Int = 0,
    val fileCount: Int = 0,
    val memoryCount: Int = 0,
    val taskCount: Int = 0,
    val messageCount: Int = 0,
    val estimatedKb: Long = 0L
)

class JarvisViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getInstance(application)
    private val settingsDataStore = SettingsDataStore(application)
    private val repository = JarvisRepository(
        projectDao = db.projectDao(),
        taskDao = db.taskDao(),
        memoryDao = db.memoryDao(),
        chatDao = db.chatDao(),
        settingsDataStore = settingsDataStore
    )
    private val aiRepository = AiRepository(application.applicationContext)
    private val researchRepository = WebResearchRepository()
    private val updateChecker = AppUpdateChecker()
    private val apkInstaller = ApkPackageInstaller(application)

    // Offline J.A.R.V.I.S. voice (Piper ONNX). The ~63 MB model is downloaded on demand into
    // filesDir/voices/jarvis; nothing model-sized is bundled in the APK.
    val piperModels = PiperVoiceModelManager(application)
    val piperTts = PiperTtsEngine(application)
    private var piperDownloadJob: Job? = null

    val voiceManager = JarvisVoiceManager(application.applicationContext, piperTts)
    val piperModelState: StateFlow<PiperModelState> = piperModels.state
    val piperReady: StateFlow<Boolean> = piperTts.isReady
    val piperError: StateFlow<String?> = piperTts.lastError
    val firebaseInitState: StateFlow<com.example.ai.FirebaseInitState> = com.example.ai.FirebaseBootstrap.state
    val appCheckDebugToken: StateFlow<String?> = com.example.ai.AppCheckState.debugToken

    private val _pendingLiveToolConfirmation = MutableStateFlow<LiveToolConfirmationRequest?>(null)
    val pendingLiveToolConfirmation: StateFlow<LiveToolConfirmationRequest?> = _pendingLiveToolConfirmation.asStateFlow()

    private val liveToolsBridge = LiveToolsBridge(
        repository = repository,
        researchRepository = researchRepository,
        systemStatusProvider = {
            val prefs = preferences.first()
            mapOf(
                "online" to isNetworkAvailable().toString(),
                "billingMode" to "$0 Free Tier Only",
                "chatModel" to prefs.selectedModelId,
                "liveVoiceModel" to prefs.liveModelId,
                "liveVoicePersona" to prefs.liveVoiceName,
                "firebaseState" to firebaseInitState.value.javaClass.simpleName
            )
        },
        onRequestConfirmation = { req ->
            _pendingLiveToolConfirmation.value = req
        }
    )

    private val liveVoiceClient = GeminiLiveVoiceClient(
        context = application.applicationContext,
        toolsBridge = liveToolsBridge,
        onPersistTurn = { userText, assistantText, modelId ->
            val now = System.currentTimeMillis()
            if (userText.isNotBlank()) {
                repository.insertChatMessage(
                    ChatMessageEntity(
                        role = "user",
                        content = userText,
                        modelUsed = modelId,
                        timestamp = now
                    )
                )
            }
            if (assistantText.isNotBlank()) {
                repository.insertChatMessage(
                    ChatMessageEntity(
                        role = "model",
                        content = assistantText,
                        modelUsed = modelId,
                        timestamp = now + 1L
                    )
                )
            }
        },
        onCancelPendingToolCalls = { cancelledIds ->
            val current = _pendingLiveToolConfirmation.value
            if (current != null && current.id in cancelledIds) {
                _pendingLiveToolConfirmation.value = null
            }
        }
    )

    val liveVoiceState: StateFlow<LiveVoiceUiState> = liveVoiceClient.uiState

    init {
        com.example.ai.getAppCheckDebugToken(application)
        updateChecker.let { AppUpdateChecker.cleanupPendingApks(application) }
        // Keep the TTS routing and the persisted model state in sync with what is on disk.
        viewModelScope.launch {
            repository.preferences.collect { prefs ->
                voiceManager.usePiperVoice = prefs.usePiperVoice
                val installed = piperModels.isInstalled()
                if (prefs.piperModelDownloaded != installed) {
                    repository.setPiperModelStatus(installed, piperModels.bytesOnDisk())
                }
            }
        }
        viewModelScope.launch {
            val prefs = repository.preferences.first()
            val effectiveRepo = prefs.updateRepoSlug.ifBlank { BuildConfig.GITHUB_REPO }
            if (prefs.autoCheckUpdates && effectiveRepo.isNotBlank() && isNetworkAvailable()) {
                val state = updateChecker.checkForUpdate(effectiveRepo)
                if (state !is AppUpdateState.Error) {
                    _updateState.value = state
                    if (state is AppUpdateState.UpdateAvailable) {
                        lastCheckedAvailable = state
                        _showUpdateDialog.value = true
                    }
                }
            }
        }
    }

    val chatMessages: StateFlow<List<ChatMessageEntity>> = repository.chatMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val projects: StateFlow<List<ProjectWithFiles>> = repository.allProjectsWithFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allFiles: StateFlow<List<ProjectFileEntity>> = repository.allFiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<TaskWithSteps>> = repository.allTasksWithSteps
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntity>> = repository.allMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<JarvisPreferences> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), JarvisPreferences())

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val rmsLevel: StateFlow<Float> = combine(
        voiceManager.rmsLevel,
        liveVoiceState
    ) { legacyRms, live ->
        when {
            live.isSessionConnected && live.isAssistantSpeaking -> live.playbackRms
            live.isSessionConnected && !live.isMicMuted -> live.micRms
            else -> legacyRms
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0f)
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val voiceError: StateFlow<String?> = voiceManager.voiceError
    val availableVoices: StateFlow<List<VoiceOption>> = voiceManager.availableVoices
    val isRecognitionAvailable: StateFlow<Boolean> = voiceManager.isRecognitionAvailable
    val ttsReady: StateFlow<Boolean> = voiceManager.ttsReady

    private val _lastVoiceMetrics = MutableStateFlow<VoiceTurnMetrics?>(null)
    val lastVoiceMetrics: StateFlow<VoiceTurnMetrics?> = _lastVoiceMetrics.asStateFlow()

    private val _updateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val updateState: StateFlow<AppUpdateState> = _updateState.asStateFlow()

    private val _updateDiagnostics = MutableStateFlow<ApkDiagnosticReport?>(null)
    val updateDiagnostics: StateFlow<ApkDiagnosticReport?> = _updateDiagnostics.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    private val _isWorking = MutableStateFlow(false)
    val isWorking: StateFlow<Boolean> = _isWorking.asStateFlow()

    private val _devStageLabel = MutableStateFlow("")
    val devStageLabel: StateFlow<String> = _devStageLabel.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _lastQuotaExceeded = MutableStateFlow(false)
    val lastQuotaExceeded: StateFlow<Boolean> = _lastQuotaExceeded.asStateFlow()

    private val _lastPromptForRetry = MutableStateFlow<String?>(null)

    private val _pendingSensitiveWarning = MutableStateFlow<SensitivePromptWarning?>(null)
    val pendingSensitiveWarning: StateFlow<SensitivePromptWarning?> = _pendingSensitiveWarning.asStateFlow()

    private val _selectedProjectId = MutableStateFlow<Long?>(null)
    val selectedProjectId: StateFlow<Long?> = _selectedProjectId.asStateFlow()

    private val _latestGeneratedProjectId = MutableStateFlow<Long?>(null)
    val latestGeneratedProjectId: StateFlow<Long?> = _latestGeneratedProjectId.asStateFlow()

    private val _previewHtmlContent = MutableStateFlow<Pair<String, String>?>(null)
    val previewHtmlContent: StateFlow<Pair<String, String>?> = _previewHtmlContent.asStateFlow()

    private val _exportResult = MutableStateFlow<ExportResult?>(null)
    val exportResult: StateFlow<ExportResult?> = _exportResult.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    // Research State
    private val _isResearching = MutableStateFlow(false)
    val isResearching: StateFlow<Boolean> = _isResearching.asStateFlow()

    private val _researchSources = MutableStateFlow<List<ResearchSource>>(emptyList())
    val researchSources: StateFlow<List<ResearchSource>> = _researchSources.asStateFlow()

    private val _researchReport = MutableStateFlow("")
    val researchReport: StateFlow<String> = _researchReport.asStateFlow()

    private val _researchWarnings = MutableStateFlow<List<String>>(emptyList())
    val researchWarnings: StateFlow<List<String>> = _researchWarnings.asStateFlow()

    private val _lastResearchQuery = MutableStateFlow("")
    val lastResearchQuery: StateFlow<String> = _lastResearchQuery.asStateFlow()

    val orbState: StateFlow<OrbState> = combine(
        isListening,
        isSpeaking,
        _isWorking,
        _isThinking,
        _lastError,
        liveVoiceState
    ) { values ->
        val listening = values[0] as Boolean
        val speaking = values[1] as Boolean
        val working = values[2] as Boolean
        val thinking = values[3] as Boolean
        val err = values[4] as String?
        val live = values[5] as LiveVoiceUiState
        when {
            live.status == LiveSessionStatus.CONNECTING -> OrbState.THINKING
            live.isSessionConnected && (live.isAssistantSpeaking || live.status == LiveSessionStatus.SPEAKING) -> OrbState.SPEAKING
            live.isSessionConnected && live.status == LiveSessionStatus.THINKING -> OrbState.THINKING
            live.isSessionConnected && (live.status == LiveSessionStatus.LISTENING || live.status == LiveSessionStatus.INTERRUPTED) -> OrbState.LISTENING
            live.isSessionConnected && live.status == LiveSessionStatus.PAUSED -> OrbState.IDLE
            listening -> OrbState.LISTENING
            working -> OrbState.WORKING
            thinking -> OrbState.THINKING
            speaking -> OrbState.SPEAKING
            err != null || live.status == LiveSessionStatus.ERROR -> OrbState.ERROR
            else -> OrbState.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OrbState.IDLE)

    val storageStats: StateFlow<StorageStats> = combine(
        projects,
        allFiles,
        memories,
        tasks,
        chatMessages
    ) { projList, fileList, memList, taskList, msgList ->
        val totalChars = fileList.sumOf { it.content.length.toLong() } +
            memList.sumOf { (it.title.length + it.content.length).toLong() } +
            msgList.sumOf { it.content.length.toLong() }
        StorageStats(
            projectCount = projList.size,
            fileCount = fileList.size,
            memoryCount = memList.size,
            taskCount = taskList.size,
            messageCount = msgList.size,
            estimatedKb = (totalChars / 1024L).coerceAtLeast(if (totalChars > 0) 1L else 0L)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats())

    private var chatJob: Job? = null
    private var devJob: Job? = null
    private var taskJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var lastCheckedAvailable: AppUpdateState.UpdateAvailable? = null
    private var installResultWatchdog: Job? = null

    fun isNetworkAvailable(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun sendChatMessage(
        rawPrompt: String,
        speakReply: Boolean = false,
        bypassSensitiveCheck: Boolean = false,
        forceRefreshAppCheck: Boolean = false
    ) {
        val trimmed = rawPrompt.trim()
        if (trimmed.isBlank()) return

        if (!bypassSensitiveCheck) {
            val scan = SensitiveDataGuard.scan(trimmed)
            if (scan.hasSensitiveData) {
                _pendingSensitiveWarning.value = SensitivePromptWarning(
                    originalPrompt = trimmed,
                    reasons = scan.matchedReasons,
                    fromVoice = speakReply
                )
                return
            }
        }

        _pendingSensitiveWarning.value = null
        _lastError.value = null
        _lastQuotaExceeded.value = false
        _lastPromptForRetry.value = trimmed

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            _isThinking.value = true
            val prefs = preferences.first()
            val historySnapshot = repository.getChatSnapshot()
            val enabledMemories = repository.getEnabledMemories()

            val userTs = System.currentTimeMillis()
            repository.insertChatMessage(
                ChatMessageEntity(
                    role = "user",
                    content = trimmed,
                    modelUsed = prefs.selectedModelId,
                    timestamp = userTs
                )
            )

            val modelTs = userTs + 1L
            val modelMsgId = repository.insertChatMessage(
                ChatMessageEntity(
                    role = "model",
                    content = "",
                    modelUsed = prefs.selectedModelId,
                    timestamp = modelTs
                )
            )

            val shouldStreamSpeak = speakReply && prefs.autoSpeakInVoiceMode
            val reasoningFilter = ReasoningFilter()
            val sentenceSplitter = StreamingSentenceSplitter()
            val turnStartNanos = System.nanoTime()
            var firstWordSeconds: Double? = null
            var speakStartSeconds: Double? = null
            var spokenAnySentence = false

            if (shouldStreamSpeak) {
                voiceManager.beginStreamingSpeech(
                    onAllFinished = if (prefs.handsFreeVoiceLoop) {
                        {
                            if (!_isThinking.value && !_isWorking.value && preferences.value.handsFreeVoiceLoop) {
                                startVoiceConversation()
                            }
                        }
                    } else {
                        null
                    }
                )
            }

            fun enqueueSpeakableSentence(sentence: String) {
                if (!shouldStreamSpeak || sentence.isBlank()) return
                val didSpeak = voiceManager.speakStreamingSentence(
                    sentence = sentence,
                    isFirstSentence = !spokenAnySentence,
                    rate = prefs.speechRate,
                    pitch = prefs.speechPitch,
                    preferredVoiceName = prefs.preferredVoiceName,
                    followSpeechLanguage = prefs.followSpeechLanguage
                )
                if (didSpeak && !spokenAnySentence) {
                    spokenAnySentence = true
                    speakStartSeconds = (System.nanoTime() - turnStartNanos) / 1_000_000_000.0
                }
            }

            val buffer = StringBuilder()
            try {
                aiRepository.streamChatReply(
                    history = historySnapshot,
                    userPrompt = trimmed,
                    memories = enabledMemories,
                    modelId = prefs.selectedModelId,
                    forceRefreshAppCheck = forceRefreshAppCheck
                ).collect { rawChunk ->
                    val visibleChunk = reasoningFilter.feed(rawChunk)
                    if (visibleChunk.isNotEmpty()) {
                        if (firstWordSeconds == null) {
                            firstWordSeconds = (System.nanoTime() - turnStartNanos) / 1_000_000_000.0
                        }
                        buffer.append(visibleChunk)
                        repository.updateChatMessage(
                            ChatMessageEntity(
                                id = modelMsgId,
                                role = "model",
                                content = buffer.toString(),
                                modelUsed = prefs.selectedModelId,
                                timestamp = modelTs
                            )
                        )
                        if (shouldStreamSpeak) {
                            sentenceSplitter.feed(visibleChunk).forEach { sentence ->
                                enqueueSpeakableSentence(sentence)
                            }
                        }
                    }
                }

                val flushedVisible = reasoningFilter.flush()
                if (flushedVisible.isNotEmpty()) {
                    if (firstWordSeconds == null) {
                        firstWordSeconds = (System.nanoTime() - turnStartNanos) / 1_000_000_000.0
                    }
                    buffer.append(flushedVisible)
                    if (shouldStreamSpeak) {
                        sentenceSplitter.feed(flushedVisible).forEach { sentence ->
                            enqueueSpeakableSentence(sentence)
                        }
                    }
                }

                val finalReply = buffer.toString().trim().ifBlank {
                    "I received an empty response. Please try phrasing your request again."
                }
                repository.updateChatMessage(
                    ChatMessageEntity(
                        id = modelMsgId,
                        role = "model",
                        content = finalReply,
                        modelUsed = prefs.selectedModelId,
                        timestamp = modelTs
                    )
                )

                if (shouldStreamSpeak) {
                    val tailSentence = sentenceSplitter.flush()
                    if (tailSentence.isNotEmpty()) {
                        enqueueSpeakableSentence(tailSentence)
                    } else if (!spokenAnySentence && buffer.isBlank()) {
                        enqueueSpeakableSentence(finalReply)
                    }
                    voiceManager.finishStreamingSpeech(triggerCompletionIfIdle = spokenAnySentence)
                }

                if (speakReply) {
                    val totalSeconds = (System.nanoTime() - turnStartNanos) / 1_000_000_000.0
                    _lastVoiceMetrics.value = VoiceTurnMetrics(
                        modelId = prefs.selectedModelId,
                        firstWordSeconds = firstWordSeconds ?: totalSeconds,
                        totalThinkSeconds = totalSeconds,
                        speakStartSeconds = speakStartSeconds,
                        responseChars = finalReply.length,
                        hiddenThoughtChars = reasoningFilter.hiddenChars
                    )
                }
            } catch (e: TimeoutCancellationException) {
                if (shouldStreamSpeak) voiceManager.stopSpeaking()
                val err = aiRepository.classifyException(e)
                _lastError.value = err.message
                _lastQuotaExceeded.value = err.isQuotaExceeded
                val preserved = if (buffer.isNotBlank()) {
                    "${buffer}\n\n[Timed out: ${err.message}]"
                } else {
                    err.message
                }
                repository.updateChatMessage(
                    ChatMessageEntity(
                        id = modelMsgId,
                        role = "model",
                        content = preserved,
                        modelUsed = prefs.selectedModelId,
                        isError = true,
                        timestamp = modelTs
                    )
                )
            } catch (e: CancellationException) {
                if (shouldStreamSpeak) voiceManager.stopSpeaking()
                if (buffer.isBlank()) {
                    repository.updateChatMessage(
                        ChatMessageEntity(
                            id = modelMsgId,
                            role = "model",
                            content = "[Cancelled by user]",
                            modelUsed = prefs.selectedModelId,
                            isError = true,
                            timestamp = modelTs
                        )
                    )
                }
                throw e
            } catch (e: Exception) {
                if (shouldStreamSpeak) voiceManager.stopSpeaking()
                val err = aiRepository.classifyException(e)
                _lastError.value = err.message
                _lastQuotaExceeded.value = err.isQuotaExceeded
                val preserved = if (buffer.isNotBlank()) {
                    "${buffer}\n\n[Interrupted: ${err.message}]"
                } else {
                    err.message
                }
                repository.updateChatMessage(
                    ChatMessageEntity(
                        id = modelMsgId,
                        role = "model",
                        content = preserved,
                        modelUsed = prefs.selectedModelId,
                        isError = true,
                        timestamp = modelTs
                    )
                )
            } finally {
                _isThinking.value = false
            }
        }
    }

    fun resolveSensitiveWarning(redact: Boolean) {
        val warning = _pendingSensitiveWarning.value ?: return
        _pendingSensitiveWarning.value = null
        val prompt = if (redact) SensitiveDataGuard.redact(warning.originalPrompt) else warning.originalPrompt
        sendChatMessage(prompt, speakReply = warning.fromVoice, bypassSensitiveCheck = true)
    }

    fun dismissSensitiveWarning() {
        _pendingSensitiveWarning.value = null
    }

    fun retryLastChat() {
        val prompt = _lastPromptForRetry.value ?: return
        val wasAppCheck = _lastError.value?.contains("App Check", ignoreCase = true) == true
        sendChatMessage(
            rawPrompt = prompt,
            speakReply = false,
            bypassSensitiveCheck = true,
            forceRefreshAppCheck = wasAppCheck
        )
    }

    fun stopActiveAiOperation() {
        chatJob?.cancel()
        devJob?.cancel()
        taskJob?.cancel()
        _isThinking.value = false
        _isWorking.value = false
        _devStageLabel.value = ""
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repository.clearChatHistory()
            _lastError.value = null
            _lastQuotaExceeded.value = false
        }
    }

    // Gemini Live Bidirectional Voice Controls
    fun startLiveVoiceSession(forceRefreshAppCheck: Boolean = false) {
        _lastError.value = null
        if (chatJob?.isActive == true) {
            chatJob?.cancel()
            _isThinking.value = false
        }
        voiceManager.stopListening()
        voiceManager.stopSpeaking()

        viewModelScope.launch {
            val prefs = preferences.first()
            val memoriesSnapshot = repository.getEnabledMemories()
            liveVoiceClient.startSession(
                modelId = prefs.liveModelId,
                voiceName = prefs.liveVoiceName,
                memories = memoriesSnapshot,
                forceRefreshAppCheck = forceRefreshAppCheck
            )
        }
    }

    fun toggleLiveMicMute() {
        val current = liveVoiceState.value
        if (!current.isSessionConnected) return
        liveVoiceClient.setMicMuted(!current.isMicMuted)
    }

    fun interruptLiveVoice() {
        if (liveVoiceState.value.isSessionConnected) {
            liveVoiceClient.interruptAssistantNow()
        } else {
            voiceManager.stopSpeaking()
        }
    }

    fun endLiveVoiceSession() {
        _pendingLiveToolConfirmation.value = null
        liveVoiceClient.endSession()
    }

    fun switchToStandardVoiceFallback(reason: String? = null) {
        liveVoiceClient.switchToFallbackMode(reason)
        viewModelScope.launch { repository.setUseLiveVoiceMode(false) }
    }

    fun switchToLiveVoiceMode() {
        voiceManager.stopListening()
        voiceManager.stopSpeaking()
        liveVoiceClient.clearError()
        viewModelScope.launch { repository.setUseLiveVoiceMode(true) }
    }

    fun clearLiveVoiceError() {
        liveVoiceClient.clearError()
    }

    fun approvePendingLiveTool() {
        val req = _pendingLiveToolConfirmation.value ?: return
        _pendingLiveToolConfirmation.value = null
        viewModelScope.launch {
            val outcome = liveToolsBridge.executeConfirmedAction(req)
            _statusBanner.value = outcome
            liveVoiceClient.sendTextContextHint("User confirmed and completed action: $outcome Acknowledge briefly.")
        }
    }

    fun dismissPendingLiveTool() {
        val req = _pendingLiveToolConfirmation.value ?: return
        _pendingLiveToolConfirmation.value = null
        liveVoiceClient.sendTextContextHint("User declined '${req.summary}'. Acknowledge briefly and proceed.")
    }

    fun onAppBackgrounded() {
        val live = liveVoiceState.value
        if (live.isSessionConnected && !live.isMicMuted) {
            liveVoiceClient.setMicMuted(
                muted = true,
                notice = "Microphone paused automatically while Jarvis Mobile is in the background."
            )
        }
        voiceManager.stopListening()
    }

    // Legacy Voice Controls (Fallback: SpeechRecognizer + Streaming Text + Android TTS)
    fun startVoiceConversation() {
        _lastError.value = null
        if (liveVoiceState.value.isSessionConnected) {
            liveVoiceClient.endSession()
        }
        if (chatJob?.isActive == true) {
            chatJob?.cancel()
            _isThinking.value = false
        }
        voiceManager.stopSpeaking()
        voiceManager.startListening(speechLocaleTag = preferences.value.speechLocaleTag) { transcript ->
            sendChatMessage(transcript, speakReply = true)
        }
    }

    fun stopVoiceListening() = voiceManager.stopListening()
    fun interruptSpeech() = voiceManager.stopSpeaking()

    // Offline J.A.R.V.I.S. voice (Piper ONNX) controls
    fun downloadJarvisVoice() {
        if (piperDownloadJob?.isActive == true) return
        piperDownloadJob = viewModelScope.launch {
            val replacing = piperModels.isInstalled()
            val result = piperModels.download(force = replacing)
            val installed = piperModels.isInstalled()
            repository.setPiperModelStatus(installed, piperModels.bytesOnDisk())
            if (installed) {
                piperTts.resetLoadFailure()
                withContext(Dispatchers.Default) { piperTts.initialize() }
                val mb = String.format(java.util.Locale.US, "%.1f", piperModels.bytesOnDisk() / (1024.0 * 1024.0))
                _statusBanner.value = if (replacing) {
                    "J.A.R.V.I.S. voice model updated ($mb MB on disk)."
                } else {
                    "J.A.R.V.I.S. offline voice downloaded ($mb MB). Piper is now the selected TTS engine."
                }
                repository.setTtsEngine(PiperVoiceAvailability.ENGINE_PIPER)
            } else {
                _lastError.value = result.exceptionOrNull()?.localizedMessage
                    ?: "J.A.R.V.I.S. voice download failed. Android system TTS stays active."
            }
        }
    }

    fun deleteJarvisVoice() {
        piperDownloadJob?.cancel()
        piperDownloadJob = null
        voiceManager.stopSpeaking()
        val removed = piperModels.delete()
        piperTts.unload()
        viewModelScope.launch {
            repository.setPiperModelStatus(false, 0L)
            repository.setTtsEngine(PiperVoiceAvailability.ENGINE_ANDROID)
        }
        val mb = String.format(java.util.Locale.US, "%.1f", removed / (1024.0 * 1024.0))
        _statusBanner.value = "J.A.R.V.I.S. voice model deleted ($mb MB freed). Android TTS stays active."
    }

    fun testJarvisVoice() {
        if (!piperModels.isInstalled()) {
            _lastError.value = "Download the J.A.R.V.I.S. voice model first."
            return
        }
        piperTts.resetLoadFailure()
        piperTts.warmUp()
        speakText("Systems online. J.A.R.V.I.S. offline voice synthesis is operational.")
    }

    fun setTtsEngine(engine: String) {
        viewModelScope.launch { repository.setTtsEngine(engine) }
    }

    /** Voice screen: J.A.R.V.I.S. Voice (Offline Piper) instead of Gemini Live. */
    fun startOfflineJarvisVoiceMode() {
        voiceManager.stopSpeaking()
        liveVoiceClient.endSession()
        viewModelScope.launch {
            repository.setUseLiveVoiceMode(false)
            if (piperModels.isInstalled()) {
                piperTts.resetLoadFailure()
                repository.setTtsEngine(PiperVoiceAvailability.ENGINE_PIPER)
            }
        }
    }

    fun speakText(text: String) {
        viewModelScope.launch {
            val prefs = preferences.first()
            voiceManager.speak(
                text = text,
                rate = prefs.speechRate,
                pitch = prefs.speechPitch,
                preferredVoiceName = prefs.preferredVoiceName,
                followSpeechLanguage = prefs.followSpeechLanguage
            )
        }
    }

    // AI Software Developer
    fun buildSoftwareProject(prompt: String, language: String) {
        val trimmed = prompt.trim()
        if (trimmed.isBlank()) return

        if (SensitiveDataGuard.scan(trimmed).hasSensitiveData) {
            _lastError.value = "Sensitive credential pattern detected in project prompt. Please remove secrets before generating code."
            return
        }

        devJob?.cancel()
        devJob = viewModelScope.launch {
            _isWorking.value = true
            _lastError.value = null
            _lastQuotaExceeded.value = false
            _devStageLabel.value = "Step 1/4: Analyzing requirements & designing architecture..."

            val prefs = preferences.first()
            val memoriesSnapshot = repository.getEnabledMemories()

            val taskId = repository.createTaskWithSteps(
                task = TaskEntity(
                    title = "Build $language: ${trimmed.take(40)}",
                    prompt = trimmed,
                    status = "RUNNING"
                ),
                stepDescriptions = listOf(
                    "Understand requirements & target stack ($language)",
                    "Design folder structure & architecture plan",
                    "Generate source files, dependencies, and README.md",
                    "Save project to local library for inspection & ZIP export"
                )
            )

            try {
                _devStageLabel.value = "Step 2/4: Generating architecture, code files & documentation..."
                when (val result = aiRepository.generateProject(trimmed, language, memoriesSnapshot, prefs.selectedModelId)) {
                    is AiGenerationResult.Success -> {
                        _devStageLabel.value = "Step 3/4: Saving files to local Project Library..."
                        val savedId = persistGeneratedProject(result.data)
                        _latestGeneratedProjectId.value = savedId
                        _selectedProjectId.value = savedId
                        _devStageLabel.value = "Step 4/4: Complete! Project saved locally."

                        val completedTask = repository.getTaskWithSteps(taskId)
                        if (completedTask != null) {
                            repository.markAllTaskStepsCompleted(completedTask.steps)
                            repository.updateTask(
                                completedTask.task.copy(
                                    status = "COMPLETED",
                                    resultSummary = "Created ${result.data.projectName} with ${result.data.files.size} files."
                                )
                            )
                        }
                        _statusBanner.value = "Project '${result.data.projectName}' saved (${result.data.files.size} files)."
                    }

                    is AiGenerationResult.Error -> {
                        _lastError.value = result.message
                        _lastQuotaExceeded.value = result.isQuotaExceeded
                        _devStageLabel.value = ""
                        val failedTask = repository.getTaskWithSteps(taskId)
                        if (failedTask != null) {
                            repository.updateTask(
                                failedTask.task.copy(
                                    status = "FAILED",
                                    errorMessage = result.message
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                val cancelledTask = repository.getTaskWithSteps(taskId)
                if (cancelledTask != null) {
                    repository.updateTask(cancelledTask.task.copy(status = "CANCELLED"))
                }
                throw e
            } finally {
                _isWorking.value = false
            }
        }
    }

    private suspend fun persistGeneratedProject(spec: GeneratedProjectSpec): Long {
        val projectEntity = ProjectEntity(
            name = spec.projectName,
            language = spec.language,
            summary = spec.summary,
            architecturePlan = spec.architecturePlan,
            dependenciesText = spec.dependencies.joinToString("\n"),
            runInstructions = spec.runInstructions,
            requiresDesktopToRun = spec.requiresDesktopToRun,
            readmeMarkdown = spec.readmeMarkdown
        )
        val fileEntities = spec.files.map { f ->
            ProjectFileEntity(
                projectId = 0,
                path = f.path,
                content = f.content,
                description = f.description
            )
        }.toMutableList()

        if (fileEntities.none { it.path.equals("README.md", ignoreCase = true) } && spec.readmeMarkdown.isNotBlank()) {
            fileEntities.add(
                ProjectFileEntity(
                    projectId = 0,
                    path = "README.md",
                    content = spec.readmeMarkdown,
                    description = "Project documentation & run guide"
                )
            )
        }
        return repository.createProjectWithFiles(projectEntity, fileEntities)
    }

    fun createBlankProject(name: String, language: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createProjectWithFiles(
                project = ProjectEntity(
                    name = name.trim(),
                    language = language,
                    summary = "Custom user project created on device.",
                    architecturePlan = "Root folder with starter file.",
                    dependenciesText = "None",
                    runInstructions = "Edit files directly in Files viewer and export ZIP.",
                    requiresDesktopToRun = language !in listOf("HTML", "CSS", "JavaScript"),
                    readmeMarkdown = "# ${name.trim()}\n\nCreated with Jarvis Mobile."
                ),
                files = listOf(
                    ProjectFileEntity(
                        projectId = 0,
                        path = "README.md",
                        content = "# ${name.trim()}\n\nLanguage: $language\n",
                        description = "Documentation"
                    )
                )
            )
            _selectedProjectId.value = id
            _statusBanner.value = "Created project '${name.trim()}'"
        }
    }

    fun createPwaCloudflareKitProject() {
        viewModelScope.launch {
            val spec = ZipExporter.buildPwaCloudflareDeploymentKit()
            val id = persistGeneratedProject(spec)
            _selectedProjectId.value = id
            _latestGeneratedProjectId.value = id
            _statusBanner.value = "Generated 'Jarvis PWA Cloudflare Kit' in Projects! Open it to export ZIP."
        }
    }

    fun selectProject(projectId: Long?) {
        _selectedProjectId.value = projectId
    }

    fun updateFileContent(file: ProjectFileEntity, newContent: String) {
        viewModelScope.launch {
            repository.updateFileContent(file, newContent)
            _statusBanner.value = "Saved ${file.path}"
        }
    }

    fun addFileToProject(projectId: Long, path: String, content: String) {
        val cleanPath = path.trim().trimStart('/')
        if (cleanPath.isBlank()) return
        viewModelScope.launch {
            repository.saveFile(
                ProjectFileEntity(
                    projectId = projectId,
                    path = cleanPath,
                    content = content,
                    description = "User created file"
                )
            )
            _statusBanner.value = "Added $cleanPath"
        }
    }

    fun deleteFile(fileId: Long) {
        viewModelScope.launch {
            repository.deleteFile(fileId)
        }
    }

    fun deleteProject(projectId: Long) {
        viewModelScope.launch {
            if (_selectedProjectId.value == projectId) _selectedProjectId.value = null
            repository.deleteProject(projectId)
            _statusBanner.value = "Project deleted from local storage"
        }
    }

    fun openHtmlPreview(project: ProjectWithFiles) {
        val html = HtmlPreviewSanitizer.buildSandboxedHtml(project.files)
        if (html == null) {
            _statusBanner.value = "No .html entry file found in this project to preview."
        } else {
            _previewHtmlContent.value = project.project.name to html
        }
    }

    fun closeHtmlPreview() {
        _previewHtmlContent.value = null
    }

    fun exportProjectZip(project: ProjectWithFiles) {
        viewModelScope.launch {
            val result = ZipExporter.exportProjectZip(getApplication(), project)
            _exportResult.value = result
            _statusBanner.value = result.message
        }
    }

    fun exportWorkspaceBackup() {
        viewModelScope.launch {
            val result = ZipExporter.exportWorkspaceBackup(
                context = getApplication(),
                projects = repository.getAllProjectsSnapshot(),
                memories = repository.getEnabledMemories(),
                tasks = tasks.value
            )
            _exportResult.value = result
            _statusBanner.value = result.message
        }
    }

    fun clearExportResult() {
        _exportResult.value = null
    }

    // Task Manager
    fun createAiTask(goal: String) {
        val trimmed = goal.trim()
        if (trimmed.isBlank()) return
        taskJob?.cancel()
        taskJob = viewModelScope.launch {
            _isThinking.value = true
            _lastError.value = null
            val prefs = preferences.first()
            val memoriesSnapshot = repository.getEnabledMemories()

            val taskId = repository.createTaskWithSteps(
                task = TaskEntity(
                    title = trimmed.take(45),
                    prompt = trimmed,
                    status = "RUNNING"
                ),
                stepDescriptions = listOf("Analyzing goal with JARVIS...")
            )

            try {
                when (val result = aiRepository.generateTaskPlan(trimmed, memoriesSnapshot, prefs.selectedModelId)) {
                    is AiGenerationResult.Success -> {
                        repository.deleteTask(taskId)
                        repository.createTaskWithSteps(
                            task = TaskEntity(
                                title = result.data.title,
                                prompt = trimmed,
                                status = "COMPLETED",
                                resultSummary = result.data.summary
                            ),
                            stepDescriptions = result.data.steps
                        )
                    }

                    is AiGenerationResult.Error -> {
                        _lastError.value = result.message
                        _lastQuotaExceeded.value = result.isQuotaExceeded
                        val existing = repository.getTaskWithSteps(taskId)
                        if (existing != null) {
                            repository.updateTask(
                                existing.task.copy(
                                    status = "FAILED",
                                    errorMessage = result.message
                                )
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                val existing = repository.getTaskWithSteps(taskId)
                if (existing != null) {
                    repository.updateTask(existing.task.copy(status = "CANCELLED"))
                }
                throw e
            } finally {
                _isThinking.value = false
            }
        }
    }

    fun retryTask(taskWithSteps: TaskWithSteps) {
        viewModelScope.launch {
            repository.deleteTask(taskWithSteps.task.id)
            createAiTask(taskWithSteps.task.prompt)
        }
    }

    fun toggleTaskStep(step: com.example.data.local.TaskStepEntity) {
        viewModelScope.launch {
            repository.toggleTaskStep(step)
        }
    }

    fun deleteTask(taskId: Long) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
        }
    }

    // Memory Manager
    fun saveMemory(id: Long = 0, category: String, title: String, content: String) {
        if (title.isBlank() || content.isBlank()) return
        viewModelScope.launch {
            repository.saveMemory(
                MemoryEntity(
                    id = id,
                    category = category,
                    title = title.trim(),
                    content = content.trim(),
                    isEnabled = true
                )
            )
            _statusBanner.value = "Memory saved locally"
        }
    }

    fun toggleMemoryEnabled(memory: MemoryEntity) {
        viewModelScope.launch {
            repository.updateMemory(memory.copy(isEnabled = !memory.isEnabled))
        }
    }

    fun deleteMemory(memoryId: Long) {
        viewModelScope.launch {
            repository.deleteMemory(memoryId)
        }
    }

    // Web Research
    fun runWebResearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        _lastResearchQuery.value = trimmed
        viewModelScope.launch {
            _isResearching.value = true
            _isThinking.value = true
            _researchSources.value = emptyList()
            _researchReport.value = ""
            _researchWarnings.value = emptyList()
            _lastError.value = null

            val outcome = researchRepository.searchFreeSources(trimmed)
            _researchSources.value = outcome.sources
            _researchWarnings.value = outcome.warnings

            if (outcome.sources.isNotEmpty()) {
                val prefs = preferences.first()
                when (val synth = aiRepository.synthesizeResearch(trimmed, outcome.sources, prefs.selectedModelId)) {
                    is AiGenerationResult.Success -> {
                        _researchReport.value = synth.data
                    }
                    is AiGenerationResult.Error -> {
                        _lastError.value = synth.message
                        _lastQuotaExceeded.value = synth.isQuotaExceeded
                    }
                }
            }
            _isResearching.value = false
            _isThinking.value = false
        }
    }

    fun saveResearchAsProject() {
        val report = _researchReport.value
        val query = _lastResearchQuery.value.ifBlank { "Web Research" }
        if (report.isBlank()) return
        viewModelScope.launch {
            val sourcesMd = _researchSources.value.mapIndexed { idx, s ->
                "${idx + 1}. [${s.title}](${s.url}) (${s.provider})"
            }.joinToString("\n")
            val fullDoc = "# Research Report: $query\n\n$report\n\n## Verified Sources\n$sourcesMd\n"
            val id = repository.createProjectWithFiles(
                project = ProjectEntity(
                    name = "Research: ${query.take(30)}",
                    language = "Markdown",
                    summary = "Research report grounded in ${researchSources.value.size} verified free API sources.",
                    architecturePlan = "RESEARCH_REPORT.md",
                    dependenciesText = "Wikipedia API, Hacker News Algolia API, GitHub Public API",
                    runInstructions = "Open RESEARCH_REPORT.md in Files viewer or export ZIP.",
                    requiresDesktopToRun = false,
                    readmeMarkdown = fullDoc
                ),
                files = listOf(
                    ProjectFileEntity(
                        projectId = 0,
                        path = "RESEARCH_REPORT.md",
                        content = fullDoc,
                        description = "Verified research report & citations"
                    )
                )
            )
            _selectedProjectId.value = id
            _statusBanner.value = "Research report saved to Projects!"
        }
    }

    // Settings
    fun setSelectedModel(modelId: String) {
        viewModelScope.launch { repository.setSelectedModel(modelId) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { repository.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { repository.setSpeechPitch(pitch) }
    }

    fun setPreferredVoice(voiceName: String) {
        viewModelScope.launch { repository.setPreferredVoice(voiceName) }
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoSpeak(enabled) }
    }

    fun setFollowSpeechLanguage(enabled: Boolean) {
        viewModelScope.launch { repository.setFollowSpeechLanguage(enabled) }
    }

    fun setHandsFreeVoiceLoop(enabled: Boolean) {
        viewModelScope.launch { repository.setHandsFreeVoiceLoop(enabled) }
    }

    fun setSpeechLocaleTag(localeTag: String) {
        viewModelScope.launch { repository.setSpeechLocaleTag(localeTag) }
    }

    fun setLiveVoiceName(voiceName: String) {
        val safeVoice = LiveModelPolicy.getSafeLiveVoiceName(voiceName)
        viewModelScope.launch { repository.setLiveVoiceName(safeVoice) }
    }

    fun setLiveModelId(modelId: String) {
        val safeModel = LiveModelPolicy.getSafeFreeLiveModelId(modelId)
        viewModelScope.launch { repository.setLiveModelId(safeModel) }
    }

    fun setUseLiveVoiceMode(enabled: Boolean) {
        if (!enabled && liveVoiceState.value.isSessionConnected) {
            liveVoiceClient.switchToFallbackMode("Switched to Standard Voice Fallback.")
        }
        viewModelScope.launch { repository.setUseLiveVoiceMode(enabled) }
    }

    fun checkForAppUpdates(repoInput: String? = null) {
        viewModelScope.launch {
            val prefs = preferences.first()
            val rawRepo = repoInput?.trim() ?: prefs.updateRepoSlug.ifBlank { BuildConfig.GITHUB_REPO }
            val normalized = AppUpdateChecker.normalizeRepoSlug(rawRepo)
            if (repoInput != null && normalized != null) {
                repository.setUpdateRepoSlug(normalized)
            }
            _updateState.value = AppUpdateState.Checking
            val result = updateChecker.checkForUpdate(normalized ?: rawRepo)
            _updateState.value = result
            if (result is AppUpdateState.UpdateAvailable) {
                lastCheckedAvailable = result
                _showUpdateDialog.value = true
            }
        }
    }

    fun startInAppUpdate() {
        val current = _updateState.value
        val available = (current as? AppUpdateState.UpdateAvailable) ?: lastCheckedAvailable ?: return
        val release = available.release
        if (release.apkDownloadUrl.isNullOrBlank()) {
            _updateState.value = AppUpdateState.Error(
                message = "No direct APK file was attached to ${release.tagName}. Open the GitHub Release page to download.",
                checkedRepo = available.checkedRepo,
                fallbackReleasesUrl = release.htmlUrl.ifBlank { null }
            )
            return
        }

        updateDownloadJob?.cancel()
        updateDownloadJob = viewModelScope.launch {
            _updateDiagnostics.value = ApkDiagnosticReport(
                downloadStatus = "Downloading ${release.tagName}...",
                apkFileName = release.apkFileName,
                expectedSizeBytes = release.apkSizeBytes
            )
            _updateState.value = AppUpdateState.Downloading(
                checkedRepo = available.checkedRepo,
                release = release,
                bytesDownloaded = 0L,
                totalBytes = release.apkSizeBytes ?: -1L
            )
            val result = updateChecker.downloadAndValidateUpdateApk(
                context = getApplication(),
                release = release
            ) { downloaded, total ->
                _updateState.value = AppUpdateState.Downloading(
                    checkedRepo = available.checkedRepo,
                    release = release,
                    bytesDownloaded = downloaded,
                    totalBytes = total
                )
            }

            result.onSuccess { outcome ->
                _updateDiagnostics.value = outcome.validation.report
                _updateState.value = AppUpdateState.ReadyToInstall(
                    checkedRepo = available.checkedRepo,
                    release = release,
                    apkFilePath = outcome.apkFile.absolutePath,
                    diagnostics = outcome.validation.report
                )
            }.onFailure { err ->
                if (err is CancellationException) throw err
                val diag = (err as? AppUpdateChecker.ApkDownloadException)?.diagnostics
                    ?: ApkDiagnosticReport(
                        downloadStatus = "Failed",
                        apkFileName = release.apkFileName,
                        validationSummary = err.localizedMessage ?: "Failed to download update APK."
                    )
                _updateDiagnostics.value = diag
                _updateState.value = AppUpdateState.Error(
                    message = err.localizedMessage ?: "Failed to download update APK.",
                    checkedRepo = available.checkedRepo,
                    fallbackReleasesUrl = release.htmlUrl.ifBlank { null },
                    diagnostics = diag
                )
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean = apkInstaller.canRequestPackageInstalls()

    fun buildUnknownSourcesSettingsIntent() = apkInstaller.buildUnknownSourcesSettingsIntent()

    fun installDownloadedApk(
        apkFile: File,
        onUserConfirmationRequired: (android.content.Intent) -> Unit,
        onFallbackActionViewRequired: (File) -> Unit
    ) {
        installResultWatchdog?.cancel()
        val currentReady = _updateState.value as? AppUpdateState.ReadyToInstall
        val release = currentReady?.release ?: lastCheckedAvailable?.release ?: AppReleaseInfo(
            tagName = "update",
            versionName = "",
            buildNumber = null,
            title = apkFile.name,
            releaseNotes = "",
            publishedAt = "",
            htmlUrl = "",
            apkDownloadUrl = null,
            apkFileName = apkFile.name,
            apkSizeBytes = apkFile.takeIf { it.exists() }?.length()
        )
        val checkedRepo = currentReady?.checkedRepo ?: lastCheckedAvailable?.checkedRepo.orEmpty()

        val validation = AppUpdateChecker.inspectAndValidateApk(
            context = getApplication(),
            apkFile = apkFile,
            expectedSizeBytes = release.apkSizeBytes
        )
        if (!validation.isValid) {
            val failDiag = validation.report.copy(installerLaunchMethod = "Blocked by Pre-Install Check")
            _updateDiagnostics.value = failDiag
            _updateState.value = AppUpdateState.Error(
                message = validation.blockingReason ?: "APK pre-install validation failed.",
                checkedRepo = checkedRepo,
                fallbackReleasesUrl = release.htmlUrl.ifBlank { null },
                diagnostics = failDiag
            )
            AppUpdateChecker.cleanupApkFileIfPresent(apkFile)
            return
        }

        val baseDiag = validation.report.copy(installerLaunchMethod = "PackageInstaller Session")
        _updateDiagnostics.value = baseDiag
        _updateState.value = AppUpdateState.Installing(
            checkedRepo = checkedRepo,
            release = release,
            apkFilePath = apkFile.absolutePath,
            diagnostics = baseDiag
        )

        viewModelScope.launch {
            try {
                apkInstaller.installApkViaPackageInstaller(apkFile) { event ->
                    when (event) {
                        is ApkInstallEvent.SessionCommitted -> {
                            val d = (_updateDiagnostics.value ?: baseDiag).copy(
                                installerLaunchMethod = "PackageInstaller Session #${event.sessionId}",
                                installerStatusLabel = "SESSION_COMMITTED"
                            )
                            _updateDiagnostics.value = d
                            startInstallResultWatchdog(baseDiag, checkedRepo, release, apkFile)
                        }

                        is ApkInstallEvent.UserConfirmationRequired -> {
                            val d = (_updateDiagnostics.value ?: baseDiag).copy(
                                installerStatusCode = android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION,
                                installerStatusLabel = "STATUS_PENDING_USER_ACTION"
                            )
                            _updateDiagnostics.value = d
                            onUserConfirmationRequired(event.confirmIntent)
                        }

                        is ApkInstallEvent.Succeeded -> {
                            installResultWatchdog?.cancel()
                            AppUpdateChecker.cleanupApkFileIfPresent(apkFile)
                            val d = (_updateDiagnostics.value ?: baseDiag).copy(
                                installerStatusCode = event.statusCode,
                                installerStatusLabel = "STATUS_SUCCESS",
                                installerRawMessage = event.rawMessage,
                                validationSummary = "Update installed successfully; temporary APK deleted."
                            )
                            _updateDiagnostics.value = d
                            _statusBanner.value = "Update installed successfully. Temp APK deleted."
                        }

                        is ApkInstallEvent.Cancelled -> {
                            installResultWatchdog?.cancel()
                            val d = (_updateDiagnostics.value ?: baseDiag).copy(
                                installerStatusCode = event.statusCode,
                                installerStatusLabel = "STATUS_FAILURE_ABORTED",
                                installerRawMessage = event.rawMessage ?: "Cancelled by user",
                                remediationHint = "Installation was cancelled. Tap Install Now to retry or Delete Temp to discard."
                            )
                            _updateDiagnostics.value = d
                            _updateState.value = AppUpdateState.ReadyToInstall(
                                checkedRepo = checkedRepo,
                                release = release,
                                apkFilePath = apkFile.absolutePath,
                                diagnostics = d
                            )
                            _statusBanner.value = "Update installation cancelled."
                        }

                        is ApkInstallEvent.Failed -> {
                            installResultWatchdog?.cancel()
                            val d = (_updateDiagnostics.value ?: baseDiag).copy(
                                installerStatusCode = event.statusCode,
                                installerStatusLabel = event.statusLabel,
                                installerRawMessage = event.rawMessage,
                                validationSummary = event.friendlyMessage,
                                remediationHint = event.remediationHint
                            )
                            _updateDiagnostics.value = d
                            _updateState.value = AppUpdateState.Error(
                                message = event.friendlyMessage,
                                checkedRepo = checkedRepo,
                                fallbackReleasesUrl = release.htmlUrl.ifBlank { null },
                                diagnostics = d
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                val fallbackDiag = baseDiag.copy(
                    installerLaunchMethod = "ACTION_VIEW FileProvider (Fallback)",
                    installerRawMessage = "PackageInstaller fallback triggered: ${e.localizedMessage}",
                    remediationHint = "Using Android ACTION_VIEW fallback. Note: Android ACTION_VIEW does not return exact PackageInstaller failure codes."
                )
                _updateDiagnostics.value = fallbackDiag
                _updateState.value = AppUpdateState.ReadyToInstall(
                    checkedRepo = checkedRepo,
                    release = release,
                    apkFilePath = apkFile.absolutePath,
                    diagnostics = fallbackDiag
                )
                onFallbackActionViewRequired(apkFile)
            }
        }
    }

    /**
     * Android delivers PackageInstaller failures through the committed session's PendingIntent.
     * If that broadcast never arrives (process death, vendor installer quirks), the UI would sit on
     * "Installing" forever with no explanation. This records that limitation explicitly instead of
     * leaving the user with only Android's "App not installed" toast.
     */
    private fun startInstallResultWatchdog(
        baseDiag: ApkDiagnosticReport,
        checkedRepo: String,
        release: AppReleaseInfo,
        apkFile: File
    ) {
        installResultWatchdog?.cancel()
        installResultWatchdog = viewModelScope.launch {
            delay(INSTALL_RESULT_TIMEOUT_MS)
            val state = _updateState.value
            if (state !is AppUpdateState.Installing) return@launch
            val d = (_updateDiagnostics.value ?: baseDiag).copy(
                installerStatusLabel = "NO_RESULT_RECEIVED",
                installerRawMessage = "No PackageInstaller result broadcast within 5 minutes.",
                remediationHint = "Android did not report a result to the app. If the system showed 'App not installed', the exact rejection reason is only in Android's installer log (adb logcat | grep PackageInstaller); the APK itself is kept in ${apkFile.parent} for a retry or manual install."
            )
            _updateDiagnostics.value = d
            _updateState.value = AppUpdateState.ReadyToInstall(
                checkedRepo = checkedRepo,
                release = release,
                apkFilePath = apkFile.absolutePath,
                diagnostics = d
            )
            _statusBanner.value = "Android did not report an install result. Diagnostics updated; tap Install Now to retry."
        }
    }

    fun onFallbackInstallerClosed(apkFile: File, resultCode: Int) {
        val currentDiag = _updateDiagnostics.value ?: ApkDiagnosticReport(apkFileName = apkFile.name)
        val note = "Fallback installer closed (Activity resultCode=$resultCode). Android ACTION_VIEW does not expose exact PackageInstaller failure status codes."
        _updateDiagnostics.value = currentDiag.copy(
            installerLaunchMethod = "ACTION_VIEW FileProvider (Fallback)",
            installerRawMessage = note
        )
        _statusBanner.value = "Installer finished. Temporary APK kept until you confirm or clean up."
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        AppUpdateChecker.cleanupPendingApks(getApplication())
        _updateState.value = lastCheckedAvailable ?: AppUpdateState.Idle
    }

    fun cleanupDownloadedUpdate(showBanner: Boolean = false) {
        installResultWatchdog?.cancel()
        val deleted = AppUpdateChecker.cleanupPendingApks(getApplication())
        if (_updateState.value is AppUpdateState.ReadyToInstall || _updateState.value is AppUpdateState.Installing) {
            _updateState.value = lastCheckedAvailable ?: AppUpdateState.Idle
        }
        if (showBanner && deleted > 0) {
            _statusBanner.value = "Temporary update APK deleted."
        }
    }

    fun setUpdateRepoSlug(repoInput: String) {
        viewModelScope.launch {
            val normalized = AppUpdateChecker.normalizeRepoSlug(repoInput) ?: repoInput.trim()
            repository.setUpdateRepoSlug(normalized)
        }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoCheckUpdates(enabled) }
    }

    fun openUpdateDialog() {
        _showUpdateDialog.value = true
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun dismissError() {
        _lastError.value = null
        _lastQuotaExceeded.value = false
    }

    fun updateAppCheckDebugToken(token: String) {
        val result = com.example.ai.applyCustomDebugToken(getApplication(), token)
        result.onSuccess {
            _lastError.value = null
            _lastQuotaExceeded.value = false
            _statusBanner.value = "App Check debug token applied. Tap Retry to test Gemini AI."
        }.onFailure { err ->
            _statusBanner.value = err.localizedMessage ?: "Invalid debug token."
        }
    }

    override fun onCleared() {
        super.onCleared()
        installResultWatchdog?.cancel()
        apkInstaller.unregisterActiveReceiver()
        piperDownloadJob?.cancel()
        liveVoiceClient.release()
        voiceManager.release()
        piperTts.release()
    }
}

/** How long the app waits for PackageInstaller's result broadcast before explaining the gap. */
private const val INSTALL_RESULT_TIMEOUT_MS = 5 * 60 * 1000L
