package com.iris.reader.feature.shelf

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.feature.shelf.domain.ShelfFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelfFilterTest {

    private val sampleBooks = listOf(
        Book(
            id = "1",
            fileFingerprint = "fp1",
            title = "Linear Algebra Done Right",
            author = "Sheldon Axler",
            format = BookFormat.PDF,
            category = BookCategory.TEXTBOOK,
            sourceUri = "content://1",
            emojiTags = listOf("💀"),
            addedAt = 100L,
            lastReadAt = 300L,
        ),
        Book(
            id = "2",
            fileFingerprint = "fp2",
            title = "Dune",
            author = "Frank Herbert",
            format = BookFormat.EPUB,
            category = BookCategory.NOVEL,
            sourceUri = "content://2",
            emojiTags = listOf("🔥"),
            addedAt = 200L,
            lastReadAt = 150L,
        ),
        Book(
            id = "3",
            fileFingerprint = "fp3",
            title = "Chainsaw Man Vol 1",
            author = "Tatsuki Fujimoto",
            format = BookFormat.CBZ,
            category = BookCategory.COMIC,
            sourceUri = "content://3",
            emojiTags = listOf("🎨"),
            addedAt = 50L,
            lastReadAt = null,
        ),
    )

    @Test
    fun filtersByCategory() {
        assertEquals(3, ShelfFilter.filterBooks(sampleBooks, category = null, query = "").size)
        assertEquals(listOf("2"), ShelfFilter.filterBooks(sampleBooks, BookCategory.NOVEL, "").map { it.id })
        assertEquals(listOf("3"), ShelfFilter.filterBooks(sampleBooks, BookCategory.COMIC, "").map { it.id })
        assertEquals(listOf("1"), ShelfFilter.filterBooks(sampleBooks, BookCategory.TEXTBOOK, "").map { it.id })
    }

    @Test
    fun filtersByTitleAuthorAndEmojiCaseInsensitively() {
        assertEquals(listOf("1"), ShelfFilter.filterBooks(sampleBooks, null, "algebra").map { it.id })
        assertEquals(listOf("2"), ShelfFilter.filterBooks(sampleBooks, null, "HERBERT").map { it.id })
        assertEquals(listOf("3"), ShelfFilter.filterBooks(sampleBooks, null, "🎨").map { it.id })
    }

    @Test
    fun picksMostRecentlyReadBookAsHero() {
        assertEquals("1", ShelfFilter.pickHeroBook(sampleBooks)?.id)
    }
}
