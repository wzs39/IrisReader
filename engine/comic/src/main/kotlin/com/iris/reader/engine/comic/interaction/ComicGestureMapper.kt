package com.iris.reader.engine.comic.interaction

import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.reader.TapZone

enum class ComicTapAction {
    PREVIOUS,
    NEXT,
    TOGGLE_HUD,
}

object ComicGestureMapper {
    const val WEBTOON_TAP_SCROLL_RATIO: Float = 0.80f

    fun mapTapToAction(
        tapX: Float,
        viewportWidth: Float,
        readingMode: ComicReadingMode,
    ): ComicTapAction {
        return when (ReadingGestureZone.classifyTapZone(tapX, viewportWidth)) {
            TapZone.CENTER_HUD -> ComicTapAction.TOGGLE_HUD
            TapZone.PREVIOUS_PAGE -> when (readingMode) {
                ComicReadingMode.RTL -> ComicTapAction.NEXT
                ComicReadingMode.LTR,
                ComicReadingMode.WEBTOON,
                -> ComicTapAction.PREVIOUS
            }
            TapZone.NEXT_PAGE -> when (readingMode) {
                ComicReadingMode.RTL -> ComicTapAction.PREVIOUS
                ComicReadingMode.LTR,
                ComicReadingMode.WEBTOON,
                -> ComicTapAction.NEXT
            }
        }
    }

    fun toPageTurnDirection(action: ComicTapAction): PageTurnDirection? = when (action) {
        ComicTapAction.PREVIOUS -> PageTurnDirection.PREVIOUS
        ComicTapAction.NEXT -> PageTurnDirection.NEXT
        ComicTapAction.TOGGLE_HUD -> null
    }
}
