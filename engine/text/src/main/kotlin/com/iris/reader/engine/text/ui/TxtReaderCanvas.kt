package com.iris.reader.engine.text.ui

import android.graphics.Typeface
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PageTurnMode
import com.iris.reader.core.model.ReaderCanvasTheme
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.reader.TapZone
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.core.ui.theme.IrisMotionSpec
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.engine.text.interaction.TxtHighlightSpan
import com.iris.reader.engine.text.interaction.TxtHighlightSpanMapper
import com.iris.reader.engine.text.interaction.WordExtractor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

data class TxtPageParagraphSegment(
    val paragraphIndex: Int,
    val text: String,
    val globalStartOffset: Int,
    val isParagraphStart: Boolean,
)

data class TxtPageSlice(
    val pageIndex: Int,
    val startCharOffset: Int,
    val endCharOffset: Int,
    val segments: List<TxtPageParagraphSegment>,
)

fun loadSafeFontFamily(customFontPath: String?): FontFamily {
    if (customFontPath.isNullOrBlank()) return FontFamily.Default
    return runCatching {
        val file = File(customFontPath)
        if (!file.isFile || !file.canRead()) return FontFamily.Default
        FontFamily(Typeface.createFromFile(file))
    }.getOrDefault(FontFamily.Default)
}

object TxtChapterPaginator {

    fun paginate(
        chapterTitle: String,
        paragraphs: List<String>,
        textMeasurer: TextMeasurer,
        contentWidthPx: Int,
        contentHeightPx: Int,
        bodyStyle: TextStyle,
        titleStyle: TextStyle,
        paragraphSpacingPx: Int,
        titleBottomSpacingPx: Int,
    ): List<TxtPageSlice> {
        if (contentWidthPx <= 0 || contentHeightPx <= 0) {
            return listOf(
                TxtPageSlice(
                    pageIndex = 0,
                    startCharOffset = 0,
                    endCharOffset = 0,
                    segments = paragraphs.mapIndexed { idx, p ->
                        TxtPageParagraphSegment(idx, p, 0, isParagraphStart = true)
                    },
                ),
            )
        }

        val pages = ArrayList<TxtPageSlice>()
        var currentSegments = ArrayList<TxtPageParagraphSegment>()
        var usedHeightPx = 0

        // Reserve space for chapter title at top of page 0
        if (chapterTitle.isNotBlank()) {
            val titleResult = textMeasurer.measure(
                text = chapterTitle,
                style = titleStyle,
                constraints = Constraints(maxWidth = contentWidthPx),
            )
            usedHeightPx += titleResult.size.height + titleBottomSpacingPx
        }

        var globalOffset = 0
        for (pIdx in paragraphs.indices) {
            val para = paragraphs[pIdx]
            if (para.isEmpty()) continue

            var localStart = 0
            while (localStart < para.length) {
                val remaining = para.substring(localStart)
                val isParaStart = localStart == 0
                val measureStyle = if (isParaStart) bodyStyle else bodyStyle.copy(textIndent = TextIndent.None)
                val availablePx = (contentHeightPx - usedHeightPx).coerceAtLeast(0)

                val layout = textMeasurer.measure(
                    text = remaining,
                    style = measureStyle,
                    constraints = Constraints(maxWidth = contentWidthPx),
                )

                if (layout.size.height <= availablePx || availablePx >= contentHeightPx && layout.lineCount <= 1) {
                    currentSegments.add(
                        TxtPageParagraphSegment(
                            paragraphIndex = pIdx,
                            text = remaining,
                            globalStartOffset = globalOffset + localStart,
                            isParagraphStart = isParaStart,
                        ),
                    )
                    usedHeightPx += layout.size.height + paragraphSpacingPx
                    localStart = para.length
                } else {
                    var fittingLines = 0
                    for (line in 0 until layout.lineCount) {
                        if (layout.getLineBottom(line) <= availablePx) {
                            fittingLines++
                        } else {
                            break
                        }
                    }

                    if (fittingLines == 0) {
                        if (currentSegments.isNotEmpty()) {
                            pages.add(buildPageSlice(pages.size, currentSegments))
                            currentSegments = ArrayList()
                            usedHeightPx = 0
                            continue
                        }
                        // Force at least one line to prevent infinite loops on tiny viewports
                        fittingLines = 1
                    }

                    val cutEnd = layout.getLineEnd(fittingLines - 1, visibleEnd = false)
                        .coerceIn(1, remaining.length)
                    val sliceText = remaining.substring(0, cutEnd)
                    currentSegments.add(
                        TxtPageParagraphSegment(
                            paragraphIndex = pIdx,
                            text = sliceText,
                            globalStartOffset = globalOffset + localStart,
                            isParagraphStart = isParaStart,
                        ),
                    )
                    localStart += cutEnd
                    pages.add(buildPageSlice(pages.size, currentSegments))
                    currentSegments = ArrayList()
                    usedHeightPx = 0
                }
            }
            globalOffset += para.length + 2
        }

        if (currentSegments.isNotEmpty() || pages.isEmpty()) {
            pages.add(buildPageSlice(pages.size, currentSegments))
        }
        return pages
    }

