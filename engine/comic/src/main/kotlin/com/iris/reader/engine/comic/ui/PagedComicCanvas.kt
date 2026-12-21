package com.iris.reader.engine.comic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.engine.comic.interaction.ComicLongPressEvent
import com.iris.reader.engine.comic.layout.ComicReadingDirection
import com.iris.reader.engine.comic.layout.DualPageSpreadPlanner
import com.iris.reader.engine.comic.source.ComicPageDimensions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun PagedComicCanvas(
    totalPages: Int,
    currentPageIndex: Int,
    jumpVersion: Int,
    readingMode: ComicReadingMode,
    dualPageInLandscape: Boolean,
    coverPageOffset: Boolean,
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
    val density = LocalDensity.current

    val readingDirection = when (readingMode) {
        ComicReadingMode.RTL -> ComicReadingDirection.RTL
        ComicReadingMode.LTR -> ComicReadingDirection.LTR
        ComicReadingMode.WEBTOON -> ComicReadingDirection.VERTICAL_WEBTOON
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        val isLandscape = maxWidth > maxHeight
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val dualEnabled = isLandscape && dualPageInLandscape

        val spreadPlan = remember(
            totalPages,
            dualEnabled,
            coverPageOffset,
            readingDirection,
            pageDimensions,
        ) {
            DualPageSpreadPlanner.plan(
                pageCount = totalPages,
                isDualPageEnabled = dualEnabled,
                coverPageOffset = coverPageOffset,
                readingDirection = readingDirection,
                isWidePage = { idx -> pageDimensions[idx]?.isLandscapeSpread == true },
            )
        }

        val pagerState = rememberPagerState(
            initialPage = spreadPlan.spreadIndexForPage(currentPageIndex),
            pageCount = { spreadPlan.spreadCount.coerceAtLeast(1) },
        )

        val latestCurrentPage by rememberUpdatedState(currentPageIndex)
        val latestSpreadPlan by rememberUpdatedState(spreadPlan)
        val latestOnPageChanged by rememberUpdatedState(onPageChanged)
        val latestOnPrefetch by rememberUpdatedState(onRequestPrefetch)

        // Preserve logical page index when switching single/dual page or rotating screen.
        LaunchedEffect(spreadPlan) {
            if (spreadPlan.spreadCount > 0) {
                val targetSpread = spreadPlan.spreadIndexForPage(latestCurrentPage)
                if (pagerState.currentPage != targetSpread) {
                    pagerState.scrollToPage(targetSpread)
                }
            }
        }

        LaunchedEffect(jumpVersion, totalPages) {
            if (jumpVersion > 0 && spreadPlan.spreadCount > 0) {
                val targetSpread = spreadPlan.spreadIndexForPage(currentPageIndex)
                pagerState.scrollToPage(targetSpread)
            }
        }

        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.settledPage }
                .distinctUntilChanged()
                .collect { settledSpread ->
                    val plan = latestSpreadPlan
                    if (plan.spreadCount > 0) {
                        val primaryPage = plan.primaryPageForSpread(settledSpread)
                        latestOnPageChanged(primaryPage)
                        latestOnPrefetch(primaryPage)
                    }
                }
        }

        LaunchedEffect(pageTurnCommands, isEInkMode) {
            pageTurnCommands.collect { direction ->
                val count = latestSpreadPlan.spreadCount
                if (count <= 0) return@collect
                val target = when (direction) {
                    PageTurnDirection.NEXT -> (pagerState.currentPage + 1).coerceAtMost(count - 1)
                    PageTurnDirection.PREVIOUS -> (pagerState.currentPage - 1).coerceAtLeast(0)
                }
                if (target == pagerState.currentPage) return@collect
                if (isEInkMode) {
                    pagerState.scrollToPage(target)
                } else {
                    pagerState.animateScrollToPage(target)
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            reverseLayout = (readingMode == ComicReadingMode.RTL),
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { spreadIndex ->
            val spread = spreadPlan.getSpread(spreadIndex) ?: return@HorizontalPager
            val leftPage = spread.leftPageIndex
            val rightPage = spread.rightPageIndex

            if (spread.isDoubleSlot && leftPage != null && rightPage != null) {
                val halfWidthPx = viewportWidthPx * 0.5f
                LaunchedEffect(leftPage, rightPage, autoCropBorders) {
                    onRequestPage(leftPage)
                    onRequestPage(rightPage)
                }
                val leftNotes = remember(bookNotes, leftPage) {
                    bookNotes.filter { (it.locator as? ComicLocator)?.pageIndex == leftPage }
                }
                val rightNotes = remember(bookNotes, rightPage) {
                    bookNotes.filter { (it.locator as? ComicLocator)?.pageIndex == rightPage }
                }
                Row(modifier = Modifier.fillMaxSize()) {
                    ComicPageTileView(
                        pageIndex = leftPage,
                        slotState = pageStates[leftPage] ?: ComicPageSlotState.Loading,
                        autoCropBorders = autoCropBorders,
                        canvasBackground = canvasBackground,
                        contentScale = ContentScale.Fit,
                        zoomEnabled = true,
                        onRetry = onRetryPage,
                        onTap = onTap,
                        onLongPressPin = onLongPressPin,
                        slotOffsetX = 0f,
                        slotOffsetY = 0f,
                        pageNotes = leftNotes,
                        onAnnotationTapped = onAnnotationTapped,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    ComicPageTileView(
                        pageIndex = rightPage,
                        slotState = pageStates[rightPage] ?: ComicPageSlotState.Loading,
                        autoCropBorders = autoCropBorders,
                        canvasBackground = canvasBackground,
                        contentScale = ContentScale.Fit,
                        zoomEnabled = true,
                        onRetry = onRetryPage,
                        onTap = onTap,
                        onLongPressPin = onLongPressPin,
                        slotOffsetX = halfWidthPx,
                        slotOffsetY = 0f,
                        pageNotes = rightNotes,
                        onAnnotationTapped = onAnnotationTapped,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            } else {
                val singlePage = leftPage ?: rightPage ?: return@HorizontalPager
                val singleNotes = remember(bookNotes, singlePage) {
                    bookNotes.filter { (it.locator as? ComicLocator)?.pageIndex == singlePage }
                }
                LaunchedEffect(singlePage, autoCropBorders) {
                    onRequestPage(singlePage)
                }
                ComicPageTileView(
                    pageIndex = singlePage,
                    slotState = pageStates[singlePage] ?: ComicPageSlotState.Loading,
                    autoCropBorders = autoCropBorders,
                    canvasBackground = canvasBackground,
                    contentScale = ContentScale.Fit,
                    zoomEnabled = true,
                    onRetry = onRetryPage,
                    onTap = onTap,
                    onLongPressPin = onLongPressPin,
                    pageNotes = singleNotes,
                    onAnnotationTapped = onAnnotationTapped,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
