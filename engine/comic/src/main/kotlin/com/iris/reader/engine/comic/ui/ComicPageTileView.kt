package com.iris.reader.engine.comic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import kotlin.math.roundToInt
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.image.ExifRenderPolicy
import com.iris.reader.engine.comic.interaction.ComicCoordinateMapper
import com.iris.reader.engine.comic.interaction.ComicCropViewport
import com.iris.reader.engine.comic.interaction.ComicLongPressEvent
import com.iris.reader.engine.comic.repository.PreparedComicPage
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

sealed interface ComicPageSlotState {
    data object Loading : ComicPageSlotState
    data class Ready(val page: PreparedComicPage) : ComicPageSlotState
    data class Corrupted(val pageIndex: Int, val reason: String) : ComicPageSlotState
}

fun ComicCanvasBackground.toComposeColor(isEInkMode: Boolean): Color = when {
    isEInkMode -> Color.White
    this == ComicCanvasBackground.PURE_BLACK -> Color(0xFF000000)
    this == ComicCanvasBackground.CHARCOAL -> Color(0xFF141414)
    else -> Color(0xFFEAECEF)
}

@Composable
fun ComicPageTileView(
    pageIndex: Int,
    slotState: ComicPageSlotState,
    autoCropBorders: Boolean,
    canvasBackground: ComicCanvasBackground,
    contentScale: ContentScale,
    zoomEnabled: Boolean,
    onRetry: (Int) -> Unit,
    onTap: (Offset) -> Unit,
    onLongPressPin: (ComicLongPressEvent) -> Unit,
    modifier: Modifier = Modifier,
    slotOffsetX: Float = 0f,
    slotOffsetY: Float = 0f,
    pageNotes: List<NoteAnnotation> = emptyList(),
    onAnnotationTapped: (NoteAnnotation) -> Unit = {},
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val bgColor = canvasBackground.toComposeColor(isEInkMode)
    val contentTint = if (isEInkMode || canvasBackground == ComicCanvasBackground.LIGHT_GRAY) {
        Color(0xFF1F2329)
    } else {
        Color(0xFFE5E7EB)
    }

    when (slotState) {
        ComicPageSlotState.Loading -> {
            Box(
                modifier = modifier.background(bgColor),
                contentAlignment = Alignment.Center,
            ) {
                if (isEInkMode) {
                    Text(
                        text = "第 ${pageIndex + 1} 页加载中…",
                        style = MaterialTheme.typography.bodySmall,
                        color = contentTint.copy(alpha = 0.7f),
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = contentTint.copy(alpha = 0.5f),
                    )
                }
            }
        }

        is ComicPageSlotState.Corrupted -> {
            Box(
                modifier = modifier
                    .background(bgColor)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                val cardBorder = if (isEInkMode) contentTint else contentTint.copy(alpha = 0.22f)
                Column(
                    modifier = Modifier
                        .border(1.dp, cardBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrokenImage,
                        contentDescription = null,
                        tint = contentTint.copy(alpha = 0.75f),
                        modifier = Modifier.size(32.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "第 ${pageIndex + 1} 页读取失败",
                        style = MaterialTheme.typography.titleSmall,
                        color = contentTint,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = slotState.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentTint.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(onClick = { onRetry(pageIndex) }) {
                        Text(text = "重试")
                    }
                }
            }
        }

        is ComicPageSlotState.Ready -> {
            val prepared = slotState.page
            val activeCrop = if (autoCropBorders) prepared.cropRect else NormalizedCropRect.FULL
            val fallbackExif = remember(prepared.descriptor.displayName, prepared.dimensions.orientation) {
                ExifRenderPolicy.shouldApplyFallbackVisualTransform(
                    fileName = prepared.descriptor.displayName,
                    orientation = prepared.dimensions.orientation,
                )
            }
            val density = LocalDensity.current

            BoxWithConstraints(
                modifier = modifier
                    .background(bgColor)
                    .clipToBounds(),
            ) {
                val viewportW = with(density) { maxWidth.toPx() }
                val viewportH = with(density) { maxHeight.toPx() }

                val cropTransform = remember(
                    viewportW,
                    viewportH,
                    prepared.dimensions.effectiveWidth,
                    prepared.dimensions.effectiveHeight,
                    activeCrop,
                ) {
                    ComicCropViewport.computeTransform(
                        viewportWidth = viewportW,
                        viewportHeight = viewportH,
                        imageWidth = prepared.dimensions.effectiveWidth,
                        imageHeight = prepared.dimensions.effectiveHeight,
                        cropRect = activeCrop,
                    )
                }

                val zoomableState = rememberZoomableState(
                    zoomSpec = ZoomSpec(maxZoomFactor = if (zoomEnabled) 4f else 1f),
                )
                val imageState = rememberZoomableImageState(zoomableState)

                ZoomableAsyncImage(
                    model = prepared.cachedFile,
                    contentDescription = prepared.descriptor.displayName,
                    state = imageState,
                    contentScale = contentScale,
                    alignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!cropTransform.isIdentity) {
                                scaleX = cropTransform.scale
                                scaleY = cropTransform.scale
                                translationX = cropTransform.translationX
                                translationY = cropTransform.translationY
                            }
                            if (fallbackExif) {
                                rotationZ = prepared.dimensions.orientation.rotationDegrees.toFloat()
                                if (prepared.dimensions.orientation.flipHorizontal) {
                                    scaleX *= -1f
                                }
                            }
                        },
                    onClick = { offset ->
                        onTap(Offset(slotOffsetX + offset.x, slotOffsetY + offset.y))
                    },
                    onLongClick = { offset ->
                        val transformation = zoomableState.contentTransformation
                        val (unzoomedX, unzoomedY) = if (
                            transformation.isSpecified &&
                            (transformation.scale.scaleX > 1.01f || transformation.scale.scaleY > 1.01f)
                        ) {
                            ComicCoordinateMapper.unzoomViewportPoint(
                                tapX = offset.x,
                                tapY = offset.y,
                                viewportWidth = viewportW,
                                viewportHeight = viewportH,
                                zoomScaleX = transformation.scale.scaleX,
                                zoomScaleY = transformation.scale.scaleY,
                                panOffsetX = transformation.offset.x,
                                panOffsetY = transformation.offset.y,
                            )
                        } else {
                            offset.x to offset.y
                        }
                        val locator = ComicCoordinateMapper.mapTapToLocator(
                            pageIndex = pageIndex,
                            tapX = unzoomedX,
                            tapY = unzoomedY,
                            viewportWidth = viewportW,
                            viewportHeight = viewportH,
                            imageWidth = prepared.dimensions.effectiveWidth,
                            imageHeight = prepared.dimensions.effectiveHeight,
                            cropRect = activeCrop,
                        )
                        if (locator != null) {
                            onLongPressPin(
                                ComicLongPressEvent(
                                    pageIndex = pageIndex,
                                    locator = locator,
                                    screenX = slotOffsetX + offset.x,
                                    screenY = slotOffsetY + offset.y,
                                ),
                            )
                        }
                    },
                )

                // Mildliner pin badges aligned with cropped & zoomed comic page
                if (pageNotes.isNotEmpty() && viewportW > 0f && viewportH > 0f) {
                    val transformation = zoomableState.contentTransformation
                    val zoomX = if (transformation.isSpecified) transformation.scale.scaleX else 1f
                    val zoomY = if (transformation.isSpecified) transformation.scale.scaleY else 1f
                    val panX = if (transformation.isSpecified) transformation.offset.x else 0f
                    val panY = if (transformation.isSpecified) transformation.offset.y else 0f
                    val pinTouchSizePx = with(density) { 26.dp.roundToPx() }
                    val halfPinPx = pinTouchSizePx / 2

                    for (note in pageNotes) {
                        val loc = note.locator as? ComicLocator ?: continue
                        if (loc.pageIndex != pageIndex) continue
                        val pt = ComicCoordinateMapper.mapPinToScreen(
                            pinX = loc.pinX,
                            pinY = loc.pinY,
                            viewportWidth = viewportW,
                            viewportHeight = viewportH,
                            imageWidth = prepared.dimensions.effectiveWidth,
                            imageHeight = prepared.dimensions.effectiveHeight,
                            cropRect = activeCrop,
                            zoomScaleX = zoomX,
                            zoomScaleY = zoomY,
                            panOffsetX = panX,
                            panOffsetY = panY,
                        ) ?: continue
                        val pinColor = if (isEInkMode) Color.White else tokens.highlightFor(note.highlightColorKey, darkCanvas = false)
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(
                                        x = (pt.x - halfPinPx).roundToInt(),
                                        y = (pt.y - halfPinPx).roundToInt(),
                                    )
                                }
                                .size(26.dp)
                                .bounceClickable { onAnnotationTapped(note) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .background(pinColor, CircleShape)
                                    .border(
                                        width = 2.dp,
                                        color = if (isEInkMode) Color.Black else Color.White,
                                        shape = CircleShape,
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}
