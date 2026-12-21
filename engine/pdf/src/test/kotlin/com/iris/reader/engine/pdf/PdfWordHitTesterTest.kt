package com.iris.reader.engine.pdf

import com.iris.reader.core.model.PdfLocator
import com.iris.reader.engine.pdf.text.PdfWordBox
import com.iris.reader.engine.pdf.text.PdfWordHitTester
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfWordHitTesterTest {

    private val sampleWords = listOf(
        PdfWordBox(0, "Eigenvalues", 0.10f, 0.20f, 0.15f, 0.03f, lineIndex = 0, wordIndexInLine = 0),
        PdfWordBox(0, "measure", 0.26f, 0.20f, 0.11f, 0.03f, lineIndex = 0, wordIndexInLine = 1),
        PdfWordBox(0, "scaling.", 0.38f, 0.20f, 0.10f, 0.03f, lineIndex = 0, wordIndexInLine = 2),
        PdfWordBox(0, "Matrices", 0.10f, 0.25f, 0.12f, 0.03f, lineIndex = 1, wordIndexInLine = 0),
        PdfWordBox(0, "rotate", 0.23f, 0.25f, 0.09f, 0.03f, lineIndex = 1, wordIndexInLine = 1),
        PdfWordBox(0, "vectors.", 0.33f, 0.25f, 0.11f, 0.03f, lineIndex = 1, wordIndexInLine = 2),
    )

    @Test
    fun hitsWordDirectlyAndAssemblesSentenceContext() {
        val event = PdfWordHitTester.hitTest(
            bookId = "pdf-book-1",
            pageIndex = 0,
            words = sampleWords,
            normX = 0.42f,
            normY = 0.215f,
            screenX = 420f,
            screenY = 300f,
        )
        assertNotNull(event)
        assertEquals("scaling", event!!.word)
        assertEquals("Eigenvalues measure scaling.", event.sentenceContext)
        val loc = event.locator as PdfLocator
        assertEquals(0, loc.pageIndex)
        assertEquals(0.38f, loc.normX, 0.0001f)
        assertEquals(0.20f, loc.normY, 0.0001f)
        assertEquals(420f, event.screenX, 0.0001f)
    }

    @Test
    fun snapsWithinToleranceAndRejectsBlankMargin() {
        // 0.01f away from "Matrices" left edge (0.10f) -> within 0.015f tolerance
        val nearHit = PdfWordHitTester.hitTest(
            bookId = "pdf-book-1",
            pageIndex = 0,
            words = sampleWords,
            normX = 0.09f,
            normY = 0.26f,
        )
        assertNotNull(nearHit)
        assertEquals("Matrices", nearHit!!.word)
        assertTrue(nearHit.sentenceContext.contains("rotate vectors."))

        // Far margin -> null
        val miss = PdfWordHitTester.hitTest(
            bookId = "pdf-book-1",
            pageIndex = 0,
            words = sampleWords,
            normX = 0.85f,
            normY = 0.85f,
        )
        assertNull(miss)
    }
}
