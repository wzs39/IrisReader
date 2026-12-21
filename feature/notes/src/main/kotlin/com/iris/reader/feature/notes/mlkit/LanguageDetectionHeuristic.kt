package com.iris.reader.feature.notes.mlkit

import java.util.Locale

/**
 * Lightweight Unicode script heuristic used as a fallback when ML Kit LanguageIdentifier
 * returns `"und"` for very short lookup inputs (1–3 words).
 */
object LanguageDetectionHeuristic {

    fun detectFallbackLanguage(text: String): String? {
        if (text.isBlank()) return null

        var hasKana = false
        var hasHangul = false
        var hasCjk = false
        var hasCyrillic = false
        var hasLatin = false

        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)

            when {
                isKana(cp) -> hasKana = true
                isHangul(cp) -> hasHangul = true
                isCjkIdeograph(cp) -> hasCjk = true
                isCyrillic(cp) -> hasCyrillic = true
                isLatinLetter(cp) -> hasLatin = true
            }
        }

        return when {
            hasKana -> "ja"
            hasHangul -> "ko"
            hasCjk -> "zh"
            hasCyrillic -> "ru"
            hasLatin -> "en"
            else -> null
        }
    }

    fun normalizeLangCode(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val lowered = raw.trim().lowercase(Locale.ROOT).replace('_', '-')
        if (lowered == "und" || lowered == "unknown") return null
        return lowered.substringBefore('-').takeIf { it.isNotBlank() }
    }

    private fun isKana(cp: Int): Boolean =
        cp in 0x3040..0x309F || // Hiragana
            cp in 0x30A0..0x30FF || // Katakana
            cp in 0xFF66..0xFF9F // Halfwidth Katakana

    private fun isHangul(cp: Int): Boolean =
        cp in 0xAC00..0xD7AF || // Hangul Syllables
            cp in 0x1100..0x11FF || // Hangul Jamo
            cp in 0x3130..0x318F // Hangul Compatibility Jamo

    private fun isCjkIdeograph(cp: Int): Boolean =
        cp in 0x4E00..0x9FFF || // CJK Unified Ideographs
            cp in 0x3400..0x4DBF || // CJK Extension A
            cp in 0x20000..0x2A6DF // CJK Extension B

    private fun isCyrillic(cp: Int): Boolean = cp in 0x0400..0x04FF

    private fun isLatinLetter(cp: Int): Boolean =
        cp in 'A'.code..'Z'.code ||
            cp in 'a'.code..'z'.code ||
            cp in 0x00C0..0x024F // Latin-1 Supplement + Latin Extended-A/B
}
