package com.iris.reader.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iris.reader.core.ui.theme.LocalIrisTokens

/**
 * Reusable frosted floating HUD / bubble surface.
 * Automatically falls back to pure white + solid 1dp border + zero shadow in E-Ink mode.
 */
@Composable
fun GlassHudSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(LocalIrisTokens.current.radii.noteBubble),
    containerColor: Color = LocalIrisTokens.current.hudBackground,
    borderColor: Color = LocalIrisTokens.current.hudBorder,
    borderWidth: Dp = LocalIrisTokens.current.borderWidth,
    shadowElevation: Dp = LocalIrisTokens.current.elevationShadow,
    content: @Composable () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val resolvedColor = if (tokens.isEInkMode) tokens.card else containerColor
    val resolvedBorder = if (tokens.isEInkMode) tokens.border else borderColor
    val resolvedElevation = if (tokens.isEInkMode) 0.dp else shadowElevation

    Surface(
        modifier = modifier,
        shape = shape,
        color = resolvedColor,
        border = BorderStroke(borderWidth, resolvedBorder),
        shadowElevation = resolvedElevation,
        content = content,
    )
}
