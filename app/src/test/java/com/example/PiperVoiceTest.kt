package com.example

import com.example.voice.PiperModelAssets
import com.example.voice.PiperModelConfigParser
import com.example.voice.PiperModelState
import com.example.voice.PiperPhonemizer
import com.example.voice.PiperVoiceAvailability
import com.example.voice.PiperVoiceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * JVM tests for the offline J.A.R.V.I.S. (Piper ONNX) voice plumbing that does not need
 * Android: `.onnx.json` parsing, phoneme-id mapping, Hugging Face asset filtering and the
 * graceful fallback behaviour when the model is missing.
 */
class PiperVoiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val realConfigJson = """
        {
          "dataset": "jarvis-medium",
          "audio": { "sample_rate": 22050, "quality": "medium" },
          "espeak": { "voice": "en-gb-x-rp" },
          "language": { "code": "en_GB" },
          "inference": { "noise_scale": 0.667, "length_scale": 1.15, "noise_w": 0.8 },
          "phoneme_type": "espeak",
          "num_symbols": 256,
          "num_speakers": 1,
          "speaker_id_map": {},
          "phoneme_id_map": {
            "_": [0],
            "^": [1],
            "$": [2],
            " ": [3],
            ".": [10],
            "a": [14],
            "b": [15],
            "d": [17],
            "e": [18],
            "h": [20],
            "i": [21],
            "j": [22],
            "k": [23],
            "l": [24],
            "m": [25],
            "n": [26],
            "o": [27],
            "p": [28],
            "r": [30],
            "s": [31],
            "t": [32],
            "u": [33],
            "v": [34],
            "w": [35],
            "z": [38],
            "æ": [39],
            "ɒ": [52],
            "ɔ": [54],
            "ə": [59],
            "ɛ": [61],
            "ɜ": [62],
            "ɪ": [74],
            "ŋ": [44],
            "ɹ": [88],
            "ʃ": [96],
            "ʊ": [100],
            "ʌ": [102],
            "ʒ": [108],
            "ɡ": [66],
            "θ": [126],
            "ː": [122]
          }
        }
    """.trimIndent()

    /**
     * Every one of the 157 `phoneme_id_map` keys in the real `jarvis-medium.onnx.json`
     * (fetched from `jgkawell/jarvis` through the Hugging Face API).
     */
    private val realVoiceSymbols: Set<String> =
        " !\"#\$'(),-.0123456789:;?X^_abcdefghijklmnopqrstuvwxyzæçðøħŋœǀǁǂǃɐɑɒɓɔɕɖɗɘəɚɛɜɞɟɠɡɢɣɤɥɦɧɨɪɫɬɭɮɯɰɱɲɳɴɵɶɸɹɺɻɽɾʀʁʂʃʄʈʉʊʋʌʍʎʏʐʑʒʔʕʘʙʛʜʝʟʡʢʦʰʲˈˌːˑ˞ˤ̧̩̪̯̺̻̃βεθχᵻ↑↓ⱱ"
            .map { it.toString() }
            .toSet()

    private val treeJson = """
        [
          { "type": "directory", "oid": "abc", "size": 0, "path": "en/en_GB/jarvis/medium" },
          { "type": "file", "size": 998167108, "path": "en/en_GB/jarvis/high/checkpoints/epoch=3217-step=1070550.ckpt",
            "lfs": { "oid": "c0a2e9034ac6143ffa9d5c417edb412c7a168bb8bda8ed19c6f0eb9b61665306" } },
          { "type": "file", "size": 114199011, "path": "en/en_GB/jarvis/high/jarvis-high.onnx",
            "lfs": { "oid": "9791877d9c099fabbf30be2825e011451c39b3431e21e81e866f5b6507e72993" } },
          { "type": "file", "size": 7262, "path": "en/en_GB/jarvis/high/jarvis-high.onnx.json" },
          { "type": "file", "size": 190738, "path": "en/en_GB/jarvis/high/samples/speaker_0.mp3" },
          { "type": "file", "size": 845898392, "path": "en/en_GB/jarvis/medium/checkpoints/epoch=8338-step=2012650.ckpt" },
          { "type": "file", "size": 63511038, "path": "en/en_GB/jarvis/medium/jarvis-medium.onnx",
            "lfs": { "oid": "3f6534bd4050931b4c7d16ef777bafa2d90eb1e7baa8af9358623ffe609506da" } },
          { "type": "file", "size": 7266, "path": "en/en_GB/jarvis/medium/jarvis-medium.onnx.json" }
        ]
    """.trimIndent()

    @Test
    fun parsesSampleRateAndPhonemeMapFromOnnxJson() {
        val config = PiperModelConfigParser.parse(realConfigJson)
        assertEquals(22050, config.sampleRate)
        assertEquals("jarvis-medium", config.dataset)
        assertEquals("en-gb-x-rp", config.espeakVoice)
        assertEquals(14, config.phonemeIdMap["a"])
        assertEquals(126, config.phonemeIdMap["θ"])
        assertEquals(1.15f, config.lengthScale, 0.0001f)
        assertEquals(1, config.numSpeakers)
    }

    @Test
    fun rejectsConfigWithoutSampleRateOrPhonemeMap() {
        val missingRate = """{"phoneme_id_map":{"a":[14]}}"""
        val failure = runCatching { PiperModelConfigParser.parse(missingRate) }.exceptionOrNull()
        assertNotNull(failure)
        assertTrue(failure is IllegalArgumentException)

        val missingMap = """{"audio":{"sample_rate":22050}}"""
        assertTrue(runCatching { PiperModelConfigParser.parse(missingMap) }.isFailure)
    }

    @Test
    fun buildsPiperPhonemeIdSequenceWithPadAndBoundaryTokens() {
        val config = PiperModelConfigParser.parse(realConfigJson)
        val phonemes = listOf("h", "ə", "l", "ə", "ʊ")
        val ids = config.phonemeIds(phonemes).toList()

        // BOS, then each phoneme followed by the pad id, then EOS + pad.
        assertEquals(config.bosId.toLong(), ids.first())
        assertEquals(config.padId.toLong(), ids[1])
        assertEquals(phonemes.size * 2 + 4, ids.size) // BOS+pad, 2 per phoneme, EOS+pad
        assertEquals(config.eosId.toLong(), ids[ids.size - 2])
        assertEquals(20L, ids[2]) // "h" -> 20
        assertEquals(59L, ids[4]) // "ə" -> 59
    }

    @Test
    fun phonemizerOnlyEmitsSymbolsKnownToTheVoice() {
        val config = PiperModelConfigParser.parse(realConfigJson)
        val available = config.phonemeIdMap.keys
        val phonemes = PiperPhonemizer.phonemize("Hello, Jarvis. Run diagnostics!", available)

        assertTrue(phonemes.isNotEmpty())
        assertTrue(phonemes.all { it in available })
        assertEquals(".", phonemes.last())
        assertTrue(phonemes.contains("ɹ")) // "Run" starts with the English r phoneme
    }

    @Test
    fun phonemizerAcceptsTheRealJarvisPhonemeIdMap() {
        // Mirrors the real jarvis-medium.onnx.json symbol set closely enough for the rules used.
        val available = setOf(
            " ", ".", ",", "!", "?", "'", "-", "a", "b", "c", "d", "e", "f", "g", "h", "i",
            "j", "k", "l", "m", "n", "o", "p", "q", "r", "s", "t", "u", "v", "w", "x", "y", "z",
            "æ", "ɒ", "ɔ", "ə", "ɛ", "ɜ", "ɪ", "ŋ", "ɹ", "ʃ", "ʊ", "ʌ", "ʒ", "ɡ", "θ", "ː",
            "dʒ", "tʃ", "iː", "uː", "ɑː", "aɪ", "eɪ", "ɔɪ", "aʊ", "ɪə", "ɛə"
        )
        val phonemes = PiperPhonemizer.phonemize("Sir, the reactor is stable.", available)
        assertTrue(phonemes.size > 10)
        assertTrue(phonemes.all { it in available })
        assertTrue(PiperPhonemizer.phonemize("", available).isEmpty())
        assertTrue(PiperPhonemizer.phonemize("hello", emptySet()).isEmpty())
    }

    @Test
    fun everyPhonemizerSymbolExistsInTheRealJarvisPhonemeIdMap() {
        assertEquals(157, realVoiceSymbols.size)
        listOf("ˈ", "ˌ", "ː", "ɡ", "ɹ", "ə", "ɛ", "θ", "ʃ", "ŋ").forEach { symbol ->
            assertTrue("real voice is missing $symbol", symbol in realVoiceSymbols)
        }

        val corpus = listOf(
            "Good evening, sir. All systems are online.",
            "Running diagnostics on the reactor core now.",
            "I cannot do that without your confirmation.",
            "Task complete. You have 3 new messages and 12 saved memories.",
            "The Gemini Live session is offline; switching to the system voice."
        )
        corpus.forEach { sentence ->
            val phonemes = PiperPhonemizer.phonemize(sentence, realVoiceSymbols)
            assertTrue("no phonemes produced for: $sentence", phonemes.isNotEmpty())
            val unmapped = phonemes.filter { it !in realVoiceSymbols }
            assertTrue("unmapped symbols $unmapped for: $sentence", unmapped.isEmpty())
        }
    }

    @Test
    fun phonemizerEmitsPrimaryStressImmediatelyBeforeAStressedVowel() {
        val vowels = setOf("a", "æ", "ɐ", "ɑ", "ɒ", "ɔ", "ə", "ɛ", "ɜ", "ɪ", "i", "ʊ", "u", "ʌ")
        val phonemes = PiperPhonemizer.phonemize("Jarvis, run diagnostics.", realVoiceSymbols)
        assertTrue("ˈ" in phonemes)
        phonemes.forEachIndexed { index, symbol ->
            if (symbol == "ˈ") {
                assertTrue("stress mark at end of utterance", index + 1 < phonemes.size)
                assertTrue(
                    "stress not followed by a vowel: ${phonemes.drop(index).take(4)}",
                    phonemes[index + 1] in vowels
                )
            }
        }

        // Function words stay unstressed; content words get a stress mark.
        assertFalse("ˈ" in PiperPhonemizer.phonemize("the of a", realVoiceSymbols))
        assertTrue("ˈ" in PiperPhonemizer.phonemize("reactor", realVoiceSymbols))
        assertTrue("ˈ" in PiperPhonemizer.phonemize("diagnostics", realVoiceSymbols))
    }

    @Test
    fun huggingFaceTreeKeepsOnlyInferenceFilesAndExcludesCheckpoints() {
        val assets = PiperModelAssets.parseTree(treeJson)
        assertEquals(7, assets.size)
        assertTrue(assets.none { it.path.endsWith(".mp3") && it.isInferenceFile })
        assertTrue(assets.any { it.isTrainingCheckpoint })

        val selected = PiperModelAssets.selectInferenceAssets(assets)
        assertEquals(2, selected.size)
        assertTrue(selected[0].isOnnxWeights)
        assertTrue(selected[1].isOnnxConfig)
        assertTrue(selected.all { !it.isTrainingCheckpoint })
        assertTrue(selected.all { it.path.endsWith(".onnx") || it.path.endsWith(".onnx.json") })
        assertTrue(selected.all { it.path.contains("/medium/") })
        assertEquals(63_511_038L, selected[0].sizeBytes)
        assertEquals(
            "3f6534bd4050931b4c7d16ef777bafa2d90eb1e7baa8af9358623ffe609506da",
            selected[0].sha256
        )
    }

    @Test
    fun assetSelectionPrefersRequestedQualityAndFallsBackWhenMissing() {
        val assets = PiperModelAssets.parseTree(treeJson)
        val high = PiperModelAssets.selectInferenceAssets(assets, preferredQuality = "high")
        assertTrue(high.isNotEmpty())
        assertTrue(high.all { it.path.contains("/high/") })

        val unknown = PiperModelAssets.selectInferenceAssets(assets, preferredQuality = "x_low")
        assertTrue(unknown.any { it.isOnnxWeights })

        val checkpointsOnly = assets.filter { it.isTrainingCheckpoint }
        assertTrue(PiperModelAssets.selectInferenceAssets(checkpointsOnly).isEmpty())
    }

    @Test
    fun urlsPointAtTheHuggingFaceResolveEndpoint() {
        val selected = PiperModelAssets.selectInferenceAssets(PiperModelAssets.parseTree(treeJson))
        val url = PiperModelAssets.resolveUrl(selected[0].path)
        assertTrue(url.startsWith("https://huggingface.co/jgkawell/jarvis/resolve/main/"))
        assertTrue(url.endsWith("jarvis-medium.onnx"))
        assertTrue(PiperModelAssets.treeApiUrl().contains("/api/models/jgkawell/jarvis/tree/"))
    }

    @Test
    fun voiceFilesAreNotInstalledUntilBothFilesExistAndAreComplete() {
        val files = PiperVoiceFiles(tempFolder.newFolder("voices"))

        assertFalse(files.isInstalled())
        assertNull(files.readConfig())
        assertEquals(0L, files.bytesOnDisk())

        // Config without weights must not count as installed (fallback stays active).
        files.configFile.writeText(realConfigJson)
        assertFalse(files.isInstalled())

        // A truncated weights file is rejected too.
        files.onnxFile.writeBytes(ByteArray(1024))
        assertFalse(files.isInstalled())

        files.onnxFile.writeBytes(ByteArray(PiperModelAssets.MIN_ONNX_BYTES.toInt() + 16))
        assertTrue(files.isInstalled())
        assertNotNull(files.readConfig())
        assertTrue(files.bytesOnDisk() > PiperModelAssets.MIN_ONNX_BYTES)

        val removed = files.delete()
        assertTrue(removed > 0L)
        assertFalse(files.onnxFile.exists())
        assertFalse(files.configFile.exists())
        assertFalse(files.isInstalled())
    }

    @Test
    fun deleteRemovesPartialTempDownloads() {
        val dir = tempFolder.newFolder("voices-tmp")
        val files = PiperVoiceFiles(dir)
        files.onnxTempFile.writeBytes(ByteArray(2048))
        files.configTempFile.writeText("partial")
        files.delete()
        assertFalse(files.onnxTempFile.exists())
        assertFalse(files.configTempFile.exists())
    }

    @Test
    fun fallsBackToAndroidTtsWhenPiperModelIsMissing() {
        // AUTO with no model -> Android; AUTO once downloaded -> Piper.
        assertEquals(
            PiperVoiceAvailability.ENGINE_ANDROID,
            PiperVoiceAvailability.resolveEngine(PiperVoiceAvailability.ENGINE_AUTO, piperInstalled = false)
        )
        assertEquals(
            PiperVoiceAvailability.ENGINE_PIPER,
            PiperVoiceAvailability.resolveEngine(PiperVoiceAvailability.ENGINE_AUTO, piperInstalled = true)
        )
        assertEquals(
            PiperVoiceAvailability.ENGINE_ANDROID,
            PiperVoiceAvailability.resolveEngine(PiperVoiceAvailability.ENGINE_ANDROID, piperInstalled = true)
        )

        // Selected Piper, but model absent or session failed: never speak into silence.
        assertFalse(
            PiperVoiceAvailability.shouldUsePiper(
                PiperVoiceAvailability.ENGINE_PIPER,
                piperInstalled = false,
                piperInitialized = true
            )
        )
        assertFalse(
            PiperVoiceAvailability.shouldUsePiper(
                PiperVoiceAvailability.ENGINE_PIPER,
                piperInstalled = true,
                piperInitialized = false
            )
        )
        assertTrue(
            PiperVoiceAvailability.shouldUsePiper(
                PiperVoiceAvailability.ENGINE_PIPER,
                piperInstalled = true,
                piperInitialized = true
            )
        )
    }

    @Test
    fun modelStateReportsDownloadProgress() {
        val downloading = PiperModelState.Downloading(bytesDownloaded = 10_000_000, totalBytes = 63_511_038)
        assertTrue(downloading.fraction in 0f..1f)
        assertEquals(0.5f, PiperModelState.Downloading(50, 100).fraction, 0.0001f)
        assertEquals(0f, PiperModelState.Downloading(0, 0).fraction, 0.0001f)
    }
}
