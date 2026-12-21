package com.iris.reader.feature.shelf.ingest

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.feature.shelf.data.ShelfBookStore
import com.iris.reader.feature.shelf.domain.ShelfImportCoordinator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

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

    fun allBooks(): List<Book> = map.values.toList()
}

class ContentIngestCoordinatorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sniffsHtmlAndMarkdownWithTitlePriorityAndDefaultsToTextbook() {
        val html = "<!DOCTYPE html><html><head><title>电路仿真</title></head><body><h1>忽略</h1></body></html>"
        val htmlMeta = DocumentIngestHelper.sniffMetadata(html)
        assertEquals(BookFormat.HTML, htmlMeta.format)
        assertEquals("电路仿真", htmlMeta.title)
        assertEquals(BookCategory.TEXTBOOK, htmlMeta.category)

        val md = """
            ---
            title: Frontmatter 标题
            category: novel
            tags: [精选, 长篇, 溢出忽略]
            ---
            # H1 标题
        """.trimIndent()
        val mdMeta = DocumentIngestHelper.sniffMetadata(md)
        assertEquals(BookFormat.MARKDOWN, mdMeta.format)
        assertEquals("Frontmatter 标题", mdMeta.title)
        assertEquals(BookCategory.NOVEL, mdMeta.category)
        assertEquals(listOf("精选", "长篇"), mdMeta.tags)

        val explicitWin = DocumentIngestHelper.sniffMetadata(md, explicitTitle = "显式标题")
        assertEquals("显式标题", explicitWin.title)

        val plainLine = "这是一段没有标题的非常非常非常非常非常非常非常非常长的第一行文本内容"
        val fallbackMeta = DocumentIngestHelper.sniffMetadata(plainLine)
        assertTrue(fallbackMeta.title.length <= 32)
        assertEquals(BookCategory.TEXTBOOK, fallbackMeta.category)
    }

    @Test
    fun slugHotReloadOverwritesFileAndTitleWhilePreservingProgressAndTags() = runTest {
        val store = InMemoryShelfBookStore()
        val storageDir = tempFolder.newFolder("ingested_docs")
        val coordinator = ContentIngestCoordinator(
            importCoordinator = ShelfImportCoordinator(store),
            storageDirProvider = { storageDir },
        )

        val first = coordinator.ingestText(
            TextIngestRequest(
                content = "---\ntitle: 第一版讲义\nslug: OS-Notes-01\ntags: [期末]\n---\n旧内容",
            ),
            nowMillis = 1000L,
        )
        assertFalse(first.isUpdated)
        assertEquals(1, store.allBooks().size)

        // Simulate user reading progress and custom sticker
        store.update(first.book.copy(progress = 0.65f, emojiTags = listOf("💀", "📌")))

        val second = coordinator.ingestText(
            TextIngestRequest(
                content = "---\ntitle: 第二版讲义\nslug: os-notes-01\ntags: [新标签]\n---\n新内容 v2",
            ),
            nowMillis = 2000L,
        )
        assertTrue(second.isUpdated)
        assertEquals(1, store.allBooks().size)
        val saved = store.allBooks().single()
        assertEquals("第二版讲义", saved.title)
        assertEquals(0.65f, saved.progress, 0.0001f)
        assertEquals(listOf("💀", "📌"), saved.emojiTags)
        assertTrue(File(saved.localCopyPath!!).readText(Charsets.UTF_8).contains("新内容 v2"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankContent() = runTest {
        val store = InMemoryShelfBookStore()
        val coordinator = ContentIngestCoordinator(
            importCoordinator = ShelfImportCoordinator(store),
            storageDirProvider = { tempFolder.newFolder("empty_test") },
        )
        coordinator.ingestText(TextIngestRequest(content = "   \n  "))
    }
}
