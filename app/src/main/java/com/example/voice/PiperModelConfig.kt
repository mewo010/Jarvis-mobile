package com.example.voice

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Parser for a Piper voice `.onnx.json` config file.
 *
 * Only the fields the on-device engine needs are read:
 *  - `audio.sample_rate` (22050 Hz for the J.A.R.V.I.S. medium voice)
 *  - `phoneme_id_map` (espeak IPA symbol -> model input ids, 157 symbols for jarvis-medium)
 *  - `inference.{noise_scale,length_scale,noise_w}`
 *  - `num_speakers` / `speaker_id_map` (0/empty for this voice)
 *
 * Parsing deliberately uses the kotlinx.serialization Json *runtime* only (no compiler
 * plugin), so the same code path is exercised by plain JVM unit tests.
 */
data class PiperModelConfig(
    val dataset: String,
    val sampleRate: Int,
    val phonemeIdMap: Map<String, Int>,
    val noiseScale: Float,
    val lengthScale: Float,
    val noiseW: Float,
    val numSpeakers: Int,
    val speakerIdMap: Map<String, Int>,
    val espeakVoice: String?,
    val quality: String?
) {
    val bosId: Int get() = phonemeIdMap["^"] ?: 1
    val eosId: Int get() = phonemeIdMap["$"] ?: 2
    val padId: Int get() = phonemeIdMap["_"] ?: 0

    /**
     * Builds the int64 phoneme id sequence Piper expects: BOS, one id per phoneme with the
     * pad symbol interleaved, then EOS. Unknown symbols are dropped instead of failing so a
     * partially recognised word still speaks.
     */
    fun phonemeIds(phonemes: List<String>, addBos: Boolean = true): LongArray {
        val ids = ArrayList<Long>(phonemes.size * 2 + 3)
        fun add(id: Int) {
            ids.add(id.toLong())
            ids.add(padId.toLong())
        }
        if (addBos) add(bosId)
        for (symbol in phonemes) {
            val id = phonemeIdMap[symbol] ?: continue
            add(id)
        }
        add(eosId)
        return ids.toLongArray()
    }
}

object PiperModelConfigParser {
    fun parse(rawJson: String): PiperModelConfig {
        val root = Json.parseToJsonElement(rawJson) as? JsonObject
            ?: throw IllegalArgumentException("Piper config is not a JSON object")

        val audio = root.obj("audio")
        val sampleRate = audio?.int("sample_rate") ?: 0
        if (sampleRate <= 0) {
            throw IllegalArgumentException("Piper config is missing audio.sample_rate")
        }

        // jarvis-medium.onnx.json has an empty `phoneme_map` and a populated `phoneme_id_map`;
        // `phoneme_type` is "espeak" and every id-map key is a single IPA code point.
        val phonemeIdMap = root.obj("phoneme_id_map")?.toIntMap()
            ?.takeIf { it.isNotEmpty() }
            ?: root.obj("phoneme_map")?.toIntMap()
            ?: emptyMap()
        if (phonemeIdMap.isEmpty()) {
            throw IllegalArgumentException("Piper config is missing phoneme_id_map")
        }

        val inference = root.obj("inference")

        return PiperModelConfig(
            dataset = root.string("dataset") ?: "unknown",
            sampleRate = sampleRate,
            phonemeIdMap = phonemeIdMap,
            noiseScale = inference?.float("noise_scale") ?: 0.667f,
            lengthScale = inference?.float("length_scale") ?: 1.0f,
            noiseW = inference?.float("noise_w") ?: 0.8f,
            numSpeakers = root.int("num_speakers") ?: 1,
            speakerIdMap = root.obj("speaker_id_map")?.toIntMap() ?: emptyMap(),
            espeakVoice = root.obj("espeak")?.string("voice"),
            quality = audio?.string("quality")
        )
    }

    private fun JsonObject?.obj(key: String): JsonObject? = this?.get(key) as? JsonObject

