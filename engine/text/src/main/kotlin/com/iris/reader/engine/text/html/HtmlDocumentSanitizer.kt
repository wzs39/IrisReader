package com.iris.reader.engine.text.html

import com.iris.reader.engine.text.epub.EpubCssSanitizer
import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.markdown.MarkdownHeading
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

data class SanitizedHtmlResult(
    val html: String,
    val title: String?,
    val headings: List<MarkdownHeading>,
    val plainText: String,
    val hasExternalCdnRefs: Boolean,
    val externalCdnUrls: List<String>,
)

object HtmlDocumentSanitizer {

    private const val TABLE_WRAPPER_CLASS = "iris-table-scroll"
    private const val SANITIZED_STYLE_ID = "iris-html-guard-style"
    private const val BRIDGE_TOKEN = "irisepubbridge"

    private val DANGEROUS_TAGS = "iframe, object, embed, applet, base"
    private val URL_ATTRS = listOf("src", "href", "action", "formaction", "data", "xlink:href")

    private val REMOTE_IMPORT_REGEX = Regex(
        "@import\\s+(?:url\\()?\\s*[\"']?((?:https?:)?//[^\"')\\s;]+)",
        setOf(RegexOption.IGNORE_CASE),
    )

    fun sanitize(
        rawHtml: String,
        style: EpubRenderStyle,
        allowExternalHttpsOnce: Boolean = false,
    ): SanitizedHtmlResult {
        val doc: Document = Jsoup.parse(rawHtml)
        doc.outputSettings().prettyPrint(false)

        // Strip high-risk embedded frames/plugins while preserving safe inline <script>
        doc.select(DANGEROUS_TAGS).remove()
        stripDangerousAttributes(doc)

        // Detect external CDN / network references without silently deleting them
        // (they are blocked by strict offline CSP & shouldInterceptRequest unless user consents).
        val externalUrls = detectExternalReferences(doc)

        // Wrap tables for horizontal overflow protection
        for (table in doc.select("table")) {
            val parent = table.parent()
            if (parent == null || !parent.hasClass(TABLE_WRAPPER_CLASS)) {
                table.wrap("""<div class="$TABLE_WRAPPER_CLASS"></div>""")
            }
        }

        // Extract H1–H3 outline headings (preserving existing id if present)
        val headings = ArrayList<MarkdownHeading>()
        var idx = 0
        for (el in doc.body().select("h1, h2, h3")) {
            val level = el.tagName().removePrefix("h").toIntOrNull() ?: 1
            val headingTitle = el.text().trim()
            if (headingTitle.isEmpty()) continue
            val existingId = el.id().trim()
            val anchorId = existingId.ifEmpty { "iris-h-$idx".also { el.attr("id", it) } }
            idx++
            headings.add(MarkdownHeading(level = level, title = headingTitle, anchorId = anchorId))
        }

        val resolvedTitle = doc.title().trim().takeIf { it.isNotEmpty() }
            ?: headings.firstOrNull { it.level == 1 }?.title
            ?: headings.firstOrNull()?.title

        ensureHeadMetadata(doc, allowExternalHttpsOnce)
        injectGuardStyle(doc, style)

        val plainText = doc.body().text()
        return SanitizedHtmlResult(
            html = doc.outerHtml(),
            title = resolvedTitle,
            headings = headings,
            plainText = plainText,
            hasExternalCdnRefs = externalUrls.isNotEmpty(),
            externalCdnUrls = externalUrls,
        )
    }

    private fun stripDangerousAttributes(doc: Document) {
        for (el in doc.allElements) {
            val attrsToRemove = ArrayList<String>()
            for (attr in el.attributes()) {
                val key = attr.key.lowercase()
                val value = attr.value.trim()
                val lowerVal = value.lowercase()

                if (lowerVal.contains(BRIDGE_TOKEN)) {
                    attrsToRemove.add(attr.key)
                    continue
                }

                if (key.startsWith("on") && (
                        lowerVal.contains("file://") ||
                            lowerVal.contains("content://")
                        )
                ) {
                    attrsToRemove.add(attr.key)
                    continue
                }

                if (key in URL_ATTRS && (
                        lowerVal.startsWith("file:") ||
                            lowerVal.startsWith("content:") ||
                            lowerVal.startsWith("javascript:")
                        )
                ) {
                    attrsToRemove.add(attr.key)
                }
            }
            for (key in attrsToRemove) {
                el.removeAttr(key)
            }
        }
    }

