package com.iris.reader.engine.text

import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.TextLocator
import com.iris.reader.engine.text.interaction.TxtHighlightSpanMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TxtHighlightSpanMapperTest {

    private fun note(
        id: String,
        chapterIndex: Int,
        charOffset: Int,
        quote: String,
        colorKey: String = "yellow",
        isDeleted: Boolean = false,
    ) = NoteAnnotation(
        id = id,
        bookId = "book-1",
        locator = TextLocator(chapterIndex = chapterIndex, charOffset = charOffset),
        highlightColorKey = colorKey,
        quoteText = quote,
        comment = "",
        type = AnnotationType.INLINE_HIGHLIGHT,
        updatedAt = 1L,
        isDeleted = isDeleted,
    )

    @Test
    fun mapsExactOffsetAndFiltersWrongChapterOrDeleted() {
        val text = "今天天气真好，我们去海边看日出吧。"
        val target = "海边看日出"
        val exactOffset = text.indexOf(target)
        val spans = TxtHighlightSpanMapper.map(
            chapterText = text,
            chapterIndex = 1,
            notes = listOf(
                note("n1", chapterIndex = 1, charOffset = exactOffset, quote = target, colorKey = "mint"),
                note("n2", chapterIndex = 2, charOffset = 0, quote = "今天"),
                note("n3", chapterIndex = 1, charOffset = 0, quote = "今天", isDeleted = true),
            ),
        )
        assertEquals(1, spans.size)
        assertEquals("n1", spans[0].noteId)
        assertEquals(exactOffset, spans[0].startOffset)
        assertEquals(exactOffset + target.length, spans[0].endOffset)
        assertEquals("mint", spans[0].colorKey)
    }

    @Test
    fun fallsBackToNearbySearchWhenOffsetShiftedAndClampsOutOfBounds() {
        val text = "前导文字。核心观点在这里呈现。后续说明。"
        val quote = "核心观点在这里呈现"
        val realStart = text.indexOf(quote)
        val spans = TxtHighlightSpanMapper.map(
            chapterText = text,
            chapterIndex = 0,
            notes = listOf(
                note("shifted", chapterIndex = 0, charOffset = realStart + 5, quote = quote),
                note("oob", chapterIndex = 0, charOffset = 9999, quote = ""),
            ),
        )
        assertEquals(2, spans.size)
        assertEquals("shifted", spans[0].noteId)
        assertEquals(realStart, spans[0].startOffset)
        assertEquals(realStart + quote.length, spans[0].endOffset)
        assertTrue(spans[1].startOffset in 0 until text.length)
        assertTrue(spans[1].endOffset <= text.length)
        assertTrue(spans[1].startOffset < spans[1].endOffset)
    }

    @Test
    fun sortsAndEliminatesOverlappingSpans() {
        val text = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val spans = TxtHighlightSpanMapper.map(
            chapterText = text,
            chapterIndex = 0,
            notes = listOf(
                note("late", chapterIndex = 0, charOffset = 6, quote = "GHIJ"),
                note("early", chapterIndex = 0, charOffset = 2, quote = "CDEFGH"),
                note("fully-inside", chapterIndex = 0, charOffset = 3, quote = "DEF"),
            ),
        )
        assertEquals(2, spans.size)
        assertEquals("early", spans[0].noteId)
        assertEquals(2, spans[0].startOffset)
        assertEquals(8, spans[0].endOffset)
        assertEquals("late", spans[1].noteId)
        assertEquals(8, spans[1].startOffset)
        assertEquals(10, spans[1].endOffset)
    }
}