    private fun buildPageSlice(
        pageIndex: Int,
        segments: List<TxtPageParagraphSegment>,
    ): TxtPageSlice {
        val startOffset = segments.firstOrNull()?.globalStartOffset ?: 0
        val last = segments.lastOrNull()
        val endOffset = if (last != null) last.globalStartOffset + last.text.length else 0
        return TxtPageSlice(
            pageIndex = pageIndex,
            startCharOffset = startOffset,
            endCharOffset = endOffset,
            segments = segments.toList(),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TxtReaderCanvas(
    bookId: String,
    chapterIndex: Int,
    chapterTitle: String,
    paragraphs: List<String>,
    initialCharOffset: Int,
    startAtLastPage: Boolean,
    canvasTheme: ReaderCanvasTheme,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    paragraphSpacingEm: Float,
    firstLineIndentEm: Float,
    horizontalMarginDp: Float,
    justifyText: Boolean,
    pageTurnMode: PageTurnMode,
    customFontPath: String?,
    currentBrightness: Float,
    pageTurnCommands: Flow<PageTurnDirection>,
    onProgressChanged: (charOffset: Int, chapterRatio: Float, snippet: String) -> Unit,
    onCenterTap: () -> Unit,
    onPreviousChapter: (goToLastPage: Boolean) -> Unit,
    onNextChapter: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onWordTap: (WordTapEvent, Offset) -> Unit,
    modifier: Modifier = Modifier,
    singleTapWordLookup: Boolean = false,
    chapterNotes: List<NoteAnnotation> = emptyList(),
    onAnnotationTapped: (NoteAnnotation) -> Unit = {},
) {
    val isEInkMode = LocalEInkMode.current
    val effectiveMode = if (isEInkMode && pageTurnMode == PageTurnMode.SLIDE) {
        PageTurnMode.NONE_EINK
    } else {
        pageTurnMode
    }
    val palette = IrisColorTokens.canvasPalette(canvasTheme)
    val fontFamily = remember(customFontPath) { loadSafeFontFamily(customFontPath) }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val scope = rememberCoroutineScope()

    val chapterPlainText = remember(paragraphs) { paragraphs.joinToString("\n\n") }
    val highlightSpans = remember(chapterPlainText, chapterIndex, chapterNotes) {
        TxtHighlightSpanMapper.map(chapterPlainText, chapterIndex, chapterNotes)
    }
    val notesById = remember(chapterNotes) { chapterNotes.associateBy { it.id } }

    val bodyStyle = remember(fontFamily, fontSizeSp, lineHeightMultiplier, firstLineIndentEm, justifyText, palette.textPrimary) {
        TextStyle(
            fontFamily = fontFamily,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * lineHeightMultiplier).sp,
            color = palette.textPrimary,
            textAlign = if (justifyText) TextAlign.Justify else TextAlign.Start,
            textIndent = TextIndent(firstLine = (fontSizeSp * firstLineIndentEm).sp),
        )
    }
    val titleStyle = remember(fontFamily, fontSizeSp, palette.textPrimary) {
        TextStyle(
            fontFamily = fontFamily,
            fontSize = (fontSizeSp * 1.28f).sp,
            lineHeight = (fontSizeSp * 1.65f).sp,
            fontWeight = FontWeight.Bold,
            color = palette.textPrimary,
        )
    }

    val paragraphOffsets = remember(paragraphs) {
        var acc = 0
        paragraphs.map { p ->
            val start = acc
            acc += p.length + 2
            start
        }
    }
    val totalChapterChars = remember(paragraphs) {
        paragraphs.sumOf { it.length + 2 }.coerceAtLeast(1)
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val latestBrightness by rememberUpdatedState(currentBrightness)
    val brightnessDragState = remember { mutableFloatStateOf(currentBrightness) }
    var brightnessDragActive by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .onSizeChanged { viewportSize = it }
            .pointerInput(viewportSize, density.density) {
                detectDragGestures(
                    onDragStart = { start ->
                        brightnessDragActive = ReadingGestureZone.isInBrightnessSafeBand(
                            startX = start.x,
                            viewportWidth = viewportSize.width.toFloat(),
                            density = density.density,
                        )
                        brightnessDragState.floatValue = latestBrightness
                    },
                    onDragEnd = { brightnessDragActive = false },
                    onDragCancel = { brightnessDragActive = false },
                    onDrag = { change, dragAmount ->
                        if (brightnessDragActive && kotlin.math.abs(dragAmount.y) > kotlin.math.abs(dragAmount.x)) {
                            change.consume()
                            val next = ReadingGestureZone.computeAdjustedBrightness(
                                currentBrightness = brightnessDragState.floatValue,
                                dragDeltaY = dragAmount.y,
                                viewportHeight = viewportSize.height.toFloat(),
                            )
                            brightnessDragState.floatValue = next
                            onBrightnessChange(next)
                        }
                    },
                )
            },
    ) {
        val horizPadPx = with(density) { horizontalMarginDp.dp.roundToPx() }
        val topPadPx = with(density) { 28.dp.roundToPx() }
        val bottomPadPx = with(density) { 38.dp.roundToPx() }
        val paraSpacingPx = with(density) { (fontSizeSp * paragraphSpacingEm).sp.roundToPx() }
        val titleBottomPx = with(density) { (fontSizeSp * 1.1f).sp.roundToPx() }

        if (effectiveMode == PageTurnMode.SMOOTH_SCROLL) {
            val listState = rememberLazyListState()
            val targetItemIndex = remember(paragraphs, initialCharOffset) {
                paragraphOffsets.indexOfLast { it <= initialCharOffset }.coerceAtLeast(0) + 1
            }

            LaunchedEffect(chapterIndex, initialCharOffset, paragraphs.size) {
                if (paragraphs.isNotEmpty()) {
                    listState.scrollToItem(targetItemIndex.coerceIn(0, paragraphs.size))
                }
            }

            LaunchedEffect(listState, chapterIndex, paragraphs) {
                snapshotFlow { listState.firstVisibleItemIndex to listState.isScrollInProgress }
                    .distinctUntilChanged()
                    .collect { (firstIdx, scrolling) ->
                        if (!scrolling && paragraphs.isNotEmpty()) {
                            val paraIdx = (firstIdx - 1).coerceIn(0, paragraphs.lastIndex)
                            val charOffset = paragraphOffsets.getOrElse(paraIdx) { 0 }
                            val ratio = (charOffset.toFloat() / totalChapterChars).coerceIn(0f, 1f)
                            val snippet = paragraphs[paraIdx].take(48)
                            onProgressChanged(charOffset, ratio, snippet)
                        }
                    }
            }

            LaunchedEffect(pageTurnCommands, listState) {
                pageTurnCommands.collect { dir ->
                    val step = (viewportSize.height * 0.8f).coerceAtLeast(240f)
                    val delta = if (dir == PageTurnDirection.NEXT) step else -step
                    if (isEInkMode) {
                        listState.dispatchRawDelta(delta)
                    } else {
                        listState.animateScrollToItem(
                            index = if (dir == PageTurnDirection.NEXT) {
                                (listState.firstVisibleItemIndex + 2).coerceAtMost(paragraphs.size)
                            } else {
                                (listState.firstVisibleItemIndex - 2).coerceAtLeast(0)
                            },
                        )
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(viewportSize) {
                        detectTapGestures(
                            onTap = { pos ->
                                if (!singleTapWordLookup) {
                                    when (ReadingGestureZone.classifyTapZone(pos.x, viewportSize.width.toFloat())) {
                                        TapZone.CENTER_HUD -> onCenterTap()
                                        TapZone.PREVIOUS_PAGE -> scope.launch {
                                            if (listState.firstVisibleItemIndex <= 0) {
                                                onPreviousChapter(true)
                                            } else {
                                                listState.animateScrollToItem((listState.firstVisibleItemIndex - 2).coerceAtLeast(0))
                                            }
                                        }
                                        TapZone.NEXT_PAGE -> scope.launch {
                                            if (!listState.canScrollForward) {
                                                onNextChapter()
                                            } else {
                                                listState.animateScrollToItem((listState.firstVisibleItemIndex + 2).coerceAtMost(paragraphs.size))
                                            }
                                        }
                                    }
                                }
                            },
                        )
                    },
                contentPadding = PaddingValues(
                    start = horizontalMarginDp.dp,
                    end = horizontalMarginDp.dp,
                    top = 28.dp,
                    bottom = 48.dp,
                ),
                verticalArrangement = Arrangement.spacedBy((fontSizeSp * paragraphSpacingEm).dp),
            ) {
                item(key = "title_$chapterIndex") {
                    Text(text = chapterTitle, style = titleStyle)
                    Spacer(modifier = Modifier.height(10.dp))
                }
                itemsIndexed(paragraphs, key = { idx, _ -> "p_${chapterIndex}_$idx" }) { idx, para ->
                    val globalStart = paragraphOffsets.getOrElse(idx) { 0 }
                    SelectableWordText(
                        text = para,
                        style = bodyStyle,
                        bookId = bookId,
                        chapterIndex = chapterIndex,
                        globalStartOffset = globalStart,
                        singleTapWordLookup = singleTapWordLookup,
                        highlightSpans = highlightSpans,
                        notesById = notesById,
                        isDarkCanvas = palette.isDark,
                        onAnnotationTapped = onAnnotationTapped,
                        onTapZone = { tapOffset ->
                            when (ReadingGestureZone.classifyTapZone(tapOffset.x, viewportSize.width.toFloat())) {
                                TapZone.CENTER_HUD -> onCenterTap()
                                TapZone.PREVIOUS_PAGE -> onPreviousChapter(true)
                                TapZone.NEXT_PAGE -> onNextChapter()
                            }
                        },
                        onWordTap = onWordTap,
                    )
                }
            }
        } else {
            // Paginated modes: SLIDE (HorizontalPager) or NONE_EINK (instant page swap)
            val contentW = (with(density) { maxWidth.roundToPx() } - horizPadPx * 2).coerceAtLeast(1)
            val contentH = (with(density) { maxHeight.roundToPx() } - topPadPx - bottomPadPx).coerceAtLeast(1)

            val pages = remember(chapterTitle, paragraphs, contentW, contentH, bodyStyle, titleStyle, paraSpacingPx, titleBottomPx) {
                TxtChapterPaginator.paginate(
                    chapterTitle = chapterTitle,
                    paragraphs = paragraphs,
                    textMeasurer = textMeasurer,
                    contentWidthPx = contentW,
                    contentHeightPx = contentH,
                    bodyStyle = bodyStyle,
                    titleStyle = titleStyle,
                    paragraphSpacingPx = paraSpacingPx,
                    titleBottomSpacingPx = titleBottomPx,
                )
            }

            val initialPage = remember(chapterIndex, pages, initialCharOffset, startAtLastPage) {
                when {
                    startAtLastPage -> pages.lastIndex
                    else -> pages.indexOfFirst { initialCharOffset in it.startCharOffset..it.endCharOffset }
                        .takeIf { it >= 0 } ?: 0
                }
            }

            val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { pages.size })
            var instantPage by remember(chapterIndex, pages.size) { mutableIntStateOf(initialPage) }

            val activePageIndex = if (effectiveMode == PageTurnMode.SLIDE) pagerState.currentPage else instantPage

            LaunchedEffect(activePageIndex, pages, chapterIndex) {
                val page = pages.getOrNull(activePageIndex) ?: return@LaunchedEffect
                val ratio = if (pages.size <= 1) 1f else (activePageIndex.toFloat() / (pages.size - 1)).coerceIn(0f, 1f)
                val snippet = page.segments.firstOrNull()?.text?.take(48).orEmpty()
                onProgressChanged(page.startCharOffset, ratio, snippet)
            }

            fun turnByDirection(direction: PageTurnDirection) {
                when (direction) {
                    PageTurnDirection.PREVIOUS -> {
                        if (activePageIndex > 0) {
                            val target = activePageIndex - 1
                            if (effectiveMode == PageTurnMode.SLIDE) {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        page = target,
                                        animationSpec = IrisMotionSpec.bouncySpring(isEInkMode = isEInkMode),
                                    )
                                }
                            } else {
                                instantPage = target
                            }
                        } else {
                            onPreviousChapter(true)
                        }
                    }
                    PageTurnDirection.NEXT -> {
                        if (activePageIndex < pages.lastIndex) {
                            val target = activePageIndex + 1
                            if (effectiveMode == PageTurnMode.SLIDE) {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        page = target,
                                        animationSpec = IrisMotionSpec.bouncySpring(isEInkMode = isEInkMode),
                                    )
                                }
                            } else {
                                instantPage = target
                            }
                        } else {
                            onNextChapter()
                        }
                    }
                }
            }

            LaunchedEffect(pageTurnCommands, effectiveMode, pages.size, activePageIndex) {
                pageTurnCommands.collect { dir -> turnByDirection(dir) }
            }

            val renderPageContent: @Composable (Int) -> Unit = { pageIdx ->
                val slice = pages.getOrNull(pageIdx)
                if (slice != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = horizontalMarginDp.dp,
                                end = horizontalMarginDp.dp,
                                top = 28.dp,
                                bottom = 38.dp,
                            ),
                    ) {
                        if (pageIdx == 0 && chapterTitle.isNotBlank()) {
                            Text(text = chapterTitle, style = titleStyle)
                            Spacer(modifier = Modifier.height((fontSizeSp * 1.1f).dp))
                        }
                        slice.segments.forEachIndexed { idx, seg ->
                            val segStyle = if (seg.isParagraphStart) {
                                bodyStyle
                            } else {
                                bodyStyle.copy(textIndent = TextIndent.None)
                            }
                            SelectableWordText(
                                text = seg.text,
                                style = segStyle,
                                bookId = bookId,
                                chapterIndex = chapterIndex,
                                globalStartOffset = seg.globalStartOffset,
                                singleTapWordLookup = singleTapWordLookup,
                                highlightSpans = highlightSpans,
                                notesById = notesById,
                                isDarkCanvas = palette.isDark,
                                onAnnotationTapped = onAnnotationTapped,
                                onTapZone = { tapOffset ->
                                    when (ReadingGestureZone.classifyTapZone(tapOffset.x, viewportSize.width.toFloat())) {
                                        TapZone.PREVIOUS_PAGE -> turnByDirection(PageTurnDirection.PREVIOUS)
                                        TapZone.CENTER_HUD -> onCenterTap()
                                        TapZone.NEXT_PAGE -> turnByDirection(PageTurnDirection.NEXT)
                                    }
                                },
                                onWordTap = onWordTap,
                            )
                            if (idx < slice.segments.lastIndex) {
                                Spacer(modifier = Modifier.height((fontSizeSp * paragraphSpacingEm).dp))
                            }
                        }
                    }
                }
            }

            if (effectiveMode == PageTurnMode.SLIDE) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIdx ->
                    renderPageContent(pageIdx)
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    renderPageContent(instantPage.coerceIn(0, pages.lastIndex))
                }
            }
        }
    }
}

