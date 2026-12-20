package com.iris.reader.engine.text

import com.iris.reader.engine.text.interaction.WordExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordExtractorTest {

    @Test
    fun extractsEnglishWordHyphenatedWordAndSentence() {
        val text = "He noticed a well-known theorem. It changed everything!"
        val idxWell = text.indexOf("known")
        val result = WordExtractor.extract(text, idxWell)
        assertNotNull(result)
        assertEquals("well-known", result!!.word)
        assertEquals("He noticed a well-known theorem.", result.sentenceContext)

        val idxChanged = text.indexOf("changed") + 2
        val result2 = WordExtractor.extract(text, idxChanged)
        assertEquals("changed", result2!!.word)
        assertEquals("It changed everything!", result2.sentenceContext)
    }

    @Test
    fun extractsChinesePhraseAndSentenceContext() {
        val text = "今天天气真好。少年在图书馆翻开了一本泛黄的旧书，心里格外平静。"
        val idx = text.indexOf("图书馆")
        val result = WordExtractor.extract(text, idx)
        assertNotNull(result)
        assertEquals("图书", result!!.word)
        assertEquals("少年在图书馆翻开了一本泛黄的旧书，心里格外平静。", result.sentenceContext)
    }

    @Test
    fun truncatesOverlongSentenceSafelyAndHandlesEdgeInputs() {
        val longSent = "word " + "a".repeat(300) + " target " + "b".repeat(300)
        val idx = longSent.indexOf("target")
        val result = WordExtractor.extract(longSent, idx)
        assertNotNull(result)
        assertEquals("target", result!!.word)
        assertTrue(result.sentenceContext.length <= WordExtractor.MAX_SENTENCE_LENGTH)
        assertTrue(result.sentenceContext.contains("target"))

        assertNull(WordExtractor.extract("", 0))
        assertNull(WordExtractor.extract("   ", 1))
        assertNotNull(WordExtractor.extract("hello", 999))
        assertNotNull(WordExtractor.extract("hello", -10))
    }
}
