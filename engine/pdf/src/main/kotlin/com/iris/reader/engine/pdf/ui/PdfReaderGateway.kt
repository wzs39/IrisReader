package com.iris.reader.engine.pdf.ui

import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.datastore.BookReaderOverride
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.EffectivePdfReaderSettings
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.engine.pdf.repository.PdfBookRepository
import com.iris.reader.engine.pdf.repository.PdfSessionOpenResult
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface PdfReaderGateway {
    val globalPreferences: Flow<UserPreferences>

    suspend fun getBookById(bookId: String): Book?
    suspend fun openBook(
        book: Book,
        explicitPassword: String? = null,
        rememberPassword: Boolean = true,
    ): PdfSessionOpenResult
    suspend fun clearSavedPassword(fileFingerprint: String)

    fun observeOverride(bookId: String): Flow<BookReaderOverride>
    fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride
    fun resetBookOverrides(bookId: String)
    fun resolveEffectivePdfSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectivePdfReaderSettings

    suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit)

    suspend fun saveProgress(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        subViewportIndex: Int = 0,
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
class DefaultPdfReaderGateway @Inject constructor(
    private val bookDao: BookDao,
    private val pdfBookRepository: PdfBookRepository,
    private val overrideStore: BookReaderOverrideStore,
    private val preferencesRepository: UserPreferencesRepository,
) : PdfReaderGateway {

    override val globalPreferences: Flow<UserPreferences> = preferencesRepository.preferences

    override suspend fun getBookById(bookId: String): Book? = bookDao.getById(bookId)?.toModel()

    override suspend fun openBook(
        book: Book,
        explicitPassword: String?,
        rememberPassword: Boolean,
    ): PdfSessionOpenResult = pdfBookRepository.openBook(
        book = book,
        explicitPassword = explicitPassword,
        rememberPassword = rememberPassword,
    )

    override suspend fun clearSavedPassword(fileFingerprint: String) {
        pdfBookRepository.clearSavedPassword(fileFingerprint)
    }

    override fun observeOverride(bookId: String): Flow<BookReaderOverride> =
        overrideStore.observeOverride(bookId)

    override fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride = overrideStore.updateOverride(bookId, transform)

    override fun resetBookOverrides(bookId: String) {
        overrideStore.resetBookOverrides(bookId)
    }

    override fun resolveEffectivePdfSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectivePdfReaderSettings = overrideStore.resolveEffectivePdfSettings(bookId, globalPrefs)

    override suspend fun updateGlobalPreferences(action: suspend UserPreferencesRepository.() -> Unit) {
        preferencesRepository.action()
    }

    override suspend fun saveProgress(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        subViewportIndex: Int,
        readAtMillis: Long,
    ): Float = pdfBookRepository.progressTracker.saveProgress(
        bookId = bookId,
        pageIndex = pageIndex,
        totalPages = totalPages,
        subViewportIndex = subViewportIndex,
        readAtMillis = readAtMillis,
    )

    override suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    ) {
        pdfBookRepository.progressTracker.recordSession(
            bookId = bookId,
            startedAt = startedAt,
            endedAt = endedAt,
            startProgress = startProgress,
            endProgress = endProgress,
        )
    }
}
