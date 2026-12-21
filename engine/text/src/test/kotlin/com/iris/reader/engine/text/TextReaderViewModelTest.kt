package com.iris.reader.engine.text

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.EffectiveBookReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ImportedFont
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.epub.EpubResource
import com.iris.reader.engine.text.repository.BookTocEntry
import com.iris.reader.engine.text.repository.ChapterRenderContent
import com.iris.reader.engine.text.repository.OpenedTextBook
import com.iris.reader.engine.text.search.BookSearchHit
import com.iris.reader.engine.text.search.IndexingState
import com.iris.reader.engine.text.txt.TxtChapterIndex
import com.iris.reader.engine.text.ui.TextReaderGateway
import com.iris.reader.engine.text.ui.TextReaderViewModel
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
import java.io.File

private class FakeTextReaderGateway(
    private val book: Book,
) : TextReaderGateway {
    private val prefsFlow = MutableStateFlow(UserPreferences())
    private val overrideFlow = MutableStateFlow(BookReaderOverride())
    private val fontsFlow = MutableStateFlow<List<ImportedFont>>(emptyList())
    private val indexFlow = MutableStateFlow<IndexingState>(IndexingState.Ready)

    var lastSavedLocator: TextLocator? = null
    var lastSavedProgress: Float? = null
    var recordedSessions = mutableListOf<Triple<Long, Long, Float>>()
    var lastResetBookId: String? = null

    override val globalPreferences: Flow<UserPreferences> = prefsFlow
    override val importedFonts: Flow<List<ImportedFont>> = fontsFlow

    override suspend fun getBookById(bookId: String): Book? = if (bookId == book.id) book else null

    override suspend fun openBook(book: Book): OpenedTextBook = OpenedTextBook(
        book = book,
        resolvedFile = File("fake.txt"),
        effectiveSettings = resolveEffectiveSettings(book.id, prefsFlow.value),
        charset = Charsets.UTF_8,
        charsetName = overrideFlow.value.manualCharsetName ?: "UTF-8",
        txtChapters = listOf(
            TxtChapterIndex(0, "第一章", 0L, 100L),
            TxtChapterIndex(1, "第二章", 100L, 200L),
            TxtChapterIndex(2, "第三章", 200L, 300L),
        ),
        tocEntries = listOf(
            BookTocEntry(0, "第一章"),
            BookTocEntry(1, "第二章"),
            BookTocEntry(2, "第三章"),
        ),
    )

    override suspend fun loadChapter(
        opened: OpenedTextBook,
        chapterIndex: Int,
        epubStyle: EpubRenderStyle,
        allowExternalHttpsOnce: Boolean,
    ): ChapterRenderContent = ChapterRenderContent.Txt(
        chapterIndex = chapterIndex,
        title = "第${chapterIndex + 1}章",
        paragraphs = listOf("第${chapterIndex + 1}章正文内容。"),
        plainText = "第${chapterIndex + 1}章正文内容。",
    )

    override suspend fun readEpubResource(opened: OpenedTextBook, resourcePath: String): EpubResource? = null
    override fun resolveFontFile(fileName: String): File? = null
    override fun observeOverride(bookId: String): Flow<BookReaderOverride> = overrideFlow

    override fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride {
        val next = transform(overrideFlow.value)
        overrideFlow.value = next
        return next
    }

    override fun resetBookOverrides(bookId: String) {
        lastResetBookId = bookId
        overrideFlow.value = BookReaderOverride()
    }

    override fun resolveEffectiveSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveBookReaderSettings = EffectiveBookReaderSettings(
        manualCharsetName = overrideFlow.value.manualCharsetName,
        overrideBookStyles = overrideFlow.value.overrideBookStyles ?: globalPrefs.overrideBookStyles,
        mergeHardLineBreaks = overrideFlow.value.mergeHardLineBreaks ?: globalPrefs.mergeHardLineBreaks,
        screenOrientationLock = overrideFlow.value.screenOrientationLock ?: globalPrefs.screenOrientationLock,
        dimImagesInDarkMode = globalPrefs.dimImagesInDarkMode,
        volumeKeyPageTurn = globalPrefs.volumeKeyPageTurn,
        keepScreenOn = globalPrefs.keepScreenOn,
        followSystemDarkForCanvas = globalPrefs.followSystemDarkForCanvas,
        combinedReplaceRules = overrideFlow.value.bookReplaceRules,
    )

    override suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit) = Unit
    override suspend fun importFont(uri: Uri, displayName: String): Result<ImportedFont> =
        Result.failure(UnsupportedOperationException())
    override suspend fun deleteFont(fontId: String): Boolean = false
    override fun observeIndexingState(bookId: String): StateFlow<IndexingState> = indexFlow
    override suspend fun ensureIndexed(opened: OpenedTextBook) = Unit
    override suspend fun searchInBook(opened: OpenedTextBook, query: String): List<BookSearchHit> = emptyList()

    override suspend fun saveProgress(bookId: String, locator: TextLocator, progress: Float, readAtMillis: Long) {
        lastSavedLocator = locator
        lastSavedProgress = progress
    }

    override suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    ) {
        recordedSessions.add(Triple(startedAt, endedAt, endProgress))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TextReaderViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleBook() = Book(
        id = "book-1",
        fileFingerprint = "fp-1",
        title = "测试小说",
        format = BookFormat.TXT,
        category = BookCategory.NOVEL,
        sourceUri = "content://fake/book.txt",
        progress = 0.4f,
        lastLocatorJson = LocatorJson.encode(TextLocator(chapterIndex = 1, charOffset = 55)),
        addedAt = 100L,
    )

    @Test
    fun restoresSavedLocatorOnOpen() = runTest(testDispatcher) {
        val gateway = FakeTextReaderGateway(sampleBook())
        val vm = TextReaderViewModel(SavedStateHandle(mapOf("bookId" to "book-1")), gateway, clockMillis = { 10_000L })
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertEquals(1, state.currentChapterIndex)
        assertEquals(55, state.currentCharOffset)
    }

    @Test
    fun tocAndSearchJumpsPushToJumpBackStackAndRestorePosition() = runTest(testDispatcher) {
        val gateway = FakeTextReaderGateway(sampleBook())
        val vm = TextReaderViewModel(SavedStateHandle(mapOf("bookId" to "book-1")), gateway, clockMillis = { 10_000L })
        advanceUntilIdle()

        vm.jumpFromToc(BookTocEntry(chapterIndex = 2, title = "第三章"))
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.currentChapterIndex)
        assertTrue(vm.uiState.value.canJumpBack)

        vm.jumpFromSearchHit(BookSearchHit("book-1", chapterIndex = 0, chapterTitle = "第一章", charOffset = 12, snippet = "命中", matchStartInSnippet = 0, matchEndInSnippet = 2))
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.currentChapterIndex)
        assertEquals(12, vm.uiState.value.currentCharOffset)
        assertEquals(2, vm.uiState.value.jumpBackCount)

        vm.jumpBack()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.currentChapterIndex)

        vm.jumpBack()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.currentChapterIndex)
        assertEquals(55, vm.uiState.value.currentCharOffset)
        assertFalse(vm.uiState.value.canJumpBack)
    }

    @Test
    fun bookOverridesAndResetWorkAndFlushPersistsSession() = runTest(testDispatcher) {
        var now = 10_000L
        val gateway = FakeTextReaderGateway(sampleBook())
        val vm = TextReaderViewModel(SavedStateHandle(mapOf("bookId" to "book-1")), gateway, clockMillis = { now })
        advanceUntilIdle()

        vm.setManualCharset("GB18030")
        vm.setMergeHardLineBreaks(true)
        vm.setOverrideBookStyles(false)
        vm.setScreenOrientationLock(ScreenOrientationLock.LANDSCAPE)
        advanceUntilIdle()

        assertEquals("GB18030", vm.uiState.value.effectiveSettings.manualCharsetName)
        assertTrue(vm.uiState.value.effectiveSettings.mergeHardLineBreaks)
        assertFalse(vm.uiState.value.effectiveSettings.overrideBookStyles)
        assertEquals(ScreenOrientationLock.LANDSCAPE, vm.uiState.value.effectiveSettings.screenOrientationLock)

        vm.resetCurrentBookFormatting()
        advanceUntilIdle()
        assertEquals("book-1", gateway.lastResetBookId)
        assertNull(vm.uiState.value.effectiveSettings.manualCharsetName)
        assertFalse(vm.uiState.value.effectiveSettings.mergeHardLineBreaks)
        assertTrue(vm.uiState.value.effectiveSettings.overrideBookStyles)

        // Advance clock and flush session
        now = 25_000L
        vm.flushProgressAndSession()
        advanceUntilIdle()
        assertEquals(1, gateway.recordedSessions.size)
        assertEquals(10_000L, gateway.recordedSessions.first().first)
        assertEquals(25_000L, gateway.recordedSessions.first().second)
        assertEquals(1, gateway.lastSavedLocator?.chapterIndex)
    }

    @Test
    fun routeLocatorOverridesSavedPositionAndStudyAnnotationJumpWorks() = runTest(testDispatcher) {
        val gateway = FakeTextReaderGateway(sampleBook())
        val routeJson = LocatorJson.encode(TextLocator(chapterIndex = 2, charOffset = 18))
        val vm = TextReaderViewModel(
            savedStateHandle = SavedStateHandle(mapOf("bookId" to "book-1", "locator" to routeJson)),
            gateway = gateway,
            clockMillis = { 10_000L },
        )
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.currentChapterIndex)
        assertEquals(18, vm.uiState.value.currentCharOffset)

        val tap = WordTapEvent(
            bookId = "book-1",
            word = "正文",
            sentenceContext = "第3章正文内容。",
            locator = TextLocator(chapterIndex = 2, charOffset = 3),
        )
        vm.onWordTapped(tap)
        advanceUntilIdle()
        assertEquals("正文", vm.studyState.value.lookupBubble?.word)

        vm.jumpToNote(
            NoteAnnotation(
                id = "n1",
                bookId = "book-1",
                locator = TextLocator(chapterIndex = 0, charOffset = 4),
                highlightColorKey = "yellow",
                quoteText = "第1章正文",
                comment = "",
                type = AnnotationType.INLINE_HIGHLIGHT,
                updatedAt = 1L,
            ),
        )
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.currentChapterIndex)
        assertEquals(4, vm.uiState.value.currentCharOffset)
        assertTrue(vm.uiState.value.canJumpBack)
    }
}
