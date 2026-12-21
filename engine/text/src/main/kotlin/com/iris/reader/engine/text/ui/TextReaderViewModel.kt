package com.iris.reader.engine.text.ui

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.EffectiveBookReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ImportedFont
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PageTurnMode
import com.iris.reader.core.model.ReaderCanvasTheme
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.ReplaceRule
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.model.textJumpBackStack
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.study.NoOpReaderStudyGateway
import com.iris.reader.core.ui.study.ReaderStudyCoordinator
import com.iris.reader.core.ui.study.ReaderStudyUiState
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.epub.EpubResource
import com.iris.reader.engine.text.repository.BookTocEntry
import com.iris.reader.engine.text.repository.ChapterRenderContent
import com.iris.reader.engine.text.repository.OpenedTextBook
import com.iris.reader.engine.text.search.BookSearchHit
import com.iris.reader.engine.text.search.IndexingState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URLDecoder
import java.util.UUID
import javax.inject.Inject

enum class ReaderSheet {
    TOC,
    THEME,
    TYPOGRAPHY,
    BEHAVIOR_PURIFY,
    SEARCH,
    MORE,
}

data class TextReaderUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val book: Book? = null,
    val openedBook: OpenedTextBook? = null,
    val chapterContent: ChapterRenderContent? = null,
    val currentChapterIndex: Int = 0,
    val currentCharOffset: Int = 0,
    val currentChapterRatio: Float = 0f,
    val currentSnippet: String = "",
    val overallProgress: Float = 0f,
    val startAtLastPage: Boolean = false,
    val pendingFragment: String? = null,
    val preferences: UserPreferences = UserPreferences(),
    val bookOverride: BookReaderOverride = BookReaderOverride(),
    val effectiveSettings: EffectiveBookReaderSettings = EffectiveBookReaderSettings(
        manualCharsetName = null,
        overrideBookStyles = true,
        mergeHardLineBreaks = false,
        screenOrientationLock = ScreenOrientationLock.SYSTEM,
        dimImagesInDarkMode = true,
        volumeKeyPageTurn = true,
        keepScreenOn = true,
        followSystemDarkForCanvas = true,
        combinedReplaceRules = emptyList(),
    ),
    val globalRules: List<ReplaceRule> = emptyList(),
    val importedFonts: List<ImportedFont> = emptyList(),
    val canJumpBack: Boolean = false,
    val jumpBackCount: Int = 0,
    val hudVisible: Boolean = false,
    val activeSheet: ReaderSheet? = null,
    val brightnessOverride: Float? = null,
    val singleTapWordLookup: Boolean = false,
    val activeWordTap: WordTapEvent? = null,
    val searchQuery: String = "",
    val searchHits: List<BookSearchHit> = emptyList(),
    val isSearching: Boolean = false,
    val indexingState: IndexingState = IndexingState.Idle,
    val statusMessage: String? = null,
    val systemDark: Boolean = false,
    val hasExternalCdnRefs: Boolean = false,
    val allowExternalHttpsOnce: Boolean = false,
    val fragmentJumpNonce: Int = 0,
) {
    val effectiveCanvasTheme: ReaderCanvasTheme
        get() = if (effectiveSettings.followSystemDarkForCanvas && systemDark) {
            if (preferences.canvasTheme == ReaderCanvasTheme.OLED_BLACK) {
                ReaderCanvasTheme.OLED_BLACK
            } else {
                ReaderCanvasTheme.INK_NIGHT
            }
        } else {
            preferences.canvasTheme
        }

    val isEpub: Boolean
        get() = openedBook?.epubPackage != null

    val isMarkdownOrHtml: Boolean
        get() = book?.format == BookFormat.MARKDOWN || book?.format == BookFormat.HTML

    val isWebDocument: Boolean
        get() = isEpub || isMarkdownOrHtml

    val currentChapterTitle: String
        get() = when (val c = chapterContent) {
            is ChapterRenderContent.Txt -> c.title
            is ChapterRenderContent.Epub -> c.title
            null -> openedBook?.tocEntries?.firstOrNull { it.chapterIndex == currentChapterIndex }?.title.orEmpty()
        }
}

