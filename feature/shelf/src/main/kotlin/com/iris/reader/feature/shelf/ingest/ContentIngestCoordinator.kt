package com.iris.reader.feature.shelf.ingest

import android.content.Context
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.BookFormatResolver
import com.iris.reader.feature.shelf.domain.ImportCandidate
import com.iris.reader.feature.shelf.domain.ShelfImportCoordinator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

fun interface IngestStorageDirProvider {
    fun getDir(): File
}

@Singleton
class AndroidIngestStorageDirProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : IngestStorageDirProvider {
    override fun getDir(): File = File(context.filesDir, "ingested_docs").apply { mkdirs() }
}

data class TextIngestRequest(
    val content: String,
    val title: String? = null,
    val format: String? = null,
    val slug: String? = null,
    val tags: List<String> = emptyList(),
    val author: String? = null,
    val category: String? = null,
    val subjectHint: String? = null,
    val fileNameHint: String? = null,
)

data class IngestResult(
    val book: Book,
    val isUpdated: Boolean,
)

@Singleton
class ContentIngestCoordinator @Inject constructor(
    private val importCoordinator: ShelfImportCoordinator,
    private val storageDirProvider: IngestStorageDirProvider,
) {
    suspend fun ingestText(
        request: TextIngestRequest,
        nowMillis: Long = System.currentTimeMillis(),
    ): IngestResult = withContext(Dispatchers.IO) {
        if (request.content.isBlank()) {
            throw IllegalArgumentException("导入内容不能为空")
        }

        val meta = DocumentIngestHelper.sniffMetadata(
            content = request.content,
            explicitTitle = request.title,
            explicitFormat = request.format,
            explicitAuthor = request.author,
            explicitCategory = request.category,
            explicitSlug = request.slug,
            explicitTags = request.tags,
            subjectHint = request.subjectHint,
            fileNameHint = request.fileNameHint,
        )

        val bytes = request.content.toByteArray(Charsets.UTF_8)
        val fingerprint = if (meta.slug != null) {
            DocumentIngestHelper.computeSlugFingerprint(meta.slug)
        } else {
            DocumentIngestHelper.computeContentFingerprint(bytes)
        }

        val ext = DocumentIngestHelper.extensionForFormat(meta.format)
        val dir = storageDirProvider.getDir().apply { mkdirs() }
        val targetFile = File(dir, "${fingerprint.take(24)}.$ext")
        writeAtomically(targetFile, bytes)

        val displayName = "${DocumentIngestHelper.sanitizeFileName(meta.title, ext).substringBeforeLast('.')}.$ext"
        val summary = importCoordinator.importCandidates(
            candidates = listOf(
                ImportCandidate(
                    displayName = displayName,
                    sourceUri = "file://${targetFile.absolutePath}",
                    computeFingerprint = { fingerprint },
                    titleOverride = meta.title,
                    authorOverride = meta.author,
                    categoryOverride = meta.category,
                    localCopyPath = targetFile.absolutePath,
                    emojiTags = meta.tags,
                    overwriteOnFingerprintMatch = meta.slug != null,
                ),
            ),
            nowMillis = nowMillis,
        )

        val book = summary.lastAffectedBook
            ?: throw IllegalStateException("保存书籍记录失败")
        IngestResult(book = book, isUpdated = summary.updatedCount > 0)
    }

    suspend fun ingestUploadedFile(
        fileName: String,
        bytes: ByteArray,
        nowMillis: Long = System.currentTimeMillis(),
    ): IngestResult = withContext(Dispatchers.IO) {
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("上传文件为空")
        }
        val safeName = DocumentIngestHelper.sanitizeFileName(fileName, "md")
        val format = BookFormatResolver.fromFileName(safeName, isDirectory = false)
        if (!BookFormatResolver.isSupportedImportFormat(format)) {
            throw IllegalArgumentException("不支持的文件格式: $safeName")
        }

        if (format == BookFormat.MARKDOWN || format == BookFormat.HTML) {
            val text = bytes.toString(Charsets.UTF_8)
            val ext = if (format == BookFormat.HTML) "html" else "md"
            return@withContext ingestText(
                request = TextIngestRequest(
                    content = text,
                    format = ext,
                    subjectHint = safeName.substringBeforeLast('.', missingDelimiterValue = safeName),
                    fileNameHint = safeName,
                ),
                nowMillis = nowMillis,
            )
        }

        val fingerprint = DocumentIngestHelper.computeContentFingerprint(bytes)
        val dir = storageDirProvider.getDir().apply { mkdirs() }
        val targetFile = File(dir, "${fingerprint.take(24)}_$safeName")
        writeAtomically(targetFile, bytes)

        val summary = importCoordinator.importCandidates(
            candidates = listOf(
                ImportCandidate(
                    displayName = safeName,
                    sourceUri = "file://${targetFile.absolutePath}",
                    computeFingerprint = { fingerprint },
                    localCopyPath = targetFile.absolutePath,
                ),
            ),
            nowMillis = nowMillis,
        )

        val book = summary.lastAffectedBook
            ?: throw IllegalStateException("保存上传文件失败")
        IngestResult(book = book, isUpdated = summary.updatedCount > 0)
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(bytes)
            out.flush()
        }
        if (target.exists() && !target.delete()) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
            return
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }
}
