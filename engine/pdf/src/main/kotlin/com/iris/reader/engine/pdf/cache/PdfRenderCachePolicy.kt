package com.iris.reader.engine.pdf.cache

import com.iris.reader.engine.pdf.model.PdfColorFilterMode

data class PdfTileKey(
    val bookFingerprint: String,
    val pageIndex: Int,
    val widthPx: Int,
    val heightPx: Int,
    val cropHash: Int,
    val filterMode: PdfColorFilterMode,
)

/**
 * Byte-bounded LRU in-memory tile cache for rendered PDF bitmaps.
 * Fires [onEvict] whenever entries are dropped so callers can explicitly recycle Android bitmaps
 * and prevent OOM during rapid high-DPI textbook scrolling.
 */
class PdfMemoryTileCache<V : Any>(
    val maxSizeBytes: Long = DEFAULT_MAX_BYTES,
    private val sizeOf: (V) -> Long,
    private val onEvict: (PdfTileKey, V) -> Unit = { _, _ -> },
) {
    private val lock = Any()
    private val map = LinkedHashMap<PdfTileKey, Pair<V, Long>>(16, 0.75f, true)
    private var currentBytes: Long = 0L

    init {
        require(maxSizeBytes > 0L) { "maxSizeBytes must be positive" }
    }

    fun get(key: PdfTileKey): V? = synchronized(lock) {
        map[key]?.first
    }

    fun put(key: PdfTileKey, value: V) {
        val entrySize = sizeOf(value).coerceAtLeast(0L)
        val evicted = mutableListOf<Pair<PdfTileKey, V>>()

        synchronized(lock) {
            val previous = map.remove(key)
            if (previous != null) {
                currentBytes -= previous.second
                if (previous.first !== value) {
                    evicted.add(key to previous.first)
                }
            }

            if (entrySize > maxSizeBytes) {
                // Single tile exceeds total budget; refuse to cache and notify caller to release.
                evicted.add(key to value)
            } else {
                map[key] = value to entrySize
                currentBytes += entrySize
                trimToBudgetLocked(evicted)
            }
        }

        evicted.forEach { (k, v) -> onEvict(k, v) }
    }

    fun remove(key: PdfTileKey): V? {
        val removed = synchronized(lock) {
            val entry = map.remove(key) ?: return@synchronized null
            currentBytes -= entry.second
            entry.first
        }
        if (removed != null) {
            onEvict(key, removed)
        }
        return removed
    }

    fun clear() {
        val evicted = synchronized(lock) {
            val entries = map.entries.map { it.key to it.value.first }
            map.clear()
            currentBytes = 0L
            entries
        }
        evicted.forEach { (k, v) -> onEvict(k, v) }
    }

    fun currentSizeBytes(): Long = synchronized(lock) { currentBytes }

    fun entryCount(): Int = synchronized(lock) { map.size }

    private fun trimToBudgetLocked(evicted: MutableList<Pair<PdfTileKey, V>>) {
        val iterator = map.entries.iterator()
        while (currentBytes > maxSizeBytes && iterator.hasNext()) {
            val oldest = iterator.next()
            iterator.remove()
            currentBytes -= oldest.value.second
            evicted.add(oldest.key to oldest.value.first)
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 32L * 1024L * 1024L
    }
}
