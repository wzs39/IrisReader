package com.iris.reader.engine.pdf.model

import kotlinx.serialization.Serializable

typealias PdfReadingMode = com.iris.reader.core.model.PdfReadingMode
typealias PdfColorFilterMode = com.iris.reader.core.model.PdfColorFilterMode
typealias PdfCropMargins = com.iris.reader.core.model.PdfCropMargins
typealias PdfOddEvenCropProfile = com.iris.reader.core.model.PdfOddEvenCropProfile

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
data class PdfViewportRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}
