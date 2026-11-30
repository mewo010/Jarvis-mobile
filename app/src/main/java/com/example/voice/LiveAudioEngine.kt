package com.example.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

private const val TAG = "LiveAudioEngine"

/**
 * Pure Kotlin PCM helpers and epoch-guarded playback queue so audio framing,
 * RMS computation, and instant barge-in queue purging are 100% deterministic and unit-testable.
 */
object PcmAudioUtils {
    const val INPUT_SAMPLE_RATE = 16_000
    const val OUTPUT_SAMPLE_RATE = 24_000
    const val INPUT_MIME_TYPE = "audio/pcm;rate=16000"

    /**
     * Computes normalized RMS amplitude [0f..1f] from 16-bit little-endian PCM bytes.
     */
    fun computeNormalizedRms(pcmBytes: ByteArray, length: Int = pcmBytes.size): Float {
        val sampleCount = length.coerceAtMost(pcmBytes.size) / 2
        if (sampleCount <= 0) return 0f

        var sumSquares = 0.0
        var i = 0
        val limit = sampleCount * 2
        while (i < limit) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount)
        // Boost conversational speech levels slightly so UI orbs/bars feel responsive without clipping
        return (rms * 3.8).toFloat().coerceIn(0f, 1f)
    }
}

data class EpochAudioFrame(
    val epoch: Long,
    val pcmBytes: ByteArray
)

/**
 * Thread-safe, epoch-guarded playback buffer.
 * Calling [interrupt] advances the epoch and drains all previously queued frames immediately
 * so stale audio can never be played after a user interruption.
 */
class EpochPlaybackQueue(capacity: Int = 128) {
    private val currentEpoch = AtomicLong(0L)
    private var channel = Channel<EpochAudioFrame>(capacity = capacity)
    private val lock = Any()

    fun activeEpoch(): Long = currentEpoch.get()

    fun enqueue(pcmBytes: ByteArray, expectedEpoch: Long = currentEpoch.get()): Boolean {
        if (pcmBytes.isEmpty()) return false
        synchronized(lock) {
            if (expectedEpoch != currentEpoch.get()) return false
            return channel.trySend(EpochAudioFrame(expectedEpoch, pcmBytes)).isSuccess
        }
    }

    fun isCurrentEpoch(epoch: Long): Boolean = epoch == currentEpoch.get()

    /**
     * Immediately invalidates all in-flight and queued frames and returns the new epoch.
     */
    fun interrupt(): Long {
        synchronized(lock) {
            val next = currentEpoch.incrementAndGet()
            while (channel.tryReceive().isSuccess) {
                // Drain stale buffered audio frames
            }
            return next
        }
    }

    suspend fun receiveNext(): EpochAudioFrame = channel.receive()

    fun tryReceiveCurrent(): ByteArray? {
        while (true) {
            val frame = channel.tryReceive().getOrNull() ?: return null
            if (frame.epoch == currentEpoch.get()) {
                return frame.pcmBytes
            }
        }
    }

    fun close() {
        synchronized(lock) {
            currentEpoch.incrementAndGet()
            while (channel.tryReceive().isSuccess) {
                // Drain
            }
            channel.close()
        }
    }
}

