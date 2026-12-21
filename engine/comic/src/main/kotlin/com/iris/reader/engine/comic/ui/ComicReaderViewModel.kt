package com.iris.reader.engine.comic.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iris.reader.core.datastore.EffectiveComicReaderSettings
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.study.NoOpReaderStudyGateway
import com.iris.reader.core.ui.study.ReaderStudyCoordinator
import com.iris.reader.core.ui.study.ReaderStudyUiState
import com.iris.reader.engine.comic.interaction.ComicLongPressEvent
import com.iris.reader.engine.comic.ocr.ComicPageOcrRecognizer
import com.iris.reader.engine.comic.ocr.NoOpComicPageOcrRecognizer
import com.iris.reader.engine.comic.repository.ComicPageResult
import com.iris.reader.engine.comic.repository.OpenedComicSession
import com.iris.reader.engine.comic.source.ComicPageDimensions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

enum class ComicSheet {
    MODE,
    DISPLAY,
    JUMP_PAGE,
    MORE,
}

data class ComicReaderUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val book: Book? = null,
    val totalPages: Int = 0,
    val currentPageIndex: Int = 0,
    val jumpVersion: Int = 0,
    val progress: Float = 0f,
    val pageStates: Map<Int, ComicPageSlotState> = emptyMap(),
    val pageDimensions: Map<Int, ComicPageDimensions> = emptyMap(),
    val effectiveSettings: EffectiveComicReaderSettings = EffectiveComicReaderSettings(
        readingMode = ComicReadingMode.WEBTOON,
        autoCropBorders = false,
        dualPageInLandscape = true,
        coverPageOffset = true,
        canvasBackground = ComicCanvasBackground.PURE_BLACK,
        screenOrientationLock = ScreenOrientationLock.SYSTEM,
        volumeKeyPageTurn = true,
        keepScreenOn = true,
    ),
    val hudVisible: Boolean = false,
    val activeSheet: ComicSheet? = null,
    val brightnessOverride: Float? = null,
    val activeLongPress: ComicLongPressEvent? = null,
    val isRunningOcr: Boolean = false,
    val statusMessage: String? = null,
)

