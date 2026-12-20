package com.iris.reader.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.core.ui.theme.LocalIrisTokens

/**
 * Draws an ultra-soft radial mesh glow near the top using the active book's dominant color
 * (falling back to the current theme accent). Automatically disabled in E-Ink mode.
 */
@Composable
fun MeshGlowBackground(
    modifier: Modifier = Modifier,
    dominantColorHex: Long? = null,
    dominantColorHexString: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val resolvedGlowColor = when {
        dominantColorHex != null -> Color(dominantColorHex)
        else -> IrisColorTokens.parseHexColorOrNull(dominantColorHexString) ?: tokens.accent
    }
    val glowAlpha = if (tokens.isDark) 0.24f else 0.18f

    Box(
        modifier = modifier
            .background(tokens.background)
            .then(
                if (tokens.isEInkMode) {
                    Modifier
                } else {
                    Modifier.drawBehind {
                        val primaryCenter = Offset(size.width * 0.22f, size.height * 0.14f)
                        val primaryRadius = maxOf(size.width, size.height) * 0.85f
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    resolvedGlowColor.copy(alpha = glowAlpha),
                                    Color.Transparent,
                                ),
                                center = primaryCenter,
                                radius = primaryRadius,
                            ),
                        )

                        val secondaryCenter = Offset(size.width * 0.88f, size.height * 0.06f)
                        val secondaryRadius = maxOf(size.width, size.height) * 0.65f
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    tokens.accent.copy(alpha = glowAlpha * 0.65f),
                                    Color.Transparent,
                                ),
                                center = secondaryCenter,
                                radius = secondaryRadius,
                            ),
                        )
                    }
                },
            ),
        content = content,
    )
}
