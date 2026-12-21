package com.iris.reader.engine.comic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.engine.comic.interaction.ComicGestureMapper
import com.iris.reader.engine.comic.interaction.ComicLongPressEvent
import com.iris.reader.engine.comic.interaction.ComicTapAction
import com.iris.reader.engine.comic.source.ComicPageDimensions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.merge
import kotlin.math.abs

@Composable
fun ComicReaderCanvas(
    totalPages: Int,
    currentPageIndex: Int,
    jumpVersion: Int,
    readingMode: ComicReadingMode,
    dualPageInLandscape: Boolean,
    coverPageOffset: Boolean,
    autoCropBorders: Boolean,
    canvasBackground: ComicCanvasBackground,
    pageStates: Map<Int, ComicPageSlotState>,
    pageDimensions: Map<Int, ComicPageDimensions>,
    initialBrightness: Float,
    externalPageTurnCommands: Flow<PageTurnDirection> = emptyFlow(),
    onRequestPage: (Int) -> Unit,
    onRequestPrefetch: (Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onRetryPage: (Int) -> Unit,
    onToggleHud: () -> Unit,
    onBrightnessChanged: (Float) -> Unit,
    onLongPressPin: (ComicLongPressEvent) -> Unit,
    modifier: Modifier = Modifier,
    bookNotes: List<NoteAnnotation> = emptyList(),
    onAnnotationTapped: (NoteAnnotation) -> Unit = {},
) {
    val isEInkMode = LocalEInkMode.current
    val bgColor = canvasBackground.toComposeColor(isEInkMode)
    val density = LocalDensity.current.density

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var brightness by remember { mutableFloatStateOf(initialBrightness.coerceIn(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.MAX_BRIGHTNESS)) }

    LaunchedEffect(initialBrightness) {
        brightness = initialBrightness.coerceIn(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.MAX_BRIGHTNESS)
    }

    val tapTurnCommands = remember { MutableSharedFlow<PageTurnDirection>(extraBufferCapacity = 8) }
    val mergedTurnCommands = remember(externalPageTurnCommands, tapTurnCommands) {
        merge(externalPageTurnCommands, tapTurnCommands)
    }

    val latestReadingMode by rememberUpdatedState(readingMode)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)
    val latestOnBrightnessChanged by rememberUpdatedState(onBrightnessChanged)

    val handleTap: (Offset) -> Unit = remember(viewportSize) {
        { tapOffset ->
            val action = ComicGestureMapper.mapTapToAction(
                tapX = tapOffset.x,
                viewportWidth = viewportSize.width.toFloat(),
                readingMode = latestReadingMode,
            )
            when (action) {
                ComicTapAction.TOGGLE_HUD -> latestOnToggleHud()
                ComicTapAction.PREVIOUS,
                ComicTapAction.NEXT,
                -> {
                    ComicGestureMapper.toPageTurnDirection(action)?.let { direction ->
                        tapTurnCommands.tryEmit(direction)
                    }
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { viewportSize = it }
            .pointerInput(density) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val vw = viewportSize.width.toFloat()
                    val vh = viewportSize.height.toFloat()
                    if (!ReadingGestureZone.isInBrightnessSafeBand(down.position.x, vw, density)) {
                        return@awaitEachGesture
                    }

                    var dragDecided = false
                    var trackingBrightness = false
                    var accumX = 0f
                    var accumY = 0f

                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val activePointers = event.changes.count { it.pressed }
                        if (activePointers != 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val delta = change.positionChange()

                        if (!dragDecided) {
                            accumX += delta.x
                            accumY += delta.y
                            if (abs(accumX) > touchSlop || abs(accumY) > touchSlop) {
                                dragDecided = true
                                trackingBrightness = abs(accumY) > abs(accumX) * 1.25f
                            }
                        }

                        if (trackingBrightness && delta.y != 0f) {
                            val updated = ReadingGestureZone.computeAdjustedBrightness(
                                currentBrightness = brightness,
                                dragDeltaY = delta.y,
                                viewportHeight = vh,
                            )
                            brightness = updated
                            latestOnBrightnessChanged(updated)
                            change.consume()
                        } else if (dragDecided && !trackingBrightness) {
                            // Horizontal swipe belongs to pager/system; yield immediately.
                            break
                        }
                    }
                }
            },
    ) {
        if (readingMode == ComicReadingMode.WEBTOON) {
            WebtoonComicCanvas(
                totalPages = totalPages,
                currentPageIndex = currentPageIndex,
                jumpVersion = jumpVersion,
                pageStates = pageStates,
                pageDimensions = pageDimensions,
                autoCropBorders = autoCropBorders,
                canvasBackground = canvasBackground,
                pageTurnCommands = mergedTurnCommands,
                onRequestPage = onRequestPage,
                onRequestPrefetch = onRequestPrefetch,
                onPageChanged = onPageChanged,
                onRetryPage = onRetryPage,
                onTap = handleTap,
                onLongPressPin = onLongPressPin,
                bookNotes = bookNotes,
                onAnnotationTapped = onAnnotationTapped,
            )
        } else {
            PagedComicCanvas(
                totalPages = totalPages,
                currentPageIndex = currentPageIndex,
                jumpVersion = jumpVersion,
                readingMode = readingMode,
                dualPageInLandscape = dualPageInLandscape,
                coverPageOffset = coverPageOffset,
                pageStates = pageStates,
                pageDimensions = pageDimensions,
                autoCropBorders = autoCropBorders,
                canvasBackground = canvasBackground,
                pageTurnCommands = mergedTurnCommands,
                onRequestPage = onRequestPage,
                onRequestPrefetch = onRequestPrefetch,
                onPageChanged = onPageChanged,
                onRetryPage = onRetryPage,
                onTap = handleTap,
                onLongPressPin = onLongPressPin,
                bookNotes = bookNotes,
                onAnnotationTapped = onAnnotationTapped,
            )
        }
    }
}
