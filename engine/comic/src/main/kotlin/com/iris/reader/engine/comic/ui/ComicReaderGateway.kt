package com.iris.reader.engine.comic.ui

import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.EffectiveComicReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.engine.comic.repository.ComicBookRepository
import com.iris.reader.engine.comic.repository.OpenedComicSession
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface ComicReaderGateway {
    val globalPreferences: Flow<UserPreferences>

    suspend fun getBookById(bookId: String): Book?
    suspend fun openBook(book: Book): OpenedComicSession

    fun observeOverride(bookId: String): Flow<BookReaderOverride>
    fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride
    fun resetBookOverrides(bookId: String)
    fun resolveEffectiveComicSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveComicReaderSettings

    suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit)

    suspend fun saveProgress(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        pinX: Float = 0f,
        pinY: Float = 0f,
        readAtMillis: Long = System.currentTimeMillis(),
    ): Float

    suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    )
}

@Singleton
class DefaultComicReaderGateway @Inject constructor(
    private val bookDao: BookDao,
    private val comicBookRepository: ComicBookRepository,
    private val overrideStore: BookReaderOverrideStore,
    private val preferencesRepository: UserPreferencesRepository,
) : ComicReaderGateway {

    override val globalPreferences: Flow<UserPreferences> = preferencesRepository.preferences

    override suspend fun getBookById(bookId: String): Book? = bookDao.getById(bookId)?.toModel()

    override suspend fun openBook(book: Book): OpenedComicSession =
        comicBookRepository.openBook(book)

    override fun observeOverride(bookId: String): Flow<BookReaderOverride> =
        overrideStore.observeOverride(bookId)

    override fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride = overrideStore.updateOverride(bookId, transform)

    override fun resetBookOverrides(bookId: String) {
        overrideStore.resetBookOverrides(bookId)
    }

    override fun resolveEffectiveComicSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveComicReaderSettings = overrideStore.resolveEffectiveComicSettings(bookId, globalPrefs)

    override suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit) {
        preferencesRepository.action()
    }

    override suspend fun saveProgress(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        pinX: Float,
        pinY: Float,
        readAtMillis: Long,
    ): Float = comicBookRepository.progressTracker.saveProgress(
        bookId = bookId,
        pageIndex = pageIndex,
        totalPages = totalPages,
        pinX = pinX,
        pinY = pinY,
        readAtMillis = readAtMillis,
    )

    override suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    ) {
        comicBookRepository.progressTracker.recordSession(
            bookId = bookId,
            startedAt = startedAt,
            endedAt = endedAt,
            startProgress = startProgress,
            endProgress = endProgress,
        )
    }
}
