package com.iris.reader.engine.comic.source

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.iris.reader.engine.comic.image.ExifOrientation
import com.iris.reader.engine.comic.image.ExifOrientationHelper
import kotlinx.serialization.Serializable
import java.io.Closeable
import java.io.File
import java.io.InputStream

@Serializable
data class ComicPageDescriptor(
    val pageIndex: Int,
    val entryKey: String,
    val displayName: String,
    val sizeBytes: Long,
)

@Serializable
data class ComicPageDimensions(
    val rawWidth: Int,
    val rawHeight: Int,
    val orientation: ExifOrientation = ExifOrientation.NORMAL,
) {
    val effectiveWidth: Int
        get() = ExifOrientationHelper.effectiveDimensions(rawWidth, rawHeight, orientation).first

    val effectiveHeight: Int
        get() = ExifOrientationHelper.effectiveDimensions(rawWidth, rawHeight, orientation).second

    val aspectRatio: Float
        get() = if (effectiveHeight > 0) effectiveWidth.toFloat() / effectiveHeight.toFloat() else 0f

    val isLandscapeSpread: Boolean
        get() = effectiveWidth > 0 &&
            effectiveHeight > 0 &&
            effectiveWidth.toFloat() > effectiveHeight.toFloat() * WIDE_SPREAD_RATIO

    companion object {
        const val WIDE_SPREAD_RATIO: Float = 1.05f
    }
}

interface ComicPageSource : Closeable {
    fun listPages(): List<ComicPageDescriptor>
    fun openPageStream(pageIndex: Int): InputStream?
    fun readPageDimensions(pageIndex: Int): ComicPageDimensions?
}

object ComicArchiveReader {

    fun openZip(file: File): ZipComicPageSource = ZipComicPageSource(file)

    fun openDirectory(directory: File): FileDirectoryComicPageSource =
        FileDirectoryComicPageSource(directory)

    fun openDocumentDirectory(context: Context, root: DocumentFile): DocumentFileComicPageSource =
        DocumentFileComicPageSource(context, root)

    fun openDocumentTree(context: Context, treeUri: Uri): DocumentFileComicPageSource? {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        return DocumentFileComicPageSource(context, root)
    }

    /**
     * Reads image dimensions without allocating pixel memory, then merges EXIF orientation
     * so rotated portrait/landscape pages report accurate effective dimensions.
     */
    fun decodeDimensions(openStream: () -> InputStream?): ComicPageDimensions? {
        val bounds = runCatching {
            openStream()?.use { stream ->
                val options = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                BitmapFactory.decodeStream(stream, null, options)
                if (options.outWidth > 0 && options.outHeight > 0) {
                    options.outWidth to options.outHeight
                } else {
                    null
                }
            }
        }.getOrNull() ?: return null

        val orientation = openStream()?.use { stream ->
            ExifOrientationHelper.readFromStream(stream)
        } ?: ExifOrientation.NORMAL

        return ComicPageDimensions(
            rawWidth = bounds.first,
            rawHeight = bounds.second,
            orientation = orientation,
        )
    }
}
