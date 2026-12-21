package com.iris.reader.engine.pdf.ui

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iris.reader.core.datastore.EffectivePdfReaderSettings
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfCropMargins
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.PdfOddEvenCropProfile
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.model.pdfJumpBackStack
import com.iris.reader.core.ui.study.NoOpReaderStudyGateway
import com.iris.reader.core.ui.study.ReaderStudyCoordinator
import com.iris.reader.core.ui.study.ReaderStudyUiState
import com.iris.reader.engine.pdf.layout.PdfColumnFlowPlanner
import com.iris.reader.engine.pdf.model.PdfViewportRect
import com.iris.reader.engine.pdf.parser.PdfDocumentMetadata
import com.iris.reader.engine.pdf.repository.OpenedPdfSession
import com.iris.reader.engine.pdf.repository.PdfSessionOpenResult
import com.iris.reader.engine.pdf.repository.PdfWordLookupResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLDecoder
import javax.inject.Inject

enum class PdfSheet {
    OUTLINE_JUMP,
    LAYOUT_CROP,
    FILTER_BRIGHTNESS,
    MORE,
}

sealed interface PdfLoadPhase {
    data object Loading : PdfLoadPhase
    data class PasswordPrompt(val isRetryError: Boolean) : PdfLoadPhase
    data object Ready : PdfLoadPhase
    data class Error(val message: String) : PdfLoadPhase
}

data class PdfReaderUiState(
    val phase: PdfLoadPhase = PdfLoadPhase.Loading,
    val book: Book? = null,
    val metadata: PdfDocumentMetadata? = null,
    val currentPageIndex: Int = 0,
    val currentSubViewportIndex: Int = 0,
    val currentPageViewports: List<PdfViewportRect> = listOf(PdfViewportRect(0f, 0f, 1f, 1f)),
    val progress: Float = 0f,
    val autoCropProfile: PdfOddEvenCropProfile = PdfOddEvenCropProfile(),
    val effectiveSettings: EffectivePdfReaderSettings = EffectivePdfReaderSettings(
        readingMode = PdfReadingMode.ORIGINAL,
        colorFilterMode = PdfColorFilterMode.ORIGINAL,
        followSystemDarkFilter = true,
        customOddEvenCrop = null,
        dualColumnOverlap = 0.10f,
        screenOrientationLock = ScreenOrientationLock.SYSTEM,
        volumeKeyPageTurn = true,
        keepScreenOn = true,
    ),
    val effectiveColorFilter: PdfColorFilterMode = PdfColorFilterMode.ORIGINAL,
    val isSystemDark: Boolean = false,
    val isEInkMode: Boolean = false,
    val singleTapWordLookup: Boolean = false,
    val hasRenderer: Boolean = true,
    val hudVisible: Boolean = false,
    val activeSheet: PdfSheet? = null,
    val brightnessOverride: Float? = null,
    val canJumpBack: Boolean = false,
    val jumpBackCount: Int = 0,
    val activeWordTap: WordTapEvent? = null,
    val pendingAreaNoteLocator: PdfLocator? = null,
    val statusMessage: String? = null,
) {
    val activeViewport: PdfViewportRect
        get() = currentPageViewports.getOrElse(currentSubViewportIndex) {
            PdfViewportRect(0f, 0f, 1f, 1f)
        }

    val currentPageAspectRatio: Float
        get() = metadata?.pages?.getOrNull(currentPageIndex)?.effectiveAspectRatio ?: 0.707f

    val activeCropProfile: PdfOddEvenCropProfile
        get() = effectiveSettings.customOddEvenCrop ?: autoCropProfile

    val currentParityIsOdd: Boolean
        get() = currentPageIndex % 2 == 0
}

