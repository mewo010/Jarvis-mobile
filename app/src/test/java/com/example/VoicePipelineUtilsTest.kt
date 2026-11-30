package com.example

import com.example.voice.ReasoningFilter
import com.example.voice.SpeakableTextSanitizer
import com.example.voice.StreamingSentenceSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePipelineUtilsTest {

    @Test
    fun `reasoning filter strips complete and chunked think tags`() {
        val filter = ReasoningFilter()
        val chunks = listOf(
            "<thi",
            "nk>internal plan step 1. ",
            "step 2</thin",
            "k>Hello, sir! ",
            "<reasoning>hidden check</reasoning>Systems are online."
        )
        val out = buildString {
            chunks.forEach { append(filter.feed(it)) }
            append(filter.flush())
        }
        assertEquals("Hello, sir! Systems are online.", out)
        assertTrue(filter.hiddenChars > 20)
    }

    @Test
    fun `reasoning filter handles unclosed trailing tag safely`() {
        val filter = ReasoningFilter()
        val out = buildString {
            append(filter.feed("Answer first. <thinking>trailing unclosed"))
            append(filter.flush())
        }
        assertEquals("Answer first. ", out)
        assertTrue(filter.hiddenChars > 10)
    }

    @Test
    fun `streaming sentence splitter preserves decimals and splits multilingual stops`() {
        val splitter = StreamingSentenceSplitter(maxCharsWithoutPunctuation = 80)
        val sentences = mutableListOf<String>()
        sentences += splitter.feed("Version 3.14 is ready. Second ")
        sentences += splitter.feed("sentence! שלום עולם. 日本語テスト。")
        val tail = splitter.flush()
        if (tail.isNotEmpty()) sentences += tail

        assertEquals(
            listOf(
                "Version 3.14 is ready.",
                "Second sentence!",
                "שלום עולם.",
                "日本語テスト。"
            ),
            sentences
        )
    }

    @Test
    fun `streaming sentence splitter cuts overly long unpunctuated run on word boundary`() {
        val splitter = StreamingSentenceSplitter(maxCharsWithoutPunctuation = 30)
        val out = splitter.feed("alpha beta gamma delta epsilon zeta eta theta")
        val tail = splitter.flush()
        assertTrue(out.isNotEmpty())
        assertTrue(out.first().length <= 30)
        assertEquals("alpha beta gamma delta epsilon zeta eta theta", (out + tail).joinToString(" "))
    }

    @Test
    fun `speakable text sanitizer strips emoji markdown and code blocks without breaking scripts`() {
        val raw = "Hello **Sir**! 🚀 Check [Docs](https://example.com) and ```kotlin\nval x = 1\n``` שלום مرحبا 日本語"
        val cleaned = SpeakableTextSanitizer.sanitize(raw)
        assertTrue(cleaned.contains("Hello Sir !"))
        assertTrue(cleaned.contains("Docs"))
        assertTrue(cleaned.contains("Code block available on screen."))
        assertTrue(cleaned.contains("שלום مرحبا 日本語"))
        assertTrue(!cleaned.contains("https://"))
        assertTrue(!cleaned.contains("🚀"))
    }

    @Test
    fun `script language hint detects multilingual scripts accurately`() {
        assertNull(SpeakableTextSanitizer.detectScriptLanguageHint("Good morning, systems nominal."))
        assertEquals("he", SpeakableTextSanitizer.detectScriptLanguageHint("שלום ג׳רוויס"))
        assertEquals("ar", SpeakableTextSanitizer.detectScriptLanguageHint("مرحبا بك يا صديقي"))
        assertEquals("ru", SpeakableTextSanitizer.detectScriptLanguageHint("Привет Джарвис"))
        assertEquals("ja", SpeakableTextSanitizer.detectScriptLanguageHint("今日は東京に行きます"))
        assertEquals("zh", SpeakableTextSanitizer.detectScriptLanguageHint("你好世界"))
        assertEquals("ko", SpeakableTextSanitizer.detectScriptLanguageHint("안녕하세요"))
    }
}
