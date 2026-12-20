package com.iris.reader.core.datastore

enum class FontFileFormat(val extension: String) {
    TTF("ttf"),
    OTF("otf"),
    TTC("ttc"),
}

object FontHeaderValidator {

    /**
     * Validates the first 4 magic bytes of a font file:
     * - TrueType (TTF): `00 01 00 00` or ASCII `true`
     * - OpenType (OTF): ASCII `OTTO`
     * - TrueType Collection (TTC): ASCII `ttcf`
     */
    fun detectFormat(header: ByteArray): FontFileFormat? {
        if (header.size < 4) return null
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF

        return when {
            b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00 -> FontFileFormat.TTF
            b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code -> FontFileFormat.TTF
            b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code -> FontFileFormat.OTF
            b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code -> FontFileFormat.TTC
            else -> null
        }
    }

    fun isValidFontHeader(header: ByteArray): Boolean = detectFormat(header) != null
}
