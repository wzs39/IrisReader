package com.iris.reader.engine.text.ui

import android.net.Uri
import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.CustomFontManager
import com.iris.reader.core.datastore.EffectiveBookReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.ImportedFont
import com.iris.reader.core.model.TextLocator
import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.epub.EpubResource
import com.iris.reader.engine.text.repository.ChapterRenderContent
import com.iris.reader.engine.text.repository.OpenedTextBook
import com.iris.reader.engine.text.repository.TextBookRepository
import com.iris.reader.engine.text.search.BookSearchHit
import com.iris.reader.engine.text.search.BookSearchIndexManager
import com.iris.reader.engine.text.search.IndexingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

interface TextReaderGateway {
    val globalPreferences: Flow<UserPreferences>
    val importedFonts: Flow<List<ImportedFont>>

    suspend fun getBookById(bookId: String): Book?
    suspend fun openBook(book: Book): OpenedTextBook
    suspend fun loadChapter(
        opened: OpenedTextBook,
        chapterIndex: Int,
        epubStyle: EpubRenderStyle,
        allowExternalHttpsOnce: Boolean = false,
    ): ChapterRenderContent?
    suspend fun readEpubResource(opened: OpenedTextBook, resourcePath: String): EpubResource?
    fun resolveFontFile(fileName: String): File?

    fun observeOverride(bookId: String): Flow<BookReaderOverride>
    fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride
    fun resetBookOverrides(bookId: String)
    fun resolveEffectiveSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveBookReaderSettings

    suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit)
    suspend fun importFont(uri: Uri, displayName: String): Result<ImportedFont>
    suspend fun deleteFont(fontId: String): Boolean

    fun observeIndexingState(bookId: String): StateFlow<IndexingState>
    suspend fun ensureIndexed(opened: OpenedTextBook)
    suspend fun searchInBook(opened: OpenedTextBook, query: String): List<BookSearchHit>

    suspend fun saveProgress(
        bookId: String,
        locator: TextLocator,
        progress: Float,
        readAtMillis: Long,
    )
    suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    )
}

@Singleton
class DefaultTextReaderGateway @Inject constructor(
    private val bookDao: BookDao,
    private val textBookRepository: TextBookRepository,
    private val overrideStore: BookReaderOverrideStore,
    private val preferencesRepository: UserPreferencesRepository,
    private val customFontManager: CustomFontManager,
    private val searchIndexManager: BookSearchIndexManager,
) : TextReaderGateway {

    override val globalPreferences: Flow<UserPreferences> = preferencesRepository.preferences
    override val importedFonts: Flow<List<ImportedFont>> = customFontManager.listFonts()

    override suspend fun getBookById(bookId: String): Book? = bookDao.getById(bookId)?.toModel()

    override suspend fun openBook(book: Book): OpenedTextBook = textBookRepository.openBook(book)

    override suspend fun loadChapter(
        opened: OpenedTextBook,
        chapterIndex: Int,
        epubStyle: EpubRenderStyle,
        allowExternalHttpsOnce: Boolean,
    ): ChapterRenderContent? = textBookRepository.loadChapter(
        opened = opened,
        chapterIndex = chapterIndex,
        epubStyle = epubStyle,
        allowExternalHttpsOnce = allowExternalHttpsOnce,
    )

    override suspend fun readEpubResource(opened: OpenedTextBook, resourcePath: String): EpubResource? =
        textBookRepository.readEpubResource(opened, resourcePath)

    override fun resolveFontFile(fileName: String): File? = customFontManager.resolveFontFile(fileName)

    override fun observeOverride(bookId: String): Flow<BookReaderOverride> =
        overrideStore.observeOverride(bookId)

    override fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride = overrideStore.updateOverride(bookId, transform)

    override fun resetBookOverrides(bookId: String) {
        overrideStore.resetBookOverrides(bookId)
    }

    override fun resolveEffectiveSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveBookReaderSettings = overrideStore.resolveEffectiveSettings(bookId, globalPrefs)

    override suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit) {
        preferencesRepository.action()
    }

    override suspend fun importFont(uri: Uri, displayName: String): Result<ImportedFont> =
        customFontManager.importFont(uri, displayName)

    override suspend fun deleteFont(fontId: String): Boolean = customFontManager.deleteFont(fontId)

    override fun observeIndexingState(bookId: String): StateFlow<IndexingState> =
        searchIndexManager.observeState(bookId)

    override suspend fun ensureIndexed(opened: OpenedTextBook) {
        textBookRepository.indexBookForSearch(opened)
    }

    override suspend fun searchInBook(opened: OpenedTextBook, query: String): List<BookSearchHit> =
        textBookRepository.searchInBook(opened, query)

    override suspend fun saveProgress(
        bookId: String,
        locator: TextLocator,
        progress: Float,
        readAtMillis: Long,
    ) {
        textBookRepository.progressTracker.saveProgress(bookId, locator, progress, readAtMillis)
    }

    override suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    ) {
        textBookRepository.progressTracker.recordSession(
            bookId = bookId,
            startedAt = startedAt,
            endedAt = endedAt,
            startProgress = startProgress,
            endProgress = endProgress,
        )
    }
}
