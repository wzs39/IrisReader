package com.iris.reader.engine.comic.cache

import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicLong

/**
 * Atomic, byte-bounded LRU disk cache for extracted comic pages.
 * Uses `{safeFingerprint}_p{pageIndex}.page` entries and purges 0-byte/corrupt files on lookup.
 */
class ComicPageDiskCache(
    private val cacheDir: File,
    val maxSizeBytes: Long = DEFAULT_MAX_SIZE_BYTES,
) {
    private val lock = Any()
    private val lastTimestamp = AtomicLong(0L)

    init {
        require(maxSizeBytes > 0L) { "maxSizeBytes must be positive" }
    }

    fun get(bookFingerprint: String, pageIndex: Int): File? = synchronized(lock) {
        val target = resolvePageFile(bookFingerprint, pageIndex)
        if (!target.exists() || !target.isFile) return@synchronized null
        if (target.length() <= 0L) {
            target.delete()
            return@synchronized null
        }
        touch(target)
        target
    }

    fun put(bookFingerprint: String, pageIndex: Int, input: InputStream): File? {
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return null
        val target = resolvePageFile(bookFingerprint, pageIndex)
        val tmpFile = File(cacheDir, "${target.name}.${System.nanoTime()}.tmp")

        var bytesWritten = 0L
        val writeSucceeded = runCatching {
            FileOutputStream(tmpFile).use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    bytesWritten += read
                }
                output.flush()
            }
        }.isSuccess

        if (!writeSucceeded || bytesWritten <= 0L) {
            tmpFile.delete()
            return null
        }

        return synchronized(lock) {
            if (!replaceAtomically(tmpFile, target)) {
                tmpFile.delete()
                return@synchronized null
            }
            touch(target)
            evictIfNeededLocked()
            target
        }
    }

    fun putBytes(bookFingerprint: String, pageIndex: Int, bytes: ByteArray): File? =
        ByteArrayInputStream(bytes).use { stream -> put(bookFingerprint, pageIndex, stream) }

    fun remove(bookFingerprint: String, pageIndex: Int): Boolean = synchronized(lock) {
        val target = resolvePageFile(bookFingerprint, pageIndex)
        if (target.exists()) target.delete() else false
    }

    fun clear() = synchronized(lock) {
        listCachedPageFilesLocked().forEach { it.delete() }
    }

    fun currentSizeBytes(): Long = synchronized(lock) {
        listCachedPageFilesLocked().sumOf { it.length() }
    }

    private fun resolvePageFile(bookFingerprint: String, pageIndex: Int): File {
        val safeFp = sanitizeFingerprint(bookFingerprint)
        val safePage = pageIndex.coerceAtLeast(0)
        return File(cacheDir, "${safeFp}_p${safePage}$PAGE_FILE_SUFFIX")
    }

    private fun sanitizeFingerprint(raw: String): String {
        val cleaned = raw.replace(SAFE_NAME_REGEX, "_").trim('_')
        return if (cleaned.isEmpty()) "book" else cleaned.take(64)
    }

    private fun replaceAtomically(source: File, destination: File): Boolean {
        if (source.renameTo(destination)) return true
        // Windows refuses renameTo over an existing file; delete then retry under lock.
        if (destination.exists() && !destination.delete()) return false
        return source.renameTo(destination)
    }

    private fun touch(file: File) {
        val next = nextMonotonicMillis()
        file.setLastModified(next)
    }

    private fun nextMonotonicMillis(): Long {
        while (true) {
            val prev = lastTimestamp.get()
            val candidate = maxOf(System.currentTimeMillis(), prev + 1L)
            if (lastTimestamp.compareAndSet(prev, candidate)) {
                return candidate
            }
        }
    }

    private fun listCachedPageFilesLocked(): List<File> {
        val files = cacheDir.listFiles { file ->
            file.isFile && file.name.endsWith(PAGE_FILE_SUFFIX)
        } ?: return emptyList()
        return files.toList()
    }

    private fun evictIfNeededLocked() {
        val entries = listCachedPageFilesLocked()
            .sortedWith(compareBy<File>({ it.lastModified() }, { it.name }))
            .toMutableList()

        var totalBytes = entries.sumOf { it.length() }
        var index = 0
        while (totalBytes > maxSizeBytes && index < entries.size) {
            val candidate = entries[index++]
            val size = candidate.length()
            if (candidate.delete()) {
                totalBytes -= size
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_SIZE_BYTES: Long = 256L * 1024L * 1024L
        private const val PAGE_FILE_SUFFIX = ".page"
        private const val COPY_BUFFER_BYTES = 16 * 1024
        private val SAFE_NAME_REGEX = Regex("[^A-Za-z0-9_-]")
    }
}
