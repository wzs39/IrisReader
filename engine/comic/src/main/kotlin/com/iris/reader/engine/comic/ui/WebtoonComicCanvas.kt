package com.iris.reader.engine.comic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.interaction.ComicCropViewport
import com.iris.reader.engine.comic.interaction.ComicGestureMapper
import com.iris.reader.engine.comic.interaction.ComicLongPressEvent
import com.iris.reader.engine.comic.source.ComicPageDimensions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun WebtoonComicCanvas(
    totalPages: Int,
    currentPageIndex: Int,
    jumpVersion: Int,
    pageStates: Map<Int, ComicPageSlotState>,
    pageDimensions: Map<Int, ComicPageDimensions>,
    autoCropBorders: Boolean,
    canvasBackground: ComicCanvasBackground,
    pageTurnCommands: Flow<PageTurnDirection>,
    onRequestPage: (Int) -> Unit,
    onRequestPrefetch: (Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onRetryPage: (Int) -> Unit,
    onTap: (Offset) -> Unit,
    onLongPressPin: (ComicLongPressEvent) -> Unit,
    modifier: Modifier = Modifier,
    bookNotes: List<NoteAnnotation> = emptyList(),
    onAnnotationTapped: (NoteAnnotation) -> Unit = {},
) {
    val isEInkMode = LocalEInkMode.current
    val bgColor = canvasBackground.toComposeColor(isEInkMode)
    val initialIndex = if (totalPages > 0) currentPageIndex.coerceIn(0, totalPages - 1) else 0
    val lazyListState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var overallScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    val latestTotalPages by rememberUpdatedState(totalPages)
    val latestOnPageChanged by rememberUpdatedState(onPageChanged)
    val latestOnPrefetch by rememberUpdatedState(onRequestPrefetch)

    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { idx ->
                if (latestTotalPages > 0) {
                    val safeIdx = idx.coerceIn(0, latestTotalPages - 1)
                    latestOnPageChanged(safeIdx)
                    latestOnPrefetch(safeIdx)
                }
            }
    }

    LaunchedEffect(jumpVersion, totalPages) {
        if (jumpVersion > 0 && totalPages > 0) {
            lazyListState.scrollToItem(currentPageIndex.coerceIn(0, totalPages - 1))
        }
    }

    LaunchedEffect(pageTurnCommands, isEInkMode) {
        pageTurnCommands.collect { direction ->
            val distance = viewportSize.height * ComicGestureMapper.WEBTOON_TAP_SCROLL_RATIO
            if (distance <= 0f) return@collect
            val signed = if (direction == PageTurnDirection.NEXT) distance else -distance
            if (isEInkMode) {
                lazyListState.scrollBy(signed)
            } else {
                lazyListState.animateScrollBy(signed)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                // Only intercept two-finger pinch zoom or panning while zoomed so 1-finger
                // vertical scrolling flows directly to LazyColumn with zero conflict.
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Main)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break

                        if (pressedCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (overallScale * zoomChange).coerceIn(1f, 3f)
                            overallScale = nextScale
                            panOffset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                clampWebtoonPan(panOffset + panChange, viewportSize, nextScale)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (overallScale > 1.01f) {
                            val panChange = event.calculatePan()
                            if (panChange != Offset.Zero) {
                                panOffset = clampWebtoonPan(panOffset + panChange, viewportSize, overallScale)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
            },
    ) {
        LazyColumn(
            state = lazyListState,
            contentPadding = PaddingValues(0.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = overallScale
                    scaleY = overallScale
                    translationX = panOffset.x
                    translationY = panOffset.y
                },
        ) {
            items(
                count = totalPages,
                key = { index -> index },
            ) { pageIndex ->
                LaunchedEffect(pageIndex, autoCropBorders) {
                    onRequestPage(pageIndex)
                }

                val slotState = pageStates[pageIndex] ?: ComicPageSlotState.Loading
                val dims = pageDimensions[pageIndex]
                    ?: (slotState as? ComicPageSlotState.Ready)?.page?.dimensions
                val cropRect = if (autoCropBorders) {
                    (slotState as? ComicPageSlotState.Ready)?.page?.cropRect ?: NormalizedCropRect.FULL
                } else {
                    NormalizedCropRect.FULL
                }
                val aspectRatio = remember(dims, cropRect) {
                    if (dims != null && dims.effectiveWidth > 0 && dims.effectiveHeight > 0) {
                        ComicCropViewport.computeCroppedAspectRatio(
                            imageWidth = dims.effectiveWidth,
                            imageHeight = dims.effectiveHeight,
                            cropRect = cropRect,
                        ).coerceIn(0.08f, 4f)
                    } else {
                        DEFAULT_WEBTOON_ASPECT_RATIO
                    }
                }

                val pageNotes = remember(bookNotes, pageIndex) {
                    bookNotes.filter { (it.locator as? ComicLocator)?.pageIndex == pageIndex }
                }
                ComicPageTileView(
                    pageIndex = pageIndex,
                    slotState = slotState,
                    autoCropBorders = autoCropBorders,
                    canvasBackground = canvasBackground,
                    contentScale = ContentScale.FillWidth,
                    zoomEnabled = false,
                    onRetry = onRetryPage,
                    onTap = onTap,
                    onLongPressPin = onLongPressPin,
                    pageNotes = pageNotes,
                    onAnnotationTapped = onAnnotationTapped,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio),
                )
            }
        }
    }
}

private fun clampWebtoonPan(
    candidate: Offset,
    viewportSize: IntSize,
    scale: Float,
): Offset {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || scale <= 1f) return Offset.Zero
    val maxX = viewportSize.width * (scale - 1f) * 0.5f
    val maxY = viewportSize.height * (scale - 1f) * 0.5f
    return Offset(
        x = candidate.x.coerceIn(-maxX, maxX),
        y = candidate.y.coerceIn(-maxY, maxY),
    )
}

private const val DEFAULT_WEBTOON_ASPECT_RATIO = 0.70f
