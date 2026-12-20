package com.iris.reader.core.datastore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FontHeaderValidatorTest {

    @Test
    fun acceptsValidTtfOtfAndTtcHeaders() {
        val ttfNumeric = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x00, 0x0F)
        assertEquals(FontFileFormat.TTF, FontHeaderValidator.detectFormat(ttfNumeric))
        assertTrue(FontHeaderValidator.isValidFontHeader(ttfNumeric))

        val ttfTrue = "true1234".toByteArray(Charsets.US_ASCII)
        assertEquals(FontFileFormat.TTF, FontHeaderValidator.detectFormat(ttfTrue))

        val otf = "OTTO0000".toByteArray(Charsets.US_ASCII)
        assertEquals(FontFileFormat.OTF, FontHeaderValidator.detectFormat(otf))

        val ttc = "ttcf0000".toByteArray(Charsets.US_ASCII)
        assertEquals(FontFileFormat.TTC, FontHeaderValidator.detectFormat(ttc))
    }

    @Test
    fun rejectsSpoofedAndTruncatedHeaders() {
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A)
        assertNull(FontHeaderValidator.detectFormat(pngHeader))
        assertFalse(FontHeaderValidator.isValidFontHeader(pngHeader))

        val textHeader = "not a font".toByteArray(Charsets.UTF_8)
        assertNull(FontHeaderValidator.detectFormat(textHeader))

        assertNull(FontHeaderValidator.detectFormat(byteArrayOf(0x00, 0x01)))
        assertNull(FontHeaderValidator.detectFormat(ByteArray(0)))
    }
}
