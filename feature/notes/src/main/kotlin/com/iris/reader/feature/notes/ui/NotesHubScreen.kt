package com.iris.reader.feature.notes.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.Locator
import com.iris.reader.core.model.LocatorJson
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.core.ui.components.AnnotationEditorSheet
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.HighlightColorKey
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import com.iris.reader.feature.notes.export.ExportFileSharer
import com.iris.reader.feature.notes.poster.QuotePosterContent
import com.iris.reader.feature.notes.poster.QuotePosterSheet
import com.iris.reader.feature.notes.stats.HeatmapDayCell
import com.iris.reader.feature.notes.stats.ReadingDashboardStats
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesHubScreen(
    viewModel: NotesHubViewModel,
    onOpenBookAtLocator: (bookId: String, format: BookFormat, locatorJson: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingMarkdownSaveContent by remember { mutableStateOf<String?>(null) }

    val saveMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val content = pendingMarkdownSaveContent
        pendingMarkdownSaveContent = null
        if (uri != null && content != null) {
            scope.launch {
                ExportFileSharer.writeMarkdownToUri(context, uri, content)
                    .onSuccess { viewModel.notifyMessage("Markdown 导出成功") }
                    .onFailure { err -> viewModel.notifyMessage("导出失败：${err.message ?: "未知错误"}") }
            }
        }
    }

    val importDictZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importDictionaryZip(uri)
        }
    }

    val importDictFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.importDictionaryFolder(treeUri)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeStatusMessage()
    }

    MeshGlowBackground(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "笔记与学习",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = "摘录、图钉、生词本与离线词典中心",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = tokens.card,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                                modifier = Modifier.bounceClickable(onClick = viewModel::openResourcesSheet),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Translate,
                                        contentDescription = "词典与离线包",
                                        tint = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "词典包",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = tokens.textPrimary,
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = tokens.card,
                                border = BorderStroke(tokens.borderWidth, tokens.border),
                                modifier = Modifier.bounceClickable(onClick = viewModel::openExportDialog),
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FileDownload,
                                        contentDescription = "导出 Markdown",
                                        tint = tokens.textPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Bento Reading Dashboard
                item(key = "bento_stats") {
                    BentoDashboardSection(stats = state.stats)
                }

                // Segmented Tabs + Search + Filters
                item(key = "filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HubTabPill(
                                label = "摘录笔记 (${state.allNotes.size})",
                                selected = state.selectedTab == NotesHubTab.NOTES,
                                onClick = { viewModel.selectTab(NotesHubTab.NOTES) },
                                modifier = Modifier.weight(1f),
                            )
                            HubTabPill(
                                label = "生词本 (${state.allVocabulary.size})",
                                selected = state.selectedTab == NotesHubTab.VOCABULARY,
                                onClick = { viewModel.selectTab(NotesHubTab.VOCABULARY) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            singleLine = true,
                            shape = CircleShape,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = tokens.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "清空搜索",
                                            tint = tokens.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            },
                            placeholder = {
                                Text(
                                    text = if (state.selectedTab == NotesHubTab.NOTES) {
                                        "搜索摘录、批注或书名…"
                                    } else {
                                        "搜索单词、释义或原句…"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Book filter chips
                        if (state.books.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                item(key = "all_books") {
                                    FilterChipPill(
                                        label = "全部书籍",
                                        selected = state.selectedBookId == null,
                                        onClick = { viewModel.selectBookFilter(null) },
                                    )
                                }
                                items(state.books, key = { it.id }) { book ->
                                    FilterChipPill(
                                        label = book.title,
                                        selected = state.selectedBookId == book.id,
                                        onClick = { viewModel.selectBookFilter(book.id) },
                                    )
                                }
                            }
                        }

                        // Mildliner 5-color dots on Notes tab
                        if (state.selectedTab == NotesHubTab.NOTES) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "色标",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textSecondary,
                                )
                                HighlightColorKey.entries.forEach { keyEnum ->
                                    val selected = state.selectedColorKey.equals(keyEnum.key, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .size(if (selected) 26.dp else 22.dp)
                                            .clip(CircleShape)
                                            .background(tokens.highlightFor(keyEnum))
                                            .border(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) {
                                                    if (isEInkMode) tokens.textPrimary else tokens.accent
                                                } else {
                                                    tokens.border
                                                },
                                                shape = CircleShape,
                                            )
                                            .bounceClickable { viewModel.toggleColorFilter(keyEnum.key) },
                                    )
                                }
                                if (state.selectedColorKey != null) {
                                    Text(
                                        text = "清除",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                        modifier = Modifier
                                            .bounceClickable { viewModel.toggleColorFilter(null) }
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Content list
                when (state.selectedTab) {
                    NotesHubTab.NOTES -> {
                        if (state.filteredNotes.isEmpty()) {
                            item(key = "notes_empty") {
                                EmptyHubState(
                                    message = if (state.allNotes.isEmpty()) {
                                        "在阅读任意小说、漫画或 PDF 时长按文字即可查词与记笔记"
                                    } else {
                                        "没有匹配当前筛选条件的笔记"
                                    },
                                )
                            }
                        } else {
                            items(state.filteredNotes, key = { it.id }) { note ->
                                val book = state.booksById[note.bookId]
                                NoteHubCard(
                                    note = note,
                                    book = book,
                                    onOpenInReader = {
                                        if (book != null) {
                                            onOpenBookAtLocator(
                                                book.id,
                                                book.format,
                                                LocatorJson.encode(note.locator),
                                            )
                                        }
                                    },
                                    onGeneratePoster = { viewModel.openQuotePoster(note) },
                                    onEdit = { viewModel.openEditNote(note) },
                                    onDelete = { viewModel.deleteNote(note.id) },
                                )
                            }
                        }
                    }

                    NotesHubTab.VOCABULARY -> {
                        if (state.filteredVocabulary.isEmpty()) {
                            item(key = "vocab_empty") {
                                EmptyHubState(
                                    message = if (state.allVocabulary.isEmpty()) {
                                        "阅读时点击/长按生词加入生词本，支持一键回跳原句"
                                    } else {
                                        "没有匹配当前筛选条件的生词"
                                    },
                                )
                            }
                        } else {
                            items(state.filteredVocabulary, key = { it.id }) { entry ->
                                val book = state.booksById[entry.bookId]
                                VocabularyHubCard(
                                    entry = entry,
                                    book = book,
                                    onOpenInReader = {
                                        if (book != null) {
                                            onOpenBookAtLocator(
                                                book.id,
                                                book.format,
                                                LocatorJson.encode(entry.locator),
                                            )
                                        }
                                    },
                                    onDelete = { viewModel.deleteVocabulary(entry.id) },
                                )
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    // Annotation editor modal
    state.editingNote?.let { editing ->
        val colorIndex = HighlightColorKey.fromKey(editing.highlightColorKey).ordinal
        AnnotationEditorSheet(
            excerpt = editing.quoteText,
            initialColorIndex = colorIndex,
            initialNoteContent = editing.comment,
            isEditingExisting = true,
            onSave = viewModel::saveEditingNote,
            onDelete = viewModel::deleteEditingNote,
            onDismiss = viewModel::dismissEditNote,
        )
    }

    // Quote poster sheet
    state.posterNote?.let { posterNote ->
        val book = state.booksById[posterNote.bookId]
        val content = remember(posterNote, book) {
            QuotePosterContent(
                quoteText = posterNote.quoteText,
                commentText = posterNote.comment,
                bookTitle = book?.title ?: "IrisReader 书摘",
                bookAuthor = book?.author.orEmpty(),
                locatorLabel = formatShortLocator(posterNote.locator),
                highlightColorKey = posterNote.highlightColorKey,
            )
        }
        QuotePosterSheet(
            baseContent = content,
            onDismiss = viewModel::dismissQuotePoster,
            onFeedback = { msg -> viewModel.notifyMessage(msg) },
        )
    }

    // Study resources sheet (StarDict + ML Kit language packs)
    if (state.showResourcesSheet) {
        StudyResourcesSheet(
            dictionaries = state.dictionaries,
            isImportingDictionary = state.isImportingDictionary,
            languagePacks = state.languagePacks,
            isLoadingLanguagePacks = state.isLoadingLanguagePacks,
            downloadingLangCodes = state.downloadingLangCodes,
            preferences = state.preferences,
            onImportDictionaryZip = {
                importDictZipLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            onImportDictionaryFolder = { importDictFolderLauncher.launch(null) },
            onToggleDictionaryEnabled = viewModel::toggleDictionaryEnabled,
            onMoveDictionaryUp = viewModel::moveDictionaryUp,
            onMoveDictionaryDown = viewModel::moveDictionaryDown,
            onDeleteDictionary = viewModel::deleteDictionary,
            onRefreshLanguagePacks = viewModel::refreshLanguagePacks,
            onDownloadLanguagePack = viewModel::downloadLanguagePack,
            onDeleteLanguagePack = viewModel::deleteLanguagePack,
            onSelectTargetLanguage = viewModel::setTranslationTargetLanguage,
            onToggleAutoTranslate = viewModel::setAutoTranslateOnLookupMiss,
            onSelectOcrScript = viewModel::setOcrScript,
            onDismiss = viewModel::dismissResourcesSheet,
        )
    }

    // Markdown Export sheet
    if (state.showExportDialog) {
        val selectedBook = state.selectedBookId?.let { state.booksById[it] }
        MarkdownExportSheet(
            selectedBook = selectedBook,
            onSaveBook = { bookId ->
                val (fileName, md) = viewModel.buildMarkdownExport(bookId)
                viewModel.dismissExportDialog()
                pendingMarkdownSaveContent = md
                saveMarkdownLauncher.launch(fileName)
            },
            onShareBook = { bookId ->
                val (fileName, md) = viewModel.buildMarkdownExport(bookId)
                viewModel.dismissExportDialog()
                scope.launch {
                    ExportFileSharer.writeShareableMarkdown(context, fileName, md)
                        .onSuccess { uri ->
                            runCatching {
                                ExportFileSharer.launchShareIntent(
                                    context = context,
                                    uri = uri,
                                    mimeType = "text/markdown",
                                    chooserTitle = "分享 Markdown 笔记",
                                )
                            }.onFailure { err ->
                                viewModel.notifyMessage("拉起分享失败：${err.message ?: "未知错误"}")
                            }
                        }
                        .onFailure { err ->
                            viewModel.notifyMessage("生成导出文件失败：${err.message ?: "未知错误"}")
                        }
                }
            },
            onDismiss = viewModel::dismissExportDialog,
        )
    }
}

@Composable
private fun BentoDashboardSection(stats: ReadingDashboardStats) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val shadow = if (isEInkMode) 0.dp else 2.dp

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Row 1: Weekly duration large card + stacked notes/vocab cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier
                    .weight(1.35f)
                    .height(148.dp),
                shape = RoundedCornerShape(tokens.radii.card),
                color = tokens.card,
                border = BorderStroke(tokens.borderWidth, tokens.border),
                shadowElevation = shadow,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "本周阅读",
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.textSecondary,
                        )
                        Surface(
                            shape = CircleShape,
                            color = if (isEInkMode) tokens.background else tokens.accentSoft,
                            border = if (isEInkMode) BorderStroke(1.dp, tokens.border) else null,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = "连续 ${stats.currentStreakDays} 天",
                                    style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                )
                            }
                        }
                    }

                    val hours = stats.weeklyReadingMinutes / 60
                    val mins = stats.weeklyReadingMinutes % 60
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (hours > 0) {
                            Text(
                                text = "$hours",
                                style = MaterialTheme.typography.displaySmall.tabularNumbers().copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = "h",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textSecondary,
                                modifier = Modifier.padding(bottom = 5.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = "$mins",
                            style = MaterialTheme.typography.displaySmall.tabularNumbers().copy(
                                fontWeight = FontWeight.Bold,
                            ),
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = "min",
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textSecondary,
                            modifier = Modifier.padding(bottom = 5.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(148.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SmallMetricCard(
                    label = "累计批注",
                    value = stats.totalNotesCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                SmallMetricCard(
                    label = "累计生词",
                    value = stats.totalVocabularyCount.toString(),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Category ratio card
        val novelMins = stats.categoryMinutes[BookCategory.NOVEL] ?: 0
        val comicMins = stats.categoryMinutes[BookCategory.COMIC] ?: 0
        val textbookMins = stats.categoryMinutes[BookCategory.TEXTBOOK] ?: 0
        val totalMins = (novelMins + comicMins + textbookMins).coerceAtLeast(1)
        val novelColor = if (isEInkMode) Color(0xFF18191C) else Color(0xFF3B82F6)
        val comicColor = if (isEInkMode) Color(0xFF6B7280) else Color(0xFFF59E0B)
        val textbookColor = if (isEInkMode) Color(0xFFBDC3C7) else Color(0xFF10B981)

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(tokens.radii.card),
            color = tokens.card,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = shadow,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "阅读类别占比",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textPrimary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(tokens.background),
                ) {
                    if (novelMins == 0 && comicMins == 0 && textbookMins == 0) {
                        Box(modifier = Modifier.fillMaxSize())
                    } else {
                        if (novelMins > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(novelMins.toFloat() / totalMins)
                                    .fillMaxHeight()
                                    .background(novelColor),
                            )
                        }
                        if (comicMins > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(comicMins.toFloat() / totalMins)
                                    .fillMaxHeight()
                                    .background(comicColor),
                            )
                        }
                        if (textbookMins > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(textbookMins.toFloat() / totalMins)
                                    .fillMaxHeight()
                                    .background(textbookColor),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    CategoryLegendItem(color = novelColor, label = "小说", minutes = novelMins)
                    CategoryLegendItem(color = comicColor, label = "漫画", minutes = comicMins)
                    CategoryLegendItem(color = textbookColor, label = "教材", minutes = textbookMins)
                }
            }
        }

        // 90-day reading heatmap card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(tokens.radii.card),
            color = tokens.card,
            border = BorderStroke(tokens.borderWidth, tokens.border),
            shadowElevation = shadow,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "近 90 天阅读热力图",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = "少 · · · 多",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textSecondary,
                    )
                }
                ReadingHeatmapGrid(cells = stats.heatmapDays)
            }
        }
    }
}

@Composable
private fun SmallMetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (isEInkMode) 0.dp else 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tokens.textSecondary,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.tabularNumbers().copy(fontWeight = FontWeight.Bold),
                color = tokens.textPrimary,
            )
        }
    }
}

