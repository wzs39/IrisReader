package com.iris.reader.feature.notes.export

import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.VocabularyEntry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class MarkdownExporterTest {

    private val book = Book(
        id = "b1",
        fileFingerprint = "fp1",
        title = "Quantum Mechanics",
        author = "Dirac",
        format = BookFormat.PDF,
        category = BookCategory.TEXTBOOK,
        sourceUri = "file:///tmp/qm.pdf",
        localCopyPath = null,
        coverPath = null,
        dominantColorHex = null,
        emojiTags = emptyList(),
        progress = 0.5f,
        lastLocatorJson = null,
        totalReadingMillis = 0L,
        lastReadAt = null,
        addedAt = 0L,
    )

    @Test
    fun exportsAllLocatorTypesSemanticTagsAndEscapesVocabularyTable() {
        val notes = listOf(
            NoteAnnotation(
                id = "n1",
                bookId = "b1",
                locator = TextLocator(chapterIndex = 2, charOffset = 45),
                highlightColorKey = "lemon",
                quoteText = "First line\nSecond line",
                comment = "Key idea",
                type = AnnotationType.INLINE_HIGHLIGHT,
                updatedAt = 100L,
            ),
            NoteAnnotation(
                id = "n2",
                bookId = "b1",
                locator = PdfLocator(pageIndex = 9, normX = 0.1f, normY = 0.2f, normW = 0.4f, normH = 0.2f),
                highlightColorKey = "mint",
                quoteText = "Eigenvalue equation",
                comment = "Definition card",
                type = AnnotationType.AREA_NOTE,
                updatedAt = 200L,
            ),
            NoteAnnotation(
                id = "n3",
                bookId = "b1",
                locator = ComicLocator(pageIndex = 4, pinX = 0.25f, pinY = 0.75f),
                highlightColorKey = "lilac",
                quoteText = "",
                comment = "Cool panel framing",
                type = AnnotationType.COMIC_PIN,
                updatedAt = 300L,
            ),
            NoteAnnotation(
                id = "n4",
                bookId = "b1",
                locator = TextLocator(0, 0),
                highlightColorKey = "peach",
                quoteText = "SHOULD_NOT_APPEAR",
                updatedAt = 400L,
                isDeleted = true,
            ),
        )

        val vocab = listOf(
            VocabularyEntry(
                id = "v1",
                word = "bra|ket",
                phonetic = "/brɑː kɛt/",
                briefDefinition = "inner product\nnotation",
                contextSentence = "Write <a|b> in Dirac form.",
                bookId = "b1",
                locator = PdfLocator(pageIndex = 11),
                updatedAt = 500L,
            ),
        )

        val md = MarkdownExporter.exportBookNotes(
            book = book,
            notes = notes,
            vocabulary = vocab,
            exportedAtMillis = 1_700_000_000_000L,
            zoneId = ZoneOffset.UTC,
        )

        assertTrue(md.contains("# Quantum Mechanics"))
        assertTrue(md.contains("- **作者**：Dirac"))
        assertTrue(md.contains("### [重点] 第 3 章 · 字符偏移 45"))
        assertTrue(md.contains("> First line\n> Second line"))
        assertTrue(md.contains("### [定义] 第 10 页 · 区域便签"))
        assertTrue(md.contains("### [AI锚点] 第 5 页 · 图钉 (0.25, 0.75)"))
        assertFalse(md.contains("SHOULD_NOT_APPEAR"))

        // Vocabulary table escaping check
        assertTrue(md.contains("## 生词本"))
        assertTrue(md.contains("bra\\|ket"))
        assertTrue(md.contains("inner product<br>notation"))
        assertTrue(md.contains("<a\\|b>"))

        // Global summary check
        val global = MarkdownExporter.exportGlobalSummary(
            books = listOf(book),
            notes = notes,
            vocabulary = vocab,
            exportedAtMillis = 1_700_000_000_000L,
            zoneId = ZoneOffset.UTC,
        )
        assertTrue(global.contains("# IrisReader 读书笔记汇总"))
        assertTrue(global.contains("## Quantum Mechanics"))
        assertTrue(global.contains("### 生词本"))
    }
}
