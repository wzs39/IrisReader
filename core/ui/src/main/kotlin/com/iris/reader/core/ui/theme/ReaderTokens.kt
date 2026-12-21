package com.iris.reader.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.AccentTheme
import com.iris.reader.core.model.ReaderCanvasTheme

enum class HighlightColorKey(val key: String) {
    LEMON("lemon"),
    MINT("mint"),
    SODA_BLUE("soda_blue"),
    PEACH("peach"),
    LILAC("lilac");

    companion object {
        fun fromKey(key: String): HighlightColorKey =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LEMON

        fun fromIndex(index: Int): HighlightColorKey =
            entries.getOrElse(index.coerceIn(0, entries.lastIndex)) { LEMON }
    }
}

@Immutable
data class AccentColorPair(
    val light: Color,
    val dark: Color,
)

@Immutable
data class CanvasPalette(
    val background: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val divider: Color,
    val isDark: Boolean,
)

@Immutable
data class HighlightPalette(
    val lemon: Color,
    val mint: Color,
    val sodaBlue: Color,
    val peach: Color,
    val lilac: Color,
) {
    fun colorFor(key: HighlightColorKey): Color = when (key) {
        HighlightColorKey.LEMON -> lemon
        HighlightColorKey.MINT -> mint
        HighlightColorKey.SODA_BLUE -> sodaBlue
        HighlightColorKey.PEACH -> peach
        HighlightColorKey.LILAC -> lilac
    }

    fun colorFor(key: String): Color = colorFor(HighlightColorKey.fromKey(key))

    fun colorAt(index: Int): Color = colorFor(HighlightColorKey.fromIndex(index))

    fun asMap(): Map<HighlightColorKey, Color> = mapOf(
        HighlightColorKey.LEMON to lemon,
        HighlightColorKey.MINT to mint,
        HighlightColorKey.SODA_BLUE to sodaBlue,
        HighlightColorKey.PEACH to peach,
        HighlightColorKey.LILAC to lilac,
    )
}

@Immutable
data class IrisRadii(
    val cover: Dp = 12.dp,
    val tag: Dp = 8.dp,
    val noteBubble: Dp = 18.dp,
    val card: Dp = 20.dp,
    val sheet: Dp = 24.dp,
    val pill: Dp = 999.dp,
)

@Immutable
data class IrisTokens(
    val isDark: Boolean,
    val isEInkMode: Boolean,
    val background: Color,
    val card: Color,
    val border: Color,
    val borderWidth: Dp,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val hudBackground: Color,
    val hudBorder: Color,
    val elevationShadow: Dp,
    val radii: IrisRadii = IrisRadii(),
    val highlightsLight: HighlightPalette = IrisColorTokens.mildlinerLight,
    val highlightsDark: HighlightPalette = IrisColorTokens.mildlinerDark,
) {
    val mildlinerPalette: HighlightPalette
        get() = if (isDark) highlightsDark else highlightsLight

    fun highlightFor(key: HighlightColorKey, darkCanvas: Boolean = isDark): Color =
        if (darkCanvas) highlightsDark.colorFor(key) else highlightsLight.colorFor(key)

    fun highlightFor(key: String, darkCanvas: Boolean = isDark): Color =
        if (darkCanvas) highlightsDark.colorFor(key) else highlightsLight.colorFor(key)
}

object IrisColorTokens {
    // Shell palettes
    val lightBackground = Color(0xFFF6F8FC)
    val lightCard = Color(0xFFFFFFFF)
    val lightBorder = Color(0xFFEDF0F7)
    val lightTextPrimary = Color(0xFF18191C)
    val lightTextSecondary = Color(0xFF848A99)
    val lightHudBackground = Color(0xDDFDFEFF)
    val lightHudBorder = Color(0x99FFFFFF)

    val darkBackground = Color(0xFF0E0F13)
    val darkCard = Color(0xFF181A20)
    val darkBorder = Color(0xFF262933)
    val darkTextPrimary = Color(0xFFF2F4F8)
    val darkTextSecondary = Color(0xFF7C8291)
    val darkHudBackground = Color(0xCC1B1E26)
    val darkHudBorder = Color(0x33FFFFFF)

