package com.iris.reader.engine.comic.crop

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    val isFull: Boolean
        get() = left <= 0.0001f && top <= 0.0001f && right >= 0.9999f && bottom >= 0.9999f

    companion object {
        val FULL = NormalizedCropRect(left = 0f, top = 0f, right = 1f, bottom = 1f)
    }
}

class GrayscaleSample(
    val width: Int,
    val height: Int,
    val luminance: IntArray,
) {
    init {
        require(width > 0 && height > 0) { "Sample dimensions must be positive" }
        require(luminance.size == width * height) {
            "Expected ${width * height} luminance pixels, got ${luminance.size}"
        }
    }

    fun pixelAt(x: Int, y: Int): Int = luminance[y * width + x]
}

data class CropConfig(
    val whiteThreshold: Int = 240,
    val blackThreshold: Int = 20,
    val maxNoiseRatioPerLine: Float = 0.025f,
    val safetyPaddingRatio: Float = 0.018f,
    val minRemainingSpanRatio: Float = 0.45f,
    val maxSampleDimension: Int = 256,
)

/**
 * Fast low-resolution border detector for comic scans.
 * Always operate on a downsampled frame (<= 256px long edge) to stay within millisecond budgets
 * and avoid OOM on 4K pages.
 */
object ComicBorderCropper {

    private enum class BorderPolarity {
        WHITE,
        BLACK,
    }

    fun detectCropRect(
        sample: GrayscaleSample,
        config: CropConfig = CropConfig(),
    ): NormalizedCropRect {
        val polarity = detectBorderPolarity(sample, config) ?: return NormalizedCropRect.FULL
        val isBorder: (Int) -> Boolean = when (polarity) {
            BorderPolarity.WHITE -> { lum -> lum >= config.whiteThreshold }
            BorderPolarity.BLACK -> { lum -> lum <= config.blackThreshold }
        }

        val w = sample.width
        val h = sample.height
        val maxRowNoise = (w * config.maxNoiseRatioPerLine).toInt()
        val maxColNoise = (h * config.maxNoiseRatioPerLine).toInt()

        var top = 0
        while (top < h && countRowContent(sample, top, isBorder) <= maxRowNoise) {
            top++
        }
        if (top >= h) return NormalizedCropRect.FULL

        var bottom = h - 1
        while (bottom > top && countRowContent(sample, bottom, isBorder) <= maxRowNoise) {
            bottom--
        }

        var left = 0
        while (left < w && countColumnContent(sample, left, top, bottom, isBorder) <= maxColNoise) {
            left++
        }
        if (left >= w) return NormalizedCropRect.FULL

        var right = w - 1
        while (right > left && countColumnContent(sample, right, top, bottom, isBorder) <= maxColNoise) {
            right--
        }

        if (left >= right || top >= bottom) return NormalizedCropRect.FULL

        val rawLeft = left.toFloat() / w.toFloat()
        val rawTop = top.toFloat() / h.toFloat()
        val rawRight = (right + 1).toFloat() / w.toFloat()
        val rawBottom = (bottom + 1).toFloat() / h.toFloat()

        val pad = config.safetyPaddingRatio.coerceAtLeast(0f)
        val paddedLeft = (rawLeft - pad).coerceIn(0f, 1f)
        val paddedTop = (rawTop - pad).coerceIn(0f, 1f)
        val paddedRight = (rawRight + pad).coerceIn(0f, 1f)
        val paddedBottom = (rawBottom + pad).coerceIn(0f, 1f)

        val remainingWidth = paddedRight - paddedLeft
        val remainingHeight = paddedBottom - paddedTop
        if (remainingWidth < config.minRemainingSpanRatio ||
            remainingHeight < config.minRemainingSpanRatio
        ) {
            return NormalizedCropRect.FULL
        }

        return NormalizedCropRect(
            left = paddedLeft,
            top = paddedTop,
            right = paddedRight,
            bottom = paddedBottom,
        )
    }

    fun detectFromBitmap(
        bitmap: Bitmap,
        config: CropConfig = CropConfig(),
    ): NormalizedCropRect {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return NormalizedCropRect.FULL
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
            val luminance = IntArray(pixels.size) { idx ->
                val c = pixels[idx]
                (299 * Color.red(c) + 587 * Color.green(c) + 114 * Color.blue(c)) / 1000
            }
            detectCropRect(GrayscaleSample(sampleW, sampleH, luminance), config)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    private fun detectBorderPolarity(
        sample: GrayscaleSample,
        config: CropConfig,
    ): BorderPolarity? {
        var whiteCount = 0
        var blackCount = 0
        var total = 0

        val w = sample.width
        val h = sample.height
        for (x in 0 until w) {
            val topLum = sample.pixelAt(x, 0)
            val bottomLum = sample.pixelAt(x, h - 1)
            if (topLum >= config.whiteThreshold) whiteCount++ else if (topLum <= config.blackThreshold) blackCount++
            if (bottomLum >= config.whiteThreshold) whiteCount++ else if (bottomLum <= config.blackThreshold) blackCount++
            total += 2
        }
        for (y in 1 until h - 1) {
            val leftLum = sample.pixelAt(0, y)
            val rightLum = sample.pixelAt(w - 1, y)
            if (leftLum >= config.whiteThreshold) whiteCount++ else if (leftLum <= config.blackThreshold) blackCount++
            if (rightLum >= config.whiteThreshold) whiteCount++ else if (rightLum <= config.blackThreshold) blackCount++
            total += 2
        }
        if (total == 0) return null
        val threshold = total * 0.55f
        return when {
            whiteCount >= threshold && whiteCount >= blackCount -> BorderPolarity.WHITE
            blackCount >= threshold -> BorderPolarity.BLACK
            else -> null
        }
    }

    private fun countRowContent(
        sample: GrayscaleSample,
        y: Int,
        isBorder: (Int) -> Boolean,
    ): Int {
        var nonBorder = 0
        for (x in 0 until sample.width) {
            if (!isBorder(sample.pixelAt(x, y))) nonBorder++
        }
        return nonBorder
    }

    private fun countColumnContent(
        sample: GrayscaleSample,
        x: Int,
        top: Int,
        bottom: Int,
        isBorder: (Int) -> Boolean,
    ): Int {
        var nonBorder = 0
        for (y in top..bottom) {
            if (!isBorder(sample.pixelAt(x, y))) nonBorder++
        }
        return nonBorder
    }
}
