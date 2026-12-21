package com.iris.reader.engine.pdf

import com.iris.reader.core.model.OcrRecognizedElement
import com.iris.reader.engine.pdf.ocr.OcrCropWindowPlanner
import com.iris.reader.engine.pdf.ocr.OcrElementMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrElementMatcherTest {

    @Test
    fun matchesDirectHitAndSnapsNearbyElementWhileRejectingFarOrEmpty() {
        val elements = listOf(
            OcrRecognizedElement("Eigenvalue", 0.10f, 0.30f, 0.42f, 0.60f),
            OcrRecognizedElement("theorem", 0.46f, 0.30f, 0.72f, 0.60f),
        )

        // Direct hit inside "Eigenvalue"
        val direct = OcrElementMatcher.matchElement(elements, localTapX = 0.25f, localTapY = 0.45f)
        assertNotNull(direct)
        assertEquals("Eigenvalue", direct!!.word)
        assertEquals("Eigenvalue theorem", direct.sentenceContext)

        // Slight offset snaps to nearest element ("theorem")
        val snapped = OcrElementMatcher.matchElement(elements, localTapX = 0.78f, localTapY = 0.45f)
        assertNotNull(snapped)
        assertEquals("theorem", snapped!!.word)

        // Far tap exceeds maxSnapDistance -> null
        val tooFar = OcrElementMatcher.matchElement(elements, localTapX = 0.99f, localTapY = 0.99f, maxSnapDistance = 0.15f)
        assertNull(tooFar)

        // Empty list -> null
        assertNull(OcrElementMatcher.matchElement(emptyList(), 0.5f, 0.5f))
    }

    @Test
    fun assemblesCjkWithoutExtraSpacesAndMapsLocatorAccurately() {
        val cjkElements = listOf(
            OcrRecognizedElement("量子", 0.10f, 0.20f, 0.30f, 0.60f),
            OcrRecognizedElement("力学", 0.31f, 0.20f, 0.51f, 0.60f),
        )
        val window = OcrCropWindowPlanner.planWindow(tapNormX = 0.05f, tapNormY = 0.50f) // clamped left=0f
        assertEquals(0f, window.left, 0.0001f)
        assertTrue(window.localTapX < 0.2f)

        val hit = OcrElementMatcher.matchElement(cjkElements, localTapX = 0.20f, localTapY = 0.40f)
        assertNotNull(hit)
        assertEquals("量子", hit!!.word)
        assertEquals("量子力学", hit.sentenceContext)

        val locator = OcrElementMatcher.mapHitToPageLocator(pageIndex = 4, cropWindow = window, hit = hit)
        assertEquals(4, locator.pageIndex)
        assertEquals(window.left + hit.localNormX * window.width, locator.normX, 0.0001f)
        assertEquals(window.top + hit.localNormY * window.height, locator.normY, 0.0001f)
        assertEquals(hit.localNormW * window.width, locator.normW, 0.0001f)
        assertEquals(hit.localNormH * window.height, locator.normH, 0.0001f)
    }
}
