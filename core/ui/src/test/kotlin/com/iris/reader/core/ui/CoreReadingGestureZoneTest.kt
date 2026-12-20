package com.iris.reader.core.ui

import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.reader.TapZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreReadingGestureZoneTest {

    @Test
    fun classifiesTapZonesAndHandlesInvalidWidth() {
        assertEquals(TapZone.PREVIOUS_PAGE, ReadingGestureZone.classifyTapZone(0f, 1000f))
        assertEquals(TapZone.PREVIOUS_PAGE, ReadingGestureZone.classifyTapZone(299f, 1000f))
        assertEquals(TapZone.CENTER_HUD, ReadingGestureZone.classifyTapZone(300f, 1000f))
        assertEquals(TapZone.CENTER_HUD, ReadingGestureZone.classifyTapZone(700f, 1000f))
        assertEquals(TapZone.NEXT_PAGE, ReadingGestureZone.classifyTapZone(701f, 1000f))
        assertEquals(TapZone.CENTER_HUD, ReadingGestureZone.classifyTapZone(100f, 0f))
    }

    @Test
    fun brightnessSafeBandProtectsSystemBackEdgeAndInvalidInputs() {
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 83f, viewportWidth = 1080f, density = 3f))
        assertTrue(ReadingGestureZone.isInBrightnessSafeBand(startX = 84f, viewportWidth = 1080f, density = 3f))
        assertTrue(ReadingGestureZone.isInBrightnessSafeBand(startX = 300f, viewportWidth = 1080f, density = 3f))
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 310f, viewportWidth = 1080f, density = 3f))
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 100f, viewportWidth = 200f, density = 3f))
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 100f, viewportWidth = 0f, density = 3f))
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 100f, viewportWidth = 1080f, density = 0f))
    }

    @Test
    fun computesAndClampsBrightnessDelta() {
        val up = ReadingGestureZone.computeAdjustedBrightness(0.4f, -375f, 1000f)
        assertEquals(0.9f, up, 0.001f)
        assertEquals(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.computeAdjustedBrightness(0.2f, 2000f, 1000f), 0.0001f)
        assertEquals(ReadingGestureZone.MAX_BRIGHTNESS, ReadingGestureZone.computeAdjustedBrightness(0.8f, -2000f, 1000f), 0.0001f)
        assertEquals(0.5f, ReadingGestureZone.computeAdjustedBrightness(0.5f, -100f, 0f), 0.0001f)
    }
}
