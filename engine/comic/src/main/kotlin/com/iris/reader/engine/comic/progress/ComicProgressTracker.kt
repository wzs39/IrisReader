package com.iris.reader.engine.comic.progress

import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.dao.ReadingSessionDao
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.ReadingSession
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface ComicProgressStore {
    suspend fun saveBookProgress(
        bookId: String,
        progress: Float,
        locatorJson: String,
        readAtMillis: Long,
    )

    suspend fun insertSessionAndAddDuration(session: ReadingSession)
}

@Singleton
class RoomComicProgressStore @Inject constructor(
    private val bookDao: BookDao,
    private val readingSessionDao: ReadingSessionDao,
) : ComicProgressStore {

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

class ComicProgressTracker @Inject constructor(
    private val store: ComicProgressStore,
) {
    fun computeProgress(pageIndex: Int, totalPages: Int): Float {
        if (totalPages <= 0) return 0f
        if (totalPages == 1) return 1f
        val clampedPage = pageIndex.coerceIn(0, totalPages - 1)
        return (clampedPage.toFloat() / (totalPages - 1).toFloat()).coerceIn(0f, 1f)
    }

    suspend fun saveProgress(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        pinX: Float = 0f,
        pinY: Float = 0f,
        readAtMillis: Long = System.currentTimeMillis(),
    ): Float {
        val safePageIndex = if (totalPages > 0) pageIndex.coerceIn(0, totalPages - 1) else 0
        val progress = computeProgress(safePageIndex, totalPages)
        val locator = ComicLocator(
            pageIndex = safePageIndex,
            pinX = pinX.coerceIn(0f, 1f),
            pinY = pinY.coerceIn(0f, 1f),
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
