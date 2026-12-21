package com.iris.reader.engine.comic.image

/**
 * Avoids double EXIF rotation when Coil / BitmapRegionDecoder already apply EXIF orientation
 * natively for JPEG/WebP/HEIF streams.
 */
object ExifRenderPolicy {
    private val NATIVELY_ROTATED_EXTENSIONS: Set<String> = setOf(
        "jpg",
        "jpeg",
        "webp",
        "heif",
        "heic",
    )

    fun shouldApplyFallbackVisualTransform(
        fileName: String,
        orientation: ExifOrientation,
    ): Boolean {
        if (orientation == ExifOrientation.NORMAL) return false
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return ext !in NATIVELY_ROTATED_EXTENSIONS
    }
}
