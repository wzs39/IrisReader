package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.sort.ComicImageFilter
import com.iris.reader.engine.comic.sort.NaturalSortComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalSortComparatorTest {

    @Test
    fun sortsNumbersAndMultiLevelDirectoriesNaturally() {
        val unsorted = listOf(
            "vol1/p10.png",
            "vol2/p1.png",
            "vol1/p2.png",
            "vol1/p001.png",
            "vol10/p1.png",
            "vol1/p1.png",
        )
        val sorted = unsorted.sortedWith(NaturalSortComparator)
        assertEquals(
            listOf(
                "vol1/p1.png",
                "vol1/p001.png",
                "vol1/p2.png",
                "vol1/p10.png",
                "vol2/p1.png",
                "vol10/p1.png",
            ),
            sorted,
        )
    }

    @Test
    fun sortsFlatPageNumbersWithoutLexicographicTrap() {
        val unsorted = listOf("10.jpg", "2.jpg", "1.jpg", "100.jpg", "3.jpg")
        val sorted = unsorted.sortedWith(NaturalSortComparator)
        assertEquals(listOf("1.jpg", "2.jpg", "3.jpg", "10.jpg", "100.jpg"), sorted)
    }

    @Test
    fun handlesHugeDigitRunsWithoutOverflow() {
        val a = "ch99999999999999999999999999999.jpg"
        val b = "ch100000000000000000000000000000.jpg"
        assertTrue(NaturalSortComparator.compare(a, b) < 0)
    }

    @Test
    fun filtersSupportedImagesAndBlocksOsJunkAndTraversal() {
        assertTrue(ComicImageFilter.isSupportedImagePath("001.jpg"))
        assertTrue(ComicImageFilter.isSupportedImagePath("vol1/002.WEBP"))
        assertTrue(ComicImageFilter.isSupportedImagePath("ch1/page.avif"))

        assertFalse(ComicImageFilter.isSupportedImagePath("__MACOSX/._001.jpg"))
        assertFalse(ComicImageFilter.isSupportedImagePath("vol1/._page.png"))
        assertFalse(ComicImageFilter.isSupportedImagePath(".DS_Store"))
        assertFalse(ComicImageFilter.isSupportedImagePath("vol1/Thumbs.db"))
        assertFalse(ComicImageFilter.isSupportedImagePath("../escape.jpg"))
        assertFalse(ComicImageFilter.isSupportedImagePath("vol1/../../escape.jpg"))
        assertFalse(ComicImageFilter.isSupportedImagePath("/absolute/001.jpg"))
        assertFalse(ComicImageFilter.isSupportedImagePath("notes/readme.txt"))
        assertFalse(ComicImageFilter.isSupportedImagePath("vol1/"))
    }
}
