package com.iris.reader.engine.pdf.ocr

import android.graphics.Bitmap
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.RegionalOcrService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DelegatingPdfRegionalOcrEngine @Inject constructor(
    private val regionalOcrService: RegionalOcrService,
    private val preferencesRepository: UserPreferencesRepository,
) : PdfRegionalOcrEngine {

    override suspend fun recognizeWord(
        pageIndex: Int,
        cropWindow: OcrCropWindow,
        renderCropBitmap: suspend (OcrCropWindow) -> Bitmap?,
    ): OcrWordHit? {
        val sourceBitmap = renderCropBitmap(cropWindow) ?: return null
        val bytes = withContext(Dispatchers.Default) {
            compressAndRecycle(sourceBitmap)
        } ?: return null

        val script = preferencesRepository.preferences.first().ocrScript
        val elements = runCatching {
            regionalOcrService.recognize(imageBytes = bytes, script = script)
        }.getOrDefault(emptyList())

        return OcrElementMatcher.matchElement(
            elements = elements,
            localTapX = cropWindow.localTapX,
            localTapY = cropWindow.localTapY,
        )
    }

    private fun compressAndRecycle(bitmap: Bitmap): ByteArray? {
        var scaledBitmap: Bitmap? = null
        return try {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
            val maxEdge = maxOf(bitmap.width, bitmap.height)
            val working = if (maxEdge > MAX_OCR_EDGE_PX) {
                val scale = MAX_OCR_EDGE_PX.toFloat() / maxEdge.toFloat()
                val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
                val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, targetW, targetH, true).also { scaledBitmap = it }
            } else {
                bitmap
            }
            ByteArrayOutputStream(32 * 1024).use { out ->
                if (!working.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) return null
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            scaledBitmap?.let { if (it !== bitmap && !it.isRecycled) it.recycle() }
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private companion object {
        const val MAX_OCR_EDGE_PX = 768
        const val JPEG_QUALITY = 88
    }
}
