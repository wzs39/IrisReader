package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.layout.ComicReadingDirection
import com.iris.reader.engine.comic.layout.DualPageSpreadPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DualPageSpreadPlannerTest {

    @Test
    fun pairsPagesInRtlWithCoverOffset() {
        val plan = DualPageSpreadPlanner.plan(
            pageCount = 6,
            isDualPageEnabled = true,
            coverPageOffset = true,
            readingDirection = ComicReadingDirection.RTL,
        )
        assertEquals(4, plan.spreadCount)

        // Cover solo
        assertEquals(0, plan.spreads[0].leftPageIndex)
        assertNull(plan.spreads[0].rightPageIndex)
        assertFalse(plan.spreads[0].isDoubleSlot)

        // Pages 1 & 2 -> RTL places page 1 on right, page 2 on left
        assertEquals(2, plan.spreads[1].leftPageIndex)
        assertEquals(1, plan.spreads[1].rightPageIndex)
        assertTrue(plan.spreads[1].isDoubleSlot)
        assertEquals(1, plan.spreads[1].primaryPageIndex)

        // Pages 3 & 4 -> RTL places page 3 on right, page 4 on left
        assertEquals(4, plan.spreads[2].leftPageIndex)
        assertEquals(3, plan.spreads[2].rightPageIndex)

        // Trailing page 5 solo
        assertEquals(5, plan.spreads[3].leftPageIndex)
        assertNull(plan.spreads[3].rightPageIndex)

        // Bidirectional index mapping
        assertEquals(1, plan.spreadIndexForPage(1))
        assertEquals(1, plan.spreadIndexForPage(2))
        assertEquals(2, plan.spreadIndexForPage(3))
        assertEquals(2, plan.spreadIndexForPage(4))
        assertEquals(3, plan.spreadIndexForPage(5))
        assertEquals(1, plan.primaryPageForSpread(1))
        assertEquals(3, plan.primaryPageForSpread(2))
    }

    @Test
    fun pairsPagesInLtrWithoutCoverOffset() {
        val plan = DualPageSpreadPlanner.plan(
            pageCount = 4,
            isDualPageEnabled = true,
            coverPageOffset = false,
            readingDirection = ComicReadingDirection.LTR,
        )
        assertEquals(2, plan.spreadCount)
        assertEquals(0, plan.spreads[0].leftPageIndex)
        assertEquals(1, plan.spreads[0].rightPageIndex)
        assertEquals(2, plan.spreads[1].leftPageIndex)
        assertEquals(3, plan.spreads[1].rightPageIndex)
    }

    @Test
    fun keepsNativeWideSpreadSolo() {
        val widePages = setOf(2)
        val plan = DualPageSpreadPlanner.plan(
            pageCount = 6,
            isDualPageEnabled = true,
            coverPageOffset = true,
            readingDirection = ComicReadingDirection.RTL,
            isWidePage = { it in widePages },
        )
        // Expected: [0], [1], [2-wide], [4|3], [5]
        assertEquals(5, plan.spreadCount)
        assertFalse(plan.spreads[0].isDoubleSlot)
        assertFalse(plan.spreads[1].isDoubleSlot)
        assertEquals(1, plan.spreads[1].primaryPageIndex)
        assertFalse(plan.spreads[2].isDoubleSlot)
        assertEquals(2, plan.spreads[2].primaryPageIndex)
        assertTrue(plan.spreads[3].isDoubleSlot)
        assertEquals(4, plan.spreads[3].leftPageIndex)
        assertEquals(3, plan.spreads[3].rightPageIndex)
        assertFalse(plan.spreads[4].isDoubleSlot)
        assertEquals(5, plan.spreads[4].primaryPageIndex)
    }

    @Test
    fun webtoonAndSinglePageAlwaysEmitOnePagePerSpread() {
        val webtoon = DualPageSpreadPlanner.plan(
            pageCount = 4,
            isDualPageEnabled = true,
            coverPageOffset = true,
            readingDirection = ComicReadingDirection.VERTICAL_WEBTOON,
        )
        assertEquals(4, webtoon.spreadCount)
        assertTrue(webtoon.spreads.all { !it.isDoubleSlot })

        val single = DualPageSpreadPlanner.plan(
            pageCount = 4,
            isDualPageEnabled = false,
            coverPageOffset = true,
            readingDirection = ComicReadingDirection.RTL,
        )
        assertEquals(4, single.spreadCount)
        assertTrue(single.spreads.all { !it.isDoubleSlot })
    }
}
