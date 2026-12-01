package com.example.voice

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Downloads the J.A.R.V.I.S. Piper voice on demand into `filesDir/voices/jarvis/`.
 *
 * Only the two inference files from `jgkawell/jarvis` are fetched — the ~800 MB / ~1 GB
 * `.ckpt` training checkpoints are filtered out by [PiperModelAssets.selectInferenceAssets].
 * Nothing is bundled in the APK, so the app stays small until the user asks for the voice.
 *
 * Safety properties:
 *  - downloads land in `*.tmp`, are size/SHA-256 checked, then renamed atomically;
 *  - a failed or cancelled download leaves no partial model behind;
 *  - [delete] removes the voice so it can be re-downloaded.
 */
class PiperVoiceModelManager(
    context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext

    val files = PiperVoiceFiles(File(appContext.filesDir, "voices/jarvis"))

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<PiperModelState> = _state.asStateFlow()

    fun refresh(): PiperModelState {
        val current = _state.value
        if (current is PiperModelState.Downloading) return current
        val refreshed = initialState()
        _state.value = refreshed
        return refreshed
    }

    fun isInstalled(): Boolean = files.isInstalled()

    fun bytesOnDisk(): Long = files.bytesOnDisk()

    /**
     * Downloads (or re-downloads) the voice model. [force] replaces an already installed copy,
     * which is how the **Update Voice Model** button works.
     */
    suspend fun download(force: Boolean = false): Result<PiperModelState> = withContext(ioDispatcher) {
        if (!force && files.isInstalled()) {
            val ready = readyState()
            _state.value = ready
            return@withContext Result.success(ready)
        }

        try {
            files.directory.mkdirs()
            _state.value = PiperModelState.Downloading(0L, 0L)

            val assets = resolveAssets()
            val totalBytes = assets.sumOf { it.sizeBytes }
            var downloaded = 0L

            for (asset in assets) {
                val target = when {
                    asset.isOnnxWeights -> files.onnxFile
                    asset.isOnnxConfig -> files.configFile
                    else -> continue
                }
                val temp = when {
                    asset.isOnnxWeights -> files.onnxTempFile
                    else -> files.configTempFile
                }
                if (temp.exists()) temp.delete()

                downloadToFile(
                    url = PiperModelAssets.resolveUrl(asset.path),
                    target = temp,
                    expectedSize = asset.sizeBytes,
                    expectedSha256 = asset.sha256,
                ) { fileBytes ->
                    downloaded += fileBytes
                    _state.value = PiperModelState.Downloading(downloaded, totalBytes)
                }

                val minimum = if (asset.isOnnxWeights) PiperModelAssets.MIN_ONNX_BYTES else 1L
                if (temp.length() < minimum) {
                    temp.delete()
                    throw IllegalStateException(
                        "Downloaded ${asset.fileName} is only ${temp.length()} bytes (expected at least $minimum)."
                    )
                }
                if (asset.isOnnxConfig) {
                    // Reject an HTML error page or a truncated config before it becomes the live file.
                    PiperModelConfigParser.parse(temp.readText())
                }
                if (target.exists()) target.delete()
                if (!temp.renameTo(target)) {
                    throw IllegalStateException("Could not move ${asset.fileName} into place.")
                }
            }

            if (!files.isInstalled()) {
                throw IllegalStateException("Model files are incomplete after download.")
            }
            val ready = readyState()
            _state.value = ready
            Result.success(ready)
        } catch (e: Exception) {
            files.onnxTempFile.delete()
            files.configTempFile.delete()
            _state.value = PiperModelState.Error(
                e.localizedMessage ?: "Voice model download failed."
            )
            Result.failure(e)
        }
    }

    fun delete(): Long {
        val removed = files.delete()
        _state.value = initialState()
        return removed
    }

    private fun readyState(): PiperModelState {
        val config = files.readConfig()
        return PiperModelState.Ready(
            bytesOnDisk = files.bytesOnDisk(),
            sampleRate = config?.sampleRate ?: 0
        )
    }

    private fun initialState(): PiperModelState =
        if (files.isInstalled()) readyState() else PiperModelState.NotDownloaded

    /** Reads the Hugging Face tree API; falls back to the pinned paths if it is unreachable. */
    private fun resolveAssets(): List<PiperModelAsset> {
        val fallback = PiperModelAssets.defaultRemoteAssets()
        return try {
            val request = Request.Builder().url(PiperModelAssets.treeApiUrl()).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return fallback
                val body = response.body?.string() ?: return fallback
                val selected = PiperModelAssets.selectInferenceAssets(PiperModelAssets.parseTree(body))
                if (selected.isEmpty()) fallback else selected
            }
        } catch (e: Exception) {
            fallback
        }
    }

    private suspend fun downloadToFile(
        url: String,
        target: File,
        expectedSize: Long,
        expectedSha256: String?,
        onFileProgress: (Long) -> Unit
    ) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .build()

        val digest = MessageDigest.getInstance("SHA-256")
        var written = 0L

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Download failed (HTTP ${response.code}) for ${target.name}.")
            }
            val body = response.body ?: throw IllegalStateException("Empty response for ${target.name}.")

            FileOutputStream(target).use { output ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                while (body.source().read(buffer).also { read = it } != -1) {
                    coroutineContext.ensureActive()
                    output.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    written += read
                    onFileProgress(read.toLong())
                }
                output.flush()
            }
        }

        if (expectedSize > 0L && written != expectedSize) {
            target.delete()
            throw IllegalStateException(
                "${target.name} size mismatch: got $written bytes, expected $expectedSize."
            )
        }

        if (!expectedSha256.isNullOrBlank()) {
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expectedSha256, ignoreCase = true)) {
                target.delete()
                throw IllegalStateException(
                    "${target.name} checksum mismatch: got ${actual.take(16)}… expected ${expectedSha256.take(16)}…"
                )
            }
        }
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
