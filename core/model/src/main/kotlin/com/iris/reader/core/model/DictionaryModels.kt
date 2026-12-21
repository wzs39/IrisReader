package com.iris.reader.core.model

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
data class WordLookupResult(
    val query: String,
    val matchedWord: String,
    val entries: List<DictionaryEntry>,
    val source: LookupSource,
)

@Serializable
data class TranslationResult(
    val sourceText: String,
    val translatedText: String,
    val sourceLang: String?,
    val targetLang: String,
    val isModelAvailable: Boolean = true,
    val errorMessage: String? = null,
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
