package com.iris.reader.engine.text.markdown

import com.iris.reader.engine.text.epub.EpubCssSanitizer
import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.epub.EpubVirtualHostRouter
import org.commonmark.Extension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup

data class MarkdownHeading(
    val level: Int,
    val title: String,
    val anchorId: String,
)

data class ParsedMarkdownDocument(
    val frontmatter: YamlFrontmatter?,
    val title: String?,
    val bodyHtml: String,
    val headings: List<MarkdownHeading>,
    val plainText: String,
)

object MarkdownDocumentParser {

    private const val TABLE_WRAPPER_CLASS = "iris-table-scroll"

    private val extensions: List<Extension> = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create(),
    )

    private val parser: Parser = Parser.builder()
        .extensions(extensions)
        .build()

    private val renderer: HtmlRenderer = HtmlRenderer.builder()
        .extensions(extensions)
        .escapeHtml(true)
        .build()

    private val BLOCK_MATH_TOKEN_PREFIX = "IRISBLOCKMATH"
    private val INLINE_MATH_TOKEN_PREFIX = "IRISINLINEMATH"
    private val MATH_TOKEN_SUFFIX = "END"

    fun parse(rawMarkdown: String): ParsedMarkdownDocument {
        val fmResult = YamlFrontmatterParser.parse(rawMarkdown)
        val mathProtected = protectMathOutsideCode(fmResult.body)

        val documentNode = parser.parse(mathProtected.text)
        var renderedHtml = renderer.render(documentNode)
        renderedHtml = restoreMathTokens(renderedHtml, mathProtected)

        val fragmentDoc = Jsoup.parseBodyFragment(renderedHtml)
        fragmentDoc.outputSettings().prettyPrint(false)

        // Wrap tables for safe horizontal scrolling
        for (table in fragmentDoc.select("table")) {
            val parent = table.parent()
            if (parent == null || !parent.hasClass(TABLE_WRAPPER_CLASS)) {
                table.wrap("""<div class="$TABLE_WRAPPER_CLASS"></div>""")
            }
        }

        // Extract H1–H3 outline headings with stable anchor IDs
        val headings = ArrayList<MarkdownHeading>()
        var headingIdx = 0
        for (el in fragmentDoc.body().select("h1, h2, h3")) {
            val level = el.tagName().removePrefix("h").toIntOrNull() ?: 1
            val headingTitle = el.text().trim()
            if (headingTitle.isEmpty()) continue
            val anchorId = "iris-h-$headingIdx"
            headingIdx++
            el.attr("id", anchorId)
            headings.add(MarkdownHeading(level = level, title = headingTitle, anchorId = anchorId))
        }

        val resolvedTitle = fmResult.frontmatter?.title
            ?: headings.firstOrNull { it.level == 1 }?.title
            ?: headings.firstOrNull()?.title

        val bodyHtml = fragmentDoc.body().html()
        val plainText = fragmentDoc.body().text()

        return ParsedMarkdownDocument(
            frontmatter = fmResult.frontmatter,
            title = resolvedTitle,
            bodyHtml = bodyHtml,
            headings = headings,
            plainText = plainText,
        )
    }

    fun buildStyledDocument(
        parsed: ParsedMarkdownDocument,
        style: EpubRenderStyle,
    ): String {
        val host = EpubCssSanitizer.LOCAL_VIRTUAL_HOST
        val studyCssUrl = EpubVirtualHostRouter.webLibUrl("iris-study.css")
        val studyJsUrl = EpubVirtualHostRouter.webLibUrl("iris-study.js")
        val darkClass = if (style.isDarkCanvas) "iris-dark" else ""

        val fontFallback = if (!style.customFontFamily.isNullOrBlank()) {
            val safeFont = style.customFontFamily.replace("\"", "").replace("'", "").trim()
            "\"$safeFont\", \"Noto Sans CJK SC\", sans-serif, serif"
        } else {
            "\"Noto Sans CJK SC\", sans-serif, serif"
        }
        val textAlign = if (style.justifyText) "justify" else "left"
        val darkImageFilter = if (style.isDarkCanvas && style.dimImagesInDarkMode) {
            "filter: brightness(0.86) contrast(0.96);"
        } else {
            ""
        }

        val csp = "default-src https://$host data:; " +
            "img-src https://$host data:; " +
            "font-src https://$host; " +
            "style-src https://$host 'unsafe-inline'; " +
            "script-src https://$host 'unsafe-inline'; " +
            "connect-src 'none';"

        val safeDocTitle = escapeHtml(parsed.title ?: "Markdown 文档")

        return """
            <!DOCTYPE html>
            <html lang="zh-CN" class="$darkClass">
            <head>
                <meta charset="utf-8" />
                <meta http-equiv="Content-Security-Policy" content="$csp" />
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes" />
                <title>$safeDocTitle</title>
                <link rel="stylesheet" href="$studyCssUrl" />
                <style id="iris-reader-style">
                    :root {
                        --iris-bg: ${style.backgroundColorHex};
                        --iris-fg: ${style.textColorHex};
                    }
                    html, body {
                        margin: 0;
                        padding: 18px ${style.horizontalMarginPx}px 64px ${style.horizontalMarginPx}px;
                        background-color: ${style.backgroundColorHex};
                        color: ${style.textColorHex};
                        font-family: $fontFallback;
                        font-size: ${style.fontSizeSp}px;
                        line-height: ${style.lineHeight};
                        text-align: $textAlign;
                    }
                    .iris-md-body p {
                        margin-bottom: ${style.paragraphSpacingEm}em;
                    }
                    .iris-md-body img {
                        $darkImageFilter
                    }
                </style>
            </head>
            <body class="$darkClass">
                <article class="iris-md-body">
                    ${parsed.bodyHtml}
                </article>
                <script src="$studyJsUrl"></script>
            </body>
            </html>
        """.trimIndent()
    }

    private data class MathProtectedResult(
        val text: String,
        val blockMath: List<String>,
        val inlineMath: List<String>,
    )

    private fun protectMathOutsideCode(input: String): MathProtectedResult {
        val blockMath = ArrayList<String>()
        val inlineMath = ArrayList<String>()
        val out = StringBuilder(input.length + 64)

        var i = 0
        val n = input.length
        var atLineStart = true
        var activeFenceChar = '\u0000'
        var activeFenceLen = 0
        var inlineCodeTickLen = 0

        while (i < n) {
            // Check fenced code block open/close at line start
            if (atLineStart && inlineCodeTickLen == 0) {
                var ws = i
                while (ws < n && (input[ws] == ' ' || input[ws] == '\t') && ws - i < 3) ws++
                if (ws < n && (input[ws] == '`' || input[ws] == '~')) {
                    val fc = input[ws]
                    var end = ws
                    while (end < n && input[end] == fc) end++
                    val fenceLen = end - ws
                    if (fenceLen >= 3) {
                        val lineEnd = input.indexOf('\n', end).let { if (it == -1) n else it + 1 }
                        out.append(input, i, lineEnd)
                        if (activeFenceChar == '\u0000') {
                            activeFenceChar = fc
                            activeFenceLen = fenceLen
                        } else if (activeFenceChar == fc && fenceLen >= activeFenceLen) {
                            activeFenceChar = '\u0000'
                            activeFenceLen = 0
                        }
                        i = lineEnd
                        atLineStart = true
                        continue
                    }
                }
            }

            if (activeFenceChar != '\u0000') {
                val ch = input[i]
                out.append(ch)
                atLineStart = (ch == '\n')
                i++
                continue
            }

            val ch = input[i]

            // Handle inline backtick code spans
            if (ch == '`') {
                var end = i
                while (end < n && input[end] == '`') end++
                val tickLen = end - i
                if (inlineCodeTickLen == 0) {
                    inlineCodeTickLen = tickLen
                } else if (tickLen == inlineCodeTickLen) {
                    inlineCodeTickLen = 0
                }
                out.append(input, i, end)
                atLineStart = false
                i = end
                continue
            }

            if (inlineCodeTickLen > 0) {
                out.append(ch)
                atLineStart = (ch == '\n')
                i++
                continue
            }

            // Skip escaped dollar sign
            if (ch == '\\' && i + 1 < n && input[i + 1] == '$') {
                out.append("\\$")
                atLineStart = false
                i += 2
                continue
            }

            // Display math block: $$ ... $$
            if (ch == '$' && i + 1 < n && input[i + 1] == '$') {
                val closeIdx = findClosingDoubleDollar(input, i + 2)
                if (closeIdx != -1) {
                    val tex = input.substring(i + 2, closeIdx).trim()
                    if (tex.isNotEmpty()) {
                        val token = "$BLOCK_MATH_TOKEN_PREFIX${blockMath.size}$MATH_TOKEN_SUFFIX"
                        blockMath.add(tex)
                        out.append("\n\n").append(token).append("\n\n")
                        i = closeIdx + 2
                        atLineStart = (i < n && input[i] == '\n')
                        continue
                    }
                }
            }

            // Inline math: $ ... $
            if (ch == '$' && i + 1 < n && !input[i + 1].isWhitespace() && input[i + 1] != '$') {
                val closeIdx = findClosingSingleDollar(input, i + 1)
                if (closeIdx != -1) {
                    val tex = input.substring(i + 1, closeIdx)
                    if (tex.isNotEmpty() && !tex.last().isWhitespace()) {
                        val token = "$INLINE_MATH_TOKEN_PREFIX${inlineMath.size}$MATH_TOKEN_SUFFIX"
                        inlineMath.add(tex)
                        out.append(token)
                        i = closeIdx + 1
                        atLineStart = false
                        continue
                    }
                }
            }

            out.append(ch)
            atLineStart = (ch == '\n')
            i++
        }

        return MathProtectedResult(
            text = out.toString(),
            blockMath = blockMath,
            inlineMath = inlineMath,
        )
    }

    private fun findClosingDoubleDollar(input: String, start: Int): Int {
        var i = start
        while (i + 1 < input.length) {
            if (input[i] == '\\' && i + 1 < input.length) {
                i += 2
                continue
            }
            if (input[i] == '$' && input[i + 1] == '$') {
                return i
            }
            i++
        }
        return -1
    }

    private fun findClosingSingleDollar(input: String, start: Int): Int {
        var i = start
        while (i < input.length) {
            val c = input[i]
            if (c == '\n') return -1
            if (c == '\\' && i + 1 < input.length) {
                i += 2
                continue
            }
            if (c == '$') {
                if (i + 1 < input.length && input[i + 1] == '$') return -1
                return i
            }
            i++
        }
        return -1
    }

    private fun restoreMathTokens(
        html: String,
        protectedResult: MathProtectedResult,
    ): String {
        var out = html
        protectedResult.blockMath.forEachIndexed { idx, tex ->
            val token = "$BLOCK_MATH_TOKEN_PREFIX$idx$MATH_TOKEN_SUFFIX"
            val escaped = escapeHtml(tex)
            val replacement = """<div class="iris-math-block" data-tex="$escaped">$escaped</div>"""
            // Unwrap <p>token</p> so block div stays valid HTML5
            out = out.replace("<p>$token</p>", replacement).replace(token, replacement)
        }
        protectedResult.inlineMath.forEachIndexed { idx, tex ->
            val token = "$INLINE_MATH_TOKEN_PREFIX$idx$MATH_TOKEN_SUFFIX"
            val escaped = escapeHtml(tex)
            val replacement = """<span class="iris-math-inline" data-tex="$escaped">$escaped</span>"""
            out = out.replace(token, replacement)
        }
        return out
    }

    private fun escapeHtml(raw: String): String = buildString(raw.length + 16) {
        for (c in raw) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }
}