@Composable
private fun CategoryLegendItem(color: Color, label: String, minutes: Int) {
    val tokens = LocalIrisTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = "$label ${minutes}m",
            style = MaterialTheme.typography.labelSmall.tabularNumbers(),
            color = tokens.textSecondary,
        )
    }
}

@Composable
private fun ReadingHeatmapGrid(cells: List<HeatmapDayCell>) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val columns = remember(cells) {
        // 90 cells arranged into ~13 columns of 7 rows (weekly cadence)
        cells.chunked(7)
    }
    if (columns.isEmpty()) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        columns.forEach { week ->
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (rowIdx in 0 until 7) {
                    val cell = week.getOrNull(rowIdx)
                    val level = cell?.level ?: -1
                    val cellColor = if (level < 0) {
                        Color.Transparent
                    } else if (isEInkMode) {
                        when (level) {
                            0 -> Color.White
                            1 -> Color(0xFFD1D5DB)
                            2 -> Color(0xFF9CA3AF)
                            3 -> Color(0xFF4B5563)
                            else -> Color(0xFF18191C)
                        }
                    } else {
                        when (level) {
                            0 -> tokens.background
                            1 -> tokens.accent.copy(alpha = 0.24f)
                            2 -> tokens.accent.copy(alpha = 0.46f)
                            3 -> tokens.accent.copy(alpha = 0.72f)
                            else -> tokens.accent
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(13.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(cellColor)
                            .then(
                                if (isEInkMode && level >= 0) {
                                    Modifier.border(0.5.dp, tokens.border, RoundedCornerShape(3.dp))
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun HubTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    Surface(
        modifier = modifier.bounceClickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) {
            if (isEInkMode) tokens.textPrimary else tokens.accent
        } else {
            tokens.card
        },
        border = BorderStroke(tokens.borderWidth, if (selected) Color.Transparent else tokens.border),
    ) {
        Box(
            modifier = Modifier.padding(vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.tabularNumbers().copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) {
                    if (isEInkMode) Color.White else tokens.onAccent
                } else {
                    tokens.textPrimary
                },
            )
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    Surface(
        shape = CircleShape,
        color = if (selected) tokens.accentSoft else tokens.card,
        border = BorderStroke(
            width = if (selected) 1.5.dp else tokens.borderWidth,
            color = if (selected) (if (isEInkMode) tokens.textPrimary else tokens.accent) else tokens.border,
        ),
        modifier = Modifier.bounceClickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun NoteHubCard(
    note: NoteAnnotation,
    book: Book?,
    onOpenInReader: () -> Unit,
    onGeneratePoster: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val stripColor = if (isEInkMode) tokens.textPrimary else tokens.highlightFor(note.highlightColorKey)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClickable(onClick = onOpenInReader),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (isEInkMode) 0.dp else 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = tokens.textSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = book?.title ?: "未知书籍",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(tokens.radii.tag),
                    color = tokens.background,
                ) {
                    Text(
                        text = formatShortLocator(note.locator),
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(if (note.quoteText.length > 60) 56.dp else 36.dp)
                        .clip(CircleShape)
                        .background(stripColor),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = note.quoteText.ifBlank { "（无摘录原文）" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textPrimary,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (note.comment.isNotBlank()) {
                        Text(
                            text = note.comment,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActionIconPill(
                    icon = Icons.Rounded.Image,
                    label = "书摘海报",
                    onClick = onGeneratePoster,
                )
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "编辑批注",
                        tint = tokens.textSecondary,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除批注",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VocabularyHubCard(
    entry: VocabularyEntry,
    book: Book?,
    onOpenInReader: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (isEInkMode) 0.dp else 2.dp,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = entry.word,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                    )
                    if (entry.phonetic.isNotBlank()) {
                        Text(
                            text = entry.phonetic,
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除生词",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            if (entry.briefDefinition.isNotBlank()) {
                Text(
                    text = entry.briefDefinition,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (entry.contextSentence.isNotBlank()) {
                Text(
                    text = "“${entry.contextSentence}”",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = CircleShape,
                color = tokens.background,
                modifier = Modifier.bounceClickable(onClick = onOpenInReader),
            ) {
                Text(
                    text = "${book?.title ?: "来源书籍"} · ${formatShortLocator(entry.locator)}",
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Surface(
        shape = CircleShape,
        color = tokens.background,
        modifier = Modifier.bounceClickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tokens.textPrimary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = tokens.textPrimary,
            )
        }
    }
}

@Composable
private fun EmptyHubState(message: String) {
    val tokens = LocalIrisTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 40.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarkdownExportSheet(
    selectedBook: Book?,
    onSaveBook: (bookId: String?) -> Unit,
    onShareBook: (bookId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "导出 Markdown 笔记",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.textPrimary,
            )

            if (selectedBook != null) {
                Surface(
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.background,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "当前筛选书籍：《${selectedBook.title}》",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onSaveBook(selectedBook.id) },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("保存文件")
                            }
                            Button(
                                onClick = { onShareBook(selectedBook.id) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                    contentColor = if (isEInkMode) Color.White else tokens.onAccent,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("系统分享")
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(tokens.radii.card),
                color = tokens.background,
                border = BorderStroke(tokens.borderWidth, tokens.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "全部书籍笔记与生词汇总",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { onSaveBook(null) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("保存文件")
                        }
                        Button(
                            onClick = { onShareBook(null) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                contentColor = if (isEInkMode) Color.White else tokens.onAccent,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("系统分享")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

private fun formatShortLocator(locator: Locator): String = when (locator) {
    is TextLocator -> "第 ${locator.chapterIndex + 1} 章"
    is PdfLocator -> if (locator.normW > 0f && locator.normH > 0f) {
        "第 ${locator.pageIndex + 1} 页 · 便签"
    } else {
        "第 ${locator.pageIndex + 1} 页"
    }
    is ComicLocator -> "第 ${locator.pageIndex + 1} 页 · 图钉"
}
