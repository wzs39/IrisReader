package com.iris.reader.engine.text.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.engine.text.interaction.ReadingGestureZone

val LocalVolumeKeyRegistrar = staticCompositionLocalOf<(((KeyEvent) -> Boolean)?) -> Unit> { {} }

fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

fun handleVolumeKeyEvent(
    keyCode: Int,
    action: Int,
    enabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
): Boolean {
    if (!enabled) return false
    return when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> {
            if (action == KeyEvent.ACTION_DOWN) onPrevious()
            true
        }
        KeyEvent.KEYCODE_VOLUME_DOWN -> {
            if (action == KeyEvent.ACTION_DOWN) onNext()
            true
        }
        else -> false
    }
}

fun Modifier.volumeKeyPageTurn(
    enabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
): Modifier = onPreviewKeyEvent { keyEvent ->
    val native = keyEvent.nativeKeyEvent
    handleVolumeKeyEvent(
        keyCode = native.keyCode,
        action = native.action,
        enabled = enabled,
        onPrevious = onPrevious,
        onNext = onNext,
    )
}

@Composable
fun ReaderSystemEffect(
    keepScreenOn: Boolean,
    orientationLock: ScreenOrientationLock,
    brightnessOverride: Float?,
) {
    val context = LocalContext.current
    val activity = findActivity(context)

    LaunchedEffect(activity, keepScreenOn) {
        val window = activity?.window ?: return@LaunchedEffect
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    LaunchedEffect(activity, orientationLock) {
        val act = activity ?: return@LaunchedEffect
        act.requestedOrientation = when (orientationLock) {
            ScreenOrientationLock.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientationLock.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            ScreenOrientationLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    LaunchedEffect(activity, brightnessOverride) {
        val window = activity?.window ?: return@LaunchedEffect
        val params = window.attributes
        params.screenBrightness = brightnessOverride?.coerceIn(
            ReadingGestureZone.MIN_BRIGHTNESS,
            ReadingGestureZone.MAX_BRIGHTNESS,
        ) ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = params
    }

    DisposableEffect(activity) {
        onDispose {
            val act = activity ?: return@onDispose
            val window = act.window
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val params = window.attributes
            params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = params
            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
}
