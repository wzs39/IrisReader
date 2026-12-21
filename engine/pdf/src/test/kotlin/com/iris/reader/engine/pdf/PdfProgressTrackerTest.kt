package com.iris.reader.engine.pdf

import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.engine.pdf.progress.PdfProgressStore
import com.iris.reader.engine.pdf.progress.PdfProgressTracker
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfProgressTrackerTest {

    private class FakePdfProgressStore : PdfProgressStore {
        var lastProgress: Float = 0f
        var lastLocatorJson: String = ""
        val sessions = mutableListOf<ReadingSession>()
        var totalMillis: Long = 0L

        override suspend fun saveBookProgress(
            bookId: String,
            progress: Float,
            locatorJson: String,
            readAtMillis: Long,
        ) {
            lastProgress = progress
            lastLocatorJson = locatorJson
        }

        override suspend fun insertSessionAndAddDuration(session: ReadingSession) {
            sessions.add(session)
            totalMillis += session.durationMillis
        }
    }

    @Test
    fun encodesPdfLocatorAndClampsSingleAndMultiPageBounds() = runTest {
        val store = FakePdfProgressStore()
        val tracker = PdfProgressTracker(store)

        assertEquals(1f, tracker.saveProgress("pdf-1", pageIndex = 0, totalPages = 1), 0.0001f)
        val singleLoc = LocatorJson.decode(store.lastLocatorJson) as PdfLocator
        assertEquals(0, singleLoc.pageIndex)

        assertEquals(0f, tracker.saveProgress("pdf-2", pageIndex = -3, totalPages = 5), 0.0001f)
        assertEquals(0, (LocatorJson.decode(store.lastLocatorJson) as PdfLocator).pageIndex)

        assertEquals(0.5f, tracker.saveProgress("pdf-2", pageIndex = 2, totalPages = 5, subViewportIndex = 3), 0.0001f)
        val midLoc = LocatorJson.decode(store.lastLocatorJson) as PdfLocator
        assertEquals(2, midLoc.pageIndex)
        assertEquals("col:3", midLoc.quoteSnippet)

        assertEquals(1f, tracker.saveProgress("pdf-2", pageIndex = 99, totalPages = 5), 0.0001f)
        assertEquals(4, (LocatorJson.decode(store.lastLocatorJson) as PdfLocator).pageIndex)
        assertEquals(0f, tracker.computeProgress(0, 0), 0.0001f)
    }

    @Test
    fun filtersShortSessionsAndAccumulatesValidDuration() = runTest {
        val store = FakePdfProgressStore()
        val tracker = PdfProgressTracker(store)

        assertNull(tracker.recordSession("pdf-1", 0L, 1_999L, 0f, 0.1f))
        assertTrue(store.sessions.isEmpty())

        val valid = tracker.recordSession("pdf-1", 5_000L, 17_000L, -0.1f, 0.6f)
        assertNotNull(valid)
        assertEquals(12_000L, valid!!.durationMillis)
        assertEquals(0f, valid.startProgress, 0.0001f)
        assertEquals(0.6f, valid.endProgress, 0.0001f)
        assertFalse(valid.isDeleted)
        assertEquals(12_000L, store.totalMillis)
    }
}
