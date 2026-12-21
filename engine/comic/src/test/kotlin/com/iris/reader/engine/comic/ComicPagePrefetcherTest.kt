package com.iris.reader.engine.comic

import com.iris.reader.engine.comic.prefetch.ComicPagePrefetcher
import com.iris.reader.engine.comic.prefetch.buildPrefetchWindow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class ComicPagePrefetcherTest {

    @Test
    fun buildsPriorityWindowAndClipsToBounds() {
        assertEquals(listOf(5, 6, 7, 8, 4), buildPrefetchWindow(currentPage = 5, totalPages = 10))
        assertEquals(listOf(0, 1, 2, 3), buildPrefetchWindow(currentPage = 0, totalPages = 10))
        assertEquals(listOf(9, 8), buildPrefetchWindow(currentPage = 9, totalPages = 10))
        assertEquals(listOf(0), buildPrefetchWindow(currentPage = 0, totalPages = 1))
        assertEquals(emptyList<Int>(), buildPrefetchWindow(currentPage = 0, totalPages = 0))
    }

    @Test
    fun deduplicatesConcurrentRequestsForSamePage() = runTest {
        val gate = CompletableDeferred<Unit>()
        val callCount = AtomicInteger(0)

        val prefetcher = ComicPagePrefetcher<String>(
            parentScope = backgroundScope,
            maxConcurrency = 2,
        ) { pageIndex, autoCrop ->
            callCount.incrementAndGet()
            gate.await()
            "page-$pageIndex-$autoCrop"
        }

        val callers = (1..5).map {
            async { prefetcher.awaitPage(pageIndex = 3, autoCrop = true) }
        }
        testScheduler.runCurrent()
        assertEquals(1, callCount.get())

        gate.complete(Unit)
        val results = callers.awaitAll()
        assertTrue(results.all { it.getOrNull() == "page-3-true" })
        assertEquals(1, callCount.get())
    }

    @Test
    fun capsConcurrencyAtTwo() = runTest {
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()

        val prefetcher = ComicPagePrefetcher<Int>(
            parentScope = backgroundScope,
            maxConcurrency = 2,
        ) { pageIndex, _ ->
            val current = active.incrementAndGet()
            peak.updateAndGet { prev -> maxOf(prev, current) }
            try {
                gate.await()
                pageIndex
            } finally {
                active.decrementAndGet()
            }
        }

        prefetcher.prefetchAround(currentPageIndex = 2, totalPages = 10, autoCrop = false)
        testScheduler.runCurrent()

        assertEquals(2, peak.get())
        assertEquals(2, active.get())

        gate.complete(Unit)
        val completed = listOf(2, 3, 4, 5, 1).map { page ->
            prefetcher.awaitPage(page, autoCrop = false).getOrThrow()
        }
        assertEquals(listOf(2, 3, 4, 5, 1), completed)
        assertEquals(0, active.get())
        assertEquals(2, peak.get())
    }

    @Test
    fun cancelsStalePagesOutsideNewWindowButKeepsCurrentPage() = runTest {
        val gates = (0..12).associateWith { CompletableDeferred<Unit>() }
        val cancelledPages = mutableSetOf<Int>()
        val completedPages = mutableSetOf<Int>()

        val prefetcher = ComicPagePrefetcher<Int>(
            parentScope = backgroundScope,
            maxConcurrency = 2,
        ) { pageIndex, _ ->
            try {
                gates.getValue(pageIndex).await()
                synchronized(completedPages) { completedPages.add(pageIndex) }
                pageIndex
            } catch (ce: kotlinx.coroutines.CancellationException) {
                synchronized(cancelledPages) { cancelledPages.add(pageIndex) }
                throw ce
            }
        }

        // Window around 0 -> [0, 1, 2, 3]; pages 0 and 1 enter semaphore immediately.
        prefetcher.prefetchAround(currentPageIndex = 0, totalPages = 12, autoCrop = false)
        testScheduler.runCurrent()

        // Move window to 1 -> [1, 2, 3, 4, 0] keeps 0 & 1; then move to 5 -> [5, 6, 7, 8, 4] cancels 0,1,2,3.
        prefetcher.prefetchAround(currentPageIndex = 5, totalPages = 12, autoCrop = false)
        testScheduler.runCurrent()

        assertTrue(0 in cancelledPages)
        assertTrue(1 in cancelledPages)
        assertFalse(5 in cancelledPages)

        // Complete new window gates including current page 5.
        gates.values.forEach { it.complete(Unit) }
        val currentResult = prefetcher.awaitPage(pageIndex = 5, autoCrop = false)
        testScheduler.advanceUntilIdle()

        assertEquals(5, currentResult.getOrNull())
        assertTrue(5 in completedPages)
    }

    @Test
    fun isolatesSinglePageFailureFromAdjacentPages() = runTest {
        val prefetcher = ComicPagePrefetcher<String>(
            parentScope = backgroundScope,
            maxConcurrency = 2,
        ) { pageIndex, _ ->
            if (pageIndex == 2) throw IllegalStateException("corrupt entry")
            "ok-$pageIndex"
        }

        prefetcher.prefetchAround(currentPageIndex = 1, totalPages = 5, autoCrop = false)
        val p1 = prefetcher.awaitPage(1, autoCrop = false)
        val p2 = prefetcher.awaitPage(2, autoCrop = false)
        val p3 = prefetcher.awaitPage(3, autoCrop = false)

        assertEquals("ok-1", p1.getOrNull())
        assertTrue(p2.isFailure)
        assertEquals("corrupt entry", p2.exceptionOrNull()?.message)
        assertEquals("ok-3", p3.getOrNull())
    }
}
