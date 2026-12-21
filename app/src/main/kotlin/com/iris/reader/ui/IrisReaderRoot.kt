package com.iris.reader.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPasteGo
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.ui.components.FloatingPillBottomBar
import com.iris.reader.core.ui.components.IrisMainTab
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.engine.comic.ui.ComicReaderScreen
import com.iris.reader.engine.comic.ui.ComicReaderViewModel
import com.iris.reader.engine.pdf.ui.PdfReaderScreen
import com.iris.reader.engine.pdf.ui.PdfReaderViewModel
import com.iris.reader.engine.text.ui.TextReaderScreen
import com.iris.reader.engine.text.ui.TextReaderViewModel
import com.iris.reader.feature.ai.AiPlaceholderScreen
import com.iris.reader.feature.notes.ui.NotesHubScreen
import com.iris.reader.feature.notes.ui.NotesHubViewModel
import com.iris.reader.feature.shelf.ui.LanIngestBottomSheetContent
import com.iris.reader.feature.shelf.ui.ShelfScreen
import com.iris.reader.feature.shelf.ui.ShelfViewModel
import com.iris.reader.feature.source.ExplorePlaceholderScreen

data class SharedTextIntent(
    val id: Long,
    val text: String,
    val subject: String? = null,
    val mimeType: String? = null,
)

private object IrisRoutes {
    const val MAIN = "main"
    const val TEXT_READER = "text_reader/{bookId}?locator={locator}"
    const val COMIC_READER = "comic_reader/{bookId}?locator={locator}"
    const val PDF_READER = "pdf_reader/{bookId}?locator={locator}"
    const val READER = "reader/{bookId}"
    const val AI_PREVIEW = "ai_preview"

    fun textReader(bookId: String, locatorJson: String? = null): String {
        val base = "text_reader/${Uri.encode(bookId)}"
        return if (locatorJson.isNullOrBlank()) base else "$base?locator=${Uri.encode(locatorJson)}"
    }

    fun comicReader(bookId: String, locatorJson: String? = null): String {
        val base = "comic_reader/${Uri.encode(bookId)}"
        return if (locatorJson.isNullOrBlank()) base else "$base?locator=${Uri.encode(locatorJson)}"
    }

    fun pdfReader(bookId: String, locatorJson: String? = null): String {
        val base = "pdf_reader/${Uri.encode(bookId)}"
        return if (locatorJson.isNullOrBlank()) base else "$base?locator=${Uri.encode(locatorJson)}"
    }

    fun reader(bookId: String): String = "reader/${Uri.encode(bookId)}"
}

