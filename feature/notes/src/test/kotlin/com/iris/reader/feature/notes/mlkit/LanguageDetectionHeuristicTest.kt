package com.iris.reader.feature.notes.mlkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageDetectionHeuristicTest {

    @Test
    fun detectsScriptsAccuratelyForShortInputs() {
        assertEquals("en", LanguageDetectionHeuristic.detectFallbackLanguage("quantum"))
        assertEquals("en", LanguageDetectionHeuristic.detectFallbackLanguage("Hello, world!"))
        assertEquals("zh", LanguageDetectionHeuristic.detectFallbackLanguage("线性代数"))
        assertEquals("ja", LanguageDetectionHeuristic.detectFallbackLanguage("ありがとう"))
        assertEquals("ja", LanguageDetectionHeuristic.detectFallbackLanguage("日本語の勉強"))
        assertEquals("ko", LanguageDetectionHeuristic.detectFallbackLanguage("안녕하세요"))
        assertEquals("ru", LanguageDetectionHeuristic.detectFallbackLanguage("привет"))
    }

    @Test
    fun returnsNullForBlankDigitsOrPunctuationAndNormalizesCodes() {
        assertNull(LanguageDetectionHeuristic.detectFallbackLanguage(""))
        assertNull(LanguageDetectionHeuristic.detectFallbackLanguage("   "))
        assertNull(LanguageDetectionHeuristic.detectFallbackLanguage("12345 !@#"))

        assertEquals("zh", LanguageDetectionHeuristic.normalizeLangCode("zh-CN"))
        assertEquals("en", LanguageDetectionHeuristic.normalizeLangCode("en_US"))
        assertNull(LanguageDetectionHeuristic.normalizeLangCode("und"))
        assertNull(LanguageDetectionHeuristic.normalizeLangCode("  "))
        assertNull(LanguageDetectionHeuristic.normalizeLangCode(null))
    }
}
