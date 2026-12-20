package com.iris.reader.feature.shelf.domain

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookFormatResolver
import com.iris.reader.feature.shelf.data.ShelfBookStore
import java.util.UUID
import javax.inject.Inject

data class CoverExtractionResult(
    val coverPath: String,
    val dominantColorHex: String?,
)

data class ImportCandidate(
    val displayName: String,
    val sourceUri: String,
    val isDirectory: Boolean = false,
    val computeFingerprint: suspend () -> String,
    val extractCover: suspend (fingerprint: String) -> CoverExtractionResult? = { null },
)

data class ImportSummary(
    val addedCount: Int = 0,
    val updatedCount: Int = 0,
    val skippedCount: Int = 0,
) {
    fun toUserMessage(): String = when {
        addedCount == 0 && updatedCount == 0 && skippedCount == 0 -> "未发现可导入的书籍"
        addedCount > 0 || updatedCount > 0 ->
            if (skippedCount > 0) {
                "新增 $addedCount 本，更新/跳过 $updatedCount 本（忽略 $skippedCount 个不支持文件）"
            } else {
                "新增 $addedCount 本，更新/跳过 $updatedCount 本"
            }
        else -> "未导入新书，忽略 $skippedCount 个不支持文件"
    }
}

class ShelfImportCoordinator @Inject constructor(
    private val bookStore: ShelfBookStore,
) {
    suspend fun importCandidates(
        candidates: List<ImportCandidate>,
        nowMillis: Long = System.currentTimeMillis(),
    ): ImportSummary {
        var added = 0
        var updated = 0
        var skipped = 0

        for (candidate in candidates) {
            val format = BookFormatResolver.fromFileName(
                fileName = candidate.displayName,
                isDirectory = candidate.isDirectory,
            )
            if (!BookFormatResolver.isSupportedImportFormat(format)) {
                skipped++
                continue
            }

            val fingerprint = runCatching { candidate.computeFingerprint() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
            if (fingerprint == null) {
                skipped++
                continue
            }

            val existing = bookStore.findByFingerprint(fingerprint)
            if (existing != null) {
                val shouldTryCover = existing.coverPath.isNullOrBlank()
                val extracted = if (shouldTryCover) {
                    runCatching { candidate.extractCover(fingerprint) }.getOrNull()
                } else {
                    null
                }
                // Reconnect moved/renamed URI and backfill cover if absent, while preserving progress & tags.
                val updatedBook = existing.copy(
                    sourceUri = candidate.sourceUri,
                    coverPath = existing.coverPath ?: extracted?.coverPath,
                    dominantColorHex = existing.dominantColorHex ?: extracted?.dominantColorHex,
                )
                bookStore.update(updatedBook)
                updated++
            } else {
                val extracted = runCatching { candidate.extractCover(fingerprint) }.getOrNull()
                val newBook = Book(
                    id = UUID.randomUUID().toString(),
                    fileFingerprint = fingerprint,
                    title = cleanTitle(candidate.displayName, candidate.isDirectory),
                    author = "",
                    format = format,
                    category = BookFormatResolver.defaultCategory(format),
                    sourceUri = candidate.sourceUri,
                    localCopyPath = null,
                    coverPath = extracted?.coverPath,
                    dominantColorHex = extracted?.dominantColorHex,
                    emojiTags = emptyList(),
                    progress = 0f,
                    lastLocatorJson = null,
                    totalReadingMillis = 0L,
                    lastReadAt = null,
                    addedAt = nowMillis,
                )
                bookStore.insert(newBook)
                added++
            }
        }

        return ImportSummary(
            addedCount = added,
            updatedCount = updated,
            skippedCount = skipped,
        )
    }

    private fun cleanTitle(displayName: String, isDirectory: Boolean): String {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) return "未命名书籍"
        if (isDirectory) return trimmed
        val base = trimmed.substringBeforeLast('.', missingDelimiterValue = trimmed).trim()
        return base.ifEmpty { trimmed }
    }
}
