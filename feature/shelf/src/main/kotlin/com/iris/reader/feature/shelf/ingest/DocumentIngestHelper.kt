package com.iris.reader.feature.shelf.ingest

import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.FileFingerprint
import java.security.MessageDigest

data class SimpleFrontmatter(
    val title: String? = null,
    val author: String? = null,
    val category: String? = null,
    val slug: String? = null,
    val tags: List<String> = emptyList(),
)

data class SniffedDocumentMeta(
    val format: BookFormat,
    val title: String,
    val author: String,
    val category: BookCategory,
    val slug: String?,
    val tags: List<String>,
)

object DocumentIngestHelper {

    private val FM_OPEN = Regex("^---[ \\t]*\\r?\\n")
    private val FM_CLOSE = Regex("(?m)^(?:---|\\.\\.\\.)[ \\t]*(?:\\r?\\n|$)")
    private val HTML_TITLE = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val HTML_H1 = Regex("<h1[^>]*>(.*?)</h1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val HTML_TAGS = Regex("<[^>]+>")
    private val MD_H1 = Regex("(?m)^#\\s+(.+)$")

    fun detectFormat(
        content: String,
        explicitFormat: String? = null,
        fileNameHint: String? = null,
    ): BookFormat {
        when (explicitFormat?.trim()?.lowercase()?.removePrefix(".")) {
            "html", "htm" -> return BookFormat.HTML
            "md", "markdown" -> return BookFormat.MARKDOWN
            "txt", "text" -> return BookFormat.TXT
        }
        if (!fileNameHint.isNullOrBlank()) {
            when (fileNameHint.substringAfterLast('.', "").lowercase()) {
                "html", "htm" -> return BookFormat.HTML
                "md", "markdown" -> return BookFormat.MARKDOWN
                "txt" -> return BookFormat.TXT
            }
        }

        val sample = content.removePrefix("\uFEFF").trimStart().lowercase()
        val looksLikeHtml = sample.startsWith("<!doctype html") ||
            sample.startsWith("<html") ||
            (sample.contains("<html") && (sample.contains("<body") || sample.contains("<head") || sample.contains("<script")))
        return if (looksLikeHtml) BookFormat.HTML else BookFormat.MARKDOWN
    }

    fun parseSimpleFrontmatter(raw: String): Pair<SimpleFrontmatter?, String> {
        val withoutBom = raw.removePrefix("\uFEFF")
        val openMatch = FM_OPEN.find(withoutBom) ?: return null to withoutBom
        val start = openMatch.range.last + 1
        val rest = withoutBom.substring(start)
        val closeMatch = FM_CLOSE.find(rest) ?: return null to withoutBom

        val block = rest.substring(0, closeMatch.range.first)
        val body = rest.substring(closeMatch.range.last + 1).trimStart('\r', '\n')

        val fields = LinkedHashMap<String, String>()
        val tags = ArrayList<String>()
        var readingTags = false

        for (rawLine in block.split('\n')) {
            val trimmed = rawLine.trimEnd('\r').trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (readingTags && trimmed.startsWith("-")) {
                val item = unquote(trimmed.removePrefix("-").trim())
                if (item.isNotEmpty()) tags.add(item)
                continue
            }
            val colon = trimmed.indexOf(':')
            if (colon <= 0) {
                readingTags = false
                continue
            }
            val key = trimmed.substring(0, colon).trim().lowercase()
            val value = trimmed.substring(colon + 1).trim()
            readingTags = false

            if (key == "tags") {
                if (value.isEmpty()) {
                    readingTags = true
                } else {
                    val unwrapped = if (value.startsWith("[") && value.endsWith("]")) {
                        value.substring(1, value.length - 1)
                    } else {
                        value
                    }
                    unwrapped.split(',')
                        .map { unquote(it.trim()) }
                        .filter { it.isNotEmpty() }
                        .forEach { tags.add(it) }
                }
            } else {
                fields[key] = unquote(value)
            }
        }

        val fm = SimpleFrontmatter(
            title = fields["title"]?.takeIf { it.isNotBlank() },
            author = fields["author"]?.takeIf { it.isNotBlank() },
            category = fields["category"]?.takeIf { it.isNotBlank() },
            slug = fields["slug"]?.takeIf { it.isNotBlank() },
            tags = tags.distinct(),
        )
        return fm to body
    }

    fun sniffMetadata(
        content: String,
        explicitTitle: String? = null,
        explicitFormat: String? = null,
        explicitAuthor: String? = null,
        explicitCategory: String? = null,
        explicitSlug: String? = null,
        explicitTags: List<String> = emptyList(),
        subjectHint: String? = null,
        fileNameHint: String? = null,
    ): SniffedDocumentMeta {
        val format = detectFormat(content, explicitFormat, fileNameHint)
        val (frontmatter, body) = if (format == BookFormat.MARKDOWN) {
            parseSimpleFrontmatter(content)
        } else {
            null to content
        }
        val title = extractTitle(
            content = body,
            format = format,
            explicitTitle = explicitTitle,
            frontmatterTitle = frontmatter?.title,
            fallbackSubject = subjectHint,
        )
        val author = explicitAuthor?.trim()?.takeIf { it.isNotEmpty() }
            ?: frontmatter?.author
            ?: ""
        val category = resolveCategory(frontmatter?.category, explicitCategory)
        val slug = explicitSlug?.trim()?.takeIf { it.isNotEmpty() } ?: frontmatter?.slug
        val tags = (explicitTags + (frontmatter?.tags ?: emptyList()))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(2)

        return SniffedDocumentMeta(
            format = format,
            title = title,
            author = author,
            category = category,
            slug = slug,
            tags = tags,
        )
    }

    fun extractTitle(
        content: String,
        format: BookFormat,
        explicitTitle: String?,
        frontmatterTitle: String?,
        fallbackSubject: String? = null,
    ): String {
        explicitTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        frontmatterTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        if (format == BookFormat.HTML) {
            HTML_TITLE.find(content)?.groupValues?.getOrNull(1)
                ?.replace(HTML_TAGS, " ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it.take(64) }
            HTML_H1.find(content)?.groupValues?.getOrNull(1)
                ?.replace(HTML_TAGS, " ")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it.take(64) }
        } else {
            MD_H1.find(content)?.groupValues?.getOrNull(1)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it.take(64) }
        }

        fallbackSubject?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.take(64) }

