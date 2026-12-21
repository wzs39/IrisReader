package com.iris.reader.engine.comic.interaction

import com.iris.reader.core.model.ComicLocator
import com.iris.reader.engine.comic.crop.NormalizedCropRect

data class ComicLongPressEvent(
    val pageIndex: Int,
    val locator: ComicLocator,
    val screenX: Float,
    val screenY: Float,
)

data class ComicScreenPoint(
    val x: Float,
    val y: Float,
)

data class DualPageSlotBounds(
    val pageIndex: Int,
    val slotLeft: Float,
    val slotTop: Float,
    val slotWidth: Float,
    val slotHeight: Float,
    val imageWidth: Int,
    val imageHeight: Int,
    val cropRect: NormalizedCropRect = NormalizedCropRect.FULL,
)

/**
 * Maps viewport long-press coordinates back to normalized original-image coordinates [0..1],
 * honoring letterbox margins, zero-copy border crop transforms, zoom/pan state, and dual-page slots.
 */
object ComicCoordinateMapper {

    fun mapTapToLocator(
        pageIndex: Int,
        tapX: Float,
        tapY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        cropRect: NormalizedCropRect = NormalizedCropRect.FULL,
    ): ComicLocator? {
        if (!tapX.isFinite() || !tapY.isFinite()) return null
        val transform = ComicCropViewport.computeTransform(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            cropRect = cropRect,
        )
        if (transform.renderedWidth <= 0f || transform.renderedHeight <= 0f) return null

        val rightEdge = transform.renderedLeft + transform.renderedWidth
        val bottomEdge = transform.renderedTop + transform.renderedHeight
        if (tapX < transform.renderedLeft - EDGE_EPSILON_PX ||
            tapX > rightEdge + EDGE_EPSILON_PX ||
            tapY < transform.renderedTop - EDGE_EPSILON_PX ||
            tapY > bottomEdge + EDGE_EPSILON_PX
        ) {
            return null
        }

        val u = ((tapX - transform.renderedLeft) / transform.renderedWidth).coerceIn(0f, 1f)
        val v = ((tapY - transform.renderedTop) / transform.renderedHeight).coerceIn(0f, 1f)
        val pinX = (transform.effectiveCrop.left + u * transform.effectiveCrop.width).coerceIn(0f, 1f)
        val pinY = (transform.effectiveCrop.top + v * transform.effectiveCrop.height).coerceIn(0f, 1f)
        return ComicLocator(
            pageIndex = pageIndex.coerceAtLeast(0),
            pinX = pinX,
            pinY = pinY,
        )
    }

    fun mapDualPageTapToLocator(
        tapX: Float,
        tapY: Float,
        slots: List<DualPageSlotBounds>,
    ): ComicLocator? {
        if (!tapX.isFinite() || !tapY.isFinite()) return null
        val hitSlot = slots.firstOrNull { slot ->
            slot.slotWidth > 0f &&
                slot.slotHeight > 0f &&
                tapX >= slot.slotLeft &&
                tapX <= slot.slotLeft + slot.slotWidth &&
                tapY >= slot.slotTop &&
                tapY <= slot.slotTop + slot.slotHeight
        } ?: return null

        return mapTapToLocator(
            pageIndex = hitSlot.pageIndex,
            tapX = tapX - hitSlot.slotLeft,
            tapY = tapY - hitSlot.slotTop,
            viewportWidth = hitSlot.slotWidth,
            viewportHeight = hitSlot.slotHeight,
            imageWidth = hitSlot.imageWidth,
            imageHeight = hitSlot.imageHeight,
            cropRect = hitSlot.cropRect,
        )
    }

    fun mapPinToScreen(
        pinX: Float,
        pinY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        cropRect: NormalizedCropRect = NormalizedCropRect.FULL,
        zoomScaleX: Float = 1f,
        zoomScaleY: Float = 1f,
        panOffsetX: Float = 0f,
        panOffsetY: Float = 0f,
    ): ComicScreenPoint? {
        if (!pinX.isFinite() || !pinY.isFinite()) return null
        val transform = ComicCropViewport.computeTransform(
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            cropRect = cropRect,
        )
        if (transform.renderedWidth <= 0f || transform.renderedHeight <= 0f) return null
        val crop = transform.effectiveCrop
        val eps = 0.001f
        if (pinX < crop.left - eps || pinX > crop.right + eps || pinY < crop.top - eps || pinY > crop.bottom + eps) {
            return null
        }

        val u = ((pinX - crop.left) / crop.width.coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        val v = ((pinY - crop.top) / crop.height.coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        val origX = transform.renderedLeft + u * transform.renderedWidth
        val origY = transform.renderedTop + v * transform.renderedHeight

        val safeScaleX = if (zoomScaleX.isFinite() && zoomScaleX > 0.01f) zoomScaleX else 1f
        val safeScaleY = if (zoomScaleY.isFinite() && zoomScaleY > 0.01f) zoomScaleY else 1f
        val safePanX = if (panOffsetX.isFinite()) panOffsetX else 0f
        val safePanY = if (panOffsetY.isFinite()) panOffsetY else 0f
        val centerX = viewportWidth * 0.5f
        val centerY = viewportHeight * 0.5f

        return ComicScreenPoint(
            x = centerX + (origX - centerX) * safeScaleX + safePanX,
            y = centerY + (origY - centerY) * safeScaleY + safePanY,
        )
    }

    fun unzoomViewportPoint(
        tapX: Float,
        tapY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        zoomScaleX: Float,
        zoomScaleY: Float,
        panOffsetX: Float,
        panOffsetY: Float,
    ): Pair<Float, Float> {
        val safeScaleX = if (zoomScaleX.isFinite() && zoomScaleX > 0.01f) zoomScaleX else 1f
        val safeScaleY = if (zoomScaleY.isFinite() && zoomScaleY > 0.01f) zoomScaleY else 1f
        val safePanX = if (panOffsetX.isFinite()) panOffsetX else 0f
        val safePanY = if (panOffsetY.isFinite()) panOffsetY else 0f
        val centerX = viewportWidth * 0.5f
        val centerY = viewportHeight * 0.5f
        val origX = centerX + (tapX - centerX - safePanX) / safeScaleX
        val origY = centerY + (tapY - centerY - safePanY) / safeScaleY
        return origX to origY
    }

    private const val EDGE_EPSILON_PX: Float = 0.01f
}
