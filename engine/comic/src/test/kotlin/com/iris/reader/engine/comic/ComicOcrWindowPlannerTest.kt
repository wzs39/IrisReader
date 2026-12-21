package com.iris.reader.engine.comic

import com.iris.reader.core.model.OcrRecognizedElement
import com.iris.reader.engine.comic.ocr.ComicOcrWindowPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicOcrWindowPlannerTest {

    @Test
    fun clampsWindowInsideUnitBoundsAtEdges() {
        val topLeft = ComicOcrWindowPlanner.planWindow(pinX = 0.01f, pinY = 0.02f)
        assertEquals(0f, topLeft.left, 0.0001f)
        assertEquals(0f, topLeft.top, 0.0001f)
        assertEquals(ComicOcrWindowPlanner.DEFAULT_WINDOW_WIDTH, topLeft.right, 0.0001f)
        assertEquals(ComicOcrWindowPlanner.DEFAULT_WINDOW_HEIGHT, topLeft.bottom, 0.0001f)
        assertTrue(topLeft.localTapX in 0f..1f && topLeft.localTapY in 0f..1f)

        val bottomRight = ComicOcrWindowPlanner.planWindow(pinX = 0.99f, pinY = 0.98f)
        assertEquals(1f, bottomRight.right, 0.0001f)
        assertEquals(1f, bottomRight.bottom, 0.0001f)
        assertEquals(1f - ComicOcrWindowPlanner.DEFAULT_WINDOW_WIDTH, bottomRight.left, 0.0001f)
        assertEquals(1f - ComicOcrWindowPlanner.DEFAULT_WINDOW_HEIGHT, bottomRight.top, 0.0001f)
    }

    @Test
    fun convertsWindowToValidPixelCropRect() {
        val window = ComicOcrWindowPlanner.planWindow(pinX = 0.5f, pinY = 0.5f)
        val rect = ComicOcrWindowPlanner.toPixelRect(window, imageWidth = 1000, imageHeight = 2000)
        assertTrue(rect.left >= 0 && rect.top >= 0)
        assertTrue(rect.right <= 1000 && rect.bottom <= 2000)
        assertTrue(rect.width > 0 && rect.height > 0)
        assertEquals(360, rect.width)
        assertEquals(360, rect.height)
    }

    @Test
    fun picksClosestRecognizedTextAndAssemblesContext() {
        assertNull(ComicOcrWindowPlanner.pickClosestRecognizedText(emptyList(), 0.5f, 0.5f))

        val elements = listOf(
            OcrRecognizedElement("Hello", 0.1f, 0.1f, 0.4f, 0.3f),
            OcrRecognizedElement("world!", 0.45f, 0.1f, 0.8f, 0.3f),
            OcrRecognizedElement("Later", 0.1f, 0.6f, 0.5f, 0.8f),
        )
        val pickedInside = ComicOcrWindowPlanner.pickClosestRecognizedText(elements, localTapX = 0.5f, localTapY = 0.2f)
        assertNotNull(pickedInside)
        assertEquals("world!", pickedInside!!.first)
        assertEquals("Hello world! Later", pickedInside.second)

        val pickedNearest = ComicOcrWindowPlanner.pickClosestRecognizedText(elements, localTapX = 0.15f, localTapY = 0.55f)
        assertNotNull(pickedNearest)
        assertEquals("Later", pickedNearest!!.first)
    }
}