        val firstLine = content.lineSequence()
            .map { line ->
                line.replace(HTML_TAGS, " ")
                    .trim()
                    .trimStart('#', '*', '>', '-', ' ', '\t')
                    .trim()
            }
            .firstOrNull { it.isNotEmpty() }

        return firstLine?.take(32)?.ifBlank { "未命名讲义" } ?: "未命名讲义"
    }

    fun resolveCategory(frontmatterCategory: String?, explicitCategory: String?): BookCategory {
        val raw = (explicitCategory ?: frontmatterCategory)?.trim()?.lowercase()
        return when (raw) {
            "novel", "小说" -> BookCategory.NOVEL
            "comic", "漫画" -> BookCategory.COMIC
            else -> BookCategory.TEXTBOOK
        }
    }

    fun computeSlugFingerprint(slug: String): String {
        val normalized = "iris_slug:${slug.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { b -> "%02x".format(b) }
    }

    fun computeContentFingerprint(bytes: ByteArray): String {
        val totalSize = bytes.size.toLong()
        val headLen = minOf(FileFingerprint.SAMPLE_CHUNK_BYTES, bytes.size)
        val headBytes = bytes.copyOfRange(0, headLen)
        val tailBytes = if (bytes.size > FileFingerprint.SAMPLE_CHUNK_BYTES) {
            val tailStart = maxOf(FileFingerprint.SAMPLE_CHUNK_BYTES, bytes.size - FileFingerprint.SAMPLE_CHUNK_BYTES)
            bytes.copyOfRange(tailStart, bytes.size)
        } else {
            ByteArray(0)
        }
        return FileFingerprint.compute(
            headBytes = headBytes,
            tailBytes = tailBytes,
            totalSize = totalSize,
        )
    }

    fun extensionForFormat(format: BookFormat): String = when (format) {
        BookFormat.HTML -> "html"
        BookFormat.MARKDOWN -> "md"
        BookFormat.TXT -> "txt"
        BookFormat.EPUB -> "epub"
        BookFormat.PDF -> "pdf"
        BookFormat.CBZ -> "cbz"
        BookFormat.ZIP -> "zip"
        else -> "md"
    }

    fun sanitizeFileName(rawName: String, fallbackExt: String = "md"): String {
        val replaced = rawName
            .replace('\u0000', '_')
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("..", "")
            .replace(Regex("[^A-Za-z0-9._\\-\\u4E00-\\u9FFF]"), "_")
            .trim('.', '_', ' ')
        return if (replaced.isEmpty()) {
            "upload.$fallbackExt"
        } else {
            replaced.take(96)
        }
    }

    private fun unquote(value: String): String {
        if (value.length >= 2) {
            if ((value.startsWith('"') && value.endsWith('"')) ||
                (value.startsWith('\'') && value.endsWith('\''))
            ) {
                return value.substring(1, value.length - 1).trim()
            }
        }
        return value
    }
}
