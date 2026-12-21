package com.iris.reader.engine.comic.interaction

import com.iris.reader.engine.comic.crop.NormalizedCropRect
import kotlin.math.min

data class CropViewportTransform(
    val displayAspectRatio: Float,
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val renderedLeft: Float,
    val renderedTop: Float,
    val renderedWidth: Float,
    val renderedHeight: Float,
    val effectiveCrop: NormalizedCropRect,
    val isIdentity: Boolean,
)

/**
 * Pure math viewport calculator for zero-copy visual border cropping.
 * Avoids copying full-resolution bitmaps by translating crop rects into GPU layer scale/translation
 * and accurate rendered image bounds inside a fitted viewport.
 */
object ComicCropViewport {
    const val MIN_CROP_SPAN: Float = 0.01f

    fun sanitizeCrop(cropRect: NormalizedCropRect): NormalizedCropRect {
        if (!cropRect.left.isFinite() ||
            !cropRect.top.isFinite() ||
            !cropRect.right.isFinite() ||
            !cropRect.bottom.isFinite()
        ) {
            return NormalizedCropRect.FULL
        }
        val left = cropRect.left.coerceIn(0f, 1f)
        val top = cropRect.top.coerceIn(0f, 1f)
        val right = cropRect.right.coerceIn(0f, 1f)
        val bottom = cropRect.bottom.coerceIn(0f, 1f)
        if (right - left < MIN_CROP_SPAN || bottom - top < MIN_CROP_SPAN) {
            return NormalizedCropRect.FULL
        }
        return NormalizedCropRect(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
        )
    }

    fun computeCroppedAspectRatio(
        imageWidth: Int,
        imageHeight: Int,
        cropRect: NormalizedCropRect,
    ): Float {
        if (imageWidth <= 0 || imageHeight <= 0) return 1f
        val safeCrop = sanitizeCrop(cropRect)
        val effW = imageWidth.toFloat() * safeCrop.width
        val effH = imageHeight.toFloat() * safeCrop.height
        if (!effW.isFinite() || !effH.isFinite() || effH <= 0f) return 1f
        return (effW / effH).takeIf { it.isFinite() && it > 0f } ?: 1f
    }

    fun computeTransform(
        viewportWidth: Float,
        viewportHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        cropRect: NormalizedCropRect,
    ): CropViewportTransform {
        val safeCrop = sanitizeCrop(cropRect)
        val aspect = computeCroppedAspectRatio(imageWidth, imageHeight, safeCrop)
        if (!viewportWidth.isFinite() ||
            !viewportHeight.isFinite() ||
            viewportWidth <= 0f ||
            viewportHeight <= 0f ||
            imageWidth <= 0 ||
            imageHeight <= 0
        ) {
            return CropViewportTransform(
                displayAspectRatio = aspect,
                scale = 1f,
                translationX = 0f,
                translationY = 0f,
                renderedLeft = 0f,
                renderedTop = 0f,
                renderedWidth = 0f,
                renderedHeight = 0f,
                effectiveCrop = safeCrop,
                isIdentity = true,
            )
        }

        val imgW = imageWidth.toFloat()
        val imgH = imageHeight.toFloat()
        val baseScale = min(viewportWidth / imgW, viewportHeight / imgH)
        val baseW = imgW * baseScale
        val baseH = imgH * baseScale

        if (safeCrop.isFull) {
            return CropViewportTransform(
                displayAspectRatio = aspect,
                scale = 1f,
                translationX = 0f,
                translationY = 0f,
                renderedLeft = (viewportWidth - baseW) * 0.5f,
                renderedTop = (viewportHeight - baseH) * 0.5f,
                renderedWidth = baseW,
                renderedHeight = baseH,
                effectiveCrop = NormalizedCropRect.FULL,
                isIdentity = true,
            )
        }

        val croppedBaseW = baseW * safeCrop.width
        val croppedBaseH = baseH * safeCrop.height
        val uniformScale = min(viewportWidth / croppedBaseW, viewportHeight / croppedBaseH)

        // Offset from image center to crop center in fitted base coordinates.
        val centerDx = ((safeCrop.left + safeCrop.right) * 0.5f - 0.5f) * baseW
        val centerDy = ((safeCrop.top + safeCrop.bottom) * 0.5f - 0.5f) * baseH

        val translationX = -centerDx * uniformScale
        val translationY = -centerDy * uniformScale
        val renderedWidth = croppedBaseW * uniformScale
        val renderedHeight = croppedBaseH * uniformScale

        return CropViewportTransform(
            displayAspectRatio = aspect,
            scale = uniformScale,
            translationX = translationX,
            translationY = translationY,
            renderedLeft = (viewportWidth - renderedWidth) * 0.5f,
            renderedTop = (viewportHeight - renderedHeight) * 0.5f,
            renderedWidth = renderedWidth,
            renderedHeight = renderedHeight,
            effectiveCrop = safeCrop,
            isIdentity = false,
        )
    }
}
