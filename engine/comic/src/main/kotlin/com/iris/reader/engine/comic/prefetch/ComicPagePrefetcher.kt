package com.iris.reader.engine.comic.prefetch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Builds the priority prefetch window: [current, current+1, current+2, current+3, current-1]
 * clipped to [0, totalPages).
 */
fun buildPrefetchWindow(currentPage: Int, totalPages: Int): List<Int> {
    if (totalPages <= 0) return emptyList()
    val clampedCurrent = currentPage.coerceIn(0, totalPages - 1)
    return listOf(
        clampedCurrent,
        clampedCurrent + 1,
        clampedCurrent + 2,
        clampedCurrent + 3,
        clampedCurrent - 1,
    )
        .filter { it in 0 until totalPages }
        .distinct()
}

/**
 * Bounded, deduplicated prefetch queue with stale-window cancellation and per-page failure isolation.
 */
class ComicPagePrefetcher<T>(
    parentScope: CoroutineScope,
    maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val loader: suspend (pageIndex: Int, autoCrop: Boolean) -> T,
) {
    private data class PageKey(
        val pageIndex: Int,
        val autoCrop: Boolean,
    )

    private val lock = Any()
    private val supervisorJob = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + supervisorJob)
    private val semaphore = Semaphore(permits = maxConcurrency.coerceAtLeast(1))
    private val inFlight = LinkedHashMap<PageKey, Deferred<Result<T>>>()

    init {
        require(maxConcurrency >= 1) { "maxConcurrency must be >= 1" }
    }

    fun prefetchAround(
        currentPageIndex: Int,
        totalPages: Int,
        autoCrop: Boolean,
    ) {
        val window = buildPrefetchWindow(currentPageIndex, totalPages)
        val targetKeys = window.mapTo(LinkedHashSet()) { PageKey(it, autoCrop) }

        val toCancel = mutableListOf<Deferred<Result<T>>>()
        synchronized(lock) {
            val iterator = inFlight.entries.iterator()
            while (iterator.hasNext()) {
                val (key, deferred) = iterator.next()
                if (key !in targetKeys) {
                    iterator.remove()
                    toCancel.add(deferred)
                }
            }
            for (key in targetKeys) {
                getOrLaunchLocked(key)
            }
        }
        toCancel.forEach { it.cancel() }
    }

    suspend fun awaitPage(pageIndex: Int, autoCrop: Boolean): Result<T> {
        val deferred = synchronized(lock) {
            getOrLaunchLocked(PageKey(pageIndex, autoCrop))
        }
        return deferred.await()
    }

    fun activeCount(): Int = synchronized(lock) {
        inFlight.values.count { it.isActive }
    }

    fun cancelAll() {
        val pending = synchronized(lock) {
            val values = inFlight.values.toList()
            inFlight.clear()
            values
        }
        pending.forEach { it.cancel() }
        supervisorJob.cancel()
    }

    private fun getOrLaunchLocked(key: PageKey): Deferred<Result<T>> {
        val existing = inFlight[key]
        if (existing != null && !existing.isCancelled && !existing.isCompleted) {
            return existing
        }

        val deferred = scope.async(start = CoroutineStart.LAZY) {
            semaphore.withPermit {
                try {
                    Result.success(loader(key.pageIndex, key.autoCrop))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }
        }
        inFlight[key] = deferred
        deferred.invokeOnCompletion {
            synchronized(lock) {
                if (inFlight[key] === deferred) {
                    inFlight.remove(key)
                }
            }
        }
        deferred.start()
        return deferred
    }

    companion object {
        const val DEFAULT_MAX_CONCURRENCY: Int = 2
    }
}
