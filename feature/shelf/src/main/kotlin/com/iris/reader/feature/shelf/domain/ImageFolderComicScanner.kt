package com.iris.reader.feature.shelf.domain

import java.security.MessageDigest

data class FolderImageEntry(
    val relativePath: String,
    val sizeBytes: Long,
)

/**
 * Pure-Kotlin helper for importing a local image directory as a single IMAGE_FOLDER comic book
 * without depending on :engine:comic.
 */
object ImageFolderComicScanner {

    val SUPPORTED_EXTENSIONS: Set<String> = setOf(
        "jpg",
        "jpeg",
        "png",
        "webp",
        "bmp",
        "gif",
        "avif",
    )

    private val IGNORED_FILENAMES: Set<String> = setOf(
        "thumbs.db",
        "desktop.ini",
        ".ds_store",
    )

    private const val HEX_CHARS = "0123456789abcdef"

    fun filterAndSort(entries: List<FolderImageEntry>): List<FolderImageEntry> =
        entries
            .map { it.copy(relativePath = normalizePath(it.relativePath)) }
            .filter { isSupportedImagePath(it.relativePath) }
            .sortedWith { a, b -> NaturalPathComparator.compare(a.relativePath, b.relativePath) }

    fun computeDirectoryFingerprint(sortedEntries: List<FolderImageEntry>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("iris-image-folder-v1\ncount=${sortedEntries.size}\n".toByteArray(Charsets.UTF_8))
        for (entry in sortedEntries) {
            digest.update("${entry.relativePath}\t${entry.sizeBytes.coerceAtLeast(0L)}\n".toByteArray(Charsets.UTF_8))
        }
        val bytes = digest.digest()
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append(HEX_CHARS[v ushr 4])
                append(HEX_CHARS[v and 0x0F])
            }
        }
    }

    fun buildSingleComicCandidate(
        folderDisplayName: String,
        treeUri: String,
        entries: List<FolderImageEntry>,
        extractCover: suspend (fingerprint: String) -> CoverExtractionResult? = { null },
    ): ImportCandidate? {
        val sorted = filterAndSort(entries)
        if (sorted.isEmpty()) return null
        val fingerprint = computeDirectoryFingerprint(sorted)
        return ImportCandidate(
            displayName = folderDisplayName.ifBlank { "未命名漫画目录" },
            sourceUri = treeUri,
            isDirectory = true,
            computeFingerprint = { fingerprint },
            extractCover = extractCover,
        )
    }

    private fun normalizePath(raw: String): String =
        raw.replace('\\', '/').trimStart('/').trim()

    private fun isSupportedImagePath(path: String): Boolean {
        if (path.isBlank() || path.endsWith('/') || path.indexOf('\u0000') >= 0) return false
        val segments = path.split('/')
        for (seg in segments) {
            if (seg.isEmpty()) continue
            if (seg == ".." || seg.startsWith('.') || seg.equals("__MACOSX", ignoreCase = true)) {
                return false
            }
        }
        val fileName = segments.lastOrNull() ?: return false
        if (fileName.lowercase() in IGNORED_FILENAMES) return false
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.lastIndex) return false
        return fileName.substring(dot + 1).lowercase() in SUPPORTED_EXTENSIONS
    }

    private object NaturalPathComparator : Comparator<String> {
        override fun compare(a: String, b: String): Int {
            val partsA = a.split('/')
            val partsB = b.split('/')
            val common = minOf(partsA.size, partsB.size)
            for (i in 0 until common) {
                val cmp = compareSegment(partsA[i], partsB[i])
                if (cmp != 0) return cmp
            }
            val countCmp = partsA.size.compareTo(partsB.size)
            return if (countCmp != 0) countCmp else a.compareTo(b)
        }

        private fun compareSegment(a: String, b: String): Int {
            var ia = 0
            var ib = 0
            while (ia < a.length && ib < b.length) {
                val ad = a[ia] in '0'..'9'
                val bd = b[ib] in '0'..'9'
                if (ad && bd) {
                    var ea = ia
                    while (ea < a.length && a[ea] in '0'..'9') ea++
                    var eb = ib
                    while (eb < b.length && b[eb] in '0'..'9') eb++
                    val cmp = compareDigits(a, ia, ea, b, ib, eb)
                    if (cmp != 0) return cmp
                    ia = ea
                    ib = eb
                } else if (!ad && !bd) {
                    var ea = ia
                    while (ea < a.length && a[ea] !in '0'..'9') ea++
                    var eb = ib
                    while (eb < b.length && b[eb] !in '0'..'9') eb++
                    val lenA = ea - ia
                    val lenB = eb - ib
                    val minLen = minOf(lenA, lenB)
                    for (k in 0 until minLen) {
                        val lc = a[ia + k].lowercaseChar().compareTo(b[ib + k].lowercaseChar())
                        if (lc != 0) return lc
                    }
                    if (lenA != lenB) return lenA.compareTo(lenB)
                    ia = ea
                    ib = eb
                } else {
                    return if (ad) -1 else 1
                }
            }
            val rem = (a.length - ia).compareTo(b.length - ib)
            return if (rem != 0) rem else a.compareTo(b)
        }

        private fun compareDigits(
            a: String,
            sa: Int,
            ea: Int,
            b: String,
            sb: Int,
            eb: Int,
        ): Int {
            var nza = sa
            while (nza < ea && a[nza] == '0') nza++
            var nzb = sb
            while (nzb < eb && b[nzb] == '0') nzb++
            val lenA = ea - nza
            val lenB = eb - nzb
            if (lenA != lenB) return lenA.compareTo(lenB)
            for (k in 0 until lenA) {
                val dc = a[nza + k].compareTo(b[nzb + k])
                if (dc != 0) return dc
            }
            return (ea - sa).compareTo(eb - sb)
        }
    }
}
