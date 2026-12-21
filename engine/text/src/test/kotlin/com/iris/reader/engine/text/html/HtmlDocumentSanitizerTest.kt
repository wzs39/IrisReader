package com.iris.reader.engine.text.html

import com.iris.reader.engine.text.epub.EpubRenderStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlDocumentSanitizerTest {

    @Test
    fun preservesSafeInlineScriptAndStripsDangerousElementsAndFileUrls() {
        val raw = """
            <!DOCTYPE html>
            <html>
            <head><title>交互演示</title></head>
            <body>
                <h1>交互滑块</h1>
                <iframe src="https://evil.example"></iframe>
                <object data="x.swf"></object>
                <a href="file:///etc/passwd">bad</a>
                <button onclick="IrisEpubBridge.onCenterTap()">tamper</button>
                <button id="okBtn" onclick="updateVal()">安全交互</button>
                <script>function updateVal() { console.log("ok"); }</script>
            </body>
            </html>
        """.trimIndent()

        val result = HtmlDocumentSanitizer.sanitize(raw, EpubRenderStyle(), allowExternalHttpsOnce = false)
        assertEquals("交互演示", result.title)
        assertFalse(result.hasExternalCdnRefs)
        assertTrue(result.html.contains("function updateVal()"))
        assertTrue(result.html.contains("""id="okBtn""""))
        assertFalse(result.html.contains("<iframe"))
        assertFalse(result.html.contains("<object"))
        assertFalse(result.html.contains("file:///etc/passwd"))
        assertFalse(result.html.contains("IrisEpubBridge"))
        assertTrue(result.html.contains("connect-src 'none'"))
        assertEquals(1, result.headings.size)
        assertEquals("iris-h-0", result.headings[0].anchorId)
    }

    @Test
    fun detectsExternalCdnRefsAndGatesCspByConsent() {
        val raw = """
            <html>
            <head>
                <script src="https://cdn.jsdelivr.net/npm/chart.js"></script>
                <link rel="stylesheet" href="https://unpkg.com/demo/style.css" />
            </head>
            <body><h2>图表</h2></body>
            </html>
        """.trimIndent()

        val offline = HtmlDocumentSanitizer.sanitize(raw, EpubRenderStyle(), allowExternalHttpsOnce = false)
        assertTrue(offline.hasExternalCdnRefs)
        assertEquals(2, offline.externalCdnUrls.size)
        assertTrue(offline.html.contains("script-src https://epub.irisreader.local 'unsafe-inline';"))
        assertFalse(offline.html.contains("script-src https://epub.irisreader.local https:"))

        val consented = HtmlDocumentSanitizer.sanitize(raw, EpubRenderStyle(), allowExternalHttpsOnce = true)
        assertTrue(consented.hasExternalCdnRefs)
        assertTrue(consented.html.contains("script-src https://epub.irisreader.local https: 'unsafe-inline';"))
        assertTrue(consented.html.contains("connect-src 'none';"))
        assertTrue(consented.html.contains("form-action 'none';"))
    }
}
