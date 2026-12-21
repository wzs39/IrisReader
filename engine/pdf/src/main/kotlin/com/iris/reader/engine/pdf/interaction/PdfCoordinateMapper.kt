package com.iris.reader.engine.pdf.interaction

import com.iris.reader.engine.pdf.model.PdfViewportRect
import kotlin.math.min

data class NormalizedPagePoint(
    val normX: Float,
    val normY: Float,
)

/**
 * Pure Kotlin coordinate mapper translating screen tap points inside a fitted, cropped,
 * or dual-column PDF sub-viewport (with optional pinch zoom and pan) back into normalized
 * full-page coordinates [0..1] for accurate word hit-testing.
 */
object PdfCoordinateMapper {
    private const val EDGE_EPSILON_PX: Float = 0.01f
    private const val MIN_VIEWPORT_SPAN: Float = 0.01f

    fun mapScreenTapToPageNormalized(
        tapX: Float,
        tapY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        activeViewport: PdfViewportRect,
        pageAspectRatio: Float,
        zoomScale: Float = 1f,
        panOffsetX: Float = 0f,
        panOffsetY: Float = 0f,
    ): NormalizedPagePoint? {
        if (!tapX.isFinite() || !tapY.isFinite() ||
            !viewportWidth.isFinite() || !viewportHeight.isFinite() ||
            viewportWidth <= 0f || viewportHeight <= 0f ||
            !pageAspectRatio.isFinite() || pageAspectRatio <= 0f
        ) {
            return null
        }

        val vLeft = activeViewport.left.coerceIn(0f, 1f)
        val vTop = activeViewport.top.coerceIn(0f, 1f)
        val vRight = activeViewport.right.coerceIn(0f, 1f)
        val vBottom = activeViewport.bottom.coerceIn(0f, 1f)
        val vWidth = vRight - vLeft
        val vHeight = vBottom - vTop
        if (vWidth < MIN_VIEWPORT_SPAN || vHeight < MIN_VIEWPORT_SPAN) return null

        val safeScale = if (zoomScale.isFinite() && zoomScale > 0.01f) zoomScale else 1f
        val safePanX = if (panOffsetX.isFinite()) panOffsetX else 0f
        val safePanY = if (panOffsetY.isFinite()) panOffsetY else 0f

        val centerX = viewportWidth * 0.5f
        val centerY = viewportHeight * 0.5f
        val origX = centerX + (tapX - centerX - safePanX) / safeScale
        val origY = centerY + (tapY - centerY - safePanY) / safeScale

        val sliceAspect = (vWidth * pageAspectRatio) / vHeight
        if (!sliceAspect.isFinite() || sliceAspect <= 0f) return null

        val baseScale = min(viewportWidth / sliceAspect, viewportHeight)
        val renderedW = sliceAspect * baseScale
        val renderedH = baseScale
        val renderedLeft = (viewportWidth - renderedW) * 0.5f
        val renderedTop = (viewportHeight - renderedH) * 0.5f

        if (origX < renderedLeft - EDGE_EPSILON_PX ||
            origX > renderedLeft + renderedW + EDGE_EPSILON_PX ||
            origY < renderedTop - EDGE_EPSILON_PX ||
            origY > renderedTop + renderedH + EDGE_EPSILON_PX
        ) {
            return null
        }

        val u = ((origX - renderedLeft) / renderedW).coerceIn(0f, 1f)
        val v = ((origY - renderedTop) / renderedH).coerceIn(0f, 1f)
        return NormalizedPagePoint(
            normX = (vLeft + u * vWidth).coerceIn(0f, 1f),
            normY = (vTop + v * vHeight).coerceIn(0f, 1f),
        )
    }

    /**
     * Computes target bitmap pixel dimensions matching the active slice aspect ratio
     * while capping the longest edge at [maxEdgePx] to stay within safe memory budgets.
     */
    fun computeRenderTargetSize(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        activeViewport: PdfViewportRect,
        pageAspectRatio: Float,
        maxEdgePx: Int = 2048,
    ): Pair<Int, Int> {
        val safePageAspect = if (pageAspectRatio.isFinite() && pageAspectRatio > 0f) pageAspectRatio else 0.707f
        val vW = activeViewport.width.coerceAtLeast(0.05f)
        val vH = activeViewport.height.coerceAtLeast(0.05f)
        val sliceAspect = ((vW * safePageAspect) / vH).coerceIn(0.15f, 6f)

        val fitW = viewportWidthPx.coerceAtLeast(256f)
        val fitH = viewportHeightPx.coerceAtLeast(256f)
        val scale = min(fitW / sliceAspect, fitH)
        var targetW = (sliceAspect * scale).coerceAtLeast(1f)
        var targetH = scale.coerceAtLeast(1f)

        val longest = maxOf(targetW, targetH)
        if (longest > maxEdgePx) {
            val down = maxEdgePx.toFloat() / longest
            targetW *= down
            targetH *= down
        }
        return targetW.toInt().coerceAtLeast(1) to targetH.toInt().coerceAtLeast(1)
    }
}
