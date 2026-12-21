package com.iris.reader.core.ui.study

import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.DictionaryEntry
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.LookupSource
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.StudyLookupOutcome
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.ui.theme.HighlightColorKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeReaderStudyGateway : ReaderStudyGateway {
    val notesFlow = MutableStateFlow<List<NoteAnnotation>>(emptyList())
    val savedWords = mutableSetOf<String>()
    var lookupOutcomeToReturn: StudyLookupOutcome = StudyLookupOutcome(
        query = "ephemeral",
        matchedWord = "ephemeral",
        entries = listOf(
            DictionaryEntry(
                word = "ephemeral",
                phonetic = "/ɪˈfɛmərəl/",
                definition = "lasting for a very short time",
                dictionaryName = "TestDict",
            ),
        ),
        source = LookupSource.OFFLINE_STARDICT,
        isSavedInVocab = false,
    )
    var packDownloaded = false
    var translateCallCount = 0

    override suspend fun lookupWord(
        bookId: String,
        word: String,
        sentenceContext: String,
        limit: Int,
    ): StudyLookupOutcome = lookupOutcomeToReturn.copy(isSavedInVocab = word in savedWords)

    override suspend fun translateText(
        text: String,
        sourceLang: String?,
        targetLang: String?,
    ): TranslationResult {
        translateCallCount++
        return if (!packDownloaded) {
            TranslationResult.ModelNotDownloaded(sourceLang = "en", targetLang = "zh")
        } else {
            TranslationResult.Success(
                translatedText = "转瞬即逝的青春",
                detectedSourceLang = "en",
                targetLang = "zh",
            )
        }
    }

    override suspend fun isWordSaved(bookId: String, word: String): Boolean = word in savedWords

    override suspend fun saveVocabulary(
        word: String,
        phonetic: String,
        briefDefinition: String,
        contextSentence: String,
        bookId: String,
        locator: Locator,
    ): VocabularyEntry {
        savedWords.add(word)
        return VocabularyEntry(
            id = "vocab-$word",
            word = word,
            phonetic = phonetic,
            briefDefinition = briefDefinition,
            contextSentence = contextSentence,
            bookId = bookId,
            locator = locator,
            updatedAt = 100L,
        )
    }

    override suspend fun removeVocabulary(entryId: String) = Unit

    override suspend fun removeVocabularyByWord(bookId: String, word: String): Boolean =
        savedWords.remove(word)

    override fun observeBookAnnotations(bookId: String): Flow<List<NoteAnnotation>> = notesFlow

    override suspend fun addAnnotation(
        bookId: String,
        locator: Locator,
        highlightColorKey: String,
        quoteText: String,
        comment: String,
        type: AnnotationType,
    ): NoteAnnotation {
        val created = NoteAnnotation(
            id = "note-${notesFlow.value.size + 1}",
            bookId = bookId,
            locator = locator,
            highlightColorKey = highlightColorKey,
            quoteText = quoteText,
            comment = comment,
            type = type,
            updatedAt = 200L,
        )
        notesFlow.value = notesFlow.value + created
        return created
    }

    override suspend fun updateAnnotation(
        note: NoteAnnotation,
        highlightColorKey: String,
        quoteText: String,
        comment: String,
    ): NoteAnnotation {
        val updated = note.copy(
            highlightColorKey = highlightColorKey,
            quoteText = quoteText,
            comment = comment,
            updatedAt = note.updatedAt + 1L,
        )
        notesFlow.value = notesFlow.value.map { if (it.id == note.id) updated else it }
        return updated
    }

    override suspend fun deleteAnnotation(noteId: String) {
        notesFlow.value = notesFlow.value.filterNot { it.id == noteId }
    }

    override suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean): Result<Unit> {
        packDownloaded = true
        return Result.success(Unit)
    }

    override suspend fun listLanguagePacks(): List<TranslationLanguagePack> = listOf(
        TranslationLanguagePack("en", "English", packDownloaded),
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderStudyCoordinatorTest {

    @Test
    fun lookupTranslateDownloadRetryAndVocabToggleWork() = runTest(UnconfinedTestDispatcher()) {
        val gateway = FakeReaderStudyGateway()
        val coordinator = ReaderStudyCoordinator(
            bookId = "book-1",
            studyGateway = gateway,
            scope = TestScope(UnconfinedTestDispatcher()),
        )

        val event = WordTapEvent(
            bookId = "book-1",
            word = "ephemeral",
            sentenceContext = "Ephemeral youth passes quickly.",
            locator = TextLocator(chapterIndex = 0, charOffset = 12),
        )

        coordinator.lookupWord(event)
        val afterLookup = coordinator.state.value.lookupBubble
        assertNotNull(afterLookup)
        assertFalse(afterLookup!!.isLoading)
        assertEquals(LookupSource.OFFLINE_STARDICT, afterLookup.lookupOutcome?.source)
        assertFalse(afterLookup.isSavedInVocab)

        // Translation missing language pack -> returns ModelNotDownloaded
        coordinator.translateCurrentSentence()
        assertTrue(coordinator.state.value.lookupBubble?.sentenceTranslation is TranslationResult.ModelNotDownloaded)
        assertEquals(1, gateway.translateCallCount)

        // Downloading language pack auto-retries pending sentence translation
        coordinator.downloadLanguagePack("en")
        assertEquals(2, gateway.translateCallCount)
        val translated = coordinator.state.value.lookupBubble?.sentenceTranslation as? TranslationResult.Success
        assertNotNull(translated)
        assertEquals("转瞬即逝的青春", translated!!.translatedText)

        // Toggle save & remove vocabulary
        coordinator.toggleSaveVocabulary()
        assertTrue(coordinator.state.value.lookupBubble!!.isSavedInVocab)
        assertTrue("ephemeral" in gateway.savedWords)

        coordinator.toggleSaveVocabulary()
        assertFalse(coordinator.state.value.lookupBubble!!.isSavedInVocab)
        assertFalse("ephemeral" in gateway.savedWords)
    }

    @Test
    fun annotationAddEditAndDeleteUpdateObservedBookNotes() = runTest(UnconfinedTestDispatcher()) {
        val gateway = FakeReaderStudyGateway()
        val coordinator = ReaderStudyCoordinator(
            bookId = "book-1",
            studyGateway = gateway,
            scope = TestScope(UnconfinedTestDispatcher()),
        )

        val event = WordTapEvent(
            bookId = "book-1",
            word = "ephemeral",
            sentenceContext = "Ephemeral youth.",
            locator = TextLocator(chapterIndex = 2, charOffset = 40),
        )
        coordinator.lookupWord(event)
        coordinator.openAnnotationFromCurrentLookup(AnnotationType.INLINE_HIGHLIGHT)
        assertNull(coordinator.state.value.lookupBubble)
        assertNotNull(coordinator.state.value.annotationEditor)

        coordinator.saveAnnotation(colorIndex = 1, noteContent = "第一条想法")
        assertEquals(1, coordinator.state.value.bookNotes.size)
        val created = coordinator.state.value.bookNotes.first()
        assertEquals(HighlightColorKey.fromIndex(1).key, created.highlightColorKey)
        assertEquals("第一条想法", created.comment)

        coordinator.openEditAnnotation(created)
        coordinator.saveAnnotation(colorIndex = 3, noteContent = "更新后的想法")
        assertEquals(1, coordinator.state.value.bookNotes.size)
        val updated = coordinator.state.value.bookNotes.first()
        assertEquals(HighlightColorKey.fromIndex(3).key, updated.highlightColorKey)
        assertEquals("更新后的想法", updated.comment)

        coordinator.openEditAnnotation(updated)
        coordinator.deleteEditingAnnotation()
        assertTrue(coordinator.state.value.bookNotes.isEmpty())
    }
}
