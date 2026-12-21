package com.iris.reader.engine.pdf

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.EffectivePdfReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfCropMargins
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.PdfOddEvenCropProfile
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.engine.pdf.crop.PdfGrayscaleFrame
import com.iris.reader.engine.pdf.model.PdfViewportRect
import com.iris.reader.engine.pdf.ocr.UnavailablePdfRegionalOcrEngine
import com.iris.reader.engine.pdf.parser.PdfMetadataInspector
import com.iris.reader.engine.pdf.parser.PdfOpenResult
import com.iris.reader.engine.pdf.render.PdfPageRenderer
import com.iris.reader.engine.pdf.repository.OpenedPdfSession
import com.iris.reader.engine.pdf.repository.PdfSessionOpenResult
import com.iris.reader.engine.pdf.text.PdfTextWordExtractor
import com.iris.reader.engine.pdf.ui.PdfLoadPhase
import com.iris.reader.engine.pdf.ui.PdfReaderGateway
import com.iris.reader.engine.pdf.ui.PdfReaderViewModel
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalCoroutinesApi::class)
class PdfReaderViewModelTest {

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

    private class CloseTrackingRenderer(override val pageCount: Int) : PdfPageRenderer {
        val closed = AtomicBoolean(false)
        override suspend fun renderThumbnailGrayscale(pageIndex: Int, maxEdgePx: Int): PdfGrayscaleFrame {
            val pixels = IntArray(100 * 100) { 255 }
            for (y in 12 until 88) {
                for (x in 12 until 88) pixels[y * 100 + x] = 30
            }
            return PdfGrayscaleFrame(100, 100, pixels)
        }
        override suspend fun renderRegionBitmap(
            pageIndex: Int,
            targetWidthPx: Int,
            targetHeightPx: Int,
            region: PdfViewportRect,
            filterMode: PdfColorFilterMode,
            cacheResult: Boolean,
        ): Bitmap? = null
        override fun invalidateCache() {}
        override fun close() { closed.set(true) }
    }

    private class FakePdfReaderGateway(
        private val book: Book,
        private val pdfFile: File,
        private val renderer: CloseTrackingRenderer?,
    ) : PdfReaderGateway {
        val prefsFlow = MutableStateFlow(UserPreferences())
        val overrideFlow = MutableStateFlow(BookReaderOverride())

        var rememberedPassword: String? = null
        var lastSavedPage: Int? = null
        var recordedSessionMillis: Long = 0L

        override val globalPreferences: Flow<UserPreferences> = prefsFlow

        override suspend fun getBookById(bookId: String): Book? =
            if (bookId == book.id) book else null

        override suspend fun openBook(
            book: Book,
            explicitPassword: String?,
            rememberPassword: Boolean,
        ): PdfSessionOpenResult {
            val candidate = explicitPassword ?: rememberedPassword
            return when (val inspected = PdfMetadataInspector.inspect(pdfFile, candidate)) {
                PdfOpenResult.PasswordRequired -> PdfSessionOpenResult.PasswordRequired
                PdfOpenResult.InvalidPassword -> PdfSessionOpenResult.InvalidPassword
                is PdfOpenResult.Corrupted -> PdfSessionOpenResult.Corrupted(inspected.reason)
                is PdfOpenResult.Opened -> {
                    if (!explicitPassword.isNullOrEmpty() && rememberPassword) {
                        rememberedPassword = explicitPassword
                    }
                    val doc = if (candidate.isNullOrEmpty()) PDDocument.load(pdfFile) else PDDocument.load(pdfFile, candidate)
                    PdfSessionOpenResult.Opened(
                        OpenedPdfSession(
                            book = book,
                            resolvedFile = pdfFile,
                            metadata = inspected.metadata,
                            effectiveSettings = resolveEffectivePdfSettings(book.id, prefsFlow.value),
                            pdDocument = doc,
                            pageRenderer = renderer,
                            textLayerProvider = PdfTextWordExtractor,
                            ocrEngine = UnavailablePdfRegionalOcrEngine(),
                            ioDispatcher = Dispatchers.Unconfined,
                        ),
                    )
                }
            }
        }

        override suspend fun clearSavedPassword(fileFingerprint: String) {
            rememberedPassword = null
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

        override fun resolveEffectivePdfSettings(
            bookId: String,
            globalPrefs: UserPreferences,
        ): EffectivePdfReaderSettings {
            val ov = overrideFlow.value
            return EffectivePdfReaderSettings(
                readingMode = ov.pdfReadingMode ?: globalPrefs.pdfReadingMode,
                colorFilterMode = ov.pdfColorFilterMode ?: globalPrefs.pdfColorFilterMode,
                followSystemDarkFilter = globalPrefs.pdfFollowSystemDarkFilter,
                customOddEvenCrop = ov.pdfCustomOddEvenCrop,
                dualColumnOverlap = ov.pdfDualColumnOverlap ?: globalPrefs.pdfDualColumnOverlap,
                screenOrientationLock = ov.screenOrientationLock ?: globalPrefs.screenOrientationLock,
                volumeKeyPageTurn = globalPrefs.volumeKeyPageTurn,
                keepScreenOn = globalPrefs.keepScreenOn,
            )
        }

        override suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit) {}

        override suspend fun saveProgress(
            bookId: String,
            pageIndex: Int,
            totalPages: Int,
            subViewportIndex: Int,
            readAtMillis: Long,
        ): Float {
            lastSavedPage = pageIndex
            return if (totalPages <= 1) 1f else pageIndex.toFloat() / (totalPages - 1).toFloat()
        }

        override suspend fun recordSession(
            bookId: String,
            startedAt: Long,
            endedAt: Long,
            startProgress: Float,
            endProgress: Float,
        ) {
            val dur = endedAt - startedAt
            if (dur >= 2_000L) recordedSessionMillis += dur
        }
    }

