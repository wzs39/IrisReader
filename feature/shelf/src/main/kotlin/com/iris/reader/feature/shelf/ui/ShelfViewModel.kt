package com.iris.reader.feature.shelf.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.ShelfViewMode
import com.iris.reader.feature.shelf.data.SafBookImporter
import com.iris.reader.feature.shelf.data.ShelfBookStore
import com.iris.reader.feature.shelf.domain.ShelfFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ShelfUiState(
    val allBooks: List<Book> = emptyList(),
    val visibleBooks: List<Book> = emptyList(),
    val heroBook: Book? = null,
    val selectedCategory: BookCategory? = null,
    val searchQuery: String = "",
    val viewMode: ShelfViewMode = ShelfViewMode.GRID,
    val isImporting: Boolean = false,
)

@HiltViewModel
class ShelfViewModel @Inject constructor(
    private val bookStore: ShelfBookStore,
    private val preferencesRepository: UserPreferencesRepository,
    private val safBookImporter: SafBookImporter,
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<BookCategory?>(null)
    private val searchQuery = MutableStateFlow("")
    private val isImporting = MutableStateFlow(false)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val uiState: StateFlow<ShelfUiState> = combine(
        bookStore.observeAll(),
        preferencesRepository.preferences,
        selectedCategory,
        searchQuery,
        isImporting,
    ) { books, prefs, category, query, importing ->
        val filtered = ShelfFilter.filterBooks(books, category, query)
        ShelfUiState(
            allBooks = books,
            visibleBooks = filtered,
            heroBook = ShelfFilter.pickHeroBook(books),
            selectedCategory = category,
            searchQuery = query,
            viewMode = prefs.shelfViewMode,
            isImporting = importing,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ShelfUiState(),
    )

    fun selectCategory(category: BookCategory?) {
        selectedCategory.value = category
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun toggleViewMode() {
        val next = if (uiState.value.viewMode == ShelfViewMode.GRID) {
            ShelfViewMode.LIST
        } else {
            ShelfViewMode.GRID
        }
        viewModelScope.launch {
            preferencesRepository.setShelfViewMode(next)
        }
    }

    fun importSingleFile(uri: Uri) {
        if (isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            try {
                val summary = safBookImporter.importSingleDocument(uri)
                _messages.tryEmit(summary.toUserMessage())
            } catch (err: Exception) {
                _messages.tryEmit("导入失败：${err.message ?: "未知错误"}")
            } finally {
                isImporting.value = false
            }
        }
    }

    fun importFolder(treeUri: Uri) {
        if (isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            try {
                val summary = safBookImporter.importDocumentTree(treeUri)
                _messages.tryEmit(summary.toUserMessage())
            } catch (err: Exception) {
                _messages.tryEmit("扫描目录失败：${err.message ?: "未知错误"}")
            } finally {
                isImporting.value = false
            }
        }
    }

    fun importImageFolderAsComic(treeUri: Uri) {
        if (isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            try {
                val result = safBookImporter.importImageFolderAsComic(treeUri)
                if (result.imageCount <= 0) {
                    _messages.tryEmit("该文件夹中未找到受支持的漫画图片")
                } else {
                    _messages.tryEmit("${result.summary.toUserMessage()}（共 ${result.imageCount} 页）")
                }
            } catch (err: Exception) {
                _messages.tryEmit("导入图片文件夹失败：${err.message ?: "未知错误"}")
            } finally {
                isImporting.value = false
            }
        }
    }

    fun updateEmojiTags(book: Book, tags: List<String>) {
        val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(2)
        viewModelScope.launch {
            bookStore.update(book.copy(emojiTags = cleaned))
            _messages.tryEmit("已更新贴纸标签")
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            bookStore.deleteById(bookId)
            _messages.tryEmit("已从书架移除")
        }
    }
}
