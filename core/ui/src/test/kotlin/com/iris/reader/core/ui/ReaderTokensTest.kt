package com.iris.reader.core.ui

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.AccentTheme
import com.iris.reader.core.model.ReaderCanvasTheme
import com.iris.reader.core.ui.theme.HighlightColorKey
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.core.ui.theme.IrisMotionSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTokensTest {

    @Test
    fun allAccentThemesHaveOpaqueLightAndDarkColors() {
        for (theme in AccentTheme.entries) {
            val pair = IrisColorTokens.accentPair(theme)
            assertEquals("Light alpha for $theme", 1f, pair.light.alpha, 0.0001f)
            assertEquals("Dark alpha for $theme", 1f, pair.dark.alpha, 0.0001f)
            assertNotEquals("Light/dark should differ for $theme", pair.light, pair.dark)
        }

        assertEquals(Color(0xFF3B82F6), IrisColorTokens.accentColor(AccentTheme.SEA_SALT_BLUE, darkTheme = false))
        assertEquals(Color(0xFF60A5FA), IrisColorTokens.accentColor(AccentTheme.SEA_SALT_BLUE, darkTheme = true))
        assertEquals(Color(0xFF10B981), IrisColorTokens.accentColor(AccentTheme.SODA_MINT, darkTheme = false))
        assertEquals(Color(0xFF34D399), IrisColorTokens.accentColor(AccentTheme.SODA_MINT, darkTheme = true))
        assertEquals(Color(0xFF7C3AED), IrisColorTokens.accentColor(AccentTheme.TARO_NEBULA, darkTheme = false))
        assertEquals(Color(0xFFA78BFA), IrisColorTokens.accentColor(AccentTheme.TARO_NEBULA, darkTheme = true))
        assertEquals(Color(0xFFF43F5E), IrisColorTokens.accentColor(AccentTheme.PEACH_POP, darkTheme = false))
        assertEquals(Color(0xFFFB7185), IrisColorTokens.accentColor(AccentTheme.PEACH_POP, darkTheme = true))
    }

    @Test
    fun allReaderCanvasesHaveOpaqueColorsAndCorrectPolarity() {
        for (canvas in ReaderCanvasTheme.entries) {
            val p = IrisColorTokens.canvasPalette(canvas)
            assertEquals(1f, p.background.alpha, 0.0001f)
            assertEquals(1f, p.textPrimary.alpha, 0.0001f)
            assertEquals(1f, p.textMuted.alpha, 0.0001f)
            assertNotEquals(p.background, p.textPrimary)
        }

        assertFalse(IrisColorTokens.canvasPalette(ReaderCanvasTheme.OAT_MILK).isDark)
        assertFalse(IrisColorTokens.canvasPalette(ReaderCanvasTheme.SEA_SALT_MIST).isDark)
        assertFalse(IrisColorTokens.canvasPalette(ReaderCanvasTheme.RICE_PAPER).isDark)
        assertFalse(IrisColorTokens.canvasPalette(ReaderCanvasTheme.PARCHMENT).isDark)
        assertFalse(IrisColorTokens.canvasPalette(ReaderCanvasTheme.BEAN_GREEN).isDark)
        assertTrue(IrisColorTokens.canvasPalette(ReaderCanvasTheme.INK_NIGHT).isDark)
        assertTrue(IrisColorTokens.canvasPalette(ReaderCanvasTheme.OLED_BLACK).isDark)
        assertEquals(Color(0xFF000000), IrisColorTokens.canvasPalette(ReaderCanvasTheme.OLED_BLACK).background)
    }

    @Test
    fun mildlinerHighlightsAreOpaqueDistinctAndDualMode() {
        val light = IrisColorTokens.highlightPalette(isDarkCanvas = false).asMap()
        val dark = IrisColorTokens.highlightPalette(isDarkCanvas = true).asMap()

        assertEquals(HighlightColorKey.entries.size, light.size)
        assertEquals(HighlightColorKey.entries.size, dark.size)
        assertEquals(HighlightColorKey.entries.size, light.values.toSet().size)
        assertEquals(HighlightColorKey.entries.size, dark.values.toSet().size)

        for (key in HighlightColorKey.entries) {
            assertEquals(1f, light.getValue(key).alpha, 0.0001f)
            assertEquals(1f, dark.getValue(key).alpha, 0.0001f)
            assertNotEquals(light.getValue(key), dark.getValue(key))
        }
        assertEquals(HighlightColorKey.LEMON, HighlightColorKey.fromKey("unknown_key"))
    }

    @Test
    fun eInkModeOverridesShellTokensAndDisablesMotion() {
        val tokens = IrisColorTokens.createIrisTokens(
            accentTheme = AccentTheme.PEACH_POP,
            darkTheme = true,
            isEInkMode = true,
        )
        assertTrue(tokens.isEInkMode)
        assertFalse(tokens.isDark)
        assertEquals(Color(0xFFFFFFFF), tokens.background)
        assertEquals(Color(0xFFFFFFFF), tokens.card)
        assertEquals(Color(0xFF18191C), tokens.border)
        assertEquals(1.dp, tokens.borderWidth)
        assertEquals(0.dp, tokens.elevationShadow)

        assertTrue(IrisMotionSpec.bouncySpring<Float>(isEInkMode = true) is SnapSpec)
        assertTrue(IrisMotionSpec.bouncySpring<Float>(isEInkMode = false) is SpringSpec)
        assertEquals(1f, IrisMotionSpec.targetPressScale(isPressed = true, isEInkMode = true), 0.0001f)
        assertEquals(
            IrisMotionSpec.BOUNCE_PRESSED_SCALE,
            IrisMotionSpec.targetPressScale(isPressed = true, isEInkMode = false),
            0.0001f,
        )
    }

    @Test
    fun parseHexColorHandlesValidAndInvalidInputs() {
        assertEquals(Color(0xFF3B82F6), IrisColorTokens.parseHexColorOrNull("#3B82F6"))
        assertEquals(Color(0x803B82F6), IrisColorTokens.parseHexColorOrNull("#803B82F6"))
        assertEquals(Color(0xFF10B981), IrisColorTokens.parseHexColorOrNull("10b981"))
        assertNull(IrisColorTokens.parseHexColorOrNull(null))
        assertNull(IrisColorTokens.parseHexColorOrNull(""))
        assertNull(IrisColorTokens.parseHexColorOrNull("#123"))
        assertNull(IrisColorTokens.parseHexColorOrNull("#ZZZZZZ"))
    }
}
