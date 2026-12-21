package com.iris.reader.engine.comic

import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.engine.comic.progress.ComicProgressStore
import com.iris.reader.engine.comic.progress.ComicProgressTracker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicProgressTrackerTest {

    private class FakeComicProgressStore : ComicProgressStore {
        var lastBookId: String? = null
        var lastProgress: Float = 0f
        var lastLocatorJson: String = ""
        var lastReadAt: Long = 0L
        val sessions = mutableListOf<ReadingSession>()
        var totalReadingMillis: Long = 0L

        override suspend fun saveBookProgress(
            bookId: String,
            progress: Float,
            locatorJson: String,
            readAtMillis: Long,
        ) {
            lastBookId = bookId
            lastProgress = progress
            lastLocatorJson = locatorJson
            lastReadAt = readAtMillis
        }

        override suspend fun insertSessionAndAddDuration(session: ReadingSession) {
            sessions.add(session)
            totalReadingMillis += session.durationMillis
        }
    }

    @Test
    fun encodesComicLocatorAndHandlesSingleAndMultiPageBounds() = runTest {
        val store = FakeComicProgressStore()
        val tracker = ComicProgressTracker(store)

        // Single-page comic -> progress is 1f without divide-by-zero
        val singleProgress = tracker.saveProgress(
            bookId = "comic-single",
            pageIndex = 0,
            totalPages = 1,
            pinX = 1.5f,
            pinY = -0.3f,
            readAtMillis = 10_000L,
        )
        assertEquals(1f, singleProgress, 0.0001f)
        val singleLocator = LocatorJson.decode(store.lastLocatorJson) as ComicLocator
        assertEquals(0, singleLocator.pageIndex)
        assertEquals(1f, singleLocator.pinX, 0.0001f)
        assertEquals(0f, singleLocator.pinY, 0.0001f)

        // Multi-page comic: first page = 0f, middle page = 0.5f, out-of-range clamped to last = 1f
        assertEquals(0f, tracker.saveProgress("comic-multi", -5, 5), 0.0001f)
        assertEquals(0f, (LocatorJson.decode(store.lastLocatorJson) as ComicLocator).pageIndex.toFloat(), 0.0001f)

        assertEquals(0.5f, tracker.saveProgress("comic-multi", 2, 5, pinX = 0.25f, pinY = 0.75f), 0.0001f)
        val midLocator = LocatorJson.decode(store.lastLocatorJson) as ComicLocator
        assertEquals(2, midLocator.pageIndex)
        assertEquals(0.25f, midLocator.pinX, 0.0001f)
        assertEquals(0.75f, midLocator.pinY, 0.0001f)

        assertEquals(1f, tracker.saveProgress("comic-multi", 99, 5), 0.0001f)
        assertEquals(4, (LocatorJson.decode(store.lastLocatorJson) as ComicLocator).pageIndex)
        assertEquals(0f, tracker.computeProgress(0, 0), 0.0001f)
    }

    @Test
    fun filtersShortSessionsAndAccumulatesValidReadingDuration() = runTest {
        val store = FakeComicProgressStore()
        val tracker = ComicProgressTracker(store)

        val tooShort = tracker.recordSession(
            bookId = "comic-1",
            startedAt = 1_000L,
            endedAt = 2_500L,
            startProgress = 0.1f,
            endProgress = 0.2f,
        )
        assertNull(tooShort)
        assertTrue(store.sessions.isEmpty())
        assertEquals(0L, store.totalReadingMillis)

        val valid1 = tracker.recordSession(
            bookId = "comic-1",
            startedAt = 5_000L,
            endedAt = 15_000L,
            startProgress = -0.2f,
            endProgress = 0.4f,
        )
        assertNotNull(valid1)
        assertEquals(10_000L, valid1!!.durationMillis)
        assertEquals(0f, valid1.startProgress, 0.0001f)
        assertEquals(0.4f, valid1.endProgress, 0.0001f)
        assertFalse(valid1.isDeleted)
        assertTrue(valid1.id.isNotBlank())

        val valid2 = tracker.recordSession(
            bookId = "comic-1",
            startedAt = 20_000L,
            endedAt = 22_000L,
            startProgress = 0.4f,
            endProgress = 1.5f,
        )
        assertNotNull(valid2)
        assertEquals(1f, valid2!!.endProgress, 0.0001f)
        assertEquals(2, store.sessions.size)
        assertEquals(12_000L, store.totalReadingMillis)
    }
}