    private fun createPdf(name: String, password: String? = null): File {
        val file = tempFolder.newFile(name)
        PDDocument().use { doc ->
            // Page 0: digital text
            val p0 = PDPage(PDRectangle.A4)
            doc.addPage(p0)
            PDPageContentStream(doc, p0).use { s ->
                s.beginText()
                s.setFont(PDType1Font.HELVETICA, 12f)
                s.newLineAtOffset(72f, 740f)
                s.showText("Calculus theorem proof.")
                s.endText()
            }
            // Page 1: blank/scanned page (no text layer)
            doc.addPage(PDPage(PDRectangle.A4))
            // Page 2: extra page for jumping
            doc.addPage(PDPage(PDRectangle.A4))

            if (password != null) {
                val policy = StandardProtectionPolicy("owner", password, AccessPermission()).apply {
                    encryptionKeyLength = 128
                    isPreferAES = true
                }
                doc.protect(policy)
            }
            doc.save(file)
        }
        return file
    }

    private fun bookFor(id: String, file: File, lastPage: Int = 0) = Book(
        id = id,
        fileFingerprint = "fp-$id",
        title = "Textbook",
        format = BookFormat.PDF,
        category = BookCategory.TEXTBOOK,
        sourceUri = file.toURI().toString(),
        localCopyPath = file.absolutePath,
        lastLocatorJson = LocatorJson.encode(PdfLocator(pageIndex = lastPage)),
        addedAt = 1_000L,
    )

    @Test
    fun encryptedPdfUnlocksRemembersPasswordAndSupportsJumpBackStack() = runTest {
        val file = createPdf("enc_vm.pdf", password = "secret")
        val gateway = FakePdfReaderGateway(bookFor("enc-1", file, lastPage = 0), file, renderer = null)
        val vm = PdfReaderViewModel(SavedStateHandle(mapOf("bookId" to "enc-1")), gateway)

        assertEquals(PdfLoadPhase.PasswordPrompt(isRetryError = false), vm.uiState.value.phase)
        vm.submitPassword("wrong", remember = true)
        assertEquals(PdfLoadPhase.PasswordPrompt(isRetryError = true), vm.uiState.value.phase)

        vm.submitPassword("secret", remember = true)
        assertTrue(vm.uiState.value.phase is PdfLoadPhase.Ready)
        assertEquals("secret", gateway.rememberedPassword)

        vm.jumpToPage(2, pushToJumpBack = true)
        assertEquals(2, vm.uiState.value.currentPageIndex)
        assertTrue(vm.uiState.value.canJumpBack)

        vm.jumpBack()
        assertEquals(0, vm.uiState.value.currentPageIndex)
        assertFalse(vm.uiState.value.canJumpBack)

        vm.closeSession()
    }