class LiveAudioEngine(
    context: Context,
    private val onAudioFocusLost: (transientLoss: Boolean) -> Unit = {}
) {
    private val appContext = context.applicationContext ?: context
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val audioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var audioTrack: AudioTrack? = null
    private var playbackQueue = EpochPlaybackQueue()
    private var recordJob: Job? = null
    private var playbackJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var previousAudioMode: Int? = null

    @Volatile
    private var micMuted = false

    private val _micRms = MutableStateFlow(0f)
    val micRms: StateFlow<Float> = _micRms.asStateFlow()

    private val _playbackRms = MutableStateFlow(0f)
    val playbackRms: StateFlow<Float> = _playbackRms.asStateFlow()

    private val _isPlaybackActive = MutableStateFlow(false)
    val isPlaybackActive: StateFlow<Boolean> = _isPlaybackActive.asStateFlow()

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                interruptPlayback()
                onAudioFocusLost(false)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                interruptPlayback()
                onAudioFocusLost(true)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
            }
        }
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun start(
        onMicPcmChunk: suspend (ByteArray, Float) -> Unit,
        onCaptureError: (Throwable) -> Unit
    ) {
        stop()
        if (!hasRecordAudioPermission()) {
            onCaptureError(SecurityException("Microphone permission (RECORD_AUDIO) is required."))
            return
        }

        playbackQueue = EpochPlaybackQueue()
        requestAudioFocusSafely()

        try {
            val outMinBuf = AudioTrack.getMinBufferSize(
                PcmAudioUtils.OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(PcmAudioUtils.OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(outMinBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                throw IllegalStateException("AudioTrack failed to initialize for 24kHz PCM playback.")
            }
            audioTrack = track
            track.play()

            val inMinBuf = AudioRecord.getMinBufferSize(
                PcmAudioUtils.INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (inMinBuf <= 0) {
                throw IllegalStateException("AudioRecord buffer size invalid ($inMinBuf).")
            }

            // 40ms frame at 16kHz 16-bit mono = 1280 bytes
            val chunkBytesSize = 1280
            val recordBufferSize = maxOf(inMinBuf * 2, chunkBytesSize * 4)

            val recorder = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(PcmAudioUtils.INPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(recordBufferSize)
                .build()

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                throw IllegalStateException("AudioRecord failed to initialize for 16kHz PCM capture.")
            }
            audioRecord = recorder

            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(recorder.audioSessionId)?.apply {
                    enabled = true
                }
            }

            recorder.startRecording()

            playbackJob = audioScope.launch {
                runPlaybackLoop(track)
            }

            recordJob = audioScope.launch {
                val readBuffer = ByteArray(chunkBytesSize)
                var lastRmsEmitMs = 0L
                try {
                    while (isActive) {
                        val read = recorder.read(readBuffer, 0, readBuffer.size)
                        if (read > 0) {
                            if (micMuted) {
                                _micRms.value = 0f
                                continue
                            }
                            val copy = readBuffer.copyOf(read)
                            val rms = PcmAudioUtils.computeNormalizedRms(copy, read)
                            val now = System.currentTimeMillis()
                            if (now - lastRmsEmitMs >= 32L) {
                                _micRms.value = rms
                                lastRmsEmitMs = now
                            }
                            onMicPcmChunk(copy, rms)
                        } else if (read < 0) {
                            Log.w(TAG, "AudioRecord.read returned $read")
                            delay(25L)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Mic capture loop error", e)
                    onCaptureError(e)
                }
            }
        } catch (e: Exception) {
            stop()
            onCaptureError(e)
        }
    }

    private suspend fun runPlaybackLoop(track: AudioTrack) {
        try {
            while (audioScope.isActive) {
                val frame = playbackQueue.receiveNext()
                if (!playbackQueue.isCurrentEpoch(frame.epoch)) {
                    continue
                }
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    try {
                        track.play()
                    } catch (e: IllegalStateException) {
                        Log.w(TAG, "Unable to resume AudioTrack playState", e)
                        continue
                    }
                }
                _isPlaybackActive.value = true
                _playbackRms.value = PcmAudioUtils.computeNormalizedRms(frame.pcmBytes)

                // Re-check epoch immediately before writing to hardware buffer
                if (!playbackQueue.isCurrentEpoch(frame.epoch)) {
                    continue
                }

                var offset = 0
                val step = 1920 // ~40ms at 24kHz 16-bit mono
                while (offset < frame.pcmBytes.size && playbackQueue.isCurrentEpoch(frame.epoch)) {
                    val count = (frame.pcmBytes.size - offset).coerceAtMost(step)
                    val written = track.write(frame.pcmBytes, offset, count)
                    if (written <= 0) {
                        if (written < 0) {
                            Log.w(TAG, "AudioTrack.write returned $written")
                        }
                        break
                    }
                    offset += written
                }

                // Clear active flag cleanly when queue becomes empty
                if (playbackQueue.tryReceiveCurrent() == null) {
                    _playbackRms.value = 0f
                    _isPlaybackActive.value = false
                }
            }
        } catch (_: CancellationException) {
            // Normal stop
        } catch (e: Exception) {
            Log.w(TAG, "Playback loop ended: ${e.localizedMessage}")
        } finally {
            _playbackRms.value = 0f
            _isPlaybackActive.value = false
        }
    }

    fun currentPlaybackEpoch(): Long = playbackQueue.activeEpoch()

    fun enqueuePlayback(pcmBytes: ByteArray, epoch: Long = playbackQueue.activeEpoch()) {
        if (pcmBytes.isEmpty()) return
        playbackQueue.enqueue(pcmBytes, expectedEpoch = epoch)
    }

    /**
     * Hard barge-in / interruption:
     * Immediately advances the playback epoch, purges all queued PCM chunks,
     * pauses and flushes the underlying AudioTrack hardware buffer so zero stale audio continues.
     */
    fun interruptPlayback(): Long {
        val nextEpoch = playbackQueue.interrupt()
        _playbackRms.value = 0f
        _isPlaybackActive.value = false
        val track = audioTrack
        if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
                track.flush()
            } catch (e: Exception) {
                Log.w(TAG, "AudioTrack flush during interruption failed: ${e.localizedMessage}")
            }
        }
        return nextEpoch
    }

    fun setMicMuted(muted: Boolean) {
        micMuted = muted
        if (muted) {
            _micRms.value = 0f
        }
    }

    fun isMicMuted(): Boolean = micMuted

    private fun requestAudioFocusSafely() {
        val am = audioManager ?: return
        try {
            if (previousAudioMode == null) {
                previousAudioMode = am.mode
            }
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(audioFocusListener)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
            }
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (e: Exception) {
            Log.w(TAG, "AudioFocus request skipped: ${e.localizedMessage}")
        }
    }

    private fun abandonAudioFocusSafely() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
                focusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusListener)
            }
            previousAudioMode?.let { am.mode = it }
            previousAudioMode = null
            hasAudioFocus = false
        } catch (_: Exception) {
        }
    }

    fun stop() {
        micMuted = false
        recordJob?.cancel()
        recordJob = null
        playbackJob?.cancel()
        playbackJob = null

        playbackQueue.close()
        _micRms.value = 0f
        _playbackRms.value = 0f
        _isPlaybackActive.value = false

        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null

        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null

        try {
            audioRecord?.let { rec ->
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        } catch (_: Exception) {
        }
        audioRecord = null

        try {
            audioTrack?.let { track ->
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
                track.release()
            }
        } catch (_: Exception) {
        }
        audioTrack = null

        abandonAudioFocusSafely()
    }
}
