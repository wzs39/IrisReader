package com.iris.reader.feature.notes.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.ImportedDictionary
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.core.ui.theme.HighlightColorKey
import com.iris.reader.feature.notes.export.MarkdownExporter
import com.iris.reader.feature.notes.stats.ReadingDashboardStats
import com.iris.reader.feature.notes.stats.ReadingStatsCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject

enum class NotesHubTab {
    NOTES,
    VOCABULARY,
}

data class NotesHubUiState(
    val selectedTab: NotesHubTab = NotesHubTab.NOTES,
    val searchQuery: String = "",
    val selectedBookId: String? = null,
    val selectedColorKey: String? = null,
    val books: List<Book> = emptyList(),
    val booksById: Map<String, Book> = emptyMap(),
    val stats: ReadingDashboardStats = ReadingDashboardStats(
        weeklyReadingMinutes = 0,
        currentStreakDays = 0,
        categoryMinutes = emptyMap(),
        categoryRatios = emptyMap(),
        heatmapDays = emptyList(),
        totalNotesCount = 0,
        totalVocabularyCount = 0,
    ),
    val allNotes: List<NoteAnnotation> = emptyList(),
    val filteredNotes: List<NoteAnnotation> = emptyList(),
    val allVocabulary: List<VocabularyEntry> = emptyList(),
    val filteredVocabulary: List<VocabularyEntry> = emptyList(),
    val dictionaries: List<ImportedDictionary> = emptyList(),
    val languagePacks: List<TranslationLanguagePack> = emptyList(),
    val isLoadingLanguagePacks: Boolean = false,
    val downloadingLangCodes: Set<String> = emptySet(),
    val isImportingDictionary: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val editingNote: NoteAnnotation? = null,
    val posterNote: NoteAnnotation? = null,
    val showResourcesSheet: Boolean = false,
    val showExportDialog: Boolean = false,
    val statusMessage: String? = null,
)

private data class HubFilters(
    val tab: NotesHubTab = NotesHubTab.NOTES,
    val query: String = "",
    val bookId: String? = null,
    val colorKey: String? = null,
)

private data class HubSourceSnapshot(
    val books: List<Book>,
    val sessions: List<ReadingSession>,
    val notes: List<NoteAnnotation>,
    val vocabulary: List<VocabularyEntry>,
    val preferences: UserPreferences,
    val dictionaries: List<ImportedDictionary>,
)

