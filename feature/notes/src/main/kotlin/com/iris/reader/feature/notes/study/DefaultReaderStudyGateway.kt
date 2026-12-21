package com.iris.reader.feature.notes.study

import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.OfflineTranslationService
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.StudyLookupOutcome
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.TranslationModelManager
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.feature.notes.repository.NotesRepository
import com.iris.reader.feature.notes.repository.VocabularyRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultReaderStudyGateway internal constructor(
    private val lookupOrchestrator: WordLookupOrchestrator,
    private val translationService: OfflineTranslationService,
    private val modelManager: TranslationModelManager,
    private val notesRepository: NotesRepository,
    private val vocabularyRepository: VocabularyRepository,
    private val preferencesProvider: suspend () -> UserPreferences,
) : ReaderStudyGateway {

    @Inject
    constructor(
        lookupOrchestrator: WordLookupOrchestrator,
        translationService: OfflineTranslationService,
        modelManager: TranslationModelManager,
        notesRepository: NotesRepository,
        vocabularyRepository: VocabularyRepository,
        preferencesRepository: UserPreferencesRepository,
    ) : this(
        lookupOrchestrator = lookupOrchestrator,
        translationService = translationService,
        modelManager = modelManager,
        notesRepository = notesRepository,
        vocabularyRepository = vocabularyRepository,
        preferencesProvider = { preferencesRepository.preferences.first() },
    )

    override suspend fun lookupWord(
        bookId: String,
        word: String,
        sentenceContext: String,
        limit: Int,
    ): StudyLookupOutcome {
        val prefs = preferencesProvider()
        return lookupOrchestrator.lookup(
            bookId = bookId,
            rawWord = word,
            targetLang = prefs.translationTargetLanguage,
            autoTranslateOnMiss = prefs.autoTranslateOnLookupMiss,
            limit = limit,
        )
    }

    override suspend fun translateText(
        text: String,
        sourceLang: String?,
        targetLang: String?,
    ): TranslationResult {
        val resolvedTarget = targetLang?.takeIf { it.isNotBlank() }
            ?: preferencesProvider().translationTargetLanguage
        return translationService.translate(
            text = text,
            sourceLang = sourceLang,
            targetLang = resolvedTarget,
        )
    }

    override suspend fun isWordSaved(bookId: String, word: String): Boolean {
        val target = word.trim()
        if (target.isEmpty()) return false
        return vocabularyRepository.observeByBook(bookId).first().any {
            it.word.trim().equals(target, ignoreCase = true)
        }
    }

    override suspend fun saveVocabulary(
        word: String,
        phonetic: String,
        briefDefinition: String,
        contextSentence: String,
        bookId: String,
        locator: Locator,
    ): VocabularyEntry = vocabularyRepository.saveWord(
        word = word,
        phonetic = phonetic,
        briefDefinition = briefDefinition,
        contextSentence = contextSentence,
        bookId = bookId,
        locator = locator,
    )

    override suspend fun removeVocabulary(entryId: String) {
        vocabularyRepository.softDelete(entryId)
    }

    override suspend fun removeVocabularyByWord(bookId: String, word: String): Boolean {
        val target = word.trim()
        val match = vocabularyRepository.observeByBook(bookId).first().firstOrNull {
            it.word.trim().equals(target, ignoreCase = true)
        } ?: return false
        vocabularyRepository.softDelete(match.id)
        return true
    }

    override fun observeBookAnnotations(bookId: String): Flow<List<NoteAnnotation>> =
        notesRepository.observeByBook(bookId)

    override suspend fun addAnnotation(
        bookId: String,
        locator: Locator,
        highlightColorKey: String,
        quoteText: String,
        comment: String,
        type: AnnotationType,
    ): NoteAnnotation = notesRepository.addNote(
        bookId = bookId,
        locator = locator,
        highlightColorKey = highlightColorKey,
        quoteText = quoteText,
        comment = comment,
        type = type,
    )

    override suspend fun updateAnnotation(
        note: NoteAnnotation,
        highlightColorKey: String,
        quoteText: String,
        comment: String,
    ): NoteAnnotation = notesRepository.updateNote(
        note = note,
        highlightColorKey = highlightColorKey,
        quoteText = quoteText,
        comment = comment,
    )

    override suspend fun deleteAnnotation(noteId: String) {
        notesRepository.softDelete(noteId)
    }

    override suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean): Result<Unit> =
        modelManager.downloadModel(langCode = langCode, requireWifi = requireWifi)

    override suspend fun listLanguagePacks(): List<TranslationLanguagePack> =
        modelManager.listCommonLanguages()
}
