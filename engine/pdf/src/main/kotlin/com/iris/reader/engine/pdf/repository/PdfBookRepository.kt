package com.iris.reader.engine.pdf.repository

import android.content.Context
import android.net.Uri
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.EffectivePdfReaderSettings
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.PdfOddEvenCropProfile
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.engine.pdf.crop.PdfMarginCropper
import com.iris.reader.engine.pdf.model.PdfViewportRect
import com.iris.reader.engine.pdf.ocr.OcrCropWindow
import com.iris.reader.engine.pdf.ocr.OcrCropWindowPlanner
import com.iris.reader.engine.pdf.ocr.PdfRegionalOcrEngine
import com.iris.reader.engine.pdf.parser.PdfDocumentMetadata
import com.iris.reader.engine.pdf.parser.PdfMetadataInspector
import com.iris.reader.engine.pdf.parser.PdfOpenResult
import com.iris.reader.engine.pdf.progress.PdfProgressTracker
import com.iris.reader.engine.pdf.render.AndroidPdfPageRenderer
import com.iris.reader.engine.pdf.render.PdfPageRenderer
import com.iris.reader.engine.pdf.security.PdfPasswordVault
import com.iris.reader.engine.pdf.text.PdfPageTextLayerProvider
import com.iris.reader.engine.pdf.text.PdfWordBox
import com.iris.reader.engine.pdf.text.PdfWordHitTester
import com.tom_roush.pdfbox.pdmodel.PDDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

sealed interface PdfWordLookupResult {
    data class DigitalHit(val event: WordTapEvent) : PdfWordLookupResult
    data class OcrHit(val event: WordTapEvent, val cropWindow: OcrCropWindow) : PdfWordLookupResult
    data class NeedsOcrFallback(val cropWindow: OcrCropWindow) : PdfWordLookupResult
    data object NoHit : PdfWordLookupResult
}

sealed interface PdfSessionOpenResult {
    data class Opened(val session: OpenedPdfSession) : PdfSessionOpenResult
    data object PasswordRequired : PdfSessionOpenResult
    data object InvalidPassword : PdfSessionOpenResult
    data class Corrupted(val reason: String) : PdfSessionOpenResult
}

interface PdfSourceOpener {
    suspend fun resolveLocalFile(book: Book): File
}

@Singleton
class AndroidPdfSourceOpener @Inject constructor(
    @ApplicationContext private val context: Context,
) : PdfSourceOpener {

    private val pdfCacheDir: File by lazy {
        File(context.cacheDir, "pdf_files").apply { mkdirs() }
    }
    private val cacheLock = Any()

    override suspend fun resolveLocalFile(book: Book): File = withContext(Dispatchers.IO) {
        PdfMetadataInspector.ensureInitialized(context)

        book.localCopyPath?.let { path ->
            val f = File(path)
            if (f.isFile && f.canRead()) return@withContext f
        }

        val uri = Uri.parse(book.sourceUri)
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.isFile && f.canRead()) return@withContext f
            }
        }

        val safeFp = book.fileFingerprint
            .replace(SAFE_NAME_REGEX, "_")
            .trim('_')
            .ifEmpty { "pdf" }
            .take(64)
        val target = File(pdfCacheDir, "$safeFp.pdf")

        synchronized(cacheLock) {
            if (target.isFile && target.length() > 0L) {
                target.setLastModified(System.currentTimeMillis())
                return@withContext target
            }
        }

        pdfCacheDir.mkdirs()
        val tmp = File(pdfCacheDir, "${target.name}.${System.nanoTime()}.tmp")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开 PDF 文件流: ${book.sourceUri}")

        val bytesCopied = try {
            input.use { src ->
                FileOutputStream(tmp).use { dst ->
                    val copied = src.copyTo(dst, bufferSize = 32 * 1024)
                    dst.flush()
                    copied
                }
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }

        if (bytesCopied <= 0L) {
            tmp.delete()
            throw IOException("PDF 文件内容为空: ${book.title}")
        }

        synchronized(cacheLock) {
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.setLastModified(System.currentTimeMillis())
            evictCacheLocked()
            target
        }
    }

    private fun evictCacheLocked() {
        val files = pdfCacheDir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }
            ?.sortedBy { it.lastModified() }
            ?.toMutableList()
            ?: return
        var total = files.sumOf { it.length() }
        var idx = 0
        while (idx < files.size && (files.size - idx > MAX_CACHED_PDFS || total > MAX_CACHE_BYTES)) {
            val victim = files[idx++]
            val size = victim.length()
            if (victim.delete()) total -= size
        }
    }

    private companion object {
        const val MAX_CACHED_PDFS = 8
        const val MAX_CACHE_BYTES = 512L * 1024L * 1024L
        val SAFE_NAME_REGEX = Regex("[^A-Za-z0-9_-]")
    }
}

interface PdfRendererFactory {
    fun create(file: File, bookFingerprint: String, isEncrypted: Boolean): PdfPageRenderer?
}

