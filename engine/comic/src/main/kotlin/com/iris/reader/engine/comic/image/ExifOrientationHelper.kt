package com.iris.reader.engine.comic.image

import androidx.exifinterface.media.ExifInterface
import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream

@Serializable
data class ExifOrientation(
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
) {
    val swapsDimensions: Boolean
        get() = rotationDegrees == 90 || rotationDegrees == 270

    companion object {
        val NORMAL = ExifOrientation(rotationDegrees = 0, flipHorizontal = false)
    }
}

object ExifOrientationHelper {

    fun fromExifTag(orientationTag: Int): ExifOrientation = when (orientationTag) {
        ExifInterface.ORIENTATION_ROTATE_90 -> ExifOrientation(rotationDegrees = 90, flipHorizontal = false)
        ExifInterface.ORIENTATION_ROTATE_180 -> ExifOrientation(rotationDegrees = 180, flipHorizontal = false)
        ExifInterface.ORIENTATION_ROTATE_270 -> ExifOrientation(rotationDegrees = 270, flipHorizontal = false)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> ExifOrientation(rotationDegrees = 0, flipHorizontal = true)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> ExifOrientation(rotationDegrees = 180, flipHorizontal = true)
        ExifInterface.ORIENTATION_TRANSPOSE -> ExifOrientation(rotationDegrees = 90, flipHorizontal = true)
        ExifInterface.ORIENTATION_TRANSVERSE -> ExifOrientation(rotationDegrees = 270, flipHorizontal = true)
        else -> ExifOrientation.NORMAL
    }

    fun effectiveDimensions(
        rawWidth: Int,
        rawHeight: Int,
        orientation: ExifOrientation,
    ): Pair<Int, Int> {
        val safeW = rawWidth.coerceAtLeast(0)
        val safeH = rawHeight.coerceAtLeast(0)
        return if (orientation.swapsDimensions) safeH to safeW else safeW to safeH
    }

    fun readFromStream(inputStream: InputStream): ExifOrientation =
        runCatching {
            val exif = ExifInterface(inputStream)
            val tag = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
            fromExifTag(tag)
        }.getOrDefault(ExifOrientation.NORMAL)

    fun readFromFile(file: File): ExifOrientation =
        runCatching {
            val exif = ExifInterface(file)
            val tag = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
            fromExifTag(tag)
        }.getOrDefault(ExifOrientation.NORMAL)
}
