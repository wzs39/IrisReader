package com.iris.reader.engine.text.txt

data class TxtCleanOptions(
    val mergeHardLineWraps: Boolean = true,
    val normalizeBlankLines: Boolean = true,
)

object TxtContentCleaner {
    private const val SENTENCE_ENDERS = "。！？…”』」.!?" + "\"" + "：:;；—~"
    private const val DIALOGUE_OPENERS = "“「『\"‘—"

    private val LEADING_NOISE_REGEX = Regex("^[\\s\\u3000\\u00A0\\uFEFF]+")
    private val TRAILING_NOISE_REGEX = Regex("[\\s\\u3000\\u00A0]+$")
    private val LIST_OR_HEADING_PREFIX_REGEX = Regex(
        "^(?:第[零一二三四五六七八九十百千万两〇0-9]+[章回节卷部篇集]|Chapter\\s+\\d+|\\d+[\\.、)]|[-*•·])",
    )

    fun clean(rawText: String, options: TxtCleanOptions = TxtCleanOptions()): String =
        cleanToParagraphs(rawText, options).joinToString("\n\n")

    fun cleanToParagraphs(rawText: String, options: TxtCleanOptions = TxtCleanOptions()): List<String> {
        if (rawText.isEmpty()) return emptyList()

        val rawLines = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')

        val cleanedLines = rawLines.map { line ->
            val hasStrongIndent = line.startsWith("\u3000\u3000") ||
                line.startsWith("\t") ||
                line.startsWith("    ")
            val trimmed = line
                .replace(LEADING_NOISE_REGEX, "")
                .replace(TRAILING_NOISE_REGEX, "")
            ParsedLine(text = trimmed, hadStrongIndent = hasStrongIndent)
        }

        if (!options.mergeHardLineWraps) {
            return if (options.normalizeBlankLines) {
                cleanedLines.mapNotNull { it.text.takeIf(String::isNotEmpty) }
            } else {
                cleanedLines.map { it.text }
            }
        }

        val paragraphs = ArrayList<String>()
        val buffer = StringBuilder()
        var lastLineLength = 0

        fun flushBuffer() {
            if (buffer.isNotEmpty()) {
                paragraphs.add(buffer.toString())
                buffer.setLength(0)
                lastLineLength = 0
            }
        }

        for (i in cleanedLines.indices) {
            val current = cleanedLines[i]
            if (current.text.isEmpty()) {
                flushBuffer()
                if (!options.normalizeBlankLines) {
                    paragraphs.add("")
                }
                continue
            }

            if (buffer.isEmpty()) {
                buffer.append(current.text)
                lastLineLength = current.text.length
                continue
            }

            val prevChar = buffer[buffer.length - 1]
            val nextText = current.text
            val prevEndsSentence = prevChar in SENTENCE_ENDERS
            val nextStartsDialogue = nextText[0] in DIALOGUE_OPENERS
            val nextLooksLikeHeadingOrList = LIST_OR_HEADING_PREFIX_REGEX.containsMatchIn(nextText)
            val looksLikePoetryPair = lastLineLength <= 14 && nextText.length <= 14 && !nextText.contains('，') && !buffer.contains('，')
            val explicitNewParagraph = current.hadStrongIndent && lastLineLength < 28

            val shouldMerge = !prevEndsSentence &&
                !nextStartsDialogue &&
                !nextLooksLikeHeadingOrList &&
                !explicitNewParagraph &&
                !looksLikePoetryPair

            if (shouldMerge) {
                if (needsAsciiSpace(prevChar, nextText[0])) {
                    buffer.append(' ')
                }
                buffer.append(nextText)
                lastLineLength = nextText.length
            } else {
                flushBuffer()
                buffer.append(nextText)
                lastLineLength = nextText.length
            }
        }

        flushBuffer()
        return paragraphs
    }

    private fun needsAsciiSpace(prev: Char, next: Char): Boolean =
        prev.code < 128 && next.code < 128 &&
            (prev.isLetterOrDigit() || prev == ',') &&
            next.isLetterOrDigit()

    private data class ParsedLine(
        val text: String,
        val hadStrongIndent: Boolean,
    )
}