    val eInkBackground = Color(0xFFFFFFFF)
    val eInkCard = Color(0xFFFFFFFF)
    val eInkBorder = Color(0xFF18191C)
    val eInkTextPrimary = Color(0xFF18191C)
    val eInkTextSecondary = Color(0xFF4B5563)

    // 4 dopamine-light AccentTheme mappings
    private val accentSeaSaltBlue = AccentColorPair(
        light = Color(0xFF3B82F6),
        dark = Color(0xFF60A5FA),
    )
    private val accentSodaMint = AccentColorPair(
        light = Color(0xFF10B981),
        dark = Color(0xFF34D399),
    )
    private val accentTaroNebula = AccentColorPair(
        light = Color(0xFF7C3AED),
        dark = Color(0xFFA78BFA),
    )
    private val accentPeachPop = AccentColorPair(
        light = Color(0xFFF43F5E),
        dark = Color(0xFFFB7185),
    )

    fun accentPair(theme: AccentTheme): AccentColorPair = when (theme) {
        AccentTheme.SEA_SALT_BLUE -> accentSeaSaltBlue
        AccentTheme.SODA_MINT -> accentSodaMint
        AccentTheme.TARO_NEBULA -> accentTaroNebula
        AccentTheme.PEACH_POP -> accentPeachPop
    }

    fun accentColor(theme: AccentTheme, darkTheme: Boolean): Color {
        val pair = accentPair(theme)
        return if (darkTheme) pair.dark else pair.light
    }

    // 6 eye-care reading canvases + OLED pure black
    private val canvasOatMilk = CanvasPalette(
        background = Color(0xFFF7F5F0),
        textPrimary = Color(0xFF262626),
        textMuted = Color(0xFF7A756D),
        divider = Color(0xFFE6E1D8),
        isDark = false,
    )
    private val canvasSeaSaltMist = CanvasPalette(
        background = Color(0xFFEEF4FA),
        textPrimary = Color(0xFF1E293B),
        textMuted = Color(0xFF64748B),
        divider = Color(0xFFD6E2EF),
        isDark = false,
    )
    private val canvasRicePaper = CanvasPalette(
        background = Color(0xFFFAF4EC),
        textPrimary = Color(0xFF2C2C2C),
        textMuted = Color(0xFF8A8275),
        divider = Color(0xFFE9E0D3),
        isDark = false,
    )
    private val canvasParchment = CanvasPalette(
        background = Color(0xFFF2E7D3),
        textPrimary = Color(0xFF3A2F24),
        textMuted = Color(0xFF8C7B68),
        divider = Color(0xFFDFD0B6),
        isDark = false,
    )
    private val canvasBeanGreen = CanvasPalette(
        background = Color(0xFFCCE8CF),
        textPrimary = Color(0xFF233326),
        textMuted = Color(0xFF5A735E),
        divider = Color(0xFFB3D5B7),
        isDark = false,
    )
    private val canvasInkNight = CanvasPalette(
        background = Color(0xFF1A1A1A),
        textPrimary = Color(0xFFA8A8A8),
        textMuted = Color(0xFF6E6E6E),
        divider = Color(0xFF2A2A2A),
        isDark = true,
    )
    private val canvasOledBlack = CanvasPalette(
        background = Color(0xFF000000),
        textPrimary = Color(0xFFA8A8A8),
        textMuted = Color(0xFF666666),
        divider = Color(0xFF1C1C1E),
        isDark = true,
    )

    fun canvasPalette(theme: ReaderCanvasTheme): CanvasPalette = when (theme) {
        ReaderCanvasTheme.OAT_MILK -> canvasOatMilk
        ReaderCanvasTheme.SEA_SALT_MIST -> canvasSeaSaltMist
        ReaderCanvasTheme.RICE_PAPER -> canvasRicePaper
        ReaderCanvasTheme.PARCHMENT -> canvasParchment
        ReaderCanvasTheme.BEAN_GREEN -> canvasBeanGreen
        ReaderCanvasTheme.INK_NIGHT -> canvasInkNight
        ReaderCanvasTheme.OLED_BLACK -> canvasOledBlack
    }

