package com.iris.reader.engine.text.interaction

data class ExtractedWord(
    val word: String,
    val sentenceContext: String,
    val wordStartInParagraph: Int,
    val wordEndInParagraph: Int,
)

object WordExtractor {
    const val MAX_SENTENCE_LENGTH: Int = 240
    private const val SENTENCE_ENDERS = "。！？.!?\n"
    private const val CJK_BREAK_PUNCTUATION = "，。、；：！？“”‘’「」『』（）()《》【】[]—…,.!?;:\"' \t\u3000\n"

    fun extract(paragraph: String, charIndex: Int): ExtractedWord? {
        if (paragraph.isBlank()) return null

        val clampedIdx = charIndex.coerceIn(0, paragraph.lastIndex)
        val anchorIdx = findNearestMeaningfulIndex(paragraph, clampedIdx) ?: return null
        val anchorChar = paragraph[anchorIdx]

        val (start, end) = if (isCjkChar(anchorChar)) {
            extractCjkSpan(paragraph, anchorIdx)
        } else {
            extractWordSpan(paragraph, anchorIdx)
        }

        val rawWord = paragraph.substring(start, end).trim()
        if (rawWord.isEmpty()) return null

        val sentence = extractSentence(paragraph, start, end)
        return ExtractedWord(
            word = rawWord,
            sentenceContext = sentence,
            wordStartInParagraph = start,
            wordEndInParagraph = end,
        )
    }

    private fun findNearestMeaningfulIndex(text: String, center: Int): Int? {
        if (isSelectableChar(text[center])) return center
        var delta = 1
        while (delta <= 4) {
            val left = center - delta
            if (left >= 0 && isSelectableChar(text[left])) return left
            val right = center + delta
            if (right < text.length && isSelectableChar(text[right])) return right
            delta++
        }
        return null
    }

    private fun extractWordSpan(text: String, anchor: Int): Pair<Int, Int> {
        var start = anchor
        while (start > 0 && isEnglishWordChar(text[start - 1])) {
            start--
        }
        var end = anchor + 1
        while (end < text.length && isEnglishWordChar(text[end])) {
            end++
        }
        // Trim leading/trailing hyphens or apostrophes
        while (start < end && (text[start] == '-' || text[start] == '\'' || text[start] == '’')) {
            start++
        }
        while (end > start && (text[end - 1] == '-' || text[end - 1] == '\'' || text[end - 1] == '’')) {
            end--
        }
        return start to end
    }

    private fun extractCjkSpan(text: String, anchor: Int): Pair<Int, Int> {
        val start = anchor
        var end = anchor + 1
        if (end < text.length && isCjkChar(text[end]) && text[end] !in CJK_BREAK_PUNCTUATION) {
            end++
        } else if (start > 0 && isCjkChar(text[start - 1]) && text[start - 1] !in CJK_BREAK_PUNCTUATION) {
            return (start - 1) to (anchor + 1)
        }
        return start to end
    }

    private fun extractSentence(paragraph: String, wordStart: Int, wordEnd: Int): String {
        var sentStart = wordStart
        while (sentStart > 0 && paragraph[sentStart - 1] !in SENTENCE_ENDERS) {
            sentStart--
        }
        var sentEnd = wordEnd
        while (sentEnd < paragraph.length && paragraph[sentEnd] !in SENTENCE_ENDERS) {
            sentEnd++
        }
        if (sentEnd < paragraph.length && paragraph[sentEnd] != '\n') {
            sentEnd++
        }
        val full = paragraph.substring(sentStart, sentEnd).trim()
        if (full.length <= MAX_SENTENCE_LENGTH) return full

        // Center-crop safely around the selected word
        val wordCenterRel = ((wordStart + wordEnd) / 2 - sentStart).coerceIn(0, full.lastIndex)
        val half = MAX_SENTENCE_LENGTH / 2
        val cropStart = (wordCenterRel - half).coerceIn(0, full.length - MAX_SENTENCE_LENGTH)
        val cropEnd = cropStart + MAX_SENTENCE_LENGTH
        return full.substring(cropStart, cropEnd)
    }

    private fun isSelectableChar(ch: Char): Boolean = isCjkChar(ch) || isEnglishCoreChar(ch)

    private fun isEnglishCoreChar(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9'

    private fun isEnglishWordChar(ch: Char): Boolean =
        isEnglishCoreChar(ch) || ch == '-' || ch == '\'' || ch == '’'

    private fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF ||
            code in 0x3040..0x30FF ||
            code in 0xAC00..0xD7AF
    }
}
