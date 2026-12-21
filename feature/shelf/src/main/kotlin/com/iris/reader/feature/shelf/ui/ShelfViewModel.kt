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
import com.iris.reader.feature.shelf.ingest.ContentIngestCoordinator
import com.iris.reader.feature.shelf.ingest.LanIngestServer
import com.iris.reader.feature.shelf.ingest.LanServerState
import com.iris.reader.feature.shelf.ingest.TextIngestRequest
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

data class ShelfNotification(
    val message: String,
    val actionLabel: String? = null,
    val openBook: Book? = null,
)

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
    private val contentIngestCoordinator: ContentIngestCoordinator,
) : ViewModel() {

    private val selectedCategory = MutableStateFlow<BookCategory?>(null)
    private val searchQuery = MutableStateFlow("")
    private val isImporting = MutableStateFlow(false)

    private val _notifications = MutableSharedFlow<ShelfNotification>(extraBufferCapacity = 8)
    val notifications: SharedFlow<ShelfNotification> = _notifications.asSharedFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val lanIngestServer = LanIngestServer(
        onIngestText = { payload ->
            val result = contentIngestCoordinator.ingestText(
                TextIngestRequest(
                    content = payload.content,
                    title = payload.title,
                    format = payload.format,
                    slug = payload.slug,
                    tags = payload.tags,
                    author = payload.author,
                    category = payload.category,
                ),
            )
            emitNotification(
                message = "局域网已${if (result.isUpdated) "热更新" else "接收"}：《${result.book.title}》",
                actionLabel = "立即打开",
                openBook = result.book,
            )
            result
        },
        onUploadFile = { fileName, bytes ->
            val result = contentIngestCoordinator.ingestUploadedFile(fileName, bytes)
            emitNotification(
                message = "局域网已${if (result.isUpdated) "更新" else "上传"}：《${result.book.title}》",
                actionLabel = "立即打开",
                openBook = result.book,
            )
            result
        },
    )

    val lanServerState: StateFlow<LanServerState> = lanIngestServer.state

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
                emitNotification(summary.toUserMessage())
            } catch (err: Exception) {
                emitNotification("导入失败：${err.message ?: "未知错误"}")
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
                emitNotification(summary.toUserMessage())
            } catch (err: Exception) {
                emitNotification("扫描目录失败：${err.message ?: "未知错误"}")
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
                    emitNotification("该文件夹中未找到受支持的漫画图片")
                } else {
                    emitNotification("${result.summary.toUserMessage()}（共 ${result.imageCount} 页）")
                }
            } catch (err: Exception) {
                emitNotification("导入图片文件夹失败：${err.message ?: "未知错误"}")
            } finally {
                isImporting.value = false
            }
        }
    }

    fun ingestTextContent(
        content: String,
        title: String? = null,
        subjectHint: String? = null,
        sourceLabel: String = "剪贴板",
    ) {
        if (content.isBlank()) {
            emitNotification("${sourceLabel}内容为空，无法导入")
            return
        }
        viewModelScope.launch {
            isImporting.value = true
            try {
                val result = contentIngestCoordinator.ingestText(
                    TextIngestRequest(
                        content = content,
                        title = title,
                        subjectHint = subjectHint,
                    ),
                )
                val verb = if (result.isUpdated) "热更新" else "导入"
                emitNotification(
                    message = "已从${sourceLabel}${verb}：《${result.book.title}》",
                    actionLabel = "立即打开",
                    openBook = result.book,
                )
            } catch (err: Exception) {
                emitNotification("导入失败：${err.message ?: "未知错误"}")
            } finally {
                isImporting.value = false
            }
        }
    }

    fun notifyMessage(message: String) {
        emitNotification(message)
    }

    fun toggleLanServer(enable: Boolean) {
        if (enable) {
            val started = lanIngestServer.start()
            if (!started) {
                emitNotification("局域网服务启动失败")
            }
        } else {
            lanIngestServer.stop()
        }
    }

    fun refreshLanToken() {
        lanIngestServer.refreshToken()
        emitNotification("已刷新 6 位安全 PIN 码")
    }

    fun updateEmojiTags(book: Book, tags: List<String>) {
        val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(2)
        viewModelScope.launch {
            bookStore.update(book.copy(emojiTags = cleaned))
            emitNotification("已更新贴纸标签")
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            bookStore.deleteById(bookId)
            emitNotification("已从书架移除")
        }
    }

    private fun emitNotification(
        message: String,
        actionLabel: String? = null,
        openBook: Book? = null,
    ) {
        _messages.tryEmit(message)
        _notifications.tryEmit(
            ShelfNotification(
                message = message,
                actionLabel = actionLabel,
                openBook = openBook,
            ),
        )
    }

    override fun onCleared() {
        lanIngestServer.stop()
        super.onCleared()
    }
}
