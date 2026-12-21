package com.iris.reader.core.datastore

import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfCropMargins
import com.iris.reader.core.model.PdfOddEvenCropProfile
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.model.ReplaceRule
import com.iris.reader.core.model.ScreenOrientationLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookReaderOverrideStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun bookOverrideTakesPrecedenceAndUnsetFieldsFallbackToGlobal() {
        val store = BookReaderOverrideStore(tempFolder.newFolder("overrides"))
        val globalRule = ReplaceRule(id = "g1", name = "Global", pattern = "AD", replacement = "")
        val bookRule = ReplaceRule(id = "b1", name = "Book", pattern = "FOO", replacement = "BAR")
        val globalPrefs = UserPreferences(
            overrideBookStyles = true,
            mergeHardLineBreaks = false,
            screenOrientationLock = ScreenOrientationLock.SYSTEM,
            globalReplaceRulesJson = Json.encodeToString(listOf(globalRule)),
        )

        store.updateOverride("book-1") {
            it.copy(
                manualCharsetName = "GB18030",
                overrideBookStyles = false,
                bookReplaceRules = listOf(bookRule),
            )
        }

        val effective = store.resolveEffectiveSettings("book-1", globalPrefs)
        assertEquals("GB18030", effective.manualCharsetName)
        assertFalse(effective.overrideBookStyles)
        // Unset fields fall back to global preferences
        assertEquals(false, effective.mergeHardLineBreaks)
        assertEquals(ScreenOrientationLock.SYSTEM, effective.screenOrientationLock)
        assertEquals(2, effective.combinedReplaceRules.size)
        assertEquals("b1", effective.combinedReplaceRules.first().id)
        assertEquals("book-1", effective.combinedReplaceRules.first().scopeBookId)
        assertNull(effective.combinedReplaceRules.last().scopeBookId)
    }

    @Test
    fun resetBookOverridesClearsAllOverridesCleanly() {
        val store = BookReaderOverrideStore(tempFolder.newFolder("overrides_reset"))
        store.updateOverride("book-2") {
            it.copy(
                manualCharsetName = "GBK",
                mergeHardLineBreaks = true,
                screenOrientationLock = ScreenOrientationLock.LANDSCAPE,
            )
        }

        store.resetBookOverrides("book-2")

        val cleared = store.getOverride("book-2")
        assertNull(cleared.manualCharsetName)
        assertNull(cleared.overrideBookStyles)
        assertNull(cleared.mergeHardLineBreaks)
        assertNull(cleared.screenOrientationLock)
        assertTrue(cleared.bookReplaceRules.isEmpty())
    }

    @Test
    fun comicOverridesTakePrecedenceAndResetRestoresGlobalDefaults() {
        val store = BookReaderOverrideStore(tempFolder.newFolder("overrides_comic"))
        val globalPrefs = UserPreferences(
            comicReadingMode = ComicReadingMode.WEBTOON,
            comicAutoCropBorders = false,
            comicDualPageInLandscape = true,
            comicCoverPageOffset = true,
            comicCanvasBackground = ComicCanvasBackground.PURE_BLACK,
            screenOrientationLock = ScreenOrientationLock.SYSTEM,
        )

        store.updateOverride("comic-1") {
            it.copy(
                comicReadingMode = ComicReadingMode.RTL,
                comicAutoCropBorders = true,
                comicCanvasBackground = ComicCanvasBackground.CHARCOAL,
                screenOrientationLock = ScreenOrientationLock.LANDSCAPE,
            )
        }

        val overridden = store.resolveEffectiveComicSettings("comic-1", globalPrefs)
        assertEquals(ComicReadingMode.RTL, overridden.readingMode)
        assertTrue(overridden.autoCropBorders)
        assertEquals(ComicCanvasBackground.CHARCOAL, overridden.canvasBackground)
        assertEquals(ScreenOrientationLock.LANDSCAPE, overridden.screenOrientationLock)
        // Unset comic fields fall back to global preferences
        assertTrue(overridden.dualPageInLandscape)
        assertTrue(overridden.coverPageOffset)

        val generalResolved = store.resolveEffectiveSettings("comic-1", globalPrefs)
        assertEquals(ComicReadingMode.RTL, generalResolved.comicReadingMode)
        assertTrue(generalResolved.comicAutoCropBorders)
        assertEquals(ComicCanvasBackground.CHARCOAL, generalResolved.comicCanvasBackground)

        store.resetBookOverrides("comic-1")

        val reset = store.resolveEffectiveComicSettings("comic-1", globalPrefs)
        assertEquals(ComicReadingMode.WEBTOON, reset.readingMode)
        assertFalse(reset.autoCropBorders)
        assertTrue(reset.dualPageInLandscape)
        assertTrue(reset.coverPageOffset)
        assertEquals(ComicCanvasBackground.PURE_BLACK, reset.canvasBackground)
        assertEquals(ScreenOrientationLock.SYSTEM, reset.screenOrientationLock)

        val rawCleared = store.getOverride("comic-1")
        assertNull(rawCleared.comicReadingMode)
        assertNull(rawCleared.comicAutoCropBorders)
        assertNull(rawCleared.comicDualPageInLandscape)
        assertNull(rawCleared.comicCoverPageOffset)
        assertNull(rawCleared.comicCanvasBackground)
    }

    @Test
    fun pdfOverridesIncludingOddEvenCropTakePrecedenceAndResetCleanly() {
        val store = BookReaderOverrideStore(tempFolder.newFolder("overrides_pdf"))
        val globalPrefs = UserPreferences(
            pdfReadingMode = PdfReadingMode.ORIGINAL,
            pdfColorFilterMode = PdfColorFilterMode.ORIGINAL,
            pdfFollowSystemDarkFilter = true,
            pdfDualColumnOverlap = 0.10f,
        )
        val customCrop = PdfOddEvenCropProfile(
            oddMargins = PdfCropMargins(0.12f, 0.08f, 0.94f, 0.92f),
            evenMargins = PdfCropMargins(0.06f, 0.08f, 0.88f, 0.92f),
        )

        store.updateOverride("pdf-1") {
            it.copy(
                pdfReadingMode = PdfReadingMode.DUAL_COLUMN,
                pdfColorFilterMode = PdfColorFilterMode.NIGHT_SOFT_INVERT,
                pdfCustomOddEvenCrop = customCrop,
                pdfDualColumnOverlap = 0.16f,
            )
        }

        val overridden = store.resolveEffectivePdfSettings("pdf-1", globalPrefs)
        assertEquals(PdfReadingMode.DUAL_COLUMN, overridden.readingMode)
        assertEquals(PdfColorFilterMode.NIGHT_SOFT_INVERT, overridden.colorFilterMode)
        assertEquals(customCrop, overridden.customOddEvenCrop)
        assertEquals(0.16f, overridden.dualColumnOverlap, 0.0001f)
        assertTrue(overridden.followSystemDarkFilter)

        store.resetBookOverrides("pdf-1")

        val reset = store.resolveEffectivePdfSettings("pdf-1", globalPrefs)
        assertEquals(PdfReadingMode.ORIGINAL, reset.readingMode)
        assertEquals(PdfColorFilterMode.ORIGINAL, reset.colorFilterMode)
        assertNull(reset.customOddEvenCrop)
        assertEquals(0.10f, reset.dualColumnOverlap, 0.0001f)

        val rawCleared = store.getOverride("pdf-1")
        assertNull(rawCleared.pdfReadingMode)
        assertNull(rawCleared.pdfColorFilterMode)
        assertNull(rawCleared.pdfCustomOddEvenCrop)
        assertNull(rawCleared.pdfDualColumnOverlap)
    }
}
