package com.iris.reader.engine.text

import com.iris.reader.engine.text.interaction.ReadingGestureZone
import com.iris.reader.engine.text.interaction.TapZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingGestureZoneTest {

    @Test
    fun classifiesLeftCenterAndRightTapZones() {
        assertEquals(TapZone.PREVIOUS_PAGE, ReadingGestureZone.classifyTapZone(tapX = 100f, viewportWidth = 1000f))
        assertEquals(TapZone.CENTER_HUD, ReadingGestureZone.classifyTapZone(tapX = 500f, viewportWidth = 1000f))
        assertEquals(TapZone.NEXT_PAGE, ReadingGestureZone.classifyTapZone(tapX = 850f, viewportWidth = 1000f))
    }

    @Test
    fun brightnessSafeBandExcludesOuterSystemBackEdge() {
        // 1080px width at density 3.0 -> edge exclusion = 84px, safe max = 302.4px
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 40f, viewportWidth = 1080f, density = 3f))
        assertTrue(ReadingGestureZone.isInBrightnessSafeBand(startX = 120f, viewportWidth = 1080f, density = 3f))
        assertTrue(ReadingGestureZone.isInBrightnessSafeBand(startX = 280f, viewportWidth = 1080f, density = 3f))
        assertFalse(ReadingGestureZone.isInBrightnessSafeBand(startX = 400f, viewportWidth = 1080f, density = 3f))
    }

    @Test
    fun adjustsAndClampsBrightnessCorrectly() {
        val brighter = ReadingGestureZone.computeAdjustedBrightness(
            currentBrightness = 0.5f,
            dragDeltaY = -300f,
            viewportHeight = 2000f,
        )
        assertTrue(brighter > 0.5f)

        val clampedLow = ReadingGestureZone.computeAdjustedBrightness(
            currentBrightness = 0.1f,
            dragDeltaY = 5000f,
            viewportHeight = 1000f,
        )
        assertEquals(ReadingGestureZone.MIN_BRIGHTNESS, clampedLow, 0.0001f)

        val clampedHigh = ReadingGestureZone.computeAdjustedBrightness(
            currentBrightness = 0.9f,
            dragDeltaY = -5000f,
            viewportHeight = 1000f,
        )
        assertEquals(ReadingGestureZone.MAX_BRIGHTNESS, clampedHigh, 0.0001f)
    }
}
