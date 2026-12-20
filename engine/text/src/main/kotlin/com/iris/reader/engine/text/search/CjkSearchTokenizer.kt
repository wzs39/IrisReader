package com.iris.reader.engine.text.search

data class SnippetMatch(
    val charOffset: Int,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchEndInSnippet: Int,
)

object CjkSearchTokenizer {
    private val FTS_RESERVED_OPERATORS = setOf("AND", "OR", "NOT", "NEAR")

    fun tokenizeForIndex(rawText: String): String {
        if (rawText.isBlank()) return ""
        val tokens = ArrayList<String>()
        val len = rawText.length
        var i = 0
        while (i < len) {
            val ch = rawText[i]
            when {
                isCjkChar(ch) -> {
                    val start = i
                    while (i < len && isCjkChar(rawText[i])) {
                        i++
                    }
                    emitCjkRun(rawText, start, i, tokens)
                }
                isAsciiWordChar(ch) -> {
                    val start = i
                    while (i < len && isAsciiWordChar(rawText[i])) {
                        i++
                    }
                    tokens.add(rawText.substring(start, i).lowercase())
                }
                else -> i++
            }
        }
        return tokens.joinToString(" ")
    }

    /**
     * Converts raw user input into a safe SQLite FTS4 MATCH expression.
     * Strips all special operators and quotes tokens so arbitrary input cannot cause SQL syntax errors.
     */
    fun buildFtsQuery(rawQuery: String): String? {
        if (rawQuery.isBlank()) return null
        val terms = ArrayList<String>()
        val len = rawQuery.length
        var i = 0
        while (i < len) {
            val ch = rawQuery[i]
            when {
                isCjkChar(ch) -> {
                    val start = i
                    while (i < len && isCjkChar(rawQuery[i])) {
                        i++
                    }
                    val runLen = i - start
                    if (runLen == 1) {
                        val single = rawQuery.substring(start, i)
                        terms.add("\"$single\"*")
                    } else {
                        for (j in start until i - 1) {
                            val bigram = rawQuery.substring(j, j + 2)
                            terms.add("\"$bigram\"")
                        }
                    }
                }
                isAsciiWordChar(ch) -> {
                    val start = i
                    while (i < len && isAsciiWordChar(rawQuery[i])) {
                        i++
                    }
                    val word = rawQuery.substring(start, i)
                    val lower = word.lowercase()
                    if (word.uppercase() in FTS_RESERVED_OPERATORS) {
                        terms.add("\"$lower\"")
                    } else {
                        terms.add("\"$lower\"")
                    }
                }
                else -> i++
            }
        }
        if (terms.isEmpty()) return null
        return terms.distinct().joinToString(" ")
    }

    fun extractSnippet(
        plainText: String,
        rawQuery: String,
        radiusChars: Int = 36,
    ): SnippetMatch? {
        val needle = rawQuery.trim()
        if (plainText.isEmpty() || needle.isEmpty()) return null

        val matchIdx = plainText.indexOf(needle, ignoreCase = true)
        val (resolvedIdx, resolvedLen) = if (matchIdx >= 0) {
            matchIdx to needle.length
        } else {
            val firstWord = extractFirstSearchableWord(needle) ?: return null
            val fallbackIdx = plainText.indexOf(firstWord, ignoreCase = true)
            if (fallbackIdx < 0) return null
            fallbackIdx to firstWord.length
        }

        val start = (resolvedIdx - radiusChars).coerceAtLeast(0)
        val end = (resolvedIdx + resolvedLen + radiusChars).coerceAtMost(plainText.length)

        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < plainText.length) "…" else ""
        val rawSlice = plainText.substring(start, end)
            .replace('\n', ' ')
            .replace('\r', ' ')
        val snippet = "$prefix$rawSlice$suffix"
        val matchStart = prefix.length + (resolvedIdx - start)
        val matchEnd = (matchStart + resolvedLen).coerceAtMost(snippet.length)

        return SnippetMatch(
            charOffset = resolvedIdx,
            snippet = snippet,
            matchStartInSnippet = matchStart,
            matchEndInSnippet = matchEnd,
        )
    }

    private fun emitCjkRun(text: String, start: Int, end: Int, out: MutableList<String>) {
        val runLen = end - start
        if (runLen == 1) {
            out.add(text.substring(start, end))
            return
        }
        for (j in start until end - 1) {
            out.add(text.substring(j, j + 2))
        }
        // Emit trailing single CJK char so single-character prefix queries match the end of a run.
        out.add(text.substring(end - 1, end))
    }

    private fun extractFirstSearchableWord(rawQuery: String): String? {
        val sb = StringBuilder()
        for (ch in rawQuery) {
            if (isCjkChar(ch) || isAsciiWordChar(ch)) {
                sb.append(ch)
            } else if (sb.isNotEmpty()) {
                return sb.toString()
            }
        }
        return sb.toString().takeIf { it.isNotEmpty() }
    }

    private fun isCjkChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x4E00..0x9FFF ||
            code in 0x3400..0x4DBF ||
            code in 0xF900..0xFAFF ||
            code in 0x3040..0x30FF ||
            code in 0xAC00..0xD7AF
    }

    private fun isAsciiWordChar(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_'
}
