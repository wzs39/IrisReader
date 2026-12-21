package com.iris.reader.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.iris.reader.core.database.entity.AiArtifactEntity
import com.iris.reader.core.database.entity.BookEntity
import com.iris.reader.core.database.entity.BookSearchFtsEntity
import com.iris.reader.core.database.entity.ExternalSourceEntity
import com.iris.reader.core.database.entity.NoteAnnotationEntity
import com.iris.reader.core.database.entity.ReadingSessionEntity
import com.iris.reader.core.database.entity.VocabularyEntity
import com.iris.reader.core.model.BookCategory
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY COALESCE(lastReadAt, addedAt) DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE category = :category ORDER BY COALESCE(lastReadAt, addedAt) DESC")
    fun observeByCategory(category: BookCategory): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE lastReadAt IS NOT NULL ORDER BY lastReadAt DESC LIMIT 1")
    fun observeMostRecent(): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BookEntity?

    @Query("SELECT * FROM books WHERE fileFingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(book: BookEntity): Long

    @Update
    suspend fun update(book: BookEntity)

    @Query(
        """
        UPDATE books
        SET progress = :progress,
            lastLocatorJson = :locatorJson,
            lastReadAt = :readAt,
            totalReadingMillis = totalReadingMillis + :addedMillis
        WHERE id = :bookId
        """,
    )
    suspend fun updateReadingProgress(
        bookId: String,
        progress: Float,
        locatorJson: String,
        readAt: Long,
        addedMillis: Long,
    )

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface NoteAnnotationDao {
    @Query("SELECT * FROM note_annotations WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeAllActive(): Flow<List<NoteAnnotationEntity>>

    @Query("SELECT * FROM note_annotations WHERE bookId = :bookId AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeByBook(bookId: String): Flow<List<NoteAnnotationEntity>>

    @Query("SELECT * FROM note_annotations WHERE updatedAt > :sinceMillis ORDER BY updatedAt ASC")
    suspend fun getModifiedSince(sinceMillis: Long): List<NoteAnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NoteAnnotationEntity)

    @Query("UPDATE note_annotations SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Dao
interface VocabularyDao {
    @Query("SELECT * FROM vocabulary_entries WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeAllActive(): Flow<List<VocabularyEntity>>

    @Query("SELECT * FROM vocabulary_entries WHERE bookId = :bookId AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeByBook(bookId: String): Flow<List<VocabularyEntity>>

    @Query("SELECT * FROM vocabulary_entries WHERE updatedAt > :sinceMillis ORDER BY updatedAt ASC")
    suspend fun getModifiedSince(sinceMillis: Long): List<VocabularyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VocabularyEntity)

    @Query("UPDATE vocabulary_entries SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Dao
interface AiArtifactDao {
    @Query("SELECT * FROM ai_artifacts WHERE bookId = :bookId AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeByBook(bookId: String): Flow<List<AiArtifactEntity>>

    @Query("SELECT * FROM ai_artifacts WHERE updatedAt > :sinceMillis ORDER BY updatedAt ASC")
    suspend fun getModifiedSince(sinceMillis: Long): List<AiArtifactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AiArtifactEntity)

    @Query("UPDATE ai_artifacts SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Dao
interface ReadingSessionDao {
    @Query("SELECT * FROM reading_sessions WHERE isDeleted = 0 ORDER BY startedAt DESC")
    fun observeAllActive(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions WHERE bookId = :bookId AND isDeleted = 0 ORDER BY startedAt DESC")
    fun observeByBook(bookId: String): Flow<List<ReadingSessionEntity>>

    @Query("SELECT COALESCE(SUM(durationMillis), 0) FROM reading_sessions WHERE bookId = :bookId AND isDeleted = 0")
    fun observeTotalDurationMillis(bookId: String): Flow<Long>

    @Query("SELECT * FROM reading_sessions WHERE updatedAt > :sinceMillis ORDER BY updatedAt ASC")
    suspend fun getModifiedSince(sinceMillis: Long): List<ReadingSessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ReadingSessionEntity)

    @Query("UPDATE reading_sessions SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Dao
interface ExternalSourceDao {
    @Query("SELECT * FROM external_sources WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeAllActive(): Flow<List<ExternalSourceEntity>>

    @Query("SELECT * FROM external_sources WHERE updatedAt > :sinceMillis ORDER BY updatedAt ASC")
    suspend fun getModifiedSince(sinceMillis: Long): List<ExternalSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ExternalSourceEntity)

    @Query("UPDATE external_sources SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun softDelete(id: String, updatedAt: Long)
}

@Dao
interface BookSearchFtsDao {
    @Insert
    suspend fun insertAll(entries: List<BookSearchFtsEntity>)

    @Query("DELETE FROM book_search_fts WHERE bookId = :bookId")
    suspend fun deleteByBookId(bookId: String)

    @Query("SELECT COUNT(*) FROM book_search_fts WHERE bookId = :bookId")
    suspend fun countForBook(bookId: String): Int

    @Query(
        """
        SELECT rowid, bookId, chapterIndex, chapterTitle, charOffset, content
        FROM book_search_fts
        WHERE bookId = :bookId AND book_search_fts MATCH :query
        LIMIT :limit
        """,
    )
    suspend fun searchInBook(
        bookId: String,
        query: String,
        limit: Int = 50,
    ): List<BookSearchFtsEntity>

    @Query(
        """
        SELECT rowid, bookId, chapterIndex, chapterTitle, charOffset, content
        FROM book_search_fts
        WHERE book_search_fts MATCH :query
        LIMIT :limit
        """,
    )
    suspend fun searchAll(
        query: String,
        limit: Int = 50,
    ): List<BookSearchFtsEntity>
}
