package com.iris.reader.engine.pdf.text

import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.WordTapEvent
import kotlin.math.hypot
import kotlin.math.max

/**
 * Hit-tests normalized tap points against extracted [PdfWordBox] entries and constructs
 * a standard [WordTapEvent] with surrounding sentence context.
 */
object PdfWordHitTester {
    const val DEFAULT_HIT_TOLERANCE: Float = 0.015f
    const val MAX_SENTENCE_LENGTH: Int = 240

    private val SENTENCE_TERMINATORS: Set<Char> = setOf('.', '!', '?', '。', '！', '？')
    private val TRIM_PUNCTUATION: Set<Char> = setOf(
        '.', ',', ';', ':', '!', '?', '"', '\'', '(', ')', '[', ']', '{', '}',
        '“', '”', '‘', '’', '，', '。', '！', '？', '；', '：', '、', '（', '）',
    )

    fun hitTest(
        bookId: String,
        pageIndex: Int,
        words: List<PdfWordBox>,
        normX: Float,
        normY: Float,
        screenX: Float = 0f,
        screenY: Float = 0f,
        tolerance: Float = DEFAULT_HIT_TOLERANCE,
    ): WordTapEvent? {
        if (words.isEmpty() || !normX.isFinite() || !normY.isFinite()) return null
        val safeX = normX.coerceIn(0f, 1f)
        val safeY = normY.coerceIn(0f, 1f)

        val directHit = words.firstOrNull { box ->
            safeX >= box.normX && safeX <= box.normRight &&
                safeY >= box.normY && safeY <= box.normBottom
        }

        val hit = directHit ?: findNearestWithinTolerance(words, safeX, safeY, tolerance) ?: return null
        val cleanedWord = cleanWord(hit.text)
        if (cleanedWord.isBlank()) return null

        val sentence = buildSentenceContext(words, hit)
        return WordTapEvent(
            bookId = bookId,
            word = cleanedWord,
            sentenceContext = sentence,
            locator = PdfLocator(
                pageIndex = pageIndex,
                normX = hit.normX,
                normY = hit.normY,
                normW = hit.normW,
                normH = hit.normH,
                quoteSnippet = sentence,
            ),
            screenX = screenX,
            screenY = screenY,
        )
    }

    private fun findNearestWithinTolerance(
        words: List<PdfWordBox>,
        x: Float,
        y: Float,
        tolerance: Float,
    ): PdfWordBox? {
        val tol = tolerance.coerceAtLeast(0f)
        var best: PdfWordBox? = null
        var bestDist = Float.POSITIVE_INFINITY

        for (box in words) {
            val dx = max(0f, max(box.normX - x, x - box.normRight))
            val dy = max(0f, max(box.normY - y, y - box.normBottom))
            if (dx <= tol && dy <= tol) {
                val dist = hypot(dx, dy)
                if (dist < bestDist) {
                    bestDist = dist
                    best = box
                }
            }
        }
        return best
    }

    private fun buildSentenceContext(
        allWords: List<PdfWordBox>,
        target: PdfWordBox,
    ): String {
        val neighborWords = allWords
            .filter { it.lineIndex in (target.lineIndex - 1)..(target.lineIndex + 1) }
            .sortedWith(compareBy<PdfWordBox>({ it.lineIndex }, { it.wordIndexInLine }, { it.normX }))

        val targetPos = neighborWords.indexOf(target)
        if (targetPos < 0) return target.text.take(MAX_SENTENCE_LENGTH)

        var start = targetPos
        while (start > 0) {
            val prevText = neighborWords[start - 1].text
            if (prevText.any { it in SENTENCE_TERMINATORS }) break
            start--
        }

        var end = targetPos
        while (end < neighborWords.lastIndex) {
            if (neighborWords[end].text.any { it in SENTENCE_TERMINATORS }) break
            end++
        }

        val sb = StringBuilder()
        for (i in start..end) {
            val token = neighborWords[i].text
            if (sb.isNotEmpty() && needsSpaceBetween(sb.last(), token.first())) {
                sb.append(' ')
            }
            sb.append(token)
        }

        val assembled = sb.toString().trim()
        return if (assembled.length <= MAX_SENTENCE_LENGTH) {
            assembled
        } else {
            assembled.take(MAX_SENTENCE_LENGTH)
        }
    }

    private fun cleanWord(raw: String): String =
        raw.trim { it.isWhitespace() || it in TRIM_PUNCTUATION }

    private fun needsSpaceBetween(prev: Char, next: Char): Boolean {
        if (prev.isWhitespace() || next.isWhitespace()) return false
        if (next in TRIM_PUNCTUATION && next !in setOf('(', '[', '{', '“', '‘', '（')) return false
        return prev.code < 0x2E80 && next.code < 0x2E80
    }
}
