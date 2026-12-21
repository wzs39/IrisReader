package com.iris.reader.engine.pdf

import android.graphics.Bitmap
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.SecureCredentialStore
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.engine.pdf.crop.PdfGrayscaleFrame
import com.iris.reader.engine.pdf.model.PdfViewportRect
import com.iris.reader.engine.pdf.ocr.OcrCropWindow
import com.iris.reader.engine.pdf.ocr.OcrWordHit
import com.iris.reader.engine.pdf.ocr.PdfRegionalOcrEngine
import com.iris.reader.engine.pdf.ocr.UnavailablePdfRegionalOcrEngine
import com.iris.reader.engine.pdf.progress.PdfProgressStore
import com.iris.reader.engine.pdf.progress.PdfProgressTracker
import com.iris.reader.engine.pdf.render.PdfPageRenderer
import com.iris.reader.engine.pdf.repository.PdfBookRepository
import com.iris.reader.engine.pdf.repository.PdfRendererFactory
import com.iris.reader.engine.pdf.repository.PdfSessionOpenResult
import com.iris.reader.engine.pdf.repository.PdfSourceOpener
import com.iris.reader.engine.pdf.repository.PdfWordLookupResult
import com.iris.reader.engine.pdf.security.PdfPasswordVault
import com.iris.reader.engine.pdf.text.PdfTextWordExtractor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class PdfBookRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryCredentialStore : SecureCredentialStore {
        val map = mutableMapOf<String, String>()
        override suspend fun putSecret(key: String, value: String) { map[key] = value }
        override suspend fun getSecret(key: String): String? = map[key]
        override suspend fun removeSecret(key: String) { map.remove(key) }
        override suspend fun clearAll() { map.clear() }
    }

    private class InMemoryPrefsDataStore : DataStore<Preferences> {
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(flow.value)
            flow.value = updated
            return updated
        }
    }

    private class FakePdfRenderer(override val pageCount: Int) : PdfPageRenderer {
        val closed = AtomicBoolean(false)
        override suspend fun renderThumbnailGrayscale(pageIndex: Int, maxEdgePx: Int): PdfGrayscaleFrame {
            val pixels = IntArray(100 * 100) { 255 }
            val left = if (pageIndex % 2 == 0) 18 else 6
            val right = if (pageIndex % 2 == 0) 94 else 82
            for (y in 12 until 88) {
                for (x in left until right) pixels[y * 100 + x] = 30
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

    private class NoopProgressStore : PdfProgressStore {
        override suspend fun saveBookProgress(bookId: String, progress: Float, locatorJson: String, readAtMillis: Long) {}
        override suspend fun insertSessionAndAddDuration(session: ReadingSession) {}
    }

    private fun createPdf(
        name: String,
        textOnPage0: String? = null,
        password: String? = null,
        pageCount: Int = 2,
    ): File {
        val file = tempFolder.newFile(name)
        PDDocument().use { doc ->
            repeat(pageCount) { idx ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                if (idx == 0 && !textOnPage0.isNullOrBlank()) {
                    PDPageContentStream(doc, page).use { stream ->
                        stream.beginText()
                        stream.setFont(PDType1Font.HELVETICA, 12f)
                        stream.newLineAtOffset(72f, 740f)
                        stream.showText(textOnPage0)
                        stream.endText()
                    }
                }
            }
            if (password != null) {
                val policy = StandardProtectionPolicy("owner-key", password, AccessPermission()).apply {
                    encryptionKeyLength = 128
                    isPreferAES = true
                }
                doc.protect(policy)
            }
            doc.save(file)
        }
        return file
    }

    private fun buildRepo(
        pdfFile: File,
        credentials: InMemoryCredentialStore,
        ocrEngine: PdfRegionalOcrEngine,
        rendererRef: FakePdfRenderer?,
    ): PdfBookRepository = PdfBookRepository(
        sourceOpener = object : PdfSourceOpener {
            override suspend fun resolveLocalFile(book: Book): File = pdfFile
        },
        rendererFactory = object : PdfRendererFactory {
            override fun create(file: File, bookFingerprint: String, isEncrypted: Boolean): PdfPageRenderer? =
                if (isEncrypted) null else rendererRef
        },
        passwordVault = PdfPasswordVault(credentials),
        textLayerProvider = PdfTextWordExtractor,
        ocrEngine = ocrEngine,
        overrideStore = BookReaderOverrideStore(tempFolder.newFolder("ov_${System.nanoTime()}")),
        preferencesRepository = UserPreferencesRepository(InMemoryPrefsDataStore()),
        progressTracker = PdfProgressTracker(NoopProgressStore()),
    )

    private fun bookFor(file: File, fp: String = "pdf-fp-1") = Book(
        id = "book-$fp",
        fileFingerprint = fp,
        title = "Textbook",
        format = BookFormat.PDF,
        category = BookCategory.TEXTBOOK,
        sourceUri = file.toURI().toString(),
        localCopyPath = file.absolutePath,
        addedAt = 1_000L,
    )

    @Test
    fun encryptedPdfRemembersAndClearsPasswordViaVault() = runTest {
        val file = createPdf("secret.pdf", textOnPage0 = "Calculus theorem", password = "pw123")
        val credentials = InMemoryCredentialStore()
        val repo = buildRepo(file, credentials, UnavailablePdfRegionalOcrEngine(), rendererRef = null)
        val book = bookFor(file, fp = "enc-fp")

        assertTrue(repo.openBook(book, ioDispatcher = Dispatchers.Unconfined) is PdfSessionOpenResult.PasswordRequired)
        assertTrue(repo.openBook(book, explicitPassword = "bad", ioDispatcher = Dispatchers.Unconfined) is PdfSessionOpenResult.InvalidPassword)

        val opened = repo.openBook(book, explicitPassword = "pw123", rememberPassword = true, ioDispatcher = Dispatchers.Unconfined)
        assertTrue(opened is PdfSessionOpenResult.Opened)
        (opened as PdfSessionOpenResult.Opened).session.close()
        assertEquals("pw123", credentials.getSecret("${PdfPasswordVault.KEY_PREFIX}enc-fp"))

        // Re-open without explicitPassword uses vaulted secret
        val reopened = repo.openBook(book, ioDispatcher = Dispatchers.Unconfined)
        assertTrue(reopened is PdfSessionOpenResult.Opened)
        (reopened as PdfSessionOpenResult.Opened).session.close()

        repo.clearSavedPassword("enc-fp")
        assertNull(credentials.getSecret("${PdfPasswordVault.KEY_PREFIX}enc-fp"))
        assertTrue(repo.openBook(book, ioDispatcher = Dispatchers.Unconfined) is PdfSessionOpenResult.PasswordRequired)
    }

    @Test
    fun digitalPageHitsWordAndScannedPageFallsBackToOcrChannelAndClosesCleanly() = runTest {
        val file = createPdf("mixed.pdf", textOnPage0 = "Eigenvalue theorem", pageCount = 2)
        val credentials = InMemoryCredentialStore()
        val fakeRenderer = FakePdfRenderer(pageCount = 2)
        val ocrInvoked = AtomicBoolean(false)
        val fakeOcr = object : PdfRegionalOcrEngine {
            override suspend fun recognizeWord(
                pageIndex: Int,
                cropWindow: OcrCropWindow,
                renderCropBitmap: suspend (OcrCropWindow) -> Bitmap?,
            ): OcrWordHit {
                ocrInvoked.set(true)
                return OcrWordHit(
                    word = "ScannedWord",
                    sentenceContext = "ScannedWord from OCR",
                    localNormX = 0.5f,
                    localNormY = 0.5f,
                    localNormW = 0.2f,
                    localNormH = 0.3f,
                )
            }
        }
        val repo = buildRepo(file, credentials, fakeOcr, fakeRenderer)
        val book = bookFor(file, fp = "mixed-fp")

        val result = repo.openBook(book, ioDispatcher = Dispatchers.Unconfined)
        assertTrue(result is PdfSessionOpenResult.Opened)
        val session = (result as PdfSessionOpenResult.Opened).session

        // Odd/even auto crop profile computed from FakePdfRenderer thumbnails
        val cropProfile = session.computeAutoOddEvenCropProfile()
        assertTrue(cropProfile.oddMargins.left > cropProfile.evenMargins.left)

        // Page 0 has embedded digital text
        val page0Words = session.getPageWords(0)
        assertTrue(page0Words.isNotEmpty())
        val firstWord = page0Words.first()
        val digitalHit = session.lookupWordAt(
            pageIndex = 0,
            normX = firstWord.normX + firstWord.normW * 0.5f,
            normY = firstWord.normY + firstWord.normH * 0.5f,
        )
        assertTrue(digitalHit is PdfWordLookupResult.DigitalHit)
        assertEquals("Eigenvalue", (digitalHit as PdfWordLookupResult.DigitalHit).event.word)
        assertFalse(ocrInvoked.get())

        // Page 1 has no digital text -> falls back to pluggable OCR engine
        val ocrResult = session.lookupWordAt(pageIndex = 1, normX = 0.5f, normY = 0.5f)
        assertTrue(ocrInvoked.get())
        assertTrue(ocrResult is PdfWordLookupResult.OcrHit)
        assertEquals("ScannedWord", (ocrResult as PdfWordLookupResult.OcrHit).event.word)

        session.close()
        assertTrue(fakeRenderer.closed.get())
    }
}
