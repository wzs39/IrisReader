package com.iris.reader.engine.pdf.ocr

import android.graphics.Bitmap
import com.iris.reader.core.model.PdfLocator
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class OcrCropWindow(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val tapNormX: Float = (left + right) * 0.5f,
    val tapNormY: Float = (top + bottom) * 0.5f,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val localTapX: Float
        get() = if (width > 0f) ((tapNormX - left) / width).coerceIn(0f, 1f) else 0.5f
    val localTapY: Float
        get() = if (height > 0f) ((tapNormY - top) / height).coerceIn(0f, 1f) else 0.5f
}

data class OcrWordHit(
    val word: String,
    val sentenceContext: String,
    val localNormX: Float,
    val localNormY: Float,
    val localNormW: Float,
    val localNormH: Float,
)

/**
 * Pluggable regional OCR engine for scanned PDF pages without embedded text layers.
 * M4 will replace [UnavailablePdfRegionalOcrEngine] with an ML Kit implementation.
 */
interface PdfRegionalOcrEngine {
    suspend fun recognizeWord(
        pageIndex: Int,
        cropWindow: OcrCropWindow,
        renderCropBitmap: suspend (OcrCropWindow) -> Bitmap?,
    ): OcrWordHit?
}

@Singleton
class UnavailablePdfRegionalOcrEngine @Inject constructor() : PdfRegionalOcrEngine {
    override suspend fun recognizeWord(
        pageIndex: Int,
        cropWindow: OcrCropWindow,
        renderCropBitmap: suspend (OcrCropWindow) -> Bitmap?,
    ): OcrWordHit? = null
}

/**
 * Computes clamped local crop windows around a tap point on scanned PDF pages and maps
 * OCR-returned local bounding boxes back into full-page normalized coordinates [0..1].
 */
object OcrCropWindowPlanner {
    const val DEFAULT_WINDOW_WIDTH: Float = 0.36f
    const val DEFAULT_WINDOW_HEIGHT: Float = 0.12f

    fun planWindow(
        tapNormX: Float,
        tapNormY: Float,
        windowWidth: Float = DEFAULT_WINDOW_WIDTH,
        windowHeight: Float = DEFAULT_WINDOW_HEIGHT,
    ): OcrCropWindow {
        val safeW = windowWidth.coerceIn(0.05f, 1f)
        val safeH = windowHeight.coerceIn(0.04f, 1f)
        val cx = if (tapNormX.isFinite()) tapNormX.coerceIn(0f, 1f) else 0.5f
        val cy = if (tapNormY.isFinite()) tapNormY.coerceIn(0f, 1f) else 0.5f

        val left = (cx - safeW * 0.5f).coerceIn(0f, 1f - safeW)
        val top = (cy - safeH * 0.5f).coerceIn(0f, 1f - safeH)
        return OcrCropWindow(
            left = left,
            top = top,
            right = (left + safeW).coerceAtMost(1f),
            bottom = (top + safeH).coerceAtMost(1f),
            tapNormX = cx,
            tapNormY = cy,
        )
    }

    fun mapLocalBoxToPageLocator(
        pageIndex: Int,
        window: OcrCropWindow,
        localNormX: Float,
        localNormY: Float,
        localNormW: Float,
        localNormH: Float,
        quoteSnippet: String = "",
    ): PdfLocator {
        val lx = localNormX.coerceIn(0f, 1f)
        val ly = localNormY.coerceIn(0f, 1f)
        val lw = localNormW.coerceIn(0f, 1f - lx)
        val lh = localNormH.coerceIn(0f, 1f - ly)

        val pageX = (window.left + lx * window.width).coerceIn(0f, 1f)
        val pageY = (window.top + ly * window.height).coerceIn(0f, 1f)
        val pageW = (lw * window.width).coerceIn(0f, 1f - pageX)
        val pageH = (lh * window.height).coerceIn(0f, 1f - pageY)

        return PdfLocator(
            pageIndex = pageIndex.coerceAtLeast(0),
            normX = pageX,
            normY = pageY,
            normW = pageW,
            normH = pageH,
            quoteSnippet = quoteSnippet,
        )
    }
}
