package com.example.voice

/**
 * Pure-Kotlin voice pipeline utilities adapted from streaming STT -> LLM -> TTS architecture:
 * - Cross-chunk `<think>` / `<thinking>` / `<reasoning>` tag stripping
 * - Multilingual sentence boundary splitting for low-latency streaming TTS
 * - Speakable text sanitization (removes emoji/code/markdown for TTS while preserving all scripts)
 * - Script-based language hinting so TTS follows the reply's script automatically
 */

data class VoiceTurnMetrics(
    val modelId: String,
    val firstWordSeconds: Double,
    val totalThinkSeconds: Double,
    val speakStartSeconds: Double? = null,
    val responseChars: Int = 0,
    val hiddenThoughtChars: Int = 0
)

class ReasoningFilter {
    private val openTags = listOf("<think>", "<thinking>", "<reasoning>")
    private val closeTags = listOf("</think>", "</thinking>", "</reasoning>")
    private val holdChars = (openTags + closeTags).maxOf { it.length } - 1

    private var buffer = StringBuilder()
    private var inside = false

    var hiddenChars: Int = 0
        private set

    fun feed(chunk: String): String {
        if (chunk.isEmpty()) return ""
        buffer.append(chunk)
        val out = StringBuilder()

        while (true) {
            val current = buffer.toString()
            if (inside) {
                val (idx, tag) = firstTagOf(current, closeTags)
                if (idx < 0) break
                hiddenChars += idx + tag.length
                buffer = StringBuilder(current.substring(idx + tag.length))
                inside = false
            } else {
                val (idx, tag) = firstTagOf(current, openTags)
                if (idx < 0) break
                out.append(current.substring(0, idx))
                buffer = StringBuilder(current.substring(idx + tag.length))
                inside = true
            }
        }

        val remaining = buffer.toString()
        if (inside) {
            if (remaining.length > holdChars) {
                val drop = remaining.length - holdChars
                hiddenChars += drop
                buffer = StringBuilder(remaining.substring(drop))
            }
            return out.toString()
        }

        if (remaining.length > holdChars) {
            val safeLen = remaining.length - holdChars
            out.append(remaining.substring(0, safeLen))
            buffer = StringBuilder(remaining.substring(safeLen))
        }
        return out.toString()
    }

    fun flush(): String {
        val remaining = buffer.toString()
        buffer.clear()
        return if (inside) {
            hiddenChars += remaining.length
            inside = false
            ""
        } else {
            remaining
        }
    }

    private fun firstTagOf(text: String, tags: List<String>): Pair<Int, String> {
        var bestIdx = -1
        var bestTag = ""
        for (tag in tags) {
            val idx = text.indexOf(tag, ignoreCase = true)
            if (idx >= 0 && (bestIdx < 0 || idx < bestIdx)) {
                bestIdx = idx
                bestTag = tag
            }
        }
        return bestIdx to bestTag
    }
}

class StreamingSentenceSplitter(
    private val maxCharsWithoutPunctuation: Int = 260
) {
    private val buffer = StringBuilder()
    private val sentenceEndRegex = Regex("""(?<=[.!?…])\s+|(?<=[。！？؟۔।])\s*""")

    fun feed(chunk: String): List<String> {
        if (chunk.isEmpty()) return emptyList()
        buffer.append(chunk)
        val ready = mutableListOf<String>()

        while (true) {
            val text = buffer.toString()
            val match = sentenceEndRegex.find(text) ?: break
            val piece = text.substring(0, match.range.last + 1).trim()
            if (piece.isNotEmpty()) {
                ready.add(piece)
            }
            buffer.delete(0, match.range.last + 1)
        }

        while (buffer.length > maxCharsWithoutPunctuation) {
            val text = buffer.toString()
            val cut = text.lastIndexOf(' ', maxCharsWithoutPunctuation).let {
                if (it > 0) it else maxCharsWithoutPunctuation
            }
            val piece = text.substring(0, cut).trim()
            if (piece.isNotEmpty()) {
                ready.add(piece)
            }
            val deleteEnd = if (cut < text.length && text[cut] == ' ') cut + 1 else cut
            buffer.delete(0, deleteEnd)
        }

        return ready
    }

    fun flush(): String {
        val tail = buffer.toString().trim()
        buffer.clear()
        return tail
    }
}

object SpeakableTextSanitizer {
    private val codeBlockRegex = Regex("""```[\s\S]*?```""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)\]\((https?://[^)]+)\)""")
    private val markdownNoiseRegex = Regex("""[`*_#>|~]""")
    // Narrow emoji/symbol ranges only — never strips CJK, Arabic, Hebrew, Cyrillic, etc.
    private val unspeakableSymbolsRegex = Regex(
        """[\x{1F000}-\x{1FBFF}\u2600-\u27BF\u2190-\u21FF\u2B00-\u2BFF\uFE00-\uFE0F\u200D\u2122\u2139\u2049\u203C]+"""
    )
    private val multiSpaceRegex = Regex("""[ \t]{2,}""")

    fun sanitize(raw: String): String {
        if (raw.isBlank()) return ""
        val withoutCode = codeBlockRegex.replace(raw, " Code block available on screen. ")
        val withoutLinks = markdownLinkRegex.replace(withoutCode, "$1")
        val withoutMd = markdownNoiseRegex.replace(withoutLinks, " ")
        val withoutEmoji = unspeakableSymbolsRegex.replace(withoutMd, " ")
        return multiSpaceRegex.replace(withoutEmoji, " ").trim()
    }

    /**
     * Best-effort ISO-639-1 script hint so multilingual TTS picks a matching installed
     * voice when the user or model switches scripts (without needing an ML detector).
     */
    fun detectScriptLanguageHint(text: String): String? {
        var hebrew = 0
        var arabic = 0
        var cyrillic = 0
        var japaneseKana = 0
        var hangul = 0
        var cjk = 0
        var latin = 0

        for (ch in text) {
            val cp = ch.code
            when {
                cp in 0x0590..0x05FF -> hebrew++
                cp in 0x0600..0x06FF -> arabic++
                cp in 0x0400..0x04FF -> cyrillic++
                cp in 0x3040..0x30FF -> japaneseKana++
                cp in 0xAC00..0xD7AF -> hangul++
                cp in 0x4E00..0x9FFF -> cjk++
                ch in 'A'..'Z' || ch in 'a'..'z' -> latin++
            }
        }

        val japaneseScore = if (japaneseKana >= 2) japaneseKana + cjk else japaneseKana
        val best = maxOf(hebrew, arabic, cyrillic, japaneseScore, hangul, cjk, latin)
        if (best < 2) return null
        return when (best) {
            hebrew -> "he"
            arabic -> "ar"
            cyrillic -> "ru"
            japaneseScore -> "ja"
            hangul -> "ko"
            cjk -> "zh"
            else -> null
        }
    }
}
