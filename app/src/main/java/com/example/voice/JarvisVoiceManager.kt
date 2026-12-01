package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

private const val TAG = "JarvisVoiceManager"

data class VoiceOption(
    val name: String,
    val label: String,
    val isBritish: Boolean,
    val localeTag: String = "en-GB"
)

class JarvisVoiceManager(
    private val context: Context,
    private val piper: PiperTtsEngine? = null
) {
    private val piperScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Set from preferences: route speech through the offline J.A.R.V.I.S. voice when possible. */
    @Volatile var usePiperVoice: Boolean = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var onFinalTranscript: ((String) -> Unit)? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val ttsQueueLock = Any()
    private val pendingUtteranceIds = mutableSetOf<String>()
    private var streamExpectingMoreSentences = false
    private var onPlaybackBatchFinished: (() -> Unit)? = null

    private val _isRecognitionAvailable = MutableStateFlow(SpeechRecognizer.isRecognitionAvailable(context))
    val isRecognitionAvailable: StateFlow<Boolean> = _isRecognitionAvailable.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _ttsReady = MutableStateFlow(false)
    val ttsReady: StateFlow<Boolean> = _ttsReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private var cachedVoices: List<Voice> = emptyList()

    /** True when the offline J.A.R.V.I.S. (Piper ONNX) voice is installed and initialising. */
    val piperReady: StateFlow<Boolean>? = piper?.isReady

    val piperError: StateFlow<String?>? = piper?.lastError

    init {
        initTts()
        piper?.let { engine ->
            piperScope.launch {
                engine.isSpeaking.collect { speaking ->
                    val androidBusy = synchronized(ttsQueueLock) { pendingUtteranceIds.isNotEmpty() }
                    _isSpeaking.value = speaking || androidBusy
                }
            }
        }
    }

    /**
     * Returns the Piper engine only when the offline voice is selected, its files exist and it
     * has not failed to load. Any other state quietly leaves Android TextToSpeech in charge.
     */
    private fun activePiper(): PiperTtsEngine? {
        val engine = piper ?: return null
        if (!usePiperVoice || !engine.isUsable()) return null
        return engine
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@TextToSpeech
                    val ukResult = engine.setLanguage(Locale.UK)
                    if (ukResult == TextToSpeech.LANG_MISSING_DATA || ukResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.US)
                    }
                    val voices = engine.voices.orEmpty()
                        .sortedWith(
                            compareByDescending<Voice> {
                                it.locale.language.equals("en", ignoreCase = true) &&
                                    it.locale.country.equals("GB", ignoreCase = true)
                            }
                                .thenByDescending { it.locale.language.equals("en", ignoreCase = true) }
                                .thenBy { it.isNetworkConnectionRequired }
                                .thenBy { it.locale.language }
                                .thenBy { it.name }
                        )
                    cachedVoices = voices
                    _availableVoices.value = voices.take(40).map { voice ->
                        val isUk = voice.locale.language.equals("en", ignoreCase = true) &&
                            voice.locale.country.equals("GB", ignoreCase = true)
                        val isEn = voice.locale.language.equals("en", ignoreCase = true)
                        val region = when {
                            isUk -> "UK (British)"
                            isEn -> voice.locale.displayCountry.ifBlank { "English" }
                            else -> "${voice.locale.displayLanguage.ifBlank { voice.locale.language }} (${voice.locale.toLanguageTag()})"
                        }
                        val offlineTag = if (!voice.isNetworkConnectionRequired) "On-Device" else "Network"
                        VoiceOption(
                            name = voice.name,
                            label = "$region · ${voice.name.substringAfterLast("-").take(16)} ($offlineTag)",
                            isBritish = isUk,
                            localeTag = voice.locale.toLanguageTag()
                        )
                    }

                    // Prefer British voice automatically if available
                    voices.firstOrNull {
                        it.locale.language.equals("en", ignoreCase = true) &&
                            it.locale.country.equals("GB", ignoreCase = true) &&
                            !it.isNetworkConnectionRequired
                    }
                        ?: voices.firstOrNull {
                            it.locale.language.equals("en", ignoreCase = true) &&
                                it.locale.country.equals("GB", ignoreCase = true)
                        }
                        ?.let { engine.voice = it }

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            handleUtteranceEnded(utteranceId)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            handleUtteranceEnded(utteranceId)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            handleUtteranceEnded(utteranceId)
                        }

                        override fun onStop(utteranceId: String?, interrupted: Boolean) {
                            handleUtteranceEnded(utteranceId)
                        }
                    })
                    _ttsReady.value = true
                } else {
                    Log.w(TAG, "TextToSpeech initialization failed with status: $status")
                    _ttsReady.value = false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unable to initialize TTS", e)
        }
    }

    private fun handleUtteranceEnded(utteranceId: String?) {
        val callbackToRun: (() -> Unit)? = synchronized(ttsQueueLock) {
            if (utteranceId != null) {
                pendingUtteranceIds.remove(utteranceId)
            }
            if (pendingUtteranceIds.isEmpty() && !streamExpectingMoreSentences) {
                _isSpeaking.value = false
                val cb = onPlaybackBatchFinished
                onPlaybackBatchFinished = null
                cb
            } else {
                null
            }
        }
        if (callbackToRun != null) {
            mainHandler.post { callbackToRun.invoke() }
        }
    }

    fun startListening(
        speechLocaleTag: String = "",
        onResult: (String) -> Unit
    ) {
        _voiceError.value = null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _isRecognitionAvailable.value = false
            _voiceError.value = "Speech recognition service is unavailable on this device. Use the keyboard microphone or text input below."
            return
        }

        // Barge-in: interrupt any active TTS before opening microphone
        stopSpeaking()
        onFinalTranscript = onResult
        _partialTranscript.value = ""

        val effectiveLocaleTag = speechLocaleTag.trim().ifBlank { Locale.getDefault().toLanguageTag() }

        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                    }

                    override fun onBeginningOfSpeech() {
                        _isListening.value = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _rmsLevel.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        _voiceError.value = mapSpeechError(error)
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull().orEmpty().trim()
                        _partialTranscript.value = best
                        if (best.length >= 2) {
                            onFinalTranscript?.invoke(best)
                        } else {
                            _voiceError.value = "No clear speech detected. Please speak a bit longer and try again."
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty()
                        if (partial.isNotBlank()) {
                            _partialTranscript.value = partial
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, effectiveLocaleTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, effectiveLocaleTag)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start speech recognizer", e)
            _isListening.value = false
            _voiceError.value = "Microphone capture failed: ${e.localizedMessage}"
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    fun beginStreamingSpeech(onAllFinished: (() -> Unit)? = null) {
        val piperEngine = activePiper()
        if (piperEngine != null) {
            piperEngine.warmUp()
            piperEngine.beginStreaming(onAllFinished)
            return
        }
        synchronized(ttsQueueLock) {
            pendingUtteranceIds.clear()
            streamExpectingMoreSentences = true
            onPlaybackBatchFinished = onAllFinished
        }
    }

    fun speakStreamingSentence(
        sentence: String,
        isFirstSentence: Boolean,
        rate: Float = 1.0f,
        pitch: Float = 0.95f,
        preferredVoiceName: String = "",
        followSpeechLanguage: Boolean = true
    ): Boolean {
        val cleaned = SpeakableTextSanitizer.sanitize(sentence)
        if (cleaned.isBlank()) return false

        activePiper()?.let { piperEngine ->
            return piperEngine.speakStreamingSentence(
                sentence = cleaned,
                isFirstSentence = isFirstSentence,
                rate = rate
            )
        }

        val engine = tts ?: return false
        if (!_ttsReady.value) return false

        applyVoiceAndTuning(
            engine = engine,
            text = cleaned,
            rate = rate,
            pitch = pitch,
            preferredVoiceName = preferredVoiceName,
            followSpeechLanguage = followSpeechLanguage
        )

        val chunks = cleaned.chunked(3200)
        var queuedAny = false
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (isFirstSentence && idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val utteranceId = UUID.randomUUID().toString()
            synchronized(ttsQueueLock) {
                pendingUtteranceIds.add(utteranceId)
                _isSpeaking.value = true
            }
            val result = engine.speak(chunk, mode, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                synchronized(ttsQueueLock) {
                    pendingUtteranceIds.remove(utteranceId)
                    if (pendingUtteranceIds.isEmpty() && !streamExpectingMoreSentences) {
                        _isSpeaking.value = false
                    }
                }
            } else {
                queuedAny = true
            }
        }
        return queuedAny
    }

    fun finishStreamingSpeech(triggerCompletionIfIdle: Boolean = true) {
        val piperEngine = activePiper()
        if (piperEngine != null) {
            piperEngine.finishStreaming(triggerCompletionIfIdle)
            return
        }
        val callbackToRun: (() -> Unit)? = synchronized(ttsQueueLock) {
            streamExpectingMoreSentences = false
            if (pendingUtteranceIds.isEmpty()) {
                _isSpeaking.value = false
                val cb = if (triggerCompletionIfIdle) onPlaybackBatchFinished else null
                onPlaybackBatchFinished = null
                cb
            } else {
                if (!triggerCompletionIfIdle) {
                    onPlaybackBatchFinished = null
                }
                null
            }
        }
        if (callbackToRun != null) {
            mainHandler.post { callbackToRun.invoke() }
        }
    }

    fun speak(
        text: String,
        rate: Float = 1.0f,
        pitch: Float = 0.95f,
        preferredVoiceName: String = "",
        followSpeechLanguage: Boolean = true
    ) {
        val cleaned = SpeakableTextSanitizer.sanitize(text)
        if (cleaned.isBlank()) return

        activePiper()?.let { piperEngine ->
            piperEngine.warmUp()
            piperEngine.speak(cleaned, rate)
            return
        }

        val engine = tts ?: return
        if (!_ttsReady.value) return

        val splitter = StreamingSentenceSplitter()
        val sentences = splitter.feed(cleaned).toMutableList()
        val tail = splitter.flush()
        if (tail.isNotEmpty()) {
            sentences.add(tail)
        }
        if (sentences.isEmpty()) return

        synchronized(ttsQueueLock) {
            pendingUtteranceIds.clear()
            streamExpectingMoreSentences = false
            onPlaybackBatchFinished = null
        }

        sentences.forEachIndexed { idx, sentence ->
            applyVoiceAndTuning(
                engine = engine,
                text = sentence,
                rate = rate,
                pitch = pitch,
                preferredVoiceName = preferredVoiceName,
                followSpeechLanguage = followSpeechLanguage
            )
            sentence.chunked(3200).forEachIndexed { chunkIdx, chunk ->
                val mode = if (idx == 0 && chunkIdx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val utteranceId = UUID.randomUUID().toString()
                synchronized(ttsQueueLock) {
                    pendingUtteranceIds.add(utteranceId)
                    _isSpeaking.value = true
                }
                val result = engine.speak(chunk, mode, null, utteranceId)
                if (result == TextToSpeech.ERROR) {
                    synchronized(ttsQueueLock) {
                        pendingUtteranceIds.remove(utteranceId)
                        if (pendingUtteranceIds.isEmpty()) {
                            _isSpeaking.value = false
                        }
                    }
                }
            }
        }
    }

    private fun applyVoiceAndTuning(
        engine: TextToSpeech,
        text: String,
        rate: Float,
        pitch: Float,
        preferredVoiceName: String,
        followSpeechLanguage: Boolean
    ) {
        val scriptHint = if (followSpeechLanguage) {
            SpeakableTextSanitizer.detectScriptLanguageHint(text)
        } else {
            null
        }

        if (scriptHint != null) {
            val matchingVoice = cachedVoices.firstOrNull {
                it.locale.language.equals(scriptHint, ignoreCase = true) && !it.isNetworkConnectionRequired
            } ?: cachedVoices.firstOrNull {
                it.locale.language.equals(scriptHint, ignoreCase = true)
            }

            if (matchingVoice != null) {
                engine.voice = matchingVoice
            } else {
                val res = engine.setLanguage(Locale.forLanguageTag(scriptHint))
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    _voiceError.value = "No TTS voice data installed for '$scriptHint'. Install a speech pack in Android TTS settings if needed."
                }
            }
        } else if (preferredVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == preferredVoiceName }?.let {
                engine.voice = it
            }
        }

        engine.setSpeechRate(rate.coerceIn(0.5f, 1.8f))
        engine.setPitch(pitch.coerceIn(0.6f, 1.4f))
    }

    fun stopSpeaking() {
        piper?.stop()
        synchronized(ttsQueueLock) {
            pendingUtteranceIds.clear()
            streamExpectingMoreSentences = false
            onPlaybackBatchFinished = null
            _isSpeaking.value = false
        }
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun clearError() {
        _voiceError.value = null
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition network unavailable. Use keyboard mic or text input."
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Please speak clearly and try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Please wait a moment."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out before speech was detected."
        else -> "Speech recognition unavailable (code $code). Try typing or keyboard dictation."
    }

    fun release() {
        stopSpeaking()
        try {
            speechRecognizer?.destroy()
            tts?.shutdown()
        } catch (_: Exception) {
        }
    }
}
