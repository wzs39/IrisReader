package com.iris.reader.core.ui.study

import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.LookupSource
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.ui.components.WordLookupBubbleState
import com.iris.reader.core.ui.theme.HighlightColorKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AnnotationEditorState(
    val excerpt: String,
    val locator: Locator,
    val annotationType: AnnotationType,
    val colorIndex: Int = 0,
    val noteContent: String = "",
    val editingNote: NoteAnnotation? = null,
)

data class ReaderStudyUiState(
    val lookupBubble: WordLookupBubbleState? = null,
    val activeWordEvent: WordTapEvent? = null,
    val annotationEditor: AnnotationEditorState? = null,
    val bookNotes: List<NoteAnnotation> = emptyList(),
    val toastMessage: String? = null,
)

/**
 * Pure Kotlin state orchestrator shared by Text, PDF, and Comic reader ViewModels.
 * Encapsulates StarDict lookup, on-demand offline translation, language pack download,
 * vocabulary toggling, and Mildliner annotation CRUD via [ReaderStudyGateway].
 */
class ReaderStudyCoordinator(
    private val bookId: String,
    private val studyGateway: ReaderStudyGateway,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(ReaderStudyUiState())
    val state: StateFlow<ReaderStudyUiState> = _state.asStateFlow()

    private var lookupJob: Job? = null
    private var translateJob: Job? = null
    private var pendingTranslateRetry: Boolean = false

    init {
        if (bookId.isNotBlank()) {
            scope.launch {
                studyGateway.observeBookAnnotations(bookId).collect { notes ->
                    _state.update { it.copy(bookNotes = notes) }
                }
            }
        }
    }

    fun lookupWord(event: WordTapEvent) {
        lookupJob?.cancel()
        translateJob?.cancel()
        pendingTranslateRetry = false

        _state.update {
            it.copy(
                activeWordEvent = event,
                lookupBubble = WordLookupBubbleState(
                    word = event.word,
                    sentenceContext = event.sentenceContext,
                    isLoading = true,
                ),
            )
        }

        lookupJob = scope.launch {
            val outcome = runCatching {
                studyGateway.lookupWord(
                    bookId = bookId,
                    word = event.word,
                    sentenceContext = event.sentenceContext,
                )
            }.getOrNull()

            _state.update { current ->
                if (current.activeWordEvent != event) return@update current
                current.copy(
                    lookupBubble = current.lookupBubble?.copy(
                        isLoading = false,
                        lookupOutcome = outcome,
                        isSavedInVocab = outcome?.isSavedInVocab == true,
                    ),
                )
            }
        }
    }

    fun translateCurrentSentence() {
        val event = _state.value.activeWordEvent ?: return
        val targetText = event.sentenceContext.ifBlank { event.word }.trim()
        if (targetText.isEmpty()) return

        translateJob?.cancel()
        pendingTranslateRetry = true
        _state.update { current ->
            current.copy(
                lookupBubble = current.lookupBubble?.copy(
                    isTranslatingSentence = true,
                ),
            )
        }

        translateJob = scope.launch {
            val result = runCatching {
                studyGateway.translateText(text = targetText)
            }.getOrElse { err ->
                TranslationResult.Failed(err.message ?: "离线翻译失败")
            }

            _state.update { current ->
                if (current.activeWordEvent != event) return@update current
                current.copy(
                    lookupBubble = current.lookupBubble?.copy(
                        isTranslatingSentence = false,
                        sentenceTranslation = result,
                    ),
                )
            }
        }
    }

    fun downloadLanguagePack(langCode: String) {
        if (langCode.isBlank()) return
        _state.update { current ->
            current.copy(
                lookupBubble = current.lookupBubble?.copy(downloadingLangCode = langCode),
            )
        }

        scope.launch {
            val result = studyGateway.downloadLanguagePack(langCode, requireWifi = false)
            result.onSuccess {
                _state.update { current ->
                    current.copy(
                        lookupBubble = current.lookupBubble?.copy(downloadingLangCode = null),
                        toastMessage = "已下载 $langCode 离线语言包",
                    )
                }
                val currentEvent = _state.value.activeWordEvent
                if (pendingTranslateRetry && currentEvent != null) {
                    translateCurrentSentence()
                } else if (currentEvent != null && _state.value.lookupBubble?.lookupOutcome?.source == LookupSource.NOT_FOUND) {
                    lookupWord(currentEvent)
                }
            }.onFailure { err ->
                _state.update { current ->
                    current.copy(
                        lookupBubble = current.lookupBubble?.copy(downloadingLangCode = null),
                        toastMessage = "下载语言包失败：${err.message ?: "请检查网络"}",
                    )
                }
            }
        }
    }

    fun toggleSaveVocabulary() {
        val currentState = _state.value
        val event = currentState.activeWordEvent ?: return
        val bubble = currentState.lookupBubble ?: return
        val word = bubble.lookupOutcome?.matchedWord?.takeIf { it.isNotBlank() } ?: event.word

        scope.launch {
            if (bubble.isSavedInVocab) {
                studyGateway.removeVocabularyByWord(bookId, word)
                _state.update { s ->
                    s.copy(
                        lookupBubble = s.lookupBubble?.copy(isSavedInVocab = false),
                        toastMessage = "已移出生词本",
                    )
                }
            } else {
                val firstEntry = bubble.lookupOutcome?.entries?.firstOrNull()
                val briefDef = firstEntry?.definition
                    ?: (bubble.sentenceTranslation as? TranslationResult.Success)?.translatedText
                    ?: ""
                val phonetic = firstEntry?.phonetic.orEmpty()
                studyGateway.saveVocabulary(
                    word = word,
                    phonetic = phonetic,
                    briefDefinition = briefDef,
                    contextSentence = event.sentenceContext,
                    bookId = bookId,
                    locator = event.locator,
                )
                _state.update { s ->
                    s.copy(
                        lookupBubble = s.lookupBubble?.copy(isSavedInVocab = true),
                        toastMessage = "已加入生词本",
                    )
                }
            }
        }
    }

    fun openAnnotationFromCurrentLookup(defaultType: AnnotationType = AnnotationType.INLINE_HIGHLIGHT) {
        val event = _state.value.activeWordEvent ?: return
        val excerpt = event.sentenceContext.ifBlank { event.word }
        _state.update {
            it.copy(
                lookupBubble = null,
                annotationEditor = AnnotationEditorState(
                    excerpt = excerpt,
                    locator = event.locator,
                    annotationType = defaultType,
                    colorIndex = 0,
                    noteContent = "",
                    editingNote = null,
                ),
            )
        }
    }

    fun openNewAnnotation(
        excerpt: String,
        locator: Locator,
        type: AnnotationType,
        defaultColorIndex: Int = 0,
    ) {
        _state.update {
            it.copy(
                lookupBubble = null,
                annotationEditor = AnnotationEditorState(
                    excerpt = excerpt,
                    locator = locator,
                    annotationType = type,
                    colorIndex = defaultColorIndex.coerceIn(0, HighlightColorKey.entries.lastIndex),
                    noteContent = "",
                    editingNote = null,
                ),
            )
        }
    }

    fun openEditAnnotation(note: NoteAnnotation) {
        val colorIdx = HighlightColorKey.fromKey(note.highlightColorKey).ordinal
        _state.update {
            it.copy(
                lookupBubble = null,
                annotationEditor = AnnotationEditorState(
                    excerpt = note.quoteText,
                    locator = note.locator,
                    annotationType = note.type,
                    colorIndex = colorIdx,
                    noteContent = note.comment,
                    editingNote = note,
                ),
            )
        }
    }

    fun saveAnnotation(colorIndex: Int, noteContent: String) {
        val editor = _state.value.annotationEditor ?: return
        val colorKey = HighlightColorKey.fromIndex(colorIndex).key
        _state.update { it.copy(annotationEditor = null) }

        scope.launch {
            val existing = editor.editingNote
            if (existing != null) {
                studyGateway.updateAnnotation(
                    note = existing,
                    highlightColorKey = colorKey,
                    quoteText = editor.excerpt,
                    comment = noteContent,
                )
            } else {
                studyGateway.addAnnotation(
                    bookId = bookId,
                    locator = editor.locator,
                    highlightColorKey = colorKey,
                    quoteText = editor.excerpt,
                    comment = noteContent,
                    type = editor.annotationType,
                )
            }
            _state.update { it.copy(toastMessage = "已保存批注") }
        }
    }

    fun deleteEditingAnnotation() {
        val existing = _state.value.annotationEditor?.editingNote ?: return
        _state.update { it.copy(annotationEditor = null) }
        scope.launch {
            studyGateway.deleteAnnotation(existing.id)
            _state.update { it.copy(toastMessage = "已删除批注") }
        }
    }

    fun dismissLookup() {
        lookupJob?.cancel()
        translateJob?.cancel()
        pendingTranslateRetry = false
        _state.update { it.copy(lookupBubble = null, activeWordEvent = null) }
    }

    fun dismissAnnotationEditor() {
        _state.update { it.copy(annotationEditor = null) }
    }

    fun consumeToast() {
        _state.update { it.copy(toastMessage = null) }
    }
}

