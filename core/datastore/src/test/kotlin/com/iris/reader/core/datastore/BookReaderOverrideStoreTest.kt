package com.iris.reader.core.datastore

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
}
