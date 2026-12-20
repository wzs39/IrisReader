package com.iris.reader.feature.shelf.domain

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory

object ShelfFilter {

    fun filterBooks(
        books: List<Book>,
        category: BookCategory?,
        query: String,
    ): List<Book> {
        val normalizedQuery = query.trim().lowercase()
        return books.filter { book ->
            val categoryMatch = category == null || book.category == category
            val queryMatch = if (normalizedQuery.isEmpty()) {
                true
            } else {
                book.title.lowercase().contains(normalizedQuery) ||
                    book.author.lowercase().contains(normalizedQuery) ||
                    book.emojiTags.any { it.lowercase().contains(normalizedQuery) }
            }
            categoryMatch && queryMatch
        }
    }

    fun pickHeroBook(books: List<Book>): Book? =
        books.maxByOrNull { it.lastReadAt ?: it.addedAt }
}
