package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.filter.PdfColorFilterSpec
import com.iris.reader.engine.pdf.model.PdfColorFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfColorFilterSpecTest {

    @Test
    fun originalMatrixIsIdentity() {
        val matrix = PdfColorFilterSpec.matrixFor(PdfColorFilterMode.ORIGINAL)
        assertEquals(Triple(255, 128, 32), PdfColorFilterSpec.applyMatrixToRgb(matrix, 255, 128, 32))
        assertEquals(Triple(0, 0, 0), PdfColorFilterSpec.applyMatrixToRgb(matrix, 0, 0, 0))
    }

    @Test
    fun nightSoftInvertMapsWhiteToDarkGrayAndBlackToSoftLightGray() {
        val matrix = PdfColorFilterSpec.matrixFor(PdfColorFilterMode.NIGHT_SOFT_INVERT)
        val (wr, wg, wb) = PdfColorFilterSpec.applyMatrixToRgb(matrix, 255, 255, 255)
        // Soft ink-night range: ~ #1A (26) .. #20 (32)
        assertTrue("Expected white R in 26..32, got $wr", wr in 26..32)
        assertEquals(wr, wg)
        assertEquals(wg, wb)

        val (br, bg, bb) = PdfColorFilterSpec.applyMatrixToRgb(matrix, 0, 0, 0)
        // Soft readable gray range: ~ #B5 (181) .. #C8 (200)
        assertTrue("Expected black R in 181..200, got $br", br in 181..200)
        assertEquals(br, bg)
        assertEquals(bg, bb)
    }

    @Test
    fun parchmentWarmAttenuatesBlueChannelRelativeToRedAndGreen() {
        val matrix = PdfColorFilterSpec.matrixFor(PdfColorFilterMode.PARCHMENT_WARM)
        val (r, g, b) = PdfColorFilterSpec.applyMatrixToRgb(matrix, 255, 255, 255)
        assertTrue("Expected B < G < R for warm parchment, got ($r, $g, $b)", b < g && g < r)
    }

    @Test
    fun highContrastEinkProducesGrayscaleWithIncreasedContrast() {
        val matrix = PdfColorFilterSpec.matrixFor(PdfColorFilterMode.HIGH_CONTRAST_EINK)
        val (dr, dg, db) = PdfColorFilterSpec.applyMatrixToRgb(matrix, 80, 90, 70)
        assertEquals(dr, dg)
        assertEquals(dg, db)
        assertTrue("Expected faint dark text to get darker, got $dr", dr < 80)

        val (lr, lg, lb) = PdfColorFilterSpec.applyMatrixToRgb(matrix, 210, 210, 210)
        assertEquals(lr, lg)
        assertEquals(lg, lb)
        assertTrue("Expected off-white scan paper to brighten, got $lr", lr > 210)
    }
}
