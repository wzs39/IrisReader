package com.iris.reader.engine.text

import com.iris.reader.engine.text.txt.TxtChapterCache
import com.iris.reader.engine.text.txt.TxtChapterIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TxtChapterCacheTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun persistsAndIsolatesChapterIndexesByFingerprintAndCharset() {
        val dir = tempFolder.newFolder("chapter_cache")
        val cache = TxtChapterCache(dir)
        val utf8Chapters = listOf(
            TxtChapterIndex(0, "第一章", 0L, 1200L),
            TxtChapterIndex(1, "第二章", 1200L, 2600L),
        )
        val gbkChapters = listOf(
            TxtChapterIndex(0, "第 1 节", 0L, 900L),
        )

        cache.put("fp123", "UTF-8", utf8Chapters)
        cache.put("fp123", "GB18030", gbkChapters)

        assertEquals(utf8Chapters, cache.get("fp123", "UTF-8"))
        assertEquals(gbkChapters, cache.get("fp123", "GB18030"))
        assertNull(cache.get("fp999", "UTF-8"))
    }

    @Test
    fun corruptCacheFileReturnsNullAndSelfHeals() {
        val dir = tempFolder.newFolder("chapter_cache_corrupt")
        val cache = TxtChapterCache(dir)
        val corruptFile = File(dir, "fpbad_UTF-8.json").apply {
            writeText("{not valid json", Charsets.UTF_8)
        }

        val loaded = cache.get("fpbad", "UTF-8")
        assertNull(loaded)
        assertEquals(false, corruptFile.exists())
    }
}
