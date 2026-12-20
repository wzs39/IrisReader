package com.iris.reader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookFormatResolverTest {

    @Test
    fun resolvesFormatsCaseInsensitively() {
        assertEquals(BookFormat.TXT, BookFormatResolver.fromFileName("novel.TXT"))
        assertEquals(BookFormat.EPUB, BookFormatResolver.fromFileName("book.ePub"))
        assertEquals(BookFormat.PDF, BookFormatResolver.fromFileName("calculus.pdf"))
        assertEquals(BookFormat.CBZ, BookFormatResolver.fromFileName("vol01.cbz"))
        assertEquals(BookFormat.ZIP, BookFormatResolver.fromFileName("chapter.zip"))
        assertEquals(BookFormat.MARKDOWN, BookFormatResolver.fromFileName("notes.md"))
        assertEquals(BookFormat.HTML, BookFormatResolver.fromFileName("article.htm"))
        assertEquals(BookFormat.IMAGE_FOLDER, BookFormatResolver.fromFileName("comics", isDirectory = true))
        assertEquals(BookFormat.UNKNOWN, BookFormatResolver.fromFileName("archive.rar"))
    }

    @Test
    fun mapsDefaultCategoriesCorrectly() {
        assertEquals(BookCategory.NOVEL, BookFormatResolver.defaultCategory(BookFormat.TXT))
        assertEquals(BookCategory.NOVEL, BookFormatResolver.defaultCategory(BookFormat.EPUB))
        assertEquals(BookCategory.NOVEL, BookFormatResolver.defaultCategory(BookFormat.MARKDOWN))
        assertEquals(BookCategory.COMIC, BookFormatResolver.defaultCategory(BookFormat.CBZ))
        assertEquals(BookCategory.COMIC, BookFormatResolver.defaultCategory(BookFormat.ZIP))
        assertEquals(BookCategory.COMIC, BookFormatResolver.defaultCategory(BookFormat.IMAGE_FOLDER))
        assertEquals(BookCategory.TEXTBOOK, BookFormatResolver.defaultCategory(BookFormat.PDF))
    }

    @Test
    fun supportedImportFilterExcludesUnknown() {
        assertTrue(BookFormatResolver.isSupportedImportFormat(BookFormat.EPUB))
        assertTrue(BookFormatResolver.isSupportedImportFormat(BookFormat.PDF))
        assertFalse(BookFormatResolver.isSupportedImportFormat(BookFormat.UNKNOWN))
    }
}
