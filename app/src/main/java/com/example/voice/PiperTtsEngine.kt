package com.example.voice

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "PiperTtsEngine"

/**
 * Offline J.A.R.V.I.S. voice: Piper (VITS) ONNX inference on-device plus AudioTrack playback.
 *
 * The ONNX session is created lazily on first use, so the app starts instantly and only pays
 * for the model when the user actually speaks. Synthesis runs on [Dispatchers.Default] and
 * audio is written to a streaming [AudioTrack]; [stop] pauses + flushes the track so barge-in
 * feels immediate, matching [LiveAudioEngine] and [JarvisVoiceManager].
 *
 * Everything degrades to "not ready" when the model is missing or ONNX fails to load, and the
 * caller (JarvisVoiceManager) then falls back to Android TextToSpeech.
 */
class PiperTtsEngine(private val context: Context) {

    private data class Loaded(val session: OrtSession, val config: PiperModelConfig)

    private data class Utterance(
        val text: String,
        val rate: Float,
        val generation: Int
    )

    private val files = PiperVoiceFiles(File(context.applicationContext.filesDir, "voices/jarvis"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loadLock = Any()

    private val queue = Channel<Utterance>(Channel.UNLIMITED)
    private val outstanding = AtomicInteger(0)

    @Volatile private var loaded: Loaded? = null
    @Volatile private var loadFailed = false
    @Volatile private var generation = 0
    @Volatile private var activeTrack: AudioTrack? = null
    @Volatile private var streamOpen = false
    @Volatile private var onBatchFinished: (() -> Unit)? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    init {
        scope.launch {
            for (utterance in queue) {
                try {
                    speakInternal(utterance)
                } catch (e: Exception) {
                    Log.w(TAG, "Piper synthesis failed", e)
                    _lastError.value = e.localizedMessage ?: "Offline voice synthesis failed."
                } finally {
                    if (outstanding.decrementAndGet() <= 0 && !streamOpen) {
                        finishBatch()
                    }
                }
            }
        }
    }

    fun isModelInstalled(): Boolean = files.isInstalled()

    /** True when the voice can be attempted: files present and the last load did not fail. */
    fun isUsable(): Boolean = files.isInstalled() && !loadFailed

    /** Starts loading the ONNX session off the main thread (used before a voice turn). */
    fun warmUp() {
        if (!isUsable() || _isReady.value) return
        scope.launch { initialize() }
    }

    fun resetLoadFailure() {
        loadFailed = false
    }

    fun hasModelFile(): Boolean = files.onnxFile.isFile && files.configFile.isFile

    /** Creates the ONNX session if needed. Safe to call repeatedly. */
    fun initialize(): Result<Unit> = synchronized(loadLock) {
        loaded?.let { return Result.success(Unit) }
        if (!files.isInstalled()) {
            loadFailed = true
            _isReady.value = false
            return Result.failure(
                IllegalStateException("J.A.R.V.I.S. voice model is not downloaded yet.")
            )
        }
        return try {
            val config = files.readConfig()
                ?: return Result.failure(IllegalStateException("Voice config could not be parsed."))
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
            val session = OrtEnvironment.getEnvironment()
                .createSession(files.onnxFile.absolutePath, options)
            loaded = Loaded(session, config)
            loadFailed = false
            _isReady.value = true
            _lastError.value = null
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to initialise Piper ONNX session", e)
            loadFailed = true
            _isReady.value = false
            _lastError.value = e.localizedMessage ?: "Offline voice model could not be loaded."
            Result.failure(e)
        }
    }

    fun clearError() {
        _lastError.value = null
    }

    /** Speaks [text] as a single batch (Home screen "Read Aloud", Test Voice button). */
    fun speak(text: String, rate: Float = 1.0f) {
        val cleaned = SpeakableTextSanitizer.sanitize(text)
        if (cleaned.isBlank()) return
        if (!isUsable()) return

        val splitter = StreamingSentenceSplitter()
        val sentences = splitter.feed(cleaned).toMutableList()
        val tail = splitter.flush()
        if (tail.isNotEmpty()) sentences.add(tail)
        if (sentences.isEmpty()) return

        streamOpen = false
        onBatchFinished = null
        sentences.forEach { sentence ->
            enqueue(sentence, rate, flushFirst = false)
        }
    }

    fun beginStreaming(onAllFinished: (() -> Unit)? = null) {
        dropQueued()
        streamOpen = true
        onBatchFinished = onAllFinished
        _isSpeaking.value = false
    }

    fun speakStreamingSentence(
        sentence: String,
        isFirstSentence: Boolean,
        rate: Float = 1.0f
    ): Boolean {
        val cleaned = SpeakableTextSanitizer.sanitize(sentence)
        if (cleaned.isBlank()) return false
        if (!isUsable()) return false
        if (isFirstSentence) {
            interruptPlayback()
        }
        enqueue(cleaned, rate, flushFirst = false)
        return true
    }

    fun finishStreaming(triggerCompletionIfIdle: Boolean = true) {
        streamOpen = false
        if (outstanding.get() <= 0) {
            val callback = if (triggerCompletionIfIdle) onBatchFinished else null
            onBatchFinished = null
            _isSpeaking.value = false
            callback?.invoke()
        } else if (!triggerCompletionIfIdle) {
            onBatchFinished = null
        }
    }

    /** Barge-in: stop queued speech and flush the active AudioTrack immediately. */
    fun stop() {
        generation++
        dropQueued()
        streamOpen = false
        onBatchFinished = null
        interruptPlayback()
        _isSpeaking.value = false
    }

    /** Closes the ONNX session but keeps the engine reusable (e.g. after deleting the model). */
    fun unload() {
        stop()
        synchronized(loadLock) {
            runCatching { loaded?.session?.close() }
            loaded = null
        }
        loadFailed = false
        _isReady.value = false
    }

    fun release() {
        unload()
        scope.cancel()
    }

    private fun enqueue(text: String, rate: Float, flushFirst: Boolean) {
        if (flushFirst) {
            dropQueued()
            interruptPlayback()
        }
        outstanding.incrementAndGet()
        _isSpeaking.value = true
        scope.launch { queue.send(Utterance(text, rate, generation)) }
    }

    private fun dropQueued() {
        while (queue.tryReceive().isSuccess) {
            // Drain anything not yet synthesised; the active utterance is aborted via [generation].
        }
        outstanding.set(0)
    }

    private fun finishBatch() {
        _isSpeaking.value = false
        val callback = onBatchFinished
        onBatchFinished = null
        callback?.invoke()
    }

    private fun interruptPlayback() {
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun speakInternal(utterance: Utterance) {
        if (utterance.generation != generation) return
        val session = loaded ?: ensureLoaded() ?: return
        val phonemes = PiperPhonemizer.phonemize(utterance.text, session.config.phonemeIdMap.keys)
        if (phonemes.isEmpty()) return

        val ids = session.config.phonemeIds(phonemes)
        if (ids.size < 3) return

        val samples = synthesize(session, ids, utterance.rate)
        if (samples.isEmpty()) return
        if (utterance.generation != generation) return
        playPcm(samples, session.config.sampleRate, utterance.generation)
    }

    private fun ensureLoaded(): Loaded? {
        loaded?.let { return it }
        initialize()
        return loaded
    }

    /**
     * Runs Piper's VITS graph. The signature is verified against `jarvis-medium.onnx`:
     *  - `input`         int64   `[batch, phonemes]`
     *  - `input_lengths` int64   `[batch]`
     *  - `scales`        float32 `[3]` = (noise_scale, length_scale, noise_w)
     *  - `output`        float32 `[batch, time, 1, 1]` mono PCM in [-1, 1] at `audio.sample_rate`
     * This voice has `num_speakers: 1`, so no `sid` input is required (or accepted).
     */
    private fun synthesize(loaded: Loaded, ids: LongArray, rate: Float): FloatArray {
        val env = OrtEnvironment.getEnvironment()
        // Caller speech-rate preference maps onto Piper's length_scale (higher = slower).
        val lengthScale = loaded.config.lengthScale / rate.coerceIn(0.5f, 1.8f)
        val scales = floatArrayOf(
            loaded.config.noiseScale,
            lengthScale,
            loaded.config.noiseW
        )

        return OnnxTensor.createTensor(
            env,
            LongBuffer.wrap(ids),
            longArrayOf(1L, ids.size.toLong())
        ).use { input ->
            OnnxTensor.createTensor(
                env,
                LongBuffer.wrap(longArrayOf(ids.size.toLong())),
                longArrayOf(1L)
            ).use { lengths ->
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(scales),
                    longArrayOf(scales.size.toLong())
                ).use { scaleTensor ->
                    val inputs: Map<String, OnnxTensor> = mapOf(
                        "input" to input,
                        "input_lengths" to lengths,
                        "scales" to scaleTensor
                    )
                    loaded.session.run(inputs).use { result ->
                        outputSamples(result)
                    }
                }
            }
        }
    }

    /**
     * Reads the `output` tensor by name (falling back to index 0) straight from its float buffer,
     * so a long sentence does not box hundreds of thousands of floats. The graph returns
     * `[1, time, 1, 1]`, which is already time-major, so the flat buffer is the PCM stream.
     */
    private fun outputSamples(result: OrtSession.Result): FloatArray {
        val named = runCatching { result.get("output").orElse(null) }.getOrNull()
        val tensor = (named ?: result.get(0)) as? OnnxTensor ?: return FloatArray(0)
        val buffer = tensor.floatBuffer
        val samples = FloatArray(buffer.remaining())
        buffer.get(samples)
        return samples
    }

    private fun playPcm(samples: FloatArray, sampleRate: Int, generationAtStart: Int) {
        val pcm = ShortArray(samples.size) { index ->
            val clamped = samples[index].coerceIn(-1f, 1f)
            (clamped * Short.MAX_VALUE).toInt().toShort()
        }

        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(16 * 1024)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuffer)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        try {
            track.play()
            var offset = 0
            while (offset < pcm.size) {
                if (generationAtStart != generation) return
                val written = track.write(pcm, offset, (pcm.size - offset).coerceAtMost(4096))
                if (written <= 0) break
                offset += written
            }
            runCatching { track.stop() }
        } catch (e: Exception) {
            Log.w(TAG, "AudioTrack playback failed", e)
            _lastError.value = e.localizedMessage ?: "Audio playback failed."
        } finally {
            if (activeTrack === track) activeTrack = null
            runCatching { track.release() }
        }
    }
}
