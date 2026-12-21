package com.iris.reader.feature.notes.poster

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Pure Kotlin specification for IrisReader quote poster templates, palettes,
 * and adaptive canvas dimensions (zero `android.*` dependencies for JVM unit testing).
 */
enum class QuotePosterTemplate(
    val displayName: String,
    val subtitle: String,
) {
    CLOUD_POLAROID(
        displayName = "清透拍立得",
        subtitle = "浅彩弥散底 + 白卡",
    ),
    EDITORIAL_MAGAZINE(
        displayName = "独立杂志",
        subtitle = "宣纸米白 + 大引号",
    ),
    OBSIDIAN_GLOW(
        displayName = "曜石金句",
        subtitle = "深邃暗夜 + 微光",
    ),
}

data class QuotePosterPalette(
    val backgroundArgb: Long,
    val cardArgb: Long,
    val borderArgb: Long,
    val textPrimaryArgb: Long,
    val textSecondaryArgb: Long,
    val accentArgb: Long,
    val glowArgb: Long,
    val isDark: Boolean,
)

data class QuotePosterContent(
    val quoteText: String,
    val commentText: String = "",
    val bookTitle: String,
    val bookAuthor: String = "",
    val locatorLabel: String = "",
    val highlightColorKey: String = "lemon",
    val includeComment: Boolean = true,
    val showSourceLocation: Boolean = true,
)

data class QuotePosterDimensions(
    val widthPx: Int,
    val heightPx: Int,
    val cardPaddingPx: Int,
    val outerMarginPx: Int,
    val quoteFontPx: Float,
    val commentFontPx: Float,
    val metaFontPx: Float,
    val estimatedQuoteLines: Int,
    val estimatedCommentLines: Int,
)

object QuotePosterLayoutSpec {
    const val EXPORT_WIDTH_PX = 1080
    const val MIN_HEIGHT_PX = 1350
    const val MAX_HEIGHT_PX = 2160
    const val DEFAULT_ACCENT_ARGB = 0xFF3B82F6L

    fun paletteFor(
        template: QuotePosterTemplate,
        accentColorArgb: Long = DEFAULT_ACCENT_ARGB,
    ): QuotePosterPalette = when (template) {
        QuotePosterTemplate.CLOUD_POLAROID -> QuotePosterPalette(
            backgroundArgb = 0xFFEEF3FCL,
            cardArgb = 0xFFFFFFFFL,
            borderArgb = 0xFFE3E9F5L,
            textPrimaryArgb = 0xFF18191CL,
            textSecondaryArgb = 0xFF6B7280L,
            accentArgb = accentColorArgb,
            glowArgb = withAlpha(accentColorArgb, 0x26),
            isDark = false,
        )

        QuotePosterTemplate.EDITORIAL_MAGAZINE -> QuotePosterPalette(
            backgroundArgb = 0xFFFAF4ECL,
            cardArgb = 0xFFFAF4ECL,
            borderArgb = 0xFFD9CBB8L,
            textPrimaryArgb = 0xFF231F1AL,
            textSecondaryArgb = 0xFF7D7060L,
            accentArgb = 0xFF8B5E3CL,
            glowArgb = 0x1F8B5E3CL,
            isDark = false,
        )

        QuotePosterTemplate.OBSIDIAN_GLOW -> QuotePosterPalette(
            backgroundArgb = 0xFF101218L,
            cardArgb = 0xFF181C26L,
            borderArgb = 0xFF2A3040L,
            textPrimaryArgb = 0xFFF2F4F8L,
            textSecondaryArgb = 0xFF94A3B8L,
            accentArgb = accentColorArgb,
            glowArgb = withAlpha(accentColorArgb, 0x44),
            isDark = true,
        )
    }

    fun mildlinerArgb(colorKey: String, darkCanvas: Boolean): Long {
        val key = colorKey.trim().lowercase()
        return if (darkCanvas) {
            when (key) {
                "lemon" -> 0xFFF2C94CL
                "mint" -> 0xFF34D399L
                "soda_blue" -> 0xFF60A5FAL
                "peach" -> 0xFFFB7185L
                "lilac" -> 0xFFA78BFAL
                else -> 0xFFF2C94CL
            }
        } else {
            when (key) {
                "lemon" -> 0xFFFFE57FL
                "mint" -> 0xFF7CE6B0L
                "soda_blue" -> 0xFF82C4FFL
                "peach" -> 0xFFFF9EB8L
                "lilac" -> 0xFFC5A3FFL
                else -> 0xFFFFE57FL
            }
        }
    }