@HiltViewModel
class PdfReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val gateway: PdfReaderGateway,
    studyGateway: ReaderStudyGateway,
) : ViewModel() {

    constructor(
        savedStateHandle: SavedStateHandle,
        gateway: PdfReaderGateway,
    ) : this(savedStateHandle, gateway, NoOpReaderStudyGateway)

    private val bookId: String = decodeBookId(savedStateHandle.get<String>("bookId").orEmpty())
    private val routeLocator: PdfLocator? = savedStateHandle.get<String>("locator")
        ?.takeIf { it.isNotBlank() }
        ?.let { raw -> decodeBookId(raw) }
        ?.let { decoded -> LocatorJson.decodeOrNull(decoded) as? PdfLocator }

    private val _uiState = MutableStateFlow(PdfReaderUiState())
    val uiState: StateFlow<PdfReaderUiState> = _uiState.asStateFlow()

    val studyCoordinator = ReaderStudyCoordinator(
        bookId = bookId,
        studyGateway = studyGateway,
        scope = viewModelScope,
    )
    val studyState: StateFlow<ReaderStudyUiState> = studyCoordinator.state

    private val jumpBackStack = pdfJumpBackStack()

    @Volatile
    private var activeSession: OpenedPdfSession? = null
    private var progressSaveJob: Job? = null
    private var autoCropJob: Job? = null

    private var viewportAspectRatio: Float = 0.52f
    private var sessionStartMillis: Long = System.currentTimeMillis()
    private var sessionStartProgress: Float = 0f

    init {
        observeEffectiveSettings()
        loadBook()
    }

    private fun observeEffectiveSettings() {
        viewModelScope.launch {
            combine(
                gateway.globalPreferences,
                gateway.observeOverride(bookId),
            ) { globalPrefs, _ ->
                gateway.resolveEffectivePdfSettings(bookId, globalPrefs) to globalPrefs.isEInkMode
            }.collect { (effective, eInk) ->
                _uiState.update { current ->
                    val filter = resolveEffectiveFilter(
                        selected = effective.colorFilterMode,
                        followSystemDark = effective.followSystemDarkFilter,
                        isSystemDark = current.isSystemDark,
                        isEInkMode = eInk,
                    )
                    val viewports = computeViewportsFor(
                        pageIndex = current.currentPageIndex,
                        metadata = current.metadata,
                        settings = effective,
                        autoProfile = current.autoCropProfile,
                        viewportAspect = viewportAspectRatio,
                    )
                    val safeSub = current.currentSubViewportIndex.coerceIn(0, (viewports.size - 1).coerceAtLeast(0))
                    current.copy(
                        effectiveSettings = effective,
                        isEInkMode = eInk,
                        effectiveColorFilter = filter,
                        currentPageViewports = viewports,
                        currentSubViewportIndex = safeSub,
                    )
                }
                if (effective.readingMode != PdfReadingMode.ORIGINAL &&
                    effective.customOddEvenCrop == null
                ) {
                    ensureAutoCropComputed()
                }
            }
        }
    }

    private fun loadBook(explicitPassword: String? = null, rememberPassword: Boolean = true) {
        viewModelScope.launch {
            if (bookId.isBlank()) {
                _uiState.update { it.copy(phase = PdfLoadPhase.Error("无效的 PDF ID")) }
                return@launch
            }
            val book = _uiState.value.book ?: runCatching { gateway.getBookById(bookId) }.getOrNull()
            if (book == null) {
                _uiState.update { it.copy(phase = PdfLoadPhase.Error("未找到该 PDF 记录")) }
                return@launch
            }

            _uiState.update { it.copy(phase = PdfLoadPhase.Loading, book = book) }

            val openResult = gateway.openBook(
                book = book,
                explicitPassword = explicitPassword,
                rememberPassword = rememberPassword,
            )
            when (openResult) {
                PdfSessionOpenResult.PasswordRequired -> {
                    _uiState.update { it.copy(phase = PdfLoadPhase.PasswordPrompt(isRetryError = false)) }
                }
                PdfSessionOpenResult.InvalidPassword -> {
                    _uiState.update { it.copy(phase = PdfLoadPhase.PasswordPrompt(isRetryError = true)) }
                }
                is PdfSessionOpenResult.Corrupted -> {
                    _uiState.update { it.copy(phase = PdfLoadPhase.Error("打开 PDF 失败：${openResult.reason}")) }
                }
                is PdfSessionOpenResult.Opened -> {
                    val session = openResult.session
                    if (session.metadata.pageCount <= 0) {
                        session.close()
                        _uiState.update { it.copy(phase = PdfLoadPhase.Error("该 PDF 不包含任何页面")) }
                        return@launch
                    }

                    activeSession = session
                    val restored = routeLocator ?: (LocatorJson.decodeOrNull(book.lastLocatorJson) as? PdfLocator)
                    val initialPage = (restored?.pageIndex ?: 0).coerceIn(0, session.metadata.pageCount - 1)
                    val initialSub = restored?.quoteSnippet
                        ?.takeIf { it.startsWith("col:") }
                        ?.removePrefix("col:")
                        ?.toIntOrNull()
                        ?: 0

                    val globalPrefs = gateway.globalPreferences.first()
                    val effective = gateway.resolveEffectivePdfSettings(book.id, globalPrefs)
                    val filter = resolveEffectiveFilter(
                        selected = effective.colorFilterMode,
                        followSystemDark = effective.followSystemDarkFilter,
                        isSystemDark = _uiState.value.isSystemDark,
                        isEInkMode = globalPrefs.isEInkMode,
                    )
                    val viewports = computeViewportsFor(
                        pageIndex = initialPage,
                        metadata = session.metadata,
                        settings = effective,
                        autoProfile = _uiState.value.autoCropProfile,
                        viewportAspect = viewportAspectRatio,
                    )
                    val safeSub = initialSub.coerceIn(0, (viewports.size - 1).coerceAtLeast(0))
                    val initialProgress = computeProgress(initialPage, session.metadata.pageCount)

                    sessionStartMillis = System.currentTimeMillis()
                    sessionStartProgress = initialProgress

                    _uiState.update {
                        it.copy(
                            phase = PdfLoadPhase.Ready,
                            book = book,
                            metadata = session.metadata,
                            currentPageIndex = initialPage,
                            currentSubViewportIndex = safeSub,
                            currentPageViewports = viewports,
                            progress = initialProgress,
                            effectiveSettings = effective,
                            isEInkMode = globalPrefs.isEInkMode,
                            effectiveColorFilter = filter,
                            hasRenderer = session.pageRenderer != null,
                        )
                    }

                    if (effective.readingMode != PdfReadingMode.ORIGINAL &&
                        effective.customOddEvenCrop == null
                    ) {
                        ensureAutoCropComputed()
                    }
                }
            }
        }
    }

    fun submitPassword(password: String, remember: Boolean) {
        if (password.isEmpty()) {
            _uiState.update { it.copy(phase = PdfLoadPhase.PasswordPrompt(isRetryError = true)) }
            return
        }
        loadBook(explicitPassword = password, rememberPassword = remember)
    }

    fun clearSavedPassword() {
        val fp = _uiState.value.book?.fileFingerprint ?: return
        viewModelScope.launch {
            gateway.clearSavedPassword(fp)
            _uiState.update { it.copy(statusMessage = "已清除该 PDF 保存的密码") }
        }
    }

    fun updateSystemDark(isDark: Boolean) {
        _uiState.update { current ->
            val filter = resolveEffectiveFilter(
                selected = current.effectiveSettings.colorFilterMode,
                followSystemDark = current.effectiveSettings.followSystemDarkFilter,
                isSystemDark = isDark,
                isEInkMode = current.isEInkMode,
            )
            current.copy(isSystemDark = isDark, effectiveColorFilter = filter)
        }
    }

    fun updateViewportAspectRatio(widthPx: Float, heightPx: Float) {
        if (widthPx <= 0f || heightPx <= 0f) return
        val next = (widthPx / heightPx).coerceIn(0.25f, 3f)
        if (kotlin.math.abs(next - viewportAspectRatio) < 0.02f) return
        viewportAspectRatio = next
        _uiState.update { current ->
            val viewports = computeViewportsFor(
                pageIndex = current.currentPageIndex,
                metadata = current.metadata,
                settings = current.effectiveSettings,
                autoProfile = current.autoCropProfile,
                viewportAspect = viewportAspectRatio,
            )
            current.copy(
                currentPageViewports = viewports,
                currentSubViewportIndex = current.currentSubViewportIndex.coerceIn(0, (viewports.size - 1).coerceAtLeast(0)),
            )
        }
    }

    private fun ensureAutoCropComputed() {
        val session = activeSession ?: return
        if (autoCropJob?.isActive == true) return
        autoCropJob = viewModelScope.launch {
            val profile = session.computeAutoOddEvenCropProfile()
            _uiState.update { current ->
                val viewports = computeViewportsFor(
                    pageIndex = current.currentPageIndex,
                    metadata = current.metadata,
                    settings = current.effectiveSettings,
                    autoProfile = profile,
                    viewportAspect = viewportAspectRatio,
                )
                current.copy(
                    autoCropProfile = profile,
                    currentPageViewports = viewports,
                    currentSubViewportIndex = current.currentSubViewportIndex.coerceIn(0, (viewports.size - 1).coerceAtLeast(0)),
                )
            }
        }
    }

    fun stepForward() {
        val state = _uiState.value
        val meta = state.metadata ?: return
        val next = PdfColumnFlowPlanner.stepNext(
            pageIndex = state.currentPageIndex,
            subIndex = state.currentSubViewportIndex,
            totalPages = meta.pageCount,
            subViewportCountForPage = { pageIdx ->
                computeViewportsFor(
                    pageIndex = pageIdx,
                    metadata = meta,
                    settings = state.effectiveSettings,
                    autoProfile = state.autoCropProfile,
                    viewportAspect = viewportAspectRatio,
                ).size
            },
        ) ?: return
        applyPosition(next.pageIndex, next.subIndex, meta)
    }

    fun stepBackward() {
        val state = _uiState.value
        val meta = state.metadata ?: return
        val prev = PdfColumnFlowPlanner.stepPrevious(
            pageIndex = state.currentPageIndex,
            subIndex = state.currentSubViewportIndex,
            totalPages = meta.pageCount,
            subViewportCountForPage = { pageIdx ->
                computeViewportsFor(
                    pageIndex = pageIdx,
                    metadata = meta,
                    settings = state.effectiveSettings,
                    autoProfile = state.autoCropProfile,
                    viewportAspect = viewportAspectRatio,
                ).size
            },
        ) ?: return
        applyPosition(prev.pageIndex, prev.subIndex, meta)
    }

    fun jumpToPage(pageIndex: Int, pushToJumpBack: Boolean = true) {
        val state = _uiState.value
        val meta = state.metadata ?: return
        val target = pageIndex.coerceIn(0, meta.pageCount - 1)
        if (pushToJumpBack && target != state.currentPageIndex) {
            jumpBackStack.push(
                PdfLocator(
                    pageIndex = state.currentPageIndex,
                    quoteSnippet = if (state.currentSubViewportIndex > 0) "col:${state.currentSubViewportIndex}" else "",
                ),
            )
        }
        applyPosition(target, subIndex = 0, meta = meta, immediateSave = true)
    }

    fun jumpBack() {
        val target = jumpBackStack.pop() ?: return
        val meta = _uiState.value.metadata ?: return
        val sub = target.quoteSnippet
            .takeIf { it.startsWith("col:") }
            ?.removePrefix("col:")
            ?.toIntOrNull()
            ?: 0
        applyPosition(target.pageIndex.coerceIn(0, meta.pageCount - 1), subIndex = sub, meta = meta, immediateSave = true)
    }

    private fun applyPosition(
        pageIndex: Int,
        subIndex: Int,
        meta: PdfDocumentMetadata,
        immediateSave: Boolean = false,
    ) {
        val state = _uiState.value
        val viewports = computeViewportsFor(
            pageIndex = pageIndex,
            metadata = meta,
            settings = state.effectiveSettings,
            autoProfile = state.autoCropProfile,
            viewportAspect = viewportAspectRatio,
        )
        val safeSub = subIndex.coerceIn(0, (viewports.size - 1).coerceAtLeast(0))
        val progress = computeProgress(pageIndex, meta.pageCount)

        _uiState.update {
            it.copy(
                currentPageIndex = pageIndex,
                currentSubViewportIndex = safeSub,
                currentPageViewports = viewports,
                progress = progress,
                canJumpBack = jumpBackStack.canGoBack,
                jumpBackCount = jumpBackStack.size,
                activeWordTap = null,
            )
        }

        if (immediateSave) {
            progressSaveJob?.cancel()
            viewModelScope.launch {
                gateway.saveProgress(bookId, pageIndex, meta.pageCount, safeSub)
            }
        } else {
            scheduleDebouncedSave(pageIndex, meta.pageCount, safeSub)
        }
    }

    suspend fun renderPageBitmap(
        pageIndex: Int,
        targetWidthPx: Int,
        targetHeightPx: Int,
        viewport: PdfViewportRect,
    ): Bitmap? {
        val renderer = activeSession?.pageRenderer ?: return null
        return renderer.renderRegionBitmap(
            pageIndex = pageIndex,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx,
            region = viewport,
            // Color filter is applied zero-copy via Compose ColorFilter.colorMatrix
            filterMode = PdfColorFilterMode.ORIGINAL,
            cacheResult = true,
        )
    }

    fun onPageCoordinateTap(
        pageIndex: Int,
        normX: Float,
        normY: Float,
        screenX: Float,
        screenY: Float,
    ) {
        val session = activeSession ?: return
        viewModelScope.launch {
            when (val lookup = session.lookupWordAt(pageIndex, normX, normY, screenX, screenY)) {
                is PdfWordLookupResult.DigitalHit -> {
                    _uiState.update { it.copy(activeWordTap = lookup.event, pendingAreaNoteLocator = null) }
                    studyCoordinator.lookupWord(lookup.event)
                }
                is PdfWordLookupResult.OcrHit -> {
                    _uiState.update { it.copy(activeWordTap = lookup.event, pendingAreaNoteLocator = null) }
                    studyCoordinator.lookupWord(lookup.event)
                }
                is PdfWordLookupResult.NeedsOcrFallback,
                PdfWordLookupResult.NoHit,
                -> {
                    _uiState.update {
                        it.copy(
                            activeWordTap = null,
                            pendingAreaNoteLocator = PdfLocator(
                                pageIndex = pageIndex,
                                normX = normX.coerceIn(0f, 1f),
                                normY = normY.coerceIn(0f, 1f),
                            ),
                        )
                    }
                    studyCoordinator.dismissLookup()
                }
            }
        }
    }

    fun dismissWordTap() {
        _uiState.update { it.copy(activeWordTap = null, pendingAreaNoteLocator = null) }
        studyCoordinator.dismissLookup()
    }

    fun openPendingAreaNoteEditor() {
        val loc = _uiState.value.pendingAreaNoteLocator ?: return
        _uiState.update { it.copy(pendingAreaNoteLocator = null) }
        studyCoordinator.openNewAnnotation(
            excerpt = "第 ${loc.pageIndex + 1} 页 · 区域便签",
            locator = loc,
            type = AnnotationType.AREA_NOTE,
        )
    }

    fun dismissPendingAreaNote() {
        _uiState.update { it.copy(pendingAreaNoteLocator = null) }
    }

    fun jumpToNote(note: NoteAnnotation) {
        val loc = note.locator as? PdfLocator ?: return
        setSheet(null)
        jumpToPage(loc.pageIndex, pushToJumpBack = true)
    }

    fun toggleHud() {
        _uiState.update { it.copy(hudVisible = !it.hudVisible, activeWordTap = null) }
    }

    fun setSheet(sheet: PdfSheet?) {
        _uiState.update { it.copy(activeSheet = sheet, activeWordTap = null) }
    }

    fun setBrightnessOverride(value: Float?) {
        _uiState.update { it.copy(brightnessOverride = value) }
    }

    fun setSingleTapWordLookup(enabled: Boolean) {
        _uiState.update { it.copy(singleTapWordLookup = enabled) }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setReadingMode(mode: PdfReadingMode) {
        gateway.updateOverride(bookId) { it.copy(pdfReadingMode = mode) }
    }

    fun setColorFilterMode(mode: PdfColorFilterMode) {
        gateway.updateOverride(bookId) { it.copy(pdfColorFilterMode = mode) }
    }

    fun setFollowSystemDarkFilter(enabled: Boolean) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setPdfFollowSystemDarkFilter(enabled) }
        }
    }

    fun setDualColumnOverlap(overlap: Float) {
        gateway.updateOverride(bookId) { it.copy(pdfDualColumnOverlap = overlap.coerceIn(0.05f, 0.20f)) }
    }

    fun updateCurrentParityCrop(margins: PdfCropMargins) {
        val state = _uiState.value
        val base = state.activeCropProfile
        val updated = if (state.currentParityIsOdd) {
            base.copy(oddMargins = margins)
        } else {
            base.copy(evenMargins = margins)
        }
        gateway.updateOverride(bookId) { it.copy(pdfCustomOddEvenCrop = updated) }
    }

    fun clearCustomCrop() {
        gateway.updateOverride(bookId) { it.copy(pdfCustomOddEvenCrop = null) }
        _uiState.update { it.copy(statusMessage = "已恢复自动奇偶页切边") }
    }

    fun setOrientationLock(lock: ScreenOrientationLock) {
        gateway.updateOverride(bookId) { it.copy(screenOrientationLock = lock) }
    }

    fun setVolumeKeyPageTurn(enabled: Boolean) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setVolumeKeyPageTurn(enabled) }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setKeepScreenOn(enabled) }
        }
    }

    fun resetBookSettings() {
        gateway.resetBookOverrides(bookId)
        _uiState.update { it.copy(statusMessage = "已重置当前 PDF 排版设置") }
    }

    fun onResumeSession(nowMillis: Long = System.currentTimeMillis()) {
        sessionStartMillis = nowMillis
        sessionStartProgress = _uiState.value.progress
    }

    fun flushProgressAndSession(nowMillis: Long = System.currentTimeMillis()) {
        progressSaveJob?.cancel()
        val state = _uiState.value
        val book = state.book ?: return
        val pageCount = state.metadata?.pageCount ?: return
        val started = sessionStartMillis
        val startProgress = sessionStartProgress
        sessionStartMillis = nowMillis
        sessionStartProgress = state.progress

        viewModelScope.launch {
            gateway.saveProgress(
                bookId = book.id,
                pageIndex = state.currentPageIndex,
                totalPages = pageCount,
                subViewportIndex = state.currentSubViewportIndex,
                readAtMillis = nowMillis,
            )
            gateway.recordSession(
                bookId = book.id,
                startedAt = started,
                endedAt = nowMillis,
                startProgress = startProgress,
                endProgress = state.progress,
            )
        }
    }

    suspend fun flushAndClose(nowMillis: Long = System.currentTimeMillis()) {
        progressSaveJob?.cancel()
        val state = _uiState.value
        val book = state.book
        val pageCount = state.metadata?.pageCount ?: 0
        if (book != null && pageCount > 0) {
            gateway.saveProgress(
                bookId = book.id,
                pageIndex = state.currentPageIndex,
                totalPages = pageCount,
                subViewportIndex = state.currentSubViewportIndex,
                readAtMillis = nowMillis,
            )
            gateway.recordSession(
                bookId = book.id,
                startedAt = sessionStartMillis,
                endedAt = nowMillis,
                startProgress = sessionStartProgress,
                endProgress = state.progress,
            )
        }
        closeSession()
    }

    internal fun closeSession() {
        progressSaveJob?.cancel()
        autoCropJob?.cancel()
        activeSession?.close()
        activeSession = null
    }

    override fun onCleared() {
        super.onCleared()
        closeSession()
    }

    private fun scheduleDebouncedSave(pageIndex: Int, totalPages: Int, subIndex: Int) {
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(PROGRESS_SAVE_DEBOUNCE_MS)
            gateway.saveProgress(bookId, pageIndex, totalPages, subIndex)
        }
    }

    private fun resolveEffectiveFilter(
        selected: PdfColorFilterMode,
        followSystemDark: Boolean,
        isSystemDark: Boolean,
        isEInkMode: Boolean,
    ): PdfColorFilterMode = when {
        selected != PdfColorFilterMode.ORIGINAL -> selected
        isEInkMode -> PdfColorFilterMode.HIGH_CONTRAST_EINK
        isSystemDark && followSystemDark -> PdfColorFilterMode.NIGHT_SOFT_INVERT
        else -> PdfColorFilterMode.ORIGINAL
    }

    private fun computeViewportsFor(
        pageIndex: Int,
        metadata: PdfDocumentMetadata?,
        settings: EffectivePdfReaderSettings,
        autoProfile: PdfOddEvenCropProfile,
        viewportAspect: Float,
    ): List<PdfViewportRect> {
        val profile = settings.customOddEvenCrop ?: autoProfile
        val margins = profile.marginsForPage(pageIndex)
        return when (settings.readingMode) {
            PdfReadingMode.ORIGINAL -> listOf(PdfViewportRect(0f, 0f, 1f, 1f))
            PdfReadingMode.AUTO_CROP -> listOf(
                PdfViewportRect(margins.left, margins.top, margins.right, margins.bottom),
            )
            PdfReadingMode.DUAL_COLUMN -> {
                val pageAspect = metadata?.pages?.getOrNull(pageIndex)?.effectiveAspectRatio ?: 0.707f
                PdfColumnFlowPlanner.planPageViewports(
                    contentMargins = margins,
                    pageAspectRatio = pageAspect,
                    viewportAspectRatio = viewportAspect,
                    columnCount = 2,
                    verticalOverlapRatio = settings.dualColumnOverlap,
                )
            }
        }
    }

    private fun computeProgress(pageIndex: Int, totalPages: Int): Float {
        if (totalPages <= 0) return 0f
        if (totalPages == 1) return 1f
        return (pageIndex.coerceIn(0, totalPages - 1).toFloat() / (totalPages - 1).toFloat()).coerceIn(0f, 1f)
    }

    private fun decodeBookId(raw: String): String =
        runCatching { URLDecoder.decode(raw, Charsets.UTF_8.name()) }.getOrDefault(raw)

    private companion object {
        const val PROGRESS_SAVE_DEBOUNCE_MS = 400L
    }
}
