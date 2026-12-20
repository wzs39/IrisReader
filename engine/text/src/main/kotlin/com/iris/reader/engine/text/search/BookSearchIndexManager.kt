package com.iris.reader.engine.text.search

import com.iris.reader.core.database.dao.BookSearchFtsDao
import com.iris.reader.core.database.entity.BookSearchFtsEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

sealed interface IndexingState {
    data object Idle : IndexingState
    data class Indexing(val current: Int, val total: Int) : IndexingState
    data object Ready : IndexingState
    data class Failed(val message: String) : IndexingState
}

data class BookSearchHit(
    val bookId: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val charOffset: Int,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchEndInSnippet: Int,
)

@Singleton
class BookSearchIndexManager @Inject constructor(
    private val ftsDao: BookSearchFtsDao,
) {
    private val stateMap = ConcurrentHashMap<String, MutableStateFlow<IndexingState>>()

    fun observeState(bookId: String): StateFlow<IndexingState> =
        stateMap.getOrPut(bookId) { MutableStateFlow(IndexingState.Idle) }.asStateFlow()

    suspend fun ensureIndexed(
        bookId: String,
        totalChapters: Int,
        chapterProvider: suspend (chapterIndex: Int) -> Pair<String, String>?,
    ) = withContext(Dispatchers.IO) {
        val stateFlow = stateMap.getOrPut(bookId) { MutableStateFlow(IndexingState.Idle) }
        if (totalChapters <= 0) {
            stateFlow.value = IndexingState.Ready
            return@withContext
        }

        val existingRows = ftsDao.countForBook(bookId)
        if (existingRows >= totalChapters) {
            stateFlow.value = IndexingState.Ready
            return@withContext
        }

        stateFlow.value = IndexingState.Indexing(current = 0, total = totalChapters)
        try {
            ftsDao.deleteByBookId(bookId)
            val batch = ArrayList<BookSearchFtsEntity>(32)

            for (idx in 0 until totalChapters) {
                coroutineContext.ensureActive()
                val chapter = chapterProvider(idx)
                if (chapter != null) {
                    val (title, plainText) = chapter
                    if (plainText.isNotBlank()) {
                        var offset = 0
                        while (offset < plainText.length) {
                            val end = minOf(offset + CHUNK_SIZE_CHARS, plainText.length)
                            val chunk = plainText.substring(offset, end)
                            val tokenized = CjkSearchTokenizer.tokenizeForIndex(chunk)
                            if (tokenized.isNotEmpty()) {
                                batch.add(
                                    BookSearchFtsEntity(
                                        bookId = bookId,
                                        chapterIndex = idx,
                                        chapterTitle = title,
                                        charOffset = offset,
                                        content = tokenized,
                                    ),
                                )
                            }
                            offset = end
                        }
                    }
                }

                if (batch.size >= 32) {
                    ftsDao.insertAll(batch)
                    batch.clear()
                }
                stateFlow.value = IndexingState.Indexing(current = idx + 1, total = totalChapters)
            }

            if (batch.isNotEmpty()) {
                ftsDao.insertAll(batch)
            }
            stateFlow.value = IndexingState.Ready
        } catch (cancel: CancellationException) {
            stateFlow.value = IndexingState.Idle
            throw cancel
        } catch (err: Exception) {
            stateFlow.value = IndexingState.Failed(err.message ?: "索引构建失败")
        }
    }

    suspend fun searchInBook(
        bookId: String,
        rawQuery: String,
        chapterTextProvider: suspend (chapterIndex: Int) -> Pair<String, String>?,
        limit: Int = 50,
    ): List<BookSearchHit> = withContext(Dispatchers.IO) {
        val ftsQuery = CjkSearchTokenizer.buildFtsQuery(rawQuery) ?: return@withContext emptyList()
        val rows = runCatching {
            ftsDao.searchInBook(bookId = bookId, query = ftsQuery, limit = limit)
        }.getOrElse { emptyList() }

        val hits = ArrayList<BookSearchHit>(rows.size)
        val seenKeys = HashSet<String>()
        val chapterCache = HashMap<Int, Pair<String, String>?>()

        for (row in rows) {
            val chapterData = chapterCache.getOrPut(row.chapterIndex) {
                chapterTextProvider(row.chapterIndex)
            } ?: continue

            val (title, plainText) = chapterData
            val chunkEnd = minOf(row.charOffset + CHUNK_SIZE_CHARS, plainText.length)
            val safeStart = row.charOffset.coerceIn(0, plainText.length)
            val localSlice = plainText.substring(safeStart, chunkEnd)
            val match = CjkSearchTokenizer.extractSnippet(localSlice, rawQuery)
                ?: CjkSearchTokenizer.extractSnippet(plainText, rawQuery)
                ?: continue

            val absoluteOffset = if (match.charOffset < localSlice.length && localSlice.startsWith(plainText.substring(safeStart, chunkEnd))) {
                safeStart + match.charOffset
            } else {
                match.charOffset
            }
            val dedupKey = "${row.chapterIndex}:$absoluteOffset"
            if (!seenKeys.add(dedupKey)) continue

            hits.add(
                BookSearchHit(
                    bookId = bookId,
                    chapterIndex = row.chapterIndex,
                    chapterTitle = title.ifBlank { row.chapterTitle },
                    charOffset = absoluteOffset,
                    snippet = match.snippet,
                    matchStartInSnippet = match.matchStartInSnippet,
                    matchEndInSnippet = match.matchEndInSnippet,
                ),
            )
            if (hits.size >= limit) break
        }
        hits
    }

    suspend fun clearIndex(bookId: String) = withContext(Dispatchers.IO) {
        ftsDao.deleteByBookId(bookId)
        stateMap[bookId]?.value = IndexingState.Idle
    }

    companion object {
        const val CHUNK_SIZE_CHARS: Int = 2_000
    }
}