    fun computeDimensions(
        content: QuotePosterContent,
        template: QuotePosterTemplate,
    ): QuotePosterDimensions {
        val outerMarginPx = when (template) {
            QuotePosterTemplate.CLOUD_POLAROID -> 76
            QuotePosterTemplate.EDITORIAL_MAGAZINE -> 84
            QuotePosterTemplate.OBSIDIAN_GLOW -> 72
        }
        val cardPaddingPx = when (template) {
            QuotePosterTemplate.CLOUD_POLAROID -> 76
            QuotePosterTemplate.EDITORIAL_MAGAZINE -> 56
            QuotePosterTemplate.OBSIDIAN_GLOW -> 80
        }

        val cleanQuote = content.quoteText.trim().ifEmpty { "无摘录内容" }
        val cleanComment = if (content.includeComment) content.commentText.trim() else ""

        val quoteLen = cleanQuote.length
        val quoteFontPx = when {
            quoteLen <= 60 -> 50f
            quoteLen <= 140 -> 44f
            quoteLen <= 260 -> 38f
            quoteLen <= 420 -> 33f
            else -> 28f
        }
        val commentFontPx = 30f
        val metaFontPx = 26f

        val textWidthPx = (EXPORT_WIDTH_PX - outerMarginPx * 2 - cardPaddingPx * 2 - 40).coerceAtLeast(360)
        val quoteLines = estimateLineCount(cleanQuote, textWidthPx, quoteFontPx)
        val commentLines = if (cleanComment.isNotEmpty()) {
            estimateLineCount(cleanComment, textWidthPx - 24, commentFontPx)
        } else {
            0
        }

        val quoteHeight = quoteLines * quoteFontPx * 1.62f
        val commentHeight = if (commentLines > 0) {
            72f + commentLines * commentFontPx * 1.52f
        } else {
            0f
        }
        val chromeHeight = outerMarginPx * 2f +
            cardPaddingPx * 2f +
            150f + // Top decorative quote mark / badge area
            if (content.showSourceLocation) 210f else 150f // Footer metadata + watermark

        val rawHeight = (chromeHeight + quoteHeight + commentHeight).roundToInt()
        val clampedHeight = rawHeight.coerceIn(MIN_HEIGHT_PX, MAX_HEIGHT_PX)

        return QuotePosterDimensions(
            widthPx = EXPORT_WIDTH_PX,
            heightPx = clampedHeight,
            cardPaddingPx = cardPaddingPx,
            outerMarginPx = outerMarginPx,
            quoteFontPx = quoteFontPx,
            commentFontPx = commentFontPx,
            metaFontPx = metaFontPx,
            estimatedQuoteLines = quoteLines,
            estimatedCommentLines = commentLines,
        )
    }

    private fun estimateLineCount(
        text: String,
        maxWidthPx: Int,
        fontSizePx: Float,
    ): Int {
        if (text.isBlank()) return 0
        val paragraphs = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var totalLines = 0
        for (paragraph in paragraphs) {
            if (paragraph.isBlank()) {
                totalLines += 1
                continue
            }
            var visualWidth = 0f
            for (ch in paragraph) {
                visualWidth += when {
                    ch.code >= 0x2E80 -> fontSizePx * 1.02f
                    ch.isWhitespace() -> fontSizePx * 0.34f
                    else -> fontSizePx * 0.56f
                }
            }
            totalLines += ceil(visualWidth / maxWidthPx.toFloat()).toInt().coerceAtLeast(1)
        }
        return totalLines.coerceAtLeast(1)
    }

    private fun withAlpha(argb: Long, alpha: Int): Long {
        val a = (alpha.coerceIn(0, 255).toLong() shl 24)
        return a or (argb and 0x00FFFFFFL)
    }
}
