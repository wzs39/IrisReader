package com.iris.reader.feature.notes.dictionary

import java.io.File
import java.util.Locale

data class StarDictIndexEntry(
    val word: String,
    val dataOffset: Long,
    val dataSize: Int,
)

object StarDictIndexReader {

    /**
     * StarDict canonical comparison: ASCII case-insensitive primary order,
     * falling back to unsigned UTF-8 byte comparison on tie.
     */
    fun stardictCompare(a: String, b: String): Int {
        val lowerCmp = asciiLowercase(a).compareTo(asciiLowercase(b))
        if (lowerCmp != 0) return lowerCmp
        return compareUnsignedUtf8(a, b)
    }

    fun parse(file: File, ifo: StarDictIfo): List<StarDictIndexEntry> {
        if (!file.isFile) {
            throw IllegalArgumentException("StarDict .idx 文件不存在: ${file.name}")
        }
        val bytes = file.readBytes()
        if (ifo.idxFileSize > 0L && bytes.size.toLong() != ifo.idxFileSize) {
            throw IllegalArgumentException(
                ".idx 文件大小不匹配: 实际 ${bytes.size} 字节，.ifo 声明 ${ifo.idxFileSize} 字节",
            )
        }
        return parse(
            idxBytes = bytes,
            idxOffsetBits = ifo.idxOffsetBits,
            expectedWordCount = ifo.wordCount,
        )
    }

    fun parse(
        idxBytes: ByteArray,
        idxOffsetBits: Int,
        expectedWordCount: Int? = null,
    ): List<StarDictIndexEntry> {
        if (idxOffsetBits != 32 && idxOffsetBits != 64) {
            throw IllegalArgumentException("不支持的 idxOffsetBits: $idxOffsetBits")
        }
        val offsetByteWidth = idxOffsetBits / 8
        val entries = ArrayList<StarDictIndexEntry>(expectedWordCount ?: 64)
        var cursor = 0
        var alreadySorted = true
        var prevWord: String? = null

        while (cursor < idxBytes.size) {
            val nullIdx = findNullByte(idxBytes, cursor)
            if (nullIdx == -1) {
                throw IllegalArgumentException(".idx 索引损坏：词头缺少 \\0 结束符")
            }
            val word = String(idxBytes, cursor, nullIdx - cursor, Charsets.UTF_8)
            val metaStart = nullIdx + 1
            val metaEnd = metaStart + offsetByteWidth + 4
            if (metaEnd > idxBytes.size) {
                throw IllegalArgumentException(".idx 索引损坏：词条 '$word' 的偏移/长度字段被截断")
            }

            val dataOffset = if (offsetByteWidth == 4) {
                readU32Be(idxBytes, metaStart)
            } else {
                readI64Be(idxBytes, metaStart)
            }
            val dataSizeLong = readU32Be(idxBytes, metaStart + offsetByteWidth)
            if (dataOffset < 0L || dataSizeLong <= 0L || dataSizeLong > Int.MAX_VALUE) {
                throw IllegalArgumentException(".idx 索引损坏：词条 '$word' 的偏移或长度非法")
            }

            if (prevWord != null && stardictCompare(prevWord, word) > 0) {
                alreadySorted = false
            }
            prevWord = word

            entries.add(StarDictIndexEntry(word = word, dataOffset = dataOffset, dataSize = dataSizeLong.toInt()))
            cursor = metaEnd
        }

        if (expectedWordCount != null && entries.size != expectedWordCount) {
            throw IllegalArgumentException(
                ".idx 词条数不匹配: 实际 ${entries.size}，.ifo 声明 $expectedWordCount",
            )
        }

        if (!alreadySorted) {
            entries.sortWith { a, b -> stardictCompare(a.word, b.word) }
        }
        return entries
    }

    internal fun asciiLowercase(s: String): String = s.lowercase(Locale.ROOT)

    private fun findNullByte(bytes: ByteArray, start: Int): Int {
        for (i in start until bytes.size) {
            if (bytes[i] == 0.toByte()) return i
        }
        return -1
    }

    private fun readU32Be(bytes: ByteArray, pos: Int): Long =
        ((bytes[pos].toLong() and 0xFFL) shl 24) or
            ((bytes[pos + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[pos + 2].toLong() and 0xFFL) shl 8) or
            (bytes[pos + 3].toLong() and 0xFFL)

    private fun readI64Be(bytes: ByteArray, pos: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (bytes[pos + i].toLong() and 0xFFL)
        }
        return result
    }

    private fun compareUnsignedUtf8(a: String, b: String): Int {
        val ba = a.toByteArray(Charsets.UTF_8)
        val bb = b.toByteArray(Charsets.UTF_8)
        val len = minOf(ba.size, bb.size)
        for (i in 0 until len) {
            val diff = (ba[i].toInt() and 0xFF) - (bb[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return ba.size - bb.size
    }
}
