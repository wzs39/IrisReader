package com.iris.reader.core.database

import com.iris.reader.core.database.converter.IrisTypeConverters
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.model.AiArtifact
import com.iris.reader.core.model.AiArtifactType
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.ExternalSourceConfig
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.VocabularyEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class EntityMapperTest {

    @Test
    fun bookRoundTrip() {
        val book = Book(
            id = "book-1",
            fileFingerprint = "a".repeat(64),
            title = "高等数学",
            author = "同济",
            format = BookFormat.PDF,
            category = BookCategory.TEXTBOOK,
            sourceUri = "content://docs/1",
            localCopyPath = "/files/books/math.pdf",
            coverPath = "/files/covers/math.png",
            dominantColorHex = "#3B82F6",
            emojiTags = listOf("📐", "🔥"),
            progress = 0.42f,
            lastLocatorJson = LocatorJson.encode(PdfLocator(pageIndex = 18)),
            totalReadingMillis = 360_000L,
            lastReadAt = 1_700_000_000L,
            addedAt = 1_699_000_000L,
        )
        assertEquals(book, book.toEntity().toModel())
    }

    @Test
    fun syncedEntitiesPreserveUuidUpdatedAtAndSoftDelete() {
        val note = NoteAnnotation(
            id = "note-uuid-1",
            bookId = "book-1",
            locator = TextLocator(chapterIndex = 2, charOffset = 55, quoteSnippet = "摘录"),
            highlightColorKey = "lemon",
            quoteText = "摘录",
            comment = "批注",
            type = AnnotationType.INLINE_HIGHLIGHT,
            updatedAt = 1_700_000_123L,
            isDeleted = true,
        )
        assertEquals(note, note.toEntity().toModel())
        assertEquals("note-uuid-1", note.uuid)

        val vocab = VocabularyEntry(
            id = "vocab-uuid-1",
            word = "ephemeral",
            phonetic = "/ɪˈfem.ər.əl/",
            briefDefinition = "短暂的",
            contextSentence = "An ephemeral moment.",
            bookId = "book-1",
            locator = TextLocator(chapterIndex = 1, charOffset = 10),
            updatedAt = 1_700_000_200L,
            isDeleted = false,
        )
        assertEquals(vocab, vocab.toEntity().toModel())

        val artifact = AiArtifact(
            id = "ai-uuid-1",
            type = AiArtifactType.INTERACTIVE_HTML,
            bookId = "book-1",
            locator = ComicLocator(pageIndex = 5, pinX = 0.3f, pinY = 0.6f),
            localUriOrHtml = "<div>demo</div>",
            promptSummary = "Explain panel",
            updatedAt = 1_700_000_300L,
            isDeleted = false,
        )
        assertEquals(artifact, artifact.toEntity().toModel())

        val session = ReadingSession(
            id = "session-uuid-1",
            bookId = "book-1",
            startedAt = 1_000L,
            endedAt = 61_000L,
            durationMillis = 60_000L,
            startProgress = 0.1f,
            endProgress = 0.15f,
            updatedAt = 61_000L,
            isDeleted = false,
        )
        assertEquals(session, session.toEntity().toModel())

        val source = ExternalSourceConfig(
            id = "src-uuid-1",
            name = "Custom Local",
            sourceType = "opds",
            rawConfigJson = """{"enabled":true}""",
            enabled = true,
            updatedAt = 99_000L,
            isDeleted = false,
        )
        assertEquals(source, source.toEntity().toModel())
    }

    @Test
    fun typeConvertersHandleTagsSafely() {
        val converters = IrisTypeConverters()
        val tags = listOf("📚", "二刷")
        val encoded = converters.fromStringList(tags)
        assertEquals(tags, converters.toStringList(encoded))
        assertEquals(emptyList<String>(), converters.toStringList("   "))
        assertEquals(BookFormat.UNKNOWN, converters.toBookFormat("NO_SUCH_FORMAT"))
    }
}
