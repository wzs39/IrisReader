package com.iris.reader.engine.comic.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.RegionalOcrService
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.engine.comic.source.ComicPageDimensions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import javax.inject.Inject
import javax.inject.Singleton

interface ComicPageOcrRecognizer {
    suspend fun recognizeAtPin(
        bookId: String,
        pageIndex: Int,
        cachedFile: File,
        dimensions: ComicPageDimensions,
        pinX: Float,
        pinY: Float,
    ): WordTapEvent?
}

object NoOpComicPageOcrRecognizer : ComicPageOcrRecognizer {
    override suspend fun recognizeAtPin(
        bookId: String,
        pageIndex: Int,
        cachedFile: File,
        dimensions: ComicPageDimensions,
        pinX: Float,
        pinY: Float,
    ): WordTapEvent? = null
}

@Singleton
class AndroidComicPageOcrRecognizer @Inject constructor(
    private val regionalOcrService: RegionalOcrService,
    private val preferencesRepository: UserPreferencesRepository,
) : ComicPageOcrRecognizer {

    override suspend fun recognizeAtPin(
        bookId: String,
        pageIndex: Int,
        cachedFile: File,
        dimensions: ComicPageDimensions,
        pinX: Float,
        pinY: Float,
    ): WordTapEvent? {
        if (!cachedFile.isFile) return null
        val window = ComicOcrWindowPlanner.planWindow(pinX, pinY)

        val jpegBytes = withContext(Dispatchers.IO) {
            decodeRegionToJpeg(cachedFile, window)
        } ?: return null

        val script = preferencesRepository.preferences.first().ocrScript
        val elements = runCatching {
            regionalOcrService.recognize(imageBytes = jpegBytes, script = script)
        }.getOrDefault(emptyList())

        val picked = ComicOcrWindowPlanner.pickClosestRecognizedText(
            elements = elements,
            localTapX = window.localTapX,
            localTapY = window.localTapY,
        ) ?: return null

        return WordTapEvent(
            bookId = bookId,
            word = picked.first,
            sentenceContext = picked.second,
            locator = ComicLocator(
                pageIndex = pageIndex,
                pinX = pinX.coerceIn(0f, 1f),
                pinY = pinY.coerceIn(0f, 1f),
            ),
        )
    }

    private fun decodeRegionToJpeg(file: File, window: ComicOcrWindow): ByteArray? {
        var decoder: BitmapRegionDecoder? = null
        var regionBitmap: Bitmap? = null
        return try {
            decoder = FileInputStream(file).use { stream ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(stream)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(stream, false)
                }
            } ?: return null

            val rectPx = ComicOcrWindowPlanner.toPixelRect(
                window = window,
                imageWidth = decoder.width,
                imageHeight = decoder.height,
            )
            val maxEdge = maxOf(rectPx.width, rectPx.height)
            var sampleSize = 1
            while (maxEdge / sampleSize > MAX_OCR_EDGE_PX) {
                sampleSize *= 2
            }

            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            regionBitmap = decoder.decodeRegion(
                Rect(rectPx.left, rectPx.top, rectPx.right, rectPx.bottom),
                options,
            ) ?: return null

            ByteArrayOutputStream(32 * 1024).use { out ->
                if (!regionBitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) return null
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            regionBitmap?.let { if (!it.isRecycled) it.recycle() }
            runCatching { decoder?.recycle() }
        }
    }

    private companion object {
        const val MAX_OCR_EDGE_PX = 768
        const val JPEG_QUALITY = 88
    }
}
