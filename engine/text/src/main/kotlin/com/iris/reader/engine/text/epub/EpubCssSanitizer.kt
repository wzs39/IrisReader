package com.iris.reader.engine.text.epub

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

@Serializable
data class EpubRenderStyle(
    val backgroundColorHex: String = "#F7F5F0",
    val textColorHex: String = "#262626",
    val isDarkCanvas: Boolean = false,
    val fontSizeSp: Float = 18f,
    val lineHeight: Float = 1.62f,
    val paragraphSpacingEm: Float = 0.72f,
    val firstLineIndentEm: Float = 2.0f,
    val horizontalMarginPx: Int = 20,
    val justifyText: Boolean = true,
    val overrideBookStyles: Boolean = true,
    val customFontFamily: String? = null,
    val dimImagesInDarkMode: Boolean = true,
)

object EpubCssSanitizer {
    const val LOCAL_VIRTUAL_HOST: String = "epub.irisreader.local"
    private const val SANITIZED_STYLE_ID = "iris-reader-style"
    private const val TABLE_WRAPPER_CLASS = "iris-table-scroll"

    private val OVERRIDE_STRIPPED_CSS_PROPS = setOf(
        "color",
        "background",
        "background-color",
        "font-size",
        "line-height",
        "font-family",
        "width",
        "min-width",
    )

    private val REMOTE_IMPORT_REGEX = Regex(
        "@import\\s+(?:url\\()?\\s*[\"']?https?://[^;\\n]+;",
        setOf(RegexOption.IGNORE_CASE),
    )

    fun sanitize(rawHtml: String, style: EpubRenderStyle): String {
        val doc: Document = Jsoup.parse(rawHtml)
        doc.outputSettings().prettyPrint(false)

        stripDangerousNodesAndAttributes(doc)
        stripRemoteNetworkResources(doc)
        wrapTablesForHorizontalScroll(doc)

        if (style.overrideBookStyles) {
            stripConflictingInlineStyles(doc)
            neutralizeStyleTagsForOverride(doc)
        }

        ensureHeadMetadata(doc)
        injectIrisStyle(doc, style)

        return doc.outerHtml()
    }

    private fun stripDangerousNodesAndAttributes(doc: Document) {
        doc.select("script, iframe, object, embed, applet, noscript").remove()
        for (el in doc.allElements) {
            val attrsToRemove = ArrayList<String>()
            for (attr in el.attributes()) {
                val key = attr.key.lowercase()
                val value = attr.value.trim().lowercase()
                if (key.startsWith("on")) {
                    attrsToRemove.add(attr.key)
                } else if ((key == "href" || key == "src" || key == "xlink:href") && value.startsWith("javascript:")) {
                    attrsToRemove.add(attr.key)
                }
            }
            for (key in attrsToRemove) {
                el.removeAttr(key)
            }
        }
    }

    private fun stripRemoteNetworkResources(doc: Document) {
        // Remove external stylesheets, fonts, images, and tracking pixels
        val toRemove = ArrayList<Element>()
        for (link in doc.select("link[href]")) {
            if (isExternalHttpUrl(link.attr("href"))) {
                toRemove.add(link)
            }
        }
        for (img in doc.select("img[src], source[src], image[href], image[xlink:href]")) {
            val url = img.attr("src").ifBlank { img.attr("href").ifBlank { img.attr("xlink:href") } }
            if (isExternalHttpUrl(url)) {
                toRemove.add(img)
            }
        }
        toRemove.forEach { it.remove() }

        for (styleEl in doc.select("style")) {
            val cleanedCss = styleEl.data().replace(REMOTE_IMPORT_REGEX, "")
            styleEl.text(cleanedCss)
        }
    }

