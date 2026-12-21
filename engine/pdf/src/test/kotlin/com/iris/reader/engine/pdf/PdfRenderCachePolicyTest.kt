package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.cache.PdfMemoryTileCache
import com.iris.reader.engine.pdf.cache.PdfTileKey
import com.iris.reader.engine.pdf.model.PdfColorFilterMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PdfRenderCachePolicyTest {

    private fun key(
        page: Int,
        filter: PdfColorFilterMode = PdfColorFilterMode.ORIGINAL,
        width: Int = 1080,
        cropHash: Int = 0,
    ) = PdfTileKey(
        bookFingerprint = "pdf-fp-1",
        pageIndex = page,
        widthPx = width,
        heightPx = 1440,
        cropHash = cropHash,
        filterMode = filter,
    )

    @Test
    fun evictsLeastRecentlyUsedEntriesAndCallsOnEvict() {
        val evicted = mutableListOf<PdfTileKey>()
        val cache = PdfMemoryTileCache<ByteArray>(
            maxSizeBytes = 250L,
            sizeOf = { it.size.toLong() },
            onEvict = { k, _ -> evicted.add(k) },
        )

        val k0 = key(0)
        val k1 = key(1)
        val k2 = key(2)

        cache.put(k0, ByteArray(100))
        cache.put(k1, ByteArray(100))
        // Touch k0 so k1 becomes least recently used
        assertNotNull(cache.get(k0))

        cache.put(k2, ByteArray(100))
        assertNotNull(cache.get(k0))
        assertNull(cache.get(k1))
        assertNotNull(cache.get(k2))
        assertEquals(listOf(k1), evicted)
        assertEquals(200L, cache.currentSizeBytes())

        cache.clear()
        assertEquals(0L, cache.currentSizeBytes())
        assertEquals(3, evicted.size)
    }

    @Test
    fun isolatesCacheKeysByFilterModeDimensionsAndCropHash() {
        val cache = PdfMemoryTileCache<String>(
            maxSizeBytes = 1024L,
            sizeOf = { 10L },
        )

        val orig = key(0, filter = PdfColorFilterMode.ORIGINAL)
        val night = key(0, filter = PdfColorFilterMode.NIGHT_SOFT_INVERT)
        val zoomed = key(0, width = 2160)
        val cropped = key(0, cropHash = 42)

        cache.put(orig, "orig")
        cache.put(night, "night")
        cache.put(zoomed, "zoomed")
        cache.put(cropped, "cropped")

        assertEquals("orig", cache.get(orig))
        assertEquals("night", cache.get(night))
        assertEquals("zoomed", cache.get(zoomed))
        assertEquals("cropped", cache.get(cropped))
        assertEquals(4, cache.entryCount())
    }
}
