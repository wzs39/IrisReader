package com.iris.reader.feature.notes.study

import com.iris.reader.core.model.DictionaryEntry
import com.iris.reader.core.model.LookupSource
import com.iris.reader.core.model.OfflineDictionaryLookup
import com.iris.reader.core.model.OfflineTranslationService
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.feature.notes.repository.VocabularyRepository
import com.iris.reader.feature.notes.repository.VocabularyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryVocabStore : VocabularyStore {
    private val rows = LinkedHashMap<String, VocabularyEntry>()
    private val flow = MutableStateFlow<List<VocabularyEntry>>(emptyList())

    override fun observeAllActive(): Flow<List<VocabularyEntry>> =
        flow.map { list -> list.filter { !it.isDeleted } }

    override fun observeByBook(bookId: String): Flow<List<VocabularyEntry>> =
        flow.map { list -> list.filter { !it.isDeleted && it.bookId == bookId } }

    override suspend fun upsert(entry: VocabularyEntry) {
        rows[entry.id] = entry
        flow.value = rows.values.toList()
    }

    override suspend fun softDelete(id: String, updatedAt: Long) {
        rows[id]?.let { rows[id] = it.copy(isDeleted = true, updatedAt = updatedAt) }
        flow.value = rows.values.toList()
    }
}

class WordLookupOrchestratorTest {

    @Test
    fun starDictHitTakesPriorityAndSkipsTranslation() = runTest {
        var translateCalls = 0
        val dict = object : OfflineDictionaryLookup {
            override suspend fun lookup(word: String, limit: Int): List<DictionaryEntry> =
                listOf(DictionaryEntry("eigenvalue", "/ˈaɪɡənˌvæljuː/", "特征值", "MathDict"))
            override suspend fun hasEnabledDictionaries(): Boolean = true
        }
        val translator = object : OfflineTranslationService {
            override suspend fun translate(text: String, sourceLang: String?, targetLang: String): TranslationResult {
                translateCalls++
                return TranslationResult.Success("不应调用", "en", targetLang)
            }
        }
        val vocabRepo = VocabularyRepository(InMemoryVocabStore())
        vocabRepo.saveWord("eigenvalue", "", "特征值", "", "b1", TextLocator(0, 0))

        val orchestrator = WordLookupOrchestrator(dict, translator, vocabRepo)
        val outcome = orchestrator.lookup("b1", "Eigenvalue,", targetLang = "zh", autoTranslateOnMiss = true)

        assertEquals(LookupSource.OFFLINE_STARDICT, outcome.source)
        assertEquals("eigenvalue", outcome.matchedWord)
        assertEquals(1, outcome.entries.size)
        assertTrue(outcome.isSavedInVocab)
        assertEquals(0, translateCalls)
        assertNull(outcome.translation)
    }

    @Test
    fun fallsBackToOfflineTranslationAndHandlesModelNotDownloaded() = runTest {
        val emptyDict = object : OfflineDictionaryLookup {
            override suspend fun lookup(word: String, limit: Int): List<DictionaryEntry> = emptyList()
            override suspend fun hasEnabledDictionaries(): Boolean = false
        }
        val successTranslator = object : OfflineTranslationService {
            override suspend fun translate(text: String, sourceLang: String?, targetLang: String): TranslationResult =
                TranslationResult.Success("量子纠缠", "en", targetLang)
        }
        val vocabRepo = VocabularyRepository(InMemoryVocabStore())

        val okOrchestrator = WordLookupOrchestrator(emptyDict, successTranslator, vocabRepo)
        val okOutcome = okOrchestrator.lookup("b1", "entanglement", targetLang = "zh", autoTranslateOnMiss = true)
        assertEquals(LookupSource.OFFLINE_TRANSLATION, okOutcome.source)
        assertEquals("量子纠缠", okOutcome.entries.single().definition)
        assertFalse(okOutcome.isSavedInVocab)

        val missingModelTranslator = object : OfflineTranslationService {
            override suspend fun translate(text: String, sourceLang: String?, targetLang: String): TranslationResult =
                TranslationResult.ModelNotDownloaded(sourceLang = "ja", targetLang = "zh")
        }
        val missOrchestrator = WordLookupOrchestrator(emptyDict, missingModelTranslator, vocabRepo)
        val missOutcome = missOrchestrator.lookup("b1", "量子", targetLang = "zh", autoTranslateOnMiss = true)
        assertEquals(LookupSource.NOT_FOUND, missOutcome.source)
        assertTrue(missOutcome.entries.isEmpty())
        assertTrue(missOutcome.translation is TranslationResult.ModelNotDownloaded)
    }
}
