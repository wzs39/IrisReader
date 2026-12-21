package com.iris.reader.engine.comic

import androidx.lifecycle.SavedStateHandle
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.EffectiveComicReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.ui.study.NoOpReaderStudyGateway
import com.iris.reader.engine.comic.cache.ComicPageDiskCache
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.image.ComicImageInspector
import com.iris.reader.engine.comic.image.ComicPageInspection
import com.iris.reader.engine.comic.interaction.ComicLongPressEvent
import com.iris.reader.engine.comic.ocr.ComicPageOcrRecognizer
import com.iris.reader.engine.comic.repository.OpenedComicSession
import com.iris.reader.engine.comic.source.ComicArchiveReader
import com.iris.reader.engine.comic.source.ComicPageDescriptor
import com.iris.reader.engine.comic.source.ComicPageDimensions
import com.iris.reader.engine.comic.source.ComicPageSource
import com.iris.reader.engine.comic.ui.ComicReaderGateway
import com.iris.reader.engine.comic.ui.ComicReaderViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ComicReaderViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class CloseTrackingPageSource(
        private val delegate: ComicPageSource,
    ) : ComicPageSource {
        val closed = AtomicBoolean(false)
        override fun listPages(): List<ComicPageDescriptor> = delegate.listPages()
        override fun openPageStream(pageIndex: Int): InputStream? = delegate.openPageStream(pageIndex)
        override fun readPageDimensions(pageIndex: Int): ComicPageDimensions? = delegate.readPageDimensions(pageIndex)
        override fun close() {
            closed.set(true)
            delegate.close()
        }
    }

    private class FakeComicImageInspector : ComicImageInspector {
        override fun inspectDimensions(file: File): ComicPageDimensions =
            ComicPageDimensions(rawWidth = 800, rawHeight = 1200)

        override fun inspectPage(file: File, autoCrop: Boolean): ComicPageInspection =
            ComicPageInspection(
                dimensions = ComicPageDimensions(800, 1200),
                cropRect = if (autoCrop) NormalizedCropRect(0.1f, 0.1f, 0.9f, 0.9f) else NormalizedCropRect.FULL,
            )
    }

    private class FakeComicReaderGateway(
        private val book: Book,
        private val cbzFile: File,
        private val cacheDir: File,
        private val sourceRef: CloseTrackingPageSource,
    ) : ComicReaderGateway {
        val prefsFlow = MutableStateFlow(UserPreferences())
        val overrideFlow = MutableStateFlow(BookReaderOverride())

        var savedPageIndex: Int? = null
        var savedProgress: Float? = null
        var recordedSessionCount: Int = 0
        var lastSessionDuration: Long = 0L

        override val globalPreferences: Flow<UserPreferences> = prefsFlow

        override suspend fun getBookById(bookId: String): Book? =
            if (bookId == book.id) book else null

        override suspend fun openBook(book: Book): OpenedComicSession {
            val effective = resolveEffectiveComicSettings(book.id, prefsFlow.value)
            return OpenedComicSession(
                book = book,
                pageSource = sourceRef,
                diskCache = ComicPageDiskCache(cacheDir),
                inspector = FakeComicImageInspector(),
                effectiveSettings = effective,
                ioDispatcher = Dispatchers.Unconfined,
            )
        }

        override fun observeOverride(bookId: String): Flow<BookReaderOverride> = overrideFlow

        override fun updateOverride(
            bookId: String,
            transform: (BookReaderOverride) -> BookReaderOverride,
        ): BookReaderOverride {
            val next = transform(overrideFlow.value)
            overrideFlow.value = next
            return next
        }

        override fun resetBookOverrides(bookId: String) {
            overrideFlow.value = BookReaderOverride()
        }

        override fun resolveEffectiveComicSettings(
            bookId: String,
            globalPrefs: UserPreferences,
        ): EffectiveComicReaderSettings {
            val ov = overrideFlow.value
            return EffectiveComicReaderSettings(
                readingMode = ov.comicReadingMode ?: globalPrefs.comicReadingMode,
                autoCropBorders = ov.comicAutoCropBorders ?: globalPrefs.comicAutoCropBorders,
                dualPageInLandscape = ov.comicDualPageInLandscape ?: globalPrefs.comicDualPageInLandscape,
                coverPageOffset = ov.comicCoverPageOffset ?: globalPrefs.comicCoverPageOffset,
                canvasBackground = ov.comicCanvasBackground ?: globalPrefs.comicCanvasBackground,
                screenOrientationLock = ov.screenOrientationLock ?: globalPrefs.screenOrientationLock,
                volumeKeyPageTurn = globalPrefs.volumeKeyPageTurn,
                keepScreenOn = globalPrefs.keepScreenOn,
            )
        }

        override suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit) {
            // Not exercised in pure JVM override tests.
        }

        override suspend fun saveProgress(
            bookId: String,
            pageIndex: Int,
            totalPages: Int,
            pinX: Float,
            pinY: Float,
            readAtMillis: Long,
        ): Float {
            savedPageIndex = pageIndex
            val p = if (totalPages <= 1) 1f else pageIndex.toFloat() / (totalPages - 1).toFloat()
            savedProgress = p
            return p
        }

        override suspend fun recordSession(
            bookId: String,
            startedAt: Long,
            endedAt: Long,
            startProgress: Float,
            endProgress: Float,
        ) {
            val duration = endedAt - startedAt
            if (duration >= 2_000L) {
                recordedSessionCount++
                lastSessionDuration = duration
            }
        }
    }

    private fun createCbz(pageCount: Int): File {
        val file = tempFolder.newFile("reader_vm_${System.nanoTime()}.cbz")
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for (i in 1..pageCount) {
                zos.putNextEntry(ZipEntry(String.format("%03d.jpg", i)))
                zos.write(byteArrayOf(i.toByte(), 2, 3))
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun restoresAndClampsComicLocatorAndHandlesOverridesAndReset() = runTest {
        val cbz = createCbz(pageCount = 5)
        val source = CloseTrackingPageSource(ComicArchiveReader.openZip(cbz))
        val savedBook = Book(
            id = "comic-vm-1",
            fileFingerprint = "fp-vm-1",
            title = "Test Comic",
            format = BookFormat.CBZ,
            category = BookCategory.COMIC,
            sourceUri = cbz.toURI().toString(),
            localCopyPath = cbz.absolutePath,
            lastLocatorJson = LocatorJson.encode(ComicLocator(pageIndex = 99)), // out-of-bounds
            addedAt = 1_000L,
        )
        val gateway = FakeComicReaderGateway(savedBook, cbz, tempFolder.newFolder("vm_cache_1"), source)
        val vm = ComicReaderViewModel(SavedStateHandle(mapOf("bookId" to "comic-vm-1")), gateway)

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(5, state.totalPages)
        // Clamped from 99 -> last valid page index 4
        assertEquals(4, state.currentPageIndex)
        assertEquals(1f, state.progress, 0.001f)

        // Apply per-book comic overrides
        vm.setReadingMode(ComicReadingMode.RTL)
        vm.setAutoCropBorders(true)
        vm.setDualPageInLandscape(false)
        vm.setCoverPageOffset(false)
        vm.setCanvasBackground(ComicCanvasBackground.CHARCOAL)

        val overridden = vm.uiState.value.effectiveSettings
        assertEquals(ComicReadingMode.RTL, overridden.readingMode)
        assertTrue(overridden.autoCropBorders)
        assertFalse(overridden.dualPageInLandscape)
        assertFalse(overridden.coverPageOffset)
        assertEquals(ComicCanvasBackground.CHARCOAL, overridden.canvasBackground)

        // Reset restores global defaults
        vm.resetBookSettings()
        val reset = vm.uiState.value.effectiveSettings
        assertEquals(ComicReadingMode.WEBTOON, reset.readingMode)
        assertFalse(reset.autoCropBorders)
        assertTrue(reset.dualPageInLandscape)
        assertTrue(reset.coverPageOffset)
        assertEquals(ComicCanvasBackground.PURE_BLACK, reset.canvasBackground)
        assertNotNull(vm.uiState.value.statusMessage)

        vm.closeSession()
        assertTrue(source.closed.get())
    }

    @Test
    fun handlesPinBubbleAndFlushPersistsProgressSessionAndClosesSource() = runTest {
        val cbz = createCbz(pageCount = 4)
        val source = CloseTrackingPageSource(ComicArchiveReader.openZip(cbz))
        val book = Book(
            id = "comic-vm-2",
            fileFingerprint = "fp-vm-2",
            title = "Pin Comic",
            format = BookFormat.CBZ,
            category = BookCategory.COMIC,
            sourceUri = cbz.toURI().toString(),
            localCopyPath = cbz.absolutePath,
            lastLocatorJson = LocatorJson.encode(ComicLocator(pageIndex = 1)),
            addedAt = 1_000L,
        )
        val gateway = FakeComicReaderGateway(book, cbz, tempFolder.newFolder("vm_cache_2"), source)
        val vm = ComicReaderViewModel(SavedStateHandle(mapOf("bookId" to "comic-vm-2")), gateway)

        assertEquals(1, vm.uiState.value.currentPageIndex)

        val pinEvent = ComicLongPressEvent(
            pageIndex = 1,
            locator = ComicLocator(pageIndex = 1, pinX = 0.42f, pinY = 0.31f),
            screenX = 420f,
            screenY = 510f,
        )
        vm.onLongPressPin(pinEvent)
        assertEquals(pinEvent, vm.uiState.value.activeLongPress)
        vm.dismissLongPressPin()
        assertNull(vm.uiState.value.activeLongPress)

        vm.onResumeSession(nowMillis = 10_000L)
        vm.jumpToPage(3)
        assertEquals(3, vm.uiState.value.currentPageIndex)

        vm.flushAndClose(nowMillis = 25_000L)
        assertEquals(3, gateway.savedPageIndex)
        assertEquals(1f, gateway.savedProgress!!, 0.001f)
        assertEquals(1, gateway.recordedSessionCount)
        assertEquals(15_000L, gateway.lastSessionDuration)
        assertTrue(source.closed.get())
    }

    @Test
    fun routeLocatorPinEditorRegionalOcrAndJumpToNoteWork() = runTest {
        val cbz = createCbz(pageCount = 5)
        val source = CloseTrackingPageSource(ComicArchiveReader.openZip(cbz))
        val book = Book(
            id = "comic-vm-3",
            fileFingerprint = "fp-vm-3",
            title = "OCR Comic",
            format = BookFormat.CBZ,
            category = BookCategory.COMIC,
            sourceUri = cbz.toURI().toString(),
            localCopyPath = cbz.absolutePath,
            lastLocatorJson = LocatorJson.encode(ComicLocator(pageIndex = 0)),
            addedAt = 1_000L,
        )
        val gateway = FakeComicReaderGateway(book, cbz, tempFolder.newFolder("vm_cache_3"), source)
        val fakeOcr = object : ComicPageOcrRecognizer {
            override suspend fun recognizeAtPin(
                bookId: String,
                pageIndex: Int,
                cachedFile: File,
                dimensions: ComicPageDimensions,
                pinX: Float,
                pinY: Float,
            ): WordTapEvent = WordTapEvent(
                bookId = bookId,
                word = "ナルト",
                sentenceContext = "ナルトの忍道",
                locator = ComicLocator(pageIndex = pageIndex, pinX = pinX, pinY = pinY),
            )
        }
        val routeJson = LocatorJson.encode(ComicLocator(pageIndex = 3, pinX = 0.25f, pinY = 0.5f))
        val vm = ComicReaderViewModel(
            savedStateHandle = SavedStateHandle(mapOf("bookId" to "comic-vm-3", "locator" to routeJson)),
            gateway = gateway,
            studyGateway = NoOpReaderStudyGateway,
            ocrRecognizer = fakeOcr,
        )

        assertEquals(3, vm.uiState.value.currentPageIndex)

        val pinEvent = ComicLongPressEvent(
            pageIndex = 3,
            locator = ComicLocator(pageIndex = 3, pinX = 0.3f, pinY = 0.4f),
            screenX = 300f,
            screenY = 400f,
        )
        vm.openPinAnnotationEditor(pinEvent)
        assertEquals(AnnotationType.COMIC_PIN, vm.studyState.value.annotationEditor?.annotationType)

        vm.runRegionalOcrAtPin(pinEvent)
        assertFalse(vm.uiState.value.isRunningOcr)
        assertEquals("ナルト", vm.studyState.value.lookupBubble?.word)

        vm.jumpToNote(
            NoteAnnotation(
                id = "cn1",
                bookId = "comic-vm-3",
                locator = ComicLocator(pageIndex = 1, pinX = 0.2f, pinY = 0.2f),
                highlightColorKey = "pink",
                quoteText = "第 2 页图钉",
                comment = "经典分镜",
                type = AnnotationType.COMIC_PIN,
                updatedAt = 1L,
            ),
        )
        assertEquals(1, vm.uiState.value.currentPageIndex)

        vm.closeSession()
        assertTrue(source.closed.get())
    }
}
