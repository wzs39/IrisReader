package com.iris.reader.engine.comic.sort

object ComicImageFilter {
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

    fun normalizePath(rawPath: String): String =
        rawPath.replace('\\', '/').trimStart('/').trim()

    fun isSafeEntryPath(rawPath: String): Boolean {
        if (rawPath.isBlank() || rawPath.indexOf('\u0000') >= 0) return false
        val slashNormalized = rawPath.replace('\\', '/')
        if (slashNormalized.startsWith('/')) return false
        if (Regex("^[A-Za-z]:").containsMatchIn(slashNormalized)) return false

        val segments = slashNormalized.split('/')
        for (segment in segments) {
            if (segment.isEmpty()) continue
            if (segment == "..") return false
            if (segment.equals("__MACOSX", ignoreCase = true)) return false
            if (segment.startsWith('.')) return false
        }
        return true
    }

    fun isSupportedImagePath(rawPath: String): Boolean {
        if (!isSafeEntryPath(rawPath)) return false
        val slashNormalized = rawPath.replace('\\', '/')
        if (slashNormalized.endsWith('/')) return false

        val fileName = slashNormalized.substringAfterLast('/')
        if (fileName.isBlank()) return false
        if (fileName.startsWith('.')) return false
        if (fileName.lowercase() in IGNORED_FILENAMES) return false

        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == fileName.lastIndex) return false
        val ext = fileName.substring(dotIndex + 1).lowercase()
        return ext in SUPPORTED_EXTENSIONS
    }
}

/**
 * Overflow-safe natural path comparator:
 * - Compares directory segments left-to-right (`vol1/p2.png < vol1/p10.png < vol2/p1.png`).
 * - Compares contiguous digit runs numerically without integer overflow.
 * - Compares text runs case-insensitively with deterministic tie-breaking.
 */
object NaturalSortComparator : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        val normA = ComicImageFilter.normalizePath(a)
        val normB = ComicImageFilter.normalizePath(b)
        val partsA = normA.split('/')
        val partsB = normB.split('/')
        val commonCount = minOf(partsA.size, partsB.size)

        for (i in 0 until commonCount) {
            val cmp = compareSegment(partsA[i], partsB[i])
            if (cmp != 0) return cmp
        }
        val countCmp = partsA.size.compareTo(partsB.size)
        if (countCmp != 0) return countCmp
        return normA.compareTo(normB)
    }

    private fun compareSegment(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val lenA = a.length
        val lenB = b.length

        while (ia < lenA && ib < lenB) {
            val ca = a[ia]
            val cb = b[ib]
            val aIsDigit = ca.isAsciiDigit()
            val bIsDigit = cb.isAsciiDigit()

            if (aIsDigit && bIsDigit) {
                val endA = findDigitRunEnd(a, ia)
                val endB = findDigitRunEnd(b, ib)
                val numCmp = compareDigitRuns(a, ia, endA, b, ib, endB)
                if (numCmp != 0) return numCmp
                ia = endA
                ib = endB
            } else if (!aIsDigit && !bIsDigit) {
                val endA = findNonDigitRunEnd(a, ia)
                val endB = findNonDigitRunEnd(b, ib)
                val textCmp = compareTextRuns(a, ia, endA, b, ib, endB)
                if (textCmp != 0) return textCmp
                ia = endA
                ib = endB
            } else {
                // Digits sort before letters for predictable chapter/page ordering.
                return if (aIsDigit) -1 else 1
            }
        }
        val lenCmp = (lenA - ia).compareTo(lenB - ib)
        if (lenCmp != 0) return lenCmp
        return a.compareTo(b)
    }

    private fun compareDigitRuns(
        a: String,
        startA: Int,
        endA: Int,
        b: String,
        startB: Int,
        endB: Int,
    ): Int {
        var nzA = startA
        while (nzA < endA && a[nzA] == '0') nzA++
        var nzB = startB
        while (nzB < endB && b[nzB] == '0') nzB++

        val sigLenA = endA - nzA
        val sigLenB = endB - nzB
        if (sigLenA != sigLenB) return sigLenA.compareTo(sigLenB)

        for (offset in 0 until sigLenA) {
            val diff = a[nzA + offset].compareTo(b[nzB + offset])
            if (diff != 0) return diff
        }

        // Tie-break equal numeric values deterministically by raw length (e.g. "1" before "01").
        return (endA - startA).compareTo(endB - startB)
    }

    private fun compareTextRuns(
        a: String,
        startA: Int,
        endA: Int,
        b: String,
        startB: Int,
        endB: Int,
    ): Int {
        val lenA = endA - startA
        val lenB = endB - startB
        val common = minOf(lenA, lenB)
        for (i in 0 until common) {
            val lowerA = a[startA + i].lowercaseChar()
            val lowerB = b[startB + i].lowercaseChar()
            if (lowerA != lowerB) return lowerA.compareTo(lowerB)
        }
        return lenA.compareTo(lenB)
    }

    private fun findDigitRunEnd(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i].isAsciiDigit()) i++
        return i
    }

    private fun findNonDigitRunEnd(s: String, start: Int): Int {
        var i = start
        while (i < s.length && !s[i].isAsciiDigit()) i++
        return i
    }

    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
