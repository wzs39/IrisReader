package com.iris.reader.feature.notes.repository

import com.iris.reader.core.database.dao.VocabularyDao
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.VocabularyEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface VocabularyStore {
    fun observeAllActive(): Flow<List<VocabularyEntry>>
    fun observeByBook(bookId: String): Flow<List<VocabularyEntry>>
    suspend fun upsert(entry: VocabularyEntry)
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Singleton
class RoomVocabularyStore @Inject constructor(
    private val vocabularyDao: VocabularyDao,
) : VocabularyStore {
    override fun observeAllActive(): Flow<List<VocabularyEntry>> =
        vocabularyDao.observeAllActive().map { list -> list.map { it.toModel() } }

    override fun observeByBook(bookId: String): Flow<List<VocabularyEntry>> =
        vocabularyDao.observeByBook(bookId).map { list -> list.map { it.toModel() } }

    override suspend fun upsert(entry: VocabularyEntry) {
        vocabularyDao.upsert(entry.toEntity())
    }

    override suspend fun softDelete(id: String, updatedAt: Long) {
        vocabularyDao.softDelete(id = id, updatedAt = updatedAt)
    }
}

@Singleton
class VocabularyRepository internal constructor(
    private val store: VocabularyStore,
    private val clockMillis: () -> Long,
) {
    @Inject
    constructor(store: VocabularyStore) : this(store, System::currentTimeMillis)

    fun observeAllActive(): Flow<List<VocabularyEntry>> = store.observeAllActive()

    fun observeByBook(bookId: String): Flow<List<VocabularyEntry>> = store.observeByBook(bookId)

    fun observeFiltered(
        bookId: String? = null,
        query: String = "",
    ): Flow<List<VocabularyEntry>> {
        val base = if (!bookId.isNullOrBlank()) store.observeByBook(bookId) else store.observeAllActive()
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        return base.map { items ->
            if (normalizedQuery.isEmpty()) {
                items
            } else {
                items.filter { entry ->
                    entry.word.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        entry.briefDefinition.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        entry.contextSentence.lowercase(Locale.ROOT).contains(normalizedQuery)
                }
            }
        }
    }

    suspend fun saveWord(
        word: String,
        phonetic: String,
        briefDefinition: String,
        contextSentence: String,
        bookId: String,
        locator: Locator,
    ): VocabularyEntry {
        val cleanedWord = word.trim()
        require(cleanedWord.isNotEmpty()) { "生词不能为空" }

        val existing = store.observeByBook(bookId).first().firstOrNull {
            it.word.trim().equals(cleanedWord, ignoreCase = true)
        }

        val now = clockMillis()
        val entry = if (existing != null) {
            existing.copy(
                word = cleanedWord,
                phonetic = phonetic.ifBlank { existing.phonetic },
                briefDefinition = briefDefinition.ifBlank { existing.briefDefinition },
                contextSentence = contextSentence.ifBlank { existing.contextSentence },
                locator = locator,
                updatedAt = maxOf(now, existing.updatedAt + 1L),
                isDeleted = false,
            )
        } else {
            VocabularyEntry(
                id = UUID.randomUUID().toString(),
                word = cleanedWord,
                phonetic = phonetic,
                briefDefinition = briefDefinition,
                contextSentence = contextSentence,
                bookId = bookId,
                locator = locator,
                updatedAt = now,
                isDeleted = false,
            )
        }

        store.upsert(entry)
        return entry
    }

    suspend fun softDelete(id: String) {
        store.softDelete(id = id, updatedAt = clockMillis())
    }
}