    private fun JsonObject?.int(key: String): Int? =
        (this?.get(key) as? JsonPrimitive)?.intOrNull

    private fun JsonObject?.float(key: String): Float? =
        (this?.get(key) as? JsonPrimitive)?.floatOrNull

    private fun JsonObject?.string(key: String): String? {
        val primitive = this?.get(key) as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun JsonObject.toIntMap(): Map<String, Int> {
        val result = LinkedHashMap<String, Int>(size)
        for ((symbol, value) in this) {
            // Piper stores each symbol as a single-element list, e.g. "a": [14].
            val id = when (value) {
                is JsonArray -> (value.firstOrNull() as? JsonPrimitive)?.intOrNull
                is JsonPrimitive -> value.intOrNull
                else -> null
            }
            if (id != null) result[symbol] = id
        }
        return result
    }
}

/**
 * Lightweight English grapheme-to-phoneme mapper for Piper's `en_GB` espeak model.
 *
 * This is intentionally NOT a full eSpeak-NG port: it is a pure-Kotlin rule table that emits
 * IPA symbols in the exact alphabet of `jarvis-medium.onnx.json`, followed by the voice's
 * primary-stress mark (`ˈ`, U+02C8, id 120). Every symbol is validated against the voice's own
 * `phoneme_id_map` so anything it cannot pronounce is dropped rather than sent as junk ids.
 *
 * Notes on matching the real voice:
 *  - `phoneme_id_map` in jarvis-medium contains only single code points (157 keys, including
 *    `ˈ` 120, `ˌ` 121 and `ː` 122), so multi-letter phonemes such as /aɪ/ or /tʃ/ are emitted as
 *    their individual symbols — exactly what espeak-ng does (`maɪ`, `tʃɜːtʃ`).
 *  - Both `ɡ` (U+0261, id 66) and ASCII `g` (id 154) exist; the IPA `ɡ` is used for hard g.
 *  - Keeping this in Kotlin means no eSpeak-NG JNI binary, so no native SDK setup, every ABI
 *    works, and the JVM unit tests cover it. Pronunciation is rule-based, so irregular English
 *    words can sound approximate — Android system TTS remains the alternative.
 */
object PiperPhonemizer {

    /**
     * Ordered digraph/trigraph rules. Multi-character results are expanded to single IPA
     * symbols by [emit], because the voice's id map contains no multi-code-point keys.
     */
    private val multiSymbolRules: List<Pair<String, String>> = listOf(
        "ough" to "ɔː",
        "augh" to "ɔː",
        "tion" to "ʃən",
        "sion" to "ʒən",
        "ight" to "aɪt",
        "tch" to "tʃ",
        "dge" to "dʒ",
        "ear" to "ɪə",
        "our" to "aʊə",
        "air" to "ɛə",
        "ore" to "ɔː",
        "ure" to "jʊə",
        "sh" to "ʃ",
        "ch" to "tʃ",
        "ph" to "f",
        "wh" to "w",
        "ck" to "k",
        "ng" to "ŋ",
        "qu" to "kw",
        "gh" to "",
        "ee" to "iː",
        "ea" to "iː",
        "oo" to "uː",
        "ou" to "aʊ",
        "ow" to "aʊ",
        "oi" to "ɔɪ",
        "oy" to "ɔɪ",
        "ai" to "eɪ",
        "ay" to "eɪ",
        "ey" to "eɪ",
        "au" to "ɔː",
        "aw" to "ɔː",
        "ei" to "eɪ",
        "ie" to "iː",
        "ar" to "ɑː",
        "er" to "ɜː",
        "ir" to "ɜː",
        "ur" to "ɜː",
        "or" to "ɔː"
    )

