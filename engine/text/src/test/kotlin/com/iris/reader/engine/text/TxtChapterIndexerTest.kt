package com.iris.reader.engine.text

import com.iris.reader.engine.text.txt.TxtChapterIndexer
import com.iris.reader.engine.text.txt.TxtEncodingDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TxtChapterIndexerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun splitsStandardChineseAndPrefaceAndExtraChapters() {
        val content = buildString {
            appendLine("这是一段楔子前的简介内容。")
            appendLine("第一章 黎明之前")
            appendLine("这是第一章的正文内容，包含很多句子。")
            appendLine("第二章 破晓时分")
            appendLine("这是第二章的正文内容。")
            appendLine("番外 星夜漫步")
            appendLine("这是番外的正文。")
        }
        val file = tempFolder.newFile("cn_novel.txt").apply {
            writeText(content, Charsets.UTF_8)
        }

        val chapters = TxtChapterIndexer.indexChapters(file, Charsets.UTF_8)
        assertEquals(4, chapters.size)
        assertEquals("序章", chapters[0].title)
        assertEquals("第一章 黎明之前", chapters[1].title)
        assertEquals("第二章 破晓时分", chapters[2].title)
        assertEquals("番外 星夜漫步", chapters[3].title)

        val reconstructed = chapters.joinToString("") { ch ->
            TxtChapterIndexer.readChapter(file, ch, Charsets.UTF_8)
        }
        assertEquals(content, reconstructed)
    }

    @Test
    fun splitsEnglishChaptersAccurately() {
        val content = "Chapter 1 The Beginning\nHello world.\nChapter 2 The Journey\nWalking onward.\n"
        val file = tempFolder.newFile("en_novel.txt").apply {
            writeText(content, Charsets.UTF_8)
        }
        val chapters = TxtChapterIndexer.indexChapters(file, Charsets.UTF_8)
        assertEquals(2, chapters.size)
        assertEquals("Chapter 1 The Beginning", chapters[0].title)
        assertEquals("Chapter 2 The Journey", chapters[1].title)
        assertEquals(
            content,
            chapters.joinToString("") { TxtChapterIndexer.readChapter(file, it, Charsets.UTF_8) },
        )
    }

    @Test
    fun splitsHeadinglessLongUtf8TextWithoutBreakingMultibyteCharacters() {
        // Long wall of Chinese text with NO newlines at all
        val unit = "风吹过青空星海闪烁书页轻响"
        val content = unit.repeat(600) // ~21KB+ of 3-byte UTF-8 chars
        val file = tempFolder.newFile("no_newlines.txt").apply {
            writeText(content, Charsets.UTF_8)
        }

        val chapters = TxtChapterIndexer.indexChapters(
            file = file,
            charset = Charsets.UTF_8,
            fallbackChunkBytes = 4096,
        )
        assertTrue("Expected multiple virtual chapters, got ${chapters.size}", chapters.size >= 4)

        val rebuilt = StringBuilder()
        for (ch in chapters) {
            val part = TxtChapterIndexer.readChapter(file, ch, Charsets.UTF_8)
            assertFalse("Split corrupted UTF-8 char in chapter ${ch.index}", part.contains('\uFFFD'))
            rebuilt.append(part)
        }
        assertEquals(content, rebuilt.toString())
    }

    @Test
    fun indexesUtf16LeFileWithBomCorrectly() {
        val content = "第一章 初始\n这是 UTF-16 内容。\n第二章 继续\n更多内容。\n"
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val file = tempFolder.newFile("utf16.txt").apply {
            writeBytes(bom + content.toByteArray(Charsets.UTF_16LE))
        }
        val enc = TxtEncodingDetector.detect(file)
        assertEquals("UTF-16LE", enc.charsetName)
        assertEquals(2, enc.bomLength)

        val chapters = TxtChapterIndexer.indexChapters(file, enc.charset, enc.bomLength)
        assertEquals(2, chapters.size)
        assertEquals("第一章 初始", chapters[0].title)
        assertEquals("第二章 继续", chapters[1].title)
        assertEquals(
            content,
            chapters.joinToString("") { TxtChapterIndexer.readChapter(file, it, enc.charset) },
        )
    }
}
