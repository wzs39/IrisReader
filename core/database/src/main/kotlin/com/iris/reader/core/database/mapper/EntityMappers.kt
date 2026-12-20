package com.iris.reader.core.database.mapper

import com.iris.reader.core.database.entity.AiArtifactEntity
import com.iris.reader.core.database.entity.BookEntity
import com.iris.reader.core.database.entity.ExternalSourceEntity
import com.iris.reader.core.database.entity.NoteAnnotationEntity
import com.iris.reader.core.database.entity.ReadingSessionEntity
import com.iris.reader.core.database.entity.VocabularyEntity
import com.iris.reader.core.model.AiArtifact
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.ExternalSourceConfig
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.VocabularyEntry

fun BookEntity.toModel(): Book = Book(
    id = id,
    fileFingerprint = fileFingerprint,
    title = title,
    author = author,
    format = format,
    category = category,
    sourceUri = sourceUri,
    localCopyPath = localCopyPath,
    coverPath = coverPath,
    dominantColorHex = dominantColorHex,
    emojiTags = emojiTags,
    progress = progress,
    lastLocatorJson = lastLocatorJson,
    totalReadingMillis = totalReadingMillis,
    lastReadAt = lastReadAt,
    addedAt = addedAt,
)

fun Book.toEntity(): BookEntity = BookEntity(
    id = id,
    fileFingerprint = fileFingerprint,
    title = title,
    author = author,
    format = format,
    category = category,
    sourceUri = sourceUri,
    localCopyPath = localCopyPath,
    coverPath = coverPath,
    dominantColorHex = dominantColorHex,
    emojiTags = emojiTags,
    progress = progress,
    lastLocatorJson = lastLocatorJson,
    totalReadingMillis = totalReadingMillis,
    lastReadAt = lastReadAt,
    addedAt = addedAt,
)

fun NoteAnnotationEntity.toModel(): NoteAnnotation = NoteAnnotation(
    id = id,
    bookId = bookId,
    locator = LocatorJson.decode(locatorJson),
    highlightColorKey = highlightColorKey,
    quoteText = quoteText,
    comment = comment,
    type = type,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun NoteAnnotation.toEntity(): NoteAnnotationEntity = NoteAnnotationEntity(
    id = id,
    bookId = bookId,
    locatorJson = LocatorJson.encode(locator),
    highlightColorKey = highlightColorKey,
    quoteText = quoteText,
    comment = comment,
    type = type,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun VocabularyEntity.toModel(): VocabularyEntry = VocabularyEntry(
    id = id,
    word = word,
    phonetic = phonetic,
    briefDefinition = briefDefinition,
    contextSentence = contextSentence,
    bookId = bookId,
    locator = LocatorJson.decode(locatorJson),
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun VocabularyEntry.toEntity(): VocabularyEntity = VocabularyEntity(
    id = id,
    word = word,
    phonetic = phonetic,
    briefDefinition = briefDefinition,
    contextSentence = contextSentence,
    bookId = bookId,
    locatorJson = LocatorJson.encode(locator),
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun AiArtifactEntity.toModel(): AiArtifact = AiArtifact(
    id = id,
    type = type,
    bookId = bookId,
    locator = LocatorJson.decode(locatorJson),
    localUriOrHtml = localUriOrHtml,
    promptSummary = promptSummary,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun AiArtifact.toEntity(): AiArtifactEntity = AiArtifactEntity(
    id = id,
    type = type,
    bookId = bookId,
    locatorJson = LocatorJson.encode(locator),
    localUriOrHtml = localUriOrHtml,
    promptSummary = promptSummary,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun ReadingSessionEntity.toModel(): ReadingSession = ReadingSession(
    id = id,
    bookId = bookId,
    startedAt = startedAt,
    endedAt = endedAt,
    durationMillis = durationMillis,
    startProgress = startProgress,
    endProgress = endProgress,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun ReadingSession.toEntity(): ReadingSessionEntity = ReadingSessionEntity(
    id = id,
    bookId = bookId,
    startedAt = startedAt,
    endedAt = endedAt,
    durationMillis = durationMillis,
    startProgress = startProgress,
    endProgress = endProgress,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun ExternalSourceEntity.toModel(): ExternalSourceConfig = ExternalSourceConfig(
    id = id,
    name = name,
    sourceType = sourceType,
    rawConfigJson = rawConfigJson,
    enabled = enabled,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)

fun ExternalSourceConfig.toEntity(): ExternalSourceEntity = ExternalSourceEntity(
    id = id,
    name = name,
    sourceType = sourceType,
    rawConfigJson = rawConfigJson,
    enabled = enabled,
    updatedAt = updatedAt,
    isDeleted = isDeleted,
)
