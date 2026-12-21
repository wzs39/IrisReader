package com.iris.reader.engine.comic

import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.engine.comic.interaction.ComicGestureMapper
import com.iris.reader.engine.comic.interaction.ComicTapAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComicGestureMapperTest {

    @Test
    fun ltrMapsLeftPreviousCenterHudRightNext() {
        assertEquals(ComicTapAction.PREVIOUS, ComicGestureMapper.mapTapToAction(100f, 1000f, ComicReadingMode.LTR))
        assertEquals(ComicTapAction.TOGGLE_HUD, ComicGestureMapper.mapTapToAction(500f, 1000f, ComicReadingMode.LTR))
        assertEquals(ComicTapAction.NEXT, ComicGestureMapper.mapTapToAction(850f, 1000f, ComicReadingMode.LTR))
    }

    @Test
    fun rtlReversesLeftAndRightRelativeToLtr() {
        assertEquals(ComicTapAction.NEXT, ComicGestureMapper.mapTapToAction(100f, 1000f, ComicReadingMode.RTL))
        assertEquals(ComicTapAction.TOGGLE_HUD, ComicGestureMapper.mapTapToAction(500f, 1000f, ComicReadingMode.RTL))
        assertEquals(ComicTapAction.PREVIOUS, ComicGestureMapper.mapTapToAction(850f, 1000f, ComicReadingMode.RTL))
    }

    @Test
    fun webtoonMapsCenterHudAndLeftRightScrollActions() {
        assertEquals(ComicTapAction.PREVIOUS, ComicGestureMapper.mapTapToAction(150f, 1000f, ComicReadingMode.WEBTOON))
        assertEquals(ComicTapAction.TOGGLE_HUD, ComicGestureMapper.mapTapToAction(500f, 1000f, ComicReadingMode.WEBTOON))
        assertEquals(ComicTapAction.NEXT, ComicGestureMapper.mapTapToAction(900f, 1000f, ComicReadingMode.WEBTOON))
    }

    @Test
    fun invalidViewportDefaultsToToggleHudAndDirectionConversionWorks() {
        assertEquals(ComicTapAction.TOGGLE_HUD, ComicGestureMapper.mapTapToAction(100f, 0f, ComicReadingMode.RTL))
        assertEquals(PageTurnDirection.PREVIOUS, ComicGestureMapper.toPageTurnDirection(ComicTapAction.PREVIOUS))
        assertEquals(PageTurnDirection.NEXT, ComicGestureMapper.toPageTurnDirection(ComicTapAction.NEXT))
        assertNull(ComicGestureMapper.toPageTurnDirection(ComicTapAction.TOGGLE_HUD))
    }
}
