package com.iris.reader.engine.comic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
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
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.ui.components.AnnotationEditorSheet
import com.iris.reader.core.ui.components.GlassHudSurface
import com.iris.reader.core.ui.components.WordLookupBubble
import com.iris.reader.core.ui.reader.LocalVolumeKeyRegistrar
import com.iris.reader.core.ui.reader.PageTurnDirection
import com.iris.reader.core.ui.reader.ReaderSystemEffect
import com.iris.reader.core.ui.reader.findActivity
import com.iris.reader.core.ui.reader.handleVolumeKeyEvent
import com.iris.reader.core.ui.reader.volumeKeyPageTurn
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicReaderScreen(
    viewModel: ComicReaderViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val studyState by viewModel.studyState.collectAsStateWithLifecycle()
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val activity = remember(context) { findActivity(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }
    val registerVolumeHandler = LocalVolumeKeyRegistrar.current

    val exitReader: () -> Unit = {
        viewModel.flushProgressAndSession()
        onBack()
    }

    BackHandler(onBack = exitReader)

    // Immersive system bars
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

    // Lifecycle persistence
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

    // Volume key page turning respecting current reading mode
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

    ReaderSystemEffect(
        keepScreenOn = state.effectiveSettings.keepScreenOn,
        orientationLock = state.effectiveSettings.screenOrientationLock,
        brightnessOverride = state.brightnessOverride,
    )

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

    var clockText by remember { mutableStateOf(formatComicClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatComicClock()
            delay(30_000L)
        }
    }

    val canvasColor = state.effectiveSettings.canvasBackground.toComposeColor(isEInkMode)
    val statusTextColor = if (
        isEInkMode || state.effectiveSettings.canvasBackground == ComicCanvasBackground.LIGHT_GRAY
    ) {
        Color(0xFF1F2329).copy(alpha = 0.65f)
    } else {
        Color.White.copy(alpha = 0.55f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(canvasColor)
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
                        color = statusTextColor.copy(alpha = 1f),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    GlassHudSurface(
                        modifier = Modifier.bounceClickable(onClick = exitReader),
                        shape = CircleShape,
                    ) {
                        Text(
                            text = "返回书架",
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.textPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            else -> {
                ComicReaderCanvas(
                    totalPages = state.totalPages,
                    currentPageIndex = state.currentPageIndex,
                    jumpVersion = state.jumpVersion,
                    readingMode = state.effectiveSettings.readingMode,
                    dualPageInLandscape = state.effectiveSettings.dualPageInLandscape,
                    coverPageOffset = state.effectiveSettings.coverPageOffset,
                    autoCropBorders = state.effectiveSettings.autoCropBorders,
                    canvasBackground = state.effectiveSettings.canvasBackground,
                    pageStates = state.pageStates,
                    pageDimensions = state.pageDimensions,
                    initialBrightness = state.brightnessOverride ?: 0.5f,
                    externalPageTurnCommands = viewModel.pageTurnCommands,
                    onRequestPage = viewModel::requestPage,
                    onRequestPrefetch = viewModel::prefetchAround,
                    onPageChanged = viewModel::onPageChanged,
                    onRetryPage = viewModel::retryPage,
                    onToggleHud = viewModel::toggleHud,
                    onBrightnessChanged = viewModel::setBrightnessOverride,
                    onLongPressPin = { event ->
                        if (!isEInkMode) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        viewModel.onLongPressPin(event)
                    },
                    bookNotes = studyState.bookNotes,
                    onAnnotationTapped = viewModel.studyCoordinator::openEditAnnotation,
                )

                // Minimal 10sp tabular status line when HUD is hidden
                if (!state.hudVisible) {
                    val percent = (state.progress * 100f).roundToInt()
                    Text(
                        text = "P.${state.currentPageIndex + 1} / ${state.totalPages}  ·  $percent%  ·  $clockText",
                        fontSize = 10.sp,
                        color = statusTextColor,
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp),
                    )
                }
            }
        }

        // Running regional OCR progress pill
        if (state.isRunningOcr) {
            GlassHudSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (state.hudVisible) 168.dp else 56.dp),
                shape = CircleShape,
                shadowElevation = if (isEInkMode) 0.dp else 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = tokens.accent,
                    )
                    Text(
                        text = "正在本地识别画面文字…",
                        style = MaterialTheme.typography.labelMedium,
                        color = tokens.textPrimary,
                    )
                }
            }
        }

        // Pin / OCR action bubble on long-press
        state.activeLongPress?.let { pin ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = viewModel::dismissLongPressPin,
                    ),
            ) {
                GlassHudSurface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 96.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    shape = RoundedCornerShape(tokens.radii.noteBubble),
                    shadowElevation = if (isEInkMode) 0.dp else 10.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "第 ${pin.locator.pageIndex + 1} 页 · 图钉",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold).tabularNumbers(),
                            color = tokens.textPrimary,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.openPinAnnotationEditor(pin) },
                                shape = CircleShape,
                            ) {
                                Text("贴图钉留言")
                            }
                            Spacer(modifier = Modifier.width(2.dp))
                            Button(
                                onClick = { viewModel.runRegionalOcrAtPin(pin) },
                                shape = CircleShape,
                            ) {
                                Text("局部 OCR 查词")
                            }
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
                        onClick = viewModel.studyCoordinator::dismissLookup,
                    )
                    .padding(horizontal = 16.dp, vertical = 96.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                WordLookupBubble(
                    state = bubbleState,
                    onDismiss = viewModel.studyCoordinator::dismissLookup,
                    onToggleSaveVocab = viewModel.studyCoordinator::toggleSaveVocabulary,
                    onTranslateSentence = viewModel.studyCoordinator::translateCurrentSentence,
                    onDownloadLanguagePack = viewModel.studyCoordinator::downloadLanguagePack,
                    onOpenAnnotationEditor = {
                        viewModel.studyCoordinator.openAnnotationFromCurrentLookup(AnnotationType.COMIC_PIN)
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

        // Top floating glass HUD
        AnimatedVisibility(
            visible = state.hudVisible,
            enter = if (isEInkMode) fadeIn() else slideInVertically { -it } + fadeIn(),
            exit = if (isEInkMode) fadeOut() else slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            GlassHudSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.radii.card),
                shadowElevation = if (isEInkMode) 0.dp else 8.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HudIconButton(
                        icon = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "返回书架",
                        onClick = exitReader,
                    )
                    Text(
                        text = state.book?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    HudIconButton(
                        icon = Icons.Rounded.GridView,
                        contentDescription = "快速跳页",
                        onClick = { viewModel.setSheet(ComicSheet.JUMP_PAGE) },
                    )
                    HudIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "更多设置",
                        onClick = { viewModel.setSheet(ComicSheet.MORE) },
                    )
                }
            }
        }

        // Bottom floating glass HUD
        AnimatedVisibility(
            visible = state.hudVisible,
            enter = if (isEInkMode) fadeIn() else slideInVertically { it } + fadeIn(),
            exit = if (isEInkMode) fadeOut() else slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            GlassHudSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.radii.card),
                shadowElevation = if (isEInkMode) 0.dp else 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val modeLabel = when (state.effectiveSettings.readingMode) {
                            ComicReadingMode.WEBTOON -> "条漫纵滑"
                            ComicReadingMode.RTL -> "日漫 RTL ←"
                            ComicReadingMode.LTR -> "美漫 LTR →"
                        }
                        Surface(
                            shape = CircleShape,
                            color = tokens.accentSoft,
                            modifier = Modifier.bounceClickable { viewModel.setSheet(ComicSheet.MODE) },
                        ) {
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "${state.currentPageIndex + 1} / ${state.totalPages}",
                            style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                            color = tokens.textPrimary,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HudIconButton(
                            icon = Icons.Rounded.ChevronLeft,
                            contentDescription = "上一页",
                            onClick = { viewModel.requestPageTurn(PageTurnDirection.PREVIOUS) },
                        )
                        val maxSlider = (state.totalPages - 1).coerceAtLeast(1).toFloat()
                        Slider(
                            value = state.currentPageIndex.toFloat().coerceIn(0f, maxSlider),
                            onValueChange = { raw ->
                                viewModel.jumpToPage(raw.roundToInt())
                            },
                            valueRange = 0f..maxSlider,
                            enabled = state.totalPages > 1,
                            modifier = Modifier.weight(1f),
                        )
                        HudIconButton(
                            icon = Icons.Rounded.ChevronRight,
                            contentDescription = "下一页",
                            onClick = { viewModel.requestPageTurn(PageTurnDirection.NEXT) },
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        HudSheetTab(
                            icon = Icons.Rounded.SwapHoriz,
                            label = "阅读模式",
                            onClick = { viewModel.setSheet(ComicSheet.MODE) },
                        )
                        HudSheetTab(
                            icon = Icons.Rounded.Crop,
                            label = "显示切边",
                            onClick = { viewModel.setSheet(ComicSheet.DISPLAY) },
                        )
                        HudSheetTab(
                            icon = Icons.Rounded.GridView,
                            label = "快速跳页",
                            onClick = { viewModel.setSheet(ComicSheet.JUMP_PAGE) },
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 72.dp),
        )
    }

    // Half-screen rounded bottom sheets
    state.activeSheet?.let { sheet ->
        ModalBottomSheet(
            onDismissRequest = { viewModel.setSheet(null) },
            containerColor = tokens.card,
            shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
        ) {
            when (sheet) {
                ComicSheet.MODE -> ComicModeSheet(
                    currentMode = state.effectiveSettings.readingMode,
                    onSelectMode = { mode ->
                        viewModel.setReadingMode(mode)
                        viewModel.setSheet(null)
                    },
                )

                ComicSheet.DISPLAY -> ComicDisplaySheet(
                    settings = state.effectiveSettings,
                    brightnessOverride = state.brightnessOverride,
                    onAutoCropChange = viewModel::setAutoCropBorders,
                    onDualPageChange = viewModel::setDualPageInLandscape,
                    onCoverOffsetChange = viewModel::setCoverPageOffset,
                    onCanvasBackgroundChange = viewModel::setCanvasBackground,
                    onBrightnessChange = viewModel::setBrightnessOverride,
                )

                ComicSheet.JUMP_PAGE -> ComicJumpPageSheet(
                    totalPages = state.totalPages,
                    currentPageIndex = state.currentPageIndex,
                    onJumpToPage = { idx ->
                        viewModel.jumpToPage(idx)
                        viewModel.setSheet(null)
                    },
                    notes = studyState.bookNotes,
                    onSelectNote = viewModel::jumpToNote,
                )

                ComicSheet.MORE -> ComicMoreSheet(
                    settings = state.effectiveSettings,
                    onVolumeKeyChange = viewModel::setVolumeKeyPageTurn,
                    onKeepScreenOnChange = viewModel::setKeepScreenOn,
                    onOrientationLockChange = viewModel::setOrientationLock,
                    onResetBookSettings = {
                        viewModel.resetBookSettings()
                        viewModel.setSheet(null)
                    },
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
private fun HudIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .bounceClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tokens.textPrimary,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun HudSheetTab(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Column(
        modifier = Modifier
            .bounceClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tokens.textPrimary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.textSecondary,
        )
    }
}

private fun formatComicClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
