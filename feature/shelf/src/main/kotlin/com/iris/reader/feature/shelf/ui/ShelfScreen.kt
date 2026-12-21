package com.iris.reader.feature.shelf.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.ShelfViewMode
import com.iris.reader.core.ui.components.BookCoverCard
import com.iris.reader.core.ui.components.EditorialCoverGenerator
import com.iris.reader.core.ui.components.GlassHudSurface
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import kotlin.math.roundToInt

private val PRESET_EMOJI_STICKERS = listOf(
    "🔥" to "🔥 追更",
    "💀" to "💀 期末救命",
    "📌" to "📌 二刷中",
    "🎨" to "🎨 神作",
    "✨" to "✨ 宝藏",
    "📚" to "📚 必读",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(
    viewModel: ShelfViewModel,
    onBookClick: (Book) -> Unit,
    onImportSingleFile: () -> Unit,
    onImportFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchExpanded by remember { mutableStateOf(false) }
    var managingBook by remember { mutableStateOf<Book?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.notifications.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                duration = if (event.openBook != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed && event.openBook != null) {
                onBookClick(event.openBook)
            }
        }
    }

    MeshGlowBackground(
        dominantColorHexString = state.heroBook?.dominantColorHex,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "IrisReader",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = if (state.allBooks.isEmpty()) "本地纯空壳 · 全格式阅读空间" else "共 ${state.allBooks.size} 本藏书",
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = tokens.textSecondary,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassHudSurface(
                        modifier = Modifier
                            .size(40.dp)
                            .bounceClickable {
                                searchExpanded = !searchExpanded
                                if (!searchExpanded) viewModel.updateSearchQuery("")
                            },
                        shape = CircleShape,
                        shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = "搜索书架",
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    GlassHudSurface(
                        modifier = Modifier
                            .size(40.dp)
                            .bounceClickable { viewModel.toggleViewMode() },
                        shape = CircleShape,
                        shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.viewMode == ShelfViewMode.GRID) {
                                    Icons.Rounded.ViewAgenda
                                } else {
                                    Icons.Rounded.GridView
                                },
                                contentDescription = "切换视图",
                                tint = tokens.textPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = state.isImporting) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    color = tokens.accent,
                    trackColor = tokens.accentSoft,
                )
            }

            AnimatedVisibility(visible = searchExpanded) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    singleLine = true,
                    placeholder = { Text("按书名、作者或贴纸筛选…") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = tokens.textSecondary,
                        )
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空",
                                modifier = Modifier.bounceClickable { viewModel.updateSearchQuery("") },
                                tint = tokens.textSecondary,
                            )
                        }
                    },
                    shape = RoundedCornerShape(tokens.radii.card),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            if (state.allBooks.isEmpty()) {
                EmptyShelfState(
                    onImportSingleFile = onImportSingleFile,
                    onImportFolder = onImportFolder,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 96.dp),
                )
            } else {
                // Category filter capsules
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryChip(
                        label = "全部",
                        selected = state.selectedCategory == null,
                        onClick = { viewModel.selectCategory(null) },
                    )
                    CategoryChip(
                        label = "小说",
                        selected = state.selectedCategory == BookCategory.NOVEL,
                        onClick = { viewModel.selectCategory(BookCategory.NOVEL) },
                    )
                    CategoryChip(
                        label = "漫画",
                        selected = state.selectedCategory == BookCategory.COMIC,
                        onClick = { viewModel.selectCategory(BookCategory.COMIC) },
                    )
                    CategoryChip(
                        label = "教材",
                        selected = state.selectedCategory == BookCategory.TEXTBOOK,
                        onClick = { viewModel.selectCategory(BookCategory.TEXTBOOK) },
                    )
                }

                val showHero = state.heroBook != null && state.selectedCategory == null && state.searchQuery.isBlank()
                val columns = if (state.viewMode == ShelfViewMode.GRID) {
                    GridCells.Adaptive(minSize = 148.dp)
                } else {
                    GridCells.Fixed(1)
                }

                LazyVerticalGrid(
                    columns = columns,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (showHero) {
                        val hero = state.heroBook!!
                        item(span = { GridItemSpan(maxLineSpan) }, key = "hero_${hero.id}") {
                            HeroReadingCard(
                                book = hero,
                                onContinue = { onBookClick(hero) },
                                onManage = { managingBook = hero },
                            )
                        }
                    }

                    if (state.visibleBooks.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "empty_filter") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "当前筛选条件下没有匹配书籍",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = tokens.textSecondary,
                                )
                            }
                        }
                    } else {
                        items(
                            items = state.visibleBooks,
                            key = { it.id },
                        ) { book ->
                            if (state.viewMode == ShelfViewMode.GRID) {
                                ShelfBookGridItem(
                                    book = book,
                                    onClick = { onBookClick(book) },
                                    onManage = { managingBook = book },
                                )
                            } else {
                                ShelfBookListItem(
                                    book = book,
                                    onClick = { onBookClick(book) },
                                    onManage = { managingBook = book },
                                )
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp, start = 16.dp, end = 16.dp),
        )
    }

    managingBook?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { managingBook = null },
            containerColor = tokens.card,
            shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
        ) {
            BookManageSheetContent(
                book = target,
                onSaveTags = { tags ->
                    viewModel.updateEmojiTags(target, tags)
                    managingBook = null
                },
                onDelete = {
                    viewModel.deleteBook(target.id)
                    managingBook = null
                },
            )
        }
    }
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Surface(
        modifier = Modifier.bounceClickable(onClick = onClick),
        shape = CircleShape,
        color = when {
            selected && tokens.isEInkMode -> tokens.textPrimary
            selected -> tokens.accent
            else -> tokens.card
        },
        border = BorderStroke(
            width = tokens.borderWidth,
            color = if (selected) Color.Transparent else tokens.border,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = when {
                selected && tokens.isEInkMode -> Color.White
                selected -> tokens.onAccent
                else -> tokens.textSecondary
            },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun HeroReadingCard(
    book: Book,
    onContinue: () -> Unit,
    onManage: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val percent = (book.progress.coerceIn(0f, 1f) * 100f).roundToInt()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClickable(onClick = onContinue),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (tokens.isEInkMode) 0.dp else 4.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCoverCard(
                title = book.title,
                author = book.author,
                format = book.format,
                fileFingerprint = book.fileFingerprint,
                coverPath = book.coverPath,
                emojiTags = book.emojiTags,
                modifier = Modifier.width(86.dp),
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = RoundedCornerShape(tokens.radii.tag),
                        color = tokens.accentSoft,
                    ) {
                        Text(
                            text = "正在追 · ${EditorialCoverGenerator.formatBadgeLabel(book.format)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "管理书籍",
                        tint = tokens.textSecondary,
                        modifier = Modifier
                            .size(22.dp)
                            .bounceClickable(onClick = onManage),
                    )
                }

                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = book.author.ifBlank { "本地藏书" },
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = tokens.background,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                    ) {
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(fontWeight = FontWeight.Bold),
                            color = tokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    Button(
                        onClick = onContinue,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                            contentColor = if (tokens.isEInkMode) Color.White else tokens.onAccent,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "继续阅读",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfBookGridItem(
    book: Book,
    onClick: () -> Unit,
    onManage: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val percent = (book.progress.coerceIn(0f, 1f) * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.radii.cover))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onManage,
            ),
    ) {
        BookCoverCard(
            title = book.title,
            author = book.author,
            format = book.format,
            fileFingerprint = book.fileFingerprint,
            coverPath = book.coverPath,
            emojiTags = book.emojiTags,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall,
                color = tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                color = tokens.textSecondary,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfBookListItem(
    book: Book,
    onClick: () -> Unit,
    onManage: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val percent = (book.progress.coerceIn(0f, 1f) * 100f).roundToInt()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onManage,
            ),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (tokens.isEInkMode) 0.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BookCoverCard(
                title = book.title,
                author = book.author,
                format = book.format,
                fileFingerprint = book.fileFingerprint,
                coverPath = book.coverPath,
                emojiTags = book.emojiTags,
                modifier = Modifier.width(54.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${EditorialCoverGenerator.formatBadgeLabel(book.format)} · ${book.author.ifBlank { "未知作者" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                color = tokens.textPrimary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.MoreHoriz,
                contentDescription = "管理书籍",
                tint = tokens.textSecondary,
                modifier = Modifier
                    .size(24.dp)
                    .bounceClickable(onClick = onManage),
            )
        }
    }
}

@Composable
private fun EmptyShelfState(
    onImportSingleFile: () -> Unit,
    onImportFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(tokens.accentSoft, RoundedCornerShape(tokens.radii.card)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoStories,
                contentDescription = null,
                tint = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                modifier = Modifier.size(36.dp),
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "书架还是空的",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "支持 TXT、EPUB、PDF、CBZ、ZIP、MD 本地导入；\n文件仅保存在你的设备中，零云端依赖。",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onImportSingleFile,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                contentColor = if (tokens.isEInkMode) Color.White else tokens.onAccent,
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.UploadFile,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("导入本地文件")
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onImportFolder,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(tokens.borderWidth, tokens.border),
        ) {
            Icon(
                imageVector = Icons.Rounded.CreateNewFolder,
                contentDescription = null,
                tint = tokens.textPrimary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("授权电子书文件夹", color = tokens.textPrimary)
        }
    }
}

@Composable
private fun BookManageSheetContent(
    book: Book,
    onSaveTags: (List<String>) -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val selectedTags = remember(book.id) {
        mutableStateListOf<String>().apply { addAll(book.emojiTags.take(2)) }
    }
    var customEmoji by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = book.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "Emoji 贴纸标签（最多显示 2 枚）",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textSecondary,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PRESET_EMOJI_STICKERS.forEach { (emoji, label) ->
                val isSelected = selectedTags.contains(emoji)
                Surface(
                    modifier = Modifier.bounceClickable {
                        if (isSelected) {
                            selectedTags.remove(emoji)
                        } else if (selectedTags.size < 2) {
                            selectedTags.add(emoji)
                        } else {
                            selectedTags[0] = selectedTags[1]
                            selectedTags[1] = emoji
                        }
                    },
                    shape = CircleShape,
                    color = if (isSelected) tokens.accentSoft else tokens.background,
                    border = BorderStroke(
                        width = tokens.borderWidth,
                        color = if (isSelected) tokens.accent else tokens.border,
                    ),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = customEmoji,
                onValueChange = { customEmoji = it.take(4) },
                placeholder = { Text("自定义贴纸，如 🌙") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    val trimmed = customEmoji.trim()
                    if (trimmed.isNotEmpty() && !selectedTags.contains(trimmed)) {
                        if (selectedTags.size < 2) {
                            selectedTags.add(trimmed)
                        } else {
                            selectedTags[0] = selectedTags[1]
                            selectedTags[1] = trimmed
                        }
                        customEmoji = ""
                    }
                },
            ) {
                Text("添加")
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = Color(0xFFE11D48),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("从书架移除", color = Color(0xFFE11D48))
            }
            Button(
                onClick = { onSaveTags(selectedTags.toList()) },
                shape = CircleShape,
            ) {
                Text("保存贴纸")
            }
        }
    }
}
