package com.iris.reader.engine.text.txt

import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset

@Serializable
data class TxtChapterIndex(
    val index: Int,
    val title: String,
    val startByteOffset: Long,
    val endByteOffset: Long,
)

object TxtChapterIndexer {
    const val DEFAULT_FALLBACK_CHUNK_BYTES: Int = 24 * 1024
    private const val STREAM_BUFFER_BYTES: Int = 32 * 1024
    private const val MAX_HEADING_CHARS: Int = 80
    private const val MAX_HEADING_LINE_BYTES: Int = 512

    private val CHAPTER_HEADING_REGEX = Regex(
        pattern = "^\\s*(?:第[零一二三四五六七八九十百千万两〇0-9]+[章回节卷部篇集](?:\\s+.*|[:：].*|$)|" +
            "(?:序章|序言|前言|引子|楔子|尾声|番外|后记)(?:\\s+.*|[:：].*|$)|" +
            "(?:Chapter|CHAPTER|Ch\\.)\\s+\\d+(?:\\s+.*|[:：.].*|$)|" +
            "(?:Prologue|Epilogue|PROLOGUE|EPILOGUE)(?:\\s+.*|[:：].*|$))",
    )

    fun indexChapters(
        file: File,
        charset: Charset,
        bomLength: Int = 0,
        fallbackChunkBytes: Int = DEFAULT_FALLBACK_CHUNK_BYTES,
    ): List<TxtChapterIndex> {
        val totalLength = file.length()
        val dataStart = bomLength.toLong().coerceIn(0L, totalLength)
        if (totalLength <= dataStart) {
            return emptyList()
        }

        val isUtf16Le = charset.name().equals("UTF-16LE", ignoreCase = true)
        val isUtf16Be = charset.name().equals("UTF-16BE", ignoreCase = true)
        val isUtf16 = isUtf16Le || isUtf16Be

        val rawHeadings = scanHeadings(
            file = file,
            dataStart = dataStart,
            totalLength = totalLength,
            charset = charset,
            isUtf16Le = isUtf16Le,
            isUtf16Be = isUtf16Be,
        )

        if (rawHeadings.isNotEmpty()) {
            val out = ArrayList<TxtChapterIndex>(rawHeadings.size + 1)
            val firstHeading = rawHeadings.first()
            if (firstHeading.offset > dataStart) {
                val prefacePreview = readBytesSlice(file, dataStart, minOf(firstHeading.offset, dataStart + 4096))
                    .toString(charset)
                    .trim()
                if (prefacePreview.isNotEmpty()) {
                    out.add(
                        TxtChapterIndex(
                            index = out.size,
                            title = "序章",
                            startByteOffset = dataStart,
                            endByteOffset = firstHeading.offset,
                        ),
                    )
                }
            }
            for (i in rawHeadings.indices) {
                val start = rawHeadings[i].offset
                val end = if (i + 1 < rawHeadings.size) rawHeadings[i + 1].offset else totalLength
                if (end > start) {
                    out.add(
                        TxtChapterIndex(
                            index = out.size,
                            title = rawHeadings[i].title,
                            startByteOffset = start,
                            endByteOffset = end,
                        ),
                    )
                }
            }
            if (out.isNotEmpty()) return out
        }

        return splitWithoutHeadings(
            file = file,
            dataStart = dataStart,
            totalLength = totalLength,
            charset = charset,
            isUtf16 = isUtf16,
            isUtf16Le = isUtf16Le,
            chunkBytes = fallbackChunkBytes.coerceAtLeast(1024),
        )
    }

    fun readChapter(
        file: File,
        chapter: TxtChapterIndex,
        charset: Charset,
    ): String {
        val bytes = readBytesSlice(file, chapter.startByteOffset, chapter.endByteOffset)
        return String(bytes, charset).removePrefix("\uFEFF")
    }

    private data class HeadingHit(val offset: Long, val title: String)

