package com.iris.reader.engine.comic

import com.iris.reader.core.datastore.EffectiveComicReaderSettings
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.engine.comic.cache.ComicPageDiskCache
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.image.ComicImageInspector
import com.iris.reader.engine.comic.image.ComicPageInspection
import com.iris.reader.engine.comic.repository.ComicPageResult
import com.iris.reader.engine.comic.repository.OpenedComicSession
import com.iris.reader.engine.comic.source.ComicArchiveReader
import com.iris.reader.engine.comic.source.ComicPageDescriptor
import com.iris.reader.engine.comic.source.ComicPageDimensions
import com.iris.reader.engine.comic.source.ComicPageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ComicBookRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class CountingComicPageSource(
        private val delegate: ComicPageSource,
        private val onOpenStream: ((Int) -> Unit)? = null,
    ) : ComicPageSource {
        val streamOpens = ConcurrentHashMap<Int, AtomicInteger>()
        val closed = AtomicBoolean(false)

        override fun listPages(): List<ComicPageDescriptor> = delegate.listPages()

        override fun openPageStream(pageIndex: Int): InputStream? {
            streamOpens.computeIfAbsent(pageIndex) { AtomicInteger(0) }.incrementAndGet()
            onOpenStream?.invoke(pageIndex)
            return delegate.openPageStream(pageIndex)
        }

        override fun readPageDimensions(pageIndex: Int): ComicPageDimensions? =
            delegate.readPageDimensions(pageIndex)

        override fun close() {
            closed.set(true)
            delegate.close()
        }

        fun openCount(pageIndex: Int): Int = streamOpens[pageIndex]?.get() ?: 0
    }

    private class FakeComicImageInspector(
        private val corruptMarker: ByteArray = "CORRUPT".toByteArray(Charsets.UTF_8),
        private val knownDimensions: ComicPageDimensions = ComicPageDimensions(1000, 1500),
    ) : ComicImageInspector {
        val inspectCalls = AtomicInteger(0)

        override fun inspectDimensions(file: File): ComicPageDimensions? {
            if (!file.isFile || file.length() <= 0L) return null
            if (file.readBytes().contentEquals(corruptMarker)) return null
            return knownDimensions
        }

        override fun inspectPage(file: File, autoCrop: Boolean): ComicPageInspection? {
            inspectCalls.incrementAndGet()
            val dims = inspectDimensions(file) ?: return null
            val crop = if (autoCrop) {
                NormalizedCropRect(0.05f, 0.05f, 0.95f, 0.95f)
            } else {
                NormalizedCropRect.FULL
            }
            return ComicPageInspection(dims, crop)
        }
    }

    private fun sampleBook(file: File): Book = Book(
        id = "comic-test-1",
        fileFingerprint = "fp-comic-001",
        title = "Sample Manga",
        format = BookFormat.CBZ,
        category = BookCategory.COMIC,
        sourceUri = file.toURI().toString(),
        localCopyPath = file.absolutePath,
        addedAt = 1_000L,
    )

    private fun sampleSettings(autoCrop: Boolean = false): EffectiveComicReaderSettings =
        EffectiveComicReaderSettings(
            readingMode = ComicReadingMode.RTL,
            autoCropBorders = autoCrop,
            dualPageInLandscape = true,
            coverPageOffset = true,
            canvasBackground = ComicCanvasBackground.PURE_BLACK,
            screenOrientationLock = ScreenOrientationLock.SYSTEM,
            volumeKeyPageTurn = true,
            keepScreenOn = true,
        )

    private fun createTestCbz(
        name: String,
        entries: List<Pair<String, ByteArray>>,
    ): File {
        val cbz = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(cbz)).use { zos ->
            for ((entryName, bytes) in entries) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return cbz
    }

    @Test
    fun cachesExtractedPagesOnDiskAndSkipsReExtractionAcrossSessions() = runTest {
        val page0 = byteArrayOf(10, 20, 30, 40)
        val page1 = byteArrayOf(50, 60, 70, 80)
        val cbz = createTestCbz(
            "cache_hit.cbz",
            listOf("001.jpg" to page0, "002.jpg" to page1),
        )
        val cacheDir = tempFolder.newFolder("comic_disk_cache")
        val diskCache = ComicPageDiskCache(cacheDir)
        val inspector = FakeComicImageInspector()
        val book = sampleBook(cbz)

        val source1 = CountingComicPageSource(ComicArchiveReader.openZip(cbz))
        OpenedComicSession(
            book = book,
            pageSource = source1,
            diskCache = diskCache,
            inspector = inspector,
            effectiveSettings = sampleSettings(autoCrop = true),
            ioDispatcher = Dispatchers.IO,
        ).use { session ->
            val result1 = session.preparePage(0)
            assertTrue(result1 is ComicPageResult.Ready)
            val prepared = (result1 as ComicPageResult.Ready).page
            assertArrayEquals(page0, prepared.cachedFile.readBytes())
            assertEquals(NormalizedCropRect(0.05f, 0.05f, 0.95f, 0.95f), prepared.cropRect)
            assertEquals(1, source1.openCount(0))

            // Second call in same session hits memoized cache without re-extracting.
            val result2 = session.preparePage(0)
            assertTrue(result2 is ComicPageResult.Ready)
            assertEquals(1, source1.openCount(0))

            // Dimensions lookup uses cached metadata.
            val dims = session.getPageDimensions(0)
            assertNotNull(dims)
            assertEquals(1000, dims!!.effectiveWidth)
            assertEquals(1500, dims.effectiveHeight)
        }
        assertTrue(source1.closed.get())

        // Recreated session over the same disk cache must NOT re-extract page 0 from the zip.
        val source2 = CountingComicPageSource(ComicArchiveReader.openZip(cbz))
        OpenedComicSession(
            book = book,
            pageSource = source2,
            diskCache = diskCache,
            inspector = inspector,
            effectiveSettings = sampleSettings(autoCrop = false),
            ioDispatcher = Dispatchers.IO,
        ).use { session ->
            val result = session.preparePage(0)
            assertTrue(result is ComicPageResult.Ready)
            assertEquals(NormalizedCropRect.FULL, (result as ComicPageResult.Ready).page.cropRect)
            assertEquals(0, source2.openCount(0))
        }
        assertTrue(source2.closed.get())
    }

    @Test
    fun returnsCorruptedForEmptyOrBadPagesWithoutCrashingAdjacentPages() = runTest {
        val good = byteArrayOf(1, 2, 3, 4)
        val corrupt = "CORRUPT".toByteArray(Charsets.UTF_8)
        val empty = ByteArray(0)
        val cbz = createTestCbz(
            "mixed_health.cbz",
            listOf(
                "001.jpg" to good,
                "002.jpg" to corrupt,
                "003.jpg" to empty,
                "004.jpg" to good,
            ),
        )
        val diskCache = ComicPageDiskCache(tempFolder.newFolder("mixed_cache"))
        val inspector = FakeComicImageInspector()
        val source = CountingComicPageSource(ComicArchiveReader.openZip(cbz))

        OpenedComicSession(
            book = sampleBook(cbz),
            pageSource = source,
            diskCache = diskCache,
            inspector = inspector,
            effectiveSettings = sampleSettings(),
            ioDispatcher = Dispatchers.IO,
        ).use { session ->
            assertTrue(session.preparePage(0) is ComicPageResult.Ready)
            assertTrue(session.preparePage(1) is ComicPageResult.Corrupted)
            assertTrue(session.preparePage(2) is ComicPageResult.Corrupted)
            assertTrue(session.preparePage(3) is ComicPageResult.Ready)
            assertTrue(session.preparePage(99) is ComicPageResult.Corrupted)
            assertNull(session.getPageDimensions(1))
        }
    }

    @Test
    fun closeCancelsInFlightPrefetchAndClosesUnderlyingSource() = runTest {
        val bytes = byteArrayOf(9, 8, 7)
        val cbz = createTestCbz(
            "close_test.cbz",
            (1..6).map { idx -> "00$idx.jpg" to bytes },
        )
        val startedLatch = CountDownLatch(1)
        val releaseLatch = CountDownLatch(1)
        val source = CountingComicPageSource(
            delegate = ComicArchiveReader.openZip(cbz),
            onOpenStream = {
                startedLatch.countDown()
                releaseLatch.await(3, TimeUnit.SECONDS)
            },
        )
        val diskCache = ComicPageDiskCache(tempFolder.newFolder("close_cache"))
        val session = OpenedComicSession(
            book = sampleBook(cbz),
            pageSource = source,
            diskCache = diskCache,
            inspector = FakeComicImageInspector(),
            effectiveSettings = sampleSettings(),
            ioDispatcher = Dispatchers.IO,
        )

        session.prefetchAround(currentPageIndex = 0)
        assertTrue(startedLatch.await(2, TimeUnit.SECONDS))

        session.close()
        releaseLatch.countDown()

        assertTrue(source.closed.get())
        assertTrue(session.preparePage(0) is ComicPageResult.Corrupted)
        // Second close must remain idempotent.
        session.close()
    }
}
