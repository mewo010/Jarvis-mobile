package com.example.voice

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * One file entry from the Hugging Face model tree API
 * (`/api/models/<repo>/tree/<revision>?recursive=true`).
 */
data class PiperModelAsset(
    val path: String,
    val sizeBytes: Long,
    val sha256: String? = null
) {
    val fileName: String get() = path.substringAfterLast('/')

    val isOnnxWeights: Boolean get() = path.endsWith(".onnx")
    val isOnnxConfig: Boolean get() = path.endsWith(".onnx.json")
    val isTrainingCheckpoint: Boolean
        get() = path.endsWith(".ckpt") || path.endsWith(".pt") || path.endsWith(".safetensors")

    /** Only the two inference files are ever downloaded; samples/cards/checkpoints are ignored. */
    val isInferenceFile: Boolean
        get() = !isTrainingCheckpoint && (isOnnxWeights || isOnnxConfig)
}

/**
 * Pure helpers for locating the J.A.R.V.I.S. Piper voice in `jgkawell/jarvis` and for
 * validating the files on disk. No Android types, so all of this is unit-testable.
 */
object PiperModelAssets {
    const val REPO_ID = "jgkawell/jarvis"
    const val REVISION = "main"
    const val QUALITY = "medium"

    /** Paths inside the repo, verified through the Hugging Face API (no `.ckpt` downloads). */
    const val ONNX_REMOTE_PATH = "en/en_GB/jarvis/medium/jarvis-medium.onnx"
    const val CONFIG_REMOTE_PATH = "en/en_GB/jarvis/medium/jarvis-medium.onnx.json"

    const val ONNX_FILE_NAME = "jarvis-medium.onnx"
    const val CONFIG_FILE_NAME = "jarvis-medium.onnx.json"

    /** Anything smaller than this is an error page or a truncated download, not a real voice. */
    const val MIN_ONNX_BYTES = 1_000_000L

    fun treeApiUrl(revision: String = REVISION): String =
        "https://huggingface.co/api/models/$REPO_ID/tree/$revision?recursive=true"

    fun resolveUrl(remotePath: String, revision: String = REVISION): String =
        "https://huggingface.co/$REPO_ID/resolve/$revision/$remotePath"

    /**
     * Parses the tree API response, keeping file entries only (directories are skipped).
     * LFS entries expose the stored file's SHA-256 in `lfs.oid`, which is what the
     * downloader verifies after transfer.
     */
    fun parseTree(rawJson: String): List<PiperModelAsset> {
        val root = try {
            Json.parseToJsonElement(rawJson) as? JsonArray
        } catch (e: Exception) {
            throw IllegalArgumentException("Unexpected Hugging Face tree response: ${e.localizedMessage}")
        } ?: throw IllegalArgumentException("Unexpected Hugging Face tree response")

        return root.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
            if (type != null && type != "file") return@mapNotNull null
            val path = (obj["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val size = (obj["size"] as? JsonPrimitive)?.longOrNull ?: 0L
            val sha256 = (obj["lfs"] as? JsonObject)
                ?.let { it["oid"] as? JsonPrimitive }
                ?.contentOrNull
            PiperModelAsset(path = path, sizeBytes = size, sha256 = sha256)
        }
    }

    /**
     * Picks the single `.onnx` weights file plus its `.onnx.json` config, preferring the
     * requested quality and never returning a training checkpoint.
     */
    fun selectInferenceAssets(
        assets: List<PiperModelAsset>,
        preferredQuality: String = QUALITY
    ): List<PiperModelAsset> {
        val inference = assets.filter { it.isInferenceFile }
        if (inference.isEmpty()) return emptyList()

        val preferred = inference.filter { "/$preferredQuality/" in it.path }
        val pool = if (preferred.any { it.isOnnxWeights }) preferred else inference

        val onnx = pool.firstOrNull { it.isOnnxWeights } ?: return emptyList()
        val config = pool.firstOrNull { it.isOnnxConfig && it.path == onnx.path + ".json" }
            ?: pool.firstOrNull { it.isOnnxConfig }
            ?: return listOf(onnx)
        return listOf(onnx, config)
    }

    fun defaultRemoteAssets(): List<PiperModelAsset> = listOf(
        PiperModelAsset(ONNX_REMOTE_PATH, sizeBytes = 63_511_038L),
        PiperModelAsset(CONFIG_REMOTE_PATH, sizeBytes = 7_266L)
    )
}

/**
 * Filesystem view of the downloaded voice: `filesDir/voices/jarvis/<model>.onnx`.
 * Split out from the downloader so install/validate/delete logic can be tested with a
 * plain temporary directory.
 */
class PiperVoiceFiles(val directory: File) {
    val onnxFile: File = File(directory, PiperModelAssets.ONNX_FILE_NAME)
    val configFile: File = File(directory, PiperModelAssets.CONFIG_FILE_NAME)
    val onnxTempFile: File = File(directory, "${PiperModelAssets.ONNX_FILE_NAME}.tmp")
    val configTempFile: File = File(directory, "${PiperModelAssets.CONFIG_FILE_NAME}.tmp")

    fun isInstalled(): Boolean =
        onnxFile.isFile &&
            onnxFile.length() >= PiperModelAssets.MIN_ONNX_BYTES &&
            configFile.isFile &&
            configFile.length() > 0L

    fun bytesOnDisk(): Long =
        listOf(onnxFile, configFile).sumOf { if (it.isFile) it.length() else 0L }

    fun readConfig(): PiperModelConfig? {
        if (!isInstalled()) return null
        return try {
            PiperModelConfigParser.parse(configFile.readText())
        } catch (e: Exception) {
            null
        }
    }

    fun delete(): Long {
        val removed = bytesOnDisk()
        listOf(onnxFile, configFile, onnxTempFile, configTempFile).forEach { file ->
            runCatching { if (file.exists()) file.delete() }
        }
        return removed
    }
}

/** What the PiPPER downloader is currently doing, rendered by Core → System. */
sealed interface PiperModelState {
    data object NotDownloaded : PiperModelState

    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : PiperModelState {
        val fraction: Float
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
    }

    data class Ready(
        val bytesOnDisk: Long,
        val sampleRate: Int
    ) : PiperModelState

    data class Error(val message: String) : PiperModelState
}

/**
 * Decides which TTS engine to actually use. Selected-but-uninstalled Piper (or a voice that
 * failed to initialise) always degrades to the Android system engine instead of silence.
 */
object PiperVoiceAvailability {
    const val ENGINE_AUTO = "AUTO"
    const val ENGINE_ANDROID = "ANDROID_TTS"
    const val ENGINE_PIPER = "PIPER_JARVIS_ONNX"

    /**
     * An explicitly selected Piper engine still resolves to Android TTS while the model is
     * absent, so the app never hands text to an engine that cannot speak it.
     */
    fun resolveEngine(preference: String, piperInstalled: Boolean): String = when {
        preference == ENGINE_ANDROID -> ENGINE_ANDROID
        else -> if (piperInstalled) ENGINE_PIPER else ENGINE_ANDROID
    }

    fun shouldUsePiper(preference: String, piperInstalled: Boolean, piperInitialized: Boolean): Boolean =
        resolveEngine(preference, piperInstalled) == ENGINE_PIPER && piperInitialized
}
