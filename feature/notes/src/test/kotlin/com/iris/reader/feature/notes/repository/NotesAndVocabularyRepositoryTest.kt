package com.iris.reader.feature.notes.repository

import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.VocabularyEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeNoteAnnotationStore : NoteAnnotationStore {
    private val rows = LinkedHashMap<String, NoteAnnotation>()
    private val state = MutableStateFlow<List<NoteAnnotation>>(emptyList())

    override fun observeAllActive(): Flow<List<NoteAnnotation>> =
        state.map { list -> list.filter { !it.isDeleted }.sortedByDescending { it.updatedAt } }

    override fun observeByBook(bookId: String): Flow<List<NoteAnnotation>> =
        state.map { list -> list.filter { !it.isDeleted && it.bookId == bookId }.sortedByDescending { it.updatedAt } }

    override suspend fun upsert(note: NoteAnnotation) {
        rows[note.id] = note
        state.value = rows.values.toList()
    }

    override suspend fun softDelete(id: String, updatedAt: Long) {
        rows[id]?.let { existing ->
            rows[id] = existing.copy(isDeleted = true, updatedAt = updatedAt)
            state.value = rows.values.toList()
        }
    }

    fun rawRow(id: String): NoteAnnotation? = rows[id]
}

private class FakeVocabularyStore : VocabularyStore {
    private val rows = LinkedHashMap<String, VocabularyEntry>()
    private val state = MutableStateFlow<List<VocabularyEntry>>(emptyList())

    override fun observeAllActive(): Flow<List<VocabularyEntry>> =
        state.map { list -> list.filter { !it.isDeleted }.sortedByDescending { it.updatedAt } }

    override fun observeByBook(bookId: String): Flow<List<VocabularyEntry>> =
        state.map { list -> list.filter { !it.isDeleted && it.bookId == bookId }.sortedByDescending { it.updatedAt } }

    override suspend fun upsert(entry: VocabularyEntry) {
        rows[entry.id] = entry
        state.value = rows.values.toList()
    }

    override suspend fun softDelete(id: String, updatedAt: Long) {
        rows[id]?.let { existing ->
            rows[id] = existing.copy(isDeleted = true, updatedAt = updatedAt)
            state.value = rows.values.toList()
        }
    }

    fun rawRow(id: String): VocabularyEntry? = rows[id]
}

class NotesAndVocabularyRepositoryTest {

    @Test
    fun noteAddEditFilterAndSoftDeletePreserveTombstone() = runTest {
        var now = 1_000L
        val store = FakeNoteAnnotationStore()
        val repo = NotesRepository(store) { now }

        val n1 = repo.addNote(
            bookId = "b1",
            locator = TextLocator(0, 12),
            highlightColorKey = "lemon",
            quoteText = "Important theorem",
            comment = "Exam focus",
            type = AnnotationType.INLINE_HIGHLIGHT,
        )
        now = 2_000L
        val n2 = repo.addNote(
            bookId = "b1",
            locator = TextLocator(1, 5),
            highlightColorKey = "peach",
            quoteText = "Tricky step",
            comment = "Need review",
        )
        assertEquals(2, repo.observeByBook("b1").first().size)

        // Edit advances updatedAt
        now = 3_000L
        val edited = repo.updateNote(n1, comment = "Updated exam focus")
        assertEquals(3_000L, edited.updatedAt)
        assertEquals("Updated exam focus", store.rawRow(n1.id)?.comment)

        // Filter by color and keyword
        val filteredColor = repo.observeFiltered(bookId = "b1", highlightColorKey = "PEACH").first()
        assertEquals(listOf(n2.id), filteredColor.map { it.id })

        val filteredQuery = repo.observeFiltered(query = "updated exam").first()
        assertEquals(listOf(n1.id), filteredQuery.map { it.id })

        // Soft delete keeps record with isDeleted=true and hides from active flow
        now = 4_000L
        repo.softDelete(n2.id)
        assertEquals(1, repo.observeAllActive().first().size)
        val tombstone = store.rawRow(n2.id)
        assertTrue(tombstone != null && tombstone.isDeleted && tombstone.updatedAt == 4_000L)
    }

    @Test
    fun vocabularyDeduplicatesCaseInsensitivelyPerBookAndSoftDeletes() = runTest {
        var now = 10_000L
        val store = FakeVocabularyStore()
        val repo = VocabularyRepository(store) { now }

        val first = repo.saveWord(
            word = "Entropy",
            phonetic = "/ˈɛntrəpi/",
            briefDefinition = "measure of disorder",
            contextSentence = "Entropy always increases.",
            bookId = "b1",
            locator = TextLocator(2, 10),
        )
        now = 11_000L
        val updated = repo.saveWord(
            word = "entropy",
            phonetic = "",
            briefDefinition = "thermodynamic state function",
            contextSentence = "Updated context sentence.",
            bookId = "b1",
            locator = TextLocator(3, 20),
        )
        assertEquals(first.id, updated.id)
        assertEquals(1, repo.observeByBook("b1").first().size)
        assertEquals("/ˈɛntrəpi/", updated.phonetic)
        assertEquals("thermodynamic state function", updated.briefDefinition)
        assertEquals(11_000L, updated.updatedAt)

        // Different book keeps separate entry
        now = 12_000L
        repo.saveWord("entropy", "", "information theory", "", "b2", TextLocator(0, 0))
        assertEquals(2, repo.observeAllActive().first().size)
        assertEquals(1, repo.observeFiltered(query = "information").first().size)

        now = 13_000L
        repo.softDelete(first.id)
        assertEquals(1, repo.observeAllActive().first().size)
        assertTrue(store.rawRow(first.id)!!.isDeleted)
    }
}