    private fun scanHeadings(
        file: File,
        dataStart: Long,
        totalLength: Long,
        charset: Charset,
        isUtf16Le: Boolean,
        isUtf16Be: Boolean,
    ): List<HeadingHit> {
        val hits = ArrayList<HeadingHit>()
        val lineBuf = ByteArrayOutputStream(128)
        var lineOverflow = false
        var lineStart = dataStart
        var filePos = dataStart

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(dataStart)
            val buffer = ByteArray(STREAM_BUFFER_BYTES)

            if (isUtf16Le || isUtf16Be) {
                var carry = -1
                while (filePos < totalLength) {
                    val toRead = minOf(buffer.size.toLong(), totalLength - filePos).toInt()
                    val n = raf.read(buffer, 0, toRead)
                    if (n <= 0) break

                    var idx = 0
                    while (idx < n) {
                        val b = buffer[idx].toInt() and 0xFF
                        if (carry < 0) {
                            carry = b
                            idx++
                            continue
                        }
                        val b1 = carry
                        val b2 = b
                        carry = -1
                        val charEndPos = filePos + idx + 1
                        val codeUnit = if (isUtf16Le) (b1 or (b2 shl 8)) else ((b1 shl 8) or b2)
                        if (codeUnit == '\n'.code) {
                            if (!lineOverflow && lineBuf.size() > 0) {
                                maybeAddHeading(lineBuf.toByteArray(), charset, lineStart, hits)
                            }
                            lineBuf.reset()
                            lineOverflow = false
                            lineStart = charEndPos
                        } else if (codeUnit != '\r'.code && !lineOverflow) {
                            if (lineBuf.size() + 2 <= MAX_HEADING_LINE_BYTES) {
                                lineBuf.write(b1)
                                lineBuf.write(b2)
                            } else {
                                lineOverflow = true
                            }
                        }
                        idx++
                    }
                    filePos += n
                }
            } else {
                while (filePos < totalLength) {
                    val toRead = minOf(buffer.size.toLong(), totalLength - filePos).toInt()
                    val n = raf.read(buffer, 0, toRead)
                    if (n <= 0) break

                    var i = 0
                    while (i < n) {
                        val b = buffer[i]
                        if (b == '\n'.code.toByte()) {
                            if (!lineOverflow && lineBuf.size() > 0) {
                                maybeAddHeading(lineBuf.toByteArray(), charset, lineStart, hits)
                            }
                            lineBuf.reset()
                            lineOverflow = false
                            lineStart = filePos + i + 1
                        } else if (b != '\r'.code.toByte() && !lineOverflow) {
                            if (lineBuf.size() < MAX_HEADING_LINE_BYTES) {
                                lineBuf.write(b.toInt() and 0xFF)
                            } else {
                                lineOverflow = true
                            }
                        }
                        i++
                    }
                    filePos += n
                }
            }

            if (!lineOverflow && lineBuf.size() > 0) {
                maybeAddHeading(lineBuf.toByteArray(), charset, lineStart, hits)
            }
        }
        return hits
    }

    private fun maybeAddHeading(
        lineBytes: ByteArray,
        charset: Charset,
        offset: Long,
        out: MutableList<HeadingHit>,
    ) {
        val text = String(lineBytes, charset).trim().removePrefix("\uFEFF")
        if (text.isEmpty() || text.length > MAX_HEADING_CHARS) return
        if (CHAPTER_HEADING_REGEX.matches(text)) {
            out.add(HeadingHit(offset = offset, title = text.take(60)))
        }
    }

    private fun splitWithoutHeadings(
        file: File,
        dataStart: Long,
        totalLength: Long,
        charset: Charset,
        isUtf16: Boolean,
        isUtf16Le: Boolean,
        chunkBytes: Int,
    ): List<TxtChapterIndex> {
        val result = ArrayList<TxtChapterIndex>()
        var start = dataStart
        var idx = 1

        RandomAccessFile(file, "r").use { raf ->
            while (start < totalLength) {
                val targetEnd = minOf(totalLength, start + chunkBytes)
                val safeEnd = if (targetEnd >= totalLength) {
                    totalLength
                } else {
                    findSafeBoundary(raf, start, targetEnd, totalLength, charset, isUtf16, isUtf16Le)
                }
                val finalEnd = if (safeEnd <= start) totalLength else safeEnd
                result.add(
                    TxtChapterIndex(
                        index = result.size,
                        title = "第 $idx 节",
                        startByteOffset = start,
                        endByteOffset = finalEnd,
                    ),
                )
                start = finalEnd
                idx++
            }
        }
        return result
    }

    private fun findSafeBoundary(
        raf: RandomAccessFile,
        start: Long,
        targetEnd: Long,
        totalLength: Long,
        charset: Charset,
        isUtf16: Boolean,
        isUtf16Le: Boolean,
    ): Long {
        val searchWindow = minOf(4096L, targetEnd - start)
        val windowStart = targetEnd - searchWindow
        val buf = ByteArray(searchWindow.toInt())
        raf.seek(windowStart)
        raf.readFully(buf)

        if (isUtf16) {
            // Search backwards for 2-byte aligned newline
            var pos = buf.size - 2
            if ((windowStart + pos - start) % 2L != 0L) pos--
            while (pos >= 0) {
                val b1 = buf[pos].toInt() and 0xFF
                val b2 = buf[pos + 1].toInt() and 0xFF
                val cu = if (isUtf16Le) (b1 or (b2 shl 8)) else ((b1 shl 8) or b2)
                if (cu == '\n'.code) {
                    return windowStart + pos + 2
                }
                pos -= 2
            }
            // No newline: snap to 2-byte code-unit boundary (and avoid splitting surrogate pair)
            var aligned = targetEnd
            if ((aligned - start) % 2L != 0L) aligned--
            if (aligned >= start + 2) {
                raf.seek(aligned - 2)
                val b1 = raf.readUnsignedByte()
                val b2 = raf.readUnsignedByte()
                val cu = if (isUtf16Le) (b1 or (b2 shl 8)) else ((b1 shl 8) or b2)
                if (cu in 0xD800..0xDBFF && aligned - 2 > start) {
                    aligned -= 2
                }
            }
            return aligned.coerceIn(start + 2, totalLength)
        }

        // Single-byte newline charsets (UTF-8 / GB18030 / GBK / Big5)
        for (i in buf.lastIndex downTo 0) {
            if (buf[i] == '\n'.code.toByte()) {
                return windowStart + i + 1
            }
        }

        // Zero-newline fallback: align strictly to a valid multi-byte character boundary
        if (charset.name().equals("UTF-8", ignoreCase = true)) {
            var pos = targetEnd
            while (pos > start && pos < totalLength) {
                raf.seek(pos)
                val byteVal = raf.readUnsignedByte()
                if ((byteVal and 0xC0) != 0x80) {
                    return pos
                }
                pos--
            }
        }

        // GB18030 / GBK / Big5 safe walk back over trailing non-ASCII bytes
        val backLen = minOf(64L, targetEnd - start).toInt()
        val tail = ByteArray(backLen)
        raf.seek(targetEnd - backLen)
        raf.readFully(tail)
        for (i in tail.lastIndex downTo 0) {
            val v = tail[i].toInt() and 0xFF
            if (v <= 0x7F) {
                return targetEnd - backLen + i + 1
            }
        }
        return alignByDecoding(tail, charset, targetEnd - backLen, start, totalLength)
    }

    private fun alignByDecoding(
        window: ByteArray,
        charset: Charset,
        windowStart: Long,
        minOffset: Long,
        totalLength: Long,
    ): Long {
        val decoder = charset.newDecoder()
            .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
            .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        for (trim in 0 until minOf(4, window.size)) {
            val sliceLen = window.size - trim
            val candidate = runCatching {
                decoder.reset()
                decoder.decode(java.nio.ByteBuffer.wrap(window, 0, sliceLen))
            }
            if (candidate.isSuccess) {
                return (windowStart + sliceLen).coerceIn(minOffset + 1, totalLength)
            }
        }
        return (windowStart + window.size).coerceIn(minOffset + 1, totalLength)
    }

    private fun readBytesSlice(file: File, start: Long, end: Long): ByteArray {
        val fileLen = file.length()
        val safeStart = start.coerceIn(0L, fileLen)
        val safeEnd = end.coerceIn(safeStart, fileLen)
        val length = (safeEnd - safeStart).toInt()
        if (length <= 0) return ByteArray(0)

        val buf = ByteArray(length)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(safeStart)
            raf.readFully(buf)
        }
        return buf
    }
}
