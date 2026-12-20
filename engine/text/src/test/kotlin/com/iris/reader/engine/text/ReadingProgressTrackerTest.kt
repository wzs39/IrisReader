package com.iris.reader.engine.text

import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.TextLocator
import com.iris.reader.engine.text.progress.ReadingProgressStore
import com.iris.reader.engine.text.progress.ReadingProgressTracker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

private class FakeReadingProgressStore : ReadingProgressStore {
    var lastBookId: String? = null
    var lastProgress: Float? = null
    var lastLocatorJson: String? = null
    var totalMillis: Long = 0L
    val sessions = mutableListOf<ReadingSession>()

    override suspend fun saveBookProgress(
        bookId: String,
        progress: Float,
        locatorJson: String,
        readAtMillis: Long,
    ) {
        lastBookId = bookId
        lastProgress = progress
        lastLocatorJson = locatorJson
    }

    override suspend fun insertSessionAndAddDuration(session: ReadingSession) {
        sessions.add(session)
        totalMillis += session.durationMillis
    }
}

class ReadingProgressTrackerTest {

    @Test
    fun clampsProgressAndSerializesTextLocator() = runTest {
        val store = FakeReadingProgressStore()
        val tracker = ReadingProgressTracker(store)
        val loc = TextLocator(chapterIndex = 5, charOffset = 320, quoteSnippet = "片段")

        tracker.saveProgress("b1", loc, progress = 1.8f, readAtMillis = 5000L)
        assertEquals("b1", store.lastBookId)
        assertEquals(1.0f, store.lastProgress!!, 0.0001f)
        assertEquals(loc, LocatorJson.decode(store.lastLocatorJson!!))

        tracker.saveProgress("b1", loc, progress = -0.3f, readAtMillis = 6000L)
        assertEquals(0.0f, store.lastProgress!!, 0.0001f)
    }

    @Test
    fun skipsTooShortSessionsAndAccumulatesValidDuration() = runTest {
        val store = FakeReadingProgressStore()
        val tracker = ReadingProgressTracker(store)

        val tooShort = tracker.recordSession(
            bookId = "b1",
            startedAt = 1_000L,
            endedAt = 2_500L,
            startProgress = 0.1f,
            endProgress = 0.11f,
        )
        assertNull(tooShort)
        assertEquals(0, store.sessions.size)
        assertEquals(0L, store.totalMillis)

        val valid = tracker.recordSession(
            bookId = "b1",
            startedAt = 10_000L,
            endedAt = 75_000L,
            startProgress = 0.1f,
            endProgress = 0.25f,
        )
        assertNotNull(valid)
        assertEquals(65_000L, valid!!.durationMillis)
        assertEquals(false, valid.isDeleted)
        assertEquals(1, store.sessions.size)
        assertEquals(65_000L, store.totalMillis)
    }
}
