package com.iris.reader.engine.text.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YamlFrontmatterParserTest {

    @Test
    fun parsesStandardFrontmatterWithInlineTags() {
        val raw = """
            ---
            title: "Linear Algebra: Part 1"
            author: 'Iris AI'
            category: textbook
            slug: lin-alg-01
            tags: [复习, "核心考点"]
            ---
            # 第一章 矩阵
            正文内容
        """.trimIndent()

        val result = YamlFrontmatterParser.parse(raw)
        val fm = result.frontmatter
        assertNotNull(fm)
        assertEquals("Linear Algebra: Part 1", fm!!.title)
        assertEquals("Iris AI", fm.author)
        assertEquals("textbook", fm.category)
        assertEquals("lin-alg-01", fm.slug)
        assertEquals(listOf("复习", "核心考点"), fm.tags)
        assertTrue(result.body.startsWith("# 第一章 矩阵"))
    }

    @Test
    fun parsesMultilineTagsAndStripsUtf8Bom() {
        val raw = "\uFEFF---\ntitle: 概率论\ntags:\n  - 期末\n  - 必背\n---\n正文"
        val result = YamlFrontmatterParser.parse(raw)
        assertEquals("概率论", result.frontmatter?.title)
        assertEquals(listOf("期末", "必背"), result.frontmatter?.tags)
        assertEquals("正文", result.body)
    }

    @Test
    fun returnsNullFrontmatterWhenMissingOrUnclosed() {
        val noFm = "# 标题\n内容"
        val r1 = YamlFrontmatterParser.parse(noFm)
        assertNull(r1.frontmatter)
        assertEquals(noFm, r1.body)

        val unclosed = "---\ntitle: 未闭合\n# 标题"
        val r2 = YamlFrontmatterParser.parse(unclosed)
        assertNull(r2.frontmatter)
        assertEquals(unclosed, r2.body)
    }
}
