package com.iris.reader.engine.text

import com.iris.reader.engine.text.epub.EpubCssSanitizer
import com.iris.reader.engine.text.epub.EpubRenderStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubCssSanitizerTest {

    private val dirtyHtml = """
        <html>
          <head>
            <style>
              @import url('https://evil.example/track.css');
              p { color: #000000; background-color: #ffffff; letter-spacing: 0.5px; }
            </style>
            <link rel="stylesheet" href="https://cdn.example/remote.css"/>
            <link rel="stylesheet" href="book.css"/>
            <script>alert('xss')</script>
          </head>
          <body>
            <p style="color: #000000; background: #fff; font-size: 9px;" onclick="steal()">黑字段落</p>
            <img src="images/pic.jpg"/>
            <img src="https://tracker.example/pixel.gif"/>
            <a href="javascript:alert(1)">bad link</a>
            <table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr></table>
          </body>
        </html>
    """.trimIndent()

    @Test
    fun overrideModeSanitizesScriptsRemotesDarkColorsTablesAndImages() {
        val out = EpubCssSanitizer.sanitize(
            rawHtml = dirtyHtml,
            style = EpubRenderStyle(
                backgroundColorHex = "#1A1A1A",
                textColorHex = "#A8A8A8",
                isDarkCanvas = true,
                overrideBookStyles = true,
                customFontFamily = "LXGW WenKai",
            ),
        )

        assertFalse(out.contains("<script", ignoreCase = true))
        assertFalse(out.contains("onclick=", ignoreCase = true))
        assertFalse(out.contains("javascript:", ignoreCase = true))
        assertFalse(out.contains("tracker.example", ignoreCase = true))
        assertFalse(out.contains("cdn.example", ignoreCase = true))
        assertFalse(out.contains("evil.example", ignoreCase = true))

        // Local stylesheet and image preserved
        assertTrue(out.contains("book.css"))
        assertTrue(out.contains("images/pic.jpg"))

        // Table wrapped & image overflow guard injected
        assertTrue(out.contains("""class="iris-table-scroll""""))
        assertTrue(out.contains("max-width: 100% !important"))

        // Strict offline CSP meta injected and locked to local virtual host
        assertTrue(out.contains("Content-Security-Policy"))
        assertTrue(out.contains("default-src https://epub.irisreader.local data:"))

        // Dark mode overrides black text/white background and sets font fallback chain
        assertFalse(out.contains("style=\"color: #000000"))
        assertTrue(out.contains("color: #A8A8A8 !important"))
        assertTrue(out.contains("background-color: #1A1A1A !important"))
        assertTrue(out.contains("LXGW WenKai"))
        assertTrue(out.contains("brightness(0.84)"))
    }

    @Test
    fun preserveBookStyleModeKeepsOriginalStylesButRetainsSafetyAndOverflowGuards() {
        val out = EpubCssSanitizer.sanitize(
            rawHtml = dirtyHtml,
            style = EpubRenderStyle(
                overrideBookStyles = false,
            ),
        )

        // Security & overflow guards remain mandatory
        assertFalse(out.contains("<script", ignoreCase = true))
        assertFalse(out.contains("onclick=", ignoreCase = true))
        assertFalse(out.contains("tracker.example", ignoreCase = true))
        assertTrue(out.contains("""class="iris-table-scroll""""))
        assertTrue(out.contains("max-width: 100% !important"))

        // Original inline styling preserved when override is disabled
        assertTrue(out.contains("color: #000000"))
        assertTrue(out.contains("font-size: 9px"))
    }
}
