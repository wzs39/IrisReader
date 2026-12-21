package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.crop.PdfCropConfig
import com.iris.reader.engine.pdf.crop.PdfGrayscaleFrame
import com.iris.reader.engine.pdf.crop.PdfMarginCropper
import com.iris.reader.engine.pdf.model.PdfCropMargins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfMarginCropperTest {

    private fun buildPageFrame(
        width: Int,
        height: Int,
        leftMargin: Int,
        topMargin: Int,
        rightMargin: Int,
        bottomMargin: Int,
    ): PdfGrayscaleFrame {
        val pixels = IntArray(width * height) { 255 }
        for (y in topMargin until (height - bottomMargin)) {
            for (x in leftMargin until (width - rightMargin)) {
                pixels[y * width + x] = 30
            }
        }
        return PdfGrayscaleFrame(width, height, pixels)
    }

    @Test
    fun detectsWhiteMarginsAndPreservesFourPercentSafetyMargin() {
        val frame = buildPageFrame(
            width = 100,
            height = 100,
            leftMargin = 16,
            topMargin = 14,
            rightMargin = 16,
            bottomMargin = 14,
        )
        val margins = PdfMarginCropper.detectPageMargins(frame, PdfCropConfig(safetyMarginRatio = 0.04f))
        assertFalse(margins.isFull)
        // Raw bounds [0.16..0.84, 0.14..0.86] padded outward by 0.04 -> [0.12..0.88, 0.10..0.90]
        assertEquals(0.12f, margins.left, 0.01f)
        assertEquals(0.10f, margins.top, 0.01f)
        assertEquals(0.88f, margins.right, 0.01f)
        assertEquals(0.90f, margins.bottom, 0.01f)
    }

    @Test
    fun fusesBlankAndSparseTitlePagesBackToFull() {
        val blank = PdfGrayscaleFrame(100, 100, IntArray(100 * 100) { 255 })
        assertEquals(PdfCropMargins.FULL, PdfMarginCropper.detectPageMargins(blank))

        // Tiny title text occupying < 40% of width/height
        val sparse = buildPageFrame(
            width = 100,
            height = 100,
            leftMargin = 38,
            topMargin = 40,
            rightMargin = 38,
            bottomMargin = 40,
        )
        assertEquals(PdfCropMargins.FULL, PdfMarginCropper.detectPageMargins(sparse))
    }

    @Test
    fun aggregatesAsymmetricOddAndEvenBindingMarginsIndependently() {
        // Odd pages shifted right (wider left binding gutter)
        val odd1 = PdfCropMargins(left = 0.18f, top = 0.08f, right = 0.94f, bottom = 0.92f)
        val odd2 = PdfCropMargins(left = 0.16f, top = 0.10f, right = 0.92f, bottom = 0.90f)
        // Even pages shifted left (wider right binding gutter)
        val even1 = PdfCropMargins(left = 0.06f, top = 0.09f, right = 0.82f, bottom = 0.91f)
        val even2 = PdfCropMargins(left = 0.08f, top = 0.07f, right = 0.84f, bottom = 0.93f)

        val profile = PdfMarginCropper.aggregateOddEvenProfile(
            oddSamples = listOf(odd1, PdfCropMargins.FULL, odd2),
            evenSamples = listOf(even1, even2),
        )

        // Conservative bounding union preserves all content across sampled pages
        assertEquals(PdfCropMargins(0.16f, 0.08f, 0.94f, 0.92f), profile.oddMargins)
        assertEquals(PdfCropMargins(0.06f, 0.07f, 0.84f, 0.93f), profile.evenMargins)

        // 0-based page 0 (1st/odd) vs page 1 (2nd/even)
        assertEquals(profile.oddMargins, profile.marginsForPage(0))
        assertEquals(profile.evenMargins, profile.marginsForPage(1))
        assertTrue(profile.oddMargins.left > profile.evenMargins.left)
        assertTrue(profile.oddMargins.right > profile.evenMargins.right)
    }
}
