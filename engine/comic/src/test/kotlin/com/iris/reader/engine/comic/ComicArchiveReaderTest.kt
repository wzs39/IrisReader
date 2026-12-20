package com.iris.reader.engine.comic

import androidx.exifinterface.media.ExifInterface
import com.iris.reader.engine.comic.image.ExifOrientation
import com.iris.reader.engine.comic.image.ExifOrientationHelper
import com.iris.reader.engine.comic.source.ComicArchiveReader
import com.iris.reader.engine.comic.source.ComicPageDimensions
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ComicArchiveReaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun readsCbzInNaturalOrderAndFiltersJunkAndTraversalEntries() {
        val cbz = tempFolder.newFile("sample.cbz")
        val p1 = byteArrayOf(1, 2, 3)
        val p2 = byteArrayOf(4, 5, 6)
        val p10 = byteArrayOf(7, 8, 9)

        ZipOutputStream(FileOutputStream(cbz)).use { zos ->
            fun addEntry(name: String, bytes: ByteArray) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
            addEntry("10.jpg", p10)
            addEntry("__MACOSX/._1.jpg", byteArrayOf(0))
            addEntry("Thumbs.db", byteArrayOf(0))
            addEntry("../evil.jpg", byteArrayOf(9, 9))
            addEntry("ComicInfo.xml", "<ComicInfo/>".toByteArray(Charsets.UTF_8))
            addEntry("2.png", p2)
            addEntry("1.jpg", p1)
        }

        ComicArchiveReader.openZip(cbz).use { source ->
            val pages = source.listPages()
            assertEquals(3, pages.size)
            assertEquals(listOf("1.jpg", "2.png", "10.jpg"), pages.map { it.displayName })
            assertArrayEquals(p1, source.openPageStream(0)?.use { it.readBytes() })
            assertArrayEquals(p2, source.openPageStream(1)?.use { it.readBytes() })
            assertArrayEquals(p10, source.openPageStream(2)?.use { it.readBytes() })
            assertNull(source.openPageStream(99))
            assertNull(source.openPageStream(-1))
        }
    }

    @Test
    fun readsDirectoryComicRecursivelyInNaturalOrder() {
        val root = tempFolder.newFolder("manga_dir")
        val ch1 = File(root, "ch1").apply { mkdirs() }
        val ch2 = File(root, "ch2").apply { mkdirs() }
        File(ch1, "10.webp").writeBytes(byteArrayOf(10))
        File(ch1, "2.webp").writeBytes(byteArrayOf(2))
        File(ch1, ".DS_Store").writeBytes(byteArrayOf(0))
        File(ch1, "info.txt").writeText("ignore")
        File(ch2, "1.jpg").writeBytes(byteArrayOf(1))

        ComicArchiveReader.openDirectory(root).use { source ->
            val pages = source.listPages()
            assertEquals(
                listOf("ch1/2.webp", "ch1/10.webp", "ch2/1.jpg"),
                pages.map { it.entryKey },
            )
            val stream = source.openPageStream(1)
            assertNotNull(stream)
            assertArrayEquals(byteArrayOf(10), stream?.use { it.readBytes() })
        }
    }

    @Test
    fun exifOrientationSwapsDimensionsAndAffectsWideSpreadDetection() {
        val rot90 = ExifOrientationHelper.fromExifTag(ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(ExifOrientation(rotationDegrees = 90, flipHorizontal = false), rot90)
        assertTrue(rot90.swapsDimensions)

        val flipH = ExifOrientationHelper.fromExifTag(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
        assertEquals(ExifOrientation(rotationDegrees = 0, flipHorizontal = true), flipH)
        assertFalse(flipH.swapsDimensions)

        val rotatedPortrait = ComicPageDimensions(
            rawWidth = 2000,
            rawHeight = 1200,
            orientation = rot90,
        )
        assertEquals(1200, rotatedPortrait.effectiveWidth)
        assertEquals(2000, rotatedPortrait.effectiveHeight)
        assertFalse(rotatedPortrait.isLandscapeSpread)

        val wideSpread = ComicPageDimensions(
            rawWidth = 2400,
            rawHeight = 1600,
            orientation = ExifOrientation.NORMAL,
        )
        assertTrue(wideSpread.isLandscapeSpread)
    }
}
