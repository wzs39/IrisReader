package com.iris.reader.engine.comic.source

import com.iris.reader.engine.comic.sort.ComicImageFilter
import com.iris.reader.engine.comic.sort.NaturalSortComparator
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * CBZ / ZIP comic archive page source.
 * Filters out OS junk and unsafe traversal entries, sorts pages naturally,
 * and tolerates individual corrupt entries without crashing the archive reader.
 */
class ZipComicPageSource(archiveFile: File) : ComicPageSource {

    private val lock = Any()
    private val zipFile: ZipFile = ZipFile(archiveFile)
    private var closed: Boolean = false

    private val pages: List<ComicPageDescriptor> = run {
        val candidates = mutableListOf<Pair<String, Long>>()
        val entries = zipFile.entries()
        while (entries.hasMoreElements()) {
            val entry = runCatching { entries.nextElement() }.getOrNull() ?: break
            if (entry.isDirectory) continue
            val name = entry.name
            if (!ComicImageFilter.isSupportedImagePath(name)) continue
            candidates.add(name to entry.size.coerceAtLeast(0L))
        }
        candidates
            .sortedWith { a, b -> NaturalSortComparator.compare(a.first, b.first) }
            .mapIndexed { index, (entryName, size) ->
                val normalized = ComicImageFilter.normalizePath(entryName)
                ComicPageDescriptor(
                    pageIndex = index,
                    entryKey = entryName,
                    displayName = normalized.substringAfterLast('/'),
                    sizeBytes = size,
                )
            }
    }

    override fun listPages(): List<ComicPageDescriptor> = pages

    override fun openPageStream(pageIndex: Int): InputStream? {
        val descriptor = pages.getOrNull(pageIndex) ?: return null
        if (!ComicImageFilter.isSafeEntryPath(descriptor.entryKey)) return null
        return synchronized(lock) {
            if (closed) return@synchronized null
            runCatching {
                val entry = zipFile.getEntry(descriptor.entryKey) ?: return@runCatching null
                if (entry.isDirectory) return@runCatching null
                zipFile.getInputStream(entry)
            }.getOrNull()
        }
    }

    override fun readPageDimensions(pageIndex: Int): ComicPageDimensions? =
        ComicArchiveReader.decodeDimensions { openPageStream(pageIndex) }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { zipFile.close() }
        }
    }
}
