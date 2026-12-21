package com.iris.reader.feature.notes.poster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotePosterLayoutSpecTest {

    @Test
    fun definesDistinctPalettesForAllTemplatesAndMildlinerColors() {
        val cloud = QuotePosterLayoutSpec.paletteFor(QuotePosterTemplate.CLOUD_POLAROID)
        val mag = QuotePosterLayoutSpec.paletteFor(QuotePosterTemplate.EDITORIAL_MAGAZINE)
        val obsidian = QuotePosterLayoutSpec.paletteFor(QuotePosterTemplate.OBSIDIAN_GLOW)

        assertFalse(cloud.isDark)
        assertFalse(mag.isDark)
        assertTrue(obsidian.isDark)
        assertNotEquals(cloud.backgroundArgb, mag.backgroundArgb)
        assertNotEquals(cloud.backgroundArgb, obsidian.backgroundArgb)

        val keys = listOf("lemon", "mint", "soda_blue", "peach", "lilac")
        val lightColors = keys.map { QuotePosterLayoutSpec.mildlinerArgb(it, darkCanvas = false) }.toSet()
        val darkColors = keys.map { QuotePosterLayoutSpec.mildlinerArgb(it, darkCanvas = true) }.toSet()
        assertEquals(5, lightColors.size)
        assertEquals(5, darkColors.size)
        assertNotEquals(lightColors.first(), darkColors.first())
    }

    @Test
    fun clampsShortAndExtraLongQuotesIntoSafeHeightBoundsAndScalesFont() {
        val shortContent = QuotePosterContent(
            quoteText = "保持好奇。",
            bookTitle = "测试书",
            includeComment = false,
        )
        val shortDims = QuotePosterLayoutSpec.computeDimensions(shortContent, QuotePosterTemplate.CLOUD_POLAROID)
        assertEquals(QuotePosterLayoutSpec.EXPORT_WIDTH_PX, shortDims.widthPx)
        assertEquals(QuotePosterLayoutSpec.MIN_HEIGHT_PX, shortDims.heightPx)
        assertEquals(50f, shortDims.quoteFontPx, 0.01f)

        val hugeQuote = "这是一段非常长的读书摘录用来测试海报自适应画布高度钳位与字号缩放策略。".repeat(32)
        val longContent = QuotePosterContent(
            quoteText = hugeQuote,
            commentText = "附带一段比较长的个人批注。".repeat(12),
            bookTitle = "长书摘",
            includeComment = true,
        )
        val longDims = QuotePosterLayoutSpec.computeDimensions(longContent, QuotePosterTemplate.OBSIDIAN_GLOW)
        assertEquals(QuotePosterLayoutSpec.EXPORT_WIDTH_PX, longDims.widthPx)
        assertTrue(longDims.heightPx in QuotePosterLayoutSpec.MIN_HEIGHT_PX..QuotePosterLayoutSpec.MAX_HEIGHT_PX)
        assertEquals(QuotePosterLayoutSpec.MAX_HEIGHT_PX, longDims.heightPx)
        assertTrue(longDims.quoteFontPx < shortDims.quoteFontPx)
    }

    @Test
    fun includingCommentIncreasesHeightForMediumExcerpt() {
        val baseQuote = "读书不是为了雄辩和驳斥，也不是为了轻信和盲从，而是为了思考和权衡。".repeat(5)
        val withoutComment = QuotePosterLayoutSpec.computeDimensions(
            QuotePosterContent(
                quoteText = baseQuote,
                commentText = "这段论述在今天依然发人深省。\n值得反复咀嚼并用于日常写作。",
                bookTitle = "随笔集",
                includeComment = false,
            ),
            QuotePosterTemplate.EDITORIAL_MAGAZINE,
        )
        val withComment = QuotePosterLayoutSpec.computeDimensions(
            QuotePosterContent(
                quoteText = baseQuote,
                commentText = "这段论述在今天依然发人深省。\n值得反复咀嚼并用于日常写作。",
                bookTitle = "随笔集",
                includeComment = true,
            ),
            QuotePosterTemplate.EDITORIAL_MAGAZINE,
        )
        assertTrue(withComment.heightPx > withoutComment.heightPx)
        assertEquals(0, withoutComment.estimatedCommentLines)
        assertTrue(withComment.estimatedCommentLines >= 2)
    }
}
