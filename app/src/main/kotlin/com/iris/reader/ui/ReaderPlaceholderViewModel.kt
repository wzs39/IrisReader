package com.iris.reader.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.TextLocator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@HiltViewModel
class ReaderPlaceholderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val bookDao: BookDao,
) : ViewModel() {

    private val bookId: String = checkNotNull(savedStateHandle["bookId"])

    val book: StateFlow<Book?> = bookDao.observeById(bookId)
        .map { it?.toModel() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = null,
        )

    fun simulateReadProgressStep() {
        val current = book.value ?: return
        val nextProgress = (current.progress + 0.1f).coerceAtMost(1.0f)
        val pct = (nextProgress * 100f).roundToInt()
        val locator = when (current.format) {
            BookFormat.PDF -> PdfLocator(
                pageIndex = pct,
                quoteSnippet = "M0 simulated PDF page $pct",
            )
            BookFormat.CBZ, BookFormat.ZIP, BookFormat.IMAGE_FOLDER -> ComicLocator(
                pageIndex = pct,
                pinX = 0.5f,
                pinY = 0.5f,
            )
            else -> TextLocator(
                chapterIndex = (pct / 10).coerceAtLeast(1),
                charOffset = pct * 12,
                quoteSnippet = "M0 simulated reading $pct%",
            )
        }
        viewModelScope.launch {
            bookDao.updateReadingProgress(
                bookId = current.id,
                progress = nextProgress,
                locatorJson = LocatorJson.encode(locator),
                readAt = System.currentTimeMillis(),
                addedMillis = 60_000L,
            )
        }
    }
}