@Composable
private fun SelectableWordText(
    text: String,
    style: TextStyle,
    bookId: String,
    chapterIndex: Int,
    globalStartOffset: Int,
    singleTapWordLookup: Boolean,
    highlightSpans: List<TxtHighlightSpan>,
    notesById: Map<String, NoteAnnotation>,
    isDarkCanvas: Boolean,
    onAnnotationTapped: (NoteAnnotation) -> Unit,
    onTapZone: (Offset) -> Unit,
    onWordTap: (WordTapEvent, Offset) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    var layoutResult by remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }
    val globalEnd = globalStartOffset + text.length
    val localSpans = remember(highlightSpans, globalStartOffset, text.length) {
        highlightSpans.filter { it.endOffset > globalStartOffset && it.startOffset < globalEnd }
    }
    val annotated = remember(text, localSpans, isDarkCanvas, tokens.isEInkMode) {
        buildAnnotatedString {
            append(text)
            for (span in localSpans) {
                val start = (span.startOffset - globalStartOffset).coerceIn(0, text.length)
                val end = (span.endOffset - globalStartOffset).coerceIn(0, text.length)
                if (start < end) {
                    val bgColor = if (tokens.isEInkMode) {
                        tokens.textPrimary.copy(alpha = 0.14f)
                    } else {
                        tokens.highlightFor(span.colorKey, darkCanvas = isDarkCanvas)
                    }
                    addStyle(SpanStyle(background = bgColor), start, end)
                }
            }
        }
    }

    Text(
        text = annotated,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(text, globalStartOffset, singleTapWordLookup, localSpans, notesById) {
                detectTapGestures(
                    onTap = { localPos ->
                        val layout = layoutResult
                        if (layout != null && !singleTapWordLookup && localSpans.isNotEmpty()) {
                            val charIdx = layout.getOffsetForPosition(localPos)
                            val globalIdx = globalStartOffset + charIdx
                            val hitSpan = localSpans.firstOrNull { globalIdx in it.startOffset until it.endOffset }
                            val hitNote = hitSpan?.let { notesById[it.noteId] }
                            if (hitNote != null) {
                                onAnnotationTapped(hitNote)
                                return@detectTapGestures
                            }
                        }
                        if (singleTapWordLookup) {
                            if (layout != null) {
                                val charIdx = layout.getOffsetForPosition(localPos)
                                val extracted = WordExtractor.extract(text, charIdx)
                                if (extracted != null) {
                                    onWordTap(
                                        WordTapEvent(
                                            bookId = bookId,
                                            word = extracted.word,
                                            sentenceContext = extracted.sentenceContext,
                                            locator = TextLocator(
                                                chapterIndex = chapterIndex,
                                                charOffset = globalStartOffset + extracted.wordStartInParagraph,
                                                quoteSnippet = extracted.sentenceContext.take(64),
                                            ),
                                            screenX = localPos.x,
                                            screenY = localPos.y,
                                        ),
                                        localPos,
                                    )
                                    return@detectTapGestures
                                }
                            }
                        }
                        onTapZone(localPos)
                    },
                    onLongPress = { localPos ->
                        val layout = layoutResult ?: return@detectTapGestures
                        val charIdx = layout.getOffsetForPosition(localPos)
                        val extracted = WordExtractor.extract(text, charIdx) ?: return@detectTapGestures
                        onWordTap(
                            WordTapEvent(
                                bookId = bookId,
                                word = extracted.word,
                                sentenceContext = extracted.sentenceContext,
                                locator = TextLocator(
                                    chapterIndex = chapterIndex,
                                    charOffset = globalStartOffset + extracted.wordStartInParagraph,
                                    quoteSnippet = extracted.sentenceContext.take(64),
                                ),
                                screenX = localPos.x,
                                screenY = localPos.y,
                            ),
                            localPos,
                        )
                    },
                )
            },
    )
}
