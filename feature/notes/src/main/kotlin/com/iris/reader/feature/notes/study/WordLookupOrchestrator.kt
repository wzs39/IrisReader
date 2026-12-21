package com.iris.reader.feature.notes.study

import com.iris.reader.core.model.DictionaryEntry
import com.iris.reader.core.model.LookupSource
import com.iris.reader.core.model.OfflineDictionaryLookup
import com.iris.reader.core.model.OfflineTranslationService
import com.iris.reader.core.model.StudyLookupOutcome
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.feature.notes.repository.VocabularyRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WordLookupOrchestrator @Inject constructor(
    private val dictionaryLookup: OfflineDictionaryLookup,
    private val translationService: OfflineTranslationService,
    private val vocabularyRepository: VocabularyRepository,
) {
    suspend fun lookup(
        bookId: String,
        rawWord: String,
        targetLang: String = "zh",
        autoTranslateOnMiss: Boolean = true,
        limit: Int = 5,
    ): StudyLookupOutcome {
        val cleaned = cleanLookupWord(rawWord)
        if (cleaned.isEmpty()) {
            return StudyLookupOutcome(
                query = "",
                matchedWord = "",
                entries = emptyList(),
                source = LookupSource.NOT_FOUND,
                translation = null,
                isSavedInVocab = false,
            )
        }

        val isSaved = vocabularyRepository.observeByBook(bookId).first().any {
            it.word.trim().equals(cleaned, ignoreCase = true)
        }

        val dictEntries = runCatching { dictionaryLookup.lookup(cleaned, limit) }.getOrDefault(emptyList())
        if (dictEntries.isNotEmpty()) {
            return StudyLookupOutcome(
                query = cleaned,
                matchedWord = dictEntries.first().word,
                entries = dictEntries,
                source = LookupSource.OFFLINE_STARDICT,
                translation = null,
                isSavedInVocab = isSaved,
            )
        }

        if (!autoTranslateOnMiss) {
            return StudyLookupOutcome(
                query = cleaned,
                matchedWord = cleaned,
                entries = emptyList(),
                source = LookupSource.NOT_FOUND,
                translation = null,
                isSavedInVocab = isSaved,
            )
        }

        val translation = runCatching {
            translationService.translate(
                text = cleaned,
                sourceLang = null,
                targetLang = targetLang,
            )
        }.getOrElse { err ->
            TranslationResult.Failed(err.message ?: "离线翻译失败")
        }

        return if (translation is TranslationResult.Success) {
            val synthesized = DictionaryEntry(
                word = cleaned,
                phonetic = null,
                definition = translation.translatedText,
                dictionaryName = "离线翻译",
            )
            StudyLookupOutcome(
                query = cleaned,
                matchedWord = cleaned,
                entries = listOf(synthesized),
                source = LookupSource.OFFLINE_TRANSLATION,
                translation = translation,
                isSavedInVocab = isSaved,
            )
        } else {
            StudyLookupOutcome(
                query = cleaned,
                matchedWord = cleaned,
                entries = emptyList(),
                source = LookupSource.NOT_FOUND,
                translation = translation,
                isSavedInVocab = isSaved,
            )
        }
    }

    internal fun cleanLookupWord(raw: String): String =
        raw.trim().trim(*TRIM_PUNCT)

    private companion object {
        val TRIM_PUNCT = charArrayOf(
            '.', ',', ';', ':', '!', '?', '"', '\'', '“', '”', '‘', '’',
            '(', ')', '[', ']', '{', '}', '。', '，', '、', '；', '：', '！', '？',
            '（', '）', '「', '」', '『', '』', '《', '》',
        )
    }
}