object NoOpReaderStudyGateway : ReaderStudyGateway {
    override suspend fun lookupWord(
        bookId: String,
        word: String,
        sentenceContext: String,
        limit: Int,
    ) = com.iris.reader.core.model.StudyLookupOutcome(
        query = word,
        matchedWord = word,
        entries = emptyList(),
        source = LookupSource.NOT_FOUND,
    )

    override suspend fun translateText(
        text: String,
        sourceLang: String?,
        targetLang: String?,
    ): TranslationResult = TranslationResult.Failed("离线翻译服务未就绪")

    override suspend fun isWordSaved(bookId: String, word: String): Boolean = false

    override suspend fun saveVocabulary(
        word: String,
        phonetic: String,
        briefDefinition: String,
        contextSentence: String,
        bookId: String,
        locator: Locator,
    ): VocabularyEntry = VocabularyEntry(
        id = "noop",
        word = word,
        phonetic = phonetic,
        briefDefinition = briefDefinition,
        contextSentence = contextSentence,
        bookId = bookId,
        locator = locator,
        updatedAt = 0L,
    )

    override suspend fun removeVocabulary(entryId: String) = Unit
    override suspend fun removeVocabularyByWord(bookId: String, word: String): Boolean = false
    override fun observeBookAnnotations(bookId: String): Flow<List<NoteAnnotation>> = emptyFlow()

    override suspend fun addAnnotation(
        bookId: String,
        locator: Locator,
        highlightColorKey: String,
        quoteText: String,
        comment: String,
        type: AnnotationType,
    ): NoteAnnotation = NoteAnnotation(
        id = "noop",
        bookId = bookId,
        locator = locator,
        highlightColorKey = highlightColorKey,
        quoteText = quoteText,
        comment = comment,
        type = type,
        updatedAt = 0L,
    )

    override suspend fun updateAnnotation(
        note: NoteAnnotation,
        highlightColorKey: String,
        quoteText: String,
        comment: String,
    ): NoteAnnotation = note.copy(
        highlightColorKey = highlightColorKey,
        quoteText = quoteText,
        comment = comment,
    )

    override suspend fun deleteAnnotation(noteId: String) = Unit
    override suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean): Result<Unit> =
        Result.failure(UnsupportedOperationException("NoOp"))
    override suspend fun listLanguagePacks(): List<TranslationLanguagePack> = emptyList()
}