private val SUPPORTED_IMPORT_MIME_TYPES = arrayOf(
    "text/plain",
    "text/markdown",
    "text/html",
    "application/epub+zip",
    "application/pdf",
    "application/zip",
    "application/x-cbz",
    "application/vnd.comicbook+zip",
    "application/octet-stream",
    "*/*",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IrisReaderRoot(
    preferences: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    pendingSharedText: SharedTextIntent? = null,
    onConsumeSharedText: () -> Unit = {},
) {
    val navController = rememberNavController()
    val tokens = LocalIrisTokens.current

    NavHost(
        navController = navController,
        startDestination = IrisRoutes.MAIN,
        modifier = Modifier.fillMaxSize(),
    ) {
        composable(IrisRoutes.MAIN) {
            val shelfViewModel: ShelfViewModel = hiltViewModel()
            val notesViewModel: NotesHubViewModel = hiltViewModel()
            val clipboardManager = LocalClipboardManager.current
            val lanState by shelfViewModel.lanServerState.collectAsStateWithLifecycle()
            var selectedTab by rememberSaveable { mutableStateOf(IrisMainTab.SHELF) }
            var showImportSheet by remember { mutableStateOf(false) }
            var showLanSheet by remember { mutableStateOf(false) }

            val openBookAtLocator: (String, BookFormat, String?) -> Unit = { bookId, format, locatorJson ->
                when (format) {
                    BookFormat.TXT,
                    BookFormat.EPUB,
                    BookFormat.MARKDOWN,
                    BookFormat.HTML,
                    -> navController.navigate(IrisRoutes.textReader(bookId, locatorJson))
                    BookFormat.CBZ,
                    BookFormat.ZIP,
                    BookFormat.IMAGE_FOLDER,
                    -> navController.navigate(IrisRoutes.comicReader(bookId, locatorJson))
                    BookFormat.PDF -> navController.navigate(IrisRoutes.pdfReader(bookId, locatorJson))
                    else -> navController.navigate(IrisRoutes.reader(bookId))
                }
            }

            LaunchedEffect(pendingSharedText?.id) {
                val payload = pendingSharedText ?: return@LaunchedEffect
                selectedTab = IrisMainTab.SHELF
                shelfViewModel.ingestTextContent(
                    content = payload.text,
                    subjectHint = payload.subject,
                    sourceLabel = "系统分享",
                )
                onConsumeSharedText()
            }

            val openDocumentLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri: Uri? ->
                if (uri != null) {
                    selectedTab = IrisMainTab.SHELF
                    shelfViewModel.importSingleFile(uri)
                }
            }

            val openTreeLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { treeUri: Uri? ->
                if (treeUri != null) {
                    selectedTab = IrisMainTab.SHELF
                    shelfViewModel.importFolder(treeUri)
                }
            }

            val openComicFolderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { treeUri: Uri? ->
                if (treeUri != null) {
                    selectedTab = IrisMainTab.SHELF
                    shelfViewModel.importImageFolderAsComic(treeUri)
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                when (selectedTab) {
                    IrisMainTab.SHELF -> ShelfScreen(
                        viewModel = shelfViewModel,
                        onBookClick = { book -> openBookAtLocator(book.id, book.format, null) },
                        onImportSingleFile = { openDocumentLauncher.launch(SUPPORTED_IMPORT_MIME_TYPES) },
                        onImportFolder = { openTreeLauncher.launch(null) },
                    )
                    IrisMainTab.NOTES -> NotesHubScreen(
                        viewModel = notesViewModel,
                        onOpenBookAtLocator = { bookId, format, locatorJson ->
                            openBookAtLocator(bookId, format, locatorJson)
                        },
                    )
                    IrisMainTab.EXPLORE -> ExplorePlaceholderScreen()
                    IrisMainTab.PROFILE -> ProfileScreen(
                        preferences = preferences,
                        preferencesRepository = preferencesRepository,
                        onOpenAiPreview = { navController.navigate(IrisRoutes.AI_PREVIEW) },
                    )
                }

                FloatingPillBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    onAddClick = { showImportSheet = true },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            if (showImportSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showImportSheet = false },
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
                            text = "导入本地书籍",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.textPrimary,
                        )

                        ImportOptionRow(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.UploadFile,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            title = "导入单个本地文件",
                            subtitle = "TXT / EPUB / PDF / CBZ / ZIP / MD / HTML",
                            onClick = {
                                showImportSheet = false
                                openDocumentLauncher.launch(SUPPORTED_IMPORT_MIME_TYPES)
                            },
                        )

                        ImportOptionRow(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            title = "扫描书库目录",
                            subtitle = "持久化目录权限并批量扫描全部电子书文件",
                            onClick = {
                                showImportSheet = false
                                openTreeLauncher.launch(null)
                            },
                        )

                        ImportOptionRow(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            title = "导入图片文件夹为单本漫画",
                            subtitle = "持久化目录权限，自然排序图片并合并为单本漫画",
                            onClick = {
                                showImportSheet = false
                                openComicFolderLauncher.launch(null)
                            },
                        )

                        ImportOptionRow(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPasteGo,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            title = "从剪贴板导入 Markdown / 网页",
                            subtitle = "自动识别 YAML 标题、格式与 slug 热更新",
                            onClick = {
                                showImportSheet = false
                                selectedTab = IrisMainTab.SHELF
                                val clipText = clipboardManager.getText()?.text
                                if (clipText.isNullOrBlank()) {
                                    shelfViewModel.notifyMessage("剪贴板为空，请先复制 Markdown 或 HTML 内容")
                                } else {
                                    shelfViewModel.ingestTextContent(
                                        content = clipText,
                                        sourceLabel = "剪贴板",
                                    )
                                }
                            },
                        )

                        ImportOptionRow(
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            title = "局域网 Wi-Fi 传书 & AI 推送",
                            subtitle = "开启 6 位 PIN 接收台，支持浏览器上传与 curl 推送",
                            onClick = {
                                showImportSheet = false
                                selectedTab = IrisMainTab.SHELF
                                showLanSheet = true
                            },
                        )

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            if (showLanSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showLanSheet = false },
                    containerColor = tokens.card,
                    shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
                ) {
                    LanIngestBottomSheetContent(
                        state = lanState,
                        onToggleServer = shelfViewModel::toggleLanServer,
                        onRefreshToken = shelfViewModel::refreshLanToken,
                        onCopyText = { label, text ->
                            clipboardManager.setText(AnnotatedString(text))
                            shelfViewModel.notifyMessage("已复制$label")
                        },
                    )
                }
            }
        }

        composable(
            route = IrisRoutes.TEXT_READER,
            arguments = listOf(
                navArgument("bookId") { type = NavType.StringType },
                navArgument("locator") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            ),
        ) {
            val viewModel: TextReaderViewModel = hiltViewModel()
            TextReaderScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = IrisRoutes.COMIC_READER,
            arguments = listOf(
                navArgument("bookId") { type = NavType.StringType },
                navArgument("locator") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            ),
        ) {
            val viewModel: ComicReaderViewModel = hiltViewModel()
            ComicReaderScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = IrisRoutes.PDF_READER,
            arguments = listOf(
                navArgument("bookId") { type = NavType.StringType },
                navArgument("locator") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            ),
        ) {
            val viewModel: PdfReaderViewModel = hiltViewModel()
            PdfReaderScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = IrisRoutes.READER,
            arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
        ) {
            val viewModel: ReaderPlaceholderViewModel = hiltViewModel()
            ReaderPlaceholderScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(IrisRoutes.AI_PREVIEW) {
            AiPlaceholderScreen(onBack = { navController.popBackStack() })
        }
    }
}

@Composable
private fun ImportOptionRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClickable(onClick = onClick),
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.background,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            icon()
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }
        }
    }
}
