package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.cache.ComicPageDiskCache
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ComicPageDiskCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun putsAtomicallyAndRetrievesCachedBytes() {
        val dir = tempFolder.newFolder("comic_cache")
        val cache = ComicPageDiskCache(dir, maxSizeBytes = 1024L)

        val payload = ByteArray(100) { it.toByte() }
        val file = cache.putBytes("abc/123:fp", 3, payload)
        assertNotNull(file)
        assertTrue(file!!.exists())

        val hit = cache.get("abc/123:fp", 3)
        assertNotNull(hit)
        assertArrayEquals(payload, hit!!.readBytes())
        assertEquals(100L, cache.currentSizeBytes())
    }

    @Test
    fun evictsLeastRecentlyUsedEntriesWhenOverByteCap() {
        val dir = tempFolder.newFolder("comic_lru")
        val cache = ComicPageDiskCache(dir, maxSizeBytes = 250L)

        cache.putBytes("book", 0, ByteArray(100) { 0 })
        cache.putBytes("book", 1, ByteArray(100) { 1 })
        // Touch page 0 so page 1 becomes the least recently used entry.
        assertNotNull(cache.get("book", 0))

        // Adding page 2 pushes total to 300 > 250, so page 1 must be evicted.
        cache.putBytes("book", 2, ByteArray(100) { 2 })

        assertNotNull(cache.get("book", 0))
        assertNull(cache.get("book", 1))
        assertNotNull(cache.get("book", 2))
        assertTrue(cache.currentSizeBytes() <= 250L)
    }

    @Test
    fun purgesZeroByteCorruptFileOnLookupAndRejectsEmptyPut() {
        val dir = tempFolder.newFolder("comic_corrupt")
        val cache = ComicPageDiskCache(dir, maxSizeBytes = 1024L)

        assertNull(cache.putBytes("book", 0, ByteArray(0)))

        val corrupt = File(dir, "book_p5.page").apply { createNewFile() }
        assertTrue(corrupt.exists())
        assertNull(cache.get("book", 5))
        assertTrue(!corrupt.exists())
    }
}