    private val singleSymbolRules: Map<String, String> = mapOf(
        "a" to "æ",
        "b" to "b",
        "c" to "k",
        "d" to "d",
        "e" to "ɛ",
        "f" to "f",
        "g" to "ɡ",
        "h" to "h",
        "i" to "ɪ",
        "j" to "dʒ",
        "k" to "k",
        "l" to "l",
        "m" to "m",
        "n" to "n",
        "o" to "ɒ",
        "p" to "p",
        "q" to "k",
        "r" to "ɹ",
        "s" to "s",
        "t" to "t",
        "u" to "ʌ",
        "v" to "v",
        "w" to "w",
        "x" to "ks",
        "y" to "i",
        "z" to "z"
    )

    /** Whole-word pronunciations for the assistant's most frequent (and irregular) words. */
    private val wordOverrides: Map<String, String> = mapOf(
        "a" to "ə",
        "an" to "ən",
        "the" to "ðə",
        "to" to "tə",
        "of" to "ʌv",
        "and" to "ænd",
        "is" to "ɪz",
        "are" to "ɑː",
        "was" to "wɒz",
        "were" to "wɜː",
        "i" to "aɪ",
        "you" to "juː",
        "your" to "jɔː",
        "my" to "maɪ",
        "we" to "wiː",
        "they" to "ðeɪ",
        "it" to "ɪt",
        "not" to "nɒt",
        "have" to "hæv",
        "has" to "hæz",
        "do" to "duː",
        "does" to "dʌz",
        "for" to "fɔː",
        "with" to "wɪð",
        "this" to "ðɪs",
        "that" to "ðæt",
        "these" to "ðiːz",
        "those" to "ðəʊz",
        "there" to "ðɛə",
        "their" to "ðɛə",
        "here" to "hɪə",
        "where" to "wɛə",
        "one" to "wʌn",
        "once" to "wʌns",
        "zero" to "zˈɪərəʊ",
        "two" to "tuː",
        "three" to "θriː",
        "four" to "fɔː",
        "five" to "faɪv",
        "six" to "sɪks",
        "seven" to "sˈɛvən",
        "eight" to "eɪt",
        "nine" to "naɪn",
        "jarvis" to "dʒˈɑːvɪs",
        "sir" to "sɜː",
        "hello" to "həlˈəʊ",
        "sorry" to "sˈɒɹi",
        "yes" to "jɛs",
        "okay" to "əʊkˈeɪ",
        "ok" to "əʊkˈeɪ",
        "online" to "ɒnlˈaɪn",
        "offline" to "ɒflˈaɪn",
        "ready" to "ɹˈɛdi",
        "complete" to "kəmplˈiːt",
        "completed" to "kəmplˈiːtɪd",
        "error" to "ˈɛɹə",
        "warning" to "wˈɔːnɪŋ",
        "memory" to "mˈɛməɹi",
        "project" to "pɹˈɒdʒɛkt",
        "system" to "sˈɪstəm"
    )

    /** Function words that espeak-ng leaves unstressed. */
    private val unstressedWords: Set<String> = setOf(
        "a", "an", "the", "of", "to", "and", "is", "are", "was", "were", "for", "in", "on",
        "at", "it", "as", "with", "or", "but", "be", "been", "am", "i", "you", "he", "she",
        "we", "they", "me", "him", "her", "us", "them", "my", "your", "his", "its", "our",
        "their", "from", "by", "so", "if", "then", "than", "can", "could", "would", "should",
        "will", "have", "has", "had", "do", "does", "did", "not", "there", "here", "that",
        "this", "these", "those", "just", "some", "any", "and"
    )

    private val stressSuffixes: List<String> = listOf(
        "tion", "sion", "ic", "ical", "ity", "ify", "ial", "ious", "ient", "ian", "ese", "oon"
    )

    /** Common unstressed first syllables (a-BOUT, be-FORE, com-PU-ter). */
    private val unstressedPrefixes: List<String> = listOf(
        "be", "de", "re", "pre", "con", "com", "ex", "in", "un", "pro", "sup", "per", "ac",
        "ad", "ob", "sub", "trans", "en", "em"
    )

