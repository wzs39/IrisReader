package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.ocr.OcrCropWindowPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrCropWindowPlannerTest {

    @Test
    fun clampsCropWindowWithinUnitBoundsAtCenterAndCorners() {
        val center = OcrCropWindowPlanner.planWindow(0.5f, 0.5f)
        assertEquals(0.32f, center.left, 0.001f)
        assertEquals(0.44f, center.top, 0.001f)
        assertEquals(0.36f, center.width, 0.001f)
        assertEquals(0.12f, center.height, 0.001f)

        val corners = listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)
        for ((x, y) in corners) {
            val win = OcrCropWindowPlanner.planWindow(x, y)
            assertTrue(win.left >= 0f && win.top >= 0f)
            assertTrue(win.right <= 1f && win.bottom <= 1f)
            assertEquals(OcrCropWindowPlanner.DEFAULT_WINDOW_WIDTH, win.width, 0.001f)
            assertEquals(OcrCropWindowPlanner.DEFAULT_WINDOW_HEIGHT, win.height, 0.001f)
        }
    }

    @Test
    fun mapsLocalOcrBoxBackToPageNormalizedLocator() {
        val window = OcrCropWindowPlanner.planWindow(0.5f, 0.5f) // left=0.32, top=0.44, w=0.36, h=0.12
        val locator = OcrCropWindowPlanner.mapLocalBoxToPageLocator(
            pageIndex = 7,
            window = window,
            localNormX = 0.5f,
            localNormY = 0.25f,
            localNormW = 0.25f,
            localNormH = 0.5f,
            quoteSnippet = "theorem",
        )
        assertEquals(7, locator.pageIndex)
        assertEquals(0.32f + 0.5f * 0.36f, locator.normX, 0.0001f)
        assertEquals(0.44f + 0.25f * 0.12f, locator.normY, 0.0001f)
        assertEquals(0.25f * 0.36f, locator.normW, 0.0001f)
        assertEquals(0.5f * 0.12f, locator.normH, 0.0001f)
        assertEquals("theorem", locator.quoteSnippet)
    }
}