    private fun detectExternalReferences(doc: Document): List<String> {
        val urls = LinkedHashSet<String>()

        fun check(raw: String) {
            val trimmed = raw.trim()
            if (isExternalHttpUrl(trimmed)) {
                urls.add(trimmed)
            }
        }

        doc.select("script[src]").forEach { check(it.attr("src")) }
        doc.select("link[href]").forEach { el ->
            val rel = el.attr("rel").lowercase()
            if (rel.contains("stylesheet") || rel.contains("preload") || rel.contains("modulepreload") || rel.isBlank()) {
                check(el.attr("href"))
            }
        }
        doc.select("img[src], source[src], image[href], image[xlink:href]").forEach { el ->
            check(el.attr("src"))
            check(el.attr("href"))
            check(el.attr("xlink:href"))
        }
        doc.select("style").forEach { styleEl ->
            REMOTE_IMPORT_REGEX.findAll(styleEl.data()).forEach { match ->
                check(match.groupValues[1])
            }
        }

        return urls.toList()
    }

    private fun isExternalHttpUrl(rawUrl: String): Boolean {
        if (rawUrl.isEmpty()) return false
        val lower = rawUrl.lowercase()
        val isHttp = lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//")
        if (!isHttp) return false
        return !lower.contains("://${EpubCssSanitizer.LOCAL_VIRTUAL_HOST}")
    }

    private fun ensureHeadMetadata(doc: Document, allowExternalHttpsOnce: Boolean) {
        val head: Element = doc.head()
        if (head.selectFirst("meta[charset]") == null) {
            head.prependElement("meta").attr("charset", "utf-8")
        }
        head.select("meta[http-equiv=Content-Security-Policy]").remove()

        val host = EpubCssSanitizer.LOCAL_VIRTUAL_HOST
        val csp = if (allowExternalHttpsOnce) {
            "default-src https://$host https: data: blob:; " +
                "script-src https://$host https: 'unsafe-inline'; " +
                "style-src https://$host https: 'unsafe-inline'; " +
                "img-src https://$host https: data: blob:; " +
                "font-src https://$host https: data:; " +
                "connect-src 'none'; " +
                "form-action 'none';"
        } else {
            "default-src https://$host data: blob:; " +
                "script-src https://$host 'unsafe-inline'; " +
                "style-src https://$host 'unsafe-inline'; " +
                "img-src https://$host data: blob:; " +
                "font-src https://$host data:; " +
                "connect-src 'none'; " +
                "form-action 'none';"
        }

        head.appendElement("meta")
            .attr("http-equiv", "Content-Security-Policy")
            .attr("content", csp)

        if (head.selectFirst("meta[name=viewport]") == null) {
            head.appendElement("meta")
                .attr("name", "viewport")
                .attr("content", "width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes")
        }
    }

    private fun injectGuardStyle(doc: Document, style: EpubRenderStyle) {
        doc.head().select("style#$SANITIZED_STYLE_ID").remove()
        val fontFallback = if (!style.customFontFamily.isNullOrBlank()) {
            val safeFont = style.customFontFamily.replace("\"", "").replace("'", "").trim()
            "\"$safeFont\", \"Noto Sans CJK SC\", sans-serif, serif"
        } else {
            "\"Noto Sans CJK SC\", sans-serif, serif"
        }
        val darkImageFilter = if (style.isDarkCanvas && style.dimImagesInDarkMode) {
            "filter: brightness(0.86) contrast(0.96);"
        } else {
            ""
        }
        val rootColors = if (style.overrideBookStyles) {
            """
            html, body {
                background-color: ${style.backgroundColorHex};
                color: ${style.textColorHex};
                font-family: $fontFallback;
            }
            """.trimIndent()
        } else {
            ""
        }

        val css = """
            $rootColors
            html, body {
                max-width: 100%;
                overflow-x: hidden;
                box-sizing: border-box;
                padding-bottom: 48px;
            }
            img, svg, canvas, video {
                max-width: 100%;
                height: auto;
                $darkImageFilter
            }
            .$TABLE_WRAPPER_CLASS {
                width: 100%;
                overflow-x: auto;
                -webkit-overflow-scrolling: touch;
            }
            pre, code {
                overflow-x: auto;
            }
        """.trimIndent()

        doc.head().appendElement("style").attr("id", SANITIZED_STYLE_ID).appendText(css)
    }
}
