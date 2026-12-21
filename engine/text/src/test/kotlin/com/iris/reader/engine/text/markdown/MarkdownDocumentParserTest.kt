package com.iris.reader.engine.text.markdown

import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.epub.EpubRoute
import com.iris.reader.engine.text.epub.EpubVirtualHostRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownDocumentParserTest {

    @Test
    fun rendersGfmTablesStrikethroughAndWrapsTables() {
        val md = """
            # 测试文档

            ~~删除内容~~

            | 列A | 列B |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()

        val parsed = MarkdownDocumentParser.parse(md)
        assertTrue(parsed.bodyHtml.contains("<del>删除内容</del>"))
        assertTrue(parsed.bodyHtml.contains("""class="iris-table-scroll""""))
        assertTrue(parsed.bodyHtml.contains("<table>"))
    }

    @Test
    fun protectsBlockAndInlineMathFromEmphasisCorruption() {
        val md = """
            行内公式 ${'$'}x_i * y_j + a_b${'$'} 结束。

            ${'$'}${'$'}
            a_1 + b_2 = c_3 * d_4
            ${'$'}${'$'}
        """.trimIndent()

        val parsed = MarkdownDocumentParser.parse(md)
        assertTrue(parsed.bodyHtml.contains("""class="iris-math-inline""""))
        assertTrue(parsed.bodyHtml.contains("""class="iris-math-block""""))
        assertTrue(parsed.bodyHtml.contains("x_i * y_j + a_b"))
        assertTrue(parsed.bodyHtml.contains("a_1 + b_2 = c_3 * d_4"))
        assertFalse(parsed.bodyHtml.contains("<em>"))
    }

    @Test
    fun preservesMermaidAndFencedCodeBlocksAndExtractsToc() {
        val md = """
            # 一级标题
            ## 二级标题
            ### 三级标题

            ```mermaid
            flowchart TD
            A[开始] --> B[结束]
            ```

            ```kotlin
            val price = "${'$'}x_1 * y_2${'$'}"
            ```
        """.trimIndent()

        val parsed = MarkdownDocumentParser.parse(md)
        assertEquals(3, parsed.headings.size)
        assertEquals(MarkdownHeading(1, "一级标题", "iris-h-0"), parsed.headings[0])
        assertEquals(MarkdownHeading(2, "二级标题", "iris-h-1"), parsed.headings[1])
        assertEquals(MarkdownHeading(3, "三级标题", "iris-h-2"), parsed.headings[2])
        assertTrue(parsed.bodyHtml.contains("language-mermaid"))
        assertTrue(parsed.bodyHtml.contains("language-kotlin"))
        assertFalse(parsed.bodyHtml.contains("iris-math-inline"))

        val styled = MarkdownDocumentParser.buildStyledDocument(parsed, EpubRenderStyle(isDarkCanvas = true))
        assertTrue(styled.contains("https://epub.irisreader.local/libs/iris-study.css"))
        assertTrue(styled.contains("https://epub.irisreader.local/libs/iris-study.js"))
        assertTrue(styled.contains("iris-dark"))
    }

    @Test
    fun virtualHostRouterHandlesWebLibsAndBlocksTraversal() {
        val cssRoute = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/libs/iris-study.css")
        assertEquals(EpubRoute.WebLib("iris-study.css"), cssRoute)
        assertEquals("text/css", EpubVirtualHostRouter.webLibMimeType("iris-study.css"))
        assertEquals("application/javascript", EpubVirtualHostRouter.webLibMimeType("iris-study.js"))

        val traversal = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/libs/../secret.txt")
        assertTrue(traversal is EpubRoute.Blocked)

        val nested = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/libs/sub/a.js")
        assertTrue(nested is EpubRoute.Blocked)

        val encodedSlash = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/libs/a%2Fb.js")
        assertTrue(encodedSlash is EpubRoute.Blocked)
    }
}
