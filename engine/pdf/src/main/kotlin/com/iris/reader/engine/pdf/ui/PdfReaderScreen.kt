package com.iris.reader.engine.pdf.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.ui.components.AnnotationEditorSheet
import com.iris.reader.core.ui.components.GlassHudSurface
import com.iris.reader.core.ui.components.WordLookupBubble
import com.iris.reader.core.ui.reader.LocalVolumeKeyRegistrar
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
fun PdfReaderScreen(
    viewModel: PdfReaderViewModel,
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

    val exitReader: () -> Unit = {
        viewModel.flushProgressAndSession()
        onBack()
    }

    BackHandler(onBack = exitReader)

    LaunchedEffect(systemDark) {
        viewModel.updateSystemDark(systemDark)
    }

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

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onResumeSession()
                Lifecycle.Event.ON_STOP -> viewModel.flushProgressAndSession()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(state.effectiveSettings.volumeKeyPageTurn, registerVolumeHandler) {
        val handler: (android.view.KeyEvent) -> Boolean = { keyEvent ->
            handleVolumeKeyEvent(
                keyCode = keyEvent.keyCode,
                action = keyEvent.action,
                enabled = state.effectiveSettings.volumeKeyPageTurn,
                onPrevious = viewModel::stepBackward,
                onNext = viewModel::stepForward,
            )
        }
        registerVolumeHandler(handler)
        onDispose { registerVolumeHandler(null) }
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

    var clockText by remember { mutableStateOf(formatPdfClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatPdfClock()
            delay(30_000L)
        }
    }

    val statusColor = when {
        isEInkMode -> Color(0xFF1F2329).copy(alpha = 0.7f)
        state.effectiveColorFilter == PdfColorFilterMode.PARCHMENT_WARM -> Color(0xFF3A2F24).copy(alpha = 0.65f)
        else -> Color.White.copy(alpha = 0.6f)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isEInkMode) Color.White else Color(0xFF1A1B1E))
            .displayCutoutPadding()
            .volumeKeyPageTurn(
                enabled = state.effectiveSettings.volumeKeyPageTurn,
                onPrevious = viewModel::stepBackward,
                onNext = viewModel::stepForward,
            ),
    ) {
        when (val phase = state.phase) {
            PdfLoadPhase.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = tokens.accent)
                }
            }

            is PdfLoadPhase.PasswordPrompt -> {
                PdfPasswordDialog(
                    isRetryError = phase.isRetryError,
                    onSubmit = viewModel::submitPassword,
                    onCancel = exitReader,
                )
            }

            is PdfLoadPhase.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = phase.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isEInkMode) tokens.textPrimary else Color.White,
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

            PdfLoadPhase.Ready -> {
                val totalPages = state.metadata?.pageCount ?: 0
                val pageNotes = remember(studyState.bookNotes, state.currentPageIndex) {
                    studyState.bookNotes.filter {
                        (it.locator as? PdfLocator)?.pageIndex == state.currentPageIndex
                    }
                }
                PdfReaderCanvas(
                    pageIndex = state.currentPageIndex,
                    subViewportIndex = state.currentSubViewportIndex,
                    totalPages = totalPages,
                    activeViewport = state.activeViewport,
                    pageAspectRatio = state.currentPageAspectRatio,
                    colorFilterMode = state.effectiveColorFilter,
                    hasRenderer = state.hasRenderer,
                    singleTapWordLookup = state.singleTapWordLookup,
                    initialBrightness = state.brightnessOverride ?: 0.5f,
                    renderBitmap = viewModel::renderPageBitmap,
                    onViewportMeasured = viewModel::updateViewportAspectRatio,
                    onStepPrevious = viewModel::stepBackward,
                    onStepNext = viewModel::stepForward,
                    onToggleHud = viewModel::toggleHud,
                    onBrightnessChanged = viewModel::setBrightnessOverride,
                    onWordCoordinateTap = { p, nx, ny, sx, sy ->
                        if (!isEInkMode) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.onPageCoordinateTap(p, nx, ny, sx, sy)
                    },
                    pageNotes = pageNotes,
                    onAnnotationTapped = viewModel.studyCoordinator::openEditAnnotation,
                )

                if (!state.hudVisible) {
                    val percent = (state.progress * 100f).roundToInt()
                    val columnSuffix = if (state.effectiveSettings.readingMode == PdfReadingMode.DUAL_COLUMN && state.currentPageViewports.size > 1) {
                        "  ·  栏 ${state.currentSubViewportIndex + 1}/${state.currentPageViewports.size}"
                    } else {
                        ""
                    }
                    Text(
                        text = "P.${state.currentPageIndex + 1} / $totalPages  ·  $percent%$columnSuffix  ·  $clockText",
                        fontSize = 10.sp,
                        color = statusColor,
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 8.dp),
                    )
                }

                // Jump-back floating pill
                if (state.canJumpBack) {
                    GlassHudSurface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 16.dp, bottom = if (state.hudVisible) 168.dp else 36.dp)
                            .bounceClickable {
                                if (!isEInkMode) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.jumpBack()
                            },
                        shape = CircleShape,
                        shadowElevation = if (isEInkMode) 0.dp else 6.dp,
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
                    .padding(horizontal = 16.dp, vertical = 96.dp),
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

        // Non-intrusive area-note fallback pill when scanned/blank region has no text
        state.pendingAreaNoteLocator?.let {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = viewModel::dismissPendingAreaNote,
                    ),
            ) {
                GlassHudSurface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (state.hudVisible) 168.dp else 56.dp)
                        .bounceClickable(onClick = viewModel::openPendingAreaNoteEditor),
                    shape = CircleShape,
                    shadowElevation = if (isEInkMode) 0.dp else 6.dp,
                ) {
                    Text(
                        text = "未识别到文字 · 在此贴区域便签",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }

        // Top floating glass HUD
        AnimatedVisibility(
            visible = state.hudVisible && state.phase is PdfLoadPhase.Ready,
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
                    PdfHudIconButton(Icons.Rounded.ArrowBackIosNew, "返回书架", exitReader)
                    Text(
                        text = state.book?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    PdfHudIconButton(Icons.AutoMirrored.Rounded.FormatListBulleted, "目录与跳页") {
                        viewModel.setSheet(PdfSheet.OUTLINE_JUMP)
                    }
                    PdfHudIconButton(Icons.Rounded.MoreVert, "更多设置") {
                        viewModel.setSheet(PdfSheet.MORE)
                    }
                }
            }
        }

        // Bottom floating glass HUD
        AnimatedVisibility(
            visible = state.hudVisible && state.phase is PdfLoadPhase.Ready,
            enter = if (isEInkMode) fadeIn() else slideInVertically { it } + fadeIn(),
            exit = if (isEInkMode) fadeOut() else slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            val totalPages = state.metadata?.pageCount ?: 1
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PdfHudIconButton(Icons.Rounded.ChevronLeft, "上一页", viewModel::stepBackward)
                        val maxSlider = (totalPages - 1).coerceAtLeast(1).toFloat()
                        Slider(
                            value = state.currentPageIndex.toFloat().coerceIn(0f, maxSlider),
                            onValueChange = { raw -> viewModel.jumpToPage(raw.roundToInt(), pushToJumpBack = true) },
                            valueRange = 0f..maxSlider,
                            enabled = totalPages > 1,
                            modifier = Modifier.weight(1f),
                        )
                        PdfHudIconButton(Icons.Rounded.ChevronRight, "下一页", viewModel::stepForward)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        PdfHudTab(Icons.AutoMirrored.Rounded.FormatListBulleted, "目录跳页") {
                            viewModel.setSheet(PdfSheet.OUTLINE_JUMP)
                        }
                        PdfHudTab(Icons.Rounded.Crop, "版式切边") {
                            viewModel.setSheet(PdfSheet.LAYOUT_CROP)
                        }
                        PdfHudTab(Icons.Rounded.Palette, "护眼滤镜") {
                            viewModel.setSheet(PdfSheet.FILTER_BRIGHTNESS)
                        }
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

    state.activeSheet?.let { sheet ->
        ModalBottomSheet(
            onDismissRequest = { viewModel.setSheet(null) },
            containerColor = tokens.card,
            shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
        ) {
            when (sheet) {
                PdfSheet.OUTLINE_JUMP -> PdfOutlineJumpSheet(
                    totalPages = state.metadata?.pageCount ?: 0,
                    currentPageIndex = state.currentPageIndex,
                    outline = state.metadata?.outline.orEmpty(),
                    onJumpToPage = { idx ->
                        viewModel.jumpToPage(idx, pushToJumpBack = true)
                        viewModel.setSheet(null)
                    },
                    notes = studyState.bookNotes,
                    onSelectNote = viewModel::jumpToNote,
                )

                PdfSheet.LAYOUT_CROP -> PdfLayoutCropSheet(
                    settings = state.effectiveSettings,
                    currentMargins = state.activeCropProfile.marginsForPage(state.currentPageIndex),
                    currentParityIsOdd = state.currentParityIsOdd,
                    hasCustomCrop = state.effectiveSettings.customOddEvenCrop != null,
                    onSelectMode = viewModel::setReadingMode,
                    onDualColumnOverlapChange = viewModel::setDualColumnOverlap,
                    onUpdateCurrentParityCrop = viewModel::updateCurrentParityCrop,
                    onClearCustomCrop = viewModel::clearCustomCrop,
                )

                PdfSheet.FILTER_BRIGHTNESS -> PdfFilterBrightnessSheet(
                    settings = state.effectiveSettings,
                    brightnessOverride = state.brightnessOverride,
                    onSelectFilter = viewModel::setColorFilterMode,
                    onFollowSystemDarkChange = viewModel::setFollowSystemDarkFilter,
                    onBrightnessChange = viewModel::setBrightnessOverride,
                )

                PdfSheet.MORE -> PdfMoreSheet(
                    settings = state.effectiveSettings,
                    singleTapWordLookup = state.singleTapWordLookup,
                    isEncrypted = state.metadata?.isEncrypted == true,
                    onVolumeKeyChange = viewModel::setVolumeKeyPageTurn,
                    onKeepScreenOnChange = viewModel::setKeepScreenOn,
                    onSingleTapLookupChange = viewModel::setSingleTapWordLookup,
                    onOrientationLockChange = viewModel::setOrientationLock,
                    onClearSavedPassword = {
                        viewModel.clearSavedPassword()
                        viewModel.setSheet(null)
                    },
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
private fun PdfPasswordDialog(
    isRetryError: Boolean,
    onSubmit: (password: String, remember: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var rememberPassword by remember { mutableStateOf(true) }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("该 PDF 已加密") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("输入密码") },
                    singleLine = true,
                    isError = isRetryError,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showPassword) "隐藏密码" else "显示密码",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isRetryError) {
                    Text(
                        text = "密码不正确，请重新输入",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { rememberPassword = !rememberPassword },
                ) {
                    Checkbox(
                        checked = rememberPassword,
                        onCheckedChange = { rememberPassword = it },
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "记住密码（本地硬件加密）",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(password, rememberPassword) }) {
                Text("解锁")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("返回")
            }
        },
    )
}

@Composable
private fun PdfHudIconButton(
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
private fun PdfHudTab(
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

private fun formatPdfClock(): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
