package com.iris.reader.core.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role

val LocalEInkMode = staticCompositionLocalOf { false }

object IrisMotionSpec {
    const val DEFAULT_DAMPING_RATIO: Float = 0.72f
    const val DEFAULT_STIFFNESS: Float = Spring.StiffnessMediumLow
    const val BOUNCE_PRESSED_SCALE: Float = 0.96f

    fun <T> bouncySpring(
        isEInkMode: Boolean,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (isEInkMode) {
        snap()
    } else {
        spring(
            dampingRatio = DEFAULT_DAMPING_RATIO,
            stiffness = DEFAULT_STIFFNESS,
            visibilityThreshold = visibilityThreshold,
        )
    }

    fun targetPressScale(isPressed: Boolean, isEInkMode: Boolean): Float =
        if (isPressed && !isEInkMode) BOUNCE_PRESSED_SCALE else 1f
}

fun Modifier.bounceClickable(
    enabled: Boolean = true,
    hapticEnabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val isEInkMode = LocalEInkMode.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = IrisMotionSpec.targetPressScale(isPressed = isPressed && enabled, isEInkMode = isEInkMode),
        animationSpec = IrisMotionSpec.bouncySpring(isEInkMode = isEInkMode),
        label = "iris_bounce_scale",
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = {
                if (hapticEnabled && !isEInkMode) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            },
        )
}
