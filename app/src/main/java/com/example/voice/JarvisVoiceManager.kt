package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "JarvisVoiceManager"

data class VoiceOption(
    val name: String,
    val label: String,
    val isBritish: Boolean
)

class JarvisVoiceManager(private val context: Context) {
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var onFinalTranscript: ((String) -> Unit)? = null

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

    init {
        initTts()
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
                        .filter { it.locale.language.equals("en", ignoreCase = true) }
                        .sortedWith(
                            compareByDescending<Voice> { it.locale.country.equals("GB", ignoreCase = true) }
                                .thenBy { it.isNetworkConnectionRequired }
                                .thenBy { it.name }
                        )
                    cachedVoices = voices
                    _availableVoices.value = voices.take(20).map { voice ->
                        val isUk = voice.locale.country.equals("GB", ignoreCase = true)
                        val region = if (isUk) "UK (British)" else voice.locale.displayCountry.ifBlank { voice.locale.language }
                        val offlineTag = if (!voice.isNetworkConnectionRequired) "On-Device" else "Network"
                        VoiceOption(
                            name = voice.name,
                            label = "$region · ${voice.name.substringAfterLast("-").take(16)} ($offlineTag)",
                            isBritish = isUk
                        )
                    }

                    // Prefer British voice automatically if available
                    voices.firstOrNull { it.locale.country.equals("GB", ignoreCase = true) && !it.isNetworkConnectionRequired }
                        ?: voices.firstOrNull { it.locale.country.equals("GB", ignoreCase = true) }
                        ?.let { engine.voice = it }

                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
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

    fun startListening(onResult: (String) -> Unit) {
        _voiceError.value = null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _isRecognitionAvailable.value = false
            _voiceError.value = "Speech recognition service is unavailable on this device. Use the keyboard microphone or text input below."
            return
        }

        // Interrupt TTS before listening so JARVIS does not hear itself
        stopSpeaking()
        onFinalTranscript = onResult
        _partialTranscript.value = ""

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
                        if (best.isNotEmpty()) {
                            onFinalTranscript?.invoke(best)
                        } else {
                            _voiceError.value = "I didn't catch that. Please try speaking again."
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
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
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

    fun speak(
        text: String,
        rate: Float = 1.0f,
        pitch: Float = 0.95f,
        preferredVoiceName: String = ""
    ) {
        val engine = tts ?: return
        if (!_ttsReady.value) return

        val cleaned = cleanTextForSpeech(text)
        if (cleaned.isBlank()) return

        if (preferredVoiceName.isNotBlank()) {
            cachedVoices.firstOrNull { it.name == preferredVoiceName }?.let {
                engine.voice = it
            }
        }
        engine.setSpeechRate(rate.coerceIn(0.5f, 1.8f))
        engine.setPitch(pitch.coerceIn(0.6f, 1.4f))

        // Chunk long responses to stay below TTS max length
        val chunks = cleaned.chunked(3200)
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunk, mode, null, UUID.randomUUID().toString())
        }
        _isSpeaking.value = true
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
    }

    fun clearError() {
        _voiceError.value = null
    }

    private fun cleanTextForSpeech(raw: String): String {
        return raw
            .replace(Regex("""```[\s\S]*?```"""), " Code block available on screen. ")
            .replace(Regex("""[`*_#>|]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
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
        try {
            speechRecognizer?.destroy()
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
    }
}
