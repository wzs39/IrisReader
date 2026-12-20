package com.iris.reader.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnnotationType {
    INLINE_HIGHLIGHT,
    AREA_NOTE,
    COMIC_PIN,
    CHAPTER_MEMO,
}

@Serializable
data class NoteAnnotation(
    val id: String,
    val bookId: String,
    val locator: Locator,
    val highlightColorKey: String,
    val quoteText: String = "",
    val comment: String = "",
    val type: AnnotationType = AnnotationType.INLINE_HIGHLIGHT,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
) {
    val uuid: String get() = id
}

@Serializable
data class VocabularyEntry(
    val id: String,
    val word: String,
    val phonetic: String = "",
    val briefDefinition: String = "",
    val contextSentence: String = "",
    val bookId: String,
    val locator: Locator,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
) {
    val uuid: String get() = id
}

@Serializable
enum class AiArtifactType {
    EXPLANATION,
    INTERACTIVE_HTML,
    STORYBOARD_ANIM,
    ILLUSTRATION,
    VIDEO,
}

@Serializable
data class AiArtifact(
    val id: String,
    val type: AiArtifactType,
    val bookId: String,
    val locator: Locator,
    val localUriOrHtml: String,
    val promptSummary: String = "",
    val updatedAt: Long,
    val isDeleted: Boolean = false,
) {
    val uuid: String get() = id
}

@Serializable
data class ReadingSession(
    val id: String,
    val bookId: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationMillis: Long,
    val startProgress: Float,
    val endProgress: Float,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
) {
    val uuid: String get() = id
}

@Serializable
data class ExternalSourceConfig(
    val id: String,
    val name: String,
    val sourceType: String,
    val rawConfigJson: String,
    val enabled: Boolean = true,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
) {
    val uuid: String get() = id
}
