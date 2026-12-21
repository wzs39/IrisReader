package com.iris.reader.engine.text.markdown

data class YamlFrontmatter(
    val title: String? = null,
    val author: String? = null,
    val tags: List<String> = emptyList(),
    val category: String? = null,
    val slug: String? = null,
    val extra: Map<String, String> = emptyMap(),
)

data class FrontmatterParseResult(
    val frontmatter: YamlFrontmatter?,
    val body: String,
)

object YamlFrontmatterParser {

    fun parse(raw: String): FrontmatterParseResult {
        val withoutBom = raw.removePrefix("\uFEFF")
        val openingMatch = OPENING_DELIMITER.find(withoutBom)
            ?: return FrontmatterParseResult(frontmatter = null, body = withoutBom)

        val contentStart = openingMatch.range.last + 1
        val remainder = withoutBom.substring(contentStart)
        val closingMatch = CLOSING_DELIMITER.find(remainder)
            ?: return FrontmatterParseResult(frontmatter = null, body = withoutBom)

        val yamlBlock = remainder.substring(0, closingMatch.range.first)
        val body = remainder.substring(closingMatch.range.last + 1).trimStart('\r', '\n')

        val fields = LinkedHashMap<String, String>()
        val tags = ArrayList<String>()
        var readingTagsList = false

        for (rawLine in yamlBlock.split('\n')) {
            val line = rawLine.trimEnd('\r')
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue

            if (readingTagsList && trimmed.startsWith("-")) {
                val item = unquote(trimmed.removePrefix("-").trim())
                if (item.isNotEmpty()) tags.add(item)
                continue
            }

            val colonIdx = trimmed.indexOf(':')
            if (colonIdx <= 0) {
                readingTagsList = false
                continue
            }

            val key = trimmed.substring(0, colonIdx).trim().lowercase()
            val rawValue = trimmed.substring(colonIdx + 1).trim()
            readingTagsList = false

            if (key == "tags") {
                if (rawValue.isEmpty()) {
                    readingTagsList = true
                } else if (rawValue.startsWith("[") && rawValue.endsWith("]")) {
                    val inner = rawValue.substring(1, rawValue.length - 1)
                    inner.split(',')
                        .map { unquote(it.trim()) }
                        .filter { it.isNotEmpty() }
                        .forEach { tags.add(it) }
                } else {
                    rawValue.split(',')
                        .map { unquote(it.trim()) }
                        .filter { it.isNotEmpty() }
                        .forEach { tags.add(it) }
                }
            } else {
                fields[key] = unquote(rawValue)
            }
        }

        val knownKeys = setOf("title", "author", "category", "slug")
        val extra = fields.filterKeys { it !in knownKeys }

        val frontmatter = YamlFrontmatter(
            title = fields["title"]?.takeIf { it.isNotBlank() },
            author = fields["author"]?.takeIf { it.isNotBlank() },
            tags = tags.distinct(),
            category = fields["category"]?.takeIf { it.isNotBlank() },
            slug = fields["slug"]?.takeIf { it.isNotBlank() },
            extra = extra,
        )
        return FrontmatterParseResult(frontmatter = frontmatter, body = body)
    }

    private fun unquote(value: String): String {
        if (value.length >= 2) {
            if ((value.startsWith('"') && value.endsWith('"')) ||
                (value.startsWith('\'') && value.endsWith('\''))
            ) {
                return value.substring(1, value.length - 1).trim()
            }
        }
        return value
    }

    private val OPENING_DELIMITER = Regex("^---[ \\t]*\\r?\\n")
    private val CLOSING_DELIMITER = Regex("(?m)^(?:---|\\.\\.\\.)[ \\t]*(?:\\r?\\n|$)")
}
