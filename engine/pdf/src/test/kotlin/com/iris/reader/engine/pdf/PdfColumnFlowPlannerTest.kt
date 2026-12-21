package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.layout.PdfColumnFlowPlanner
import com.iris.reader.engine.pdf.layout.PdfColumnStepPosition
import com.iris.reader.engine.pdf.model.PdfCropMargins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfColumnFlowPlannerTest {

    @Test
    fun generatesZOrderViewportsWithAtLeastTenPercentVerticalOverlap() {
        val viewports = PdfColumnFlowPlanner.planPageViewports(
            contentMargins = PdfCropMargins(left = 0.05f, top = 0.05f, right = 0.95f, bottom = 0.95f),
            pageAspectRatio = 0.75f,
            viewportAspectRatio = 0.55f,
            columnCount = 2,
            verticalOverlapRatio = 0.10f,
            columnGutterPadding = 0.01f,
        )

        // Should have at least 2 slices per column (4 total for typical phone portrait viewport)
        assertTrue("Expected >= 4 viewports, got ${viewports.size}", viewports.size >= 4)

        val midX = 0.50f
        val leftCol = viewports.takeWhile { (it.left + it.right) * 0.5f < midX }
        val rightCol = viewports.drop(leftCol.size)
        assertTrue(leftCol.size >= 2)
        assertTrue(rightCol.size >= 2)
        assertTrue(rightCol.all { (it.left + it.right) * 0.5f > midX })

        // Verify top-to-bottom order and >= 10% overlap inside left column
        assertEquals(0.05f, leftCol.first().top, 0.001f)
        assertEquals(0.95f, leftCol.last().bottom, 0.001f)
        for (i in 0 until leftCol.lastIndex) {
            val current = leftCol[i]
            val next = leftCol[i + 1]
            val overlap = current.bottom - next.top
            val ratio = overlap / current.height
            assertTrue("Expected overlap >= 10%, got $ratio", ratio >= 0.099f)
        }

        // Verify right column starts at top and covers to bottom
        assertEquals(0.05f, rightCol.first().top, 0.001f)
        assertEquals(0.95f, rightCol.last().bottom, 0.001f)
    }

    @Test
    fun stepsForwardAndBackwardAcrossColumnsAndPages() {
        val counts = listOf(4, 2, 3)
        val countFn: (Int) -> Int = { counts[it] }

        // Within page 0: left-top -> left-bot -> right-top -> right-bot
        assertEquals(PdfColumnStepPosition(0, 1), PdfColumnFlowPlanner.stepNext(0, 0, 3, countFn))
        assertEquals(PdfColumnStepPosition(0, 3), PdfColumnFlowPlanner.stepNext(0, 2, 3, countFn))
        // Cross page forward: page 0 end -> page 1 start
        assertEquals(PdfColumnStepPosition(1, 0), PdfColumnFlowPlanner.stepNext(0, 3, 3, countFn))
        // End of document -> null
        assertNull(PdfColumnFlowPlanner.stepNext(2, 2, 3, countFn))

        // Cross page backward: page 2 start -> page 1 last sub-viewport
        assertEquals(PdfColumnStepPosition(1, 1), PdfColumnFlowPlanner.stepPrevious(2, 0, 3, countFn))
        // Start of document -> null
        assertNull(PdfColumnFlowPlanner.stepPrevious(0, 0, 3, countFn))
    }
}
