package com.iris.reader.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class DictionaryEntry(
    val word: String,
    val phonetic: String?,
    val definition: String,
    val dictionaryName: String,
)

@Serializable
data class ImportedDictionary(
    val id: String,
    val name: String,
    val wordCount: Int,
    val directoryPath: String,
    val isEnabled: Boolean,
    val priority: Int,
    val sizeBytes: Long,
    val importedAt: Long,
)

@Serializable
enum class LookupSource {
    OFFLINE_STARDICT,
    OFFLINE_TRANSLATION,
    AI_CONTEXT,
    NOT_FOUND,
}

@Serializable
enum class OcrScript {
    CHINESE,
    JAPANESE,
    LATIN,
}

@Serializable
data class OcrRecognizedElement(
    val text: String,
    val normLeft: Float,
    val normTop: Float,
    val normRight: Float,
    val normBottom: Float,
)

@Serializable
data class TranslationLanguagePack(
    val languageCode: String,
    val displayName: String,
    val isDownloaded: Boolean,
)

@Serializable
data class WordLookupResult(
    val query: String,
    val matchedWord: String,
    val entries: List<DictionaryEntry>,
    val source: LookupSource,
)

@Serializable
sealed interface TranslationResult {
    @Serializable
    data class Success(
        val translatedText: String,
        val detectedSourceLang: String,
        val targetLang: String,
    ) : TranslationResult

    @Serializable
    data class ModelNotDownloaded(
        val sourceLang: String,
        val targetLang: String,
    ) : TranslationResult

    @Serializable
    data class UnsupportedLanguage(
        val lang: String,
    ) : TranslationResult

    @Serializable
    data class Failed(
        val reason: String,
    ) : TranslationResult
}

@Serializable
data class StudyLookupOutcome(
    val query: String,
    val matchedWord: String,
    val entries: List<DictionaryEntry>,
    val source: LookupSource,
    val translation: TranslationResult? = null,
    val isSavedInVocab: Boolean = false,
)

interface OfflineDictionaryLookup {
    suspend fun lookup(word: String, limit: Int = 5): List<DictionaryEntry>
    suspend fun hasEnabledDictionaries(): Boolean
}

interface OfflineTranslationService {
    suspend fun translate(
        text: String,
        sourceLang: String? = null,
        targetLang: String,
    ): TranslationResult
}

interface RegionalOcrService {
    suspend fun recognize(
        imageBytes: ByteArray,
        script: OcrScript = OcrScript.CHINESE,
    ): List<OcrRecognizedElement>
}

interface TranslationModelManager {
    suspend fun listCommonLanguages(): List<TranslationLanguagePack>
    suspend fun isModelDownloaded(langCode: String): Boolean
    suspend fun downloadModel(langCode: String, requireWifi: Boolean = false): Result<Unit>
    suspend fun deleteModel(langCode: String): Result<Unit>
}

interface ReaderStudyGateway {
    suspend fun lookupWord(
        bookId: String,
        word: String,
        sentenceContext: String = "",
        limit: Int = 5,
    ): StudyLookupOutcome

    suspend fun translateText(
        text: String,
        sourceLang: String? = null,
        targetLang: String? = null,
    ): TranslationResult

    suspend fun isWordSaved(bookId: String, word: String): Boolean

    suspend fun saveVocabulary(
        word: String,
        phonetic: String,
        briefDefinition: String,
        contextSentence: String,
        bookId: String,
        locator: Locator,
    ): VocabularyEntry

    suspend fun removeVocabulary(entryId: String)

    suspend fun removeVocabularyByWord(bookId: String, word: String): Boolean

    fun observeBookAnnotations(bookId: String): Flow<List<NoteAnnotation>>

    suspend fun addAnnotation(
        bookId: String,
        locator: Locator,
        highlightColorKey: String,
        quoteText: String,
        comment: String = "",
        type: AnnotationType = AnnotationType.INLINE_HIGHLIGHT,
    ): NoteAnnotation

    suspend fun updateAnnotation(
        note: NoteAnnotation,
        highlightColorKey: String = note.highlightColorKey,
        quoteText: String = note.quoteText,
        comment: String = note.comment,
    ): NoteAnnotation

    suspend fun deleteAnnotation(noteId: String)

    suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean = false): Result<Unit>

    suspend fun listLanguagePacks(): List<TranslationLanguagePack>
}
