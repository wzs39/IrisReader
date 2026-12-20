package com.iris.reader.engine.text.interaction

enum class TapZone {
    PREVIOUS_PAGE,
    CENTER_HUD,
    NEXT_PAGE,
}

enum class PageTurnDirection {
    PREVIOUS,
    NEXT,
}

object ReadingGestureZone {
    const val LEFT_TAP_RATIO: Float = 0.30f
    const val RIGHT_TAP_START_RATIO: Float = 0.70f
    const val EDGE_BACK_EXCLUSION_DP: Float = 28f
    const val BRIGHTNESS_ZONE_MAX_RATIO: Float = 0.28f
    const val MIN_BRIGHTNESS: Float = 0.02f
    const val MAX_BRIGHTNESS: Float = 1.0f

    fun classifyTapZone(tapX: Float, viewportWidth: Float): TapZone {
        if (viewportWidth <= 0f) return TapZone.CENTER_HUD
        val ratio = (tapX / viewportWidth).coerceIn(0f, 1f)
        return when {
            ratio < LEFT_TAP_RATIO -> TapZone.PREVIOUS_PAGE
            ratio > RIGHT_TAP_START_RATIO -> TapZone.NEXT_PAGE
            else -> TapZone.CENTER_HUD
        }
    }

    /**
     * Left-side vertical brightness drag ignores the outer 28dp edge strip so it never conflicts
     * with Android's system gesture navigation back swipe.
     */
    fun isInBrightnessSafeBand(
        startX: Float,
        viewportWidth: Float,
        density: Float,
    ): Boolean {
        if (viewportWidth <= 0f || density <= 0f) return false
        val safeMinX = EDGE_BACK_EXCLUSION_DP * density
        val safeMaxX = viewportWidth * BRIGHTNESS_ZONE_MAX_RATIO
        if (safeMaxX <= safeMinX) return false
        return startX >= safeMinX && startX <= safeMaxX
    }

    fun computeAdjustedBrightness(
        currentBrightness: Float,
        dragDeltaY: Float,
        viewportHeight: Float,
    ): Float {
        if (viewportHeight <= 0f) return currentBrightness.coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
        // Dragging upward (negative dragDeltaY) increases brightness.
        val delta = -(dragDeltaY / (viewportHeight * 0.75f))
        return (currentBrightness + delta).coerceIn(MIN_BRIGHTNESS, MAX_BRIGHTNESS)
    }
}
