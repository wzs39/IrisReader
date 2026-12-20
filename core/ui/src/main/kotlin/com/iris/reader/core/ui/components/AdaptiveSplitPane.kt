package com.iris.reader.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iris.reader.core.ui.theme.LocalIrisTokens

/**
 * Responsive layout shell: single pane on compact screens (< 600dp),
 * side-by-side dual pane on tablets / foldables (>= 600dp).
 */
@Composable
fun AdaptiveSplitPane(
    primaryPane: @Composable () -> Unit,
    secondaryPane: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    showSecondaryOnCompact: Boolean = false,
    primaryWeight: Float = 0.56f,
    compactBreakpoint: Dp = 600.dp,
) {
    val tokens = LocalIrisTokens.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (maxWidth >= compactBreakpoint) {
            val safePrimary = primaryWeight.coerceIn(0.25f, 0.8f)
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(safePrimary)
                        .fillMaxHeight(),
                ) {
                    primaryPane()
                }
                Box(
                    modifier = Modifier
                        .width(tokens.borderWidth)
                        .fillMaxHeight()
                        .background(tokens.border),
                )
                Box(
                    modifier = Modifier
                        .weight(1f - safePrimary)
                        .fillMaxHeight(),
                ) {
                    secondaryPane()
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                if (showSecondaryOnCompact) {
                    secondaryPane()
                } else {
                    primaryPane()
                }
            }
        }
    }
}
