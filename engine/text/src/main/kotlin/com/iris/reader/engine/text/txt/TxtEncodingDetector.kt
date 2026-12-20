package com.iris.reader.engine.text.txt

import java.io.File
import java.io.FileInputStream
import java.nio.charset.Charset

data class DetectedEncoding(
    val charset: Charset,
    val charsetName: String,
    val bomLength: Int,
    val isManualOverride: Boolean = false,
)

object TxtEncodingDetector {
    const val SAMPLE_SIZE_BYTES: Int = 64 * 1024

    private val UTF8: Charset = Charsets.UTF_8
    private val UTF16_LE: Charset = Charsets.UTF_16LE
    private val UTF16_BE: Charset = Charsets.UTF_16BE
    private val GB18030: Charset = Charset.forName("GB18030")

    fun supportedCharsets(): List<String> = listOf(
        "UTF-8",
        "GB18030",
        "GBK",
        "UTF-16LE",
        "UTF-16BE",
        "Big5",
    )

    fun detect(file: File, manualCharsetName: String? = null): DetectedEncoding {
        val sample = readSample(file, SAMPLE_SIZE_BYTES)
        return detect(sample = sample, manualCharsetName = manualCharsetName)
    }

    fun detect(sample: ByteArray, manualCharsetName: String? = null): DetectedEncoding {
        val bomInfo = detectBom(sample)

        if (!manualCharsetName.isNullOrBlank()) {
            val resolved = resolveCharset(manualCharsetName)
            val matchingBomLen = if (bomInfo != null && bomInfo.charsetName.equals(resolved.name(), ignoreCase = true)) {
                bomInfo.bomLength
            } else {
                0
            }
            return DetectedEncoding(
                charset = resolved,
                charsetName = normalizeName(resolved.name()),
                bomLength = matchingBomLen,
                isManualOverride = true,
            )
        }

        if (bomInfo != null) {
            return bomInfo
        }

        if (sample.isEmpty() || isValidUtf8(sample, allowTrailingIncomplete = sample.size >= SAMPLE_SIZE_BYTES)) {
            return DetectedEncoding(
                charset = UTF8,
                charsetName = "UTF-8",
                bomLength = 0,
            )
        }

        return DetectedEncoding(
            charset = GB18030,
            charsetName = "GB18030",
            bomLength = 0,
        )
    }

    private fun detectBom(bytes: ByteArray): DetectedEncoding? = when {
        bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF -> DetectedEncoding(
            charset = UTF8,
            charsetName = "UTF-8",
            bomLength = 3,
        )

        bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xFE -> DetectedEncoding(
            charset = UTF16_LE,
            charsetName = "UTF-16LE",
            bomLength = 2,
        )

        bytes.size >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFE &&
            (bytes[1].toInt() and 0xFF) == 0xFF -> DetectedEncoding(
            charset = UTF16_BE,
            charsetName = "UTF-16BE",
            bomLength = 2,
        )

        else -> null
    }

    /**
     * Strict UTF-8 multi-byte sequence validator.
     * Tolerates up to 3 incomplete trailing bytes only when the sample was truncated at buffer size.
     */
    fun isValidUtf8(bytes: ByteArray, allowTrailingIncomplete: Boolean): Boolean {
        var i = 0
        val len = bytes.size
        while (i < len) {
            val b0 = bytes[i].toInt() and 0xFF
            if (b0 <= 0x7F) {
                i++
                continue
            }

            val expectedCont: Int
            val minCodePoint: Int
            var codePoint: Int

            when {
                b0 in 0xC2..0xDF -> {
                    expectedCont = 1
                    minCodePoint = 0x80
                    codePoint = b0 and 0x1F
                }
                b0 in 0xE0..0xEF -> {
                    expectedCont = 2
                    minCodePoint = 0x800
                    codePoint = b0 and 0x0F
                }
                b0 in 0xF0..0xF4 -> {
                    expectedCont = 3
                    minCodePoint = 0x10000
                    codePoint = b0 and 0x07
                }
                else -> return false
            }

            if (i + expectedCont >= len) {
                if (!allowTrailingIncomplete) return false
                for (j in i + 1 until len) {
                    if ((bytes[j].toInt() and 0xC0) != 0x80) return false
                }
                return true
            }

            for (k in 1..expectedCont) {
                val bk = bytes[i + k].toInt() and 0xFF
                if ((bk and 0xC0) != 0x80) return false
                codePoint = (codePoint shl 6) or (bk and 0x3F)
            }

            if (codePoint < minCodePoint || codePoint > 0x10FFFF) return false
            if (codePoint in 0xD800..0xDFFF) return false
            i += expectedCont + 1
        }
        return true
    }

    private fun resolveCharset(name: String): Charset {
        val cleaned = name.trim()
        return when {
            cleaned.equals("UTF-8-BOM", ignoreCase = true) -> UTF8
            cleaned.equals("GBK", ignoreCase = true) -> Charset.forName("GBK")
            cleaned.equals("GB2312", ignoreCase = true) -> Charset.forName("GB18030")
            else -> runCatching { Charset.forName(cleaned) }.getOrDefault(UTF8)
        }
    }

    private fun normalizeName(raw: String): String = when (raw.uppercase()) {
        "UTF-8", "UTF8" -> "UTF-8"
        "UTF-16LE" -> "UTF-16LE"
        "UTF-16BE" -> "UTF-16BE"
        "GB18030" -> "GB18030"
        "GBK" -> "GBK"
        else -> raw
    }

    private fun readSample(file: File, maxBytes: Int): ByteArray {
        val toRead = minOf(file.length(), maxBytes.toLong()).toInt()
        if (toRead <= 0) return ByteArray(0)
        val buf = ByteArray(toRead)
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < toRead) {
                val n = input.read(buf, offset, toRead - offset)
                if (n <= 0) break
                offset += n
            }
            return if (offset == toRead) buf else buf.copyOf(offset)
        }
    }
}
