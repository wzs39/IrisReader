package com.iris.reader.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import com.iris.reader.core.model.AiArtifactType
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["fileFingerprint"], unique = true),
        Index(value = ["lastReadAt"]),
        Index(value = ["category"]),
    ],
)
data class BookEntity(
    @PrimaryKey
    val id: String,
    val fileFingerprint: String,
    val title: String,
    val author: String,
    val format: BookFormat,
    val category: BookCategory,
    val sourceUri: String,
    val localCopyPath: String?,
    val coverPath: String?,
    val dominantColorHex: String?,
    val emojiTags: List<String>,
    val progress: Float,
    val lastLocatorJson: String?,
    val totalReadingMillis: Long,
    val lastReadAt: Long?,
    val addedAt: Long,
)

@Entity(
    tableName = "note_annotations",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["updatedAt"]),
    ],
)
data class NoteAnnotationEntity(
    @PrimaryKey
    val id: String,
    val bookId: String,
    val locatorJson: String,
    val highlightColorKey: String,
    val quoteText: String,
    val comment: String,
    val type: AnnotationType,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

@Entity(
    tableName = "vocabulary_entries",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["word"]),
        Index(value = ["updatedAt"]),
    ],
)
data class VocabularyEntity(
    @PrimaryKey
    val id: String,
    val word: String,
    val phonetic: String,
    val briefDefinition: String,
    val contextSentence: String,
    val bookId: String,
    val locatorJson: String,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

@Entity(
    tableName = "ai_artifacts",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["type"]),
        Index(value = ["updatedAt"]),
    ],
)
data class AiArtifactEntity(
    @PrimaryKey
    val id: String,
    val type: AiArtifactType,
    val bookId: String,
    val locatorJson: String,
    val localUriOrHtml: String,
    val promptSummary: String,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

@Entity(
    tableName = "reading_sessions",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["startedAt"]),
        Index(value = ["updatedAt"]),
    ],
)
data class ReadingSessionEntity(
    @PrimaryKey
    val id: String,
    val bookId: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationMillis: Long,
    val startProgress: Float,
    val endProgress: Float,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

@Entity(
    tableName = "external_sources",
    indices = [
        Index(value = ["sourceType"]),
        Index(value = ["updatedAt"]),
    ],
)
data class ExternalSourceEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val sourceType: String,
    val rawConfigJson: String,
    val enabled: Boolean,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "book_search_fts")
data class BookSearchFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Int = 0,
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val content: String,
)
