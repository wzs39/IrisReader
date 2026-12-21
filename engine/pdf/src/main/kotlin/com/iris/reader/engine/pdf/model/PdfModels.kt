package com.iris.reader.engine.pdf.model

import kotlinx.serialization.Serializable

@Serializable
enum class PdfReadingMode {
    ORIGINAL,
    AUTO_CROP,
    DUAL_COLUMN,
}

@Serializable
enum class PdfColorFilterMode {
    ORIGINAL,
    NIGHT_SOFT_INVERT,
    PARCHMENT_WARM,
    HIGH_CONTRAST_EINK,
}

@Serializable
data class PdfOutlineItem(
    val title: String,
    val pageIndex: Int,
    val level: Int = 0,
    val children: List<PdfOutlineItem> = emptyList(),
)

@Serializable
data class PdfPageMetrics(
    val pageIndex: Int,
    val widthPt: Float,
    val heightPt: Float,
    val rotationDegrees: Int = 0,
) {
    val normalizedRotation: Int
        get() = ((rotationDegrees % 360) + 360) % 360

    val swapsDimensions: Boolean
        get() = normalizedRotation == 90 || normalizedRotation == 270

    val effectiveWidthPt: Float
        get() = if (swapsDimensions) heightPt.coerceAtLeast(0f) else widthPt.coerceAtLeast(0f)

    val effectiveHeightPt: Float
        get() = if (swapsDimensions) widthPt.coerceAtLeast(0f) else heightPt.coerceAtLeast(0f)

    val effectiveAspectRatio: Float
        get() = if (effectiveHeightPt > 0f) effectiveWidthPt / effectiveHeightPt else 0.707f
}

@Serializable
data class PdfCropMargins(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    val isFull: Boolean
        get() = left <= 0.0001f && top <= 0.0001f && right >= 0.9999f && bottom >= 0.9999f

    companion object {
        val FULL = PdfCropMargins(left = 0f, top = 0f, right = 1f, bottom = 1f)
    }
}

/**
 * Separate safe crop boxes for odd (1-based 1,3,5 -> 0-based even index) and even
 * (1-based 2,4,6 -> 0-based odd index) pages to accommodate asymmetric textbook binding gutters.
 */
@Serializable
data class PdfOddEvenCropProfile(
    val oddMargins: PdfCropMargins = PdfCropMargins.FULL,
    val evenMargins: PdfCropMargins = PdfCropMargins.FULL,
) {
    fun marginsForPage(pageIndex: Int): PdfCropMargins =
        if (pageIndex % 2 == 0) oddMargins else evenMargins
}

@Serializable
data class PdfViewportRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}
