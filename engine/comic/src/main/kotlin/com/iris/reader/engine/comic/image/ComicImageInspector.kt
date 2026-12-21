package com.iris.reader.engine.comic.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.iris.reader.engine.comic.crop.ComicBorderCropper
import com.iris.reader.engine.comic.crop.CropConfig
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.source.ComicPageDimensions
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

data class ComicPageInspection(
    val dimensions: ComicPageDimensions,
    val cropRect: NormalizedCropRect,
)

interface ComicImageInspector {
    fun inspectDimensions(file: File): ComicPageDimensions?
    fun inspectPage(file: File, autoCrop: Boolean): ComicPageInspection?
}

@Singleton
class AndroidComicImageInspector @Inject constructor() : ComicImageInspector {

    override fun inspectDimensions(file: File): ComicPageDimensions? {
        if (!file.isFile || file.length() <= 0L) return null
        val bounds = runCatching {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(file.absolutePath, options)
            if (options.outWidth > 0 && options.outHeight > 0) {
                options.outWidth to options.outHeight
            } else {
                null
            }
        }.getOrNull() ?: return null

        val orientation = ExifOrientationHelper.readFromFile(file)
        return ComicPageDimensions(
            rawWidth = bounds.first,
            rawHeight = bounds.second,
            orientation = orientation,
        )
    }

    override fun inspectPage(file: File, autoCrop: Boolean): ComicPageInspection? {
        val dimensions = inspectDimensions(file) ?: return null
        if (!autoCrop) {
            return ComicPageInspection(
                dimensions = dimensions,
                cropRect = NormalizedCropRect.FULL,
            )
        }

        val config = CropConfig()
        val sampleSize = computeInSampleSize(
            width = dimensions.rawWidth,
            height = dimensions.rawHeight,
            maxTargetEdge = config.maxSampleDimension,
        )
        val bitmap = runCatching {
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, options)
        }.getOrNull()

        if (bitmap == null) {
            return ComicPageInspection(
                dimensions = dimensions,
                cropRect = NormalizedCropRect.FULL,
            )
        }

        val cropRect = try {
            ComicBorderCropper.detectFromBitmap(bitmap, config)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        return ComicPageInspection(
            dimensions = dimensions,
            cropRect = cropRect,
        )
    }

    companion object {
        fun computeInSampleSize(
            width: Int,
            height: Int,
            maxTargetEdge: Int,
        ): Int {
            val safeTarget = maxTargetEdge.coerceAtLeast(1)
            val maxEdge = max(width, height)
            var sampleSize = 1
            while (maxEdge / (sampleSize * 2) >= safeTarget) {
                sampleSize *= 2
            }
            return sampleSize
        }
    }
}