    // Mildliner pastel dual-mode highlight palette
    val mildlinerLight = HighlightPalette(
        lemon = Color(0xFFFFF0A6),
        mint = Color(0xFFC3F3D8),
        sodaBlue = Color(0xFFC7E5FF),
        peach = Color(0xFFFFD4E0),
        lilac = Color(0xFFE5D4FF),
    )

    val mildlinerDark = HighlightPalette(
        lemon = Color(0xFF5E5019),
        mint = Color(0xFF1C4B36),
        sodaBlue = Color(0xFF1D3F61),
        peach = Color(0xFF5E2538),
        lilac = Color(0xFF3D2763),
    )

    fun highlightPalette(isDarkCanvas: Boolean): HighlightPalette =
        if (isDarkCanvas) mildlinerDark else mildlinerLight

    fun createIrisTokens(
        accentTheme: AccentTheme,
        darkTheme: Boolean,
        isEInkMode: Boolean,
        dynamicAccentOverride: Color? = null,
    ): IrisTokens {
        if (isEInkMode) {
            return IrisTokens(
                isDark = false,
                isEInkMode = true,
                background = eInkBackground,
                card = eInkCard,
                border = eInkBorder,
                borderWidth = 1.dp,
                textPrimary = eInkTextPrimary,
                textSecondary = eInkTextSecondary,
                accent = eInkTextPrimary,
                accentSoft = Color(0xFFE5E7EB),
                onAccent = Color.White,
                hudBackground = eInkCard,
                hudBorder = eInkBorder,
                elevationShadow = 0.dp,
            )
        }

        val resolvedAccent = dynamicAccentOverride ?: accentColor(accentTheme, darkTheme)
        val accentSoft = resolvedAccent.copy(alpha = if (darkTheme) 0.22f else 0.14f)
        val onAccent = if (darkTheme) Color(0xFF0E0F13) else Color.White

        return if (darkTheme) {
            IrisTokens(
                isDark = true,
                isEInkMode = false,
                background = darkBackground,
                card = darkCard,
                border = darkBorder,
                borderWidth = 1.dp,
                textPrimary = darkTextPrimary,
                textSecondary = darkTextSecondary,
                accent = resolvedAccent,
                accentSoft = accentSoft,
                onAccent = onAccent,
                hudBackground = darkHudBackground,
                hudBorder = darkHudBorder,
                elevationShadow = 12.dp,
            )
        } else {
            IrisTokens(
                isDark = false,
                isEInkMode = false,
                background = lightBackground,
                card = lightCard,
                border = lightBorder,
                borderWidth = 1.dp,
                textPrimary = lightTextPrimary,
                textSecondary = lightTextSecondary,
                accent = resolvedAccent,
                accentSoft = accentSoft,
                onAccent = onAccent,
                hudBackground = lightHudBackground,
                hudBorder = lightHudBorder,
                elevationShadow = 10.dp,
            )
        }
    }

    /** Pure-Kotlin hex color parser supporting `#RRGGBB` and `#AARRGGBB` (JVM unit-test safe). */
    fun parseHexColorOrNull(hex: String?): Color? {
        if (hex.isNullOrBlank()) return null
        val cleaned = hex.trim().removePrefix("#")
        return when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.let { rgb -> Color(0xFF000000L or rgb) }
            8 -> cleaned.toLongOrNull(16)?.let { argb -> Color(argb) }
            else -> null
        }
    }
}

fun TextStyle.tabularNumbers(): TextStyle = copy(fontFeatureSettings = "tnum")

val LocalIrisTokens = staticCompositionLocalOf {
    IrisColorTokens.createIrisTokens(
        accentTheme = AccentTheme.SEA_SALT_BLUE,
        darkTheme = false,
        isEInkMode = false,
    )
}