@HiltViewModel
class TextReaderViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val gateway: TextReaderGateway,
    private val clockMillis: () -> Long,
    studyGateway: ReaderStudyGateway = NoOpReaderStudyGateway,
) : ViewModel() {

    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        gateway: TextReaderGateway,
        studyGateway: ReaderStudyGateway,
    ) : this(savedStateHandle, gateway, System::currentTimeMillis, studyGateway)

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])
    private val routeLocator: TextLocator? = savedStateHandle.get<String>("locator")
        ?.takeIf { it.isNotBlank() }
        ?.let { raw -> runCatching { URLDecoder.decode(raw, Charsets.UTF_8.name()) }.getOrDefault(raw) }
        ?.let { decoded -> LocatorJson.decodeOrNull(decoded) as? TextLocator }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val jumpBackStack = textJumpBackStack()

    val studyCoordinator = ReaderStudyCoordinator(
        bookId = bookId,
        studyGateway = studyGateway,
        scope = viewModelScope,
    )
    val studyState: StateFlow<ReaderStudyUiState> = studyCoordinator.state

    private val _uiState = MutableStateFlow(TextReaderUiState())
    val uiState: StateFlow<TextReaderUiState> = _uiState.asStateFlow()

    private val _pageTurnCommands = MutableSharedFlow<PageTurnDirection>(extraBufferCapacity = 4)
    val pageTurnCommands: SharedFlow<PageTurnDirection> = _pageTurnCommands.asSharedFlow()

    private var saveJob: Job? = null
    private var indexingJob: Job? = null
    private var sessionStartedAtMillis: Long? = null
    private var sessionStartProgress: Float = 0f

    init {
        observeStreams()
        openInitialBook()
    }

    private fun observeStreams() {
        viewModelScope.launch {
            gateway.globalPreferences.collect { prefs ->
                val effective = gateway.resolveEffectiveSettings(bookId, prefs)
                val parsedGlobal = parseGlobalRules(prefs.globalReplaceRulesJson)
                _uiState.update { state ->
                    state.copy(
                        preferences = prefs,
                        effectiveSettings = effective,
                        globalRules = parsedGlobal,
                    )
                }
            }
        }
        viewModelScope.launch {
            gateway.importedFonts.collect { fonts ->
                _uiState.update { it.copy(importedFonts = fonts) }
            }
        }
        viewModelScope.launch {
            gateway.observeOverride(bookId).collect { override ->
                val effective = gateway.resolveEffectiveSettings(bookId, _uiState.value.preferences)
                _uiState.update {
                    it.copy(
                        bookOverride = override,
                        effectiveSettings = effective,
                    )
                }
            }
        }
        viewModelScope.launch {
            gateway.observeIndexingState(bookId).collect { indexing ->
                _uiState.update { it.copy(indexingState = indexing) }
            }
        }
    }

    private fun openInitialBook() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val book = gateway.getBookById(bookId)
                if (book == null) {
                    _uiState.update { it.copy(isLoading = false, errorMessage = "未找到该书籍记录") }
                    return@launch
                }
                val prefs = gateway.globalPreferences.first()
                val effective = gateway.resolveEffectiveSettings(bookId, prefs)
                val opened = gateway.openBook(book)
                val savedLocator = routeLocator ?: (LocatorJson.decodeOrNull(book.lastLocatorJson) as? TextLocator)
                val maxIdx = (opened.totalChapters - 1).coerceAtLeast(0)
                val initialChapter = (savedLocator?.chapterIndex ?: 0).coerceIn(0, maxIdx)
                val initialOffset = (savedLocator?.charOffset ?: 0).coerceAtLeast(0)
                val overall = computeOverallProgress(initialChapter, 0f, opened.totalChapters)

                _uiState.update {
                    it.copy(
                        book = book,
                        openedBook = opened,
                        preferences = prefs,
                        effectiveSettings = effective,
                        globalRules = parseGlobalRules(prefs.globalReplaceRulesJson),
                        currentChapterIndex = initialChapter,
                        currentCharOffset = initialOffset,
                        overallProgress = overall.coerceAtLeast(book.progress.coerceIn(0f, 1f)),
                    )
                }
                sessionStartedAtMillis = clockMillis()
                sessionStartProgress = _uiState.value.overallProgress

                loadCurrentChapterInternal(
                    opened = opened,
                    chapterIndex = initialChapter,
                    charOffset = initialOffset,
                    fragment = null,
                    startAtLastPage = false,
                )
                startBackgroundIndexing(opened)
            } catch (err: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "打开书籍失败：${err.message ?: "未知错误"}",
                    )
                }
            }
        }
    }

    fun updateSystemDark(isDark: Boolean) {
        if (_uiState.value.systemDark == isDark) return
        val wasWeb = _uiState.value.isWebDocument
        _uiState.update { it.copy(systemDark = isDark) }
        if (wasWeb) {
            reloadCurrentChapter()
        }
    }

    fun allowExternalCdnForSession() {
        if (_uiState.value.allowExternalHttpsOnce) return
        _uiState.update {
            it.copy(
                allowExternalHttpsOnce = true,
                statusMessage = "已为本次会话放行只读外部资源",
            )
        }
        reloadCurrentChapter()
    }

    fun onResumeSession() {
        if (sessionStartedAtMillis == null && _uiState.value.book != null) {
            sessionStartedAtMillis = clockMillis()
            sessionStartProgress = _uiState.value.overallProgress
        }
    }

    fun flushProgressAndSession() {
        saveJob?.cancel()
        val state = _uiState.value
        val book = state.book ?: return
        val started = sessionStartedAtMillis
        val now = clockMillis()
        sessionStartedAtMillis = null

        val locator = TextLocator(
            chapterIndex = state.currentChapterIndex,
            charOffset = state.currentCharOffset,
            quoteSnippet = state.currentSnippet.take(64),
        )
        viewModelScope.launch {
            gateway.saveProgress(
                bookId = book.id,
                locator = locator,
                progress = state.overallProgress,
                readAtMillis = now,
            )
            if (started != null) {
                gateway.recordSession(
                    bookId = book.id,
                    startedAt = started,
                    endedAt = now,
                    startProgress = sessionStartProgress,
                    endProgress = state.overallProgress,
                )
            }
        }
    }

    fun toggleHud() {
        _uiState.update {
            it.copy(
                hudVisible = !it.hudVisible,
                activeWordTap = null,
            )
        }
    }

    fun setSheet(sheet: ReaderSheet?) {
        _uiState.update { it.copy(activeSheet = sheet, activeWordTap = null) }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun requestPageTurn(direction: PageTurnDirection) {
        _pageTurnCommands.tryEmit(direction)
    }

    fun setBrightnessOverride(value: Float?) {
        _uiState.update { it.copy(brightnessOverride = value) }
    }

    fun setSingleTapWordLookup(enabled: Boolean) {
        _uiState.update { it.copy(singleTapWordLookup = enabled) }
    }

    fun onWordTapped(event: WordTapEvent) {
        _uiState.update { it.copy(activeWordTap = event) }
        studyCoordinator.lookupWord(event)
    }

    fun dismissWordTap() {
        _uiState.update { it.copy(activeWordTap = null) }
        studyCoordinator.dismissLookup()
    }

    fun openAnnotationById(noteId: String) {
        val note = studyState.value.bookNotes.firstOrNull { it.id == noteId } ?: return
        studyCoordinator.openEditAnnotation(note)
    }

    fun jumpToNote(note: NoteAnnotation) {
        val loc = note.locator as? TextLocator ?: return
        setSheet(null)
        goToChapter(
            index = loc.chapterIndex,
            charOffset = loc.charOffset,
            fragment = null,
            pushCurrentToStack = true,
            startAtLastPage = false,
        )
    }

    fun onProgressChanged(charOffset: Int, chapterRatio: Float, snippet: String) {
        val state = _uiState.value
        val opened = state.openedBook ?: return
        val clampedRatio = chapterRatio.coerceIn(0f, 1f)
        val overall = computeOverallProgress(state.currentChapterIndex, clampedRatio, opened.totalChapters)
        _uiState.update {
            it.copy(
                currentCharOffset = charOffset.coerceAtLeast(0),
                currentChapterRatio = clampedRatio,
                currentSnippet = snippet,
                overallProgress = overall,
            )
        }
        scheduleDebouncedSave()
    }

    fun goToChapter(
        index: Int,
        charOffset: Int = 0,
        fragment: String? = null,
        pushCurrentToStack: Boolean = false,
        startAtLastPage: Boolean = false,
    ) {
        val state = _uiState.value
        val opened = state.openedBook ?: return
        if (opened.totalChapters <= 0) return
        val targetIdx = index.coerceIn(0, opened.totalChapters - 1)
        if (pushCurrentToStack) {
            pushCurrentPositionToStack()
        }
        if (targetIdx == state.currentChapterIndex && !fragment.isNullOrBlank() && state.isMarkdownOrHtml) {
            _uiState.update {
                it.copy(
                    pendingFragment = fragment,
                    fragmentJumpNonce = it.fragmentJumpNonce + 1,
                )
            }
            return
        }
        viewModelScope.launch {
            loadCurrentChapterInternal(
                opened = opened,
                chapterIndex = targetIdx,
                charOffset = charOffset.coerceAtLeast(0),
                fragment = fragment,
                startAtLastPage = startAtLastPage,
            )
        }
    }

    fun nextChapter() {
        val state = _uiState.value
        val opened = state.openedBook ?: return
        if (state.currentChapterIndex + 1 < opened.totalChapters) {
            goToChapter(state.currentChapterIndex + 1, charOffset = 0, startAtLastPage = false)
        } else {
            _uiState.update { it.copy(statusMessage = "已是最后一章") }
        }
    }

    fun previousChapter(goToLastPage: Boolean = true) {
        val state = _uiState.value
        if (state.currentChapterIndex > 0) {
            goToChapter(state.currentChapterIndex - 1, charOffset = 0, startAtLastPage = goToLastPage)
        } else {
            _uiState.update { it.copy(statusMessage = "已是第一章") }
        }
    }

    fun jumpFromToc(entry: BookTocEntry) {
        setSheet(null)
        goToChapter(
            index = entry.chapterIndex,
            charOffset = 0,
            fragment = entry.fragment,
            pushCurrentToStack = true,
            startAtLastPage = false,
        )
    }

    fun jumpFromSearchHit(hit: BookSearchHit) {
        setSheet(null)
        goToChapter(
            index = hit.chapterIndex,
            charOffset = hit.charOffset,
            fragment = null,
            pushCurrentToStack = true,
            startAtLastPage = false,
        )
    }

    fun jumpFromInternalLink(targetSpineIndex: Int, fragment: String?) {
        goToChapter(
            index = targetSpineIndex,
            charOffset = 0,
            fragment = fragment,
            pushCurrentToStack = true,
            startAtLastPage = false,
        )
    }

    fun jumpBack() {
        val target = jumpBackStack.pop() ?: return
        syncJumpStackState()
        val opened = _uiState.value.openedBook ?: return
        viewModelScope.launch {
            loadCurrentChapterInternal(
                opened = opened,
                chapterIndex = target.chapterIndex.coerceIn(0, (opened.totalChapters - 1).coerceAtLeast(0)),
                charOffset = target.charOffset.coerceAtLeast(0),
                fragment = null,
                startAtLastPage = false,
            )
        }
    }

    // ---- Book overrides & reset ----

    fun setManualCharset(charsetName: String?) {
        gateway.updateOverride(bookId) { it.copy(manualCharsetName = charsetName) }
        reopenBookAndReload()
    }

    fun setOverrideBookStyles(enabled: Boolean) {
        gateway.updateOverride(bookId) { it.copy(overrideBookStyles = enabled) }
        reopenBookAndReload()
    }

    fun setMergeHardLineBreaks(enabled: Boolean) {
        gateway.updateOverride(bookId) { it.copy(mergeHardLineBreaks = enabled) }
        reopenBookAndReload()
    }

    fun setScreenOrientationLock(lock: ScreenOrientationLock) {
        gateway.updateOverride(bookId) { it.copy(screenOrientationLock = lock) }
    }

    fun resetCurrentBookFormatting() {
        gateway.resetBookOverrides(bookId)
        _uiState.update { it.copy(statusMessage = "已重置当前书籍排版与编码覆写") }
        reopenBookAndReload()
    }

    // ---- Global preferences ----

    fun setCanvasTheme(theme: ReaderCanvasTheme) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setCanvasTheme(theme) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setFollowSystemDarkForCanvas(enabled: Boolean) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setFollowSystemDarkForCanvas(enabled) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setDimImagesInDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setDimImagesInDarkMode(enabled) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setFontSizeSp(sizeSp: Float) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setFontSizeSp(sizeSp) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setLineHeightMultiplier(multiplier: Float) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setLineHeightMultiplier(multiplier) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setParagraphSpacingEm(spacingEm: Float) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setParagraphSpacingEm(spacingEm) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setFirstLineIndentEm(indentEm: Float) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setFirstLineIndentEm(indentEm) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setHorizontalMarginDp(marginDp: Float) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setHorizontalMarginDp(marginDp) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setJustifyText(justify: Boolean) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setJustifyText(justify) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun setPageTurnMode(mode: PageTurnMode) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setPageTurnMode(mode) }
        }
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

    // ---- Custom fonts ----

    fun importFont(uri: Uri, displayName: String) {
        viewModelScope.launch {
            val result = gateway.importFont(uri, displayName)
            result.onSuccess { font ->
                gateway.updateGlobalPreferences { setCustomFontPath(font.filePath) }
                _uiState.update { it.copy(statusMessage = "已导入字体：${font.displayName}") }
                if (_uiState.value.isWebDocument) reloadCurrentChapter()
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = err.message ?: "导入字体失败") }
            }
        }
    }

    fun selectFont(filePath: String?) {
        viewModelScope.launch {
            gateway.updateGlobalPreferences { setCustomFontPath(filePath) }
            if (_uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    fun deleteFont(fontId: String) {
        viewModelScope.launch {
            val removed = gateway.deleteFont(fontId)
            _uiState.update {
                it.copy(statusMessage = if (removed) "已删除自定义字体" else "默认字体不可删除")
            }
            if (removed && _uiState.value.isWebDocument) reloadCurrentChapter()
        }
    }

    // ---- Replace rules ----

    fun addReplaceRule(
        name: String,
        pattern: String,
        replacement: String,
        isRegex: Boolean,
        isBookScoped: Boolean,
    ) {
        if (pattern.isEmpty()) return
        val newRule = ReplaceRule(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { pattern.take(16) },
            pattern = pattern,
            replacement = replacement,
            isRegex = isRegex,
            isEnabled = true,
            scopeBookId = if (isBookScoped) bookId else null,
        )
        if (isBookScoped) {
            gateway.updateOverride(bookId) { it.copy(bookReplaceRules = it.bookReplaceRules + newRule) }
            reopenBookAndReload()
        } else {
            val updated = _uiState.value.globalRules + newRule
            viewModelScope.launch {
                gateway.updateGlobalPreferences { setGlobalReplaceRules(updated) }
                reopenBookAndReload()
            }
        }
    }

    fun toggleReplaceRule(ruleId: String, isBookScoped: Boolean) {
        if (isBookScoped) {
            gateway.updateOverride(bookId) { ov ->
                ov.copy(
                    bookReplaceRules = ov.bookReplaceRules.map {
                        if (it.id == ruleId) it.copy(isEnabled = !it.isEnabled) else it
                    },
                )
            }
            reopenBookAndReload()
        } else {
            val updated = _uiState.value.globalRules.map {
                if (it.id == ruleId) it.copy(isEnabled = !it.isEnabled) else it
            }
            viewModelScope.launch {
                gateway.updateGlobalPreferences { setGlobalReplaceRules(updated) }
                reopenBookAndReload()
            }
        }
    }

    fun deleteReplaceRule(ruleId: String, isBookScoped: Boolean) {
        if (isBookScoped) {
            gateway.updateOverride(bookId) { ov ->
                ov.copy(bookReplaceRules = ov.bookReplaceRules.filterNot { it.id == ruleId })
            }
            reopenBookAndReload()
        } else {
            val updated = _uiState.value.globalRules.filterNot { it.id == ruleId }
            viewModelScope.launch {
                gateway.updateGlobalPreferences { setGlobalReplaceRules(updated) }
                reopenBookAndReload()
            }
        }
    }

    // ---- In-book FTS4 search ----

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun executeSearch() {
        val opened = _uiState.value.openedBook ?: return
        val query = _uiState.value.searchQuery.trim()
        if (query.isEmpty()) {
            _uiState.update { it.copy(searchHits = emptyList(), isSearching = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val hits = gateway.searchInBook(opened, query)
            _uiState.update { it.copy(searchHits = hits, isSearching = false) }
        }
    }

    fun cancelIndexing() {
        indexingJob?.cancel()
        indexingJob = null
    }

    fun retryIndexing() {
        val opened = _uiState.value.openedBook ?: return
        startBackgroundIndexing(opened)
    }

    // ---- EPUB WebView resource bridges ----

    fun resolveBookResourceBlocking(normalizedPath: String): EpubResource? {
        val opened = _uiState.value.openedBook ?: return null
        return runCatching {
            kotlinx.coroutines.runBlocking {
                gateway.readEpubResource(opened, normalizedPath)
            }
        }.getOrNull()
    }

    fun resolveFontFile(fileName: String): File? = gateway.resolveFontFile(fileName)

    fun resolveInternalChapterIndex(normalizedPath: String): Int? {
        val pkg = _uiState.value.openedBook?.epubPackage ?: return null
        return pkg.spine.firstOrNull { it.resourcePath.equals(normalizedPath, ignoreCase = true) }?.index
    }

    // ---- Internals ----

    private fun reopenBookAndReload() {
        val book = _uiState.value.book ?: return
        viewModelScope.launch {
            val opened = runCatching { gateway.openBook(book) }.getOrNull() ?: return@launch
            val prefs = _uiState.value.preferences
            val effective = gateway.resolveEffectiveSettings(bookId, prefs)
            val safeChapter = _uiState.value.currentChapterIndex.coerceIn(0, (opened.totalChapters - 1).coerceAtLeast(0))
            _uiState.update {
                it.copy(
                    openedBook = opened,
                    effectiveSettings = effective,
                    currentChapterIndex = safeChapter,
                )
            }
            loadCurrentChapterInternal(
                opened = opened,
                chapterIndex = safeChapter,
                charOffset = _uiState.value.currentCharOffset,
                fragment = null,
                startAtLastPage = false,
            )
        }
    }

    private fun reloadCurrentChapter() {
        val state = _uiState.value
        val opened = state.openedBook ?: return
        viewModelScope.launch {
            loadCurrentChapterInternal(
                opened = opened,
                chapterIndex = state.currentChapterIndex,
                charOffset = state.currentCharOffset,
                fragment = state.pendingFragment,
                startAtLastPage = false,
            )
        }
    }

    private suspend fun loadCurrentChapterInternal(
        opened: OpenedTextBook,
        chapterIndex: Int,
        charOffset: Int,
        fragment: String?,
        startAtLastPage: Boolean,
    ) {
        val epubStyle = buildCurrentEpubStyle()
        val content = gateway.loadChapter(
            opened = opened,
            chapterIndex = chapterIndex,
            epubStyle = epubStyle,
            allowExternalHttpsOnce = _uiState.value.allowExternalHttpsOnce,
        )
        val hasCdn = (content as? ChapterRenderContent.Epub)?.hasExternalCdnRefs == true
        val overall = computeOverallProgress(chapterIndex, 0f, opened.totalChapters)
        _uiState.update {
            it.copy(
                isLoading = false,
                errorMessage = if (content == null && opened.totalChapters == 0) "本书内容为空" else null,
                chapterContent = content,
                currentChapterIndex = chapterIndex,
                currentCharOffset = charOffset,
                pendingFragment = fragment,
                startAtLastPage = startAtLastPage,
                overallProgress = overall,
                hasExternalCdnRefs = hasCdn,
            )
        }
        scheduleDebouncedSave()
    }

    private fun buildCurrentEpubStyle(): EpubRenderStyle {
        val state = _uiState.value
        val prefs = state.preferences
        val palette = IrisColorTokens.canvasPalette(state.effectiveCanvasTheme)
        val fontFamilyName = if (!prefs.customFontPath.isNullOrBlank()) "IrisCustomFont" else null
        return EpubRenderStyle(
            backgroundColorHex = colorToHex(palette.background),
            textColorHex = colorToHex(palette.textPrimary),
            isDarkCanvas = palette.isDark,
            fontSizeSp = prefs.fontSizeSp,
            lineHeight = prefs.lineHeightMultiplier,
            paragraphSpacingEm = prefs.paragraphSpacingEm,
            firstLineIndentEm = prefs.firstLineIndentEm,
            horizontalMarginPx = prefs.horizontalMarginDp.toInt(),
            justifyText = prefs.justifyText,
            overrideBookStyles = state.effectiveSettings.overrideBookStyles,
            customFontFamily = fontFamilyName,
            dimImagesInDarkMode = state.effectiveSettings.dimImagesInDarkMode,
        )
    }

    private fun startBackgroundIndexing(opened: OpenedTextBook) {
        indexingJob?.cancel()
        indexingJob = viewModelScope.launch {
            gateway.ensureIndexed(opened)
        }
    }

    private fun scheduleDebouncedSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MILLIS)
            val state = _uiState.value
            val book = state.book ?: return@launch
            gateway.saveProgress(
                bookId = book.id,
                locator = TextLocator(
                    chapterIndex = state.currentChapterIndex,
                    charOffset = state.currentCharOffset,
                    quoteSnippet = state.currentSnippet.take(64),
                ),
                progress = state.overallProgress,
                readAtMillis = clockMillis(),
            )
        }
    }

    private fun pushCurrentPositionToStack() {
        val state = _uiState.value
        jumpBackStack.push(
            TextLocator(
                chapterIndex = state.currentChapterIndex,
                charOffset = state.currentCharOffset,
                quoteSnippet = state.currentSnippet.take(48),
            ),
        )
        syncJumpStackState()
    }

    private fun syncJumpStackState() {
        _uiState.update {
            it.copy(
                canJumpBack = jumpBackStack.canGoBack,
                jumpBackCount = jumpBackStack.size,
            )
        }
    }

    private fun computeOverallProgress(chapterIdx: Int, chapterRatio: Float, totalChapters: Int): Float {
        if (totalChapters <= 0) return 0f
        return ((chapterIdx + chapterRatio.coerceIn(0f, 1f)) / totalChapters.toFloat()).coerceIn(0f, 1f)
    }

    private fun parseGlobalRules(rawJson: String): List<ReplaceRule> =
        if (rawJson.isBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<ReplaceRule>>(rawJson) }.getOrDefault(emptyList())
        }

    private fun colorToHex(color: androidx.compose.ui.graphics.Color): String {
        val r = (color.red * 255f).toInt().coerceIn(0, 255)
        val g = (color.green * 255f).toInt().coerceIn(0, 255)
        val b = (color.blue * 255f).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", r, g, b)
    }

    override fun onCleared() {
        flushProgressAndSession()
        indexingJob?.cancel()
        super.onCleared()
    }

    companion object {
        private const val SAVE_DEBOUNCE_MILLIS = 400L
    }
}
