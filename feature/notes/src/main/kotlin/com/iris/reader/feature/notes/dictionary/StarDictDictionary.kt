package com.iris.reader.feature.notes.dictionary

import com.iris.reader.core.model.DictionaryEntry
import java.io.Closeable
import java.io.File
import java.util.Locale

class StarDictDictionary(
    val ifo: StarDictIfo,
    private val entries: List<StarDictIndexEntry>,
    private val reader: DictzipRandomAccessReader,
) : Closeable {

    val isDictzipRandomAccess: Boolean
        get() = reader.isDictzipRandomAccess

    fun lookupExact(word: String, limit: Int = 5): List<DictionaryEntry> {
        val query = word.trim()
        if (query.isEmpty() || entries.isEmpty() || limit <= 0) return emptyList()
        val queryLower = query.lowercase(Locale.ROOT)

        val firstIdx = findLowerBound(queryLower)
        if (firstIdx >= entries.size) return emptyList()

        val exactMatches = ArrayList<StarDictIndexEntry>()
        val caseInsensitiveMatches = ArrayList<StarDictIndexEntry>()
        var idx = firstIdx
        while (idx < entries.size && entries[idx].word.lowercase(Locale.ROOT) == queryLower) {
            val e = entries[idx]
            if (e.word == query) {
                exactMatches.add(e)
            } else {
                caseInsensitiveMatches.add(e)
            }
            idx++
        }

        val ordered = (exactMatches + caseInsensitiveMatches).take(limit)
        return ordered.mapNotNull { entry ->
            runCatching {
                val raw = reader.readRange(entry.dataOffset, entry.dataSize)
                val (phonetic, definition) = parsePayload(raw, ifo.sameTypeSequence)
                if (definition.isBlank()) {
                    null
                } else {
                    DictionaryEntry(
                        word = entry.word,
                        phonetic = phonetic,
                        definition = definition,
                        dictionaryName = ifo.bookName,
                    )
                }
            }.getOrNull()
        }
    }

    fun suggestPrefix(prefix: String, limit: Int = 5): List<String> {
        val normalized = prefix.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || entries.isEmpty() || limit <= 0) return emptyList()
        val start = findLowerBound(normalized)
        val result = ArrayList<String>(limit)
        var idx = start
        while (idx < entries.size && result.size < limit) {
            val w = entries[idx].word
            if (!w.lowercase(Locale.ROOT).startsWith(normalized)) break
            if (result.lastOrNull() != w) {
                result.add(w)
            }
            idx++
        }
        return result
    }

    private fun findLowerBound(targetLower: String): Int {
        var lo = 0
        var hi = entries.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val midLower = entries[mid].word.lowercase(Locale.ROOT)
            if (midLower < targetLower) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return lo
    }

    override fun close() {
        reader.close()
    }

    companion object {
        private val HTML_BREAK_REGEX = Regex("(?i)<\\s*(?:br\\s*/?|/p|/div|/li|/tr)\\s*>")
        private val TAG_REGEX = Regex("<[^>]+>")
        private val XDXF_TR_REGEX = Regex("(?is)<tr[^>]*>(.*?)</tr>")
        private val XDXF_KEY_REGEX = Regex("(?is)<k[^>]*>.*?</k>")
        private val LEADING_PHONETIC_REGEX = Regex("^\\s*(/[^/\\n]{1,48}/|\\[[^\\]\\n]{1,48}\\])\\s*")
        private val MULTI_BLANK_LINES = Regex("\\n{3,}")
        private val MULTI_SPACES = Regex("[ \\t]{2,}")

        fun open(directory: File): StarDictDictionary {
            if (!directory.isDirectory) {
                throw IllegalArgumentException("词典目录不存在: ${directory.name}")
            }
            val files = directory.listFiles { f -> f.isFile }?.toList().orEmpty()
            val ifoFile = files.firstOrNull { it.extension.equals("ifo", ignoreCase = true) }
                ?: throw IllegalArgumentException("词典目录缺少 .ifo 文件")
            val idxFile = files.firstOrNull { it.extension.equals("idx", ignoreCase = true) }
                ?: throw IllegalArgumentException("词典目录缺少 .idx 文件")
            val dictFile = files.firstOrNull { it.name.endsWith(".dict.dz", ignoreCase = true) }
                ?: files.firstOrNull { it.extension.equals("dict", ignoreCase = true) }
                ?: throw IllegalArgumentException("词典目录缺少 .dict 或 .dict.dz 文件")

            val ifo = StarDictIfoParser.parse(ifoFile)
            val entries = StarDictIndexReader.parse(idxFile, ifo)
            val reader = DictzipRandomAccessReader(dictFile)
            return StarDictDictionary(ifo = ifo, entries = entries, reader = reader)
        }

        internal fun parsePayload(rawBytes: ByteArray, sameTypeSequence: String): Pair<String?, String> {
            if (rawBytes.isEmpty()) return null to ""
            if (sameTypeSequence.isBlank()) {
                val (type, contentBytes) = parseTypedBlock(rawBytes)
                return formatField(type, contentBytes)
            }

            var cursor = 0
            var phonetic: String? = null
            val definitions = ArrayList<String>()

            for (i in sameTypeSequence.indices) {
                if (cursor >= rawBytes.size) break
                val typeChar = sameTypeSequence[i]
                val isLast = i == sameTypeSequence.lastIndex
                val segmentBytes: ByteArray
                if (isLast) {
                    segmentBytes = rawBytes.copyOfRange(cursor, rawBytes.size)
                    cursor = rawBytes.size
                } else if (typeChar.isLowerCase()) {
                    var nullPos = cursor
                    while (nullPos < rawBytes.size && rawBytes[nullPos] != 0.toByte()) nullPos++
                    segmentBytes = rawBytes.copyOfRange(cursor, nullPos)
                    cursor = if (nullPos < rawBytes.size) nullPos + 1 else rawBytes.size
                } else {
                    if (cursor + 4 > rawBytes.size) break
                    val len = ((rawBytes[cursor].toInt() and 0xFF) shl 24) or
                        ((rawBytes[cursor + 1].toInt() and 0xFF) shl 16) or
                        ((rawBytes[cursor + 2].toInt() and 0xFF) shl 8) or
                        (rawBytes[cursor + 3].toInt() and 0xFF)
                    cursor += 4
                    val end = minOf(rawBytes.size, cursor + len.coerceAtLeast(0))
                    segmentBytes = rawBytes.copyOfRange(cursor, end)
                    cursor = end
                }

                val (segPhonetic, segDef) = formatField(typeChar.lowercaseChar(), segmentBytes)
                if (phonetic == null && !segPhonetic.isNullOrBlank()) {
                    phonetic = segPhonetic
                }
                if (segDef.isNotBlank()) {
                    definitions.add(segDef)
                }
            }

            val merged = definitions.joinToString("\n").trim()
            return if (phonetic == null) {
                extractLeadingPhonetic(merged)
            } else {
                phonetic to merged
            }
        }

        private fun parseTypedBlock(rawBytes: ByteArray): Pair<Char, ByteArray> {
            val type = rawBytes[0].toInt().toChar().lowercaseChar()
            return if (type in setOf('m', 'l', 'g', 'h', 'x', 't')) {
                type to rawBytes.copyOfRange(1, rawBytes.size)
            } else {
                'm' to rawBytes
            }
        }

        private fun formatField(type: Char, bytes: ByteArray): Pair<String?, String> {
            val text = String(bytes, Charsets.UTF_8).trimEnd('\u0000').trim()
            if (text.isEmpty()) return null to ""
            return when (type) {
                't' -> normalizePhonetic(text) to ""
                'h' -> extractLeadingPhonetic(cleanHtml(text))
                'x' -> cleanXdxf(text)
                else -> extractLeadingPhonetic(normalizeWhitespace(text))
            }
        }

        private fun cleanHtml(raw: String): String {
            val withBreaks = raw.replace(HTML_BREAK_REGEX, "\n")
            val stripped = withBreaks.replace(TAG_REGEX, "")
            return normalizeWhitespace(decodeHtmlEntities(stripped))
        }

        private fun cleanXdxf(raw: String): Pair<String?, String> {
            val trMatch = XDXF_TR_REGEX.find(raw)
            val phonetic = trMatch?.groupValues?.getOrNull(1)
                ?.replace(TAG_REGEX, "")
                ?.let { decodeHtmlEntities(it).trim() }
                ?.takeIf { it.isNotEmpty() }
                ?.let { normalizePhonetic(it) }

            val withoutHeader = raw
                .replace(XDXF_KEY_REGEX, "")
                .replace(XDXF_TR_REGEX, "")
                .replace(HTML_BREAK_REGEX, "\n")
                .replace(TAG_REGEX, "")
            val body = normalizeWhitespace(decodeHtmlEntities(withoutHeader))
            return if (phonetic != null) {
                phonetic to body
            } else {
                extractLeadingPhonetic(body)
            }
        }

        private fun extractLeadingPhonetic(text: String): Pair<String?, String> {
            val match = LEADING_PHONETIC_REGEX.find(text) ?: return null to text
            val rawPhonetic = match.groupValues[1].trim()
            val remainder = text.substring(match.range.last + 1).trim()
            return if (remainder.isEmpty()) {
                rawPhonetic to text
            } else {
                rawPhonetic to remainder
            }
        }

        private fun normalizePhonetic(raw: String): String {
            val t = raw.trim()
            return if ((t.startsWith("/") && t.endsWith("/")) || (t.startsWith("[") && t.endsWith("]"))) {
                t
            } else {
                "/$t/"
            }
        }

        private fun decodeHtmlEntities(raw: String): String = raw
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")

        private fun normalizeWhitespace(raw: String): String = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lineSequence()
            .map { it.replace(MULTI_SPACES, " ").trim() }
            .joinToString("\n")
            .replace(MULTI_BLANK_LINES, "\n\n")
            .trim()
    }
}
