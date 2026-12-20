package com.iris.reader.core.ui

import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.ui.components.EditorialCoverGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorialCoverGeneratorTest {

    @Test
    fun paletteMappingIsDeterministicForSameFingerprint() {
        val fp = "a3f09c8e12b45d6789abcdef0123456789abcdef0123456789abcdef01234567"
        val first = EditorialCoverGenerator.paletteFor(fp)
        val second = EditorialCoverGenerator.paletteFor(fp)
        assertEquals(first, second)
        assertEquals(
            EditorialCoverGenerator.paletteIndexFor(fp),
            EditorialCoverGenerator.paletteIndexFor("  $fp  "),
        )
    }

    @Test
    fun emptyAndBlankFingerprintsDoNotCrash() {
        val emptyPalette = EditorialCoverGenerator.paletteFor("")
        val blankPalette = EditorialCoverGenerator.paletteFor("   ")
        assertEquals(emptyPalette, blankPalette)
        assertTrue(emptyPalette in EditorialCoverGenerator.palettes)
    }

    @Test
    fun distinctFingerprintsSpreadAcrossMultiplePalettes() {
        val distinct = (0 until 50)
            .map { idx -> EditorialCoverGenerator.paletteIndexFor("book-fingerprint-$idx") }
            .toSet()
        assertTrue("Expected at least 4 distinct palettes, got ${distinct.size}", distinct.size >= 4)
    }

    @Test
    fun allBookFormatsHaveNonBlankBadgeLabels() {
        for (format in BookFormat.entries) {
            val label = EditorialCoverGenerator.formatBadgeLabel(format)
            assertTrue("Empty label for $format", label.isNotBlank())
        }
        assertEquals("PDF", EditorialCoverGenerator.formatBadgeLabel(BookFormat.PDF))
        assertEquals("EPUB", EditorialCoverGenerator.formatBadgeLabel(BookFormat.EPUB))
        assertEquals("CBZ", EditorialCoverGenerator.formatBadgeLabel(BookFormat.CBZ))
        assertEquals("TXT", EditorialCoverGenerator.formatBadgeLabel(BookFormat.TXT))
        assertEquals("MD", EditorialCoverGenerator.formatBadgeLabel(BookFormat.MARKDOWN))
    }
}