@HiltViewModel
class ComicReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val gateway: ComicReaderGateway,
    studyGateway: ReaderStudyGateway,
    private val ocrRecognizer: ComicPageOcrRecognizer,
) : ViewModel() {

    constructor(
        savedStateHandle: SavedStateHandle,
        gateway: ComicReaderGateway,
    ) : this(savedStateHandle, gateway, NoOpReaderStudyGateway, NoOpComicPageOcrRecognizer)

    private val bookId: String = decodeBookId(savedStateHandle.get<String>("bookId").orEmpty())
    private val routeLocator: ComicLocator? = savedStateHandle.get<String>("locator")
        ?.takeIf { it.isNotBlank() }
        ?.let { raw -> decodeBookId(raw) }
        ?.let { decoded -> LocatorJson.decodeOrNull(decoded) as? ComicLocator }

    private val _uiState = MutableStateFlow(ComicReaderUiState())
    val uiState: StateFlow<ComicReaderUiState> = _uiState.asStateFlow()

    val studyCoordinator = ReaderStudyCoordinator(
        bookId = bookId,
        studyGateway = studyGateway,
        scope = viewModelScope,
    )
    val studyState: StateFlow<ReaderStudyUiState> = studyCoordinator.state

    private val _pageTurnCommands = MutableSharedFlow<PageTurnDirection>(extraBufferCapacity = 8)
    val pageTurnCommands: SharedFlow<PageTurnDirection> = _pageTurnCommands.asSharedFlow()

    @Volatile
    private var activeSession: OpenedComicSession? = null
    private val inFlightPageJobs = ConcurrentHashMap<Int, Job>()
    private var progressSaveJob: Job? = null

    private var sessionStartMillis: Long = System.currentTimeMillis()
    private var sessionStartProgress: Float = 0f
    private var lastAutoCropSetting: Boolean? = null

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
                gateway.resolveEffectiveComicSettings(bookId, globalPrefs)
            }.collect { resolved ->
                val prevCrop = lastAutoCropSetting
                lastAutoCropSetting = resolved.autoCropBorders
                _uiState.update { it.copy(effectiveSettings = resolved) }

                val session = activeSession
                if (prevCrop != null && prevCrop != resolved.autoCropBorders && session != null) {
                    inFlightPageJobs.values.forEach { it.cancel() }
                    inFlightPageJobs.clear()
                    _uiState.update { it.copy(pageStates = emptyMap()) }
                    val current = _uiState.value.currentPageIndex
                    requestPage(current)
                    prefetchAround(current)
                }
            }
        }
    }

    private fun loadBook() {
        viewModelScope.launch {
            if (bookId.isBlank()) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "无效的漫画 ID") }
                return@launch
            }
            val book = runCatching { gateway.getBookById(bookId) }.getOrNull()
            if (book == null) {
                _uiState.update { it.copy(isLoading = false, errorMessage = "未找到该漫画记录") }
                return@launch
            }

            val globalPrefs = gateway.globalPreferences.first()
            val effective = gateway.resolveEffectiveComicSettings(book.id, globalPrefs)
            lastAutoCropSetting = effective.autoCropBorders

            val session = runCatching { gateway.openBook(book) }.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = book,
                        effectiveSettings = effective,
                        errorMessage = "打开漫画失败：${err.message ?: "未知错误"}",
                    )
                }
                return@launch
            }

            val total = session.pages.size
            if (total <= 0) {
                session.close()
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        book = book,
                        effectiveSettings = effective,
                        errorMessage = "该漫画中未包含受支持的图片页面",
                    )
                }
                return@launch
            }

            activeSession = session
            val restoredLocator = routeLocator ?: (LocatorJson.decodeOrNull(book.lastLocatorJson) as? ComicLocator)
            val initialPage = (restoredLocator?.pageIndex ?: 0).coerceIn(0, total - 1)
            val initialProgress = computeProgress(initialPage, total)

            sessionStartMillis = System.currentTimeMillis()
            sessionStartProgress = initialProgress

            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = null,
                    book = book,
                    totalPages = total,
                    currentPageIndex = initialPage,
                    progress = initialProgress,
                    effectiveSettings = effective,
                )
            }

            requestPage(initialPage)
            prefetchAround(initialPage)
        }
    }

    fun requestPage(pageIndex: Int) {
        val session = activeSession ?: return
        val total = _uiState.value.totalPages
        if (pageIndex !in 0 until total) return
        if (_uiState.value.pageStates[pageIndex] is ComicPageSlotState.Ready) return
        if (inFlightPageJobs[pageIndex]?.isActive == true) return

        val autoCrop = _uiState.value.effectiveSettings.autoCropBorders
        val job = viewModelScope.launch {
            try {
                when (val result = session.preparePage(pageIndex, autoCrop)) {
                    is ComicPageResult.Ready -> {
                        val prepared = result.page
                        _uiState.update { current ->
                            current.copy(
                                pageStates = current.pageStates + (pageIndex to ComicPageSlotState.Ready(prepared)),
                                pageDimensions = current.pageDimensions + (pageIndex to prepared.dimensions),
                            )
                        }
                    }

                    is ComicPageResult.Corrupted -> {
                        _uiState.update { current ->
                            current.copy(
                                pageStates = current.pageStates + (
                                    pageIndex to ComicPageSlotState.Corrupted(
                                        pageIndex = result.pageIndex,
                                        reason = result.reason,
                                    )
                                ),
                            )
                        }
                    }
                }
            } finally {
                inFlightPageJobs.remove(pageIndex)
            }
        }
        inFlightPageJobs[pageIndex] = job
    }

    fun retryPage(pageIndex: Int) {
        inFlightPageJobs.remove(pageIndex)?.cancel()
        _uiState.update { current ->
            current.copy(pageStates = current.pageStates + (pageIndex to ComicPageSlotState.Loading))
        }
        requestPage(pageIndex)
    }

    fun prefetchAround(currentPageIndex: Int) {
        val session = activeSession ?: return
        val autoCrop = _uiState.value.effectiveSettings.autoCropBorders
        session.prefetchAround(currentPageIndex, autoCrop)
    }

    fun onPageChanged(pageIndex: Int) {
        val state = _uiState.value
        if (state.totalPages <= 0) return
        val clamped = pageIndex.coerceIn(0, state.totalPages - 1)
        if (clamped == state.currentPageIndex) return

        val nextProgress = computeProgress(clamped, state.totalPages)
        _uiState.update {
            it.copy(
                currentPageIndex = clamped,
                progress = nextProgress,
                activeLongPress = null,
            )
        }
        prefetchAround(clamped)
        scheduleDebouncedProgressSave(clamped, state.totalPages)
    }

    fun jumpToPage(pageIndex: Int) {
        val state = _uiState.value
        if (state.totalPages <= 0) return
        val clamped = pageIndex.coerceIn(0, state.totalPages - 1)
        val nextProgress = computeProgress(clamped, state.totalPages)
        _uiState.update {
            it.copy(
                currentPageIndex = clamped,
                jumpVersion = it.jumpVersion + 1,
                progress = nextProgress,
                activeLongPress = null,
            )
        }
        requestPage(clamped)
        prefetchAround(clamped)
        viewModelScope.launch {
            gateway.saveProgress(bookId, clamped, state.totalPages)
        }
    }

    fun requestPageTurn(direction: PageTurnDirection) {
        _pageTurnCommands.tryEmit(direction)
    }

    fun toggleHud() {
        _uiState.update {
            it.copy(
                hudVisible = !it.hudVisible,
                activeLongPress = null,
            )
        }
    }

    fun setSheet(sheet: ComicSheet?) {
        _uiState.update { it.copy(activeSheet = sheet, activeLongPress = null) }
    }

    fun setBrightnessOverride(value: Float?) {
        _uiState.update { it.copy(brightnessOverride = value) }
    }

    fun onLongPressPin(event: ComicLongPressEvent) {
        _uiState.update { it.copy(activeLongPress = event) }
    }

    fun dismissLongPressPin() {
        _uiState.update { it.copy(activeLongPress = null) }
    }

    fun openPinAnnotationEditor(event: ComicLongPressEvent) {
        _uiState.update { it.copy(activeLongPress = null) }
        studyCoordinator.openNewAnnotation(
            excerpt = "第 ${event.locator.pageIndex + 1} 页图钉",
            locator = event.locator,
            type = AnnotationType.COMIC_PIN,
        )
    }

    fun runRegionalOcrAtPin(event: ComicLongPressEvent) {
        _uiState.update { it.copy(activeLongPress = null) }
        val ready = _uiState.value.pageStates[event.pageIndex] as? ComicPageSlotState.Ready
        if (ready == null) {
            _uiState.update { it.copy(statusMessage = "当前页尚未加载完成，请稍后重试") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningOcr = true) }
            val hit = runCatching {
                ocrRecognizer.recognizeAtPin(
                    bookId = bookId,
                    pageIndex = event.pageIndex,
                    cachedFile = ready.page.cachedFile,
                    dimensions = ready.page.dimensions,
                    pinX = event.locator.pinX,
                    pinY = event.locator.pinY,
                )
            }.getOrNull()
            _uiState.update { it.copy(isRunningOcr = false) }
            if (hit != null) {
                studyCoordinator.lookupWord(hit)
            } else {
                _uiState.update { it.copy(statusMessage = "该区域未识别到文字，可直接贴图钉留言") }
            }
        }
    }

    fun jumpToNote(note: NoteAnnotation) {
        val loc = note.locator as? ComicLocator ?: return
        _uiState.update { it.copy(activeSheet = null, activeLongPress = null) }
        jumpToPage(loc.pageIndex)
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setReadingMode(mode: ComicReadingMode) {
        gateway.updateOverride(bookId) { it.copy(comicReadingMode = mode) }
    }

    fun setAutoCropBorders(enabled: Boolean) {
        gateway.updateOverride(bookId) { it.copy(comicAutoCropBorders = enabled) }
    }

    fun setDualPageInLandscape(enabled: Boolean) {
        gateway.updateOverride(bookId) { it.copy(comicDualPageInLandscape = enabled) }
    }

    fun setCoverPageOffset(enabled: Boolean) {
        gateway.updateOverride(bookId) { it.copy(comicCoverPageOffset = enabled) }
    }

    fun setCanvasBackground(background: ComicCanvasBackground) {
        gateway.updateOverride(bookId) { it.copy(comicCanvasBackground = background) }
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
        _uiState.update { it.copy(statusMessage = "已重置当前漫画设置") }
    }

    fun onResumeSession(nowMillis: Long = System.currentTimeMillis()) {
        sessionStartMillis = nowMillis
        sessionStartProgress = _uiState.value.progress
    }

    fun flushProgressAndSession(nowMillis: Long = System.currentTimeMillis()) {
        progressSaveJob?.cancel()
        val state = _uiState.value
        val book = state.book ?: return
        val started = sessionStartMillis
        val startProgress = sessionStartProgress
        sessionStartMillis = nowMillis
        sessionStartProgress = state.progress

        viewModelScope.launch {
            persistProgressAndSession(
                bookId = book.id,
                pageIndex = state.currentPageIndex,
                totalPages = state.totalPages,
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
        if (book != null && state.totalPages > 0) {
            persistProgressAndSession(
                bookId = book.id,
                pageIndex = state.currentPageIndex,
                totalPages = state.totalPages,
                startedAt = sessionStartMillis,
                endedAt = nowMillis,
                startProgress = sessionStartProgress,
                endProgress = state.progress,
            )
            sessionStartMillis = nowMillis
            sessionStartProgress = state.progress
        }
        closeSession()
    }

    internal fun closeSession() {
        progressSaveJob?.cancel()
        inFlightPageJobs.values.forEach { it.cancel() }
        inFlightPageJobs.clear()
        activeSession?.close()
        activeSession = null
    }

    override fun onCleared() {
        super.onCleared()
        closeSession()
    }

    private suspend fun persistProgressAndSession(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    ) {
        if (totalPages > 0) {
            gateway.saveProgress(
                bookId = bookId,
                pageIndex = pageIndex,
                totalPages = totalPages,
                readAtMillis = endedAt,
            )
        }
        gateway.recordSession(
            bookId = bookId,
            startedAt = startedAt,
            endedAt = endedAt,
            startProgress = startProgress,
            endProgress = endProgress,
        )
    }

    private fun scheduleDebouncedProgressSave(pageIndex: Int, totalPages: Int) {
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            delay(PROGRESS_SAVE_DEBOUNCE_MS)
            gateway.saveProgress(bookId, pageIndex, totalPages)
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
