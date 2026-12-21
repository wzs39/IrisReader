package com.iris.reader.feature.notes.study

import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.DictionaryEntry
import com.iris.reader.core.model.LookupSource
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.OfflineDictionaryLookup
import com.iris.reader.core.model.OfflineTranslationService
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.TranslationModelManager
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.feature.notes.repository.NoteAnnotationStore
import com.iris.reader.feature.notes.repository.NotesRepository
import com.iris.reader.feature.notes.repository.VocabularyRepository
import com.iris.reader.feature.notes.repository.VocabularyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeGatewayNoteStore : NoteAnnotationStore {
    private val rows = LinkedHashMap<String, NoteAnnotation>()
    private val flow = MutableStateFlow<List<NoteAnnotation>>(emptyList())

    override fun observeAllActive(): Flow<List<NoteAnnotation>> =
        flow.map { list -> list.filter { !it.isDeleted } }

    override fun observeByBook(bookId: String): Flow<List<NoteAnnotation>> =
        flow.map { list -> list.filter { !it.isDeleted && it.bookId == bookId } }

    override suspend fun upsert(note: NoteAnnotation) {
        rows[note.id] = note
        flow.value = rows.values.toList()
    }

    override suspend fun softDelete(id: String, updatedAt: Long) {
        rows[id]?.let { rows[id] = it.copy(isDeleted = true, updatedAt = updatedAt) }
        flow.value = rows.values.toList()
    }
}

private class FakeGatewayVocabStore : VocabularyStore {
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

class ReaderStudyGatewayTest {

    @Test
    fun managesAnnotationsVocabularyLookupAndLanguagePacksThroughUnifiedContract() = runTest {
        val noteRepo = NotesRepository(FakeGatewayNoteStore()) { 100L }
        val vocabRepo = VocabularyRepository(FakeGatewayVocabStore()) { 200L }
        val downloadedCodes = mutableSetOf("zh")
        val dict = object : OfflineDictionaryLookup {
            override suspend fun lookup(word: String, limit: Int): List<DictionaryEntry> =
                if (word.equals("kernel", ignoreCase = true)) {
                    listOf(DictionaryEntry("kernel", "/ˈkɜːrnl/", "内核；核", "TechDict"))
                } else {
                    emptyList()
                }
            override suspend fun hasEnabledDictionaries(): Boolean = true
        }
        val translator = object : OfflineTranslationService {
            override suspend fun translate(text: String, sourceLang: String?, targetLang: String): TranslationResult =
                TranslationResult.Success("翻译:$text", sourceLang ?: "en", targetLang)
        }
        val modelManager = object : TranslationModelManager {
            override suspend fun listCommonLanguages(): List<TranslationLanguagePack> = listOf(
                TranslationLanguagePack("zh", "简体中文", "zh" in downloadedCodes),
                TranslationLanguagePack("en", "English", "en" in downloadedCodes),
            )
            override suspend fun isModelDownloaded(langCode: String): Boolean = langCode in downloadedCodes
            override suspend fun downloadModel(langCode: String, requireWifi: Boolean): Result<Unit> {
                downloadedCodes.add(langCode)
                return Result.success(Unit)
            }
            override suspend fun deleteModel(langCode: String): Result<Unit> {
                downloadedCodes.remove(langCode)
                return Result.success(Unit)
            }
        }

        val gateway = DefaultReaderStudyGateway(
            lookupOrchestrator = WordLookupOrchestrator(dict, translator, vocabRepo),
            translationService = translator,
            modelManager = modelManager,
            notesRepository = noteRepo,
            vocabularyRepository = vocabRepo,
            preferencesProvider = { UserPreferences(translationTargetLanguage = "zh", autoTranslateOnLookupMiss = true) },
        )

        // Lookup
        val hit = gateway.lookupWord("book-1", "kernel")
        assertEquals(LookupSource.OFFLINE_STARDICT, hit.source)
        assertFalse(hit.isSavedInVocab)

        // Vocabulary save, dedup, check & remove by word
        gateway.saveVocabulary("kernel", "/ˈkɜːrnl/", "内核", "Linux kernel", "book-1", TextLocator(0, 10))
        assertTrue(gateway.isWordSaved("book-1", "KERNEL"))
        assertTrue(gateway.removeVocabularyByWord("book-1", "kernel"))
        assertFalse(gateway.isWordSaved("book-1", "kernel"))

        // Annotation CRUD
        val created = gateway.addAnnotation(
            bookId = "book-1",
            locator = TextLocator(1, 20),
            highlightColorKey = "lemon",
            quoteText = "Important line",
            comment = "Initial note",
            type = AnnotationType.INLINE_HIGHLIGHT,
        )
        assertEquals(1, gateway.observeBookAnnotations("book-1").first().size)
        gateway.updateAnnotation(created, highlightColorKey = "mint", comment = "Edited note")
        assertEquals("Edited note", gateway.observeBookAnnotations("book-1").first().single().comment)
        assertEquals("mint", gateway.observeBookAnnotations("book-1").first().single().highlightColorKey)
        gateway.deleteAnnotation(created.id)
        assertTrue(gateway.observeBookAnnotations("book-1").first().isEmpty())

        // Language pack forwarding
        assertFalse(gateway.listLanguagePacks().first { it.languageCode == "en" }.isDownloaded)
        assertTrue(gateway.downloadLanguagePack("en").isSuccess)
        assertTrue(gateway.listLanguagePacks().first { it.languageCode == "en" }.isDownloaded)
    }
}
