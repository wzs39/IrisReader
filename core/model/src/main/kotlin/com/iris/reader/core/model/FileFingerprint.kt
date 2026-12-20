package com.iris.reader.core.model

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest

object FileFingerprint {
    const val SAMPLE_CHUNK_BYTES: Int = 64 * 1024

    fun compute(file: File): String {
        RandomAccessFile(file, "r").use { raf ->
            val totalSize = raf.length()
            val headLen = minOf(SAMPLE_CHUNK_BYTES.toLong(), totalSize).toInt()
            val headBytes = ByteArray(headLen)
            if (headLen > 0) {
                raf.seek(0L)
                raf.readFully(headBytes)
            }

            val tailBytes = if (totalSize > SAMPLE_CHUNK_BYTES) {
                val tailStart = maxOf(SAMPLE_CHUNK_BYTES.toLong(), totalSize - SAMPLE_CHUNK_BYTES)
                val tailLen = (totalSize - tailStart).toInt()
                val buf = ByteArray(tailLen)
                raf.seek(tailStart)
                raf.readFully(buf)
                buf
            } else {
                ByteArray(0)
            }

            return compute(headBytes = headBytes, tailBytes = tailBytes, totalSize = totalSize)
        }
    }

    fun compute(headBytes: ByteArray, tailBytes: ByteArray, totalSize: Long): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(headBytes)
        digest.update(tailBytes)
        val sizeBytes = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(totalSize).array()
        digest.update(sizeBytes)
        return digest.digest().toHexString()
    }

    private fun ByteArray.toHexString(): String = buildString(size * 2) {
        for (b in this@toHexString) {
            val v = b.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
