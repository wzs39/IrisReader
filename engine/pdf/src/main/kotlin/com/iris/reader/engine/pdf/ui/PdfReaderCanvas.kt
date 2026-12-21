package com.iris.reader.engine.pdf.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.reader.TapZone
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.engine.pdf.filter.PdfColorFilterSpec
import com.iris.reader.engine.pdf.interaction.PdfCoordinateMapper
import com.iris.reader.engine.pdf.model.PdfViewportRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot

@Composable
fun PdfReaderCanvas(
    pageIndex: Int,
    subViewportIndex: Int,
    totalPages: Int,
    activeViewport: PdfViewportRect,
    pageAspectRatio: Float,
    colorFilterMode: PdfColorFilterMode,
    hasRenderer: Boolean,
    singleTapWordLookup: Boolean,
    initialBrightness: Float,
    renderBitmap: suspend (pageIndex: Int, widthPx: Int, heightPx: Int, viewport: PdfViewportRect) -> Bitmap?,
    onViewportMeasured: (widthPx: Float, heightPx: Float) -> Unit,
    onStepPrevious: () -> Unit,
    onStepNext: () -> Unit,
    onToggleHud: () -> Unit,
    onBrightnessChanged: (Float) -> Unit,
    onWordCoordinateTap: (pageIndex: Int, normX: Float, normY: Float, screenX: Float, screenY: Float) -> Unit,
    modifier: Modifier = Modifier,
    pageNotes: List<NoteAnnotation> = emptyList(),
    onAnnotationTapped: (NoteAnnotation) -> Unit = {},
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val density = LocalDensity.current.density
    val pinHitRadiusPx = 24f * density

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var currentBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(false) }

    var zoomScale by remember(pageIndex, subViewportIndex) { mutableFloatStateOf(1f) }
    var panOffset by remember(pageIndex, subViewportIndex) { mutableStateOf(Offset.Zero) }
    var brightness by remember {
        mutableFloatStateOf(initialBrightness.coerceIn(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.MAX_BRIGHTNESS))
    }

    LaunchedEffect(initialBrightness) {
        brightness = initialBrightness.coerceIn(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.MAX_BRIGHTNESS)
    }

    val latestViewport by rememberUpdatedState(activeViewport)
    val latestPageAspect by rememberUpdatedState(pageAspectRatio)
    val latestPageIndex by rememberUpdatedState(pageIndex)
    val latestSingleTapLookup by rememberUpdatedState(singleTapWordLookup)
    val latestOnStepPrev by rememberUpdatedState(onStepPrevious)
    val latestOnStepNext by rememberUpdatedState(onStepNext)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)
    val latestOnBrightness by rememberUpdatedState(onBrightnessChanged)
    val latestOnWordTap by rememberUpdatedState(onWordCoordinateTap)
    val latestPageNotes by rememberUpdatedState(pageNotes)
    val latestOnAnnotationTap by rememberUpdatedState(onAnnotationTapped)

    val canvasBackdrop = remember(colorFilterMode, isEInkMode) {
        when {
            isEInkMode -> Color.White
            colorFilterMode == PdfColorFilterMode.NIGHT_SOFT_INVERT -> Color(0xFF141414)
            colorFilterMode == PdfColorFilterMode.PARCHMENT_WARM -> Color(0xFFE7D9BE)
            else -> Color(0xFF202227)
        }
    }

    val colorFilter = remember(colorFilterMode) {
        if (colorFilterMode == PdfColorFilterMode.ORIGINAL) {
            null
        } else {
            ColorFilter.colorMatrix(ColorMatrix(PdfColorFilterSpec.matrixFor(colorFilterMode)))
        }
    }

    // Render active viewport and lightly pre-warm adjacent pages in background.
    LaunchedEffect(pageIndex, subViewportIndex, activeViewport, viewportSize, hasRenderer) {
        if (!hasRenderer || viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect
        val (targetW, targetH) = PdfCoordinateMapper.computeRenderTargetSize(
            viewportWidthPx = viewportSize.width.toFloat(),
            viewportHeightPx = viewportSize.height.toFloat(),
            activeViewport = activeViewport,
            pageAspectRatio = pageAspectRatio,
            maxEdgePx = MAX_RENDER_EDGE_PX,
        )
        isRendering = currentBitmap == null
        val rendered = withContext(Dispatchers.IO) {
            renderBitmap(pageIndex, targetW, targetH, activeViewport)
        }
        if (rendered != null) {
            currentBitmap = rendered
        }
        isRendering = false

        // Lightweight adjacent full-page pre-render to reduce flip latency.
        withContext(Dispatchers.IO) {
            val full = PdfViewportRect(0f, 0f, 1f, 1f)
            if (pageIndex + 1 < totalPages) {
                renderBitmap(pageIndex + 1, (targetW * 0.7f).toInt().coerceAtLeast(128), (targetH * 0.7f).toInt().coerceAtLeast(128), full)
            }
            if (pageIndex - 1 >= 0) {
                renderBitmap(pageIndex - 1, (targetW * 0.7f).toInt().coerceAtLeast(128), (targetH * 0.7f).toInt().coerceAtLeast(128), full)
            }
        }
    }

    fun dispatchWordLookup(tapOffset: Offset) {
        val mapped = PdfCoordinateMapper.mapScreenTapToPageNormalized(
            tapX = tapOffset.x,
            tapY = tapOffset.y,
            viewportWidth = viewportSize.width.toFloat(),
            viewportHeight = viewportSize.height.toFloat(),
            activeViewport = latestViewport,
            pageAspectRatio = latestPageAspect,
            zoomScale = zoomScale,
            panOffsetX = panOffset.x,
            panOffsetY = panOffset.y,
        )
        if (mapped != null) {
            latestOnWordTap(latestPageIndex, mapped.normX, mapped.normY, tapOffset.x, tapOffset.y)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasBackdrop)
            .clipToBounds()
            .onSizeChanged { size ->
                viewportSize = size
                onViewportMeasured(size.width.toFloat(), size.height.toFloat())
            }
            // Left-safe vertical brightness drag (ignores outer 28dp system back edge).
            .pointerInput(density) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val vw = viewportSize.width.toFloat()
                    val vh = viewportSize.height.toFloat()
                    if (!ReadingGestureZone.isInBrightnessSafeBand(down.position.x, vw, density)) {
                        return@awaitEachGesture
                    }

                    var decided = false
                    var tracking = false
                    var accumX = 0f
                    var accumY = 0f
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } != 1) break
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val delta = change.positionChange()
                        if (!decided) {
                            accumX += delta.x
                            accumY += delta.y
                            if (abs(accumX) > touchSlop || abs(accumY) > touchSlop) {
                                decided = true
                                tracking = abs(accumY) > abs(accumX) * 1.25f && zoomScale <= 1.01f
                            }
                        }
                        if (tracking && delta.y != 0f) {
                            val next = ReadingGestureZone.computeAdjustedBrightness(brightness, delta.y, vh)
                            brightness = next
                            latestOnBrightness(next)
                            change.consume()
                        } else if (decided && !tracking) {
                            break
                        }
                    }
                }
            }
            // Pinch zoom, pan while zoomed, and horizontal swipe paging when unzoomed.
            .pointerInput(pageIndex, subViewportIndex) {
                val swipeThresholdPx = 90f
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var horizontalDragTotal = 0f
                    var isMultiTouch = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed == 0) {
                            if (!isMultiTouch && zoomScale <= 1.01f && abs(horizontalDragTotal) > swipeThresholdPx) {
                                if (horizontalDragTotal < 0f) latestOnStepNext() else latestOnStepPrev()
                            }
                            break
                        }
                        if (pressed >= 2) {
                            isMultiTouch = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                            zoomScale = nextScale
                            panOffset = if (nextScale <= 1.01f) {
                                Offset.Zero
                            } else {
                                clampPan(panOffset + panChange, viewportSize, nextScale)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (zoomScale > 1.01f) {
                            val panChange = event.calculatePan()
                            if (panChange != Offset.Zero) {
                                panOffset = clampPan(panOffset + panChange, viewportSize, zoomScale)
                                event.changes.forEach { it.consume() }
                            }
                        } else {
                            val change = event.changes.firstOrNull() ?: continue
                            val delta = change.positionChange()
                            if (abs(delta.x) > abs(delta.y) * 1.15f) {
                                horizontalDragTotal += delta.x
                            }
                        }
                    }
                }
            }
            // Tap zones, double-tap zoom toggle, and long-press word lookup.
            .pointerInput(pageIndex, subViewportIndex, singleTapWordLookup) {
                detectTapGestures(
                    onDoubleTap = {
                        if (zoomScale > 1.05f) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        } else {
                            zoomScale = 2.2f
                        }
                    },
                    onLongPress = { offset ->
                        dispatchWordLookup(offset)
                    },
                    onTap = { offset ->
                        // Check annotation overlays first so users can tap highlights/pins cleanly.
                        val vw = viewportSize.width.toFloat()
                        val vh = viewportSize.height.toFloat()
                        for (note in latestPageNotes) {
                            val loc = note.locator as? PdfLocator ?: continue
                            if (loc.pageIndex != latestPageIndex) continue
                            if (loc.normW > 0f && loc.normH > 0f) {
                                val rect = PdfCoordinateMapper.mapPageRectToScreen(
                                    pageRect = PdfViewportRect(loc.normX, loc.normY, loc.normX + loc.normW, loc.normY + loc.normH),
                                    viewportWidth = vw,
                                    viewportHeight = vh,
                                    activeViewport = latestViewport,
                                    pageAspectRatio = latestPageAspect,
                                    zoomScale = zoomScale,
                                    panOffsetX = panOffset.x,
                                    panOffsetY = panOffset.y,
                                )
                                if (rect != null && rect.contains(offset.x, offset.y)) {
                                    latestOnAnnotationTap(note)
                                    return@detectTapGestures
                                }
                            } else {
                                val pt = PdfCoordinateMapper.mapPagePointToScreen(
                                    normX = loc.normX,
                                    normY = loc.normY,
                                    viewportWidth = vw,
                                    viewportHeight = vh,
                                    activeViewport = latestViewport,
                                    pageAspectRatio = latestPageAspect,
                                    zoomScale = zoomScale,
                                    panOffsetX = panOffset.x,
                                    panOffsetY = panOffset.y,
                                )
                                if (pt != null && hypot(offset.x - pt.x, offset.y - pt.y) <= pinHitRadiusPx) {
                                    latestOnAnnotationTap(note)
                                    return@detectTapGestures
                                }
                            }
                        }

                        if (latestSingleTapLookup) {
                            val mapped = PdfCoordinateMapper.mapScreenTapToPageNormalized(
                                tapX = offset.x,
                                tapY = offset.y,
                                viewportWidth = viewportSize.width.toFloat(),
                                viewportHeight = viewportSize.height.toFloat(),
                                activeViewport = latestViewport,
                                pageAspectRatio = latestPageAspect,
                                zoomScale = zoomScale,
                                panOffsetX = panOffset.x,
                                panOffsetY = panOffset.y,
                            )
                            if (mapped != null) {
                                latestOnWordTap(latestPageIndex, mapped.normX, mapped.normY, offset.x, offset.y)
                                return@detectTapGestures
                            }
                        }
                        when (ReadingGestureZone.classifyTapZone(offset.x, viewportSize.width.toFloat())) {
                            TapZone.PREVIOUS_PAGE -> latestOnStepPrev()
                            TapZone.CENTER_HUD -> latestOnToggleHud()
                            TapZone.NEXT_PAGE -> latestOnStepNext()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (!hasRenderer) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(36.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "已解锁加密 PDF 文档",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "系统原生 PdfRenderer 暂不支持直接渲染加密页面，但目录大纲与文本提取已就绪。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val bmp = currentBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "PDF 第 ${pageIndex + 1} 页",
                    contentScale = ContentScale.Fit,
                    colorFilter = colorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                )
            }
            if (isRendering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }

            if (pageNotes.isNotEmpty() && viewportSize.width > 0 && viewportSize.height > 0) {
                val isDarkFilter = colorFilterMode == PdfColorFilterMode.NIGHT_SOFT_INVERT
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val vw = size.width
                    val vh = size.height
                    for (note in pageNotes) {
                        val loc = note.locator as? PdfLocator ?: continue
                        if (loc.pageIndex != pageIndex) continue
                        val baseColor = tokens.highlightFor(note.highlightColorKey, darkCanvas = isDarkFilter)
                        if (loc.normW > 0f && loc.normH > 0f) {
                            val rect = PdfCoordinateMapper.mapPageRectToScreen(
                                pageRect = PdfViewportRect(
                                    loc.normX,
                                    loc.normY,
                                    (loc.normX + loc.normW).coerceAtMost(1f),
                                    (loc.normY + loc.normH).coerceAtMost(1f),
                                ),
                                viewportWidth = vw,
                                viewportHeight = vh,
                                activeViewport = activeViewport,
                                pageAspectRatio = pageAspectRatio,
                                zoomScale = zoomScale,
                                panOffsetX = panOffset.x,
                                panOffsetY = panOffset.y,
                            ) ?: continue
                            val rw = (rect.right - rect.left).coerceAtLeast(1f)
                            val rh = (rect.bottom - rect.top).coerceAtLeast(1f)
                            drawRoundRect(
                                color = if (isEInkMode) Color.Black.copy(alpha = 0.08f) else baseColor.copy(alpha = 0.36f),
                                topLeft = Offset(rect.left, rect.top),
                                size = Size(rw, rh),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            )
                            if (isEInkMode) {
                                drawRoundRect(
                                    color = Color.Black,
                                    topLeft = Offset(rect.left, rect.top),
                                    size = Size(rw, rh),
                                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                        } else {
                            val pt = PdfCoordinateMapper.mapPagePointToScreen(
                                normX = loc.normX,
                                normY = loc.normY,
                                viewportWidth = vw,
                                viewportHeight = vh,
                                activeViewport = activeViewport,
                                pageAspectRatio = pageAspectRatio,
                                zoomScale = zoomScale,
                                panOffsetX = panOffset.x,
                                panOffsetY = panOffset.y,
                            ) ?: continue
                            val r = 9.dp.toPx()
                            drawCircle(
                                color = if (isEInkMode) Color.White else baseColor,
                                radius = r,
                                center = Offset(pt.x, pt.y),
                            )
                            drawCircle(
                                color = if (isEInkMode) Color.Black else Color.White,
                                radius = r,
                                center = Offset(pt.x, pt.y),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun clampPan(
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

private const val MAX_RENDER_EDGE_PX = 2048