    private fun isExternalHttpUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim()
        if (url.isEmpty()) return false
        val lower = url.lowercase()
        val isHttp = lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("//")
        if (!isHttp) return false
        return !lower.contains("://$LOCAL_VIRTUAL_HOST")
    }

    private fun wrapTablesForHorizontalScroll(doc: Document) {
        val tables = doc.select("table")
        for (table in tables) {
            val parent = table.parent()
            if (parent != null && parent.hasClass(TABLE_WRAPPER_CLASS)) continue
            table.wrap("""<div class="$TABLE_WRAPPER_CLASS"></div>""")
        }
    }

    private fun stripConflictingInlineStyles(doc: Document) {
        for (el in doc.select("[style]")) {
            val rawStyle = el.attr("style")
            val keptDeclarations = rawStyle.split(';')
                .mapNotNull { decl ->
                    val trimmed = decl.trim()
                    if (trimmed.isEmpty()) return@mapNotNull null
                    val colon = trimmed.indexOf(':')
                    if (colon <= 0) return@mapNotNull null
                    val prop = trimmed.substring(0, colon).trim().lowercase()
                    if (prop in OVERRIDE_STRIPPED_CSS_PROPS) null else trimmed
                }
            if (keptDeclarations.isEmpty()) {
                el.removeAttr("style")
            } else {
                el.attr("style", keptDeclarations.joinToString("; "))
            }
        }
    }

    private fun neutralizeStyleTagsForOverride(doc: Document) {
        for (styleEl in doc.select("style")) {
            if (styleEl.id() == SANITIZED_STYLE_ID) continue
            val sanitizedCss = styleEl.data()
                .replace(Regex("color\\s*:[^;!}]+(?:!important)?", RegexOption.IGNORE_CASE), "")
                .replace(Regex("background(?:-color)?\\s*:[^;!}]+(?:!important)?", RegexOption.IGNORE_CASE), "")
            styleEl.text(sanitizedCss)
        }
    }

    private fun ensureHeadMetadata(doc: Document) {
        val head = doc.head()
        if (head.selectFirst("meta[charset]") == null) {
            head.prependElement("meta").attr("charset", "utf-8")
        }
        head.select("meta[http-equiv=Content-Security-Policy]").remove()
        head.appendElement("meta")
            .attr("http-equiv", "Content-Security-Policy")
            .attr(
                "content",
                "default-src https://$LOCAL_VIRTUAL_HOST data:; " +
                    "img-src https://$LOCAL_VIRTUAL_HOST data:; " +
                    "font-src https://$LOCAL_VIRTUAL_HOST; " +
                    "style-src https://$LOCAL_VIRTUAL_HOST 'unsafe-inline'; " +
                    "script-src 'unsafe-inline';",
            )
        if (head.selectFirst("meta[name=viewport]") == null) {
            head.appendElement("meta")
                .attr("name", "viewport")
                .attr("content", "width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes")
        }
    }

    private fun injectIrisStyle(doc: Document, style: EpubRenderStyle) {
        doc.head().select("style#$SANITIZED_STYLE_ID").remove()
        val css = buildCss(style)
        val styleEl = doc.head().appendElement("style").attr("id", SANITIZED_STYLE_ID)
        styleEl.appendText(css)
    }

    private fun buildCss(style: EpubRenderStyle): String {
        val fontFallback = if (!style.customFontFamily.isNullOrBlank()) {
            val safeFont = style.customFontFamily.replace("\"", "").replace("'", "").trim()
            "\"$safeFont\", \"Noto Serif CJK SC\", \"Noto Sans CJK SC\", sans-serif, serif"
        } else {
            "\"Noto Serif CJK SC\", \"Noto Sans CJK SC\", sans-serif, serif"
        }
        val textAlign = if (style.justifyText) "justify" else "left"
        val darkImageFilter = if (style.isDarkCanvas && style.dimImagesInDarkMode) {
            "filter: brightness(0.84) contrast(0.96);"
        } else {
            ""
        }

        val baselineGuards = """
            img, svg, video {
                max-width: 100% !important;
                height: auto !important;
                $darkImageFilter
            }
            .$TABLE_WRAPPER_CLASS {
                width: 100%;
                overflow-x: auto;
                -webkit-overflow-scrolling: touch;
                margin: 0.8em 0;
            }
            .$TABLE_WRAPPER_CLASS table {
                border-collapse: collapse;
                min-width: 100%;
            }
            pre, code {
                white-space: pre-wrap;
                word-break: break-word;
                overflow-x: auto;
            }
        """.trimIndent()

        if (!style.overrideBookStyles) {
            return baselineGuards
        }

        return """
            html, body {
                margin: 0 !important;
                padding: 16px ${style.horizontalMarginPx}px 48px ${style.horizontalMarginPx}px !important;
                background-color: ${style.backgroundColorHex} !important;
                color: ${style.textColorHex} !important;
                font-family: $fontFallback !important;
                font-size: ${style.fontSizeSp}px !important;
                line-height: ${style.lineHeight} !important;
                text-align: $textAlign !important;
                word-wrap: break-word !important;
                overflow-wrap: anywhere !important;
                overflow-x: hidden !important;
                box-sizing: border-box !important;
            }
            body, body * {
                color: ${style.textColorHex} !important;
                background-color: transparent !important;
                font-family: $fontFallback !important;
            }
            body {
                background-color: ${style.backgroundColorHex} !important;
            }
            p {
                margin-top: 0 !important;
                margin-bottom: ${style.paragraphSpacingEm}em !important;
                text-indent: ${style.firstLineIndentEm}em !important;
                line-height: ${style.lineHeight} !important;
            }
            h1, h2, h3, h4, h5, h6 {
                text-indent: 0 !important;
                line-height: 1.35 !important;
                margin-top: 1.2em !important;
                margin-bottom: 0.6em !important;
            }
            $baselineGuards
        """.trimIndent()
    }
}
