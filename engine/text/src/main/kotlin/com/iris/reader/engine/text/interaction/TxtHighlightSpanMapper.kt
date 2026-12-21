package com.iris.reader.engine.text.interaction

import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.TextLocator

data class TxtHighlightSpan(
    val noteId: String,
    val startOffset: Int,
    val endOffset: Int,
    val colorKey: String,
)

/**
 * Maps active [TextLocator] annotations for a given chapter into safe, sorted, non-overlapping
 * character highlight ranges within `chapterText`.
 */
object TxtHighlightSpanMapper {
    private const val NEARBY_SEARCH_MARGIN = 300
    private const val FALLBACK_HIGHLIGHT_LENGTH = 24

    fun map(
        chapterText: String,
        chapterIndex: Int,
        notes: List<NoteAnnotation>,
    ): List<TxtHighlightSpan> {
        if (chapterText.isEmpty() || notes.isEmpty()) return emptyList()
        val textLen = chapterText.length

        val rawSpans = ArrayList<TxtHighlightSpan>()
        for (note in notes) {
            if (note.isDeleted) continue
            val loc = note.locator as? TextLocator ?: continue
            if (loc.chapterIndex != chapterIndex) continue

            val range = resolveSpanRange(chapterText, loc.charOffset, note.quoteText)
            if (range.first < range.second) {
                rawSpans.add(
                    TxtHighlightSpan(
                        noteId = note.id,
                        startOffset = range.first.coerceIn(0, textLen),
                        endOffset = range.second.coerceIn(0, textLen),
                        colorKey = note.highlightColorKey,
                    ),
                )
            }
        }

        if (rawSpans.isEmpty()) return emptyList()
        rawSpans.sortWith(compareBy({ it.startOffset }, { it.endOffset }))

        val resolved = ArrayList<TxtHighlightSpan>(rawSpans.size)
        var cursor = 0
        for (span in rawSpans) {
            val safeStart = maxOf(span.startOffset, cursor)
            if (safeStart < span.endOffset) {
                resolved.add(span.copy(startOffset = safeStart))
                cursor = span.endOffset
            }
        }
        return resolved
    }

    private fun resolveSpanRange(
        chapterText: String,
        charOffset: Int,
        rawQuote: String,
    ): Pair<Int, Int> {
        val len = chapterText.length
        val safeOffset = charOffset.coerceIn(0, (len - 1).coerceAtLeast(0))
        val quote = rawQuote.trim()

        if (quote.isNotEmpty()) {
            // 1. Exact match at recorded offset
            if (safeOffset + quote.length <= len &&
                chapterText.regionMatches(safeOffset, quote, 0, quote.length)
            ) {
                return safeOffset to (safeOffset + quote.length)
            }

            // 2. Nearby window fallback if paragraph text shifted slightly
            val winStart = (safeOffset - NEARBY_SEARCH_MARGIN).coerceAtLeast(0)
            val winEnd = (safeOffset + NEARBY_SEARCH_MARGIN + quote.length).coerceAtMost(len)
            val nearbyIdx = chapterText.indexOf(quote, startIndex = winStart)
            if (nearbyIdx >= 0 && nearbyIdx + quote.length <= winEnd) {
                return nearbyIdx to (nearbyIdx + quote.length)
            }

            // 3. Whole chapter fallback
            val globalIdx = chapterText.indexOf(quote)
            if (globalIdx >= 0) {
                return globalIdx to (globalIdx + quote.length)
            }
        }

        // 4. Safe clamped fallback range at charOffset
        val newlineIdx = chapterText.indexOf('\n', startIndex = safeOffset).takeIf { it >= 0 } ?: len
        val end = minOf(newlineIdx, safeOffset + FALLBACK_HIGHLIGHT_LENGTH, len)
        return if (end > safeOffset) {
            safeOffset to end
        } else {
            (safeOffset - 1).coerceAtLeast(0) to safeOffset.coerceAtLeast(1).coerceAtMost(len)
        }
    }
}
