package com.iris.reader.feature.shelf

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.TextLocator
import com.iris.reader.feature.shelf.data.ShelfBookStore
import com.iris.reader.feature.shelf.domain.ImportCandidate
import com.iris.reader.feature.shelf.domain.ShelfImportCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

private class InMemoryShelfBookStore : ShelfBookStore {
    private val map = LinkedHashMap<String, Book>()
    private val flow = MutableStateFlow<List<Book>>(emptyList())

    override fun observeAll(): Flow<List<Book>> = flow

    override suspend fun findByFingerprint(fingerprint: String): Book? =
        map.values.firstOrNull { it.fileFingerprint == fingerprint }

    override suspend fun insert(book: Book) {
        map[book.id] = book
        flow.value = map.values.toList()
    }

    override suspend fun update(book: Book) {
        map[book.id] = book
        flow.value = map.values.toList()
    }

    override suspend fun deleteById(id: String) {
        map.remove(id)
        flow.value = map.values.toList()
    }

    fun snapshot(): List<Book> = map.values.toList()
}

class ShelfImportCoordinatorTest {

    @Test
    fun firstImportCreatesBookWithInferredCategory() = runTest {
        val store = InMemoryShelfBookStore()
        val coordinator = ShelfImportCoordinator(store)

        val summary = coordinator.importCandidates(
            candidates = listOf(
                ImportCandidate(
                    displayName = "Calculus_Vol1.pdf",
                    sourceUri = "content://tree/doc1",
                    computeFingerprint = { "fp-pdf-001" },
                ),
            ),
            nowMillis = 1_000L,
        )

        assertEquals(1, summary.addedCount)
        assertEquals(0, summary.updatedCount)
        assertEquals(0, summary.skippedCount)

        val saved = store.snapshot().single()
        assertEquals("Calculus_Vol1", saved.title)
        assertEquals(BookFormat.PDF, saved.format)
        assertEquals(BookCategory.TEXTBOOK, saved.category)
        assertEquals("content://tree/doc1", saved.sourceUri)
    }

    @Test
    fun duplicateFingerprintUpdatesSourceUriAndPreservesProgressAndTags() = runTest {
        val store = InMemoryShelfBookStore()
        val coordinator = ShelfImportCoordinator(store)

        val existing = Book(
            id = "existing-id-1",
            fileFingerprint = "fp-same-sha256",
            title = "三体",
            author = "刘慈欣",
            format = BookFormat.EPUB,
            category = BookCategory.NOVEL,
            sourceUri = "content://old/path/threebody.epub",
            localCopyPath = null,
            coverPath = "/covers/tb.jpg",
            dominantColorHex = "#3B82F6",
            emojiTags = listOf("🔥", "📌"),
            progress = 0.65f,
            lastLocatorJson = LocatorJson.encode(TextLocator(chapterIndex = 8, charOffset = 120)),
            totalReadingMillis = 720_000L,
            lastReadAt = 9_999L,
            addedAt = 5_000L,
        )
        store.insert(existing)

        val summary = coordinator.importCandidates(
            candidates = listOf(
                ImportCandidate(
                    displayName = "三体_改名版.epub",
                    sourceUri = "content://new/path/threebody_renamed.epub",
                    computeFingerprint = { "fp-same-sha256" },
                ),
            ),
            nowMillis = 20_000L,
        )

        assertEquals(0, summary.addedCount)
        assertEquals(1, summary.updatedCount)
        assertEquals(0, summary.skippedCount)

        val all = store.snapshot()
        assertEquals(1, all.size)
        val merged = all.single()
        assertEquals("existing-id-1", merged.id)
        assertEquals("content://new/path/threebody_renamed.epub", merged.sourceUri)
        assertEquals(0.65f, merged.progress, 0.0001f)
        assertEquals(existing.lastLocatorJson, merged.lastLocatorJson)
        assertEquals(listOf("🔥", "📌"), merged.emojiTags)
        assertEquals(720_000L, merged.totalReadingMillis)
        assertEquals(9_999L, merged.lastReadAt)
        assertNotNull(merged.coverPath)
    }

    @Test
    fun unsupportedFormatIsSkipped() = runTest {
        val store = InMemoryShelfBookStore()
        val coordinator = ShelfImportCoordinator(store)

        val summary = coordinator.importCandidates(
            listOf(
                ImportCandidate(
                    displayName = "archive.rar",
                    sourceUri = "content://tree/rar1",
                    computeFingerprint = { "fp-rar" },
                ),
            ),
        )

        assertEquals(0, summary.addedCount)
        assertEquals(0, summary.updatedCount)
        assertEquals(1, summary.skippedCount)
        assertEquals(0, store.snapshot().size)
    }
}
