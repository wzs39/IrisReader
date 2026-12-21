package com.iris.reader.engine.text.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.ui.components.AnnotationEditorSheet
import com.iris.reader.core.ui.components.GlassHudSurface
import com.iris.reader.core.ui.components.WordLookupBubble
import com.iris.reader.core.ui.reader.LocalVolumeKeyRegistrar
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.reader.ReaderSystemEffect
import com.iris.reader.core.ui.reader.findActivity
import com.iris.reader.core.ui.reader.handleVolumeKeyEvent
import com.iris.reader.core.ui.reader.volumeKeyPageTurn
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.core.ui.theme.IrisMotionSpec
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import com.iris.reader.engine.text.repository.ChapterRenderContent
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextReaderScreen(
    viewModel: TextReaderViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val studyState by viewModel.studyState.collectAsStateWithLifecycle()
    val clipboardManager = LocalClipboardManager.current
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val systemDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val activity = remember(context) { findActivity(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val registerVolumeHandler = LocalVolumeKeyRegistrar.current

    val pickFontLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val name = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull() ?: "custom_font.ttf"
            viewModel.importFont(uri, name)
        }
    }

    // Sync system dark mode into ViewModel for auto night canvas
    LaunchedEffect(systemDark) {
        viewModel.updateSystemDark(systemDark)
    }

    // Immersive system bars management
    LaunchedEffect(activity, state.hudVisible) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (state.hudVisible) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(activity) {
        onDispose {
            val window = activity?.window ?: return@onDispose
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Lifecycle progress & session persistence
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onResumeSession()
                Lifecycle.Event.ON_STOP -> viewModel.flushProgressAndSession()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Volume key page turning registration
    DisposableEffect(state.effectiveSettings.volumeKeyPageTurn, registerVolumeHandler) {
        val handler: (android.view.KeyEvent) -> Boolean = { keyEvent ->
            handleVolumeKeyEvent(
                keyCode = keyEvent.keyCode,
                action = keyEvent.action,
                enabled = state.effectiveSettings.volumeKeyPageTurn,
                onPrevious = { viewModel.requestPageTurn(PageTurnDirection.PREVIOUS) },
                onNext = { viewModel.requestPageTurn(PageTurnDirection.NEXT) },
            )
        }
        registerVolumeHandler(handler)
        onDispose {
            registerVolumeHandler(null)
        }
    }

    // Keep screen on, orientation lock, and window brightness
    ReaderSystemEffect(
        keepScreenOn = state.effectiveSettings.keepScreenOn,
        orientationLock = state.effectiveSettings.screenOrientationLock,
        brightnessOverride = state.brightnessOverride,
    )

    // Snackbar feedback
    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissStatusMessage()
    }
    LaunchedEffect(studyState.toastMessage) {
        val msg = studyState.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.studyCoordinator.consumeToast()
    }

    // Lightweight clock for bottom status line
    var clockText by remember { mutableStateOf(formatClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatClock()
            delay(30_000L)
        }
    }

    val canvasPalette = IrisColorTokens.canvasPalette(state.effectiveCanvasTheme)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasPalette.background)
            .displayCutoutPadding()
            .volumeKeyPageTurn(
                enabled = state.effectiveSettings.volumeKeyPageTurn,
                onPrevious = { viewModel.requestPageTurn(PageTurnDirection.PREVIOUS) },
                onNext = { viewModel.requestPageTurn(PageTurnDirection.NEXT) },
            ),
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = tokens.accent)
                }
            }

            state.errorMessage != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = canvasPalette.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    GlassHudSurface(
                        modifier = Modifier.bounceClickable(onClick = onBack),
                        shape = CircleShape,
                    ) {
                        Text(
                            text = "返回书架",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            else -> {
                when (val content = state.chapterContent) {
                    is ChapterRenderContent.Txt -> {
                        val chapterNotes = remember(studyState.bookNotes, content.chapterIndex) {
                            studyState.bookNotes.filter {
                                (it.locator as? TextLocator)?.chapterIndex == content.chapterIndex
                            }
                        }
                        TxtReaderCanvas(
                            bookId = state.book?.id.orEmpty(),
                            chapterIndex = content.chapterIndex,
                            chapterTitle = content.title,
                            paragraphs = content.paragraphs,
                            initialCharOffset = state.currentCharOffset,
                            startAtLastPage = state.startAtLastPage,
                            canvasTheme = state.effectiveCanvasTheme,
                            fontSizeSp = state.preferences.fontSizeSp,
                            lineHeightMultiplier = state.preferences.lineHeightMultiplier,
                            paragraphSpacingEm = state.preferences.paragraphSpacingEm,
                            firstLineIndentEm = state.preferences.firstLineIndentEm,
                            horizontalMarginDp = state.preferences.horizontalMarginDp,
                            justifyText = state.preferences.justifyText,
                            pageTurnMode = state.preferences.pageTurnMode,
                            customFontPath = state.preferences.customFontPath,
                            currentBrightness = state.brightnessOverride ?: 0.5f,
                            pageTurnCommands = viewModel.pageTurnCommands,
                            onProgressChanged = viewModel::onProgressChanged,
                            onCenterTap = viewModel::toggleHud,
                            onPreviousChapter = { goLast -> viewModel.previousChapter(goLast) },
                            onNextChapter = { viewModel.nextChapter() },
                            onBrightnessChange = { viewModel.setBrightnessOverride(it) },
                            onWordTap = { event, _ -> viewModel.onWordTapped(event) },
                            singleTapWordLookup = state.singleTapWordLookup,
                            chapterNotes = chapterNotes,
                            onAnnotationTapped = viewModel.studyCoordinator::openEditAnnotation,
                        )
                    }

                    is ChapterRenderContent.Epub -> {
                        val customFontFileName = state.preferences.customFontPath
                            ?.substringAfterLast('/')
                            ?.substringAfterLast('\\')
                        val chapterNotes = remember(studyState.bookNotes, content.chapterIndex) {
                            studyState.bookNotes.filter {
                                (it.locator as? TextLocator)?.chapterIndex == content.chapterIndex
                            }
                        }
                        EpubSandboxWebView(
                            bookId = state.book?.id.orEmpty(),
                            spineIndex = content.chapterIndex,
                            sanitizedHtml = content.sanitizedHtml,
                            baseResourcePath = content.baseResourcePath,
                            initialCharOffset = state.currentCharOffset,
                            initialFragment = state.pendingFragment,
                            pageTurnMode = state.preferences.pageTurnMode,
                            customFontFileName = customFontFileName,
                            pageTurnCommands = viewModel.pageTurnCommands,
                            resolveBookResource = viewModel::resolveBookResourceBlocking,
                            resolveFontFile = viewModel::resolveFontFile,
                            resolveInternalChapterIndex = viewModel::resolveInternalChapterIndex,
                            onProgressChanged = { ratio, offset, snippet ->
                                viewModel.onProgressChanged(offset, ratio, snippet)
                            },
                            onCenterTap = viewModel::toggleHud,
                            onPreviousChapter = { viewModel.previousChapter(goToLastPage = true) },
                            onNextChapter = { viewModel.nextChapter() },
                            onInternalLinkJump = viewModel::jumpFromInternalLink,
                            onWordTap = { event, _ -> viewModel.onWordTapped(event) },
                            singleTapWordLookup = state.singleTapWordLookup,
                            allowInteractiveControls = content.allowInteractiveControls,
                            forceSmoothScroll = content.forceSmoothScroll,
                            allowExternalHttpsOnce = state.allowExternalHttpsOnce,
                            fragmentJumpNonce = state.fragmentJumpNonce,
                            chapterNotes = chapterNotes,
                            isDarkCanvas = canvasPalette.isDark,
                            onAnnotationTapped = viewModel::openAnnotationById,
                        )
                    }

                    null -> Unit
                }

                // Minimal low-contrast bottom status line (10sp, tnum)
                if (!state.hudVisible) {
                    val percent = (state.overallProgress.coerceIn(0f, 1f) * 100f).roundToInt()
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = state.currentChapterTitle,
                            fontSize = 10.sp,
                            color = canvasPalette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "$percent% · $clockText",
                            style = MaterialTheme.typography.labelSmall.tabularNumbers().copy(fontSize = 10.sp),
                            color = canvasPalette.textMuted,
                        )
                    }
                }
            }
        }

        // External CDN consent pill (standalone HTML only)
        if (state.hasExternalCdnRefs && !state.allowExternalHttpsOnce) {
            GlassHudSurface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (state.hudVisible) 68.dp else 10.dp, start = 14.dp, end = 14.dp)
                    .bounceClickable {
                        if (!isEInkMode) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.allowExternalCdnForSession()
                    },
                shape = CircleShape,
            ) {
                Text(
                    text = "此交互页含外部脚本（离线已拦截）· 允许本次只读加载",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        // Jump-Back floating pill
        if (state.canJumpBack && !state.hudVisible) {
            GlassHudSurface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 18.dp, bottom = 34.dp)
                    .bounceClickable {
                        if (!isEInkMode) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.jumpBack()
                    },
                shape = CircleShape,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = tokens.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "返回原位置",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                }
            }
        }

        // Top floating glass HUD
        AnimatedVisibility(
            visible = state.hudVisible,
            enter = if (isEInkMode) fadeIn(IrisMotionSpec.bouncySpring(true)) else slideInVertically { -it } + fadeIn(),
            exit = if (isEInkMode) fadeOut(IrisMotionSpec.bouncySpring(true)) else slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            GlassHudSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.radii.card),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "返回",
                        tint = tokens.textPrimary,
                        modifier = Modifier
                            .size(36.dp)
                            .bounceClickable {
                                viewModel.flushProgressAndSession()
                                onBack()
                            }
                            .padding(8.dp),
                    )
                    Text(
                        text = state.book?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "书内搜索",
                        tint = tokens.textPrimary,
                        modifier = Modifier
                            .size(36.dp)
                            .bounceClickable { viewModel.setSheet(ReaderSheet.SEARCH) }
                            .padding(7.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "单书设置",
                        tint = tokens.textPrimary,
                        modifier = Modifier
                            .size(36.dp)
                            .bounceClickable { viewModel.setSheet(ReaderSheet.MORE) }
                            .padding(7.dp),
                    )
                }
            }
        }

        // Bottom floating glass HUD
        AnimatedVisibility(
            visible = state.hudVisible,
            enter = if (isEInkMode) fadeIn(IrisMotionSpec.bouncySpring(true)) else slideInVertically { it } + fadeIn(),
            exit = if (isEInkMode) fadeOut(IrisMotionSpec.bouncySpring(true)) else slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            GlassHudSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.radii.card),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    val totalChapters = (state.openedBook?.totalChapters ?: 1).coerceAtLeast(1)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "上一章",
                            tint = tokens.textPrimary,
                            modifier = Modifier
                                .size(32.dp)
                                .bounceClickable { viewModel.previousChapter(goToLastPage = false) }
                                .padding(4.dp),
                        )
                        Slider(
                            value = state.currentChapterIndex.toFloat(),
                            onValueChange = { viewModel.goToChapter(it.roundToInt(), pushCurrentToStack = false) },
                            valueRange = 0f..(totalChapters - 1).toFloat().coerceAtLeast(0f),
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "下一章",
                            tint = tokens.textPrimary,
                            modifier = Modifier
                                .size(32.dp)
                                .bounceClickable { viewModel.nextChapter() }
                                .padding(4.dp),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround,
                    ) {
                        HudToolButton(Icons.AutoMirrored.Rounded.FormatListBulleted, "目录") {
                            viewModel.setSheet(ReaderSheet.TOC)
                        }
                        HudToolButton(Icons.Rounded.Palette, "画布") {
                            viewModel.setSheet(ReaderSheet.THEME)
                        }
                        HudToolButton(Icons.Rounded.TextFields, "排版") {
                            viewModel.setSheet(ReaderSheet.TYPOGRAPHY)
                        }
                        HudToolButton(Icons.Rounded.Tune, "净化") {
                            viewModel.setSheet(ReaderSheet.BEHAVIOR_PURIFY)
                        }
                    }
                }
            }
        }

        // Real StarDict + ML Kit WordLookupBubble
        studyState.lookupBubble?.let { bubbleState ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = viewModel::dismissWordTap,
                    )
                    .padding(horizontal = 16.dp, vertical = 72.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                WordLookupBubble(
                    state = bubbleState,
                    onDismiss = viewModel::dismissWordTap,
                    onToggleSaveVocab = viewModel.studyCoordinator::toggleSaveVocabulary,
                    onTranslateSentence = viewModel.studyCoordinator::translateCurrentSentence,
                    onDownloadLanguagePack = viewModel.studyCoordinator::downloadLanguagePack,
                    onOpenAnnotationEditor = {
                        viewModel.studyCoordinator.openAnnotationFromCurrentLookup()
                    },
                    onCopyWord = {
                        clipboardManager.setText(AnnotatedString(bubbleState.word))
                    },
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (state.hudVisible) 144.dp else 36.dp),
        )
    }

    // Bottom sheets
    state.activeSheet?.let { sheet ->
        ModalBottomSheet(
            onDismissRequest = { viewModel.setSheet(null) },
            containerColor = tokens.card,
            shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
        ) {
            when (sheet) {
                ReaderSheet.TOC -> TocSheetContent(
                    entries = state.openedBook?.tocEntries.orEmpty(),
                    currentChapterIndex = state.currentChapterIndex,
                    onSelect = viewModel::jumpFromToc,
                    notes = studyState.bookNotes,
                    onSelectNote = viewModel::jumpToNote,
                )

                ReaderSheet.THEME -> ThemeSheetContent(
                    state = state,
                    onSelectCanvas = viewModel::setCanvasTheme,
                    onToggleFollowSystemDark = viewModel::setFollowSystemDarkForCanvas,
                    onToggleDimImages = viewModel::setDimImagesInDarkMode,
                    onBrightnessChange = { viewModel.setBrightnessOverride(it) },
                )

                ReaderSheet.TYPOGRAPHY -> TypographySheetContent(
                    state = state,
                    onImportFontClick = { pickFontLauncher.launch(arrayOf("*/*")) },
                    onSelectFont = viewModel::selectFont,
                    onDeleteFont = viewModel::deleteFont,
                    onFontSizeChange = viewModel::setFontSizeSp,
                    onLineHeightChange = viewModel::setLineHeightMultiplier,
                    onParagraphSpacingChange = viewModel::setParagraphSpacingEm,
                    onFirstLineIndentChange = viewModel::setFirstLineIndentEm,
                    onHorizontalMarginChange = viewModel::setHorizontalMarginDp,
                    onJustifyChange = viewModel::setJustifyText,
                )

                ReaderSheet.BEHAVIOR_PURIFY -> BehaviorAndPurifySheetContent(
                    state = state,
                    onSelectPageTurnMode = viewModel::setPageTurnMode,
                    onToggleVolumeKey = viewModel::setVolumeKeyPageTurn,
                    onToggleSingleTapLookup = viewModel::setSingleTapWordLookup,
                    onAddRule = viewModel::addReplaceRule,
                    onToggleRule = viewModel::toggleReplaceRule,
                    onDeleteRule = viewModel::deleteReplaceRule,
                )

                ReaderSheet.MORE -> MoreSettingsSheetContent(
                    state = state,
                    onSelectCharset = viewModel::setManualCharset,
                    onToggleMergeHardLineBreaks = viewModel::setMergeHardLineBreaks,
                    onToggleOverrideBookStyles = viewModel::setOverrideBookStyles,
                    onSelectOrientation = viewModel::setScreenOrientationLock,
                    onToggleKeepScreenOn = viewModel::setKeepScreenOn,
                    onResetBookFormatting = viewModel::resetCurrentBookFormatting,
                )

                ReaderSheet.SEARCH -> InBookSearchSheetContent(
                    state = state,
                    onQueryChange = viewModel::updateSearchQuery,
                    onSearch = viewModel::executeSearch,
                    onCancelIndexing = viewModel::cancelIndexing,
                    onRetryIndexing = viewModel::retryIndexing,
                    onSelectHit = viewModel::jumpFromSearchHit,
                )
            }
        }
    }

    studyState.annotationEditor?.let { editor ->
        AnnotationEditorSheet(
            excerpt = editor.excerpt,
            initialColorIndex = editor.colorIndex,
            initialNoteContent = editor.noteContent,
            isEditingExisting = editor.editingNote != null,
            onSave = viewModel.studyCoordinator::saveAnnotation,
            onDelete = if (editor.editingNote != null) viewModel.studyCoordinator::deleteEditingAnnotation else null,
            onDismiss = viewModel.studyCoordinator::dismissAnnotationEditor,
        )
    }
}

@Composable
private fun HudToolButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Column(
        modifier = Modifier
            .bounceClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tokens.textPrimary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary,
        )
    }
}

private fun formatClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