    private val vowelSymbols: Set<String> = setOf(
        "a", "æ", "ɐ", "ɑ", "ɒ", "ɔ", "ə", "ɛ", "ɜ", "ɘ", "ɪ", "i", "ʊ", "u", "ʌ", "e", "o", "ɚ"
    )

    private val vowelLetters: Set<Char> = setOf('a', 'e', 'i', 'o', 'u', 'y')

    private val softFollow: Set<Char> = setOf('e', 'i', 'y')

    private val voicedLetters: Set<Char> = setOf(
        'a', 'e', 'i', 'o', 'u', 'y', 'b', 'd', 'g', 'l', 'm', 'n', 'r', 'v', 'w', 'z'
    )

    /** Words with a hard g even though "g" is followed by e/i/y (the soft-g rule is a guess). */
    private val hardGWwords: Set<String> = setOf(
        "get", "gets", "getting", "give", "gives", "given", "gift", "girl", "gear", "geese",
        "begin", "begins", "forget", "together", "again", "target", "gigabyte", "gigabytes"
    )

    private val voicedThWords: Set<String> = setOf(
        "the", "this", "that", "these", "those", "they", "them", "their", "there", "then",
        "than", "though", "thus", "thy", "thee", "brother", "mother", "father", "other",
        "another", "weather", "either", "neither", "whether", "rather", "gather", "together",
        "bother", "smooth", "breathe", "bathe", "clothes", "without", "within"
    )

    private val digitWords: Map<Char, String> = mapOf(
        '0' to "zero", '1' to "one", '2' to "two", '3' to "three", '4' to "four",
        '5' to "five", '6' to "six", '7' to "seven", '8' to "eight", '9' to "nine"
    )

    private val punctuation = ",.;:!?'\"()".toSet()

    /**
     * Converts [text] into a flat list of IPA phoneme symbols filtered to [available]
     * (the keys of the voice's `phoneme_id_map`). Words are separated by a single space, and
     * the sentence gets a trailing full stop so Piper produces natural pausing.
     */
    fun phonemize(text: String, available: Set<String>): List<String> {
        if (text.isBlank() || available.isEmpty()) return emptyList()
        val phonemes = ArrayList<String>()
        val lower = text.lowercase()

        var index = 0
        var pendingSpace = false
        while (index < lower.length) {
            val ch = lower[index]
            when {
                ch.isWhitespace() -> {
                    pendingSpace = phonemes.isNotEmpty()
                    index++
                }

                ch in punctuation -> {
                    if (ch != '\'' && ch != '"' && ch != '(' && ch != ')') {
                        appendSymbol(phonemes, ch.toString(), available)
                        pendingSpace = false
                    }
                    index++
                }

                ch.isDigit() -> {
                    if (pendingSpace) appendSymbol(phonemes, " ", available)
                    pendingSpace = false
                    val word = digitWords[ch]
                    if (word != null) {
                        wordToPhonemes(word).forEach { appendSymbol(phonemes, it, available) }
                    } else {
                        appendSymbol(phonemes, ch.toString(), available)
                    }
                    index++
                }

                ch.isLetter() -> {
                    if (pendingSpace) appendSymbol(phonemes, " ", available)
                    pendingSpace = false
                    var end = index + 1
                    while (end < lower.length && (lower[end].isLetter() || lower[end] == '\'')) end++
                    val word = lower.substring(index, end).replace("'", "")
                    wordToPhonemes(word).forEach { appendSymbol(phonemes, it, available) }
                    index = end
                }

                else -> index++
            }
        }

        if (phonemes.isNotEmpty() && phonemes.last() !in setOf(".", "?", "!")) {
            appendSymbol(phonemes, ".", available)
        }
        return phonemes
    }

