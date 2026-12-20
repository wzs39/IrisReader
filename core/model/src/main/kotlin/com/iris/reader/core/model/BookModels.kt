package com.iris.reader.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class BookFormat {
    TXT,
    EPUB,
    PDF,
    CBZ,
    ZIP,
    IMAGE_FOLDER,
    MARKDOWN,
    HTML,
    UNKNOWN,
}

@Serializable
enum class BookCategory {
    NOVEL,
    COMIC,
    TEXTBOOK,
}

object BookFormatResolver {

    fun fromFileName(fileName: String, isDirectory: Boolean = false): BookFormat {
        if (isDirectory) return BookFormat.IMAGE_FOLDER
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return when (ext) {
            "txt" -> BookFormat.TXT
            "epub" -> BookFormat.EPUB
            "pdf" -> BookFormat.PDF
            "cbz" -> BookFormat.CBZ
            "zip" -> BookFormat.ZIP
            "md", "markdown" -> BookFormat.MARKDOWN
            "html", "htm" -> BookFormat.HTML
            else -> BookFormat.UNKNOWN
        }
    }

    fun defaultCategory(format: BookFormat): BookCategory = when (format) {
        BookFormat.TXT,
        BookFormat.EPUB,
        BookFormat.MARKDOWN,
        BookFormat.HTML,
        BookFormat.UNKNOWN,
        -> BookCategory.NOVEL

        BookFormat.CBZ,
        BookFormat.ZIP,
        BookFormat.IMAGE_FOLDER,
        -> BookCategory.COMIC

        BookFormat.PDF -> BookCategory.TEXTBOOK
    }

    fun isSupportedImportFormat(format: BookFormat): Boolean = format != BookFormat.UNKNOWN
}

@Serializable
data class Book(
    val id: String,
    val fileFingerprint: String,
    val title: String,
    val author: String = "",
    val format: BookFormat,
    val category: BookCategory,
    val sourceUri: String,
    val localCopyPath: String? = null,
    val coverPath: String? = null,
    val dominantColorHex: String? = null,
    val emojiTags: List<String> = emptyList(),
    val progress: Float = 0f,
    val lastLocatorJson: String? = null,
    val totalReadingMillis: Long = 0L,
    val lastReadAt: Long? = null,
    val addedAt: Long,
)
