package com.iris.reader.engine.pdf.crop

import android.graphics.Bitmap
import android.graphics.Color
import com.iris.reader.engine.pdf.model.PdfCropMargins
import com.iris.reader.engine.pdf.model.PdfOddEvenCropProfile
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PdfGrayscaleFrame(
    val width: Int,
    val height: Int,
    val luminance: IntArray,
) {
    init {
        require(width > 0 && height > 0) { "Frame dimensions must be positive" }
        require(luminance.size == width * height) {
            "Expected ${width * height} luminance pixels, got ${luminance.size}"
        }
    }

    fun pixelAt(x: Int, y: Int): Int = luminance[y * width + x]
}

data class PdfCropConfig(
    val whiteThreshold: Int = 240,
    val maxNoiseRatioPerLine: Float = 0.015f,
    val safetyMarginRatio: Float = 0.04f,
    val minRemainingSpanRatio: Float = 0.40f,
    val maxSampleDimension: Int = 256,
)

/**
 * Low-resolution textbook white-margin detector with generous safety margins (default 4%),
 * blank/title-page circuit breaker (< 40% remaining -> FULL), and odd/even binding aggregation.
 */
object PdfMarginCropper {

    fun detectPageMargins(
        frame: PdfGrayscaleFrame,
        config: PdfCropConfig = PdfCropConfig(),
    ): PdfCropMargins {
        val w = frame.width
        val h = frame.height
        val maxRowNoise = (w * config.maxNoiseRatioPerLine).toInt()
        val maxColNoise = (h * config.maxNoiseRatioPerLine).toInt()

        var top = 0
        while (top < h && countRowInk(frame, top, config.whiteThreshold) <= maxRowNoise) {
            top++
        }
        if (top >= h) return PdfCropMargins.FULL

        var bottom = h - 1
        while (bottom > top && countRowInk(frame, bottom, config.whiteThreshold) <= maxRowNoise) {
            bottom--
        }

        var left = 0
        while (left < w && countColInk(frame, left, top, bottom, config.whiteThreshold) <= maxColNoise) {
            left++
        }
        if (left >= w) return PdfCropMargins.FULL

        var right = w - 1
        while (right > left && countColInk(frame, right, top, bottom, config.whiteThreshold) <= maxColNoise) {
            right--
        }

        if (left >= right || top >= bottom) return PdfCropMargins.FULL

        val rawLeft = left.toFloat() / w.toFloat()
        val rawTop = top.toFloat() / h.toFloat()
        val rawRight = (right + 1).toFloat() / w.toFloat()
        val rawBottom = (bottom + 1).toFloat() / h.toFloat()

        // Circuit breaker checks raw detected content span first so sparse title pages aren't over-zoomed.
        val pad = config.safetyMarginRatio.coerceAtLeast(0f)
        val paddedLeft = (rawLeft - pad).coerceIn(0f, 1f)
        val paddedTop = (rawTop - pad).coerceIn(0f, 1f)
        val paddedRight = (rawRight + pad).coerceIn(0f, 1f)
        val paddedBottom = (rawBottom + pad).coerceIn(0f, 1f)

        val remainingW = paddedRight - paddedLeft
        val remainingH = paddedBottom - paddedTop
        if (remainingW < config.minRemainingSpanRatio || remainingH < config.minRemainingSpanRatio) {
            return PdfCropMargins.FULL
        }

        return PdfCropMargins(
            left = paddedLeft,
            top = paddedTop,
            right = paddedRight,
            bottom = paddedBottom,
        )
    }

    fun detectFromBitmap(
        bitmap: Bitmap,
        config: PdfCropConfig = PdfCropConfig(),
    ): PdfCropMargins {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return PdfCropMargins.FULL
        }
        val maxEdge = max(bitmap.width, bitmap.height)
        val scale = if (maxEdge > config.maxSampleDimension) {
            config.maxSampleDimension.toFloat() / maxEdge.toFloat()
        } else {
            1f
        }
        val sampleW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val sampleH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)

        val scaled = if (sampleW != bitmap.width || sampleH != bitmap.height) {
            Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
        } else {
            bitmap
        }

        return try {
            val pixels = IntArray(sampleW * sampleH)
            scaled.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
            val luminance = IntArray(pixels.size) { i ->
                val c = pixels[i]
                (299 * Color.red(c) + 587 * Color.green(c) + 114 * Color.blue(c)) / 1000
            }
            detectPageMargins(PdfGrayscaleFrame(sampleW, sampleH, luminance), config)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    /**
     * Computes the conservative bounding union over valid non-full page samples so no page's
     * content, header, footer, or equation edge is clipped when stabilizing page framing.
     */
    fun aggregateMargins(samples: List<PdfCropMargins>): PdfCropMargins {
        val valid = samples.filter { !it.isFull && it.width > 0f && it.height > 0f }
        if (valid.isEmpty()) return PdfCropMargins.FULL

        var minLeft = 1f
        var minTop = 1f
        var maxRight = 0f
        var maxBottom = 0f
        for (sample in valid) {
            minLeft = min(minLeft, sample.left.coerceIn(0f, 1f))
            minTop = min(minTop, sample.top.coerceIn(0f, 1f))
            maxRight = max(maxRight, sample.right.coerceIn(0f, 1f))
            maxBottom = max(maxBottom, sample.bottom.coerceIn(0f, 1f))
        }
        return if (minLeft < maxRight && minTop < maxBottom) {
            PdfCropMargins(left = minLeft, top = minTop, right = maxRight, bottom = maxBottom)
        } else {
            PdfCropMargins.FULL
        }
    }

    fun aggregateOddEvenProfile(
        oddSamples: List<PdfCropMargins>,
        evenSamples: List<PdfCropMargins>,
    ): PdfOddEvenCropProfile = PdfOddEvenCropProfile(
        oddMargins = aggregateMargins(oddSamples),
        evenMargins = aggregateMargins(evenSamples),
    )

    private fun countRowInk(frame: PdfGrayscaleFrame, y: Int, whiteThreshold: Int): Int {
        var count = 0
        for (x in 0 until frame.width) {
            if (frame.pixelAt(x, y) < whiteThreshold) count++
        }
        return count
    }

    private fun countColInk(
        frame: PdfGrayscaleFrame,
        x: Int,
        top: Int,
        bottom: Int,
        whiteThreshold: Int,
    ): Int {
        var count = 0
        for (y in top..bottom) {
            if (frame.pixelAt(x, y) < whiteThreshold) count++
        }
        return count
    }
}