    private fun wordToPhonemes(word: String): List<String> {
        if (word.isEmpty()) return emptyList()
        wordOverrides[word]?.let { ipa ->
            val out = ArrayList<String>(ipa.length)
            emit(out, ipa)
            return out
        }

        val trimmed = dropSilentE(word)
        val base = ArrayList<String>(trimmed.length + 4)
        var i = 0
        while (i < trimmed.length) {
            val remaining = trimmed.substring(i)
            val digraph = multiSymbolRules.firstOrNull { remaining.startsWith(it.first) }
            if (digraph != null) {
                emit(base, digraph.second)
                i += digraph.first.length
                continue
            }

            val ch = trimmed[i]
            val next: Char? = trimmed.getOrNull(i + 1)
            val prev: Char? = trimmed.getOrNull(i - 1)
            when {
                ch == 't' && next == 'h' -> {
                    emit(base, if (isVoicedTh(word)) "ð" else "θ")
                    i += 2
                }

                ch == 'c' && next != null && next in softFollow -> {
                    emit(base, "s") // city, centre, cycle
                    i++
                }

                ch == 'g' && next != null && next in softFollow &&
                    trimmed.length > 3 && word !in hardGWwords -> {
                    emit(base, "dʒ") // gem, giant
                    i++
                }

                ch == 'y' && i == 0 && next != null && next in vowelLetters -> {
                    emit(base, "j") // yes, you, year
                    i++
                }

                ch == 's' && i == trimmed.length - 1 && prev != null && prev in voicedLetters -> {
                    emit(base, "z") // dogs, runs, tasks -> /s/
                    i++
                }

                else -> {
                    emit(base, singleSymbolRules[ch.toString()] ?: ch.toString())
                    i++
                }
            }
        }
        return withPrimaryStress(word, base)
    }

    /**
     * Inserts espeak-ng's primary stress mark `ˈ` immediately before the stressed vowel, which
     * is how Piper's `en_GB` voices are trained. Without it the voice sounds flat and mis-stresses
     * multi-syllable words.
     */
    private fun withPrimaryStress(word: String, base: List<String>): List<String> {
        if (base.isEmpty() || word in unstressedWords) return base
        val nuclei = base.indices.filter { base[it] in vowelSymbols }
        if (nuclei.isEmpty()) return base

        val stressAt = when {
            nuclei.size == 1 -> nuclei.first()
            stressSuffixes.any { word.endsWith(it) } -> nuclei.last()
            nuclei.size >= 2 && isPrefixed(word) -> nuclei[1]
            else -> nuclei.first()
        }

        val out = ArrayList<String>(base.size + 1)
        out.addAll(base.subList(0, stressAt))
        out.add("ˈ")
        out.addAll(base.subList(stressAt, base.size))
        return out
    }

    private fun isPrefixed(word: String): Boolean {
        if (word.length <= 4) return false
        if (word.startsWith("a") && word.length > 4) return true
        return unstressedPrefixes.any { word.startsWith(it) }
    }

    /** make -> mak, but keep "free", "pie", "table" and lone "be"/"the"-style words intact. */
    private fun dropSilentE(word: String): String {
        if (word.length <= 3) return word
        if (!word.endsWith("e")) return word
        if (word.endsWith("ee") || word.endsWith("ie") || word.endsWith("le")) return word
        return word.dropLast(1)
    }

    private fun isVoicedTh(word: String): Boolean =
        word in voicedThWords || "ther" in word

    /** Adds every code point of [ipa] as its own symbol, matching the voice's id map keys. */
    private fun emit(target: MutableList<String>, ipa: String) {
        ipa.forEach { target.add(it.toString()) }
    }

    private fun appendSymbol(target: MutableList<String>, symbol: String, available: Set<String>) {
        if (symbol in available) {
            target.add(symbol)
            return
        }
        // Fall back to the individual characters when a compound symbol is missing.
        if (symbol.length > 1) {
            symbol.forEach { char ->
                val single = char.toString()
                if (single in available) target.add(single)
            }
        }
    }
}
