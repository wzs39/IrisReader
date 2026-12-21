package com.iris.reader.engine.pdf.layout

import com.iris.reader.engine.pdf.model.PdfCropMargins
import com.iris.reader.engine.pdf.model.PdfViewportRect

data class PdfColumnStepPosition(
    val pageIndex: Int,
    val subIndex: Int,
)

/**
 * Splits a multi-column academic paper or textbook page into Z-order reading sub-viewports:
 * Left-top -> Left-bottom -> Right-top -> Right-bottom (with >= 10% vertical overlap so lines
 * and equations are never sliced in half between consecutive steps).
 */
object PdfColumnFlowPlanner {
    const val DEFAULT_VERTICAL_OVERLAP_RATIO: Float = 0.10f
    private const val MIN_SLICE_HEIGHT_RATIO: Float = 0.15f

    fun planPageViewports(
        contentMargins: PdfCropMargins,
        pageAspectRatio: Float,
        viewportAspectRatio: Float,
        columnCount: Int = 2,
        verticalOverlapRatio: Float = DEFAULT_VERTICAL_OVERLAP_RATIO,
        columnGutterPadding: Float = 0.01f,
    ): List<PdfViewportRect> {
        val safeCols = columnCount.coerceAtLeast(1)
        val safePageAspect = if (pageAspectRatio.isFinite() && pageAspectRatio > 0f) pageAspectRatio else 0.707f
        val safeViewportAspect = if (viewportAspectRatio.isFinite() && viewportAspectRatio > 0f) viewportAspectRatio else 0.5f
        val overlap = verticalOverlapRatio.coerceIn(0f, 0.45f)
        val pad = columnGutterPadding.coerceIn(0f, 0.05f)

        val cLeft = contentMargins.left.coerceIn(0f, 1f)
        val cTop = contentMargins.top.coerceIn(0f, 1f)
        val cRight = contentMargins.right.coerceIn(0f, 1f)
        val cBottom = contentMargins.bottom.coerceIn(0f, 1f)
        if (cRight - cLeft <= 0.05f || cBottom - cTop <= 0.05f) {
            return listOf(PdfViewportRect(0f, 0f, 1f, 1f))
        }

        val contentW = cRight - cLeft
        val contentH = cBottom - cTop
        val colStepW = contentW / safeCols.toFloat()

        val result = mutableListOf<PdfViewportRect>()
        for (col in 0 until safeCols) {
            val colLeft = (cLeft + col * colStepW - pad).coerceAtLeast(cLeft)
            val colRight = (cLeft + (col + 1) * colStepW + pad).coerceAtMost(cRight)
            val colW = (colRight - colLeft).coerceAtLeast(0.05f)

            val rawSliceH = (colW * safePageAspect) / safeViewportAspect
            val sliceH = rawSliceH.coerceIn(MIN_SLICE_HEIGHT_RATIO.coerceAtMost(contentH), contentH)

            if (sliceH >= contentH - 0.0001f) {
                result.add(PdfViewportRect(colLeft, cTop, colRight, cBottom))
                continue
            }

            val stepY = (sliceH * (1f - overlap)).coerceAtLeast(0.02f)
            var top = cTop
            while (true) {
                val bottom = top + sliceH
                if (bottom >= cBottom - 0.0001f) {
                    val clampedTop = (cBottom - sliceH).coerceAtLeast(cTop)
                    result.add(PdfViewportRect(colLeft, clampedTop, colRight, cBottom))
                    break
                }
                result.add(PdfViewportRect(colLeft, top, colRight, bottom))
                top += stepY
            }
        }
        return result
    }

    fun stepNext(
        pageIndex: Int,
        subIndex: Int,
        totalPages: Int,
        subViewportCountForPage: (Int) -> Int,
    ): PdfColumnStepPosition? {
        if (totalPages <= 0) return null
        val safePage = pageIndex.coerceIn(0, totalPages - 1)
        val countOnCurrent = subViewportCountForPage(safePage).coerceAtLeast(1)
        if (subIndex + 1 < countOnCurrent) {
            return PdfColumnStepPosition(safePage, subIndex + 1)
        }
        if (safePage + 1 < totalPages) {
            return PdfColumnStepPosition(safePage + 1, 0)
        }
        return null
    }

    fun stepPrevious(
        pageIndex: Int,
        subIndex: Int,
        totalPages: Int,
        subViewportCountForPage: (Int) -> Int,
    ): PdfColumnStepPosition? {
        if (totalPages <= 0) return null
        val safePage = pageIndex.coerceIn(0, totalPages - 1)
        if (subIndex > 0) {
            return PdfColumnStepPosition(safePage, subIndex - 1)
        }
        if (safePage > 0) {
            val prevPage = safePage - 1
            val prevCount = subViewportCountForPage(prevPage).coerceAtLeast(1)
            return PdfColumnStepPosition(prevPage, prevCount - 1)
        }
        return null
    }
}