    @Test
    fun dualColumnSteppingWordLookupScannedHintOverridesAndFlushWork() = runTest {
        val file = createPdf("main_vm.pdf")
        val renderer = CloseTrackingRenderer(pageCount = 3)
        val gateway = FakePdfReaderGateway(bookFor("pdf-1", file, lastPage = 0), file, renderer)
        val vm = PdfReaderViewModel(SavedStateHandle(mapOf("bookId" to "pdf-1")), gateway)

        assertTrue(vm.uiState.value.phase is PdfLoadPhase.Ready)
        assertEquals(0, vm.uiState.value.currentPageIndex)

        // Digital word hit on page 0
        val sampleWord = PDDocument.load(file).use { PdfTextWordExtractor.extractWords(it, 0).first() }
        vm.onPageCoordinateTap(
            pageIndex = 0,
            normX = sampleWord.normX + sampleWord.normW * 0.5f,
            normY = sampleWord.normY + sampleWord.normH * 0.5f,
            screenX = 200f,
            screenY = 200f,
        )
        assertNotNull(vm.uiState.value.activeWordTap)
        assertEquals("Calculus", vm.uiState.value.activeWordTap!!.word)
        vm.dismissWordTap()
        assertNull(vm.uiState.value.activeWordTap)

        // Scanned/blank page 1 offers non-intrusive area-note fallback pill
        vm.jumpToPage(1, pushToJumpBack = false)
        vm.onPageCoordinateTap(1, 0.5f, 0.5f, 500f, 500f)
        assertNull(vm.uiState.value.activeWordTap)
        assertNotNull(vm.uiState.value.pendingAreaNoteLocator)
        vm.dismissPendingAreaNote()

        // Switch to DUAL_COLUMN + step forward/backward
        vm.setReadingMode(PdfReadingMode.DUAL_COLUMN)
        vm.updateViewportAspectRatio(1000f, 2000f)
        assertTrue(vm.uiState.value.currentPageViewports.size >= 2)
        val initialSub = vm.uiState.value.currentSubViewportIndex
        vm.stepForward()
        assertTrue(
            vm.uiState.value.currentSubViewportIndex > initialSub || vm.uiState.value.currentPageIndex > 1,
        )
        vm.stepBackward()
        assertEquals(1, vm.uiState.value.currentPageIndex)

        // Manual odd/even crop & reset
        val customCrop = PdfCropMargins(0.15f, 0.08f, 0.90f, 0.92f)
        vm.updateCurrentParityCrop(customCrop)
        assertEquals(customCrop, vm.uiState.value.effectiveSettings.customOddEvenCrop?.evenMargins)
        vm.setColorFilterMode(PdfColorFilterMode.NIGHT_SOFT_INVERT)
        assertEquals(PdfColorFilterMode.NIGHT_SOFT_INVERT, vm.uiState.value.effectiveColorFilter)
        vm.resetBookSettings()
        assertEquals(PdfReadingMode.ORIGINAL, vm.uiState.value.effectiveSettings.readingMode)
        assertNull(vm.uiState.value.effectiveSettings.customOddEvenCrop)

        // Flush progress, session, and close session cleanly
        vm.onResumeSession(nowMillis = 1_000L)
        vm.jumpToPage(2, pushToJumpBack = false)
        vm.flushAndClose(nowMillis = 11_000L)
        assertEquals(2, gateway.lastSavedPage)
        assertEquals(10_000L, gateway.recordedSessionMillis)
        assertTrue(renderer.closed.get())
    }

    @Test
    fun routeLocatorOverridesSavedPageAndAreaNoteFallbackWorks() = runTest {
        val file = createPdf("route_vm.pdf")
        val gateway = FakePdfReaderGateway(bookFor("pdf-route", file, lastPage = 0), file, renderer = null)
        val routeJson = LocatorJson.encode(PdfLocator(pageIndex = 2))
        val vm = PdfReaderViewModel(
            SavedStateHandle(mapOf("bookId" to "pdf-route", "locator" to routeJson)),
            gateway,
        )

        assertTrue(vm.uiState.value.phase is PdfLoadPhase.Ready)
        assertEquals(2, vm.uiState.value.currentPageIndex)

        // Blank page tap offers pending area-note locator fallback
        vm.onPageCoordinateTap(pageIndex = 2, normX = 0.5f, normY = 0.4f, screenX = 500f, screenY = 500f)
        assertNotNull(vm.uiState.value.pendingAreaNoteLocator)
        vm.openPendingAreaNoteEditor()
        assertNull(vm.uiState.value.pendingAreaNoteLocator)
        assertEquals(AnnotationType.AREA_NOTE, vm.studyState.value.annotationEditor?.annotationType)

        vm.jumpToNote(
            NoteAnnotation(
                id = "pn1",
                bookId = "pdf-route",
                locator = PdfLocator(pageIndex = 0, normX = 0.2f, normY = 0.2f),
                highlightColorKey = "mint",
                quoteText = "区域便签",
                comment = "复习这里",
                type = AnnotationType.AREA_NOTE,
                updatedAt = 1L,
            ),
        )
        assertEquals(0, vm.uiState.value.currentPageIndex)
        assertTrue(vm.uiState.value.canJumpBack)

        vm.closeSession()
    }
}
