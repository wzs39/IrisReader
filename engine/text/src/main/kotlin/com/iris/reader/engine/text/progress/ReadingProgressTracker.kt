package com.iris.reader.engine.text.progress

import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.dao.ReadingSessionDao
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.TextLocator
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface ReadingProgressStore {
    suspend fun saveBookProgress(
        bookId: String,
        progress: Float,
        locatorJson: String,
        readAtMillis: Long,
    )

    suspend fun insertSessionAndAddDuration(session: ReadingSession)
}

@Singleton
class RoomReadingProgressStore @Inject constructor(
    private val bookDao: BookDao,
    private val readingSessionDao: ReadingSessionDao,
) : ReadingProgressStore {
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

class ReadingProgressTracker @Inject constructor(
    private val store: ReadingProgressStore,
) {
    suspend fun saveProgress(
        bookId: String,
        locator: TextLocator,
        progress: Float,
        readAtMillis: Long = System.currentTimeMillis(),
    ) {
        val clamped = progress.coerceIn(0f, 1f)
        val encoded = LocatorJson.encode(locator)
        store.saveBookProgress(
            bookId = bookId,
            progress = clamped,
            locatorJson = encoded,
            readAtMillis = readAtMillis,
        )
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