@HiltViewModel
class NotesHubViewModel internal constructor(
    private val gateway: NotesHubGateway,
    private val clock: Clock,
) : ViewModel() {

    @Inject
    constructor(gateway: NotesHubGateway) : this(gateway, Clock.systemDefaultZone())

    private val filters = MutableStateFlow(HubFilters())
    private val _uiState = MutableStateFlow(NotesHubUiState())
    val uiState: StateFlow<NotesHubUiState> = _uiState.asStateFlow()

    init {
        observeHubStreams()
    }

    private fun observeHubStreams() {
        val coreData = combine(
            gateway.observeBooks(),
            gateway.observeReadingSessions(),
            gateway.observeNotes(),
            gateway.observeVocabulary(),
        ) { books, sessions, notes, vocab ->
            Quad(books, sessions, notes, vocab)
        }

        val snapshotFlow = combine(
            coreData,
            gateway.userPreferences,
            gateway.dictionaries,
        ) { (books, sessions, notes, vocab), prefs, dicts ->
            HubSourceSnapshot(
                books = books,
                sessions = sessions,
                notes = notes,
                vocabulary = vocab,
                preferences = prefs,
                dictionaries = dicts.sortedWith(compareBy({ it.priority }, { it.importedAt })),
            )
        }

        viewModelScope.launch {
            combine(snapshotFlow, filters) { snap, activeFilters ->
                val booksById = snap.books.associateBy { it.id }
                val activeNotes = snap.notes.filterNot { it.isDeleted }
                val activeVocab = snap.vocabulary.filterNot { it.isDeleted }

                val effectiveBookId = activeFilters.bookId?.takeIf { id ->
                    snap.books.any { it.id == id }
                }
                val normalizedQuery = activeFilters.query.trim().lowercase(Locale.ROOT)
                val normalizedColor = activeFilters.colorKey?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

                val filteredNotes = activeNotes.filter { note ->
                    val bookMatch = effectiveBookId == null || note.bookId == effectiveBookId
                    val colorMatch = normalizedColor == null || note.highlightColorKey.lowercase(Locale.ROOT) == normalizedColor
                    val book = booksById[note.bookId]
                    val queryMatch = normalizedQuery.isEmpty() ||
                        note.quoteText.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        note.comment.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        (book?.title?.lowercase(Locale.ROOT)?.contains(normalizedQuery) == true) ||
                        (book?.author?.lowercase(Locale.ROOT)?.contains(normalizedQuery) == true)
                    bookMatch && colorMatch && queryMatch
                }

                val filteredVocab = activeVocab.filter { entry ->
                    val bookMatch = effectiveBookId == null || entry.bookId == effectiveBookId
                    val book = booksById[entry.bookId]
                    val queryMatch = normalizedQuery.isEmpty() ||
                        entry.word.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        entry.briefDefinition.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        entry.contextSentence.lowercase(Locale.ROOT).contains(normalizedQuery) ||
                        (book?.title?.lowercase(Locale.ROOT)?.contains(normalizedQuery) == true)
                    bookMatch && queryMatch
                }

                val stats = ReadingStatsCalculator.calculate(
                    sessions = snap.sessions,
                    books = snap.books,
                    totalNotesCount = activeNotes.size,
                    totalVocabularyCount = activeVocab.size,
                    clock = clock,
                )

                Triple(snap, Triple(booksById, stats, activeFilters.copy(bookId = effectiveBookId)), filteredNotes to filteredVocab)
            }.collect { (snap, meta, filteredPair) ->
                val (booksById, stats, activeFilters) = meta
                val (filteredNotes, filteredVocab) = filteredPair
                _uiState.update { current ->
                    current.copy(
                        selectedTab = activeFilters.tab,
                        searchQuery = activeFilters.query,
                        selectedBookId = activeFilters.bookId,
                        selectedColorKey = activeFilters.colorKey,
                        books = snap.books,
                        booksById = booksById,
                        stats = stats,
                        allNotes = snap.notes.filterNot { it.isDeleted },
                        filteredNotes = filteredNotes,
                        allVocabulary = snap.vocabulary.filterNot { it.isDeleted },
                        filteredVocabulary = filteredVocab,
                        dictionaries = snap.dictionaries,
                        preferences = snap.preferences,
                    )
                }
            }
        }
    }

    fun selectTab(tab: NotesHubTab) {
        filters.update { it.copy(tab = tab) }
    }

    fun updateSearchQuery(query: String) {
        filters.update { it.copy(query = query) }
    }

    fun selectBookFilter(bookId: String?) {
        filters.update { it.copy(bookId = bookId) }
    }

    fun toggleColorFilter(colorKey: String?) {
        filters.update { current ->
            val next = if (colorKey == null || current.colorKey.equals(colorKey, ignoreCase = true)) {
                null
            } else {
                colorKey
            }
            current.copy(colorKey = next)
        }
    }

    fun openEditNote(note: NoteAnnotation) {
        _uiState.update { it.copy(editingNote = note) }
    }

    fun dismissEditNote() {
        _uiState.update { it.copy(editingNote = null) }
    }

    fun saveEditingNote(colorIndex: Int, comment: String) {
        val target = _uiState.value.editingNote ?: return
        val colorKey = HighlightColorKey.fromIndex(colorIndex).key
        _uiState.update { it.copy(editingNote = null) }
        viewModelScope.launch {
            runCatching {
                gateway.updateNote(note = target, highlightColorKey = colorKey, comment = comment)
            }.onSuccess {
                notifyMessage("已更新批注")
            }.onFailure { err ->
                notifyMessage("更新批注失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun deleteEditingNote() {
        val target = _uiState.value.editingNote ?: return
        _uiState.update { it.copy(editingNote = null) }
        deleteNote(target.id)
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            runCatching { gateway.softDeleteNote(noteId) }
                .onSuccess { notifyMessage("已删除批注") }
                .onFailure { err -> notifyMessage("删除批注失败：${err.message ?: "未知错误"}") }
        }
    }

    fun deleteVocabulary(entryId: String) {
        viewModelScope.launch {
            runCatching { gateway.softDeleteVocabulary(entryId) }
                .onSuccess { notifyMessage("已移出生词本") }
                .onFailure { err -> notifyMessage("删除生词失败：${err.message ?: "未知错误"}") }
        }
    }

    fun openQuotePoster(note: NoteAnnotation) {
        _uiState.update { it.copy(posterNote = note) }
    }

    fun dismissQuotePoster() {
        _uiState.update { it.copy(posterNote = null) }
    }

    fun openResourcesSheet() {
        _uiState.update { it.copy(showResourcesSheet = true) }
        refreshLanguagePacks()
    }

    fun dismissResourcesSheet() {
        _uiState.update { it.copy(showResourcesSheet = false) }
    }

    fun openExportDialog() {
        _uiState.update { it.copy(showExportDialog = true) }
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(showExportDialog = false) }
    }

    fun importDictionaryZip(uri: Uri) {
        if (_uiState.value.isImportingDictionary) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingDictionary = true) }
            val result = gateway.importDictionaryZip(uri)
            _uiState.update { it.copy(isImportingDictionary = false) }
            result.onSuccess { dict ->
                notifyMessage("已导入词典：${dict.name}（${dict.wordCount} 词）")
            }.onFailure { err ->
                notifyMessage("导入词典失败：${err.message ?: "格式无效"}")
            }
        }
    }

    fun importDictionaryFolder(treeUri: Uri) {
        if (_uiState.value.isImportingDictionary) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingDictionary = true) }
            val result = gateway.importDictionaryFolder(treeUri)
            _uiState.update { it.copy(isImportingDictionary = false) }
            result.onSuccess { dict ->
                notifyMessage("已导入词典：${dict.name}（${dict.wordCount} 词）")
            }.onFailure { err ->
                notifyMessage("导入文件夹词典失败：${err.message ?: "未找到 .ifo/.idx/.dict"}")
            }
        }
    }

    fun toggleDictionaryEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch {
            gateway.setDictionaryEnabled(id, enabled)
        }
    }

    fun moveDictionaryUp(id: String) {
        val current = _uiState.value.dictionaries.map { it.id }.toMutableList()
        val index = current.indexOf(id)
        if (index <= 0) return
        val tmp = current[index - 1]
        current[index - 1] = current[index]
        current[index] = tmp
        viewModelScope.launch {
            gateway.reorderDictionaries(current)
        }
    }

    fun moveDictionaryDown(id: String) {
        val current = _uiState.value.dictionaries.map { it.id }.toMutableList()
        val index = current.indexOf(id)
        if (index < 0 || index >= current.lastIndex) return
        val tmp = current[index + 1]
        current[index + 1] = current[index]
        current[index] = tmp
        viewModelScope.launch {
            gateway.reorderDictionaries(current)
        }
    }

    fun deleteDictionary(id: String) {
        viewModelScope.launch {
            val removed = gateway.deleteDictionary(id)
            if (removed) {
                notifyMessage("已删除词典")
            }
        }
    }

    fun refreshLanguagePacks() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLanguagePacks = true) }
            val packs = runCatching { gateway.listLanguagePacks() }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    languagePacks = packs,
                    isLoadingLanguagePacks = false,
                )
            }
        }
    }

    fun downloadLanguagePack(langCode: String) {
        if (langCode.isBlank()) return
        if (langCode in _uiState.value.downloadingLangCodes) return
        viewModelScope.launch {
            _uiState.update { it.copy(downloadingLangCodes = it.downloadingLangCodes + langCode) }
            val result = gateway.downloadLanguagePack(langCode, requireWifi = false)
            _uiState.update { it.copy(downloadingLangCodes = it.downloadingLangCodes - langCode) }
            result.onSuccess {
                notifyMessage("已下载 $langCode 离线语言包")
                refreshLanguagePacks()
            }.onFailure { err ->
                notifyMessage("下载 $langCode 失败：${err.message ?: "请检查网络"}")
            }
        }
    }

    fun deleteLanguagePack(langCode: String) {
        if (langCode.isBlank()) return
        viewModelScope.launch {
            val result = gateway.deleteLanguagePack(langCode)
            result.onSuccess {
                notifyMessage("已删除 $langCode 离线语言包")
                refreshLanguagePacks()
            }.onFailure { err ->
                notifyMessage("删除语言包失败：${err.message ?: "未知错误"}")
            }
        }
    }

    fun setTranslationTargetLanguage(langCode: String) {
        viewModelScope.launch {
            gateway.setTranslationTargetLanguage(langCode)
        }
    }

    fun setAutoTranslateOnLookupMiss(enabled: Boolean) {
        viewModelScope.launch {
            gateway.setAutoTranslateOnLookupMiss(enabled)
        }
    }

    fun setOcrScript(script: OcrScript) {
        viewModelScope.launch {
            gateway.setOcrScript(script)
        }
    }

    /**
     * Generates Markdown content and a suggested `.md` file name.
     * Pass [bookId] for single-book export, or `null` for global summary export.
     */
    fun buildMarkdownExport(bookId: String? = null): Pair<String, String> {
        val state = _uiState.value
        val nowMillis = clock.millis()
        val zoneId = clock.zone
        val dateStamp = LocalDate.now(clock).toString()

        if (!bookId.isNullOrBlank()) {
            val book = state.booksById[bookId]
            if (book != null) {
                val safeTitle = sanitizeFileName(book.title).ifBlank { "book" }
                val markdown = MarkdownExporter.exportBookNotes(
                    book = book,
                    notes = state.allNotes,
                    vocabulary = state.allVocabulary,
                    exportedAtMillis = nowMillis,
                    zoneId = zoneId,
                )
                return "${safeTitle}_笔记_$dateStamp.md" to markdown
            }
        }

        val markdown = MarkdownExporter.exportGlobalSummary(
            books = state.books,
            notes = state.allNotes,
            vocabulary = state.allVocabulary,
            exportedAtMillis = nowMillis,
            zoneId = zoneId,
        )
        return "IrisReader_笔记汇总_$dateStamp.md" to markdown
    }

    fun notifyMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").trim('_').take(48)
}

private data class Quad<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)
