package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.crop.ComicBorderCropper
import com.iris.reader.engine.comic.crop.CropConfig
import com.iris.reader.engine.comic.crop.GrayscaleSample
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicBorderCropperTest {

    private fun buildFramedSample(
        width: Int,
        height: Int,
        borderLum: Int,
        contentLum: Int,
        marginX: Int,
        marginY: Int,
    ): GrayscaleSample {
        val pixels = IntArray(width * height) { borderLum }
        for (y in marginY until height - marginY) {
            for (x in marginX until width - marginX) {
                pixels[y * width + x] = contentLum
            }
        }
        return GrayscaleSample(width, height, pixels)
    }

    @Test
    fun cropsWhiteBorderWithSafetyPadding() {
        val sample = buildFramedSample(
            width = 100,
            height = 100,
            borderLum = 252,
            contentLum = 60,
            marginX = 15,
            marginY = 12,
        )
        val rect = ComicBorderCropper.detectCropRect(sample, CropConfig(safetyPaddingRatio = 0.02f))
        assertFalse(rect.isFull)
        assertEquals(0.13f, rect.left, 0.015f)
        assertEquals(0.10f, rect.top, 0.015f)
        assertEquals(0.87f, rect.right, 0.015f)
        assertEquals(0.90f, rect.bottom, 0.015f)
    }

    @Test
    fun cropsBlackBorderWithSafetyPadding() {
        val sample = buildFramedSample(
            width = 100,
            height = 100,
            borderLum = 4,
            contentLum = 200,
            marginX = 18,
            marginY = 14,
        )
        val rect = ComicBorderCropper.detectCropRect(sample, CropConfig(safetyPaddingRatio = 0.02f))
        assertFalse(rect.isFull)
        assertEquals(0.16f, rect.left, 0.015f)
        assertEquals(0.12f, rect.top, 0.015f)
        assertEquals(0.84f, rect.right, 0.015f)
        assertEquals(0.88f, rect.bottom, 0.015f)
    }

    @Test
    fun fusesBackToFullOnSolidBlackOrWhitePages() {
        val allBlack = GrayscaleSample(64, 64, IntArray(64 * 64) { 0 })
        val allWhite = GrayscaleSample(64, 64, IntArray(64 * 64) { 255 })
        assertEquals(NormalizedCropRect.FULL, ComicBorderCropper.detectCropRect(allBlack))
        assertEquals(NormalizedCropRect.FULL, ComicBorderCropper.detectCropRect(allWhite))
    }

    @Test
    fun fusesBackToFullWhenRemainingContentIsTooSmall() {
        val tinyCenter = buildFramedSample(
            width = 100,
            height = 100,
            borderLum = 255,
            contentLum = 20,
            marginX = 35,
            marginY = 35,
        )
        assertEquals(NormalizedCropRect.FULL, ComicBorderCropper.detectCropRect(tinyCenter))
    }

    @Test
    fun toleratesSingleSpeckOfScannerNoiseInBorder() {
        val sample = buildFramedSample(
            width = 100,
            height = 100,
            borderLum = 250,
            contentLum = 50,
            marginX = 15,
            marginY = 15,
        )
        // Single dark speck inside top border should be tolerated.
        sample.luminance[3 * 100 + 40] = 10
        val rect = ComicBorderCropper.detectCropRect(sample, CropConfig(safetyPaddingRatio = 0.015f))
        assertTrue(rect.top > 0.12f)
    }
}
