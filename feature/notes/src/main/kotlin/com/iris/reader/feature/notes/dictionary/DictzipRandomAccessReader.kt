package com.iris.reader.feature.notes.dictionary

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater

/**
 * Random-access reader for StarDict `.dict` and RFC 1952 `.dict.dz` (dictzip) files.
 *
 * - Plain `.dict`: direct O(1) `RandomAccessFile` seek & read.
 * - `.dict.dz` with RFC 1952 `FEXTRA` `RA` chunk table: decompresses only the 1–2 chunks
 *   overlapping `[offset, offset + length)`.
 * - Plain `.gz` without `RA` table: safe streaming fallback via `GZIPInputStream`.
 */
class DictzipRandomAccessReader(private val file: File) : Closeable {

    private data class DictzipHeader(
        val chunkLength: Int,
        val chunkOffsets: LongArray,
        val chunkCompressedSizes: IntArray,
    )

    private val lock = Any()
    private val isGzip: Boolean
    private val dictzipHeader: DictzipHeader?
    private val raf: RandomAccessFile?

    val isDictzipRandomAccess: Boolean
        get() = dictzipHeader != null

    init {
        if (!file.isFile) {
            throw IllegalArgumentException("词典数据文件不存在: ${file.name}")
        }
        val openedRaf = RandomAccessFile(file, "r")
        try {
            val magic0 = if (openedRaf.length() >= 2) openedRaf.readUnsignedByte() else -1
            val magic1 = if (openedRaf.length() >= 2) openedRaf.readUnsignedByte() else -1
            if (magic0 == GZIP_ID1 && magic1 == GZIP_ID2) {
                isGzip = true
                dictzipHeader = parseDictzipHeader(openedRaf)
                if (dictzipHeader != null) {
                    raf = openedRaf
                } else {
                    openedRaf.close()
                    raf = null
                }
            } else {
                isGzip = false
                dictzipHeader = null
                raf = openedRaf
            }
        } catch (err: Exception) {
            runCatching { openedRaf.close() }
            throw err
        }
    }

    fun readRange(offset: Long, length: Int): ByteArray {
        if (offset < 0L || length <= 0) return ByteArray(0)
        synchronized(lock) {
            val dz = dictzipHeader
            return when {
                !isGzip -> readPlainRange(offset, length)
                dz != null -> readDictzipRange(dz, offset, length)
                else -> readPlainGzipRange(offset, length)
            }
        }
    }

    private fun readPlainRange(offset: Long, length: Int): ByteArray {
        val handle = raf ?: error("Reader already closed")
        val fileLen = handle.length()
        if (offset >= fileLen) {
            throw IllegalArgumentException("读取偏移越界: offset=$offset, size=$fileLen")
        }
        val safeLen = minOf(length.toLong(), fileLen - offset).toInt()
        val buf = ByteArray(safeLen)
        handle.seek(offset)
        handle.readFully(buf)
        return buf
    }

    private fun readDictzipRange(dz: DictzipHeader, offset: Long, length: Int): ByteArray {
        val handle = raf ?: error("Reader already closed")
        val chunkLen = dz.chunkLength.toLong()
        val firstChunk = (offset / chunkLen).toInt()
        val lastChunk = ((offset + length - 1L) / chunkLen).toInt()
        if (firstChunk < 0 || firstChunk >= dz.chunkCompressedSizes.size) {
            throw IllegalArgumentException("dictzip 分块越界: chunk=$firstChunk")
        }
        val clampedLast = minOf(lastChunk, dz.chunkCompressedSizes.lastIndex)

        val result = ByteArray(length)
        var written = 0

        for (chunkIdx in firstChunk..clampedLast) {
            val compSize = dz.chunkCompressedSizes[chunkIdx]
            val compBytes = ByteArray(compSize)
            handle.seek(dz.chunkOffsets[chunkIdx])
            handle.readFully(compBytes)

            val inflated = inflateRawChunk(compBytes, dz.chunkLength)
            val chunkStartGlobal = chunkIdx.toLong() * chunkLen
            val sliceStart = maxOf(0L, offset - chunkStartGlobal).toInt()
            val sliceEnd = minOf(inflated.size.toLong(), (offset + length) - chunkStartGlobal).toInt()
            if (sliceEnd > sliceStart) {
                val copyLen = minOf(sliceEnd - sliceStart, length - written)
                System.arraycopy(inflated, sliceStart, result, written, copyLen)
                written += copyLen
            }
        }

        return if (written == result.size) result else result.copyOf(written)
    }

