package com.iris.reader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorTest {

    @Test
    fun textLocatorRoundTrip() {
        val original: Locator = TextLocator(
            chapterIndex = 12,
            charOffset = 408,
            quoteSnippet = "你好，世界",
        )
        val encoded = LocatorJson.encode(original)
        assertTrue(encoded.contains("\"type\":\"text\""))
        assertTrue(encoded.contains("\"version\":1"))

        val decoded = LocatorJson.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun pdfLocatorRoundTrip() {
        val original: Locator = PdfLocator(
            pageIndex = 42,
            normX = 0.12f,
            normY = 0.25f,
            normW = 0.7f,
            normH = 0.15f,
            quoteSnippet = "Theorem 3.2",
        )
        val encoded = LocatorJson.encode(original)
        assertTrue(encoded.contains("\"type\":\"pdf\""))

        val decoded = LocatorJson.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun comicLocatorRoundTrip() {
        val original: Locator = ComicLocator(
            pageIndex = 7,
            pinX = 0.5f,
            pinY = 0.8f,
        )
        val encoded = LocatorJson.encode(original)
        assertTrue(encoded.contains("\"type\":\"comic\""))

        val decoded = LocatorJson.decode(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun ignoresUnknownForwardCompatibleFields() {
        val raw = """{"type":"text","version":2,"chapterIndex":3,"charOffset":99,"quoteSnippet":"abc","futureField":true}"""
        val decoded = LocatorJson.decode(raw)
        assertEquals(
            TextLocator(
                chapterIndex = 3,
                charOffset = 99,
                quoteSnippet = "abc",
                version = 2,
            ),
            decoded,
        )
    }

    @Test
    fun decodeOrNullReturnsNullOnBlankOrInvalidJson() {
        assertNull(LocatorJson.decodeOrNull(null))
        assertNull(LocatorJson.decodeOrNull("   "))
        assertNull(LocatorJson.decodeOrNull("{broken"))
    }
}
