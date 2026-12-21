package com.iris.reader.feature.notes.repository

import com.iris.reader.core.database.dao.NoteAnnotationDao
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.NoteAnnotation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface NoteAnnotationStore {
    fun observeAllActive(): Flow<List<NoteAnnotation>>
    fun observeByBook(bookId: String): Flow<List<NoteAnnotation>>
    suspend fun upsert(note: NoteAnnotation)
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Singleton
class RoomNoteAnnotationStore @Inject constructor(
    private val noteAnnotationDao: NoteAnnotationDao,
) : NoteAnnotationStore {
    override fun observeAllActive(): Flow<List<NoteAnnotation>> =
        noteAnnotationDao.observeAllActive().map { list -> list.map { it.toModel() } }

    override fun observeByBook(bookId: String): Flow<List<NoteAnnotation>> =
        noteAnnotationDao.observeByBook(bookId).map { list -> list.map { it.toModel() } }

    override suspend fun upsert(note: NoteAnnotation) {
        noteAnnotationDao.upsert(note.toEntity())
    }

    override suspend fun softDelete(id: String, updatedAt: Long) {
        noteAnnotationDao.softDelete(id = id, updatedAt = updatedAt)
    }
}

@Singleton
class NotesRepository internal constructor(
    private val store: NoteAnnotationStore,
    private val clockMillis: () -> Long,
) {
    @Inject
    constructor(store: NoteAnnotationStore) : this(store, System::currentTimeMillis)

    fun observeAllActive(): Flow<List<NoteAnnotation>> = store.observeAllActive()

    fun observeByBook(bookId: String): Flow<List<NoteAnnotation>> = store.observeByBook(bookId)

    fun observeFiltered(
        bookId: String? = null,
        highlightColorKey: String? = null,
        query: String = "",
    ): Flow<List<NoteAnnotation>> {
        val base = if (!bookId.isNullOrBlank()) store.observeByBook(bookId) else store.observeAllActive()
        val normalizedColor = highlightColorKey?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val normalizedQuery = query.trim().lowercase()
        return base.map { notes ->
            notes.filter { note ->
                val colorMatch = normalizedColor == null || note.highlightColorKey.lowercase() == normalizedColor
                val queryMatch = normalizedQuery.isEmpty() ||
                    note.quoteText.lowercase().contains(normalizedQuery) ||
                    note.comment.lowercase().contains(normalizedQuery)
                colorMatch && queryMatch
            }
        }
    }

    suspend fun addNote(
        bookId: String,
        locator: Locator,
        highlightColorKey: String,
        quoteText: String,
        comment: String = "",
        type: AnnotationType = AnnotationType.INLINE_HIGHLIGHT,
    ): NoteAnnotation {
        val note = NoteAnnotation(
            id = UUID.randomUUID().toString(),
            bookId = bookId,
            locator = locator,
            highlightColorKey = highlightColorKey.trim().ifEmpty { "lemon" },
            quoteText = quoteText,
            comment = comment,
            type = type,
            updatedAt = clockMillis(),
            isDeleted = false,
        )
        store.upsert(note)
        return note
    }

    suspend fun updateNote(
        note: NoteAnnotation,
        highlightColorKey: String = note.highlightColorKey,
        quoteText: String = note.quoteText,
        comment: String = note.comment,
    ): NoteAnnotation {
        val updated = note.copy(
            highlightColorKey = highlightColorKey.trim().ifEmpty { note.highlightColorKey },
            quoteText = quoteText,
            comment = comment,
            updatedAt = maxOf(clockMillis(), note.updatedAt + 1L),
            isDeleted = false,
        )
        store.upsert(updated)
        return updated
    }

    suspend fun softDelete(id: String) {
        store.softDelete(id = id, updatedAt = clockMillis())
    }
}
