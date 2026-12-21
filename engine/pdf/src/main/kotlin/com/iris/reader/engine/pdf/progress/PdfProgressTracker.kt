package com.iris.reader.engine.pdf.progress

import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.dao.ReadingSessionDao
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.ReadingSession
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface PdfProgressStore {
    suspend fun saveBookProgress(
        bookId: String,
        progress: Float,
        locatorJson: String,
        readAtMillis: Long,
    )

    suspend fun insertSessionAndAddDuration(session: ReadingSession)
}

@Singleton
class RoomPdfProgressStore @Inject constructor(
    private val bookDao: BookDao,
    private val readingSessionDao: ReadingSessionDao,
) : PdfProgressStore {

    override suspend fun saveBookProgress(
        bookId: String,
        progress: Float,
        locatorJson: String,
        readAtMillis: Long,
    ) {
        bookDao.updateReadingProgress(
            bookId = bookId,
            progress = progress,
            locatorJson = locatorJson,
            readAt = readAtMillis,
            addedMillis = 0L,
        )
    }

    override suspend fun insertSessionAndAddDuration(session: ReadingSession) {
        readingSessionDao.upsert(session.toEntity())
        val existing = bookDao.getById(session.bookId) ?: return
        bookDao.updateReadingProgress(
            bookId = session.bookId,
            progress = existing.progress,
            locatorJson = existing.lastLocatorJson.orEmpty(),
            readAt = session.endedAt,
            addedMillis = session.durationMillis,
        )
    }
}

class PdfProgressTracker @Inject constructor(
    private val store: PdfProgressStore,
) {
    fun computeProgress(pageIndex: Int, totalPages: Int): Float {
        if (totalPages <= 0) return 0f
        if (totalPages == 1) return 1f
        val clamped = pageIndex.coerceIn(0, totalPages - 1)
        return (clamped.toFloat() / (totalPages - 1).toFloat()).coerceIn(0f, 1f)
    }

    suspend fun saveProgress(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        subViewportIndex: Int = 0,
        readAtMillis: Long = System.currentTimeMillis(),
    ): Float {
        val safePage = if (totalPages > 0) pageIndex.coerceIn(0, totalPages - 1) else 0
        val progress = computeProgress(safePage, totalPages)
        val locator = PdfLocator(
            pageIndex = safePage,
            normX = 0f,
            normY = 0f,
            normW = 0f,
            normH = 0f,
            quoteSnippet = if (subViewportIndex > 0) "col:$subViewportIndex" else "",
        )
        store.saveBookProgress(
            bookId = bookId,
            progress = progress,
            locatorJson = LocatorJson.encode(locator),
            readAtMillis = readAtMillis,
        )
        return progress
    }

    suspend fun recordSession(
        bookId: String,
        startedAt: Long,
        endedAt: Long,
        startProgress: Float,
        endProgress: Float,
    ): ReadingSession? {
        val duration = endedAt - startedAt
        if (duration < MIN_SESSION_DURATION_MILLIS) return null

        val session = ReadingSession(
            id = UUID.randomUUID().toString(),
            bookId = bookId,
            startedAt = startedAt,
            endedAt = endedAt,
            durationMillis = duration,
            startProgress = startProgress.coerceIn(0f, 1f),
            endProgress = endProgress.coerceIn(0f, 1f),
            updatedAt = endedAt,
            isDeleted = false,
        )
        store.insertSessionAndAddDuration(session)
        return session
    }

    companion object {
        const val MIN_SESSION_DURATION_MILLIS: Long = 2_000L
    }
}
