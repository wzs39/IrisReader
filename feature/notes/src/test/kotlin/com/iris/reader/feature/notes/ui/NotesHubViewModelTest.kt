package com.iris.reader.feature.notes.ui

import android.net.Uri
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.ImportedDictionary
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.VocabularyEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private class FakeNotesHubGateway : NotesHubGateway {
    val booksFlow = MutableStateFlow<List<Book>>(emptyList())
    val sessionsFlow = MutableStateFlow<List<ReadingSession>>(emptyList())
    val notesFlow = MutableStateFlow<List<NoteAnnotation>>(emptyList())
    val vocabFlow = MutableStateFlow<List<VocabularyEntry>>(emptyList())
    val dictsFlow = MutableStateFlow<List<ImportedDictionary>>(emptyList())
    val prefsFlow = MutableStateFlow(UserPreferences())
    val packs = mutableListOf(
        TranslationLanguagePack("zh", "简体中文", true),
        TranslationLanguagePack("en", "English", false),
        TranslationLanguagePack("ja", "日本語", false),
    )

    override fun observeBooks(): Flow<List<Book>> = booksFlow
    override fun observeReadingSessions(): Flow<List<ReadingSession>> = sessionsFlow
    override fun observeNotes(): Flow<List<NoteAnnotation>> = notesFlow
    override fun observeVocabulary(): Flow<List<VocabularyEntry>> = vocabFlow
    override val dictionaries: StateFlow<List<ImportedDictionary>> = dictsFlow
    override val userPreferences: Flow<UserPreferences> = prefsFlow

    override suspend fun updateNote(
        note: NoteAnnotation,
        highlightColorKey: String,
        comment: String,
    ): NoteAnnotation {
        val updated = note.copy(
            highlightColorKey = highlightColorKey,
            comment = comment,
            updatedAt = note.updatedAt + 10L,
        )
        notesFlow.value = notesFlow.value.map { if (it.id == note.id) updated else it }
        return updated
    }

    override suspend fun softDeleteNote(id: String) {
        notesFlow.value = notesFlow.value.map {
            if (it.id == id) it.copy(isDeleted = true) else it
        }
    }

    override suspend fun softDeleteVocabulary(id: String) {
        vocabFlow.value = vocabFlow.value.map {
            if (it.id == id) it.copy(isDeleted = true) else it
        }
    }

    override suspend fun importDictionaryZip(uri: Uri): Result<ImportedDictionary> =
        Result.failure(UnsupportedOperationException("unused in JVM test"))

    override suspend fun importDictionaryFolder(treeUri: Uri): Result<ImportedDictionary> =
        Result.failure(UnsupportedOperationException("unused in JVM test"))

    override suspend fun setDictionaryEnabled(id: String, enabled: Boolean) {
        dictsFlow.value = dictsFlow.value.map {
            if (it.id == id) it.copy(isEnabled = enabled) else it
        }
    }

    override suspend fun reorderDictionaries(orderedIds: List<String>) {
        val byId = dictsFlow.value.associateBy { it.id }
        dictsFlow.value = orderedIds.mapIndexedNotNull { index, id ->
            byId[id]?.copy(priority = index)
        }
    }

    override suspend fun deleteDictionary(id: String): Boolean {
        val existed = dictsFlow.value.any { it.id == id }
        dictsFlow.value = dictsFlow.value.filterNot { it.id == id }
        return existed
    }

    override suspend fun listLanguagePacks(): List<TranslationLanguagePack> = packs.toList()

    override suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean): Result<Unit> {
        val idx = packs.indexOfFirst { it.languageCode == langCode }
        if (idx >= 0) packs[idx] = packs[idx].copy(isDownloaded = true)
        return Result.success(Unit)
    }

    override suspend fun deleteLanguagePack(langCode: String): Result<Unit> {
        val idx = packs.indexOfFirst { it.languageCode == langCode }
        if (idx >= 0) packs[idx] = packs[idx].copy(isDownloaded = false)
        return Result.success(Unit)
    }

    override suspend fun setTranslationTargetLanguage(langCode: String) {
        prefsFlow.value = prefsFlow.value.copy(translationTargetLanguage = langCode)
    }

    override suspend fun setAutoTranslateOnLookupMiss(enabled: Boolean) {
        prefsFlow.value = prefsFlow.value.copy(autoTranslateOnLookupMiss = enabled)
    }

    override suspend fun setOcrScript(script: OcrScript) {
        prefsFlow.value = prefsFlow.value.copy(ocrScript = script)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotesHubViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fixedInstant = Instant.parse("2026-12-21T10:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun seedGateway(): FakeNotesHubGateway {
        val gw = FakeNotesHubGateway()
        val bookNovel = Book(
            id = "b1",
            fileFingerprint = "fp1",
            title = "三体",
            author = "刘慈欣",
            format = BookFormat.EPUB,
            category = BookCategory.NOVEL,
            sourceUri = "content://b1",
            addedAt = 1L,
        )
        val bookComic = Book(
            id = "b2",
            fileFingerprint = "fp2",
            title = "航海王",
            author = "尾田荣一郎",
            format = BookFormat.CBZ,
            category = BookCategory.COMIC,
            sourceUri = "content://b2",
            addedAt = 2L,
        )
        gw.booksFlow.value = listOf(bookNovel, bookComic)

        val todayStart = LocalDate.of(2026, 12, 21).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val yesterdayStart = LocalDate.of(2026, 12, 20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        gw.sessionsFlow.value = listOf(
            ReadingSession("s1", "b1", todayStart, todayStart + 45 * 60_000L, 45 * 60_000L, 0f, 0.2f, todayStart),
            ReadingSession("s2", "b2", yesterdayStart, yesterdayStart + 20 * 60_000L, 20 * 60_000L, 0f, 0.1f, yesterdayStart),
        )
        gw.notesFlow.value = listOf(
            NoteAnnotation(
                id = "n1",
                bookId = "b1",
                locator = TextLocator(chapterIndex = 2, charOffset = 100),
                highlightColorKey = "lemon",
                quoteText = "给岁月以文明，而不是给文明以岁月。",
                comment = "非常震撼的一句话",
                type = AnnotationType.INLINE_HIGHLIGHT,
                updatedAt = 100L,
            ),
            NoteAnnotation(
                id = "n2",
                bookId = "b1",
                locator = TextLocator(chapterIndex = 3, charOffset = 50),
                highlightColorKey = "mint",
                quoteText = "弱小和无知不是生存的障碍。",
                comment = "傲慢才是",
                type = AnnotationType.INLINE_HIGHLIGHT,
                updatedAt = 200L,
            ),
            NoteAnnotation(
                id = "n3",
                bookId = "b2",
                locator = ComicLocator(pageIndex = 5, pinX = 0.4f, pinY = 0.6f),
                highlightColorKey = "peach",
                quoteText = "我是要成为海贼王的男人",
                comment = "热血名场面",
                type = AnnotationType.COMIC_PIN,
                updatedAt = 300L,
            ),
        )
        gw.vocabFlow.value = listOf(
            VocabularyEntry("v1", "entropy", "/ˈentrəpi/", "熵", "Entropy increases.", "b1", TextLocator(1, 10), 100L),
            VocabularyEntry("v2", "nakama", "", "伙伴", "大切な仲間", "b2", ComicLocator(2, 0.5f, 0.5f), 200L),
        )
        gw.dictsFlow.value = listOf(
            ImportedDictionary("d1", "Oxford", 10000, "/d1", true, 0, 20480L, 1L),
            ImportedDictionary("d2", "CEDICT", 50000, "/d2", true, 1, 40960L, 2L),
        )
        return gw
    }

    @Test
    fun calculatesBentoStatsAndCombinesNoteFilters() = runTest(testDispatcher) {
        val gw = seedGateway()
        val vm = NotesHubViewModel(gw, fixedClock)
        advanceUntilIdle()

        val initial = vm.uiState.value
        assertEquals(65, initial.stats.weeklyReadingMinutes)
        assertEquals(2, initial.stats.currentStreakDays)
        assertEquals(3, initial.stats.totalNotesCount)
        assertEquals(2, initial.stats.totalVocabularyCount)
        assertEquals(90, initial.stats.heatmapDays.size)
        assertEquals(45, initial.stats.categoryMinutes[BookCategory.NOVEL])
        assertEquals(20, initial.stats.categoryMinutes[BookCategory.COMIC])

        // Filter by book b1 + color mint
        vm.selectBookFilter("b1")
        vm.toggleColorFilter("mint")
        advanceUntilIdle()
        assertEquals(listOf("n2"), vm.uiState.value.filteredNotes.map { it.id })

        // Add query matching comment
        vm.updateSearchQuery("傲慢")
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.filteredNotes.size)

        // Toggle same color off + search non-matching text
        vm.toggleColorFilter("mint")
        vm.updateSearchQuery("不存在的关键词")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.filteredNotes.isEmpty())
    }

    @Test
    fun editsAndSoftDeletesNotesAndVocabularyAndExportsMarkdown() = runTest(testDispatcher) {
        val gw = seedGateway()
        val vm = NotesHubViewModel(gw, fixedClock)
        advanceUntilIdle()

        // Edit note n1
        val n1 = vm.uiState.value.allNotes.first { it.id == "n1" }
        vm.openEditNote(n1)
        vm.saveEditingNote(colorIndex = 2, comment = "更新后的批注")
        advanceUntilIdle()
        assertNull(vm.uiState.value.editingNote)
        val updatedN1 = vm.uiState.value.allNotes.first { it.id == "n1" }
        assertEquals("soda_blue", updatedN1.highlightColorKey)
        assertEquals("更新后的批注", updatedN1.comment)

        // Single-book Markdown export
        val (bookFileName, bookMd) = vm.buildMarkdownExport("b1")
        assertTrue(bookFileName.endsWith(".md"))
        assertTrue(bookMd.contains("# 三体"))
        assertTrue(bookMd.contains("更新后的批注"))
        assertTrue(bookMd.contains("entropy"))
        assertFalse(bookMd.contains("航海王"))

        // Global Markdown export
        val (globalFileName, globalMd) = vm.buildMarkdownExport(null)
        assertTrue(globalFileName.contains("汇总"))
        assertTrue(globalMd.contains("三体"))
        assertTrue(globalMd.contains("航海王"))

        // Soft delete note and vocabulary
        vm.deleteNote("n3")
        vm.deleteVocabulary("v2")
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.allNotes.size)
        assertEquals(1, vm.uiState.value.allVocabulary.size)
        assertEquals(2, vm.uiState.value.stats.totalNotesCount)
        assertEquals(1, vm.uiState.value.stats.totalVocabularyCount)
    }

    @Test
    fun managesDictionariesLanguagePacksAndPreferences() = runTest(testDispatcher) {
        val gw = seedGateway()
        val vm = NotesHubViewModel(gw, fixedClock)
        advanceUntilIdle()

        // Toggle & reorder dictionaries
        vm.toggleDictionaryEnabled("d1", false)
        vm.moveDictionaryUp("d2")
        advanceUntilIdle()
        assertEquals(listOf("d2", "d1"), vm.uiState.value.dictionaries.map { it.id })
        assertFalse(vm.uiState.value.dictionaries.first { it.id == "d1" }.isEnabled)

        vm.deleteDictionary("d1")
        advanceUntilIdle()
        assertEquals(listOf("d2"), vm.uiState.value.dictionaries.map { it.id })

        // Language packs & preferences
        vm.openResourcesSheet()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.showResourcesSheet)
        assertEquals(3, vm.uiState.value.languagePacks.size)
        assertFalse(vm.uiState.value.languagePacks.first { it.languageCode == "en" }.isDownloaded)

        vm.downloadLanguagePack("en")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.languagePacks.first { it.languageCode == "en" }.isDownloaded)
        assertTrue(vm.uiState.value.downloadingLangCodes.isEmpty())

        vm.deleteLanguagePack("en")
        advanceUntilIdle()
        assertFalse(vm.uiState.value.languagePacks.first { it.languageCode == "en" }.isDownloaded)

        vm.setTranslationTargetLanguage("ja")
        vm.setAutoTranslateOnLookupMiss(false)
        vm.setOcrScript(OcrScript.JAPANESE)
        advanceUntilIdle()
        assertEquals("ja", vm.uiState.value.preferences.translationTargetLanguage)
        assertFalse(vm.uiState.value.preferences.autoTranslateOnLookupMiss)
        assertEquals(OcrScript.JAPANESE, vm.uiState.value.preferences.ocrScript)
    }
}