    private fun inflateRawChunk(compressed: ByteArray, expectedChunkSize: Int): ByteArray {
        val inflater = Inflater(/* nowrap = */ true)
        try {
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream(maxOf(expectedChunkSize, compressed.size * 2))
            val scratch = ByteArray(4096)
            while (!inflater.finished()) {
                val count = inflater.inflate(scratch)
                if (count > 0) {
                    out.write(scratch, 0, count)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    // dictzip FULL_FLUSH chunks may end cleanly before an EOF deflate block.
                    break
                }
            }
            return out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun readPlainGzipRange(offset: Long, length: Int): ByteArray {
        GZIPInputStream(FileInputStream(file)).use { gzis ->
            var remainingSkip = offset
            val skipBuf = ByteArray(4096)
            while (remainingSkip > 0L) {
                val n = gzis.read(skipBuf, 0, minOf(skipBuf.size.toLong(), remainingSkip).toInt())
                if (n <= 0) break
                remainingSkip -= n
            }
            val result = ByteArray(length)
            var totalRead = 0
            while (totalRead < length) {
                val n = gzis.read(result, totalRead, length - totalRead)
                if (n <= 0) break
                totalRead += n
            }
            return if (totalRead == result.size) result else result.copyOf(totalRead)
        }
    }

    private fun parseDictzipHeader(handle: RandomAccessFile): DictzipHeader? {
        if (handle.length() < 12L) return null
        handle.seek(2L)
        val cm = handle.readUnsignedByte()
        if (cm != GZIP_CM_DEFLATE) return null
        val flg = handle.readUnsignedByte()
        if ((flg and GZIP_FLG_FEXTRA) == 0) return null

        // Skip MTIME(4), XFL(1), OS(1)
        handle.seek(10L)
        val xlen = readU16Le(handle)
        val extraEnd = handle.filePointer + xlen
        if (extraEnd > handle.length()) return null

        var chunkLength = 0
        var chunkCompressedSizes: IntArray? = null

        while (handle.filePointer + 4L <= extraEnd) {
            val si1 = handle.readUnsignedByte()
            val si2 = handle.readUnsignedByte()
            val subLen = readU16Le(handle)
            val subEnd = handle.filePointer + subLen
            if (subEnd > extraEnd) return null

            if (si1 == RA_SI1 && si2 == RA_SI2 && subLen >= 6) {
                val ver = readU16Le(handle)
                val chLen = readU16Le(handle)
                val chCnt = readU16Le(handle)
                if (ver == 1 && chLen > 0 && chCnt > 0 && handle.filePointer + chCnt * 2L <= subEnd) {
                    val sizes = IntArray(chCnt) { readU16Le(handle) }
                    chunkLength = chLen
                    chunkCompressedSizes = sizes
                }
            }
            handle.seek(subEnd)
        }

        val sizes = chunkCompressedSizes ?: return null

        // Skip optional FNAME, FCOMMENT, FHCRC
        if ((flg and GZIP_FLG_FNAME) != 0) skipNullTerminated(handle)
        if ((flg and GZIP_FLG_FCOMMENT) != 0) skipNullTerminated(handle)
        if ((flg and GZIP_FLG_FHCRC) != 0) handle.seek(handle.filePointer + 2L)

        val dataStart = handle.filePointer
        val offsets = LongArray(sizes.size)
        var cursor = dataStart
        for (i in sizes.indices) {
            offsets[i] = cursor
            cursor += sizes[i].toLong()
        }
        return DictzipHeader(
            chunkLength = chunkLength,
            chunkOffsets = offsets,
            chunkCompressedSizes = sizes,
        )
    }

    private fun skipNullTerminated(handle: RandomAccessFile) {
        while (handle.filePointer < handle.length()) {
            if (handle.readUnsignedByte() == 0) return
        }
    }

    private fun readU16Le(handle: RandomAccessFile): Int {
        val lo = handle.readUnsignedByte()
        val hi = handle.readUnsignedByte()
        return lo or (hi shl 8)
    }

    override fun close() {
        synchronized(lock) {
            runCatching { raf?.close() }
        }
    }

    companion object {
        private const val GZIP_ID1 = 0x1F
        private const val GZIP_ID2 = 0x8B
        private const val GZIP_CM_DEFLATE = 8
        private const val GZIP_FLG_FHCRC = 0x02
        private const val GZIP_FLG_FEXTRA = 0x04
        private const val GZIP_FLG_FNAME = 0x08
        private const val GZIP_FLG_FCOMMENT = 0x10
        private const val RA_SI1 = 'R'.code
        private const val RA_SI2 = 'A'.code
    }
}
