package com.iris.reader.feature.shelf

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.feature.shelf.data.ShelfBookStore
import com.iris.reader.feature.shelf.domain.FolderImageEntry
import com.iris.reader.feature.shelf.domain.ImageFolderComicScanner
import com.iris.reader.feature.shelf.domain.ShelfImportCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ImageFolderComicImportTest {

    private class MemoryStore : ShelfBookStore {
        private val data = LinkedHashMap<String, Book>()
        private val flow = MutableStateFlow<List<Book>>(emptyList())

        override fun observeAll(): Flow<List<Book>> = flow
        override suspend fun findByFingerprint(fingerprint: String): Book? =
            data.values.firstOrNull { it.fileFingerprint == fingerprint }
        override suspend fun insert(book: Book) {
            data[book.id] = book
            flow.value = data.values.toList()
        }
        override suspend fun update(book: Book) {
            data[book.id] = book
            flow.value = data.values.toList()
        }
        override suspend fun deleteById(id: String) {
            data.remove(id)
            flow.value = data.values.toList()
        }
        fun all(): List<Book> = data.values.toList()
    }

    @Test
    fun filtersJunkAndSortsNaturally() {
        val raw = listOf(
            FolderImageEntry("ch1/10.jpg", 100),
            FolderImageEntry("__MACOSX/._1.jpg", 50),
            FolderImageEntry("ch1/.DS_Store", 20),
            FolderImageEntry("ch1/Thumbs.db", 20),
            FolderImageEntry("ch1/notes.txt", 10),
            FolderImageEntry("ch2/1.png", 300),
            FolderImageEntry("ch1/2.webp", 200),
        )
        val sorted = ImageFolderComicScanner.filterAndSort(raw)
        assertEquals(
            listOf("ch1/2.webp", "ch1/10.jpg", "ch2/1.png"),
            sorted.map { it.relativePath },
        )
    }

    @Test
    fun deterministicDirectoryFingerprintDeduplicatesReimportAndPreservesProgress() = runTest {
        val store = MemoryStore()
        val coordinator = ShelfImportCoordinator(store)

        val entries1 = listOf(
            FolderImageEntry("2.jpg", 2048),
            FolderImageEntry("1.jpg", 1024),
        )
        val entries2Reordered = listOf(
            FolderImageEntry("1.jpg", 1024),
            FolderImageEntry("2.jpg", 2048),
        )
        val entriesDifferent = listOf(
            FolderImageEntry("1.jpg", 1024),
            FolderImageEntry("2.jpg", 4096),
        )

        val fp1 = ImageFolderComicScanner.computeDirectoryFingerprint(ImageFolderComicScanner.filterAndSort(entries1))
        val fp2 = ImageFolderComicScanner.computeDirectoryFingerprint(ImageFolderComicScanner.filterAndSort(entries2Reordered))
        val fp3 = ImageFolderComicScanner.computeDirectoryFingerprint(ImageFolderComicScanner.filterAndSort(entriesDifferent))
        assertEquals(fp1, fp2)
        assertNotEquals(fp1, fp3)

        val candidate1 = ImageFolderComicScanner.buildSingleComicCandidate(
            folderDisplayName = "MyManga_Vol1",
            treeUri = "content://old/manga_vol1",
            entries = entries1,
        )
        assertNotNull(candidate1)
        val summary1 = coordinator.importCandidates(listOf(candidate1!!), nowMillis = 1_000L)
        assertEquals(1, summary1.addedCount)

        val inserted = store.all().single()
        assertEquals(BookFormat.IMAGE_FOLDER, inserted.format)
        assertEquals(BookCategory.COMIC, inserted.category)
        assertEquals("MyManga_Vol1", inserted.title)

        // Simulate user progress & emoji tags before re-importing moved folder
        store.update(inserted.copy(progress = 0.75f, emojiTags = listOf("🔥")))

        val candidate2 = ImageFolderComicScanner.buildSingleComicCandidate(
            folderDisplayName = "MyManga_Vol1_Moved",
            treeUri = "content://new/manga_vol1",
            entries = entries2Reordered,
        )
        val summary2 = coordinator.importCandidates(listOf(candidate2!!), nowMillis = 2_000L)
        assertEquals(0, summary2.addedCount)
        assertEquals(1, summary2.updatedCount)

        val all = store.all()
        assertEquals(1, all.size)
        assertEquals("content://new/manga_vol1", all.single().sourceUri)
        assertEquals(0.75f, all.single().progress, 0.0001f)
        assertEquals(listOf("🔥"), all.single().emojiTags)
    }

    @Test
    fun emptyOrNonImageDirectoryReturnsNullCandidate() {
        val empty = ImageFolderComicScanner.buildSingleComicCandidate(
            folderDisplayName = "EmptyFolder",
            treeUri = "content://empty",
            entries = emptyList(),
        )
        assertNull(empty)

        val onlyTextAndJunk = ImageFolderComicScanner.buildSingleComicCandidate(
            folderDisplayName = "TextOnly",
            treeUri = "content://txt",
            entries = listOf(
                FolderImageEntry("readme.txt", 100),
                FolderImageEntry("__MACOSX/._cover.jpg", 100),
                FolderImageEntry(".hidden.png", 100),
            ),
        )
        assertNull(onlyTextAndJunk)
    }
}
