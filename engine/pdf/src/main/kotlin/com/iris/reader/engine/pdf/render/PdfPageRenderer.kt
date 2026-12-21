package com.iris.reader.engine.pdf.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.engine.pdf.cache.PdfMemoryTileCache
import com.iris.reader.engine.pdf.cache.PdfTileKey
import com.iris.reader.engine.pdf.crop.PdfGrayscaleFrame
import com.iris.reader.engine.pdf.filter.PdfColorFilterSpec
import com.iris.reader.engine.pdf.model.PdfViewportRect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

interface PdfPageRenderer : Closeable {
    val pageCount: Int

    suspend fun renderThumbnailGrayscale(
        pageIndex: Int,
        maxEdgePx: Int = 256,
    ): PdfGrayscaleFrame?

    suspend fun renderRegionBitmap(
        pageIndex: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
        region: PdfViewportRect = PdfViewportRect(0f, 0f, 1f, 1f),
        filterMode: PdfColorFilterMode = PdfColorFilterMode.ORIGINAL,
        cacheResult: Boolean = true,
    ): Bitmap?

    fun invalidateCache()
}

/**
 * Thread-safe wrapper around Android's [PdfRenderer].
 * Every openPage -> render -> close cycle is serialized via a [Mutex] to prevent the notorious
 * IllegalStateException caused by concurrent page opens on [PdfRenderer].
 */
class AndroidPdfPageRenderer(
    private val pdfFile: File,
    private val bookFingerprint: String,
    private val tileCache: PdfMemoryTileCache<Bitmap> = PdfMemoryTileCache(
        maxSizeBytes = PdfMemoryTileCache.DEFAULT_MAX_BYTES,
        sizeOf = { bmp -> bmp.allocationByteCount.toLong() },
        // On API 26+, NativeAllocationRegistry safely reclaims evicted bitmaps once Compose
        // drops all frame references; calling recycle() here risks Canvas recycled-bitmap crashes.
        onEvict = { _, _ -> },
    ),
) : PdfPageRenderer {

    private val mutex = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var closed: Boolean = false

    override val pageCount: Int
        get() = renderer?.pageCount ?: ensureOpenedSync()?.pageCount ?: 0

    private fun ensureOpenedSync(): PdfRenderer? {
        if (closed) return null
        renderer?.let { return it }
        return runCatching {
            val pfd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            val created = PdfRenderer(pfd)
            descriptor = pfd
            renderer = created
            created
        }.getOrNull()
    }

    override suspend fun renderThumbnailGrayscale(
        pageIndex: Int,
        maxEdgePx: Int,
    ): PdfGrayscaleFrame? = mutex.withLock {
        val active = ensureOpenedSync() ?: return@withLock null
        if (pageIndex !in 0 until active.pageCount) return@withLock null

        val safeMax = maxEdgePx.coerceIn(64, 512)
        active.openPage(pageIndex).use { page ->
            val maxPt = max(page.width, page.height).coerceAtLeast(1)
            val scale = safeMax.toFloat() / maxPt.toFloat()
            val w = (page.width * scale).roundToInt().coerceAtLeast(1)
            val h = (page.height * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                val luminance = IntArray(pixels.size) { idx ->
                    val c = pixels[idx]
                    (299 * Color.red(c) + 587 * Color.green(c) + 114 * Color.blue(c)) / 1000
                }
                PdfGrayscaleFrame(w, h, luminance)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    override suspend fun renderRegionBitmap(
        pageIndex: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
        region: PdfViewportRect,
        filterMode: PdfColorFilterMode,
        cacheResult: Boolean,
    ): Bitmap? = mutex.withLock {
        val active = ensureOpenedSync() ?: return@withLock null
        if (pageIndex !in 0 until active.pageCount) return@withLock null

        val safeW = targetWidthPx.coerceIn(1, MAX_TILE_DIMENSION_PX)
        val safeH = targetHeightPx.coerceIn(1, MAX_TILE_DIMENSION_PX)
        val rLeft = region.left.coerceIn(0f, 1f)
        val rTop = region.top.coerceIn(0f, 1f)
        val rRight = region.right.coerceIn(rLeft + 0.01f, 1f)
        val rBottom = region.bottom.coerceIn(rTop + 0.01f, 1f)
        val cropHash = computeRegionHash(rLeft, rTop, rRight, rBottom)

        val key = PdfTileKey(
            bookFingerprint = bookFingerprint,
            pageIndex = pageIndex,
            widthPx = safeW,
            heightPx = safeH,
            cropHash = cropHash,
            filterMode = filterMode,
        )

        if (cacheResult) {
            tileCache.get(key)?.takeIf { !it.isRecycled }?.let { return@withLock it }
        }

        val rendered = active.openPage(pageIndex).use { page ->
            val bitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)

            val regionW = (rRight - rLeft).coerceAtLeast(0.01f)
            val regionH = (rBottom - rTop).coerceAtLeast(0.01f)
            val scaleX = safeW.toFloat() / (page.width * regionW)
            val scaleY = safeH.toFloat() / (page.height * regionH)
            val matrix = Matrix().apply {
                postTranslate(-page.width * rLeft, -page.height * rTop)
                postScale(scaleX, scaleY)
            }
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            if (filterMode != PdfColorFilterMode.ORIGINAL) {
                applyColorMatrixInPlace(bitmap, filterMode)
            }
            bitmap
        }

        if (cacheResult) {
            tileCache.put(key, rendered)
        }
        rendered
    }

    override fun invalidateCache() {
        tileCache.clear()
    }

    override fun close() {
        if (closed) return
        closed = true
        tileCache.clear()
        runCatching { renderer?.close() }
        renderer = null
        runCatching { descriptor?.close() }
        descriptor = null
    }

    private fun applyColorMatrixInPlace(bitmap: Bitmap, mode: PdfColorFilterMode) {
        val cm = ColorMatrix(PdfColorFilterSpec.matrixFor(mode))
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: return
        try {
            Canvas(bitmap).drawBitmap(copy, 0f, 0f, paint)
        } finally {
            if (!copy.isRecycled) copy.recycle()
        }
    }

    private fun computeRegionHash(left: Float, top: Float, right: Float, bottom: Float): Int {
        var h = (left * 10_000).roundToInt()
        h = 31 * h + (top * 10_000).roundToInt()
        h = 31 * h + (right * 10_000).roundToInt()
        h = 31 * h + (bottom * 10_000).roundToInt()
        return h
    }

    private companion object {
        const val MAX_TILE_DIMENSION_PX = 2048
    }
}