@Singleton
class AndroidPdfRendererFactory @Inject constructor() : PdfRendererFactory {
    override fun create(file: File, bookFingerprint: String, isEncrypted: Boolean): PdfPageRenderer? {
        // Android's PdfRenderer cannot open password-protected PDFs directly; return null gracefully
        // so encrypted metadata/text sessions never crash.
        if (isEncrypted) return null
        return runCatching { AndroidPdfPageRenderer(file, bookFingerprint) }.getOrNull()
    }
}

class OpenedPdfSession internal constructor(
    val book: Book,
    val resolvedFile: File,
    val metadata: PdfDocumentMetadata,
    val effectiveSettings: EffectivePdfReaderSettings,
    private val pdDocument: PDDocument,
    val pageRenderer: PdfPageRenderer?,
    private val textLayerProvider: PdfPageTextLayerProvider,
    private val ocrEngine: PdfRegionalOcrEngine,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : Closeable {

    private val closed = AtomicBoolean(false)
    private val documentMutex = Mutex()
    private val wordCacheLock = Any()
    private val wordCache = LinkedHashMap<Int, List<PdfWordBox>>(MAX_CACHED_WORD_PAGES, 0.75f, true)

    @Volatile
    private var cachedAutoCropProfile: PdfOddEvenCropProfile? = null

    suspend fun computeAutoOddEvenCropProfile(): PdfOddEvenCropProfile = withContext(ioDispatcher) {
        effectiveSettings.customOddEvenCrop?.let { return@withContext it }
        cachedAutoCropProfile?.let { return@withContext it }

        val renderer = pageRenderer ?: return@withContext PdfOddEvenCropProfile()
        if (closed.get() || metadata.pageCount <= 0) return@withContext PdfOddEvenCropProfile()

        val oddSamples = mutableListOf<com.iris.reader.core.model.PdfCropMargins>()
        val evenSamples = mutableListOf<com.iris.reader.core.model.PdfCropMargins>()

        val oddIndices = (0 until metadata.pageCount).filter { it % 2 == 0 }.take(MAX_SAMPLES_PER_PARITY)
        val evenIndices = (0 until metadata.pageCount).filter { it % 2 == 1 }.take(MAX_SAMPLES_PER_PARITY)

        for (idx in oddIndices) {
            renderer.renderThumbnailGrayscale(idx)?.let { frame ->
                oddSamples.add(PdfMarginCropper.detectPageMargins(frame))
            }
        }
        for (idx in evenIndices) {
            renderer.renderThumbnailGrayscale(idx)?.let { frame ->
                evenSamples.add(PdfMarginCropper.detectPageMargins(frame))
            }
        }

        val aggregated = PdfMarginCropper.aggregateOddEvenProfile(oddSamples, evenSamples)
        cachedAutoCropProfile = aggregated
        aggregated
    }

    suspend fun getPageWords(pageIndex: Int): List<PdfWordBox> = withContext(ioDispatcher) {
        if (closed.get() || pageIndex !in 0 until metadata.pageCount) return@withContext emptyList()
        synchronized(wordCacheLock) {
            wordCache[pageIndex]?.let { return@withContext it }
        }

        val extracted = documentMutex.withLock {
            if (closed.get()) return@withLock emptyList()
            runCatching { textLayerProvider.extractWords(pdDocument, pageIndex) }
                .getOrDefault(emptyList())
        }

        synchronized(wordCacheLock) {
            wordCache[pageIndex] = extracted
            while (wordCache.size > MAX_CACHED_WORD_PAGES) {
                val oldestKey = wordCache.entries.firstOrNull()?.key ?: break
                wordCache.remove(oldestKey)
            }
        }
        extracted
    }

    suspend fun lookupWordAt(
        pageIndex: Int,
        normX: Float,
        normY: Float,
        screenX: Float = 0f,
        screenY: Float = 0f,
    ): PdfWordLookupResult = withContext(ioDispatcher) {
        if (closed.get() || pageIndex !in 0 until metadata.pageCount) {
            return@withContext PdfWordLookupResult.NoHit
        }

        val words = getPageWords(pageIndex)
        if (words.isNotEmpty()) {
            val hit = PdfWordHitTester.hitTest(
                bookId = book.id,
                pageIndex = pageIndex,
                words = words,
                normX = normX,
                normY = normY,
                screenX = screenX,
                screenY = screenY,
            )
            return@withContext if (hit != null) {
                PdfWordLookupResult.DigitalHit(hit)
            } else {
                PdfWordLookupResult.NoHit
            }
        }

        // Scanned / image-only page fallback: plan regional crop window and consult pluggable OCR engine.
        val cropWindow = OcrCropWindowPlanner.planWindow(normX, normY)
        val ocrHit = ocrEngine.recognizeWord(
            pageIndex = pageIndex,
            cropWindow = cropWindow,
            renderCropBitmap = { window ->
                val renderer = pageRenderer ?: return@recognizeWord null
                renderer.renderRegionBitmap(
                    pageIndex = pageIndex,
                    targetWidthPx = OCR_CROP_TARGET_WIDTH_PX,
                    targetHeightPx = OCR_CROP_TARGET_HEIGHT_PX,
                    region = PdfViewportRect(window.left, window.top, window.right, window.bottom),
                    cacheResult = false,
                )
            },
        )
        if (ocrHit != null) {
            val locator = OcrCropWindowPlanner.mapLocalBoxToPageLocator(
                pageIndex = pageIndex,
                window = cropWindow,
                localNormX = ocrHit.localNormX,
                localNormY = ocrHit.localNormY,
                localNormW = ocrHit.localNormW,
                localNormH = ocrHit.localNormH,
                quoteSnippet = ocrHit.sentenceContext,
            )
            PdfWordLookupResult.OcrHit(
                event = WordTapEvent(
                    bookId = book.id,
                    word = ocrHit.word,
                    sentenceContext = ocrHit.sentenceContext,
                    locator = locator,
                    screenX = screenX,
                    screenY = screenY,
                ),
                cropWindow = cropWindow,
            )
        } else {
            PdfWordLookupResult.NeedsOcrFallback(cropWindow)
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        synchronized(wordCacheLock) {
            wordCache.clear()
        }
        runCatching { pageRenderer?.close() }
        runCatching { pdDocument.close() }
    }

    private companion object {
        const val MAX_CACHED_WORD_PAGES = 6
        const val MAX_SAMPLES_PER_PARITY = 3
        const val OCR_CROP_TARGET_WIDTH_PX = 720
        const val OCR_CROP_TARGET_HEIGHT_PX = 240
    }
}

@Singleton
class PdfBookRepository @Inject constructor(
    private val sourceOpener: PdfSourceOpener,
    private val rendererFactory: PdfRendererFactory,
    private val passwordVault: PdfPasswordVault,
    private val textLayerProvider: PdfPageTextLayerProvider,
    private val ocrEngine: PdfRegionalOcrEngine,
    private val overrideStore: BookReaderOverrideStore,
    private val preferencesRepository: UserPreferencesRepository,
    val progressTracker: PdfProgressTracker,
) {
    suspend fun openBook(
        book: Book,
        explicitPassword: String? = null,
        rememberPassword: Boolean = true,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): PdfSessionOpenResult = withContext(ioDispatcher) {
        val file = runCatching { sourceOpener.resolveLocalFile(book) }.getOrElse { err ->
            return@withContext PdfSessionOpenResult.Corrupted(err.message ?: "无法读取 PDF 文件")
        }

        val savedPassword = if (explicitPassword.isNullOrEmpty()) {
            passwordVault.getSavedPassword(book.fileFingerprint)
        } else {
            null
        }
        val candidatePassword = explicitPassword ?: savedPassword

        when (val inspected = PdfMetadataInspector.inspect(file, candidatePassword)) {
            PdfOpenResult.PasswordRequired -> PdfSessionOpenResult.PasswordRequired
            PdfOpenResult.InvalidPassword -> {
                if (explicitPassword == null && !savedPassword.isNullOrEmpty()) {
                    // Saved password is stale; clear it and ask the user for a new password.
                    passwordVault.clearPassword(book.fileFingerprint)
                    PdfSessionOpenResult.PasswordRequired
                } else {
                    PdfSessionOpenResult.InvalidPassword
                }
            }
            is PdfOpenResult.Corrupted -> PdfSessionOpenResult.Corrupted(inspected.reason)
            is PdfOpenResult.Opened -> {
                if (!explicitPassword.isNullOrEmpty() && rememberPassword) {
                    passwordVault.savePassword(book.fileFingerprint, explicitPassword)
                }

                val pdDocument = runCatching {
                    if (candidatePassword.isNullOrEmpty()) {
                        PDDocument.load(file)
                    } else {
                        PDDocument.load(file, candidatePassword)
                    }
                }.getOrElse { err ->
                    return@withContext PdfSessionOpenResult.Corrupted(err.message ?: "无法加载 PDF 文档")
                }

                val globalPrefs = preferencesRepository.preferences.first()
                val effective = overrideStore.resolveEffectivePdfSettings(book.id, globalPrefs)
                val renderer = rendererFactory.create(
                    file = file,
                    bookFingerprint = book.fileFingerprint,
                    isEncrypted = inspected.metadata.isEncrypted,
                )

                PdfSessionOpenResult.Opened(
                    OpenedPdfSession(
                        book = book,
                        resolvedFile = file,
                        metadata = inspected.metadata,
                        effectiveSettings = effective,
                        pdDocument = pdDocument,
                        pageRenderer = renderer,
                        textLayerProvider = textLayerProvider,
                        ocrEngine = ocrEngine,
                        ioDispatcher = ioDispatcher,
                    ),
                )
            }
        }
    }

    suspend fun clearSavedPassword(fileFingerprint: String) {
        passwordVault.clearPassword(fileFingerprint)
    }
}
