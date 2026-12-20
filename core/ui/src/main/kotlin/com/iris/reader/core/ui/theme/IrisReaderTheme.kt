package com.iris.reader.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.reader.core.model.AccentTheme

val IrisTypography: Typography = Typography(
    displaySmall = TextStyle(
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val IrisShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun IrisReaderTheme(
    accentTheme: AccentTheme = AccentTheme.SEA_SALT_BLUE,
    darkTheme: Boolean = isSystemInDarkTheme(),
    useDynamicColor: Boolean = false,
    isEInkMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val effectiveDark = darkTheme && !isEInkMode

    val dynamicScheme: ColorScheme? = remember(context, effectiveDark, useDynamicColor, isEInkMode) {
        if (useDynamicColor && !isEInkMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (effectiveDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            null
        }
    }

    val tokens = remember(accentTheme, effectiveDark, isEInkMode, dynamicScheme) {
        IrisColorTokens.createIrisTokens(
            accentTheme = accentTheme,
            darkTheme = effectiveDark,
            isEInkMode = isEInkMode,
            dynamicAccentOverride = dynamicScheme?.primary,
        )
    }

    val colorScheme = remember(tokens, effectiveDark) {
        if (tokens.isEInkMode) {
            lightColorScheme(
                primary = tokens.textPrimary,
                onPrimary = Color.White,
                primaryContainer = tokens.accentSoft,
                onPrimaryContainer = tokens.textPrimary,
                secondary = tokens.textSecondary,
                onSecondary = Color.White,
                background = tokens.background,
                onBackground = tokens.textPrimary,
                surface = tokens.card,
                onSurface = tokens.textPrimary,
                surfaceVariant = tokens.card,
                onSurfaceVariant = tokens.textSecondary,
                outline = tokens.border,
                outlineVariant = tokens.border,
            )
        } else if (effectiveDark) {
            darkColorScheme(
                primary = tokens.accent,
                onPrimary = tokens.onAccent,
                primaryContainer = tokens.accentSoft,
                onPrimaryContainer = tokens.textPrimary,
                secondary = tokens.accent,
                onSecondary = tokens.onAccent,
                background = tokens.background,
                onBackground = tokens.textPrimary,
                surface = tokens.card,
                onSurface = tokens.textPrimary,
                surfaceVariant = Color(0xFF20232C),
                onSurfaceVariant = tokens.textSecondary,
                outline = tokens.border,
                outlineVariant = tokens.border,
            )
        } else {
            lightColorScheme(
                primary = tokens.accent,
                onPrimary = tokens.onAccent,
                primaryContainer = tokens.accentSoft,
                onPrimaryContainer = tokens.textPrimary,
                secondary = tokens.accent,
                onSecondary = tokens.onAccent,
                background = tokens.background,
                onBackground = tokens.textPrimary,
                surface = tokens.card,
                onSurface = tokens.textPrimary,
                surfaceVariant = Color(0xFFEEF2F9),
                onSurfaceVariant = tokens.textSecondary,
                outline = tokens.border,
                outlineVariant = tokens.border,
            )
        }
    }

    CompositionLocalProvider(
        LocalIrisTokens provides tokens,
        LocalEInkMode provides isEInkMode,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = IrisTypography,
            shapes = IrisShapes,
            content = content,
        )
    }
}
