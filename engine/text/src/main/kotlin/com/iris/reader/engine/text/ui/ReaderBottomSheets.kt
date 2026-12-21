package com.iris.reader.engine.text.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.ImportedFont
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PageTurnMode
import com.iris.reader.core.model.ReaderCanvasTheme
import com.iris.reader.core.model.ReplaceRule
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import com.iris.reader.engine.text.repository.BookTocEntry
import com.iris.reader.engine.text.search.BookSearchHit
import com.iris.reader.engine.text.search.IndexingState
import com.iris.reader.engine.text.txt.TxtEncodingDetector
import kotlin.math.roundToInt

private val CANVAS_LABELS = mapOf(
    ReaderCanvasTheme.OAT_MILK to "燕麦奶白",
    ReaderCanvasTheme.SEA_SALT_MIST to "海盐微蓝",
    ReaderCanvasTheme.RICE_PAPER to "宣纸米白",
    ReaderCanvasTheme.PARCHMENT to "羊皮暖黄",
    ReaderCanvasTheme.BEAN_GREEN to "豆沙绿",
    ReaderCanvasTheme.INK_NIGHT to "墨夜深灰",
    ReaderCanvasTheme.OLED_BLACK to "OLED 黑",
)

@Composable
fun TocSheetContent(
    entries: List<BookTocEntry>,
    currentChapterIndex: Int,
    onSelect: (BookTocEntry) -> Unit,
    notes: List<NoteAnnotation> = emptyList(),
    onSelectNote: (NoteAnnotation) -> Unit = {},
) {
    val tokens = LocalIrisTokens.current
    val listState = rememberLazyListState()
    var showNotesTab by remember { mutableStateOf(false) }
    val targetPos = remember(entries, currentChapterIndex) {
        entries.indexOfFirst { it.chapterIndex == currentChapterIndex }.coerceAtLeast(0)
    }

    LaunchedEffect(targetPos, showNotesTab) {
        if (!showNotesTab && entries.isNotEmpty()) {
            listState.scrollToItem(targetPos)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.bounceClickable { showNotesTab = false },
                shape = CircleShape,
                color = if (!showNotesTab) tokens.accentSoft else Color.Transparent,
            ) {
                Text(
                    text = "目录 (${entries.size})",
                    style = MaterialTheme.typography.titleSmall.tabularNumbers().copy(
                        fontWeight = if (!showNotesTab) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (!showNotesTab) tokens.accent else tokens.textSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
            Surface(
                modifier = Modifier.bounceClickable { showNotesTab = true },
                shape = CircleShape,
                color = if (showNotesTab) tokens.accentSoft else Color.Transparent,
            ) {
                Text(
                    text = "笔记 (${notes.size})",
                    style = MaterialTheme.typography.titleSmall.tabularNumbers().copy(
                        fontWeight = if (showNotesTab) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (showNotesTab) tokens.accent else tokens.textSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        if (showNotesTab) {
            if (notes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无笔记，长按正文查词或添加 Mildliner 高亮吧",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(notes, key = { it.id }) { note ->
                        val loc = note.locator as? TextLocator
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bounceClickable { onSelectNote(note) },
                            shape = RoundedCornerShape(tokens.radii.cover),
                            color = tokens.background,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(tokens.highlightFor(note.highlightColorKey)),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = if (loc != null) "第 ${loc.chapterIndex + 1} 章" else "批注",
                                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                                        color = tokens.textSecondary,
                                    )
                                    if (note.quoteText.isNotBlank()) {
                                        Text(
                                            text = note.quoteText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (note.comment.isNotBlank()) {
                                        Text(
                                            text = note.comment,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.accent,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(entries) { entry ->
                    val active = entry.chapterIndex == currentChapterIndex
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bounceClickable { onSelect(entry) },
                        shape = RoundedCornerShape(tokens.radii.cover),
                        color = if (active) tokens.accentSoft else Color.Transparent,
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (active) tokens.accent else tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(
                                start = (12 + entry.depth.coerceAtMost(4) * 16).dp,
                                end = 12.dp,
                                top = 10.dp,
                                bottom = 10.dp,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ThemeSheetContent(
    state: TextReaderUiState,
    onSelectCanvas: (ReaderCanvasTheme) -> Unit,
    onToggleFollowSystemDark: (Boolean) -> Unit,
    onToggleDimImages: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "画布与亮度",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReaderCanvasTheme.entries.forEach { canvas ->
                val palette = IrisColorTokens.canvasPalette(canvas)
                val selected = state.preferences.canvasTheme == canvas
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bounceClickable { onSelectCanvas(canvas) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(palette.background)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) tokens.accent else tokens.border,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = palette.textPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = CANVAS_LABELS[canvas].orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) tokens.textPrimary else tokens.textSecondary,
                    )
                }
            }
        }

        Column {
            val shown = ((state.brightnessOverride ?: 0.5f) * 100).roundToInt()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("窗口亮度", style = MaterialTheme.typography.titleSmall, color = tokens.textPrimary)
                Text(
                    text = if (state.brightnessOverride == null) "系统自动" else "$shown%",
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    color = tokens.textSecondary,
                )
            }
            Slider(
                value = state.brightnessOverride ?: 0.5f,
                onValueChange = onBrightnessChange,
                valueRange = 0.02f..1.0f,
            )
        }

        SheetToggleRow(
            title = "跟随系统深色自动切夜间画布",
            checked = state.effectiveSettings.followSystemDarkForCanvas,
            onCheckedChange = onToggleFollowSystemDark,
        )

        if (state.isEpub) {
            SheetToggleRow(
                title = "暗色画布下插图适度降亮",
                checked = state.effectiveSettings.dimImagesInDarkMode,
                onCheckedChange = onToggleDimImages,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun TypographySheetContent(
    state: TextReaderUiState,
    onImportFontClick: () -> Unit,
    onSelectFont: (String?) -> Unit,
    onDeleteFont: (String) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onParagraphSpacingChange: (Float) -> Unit,
    onFirstLineIndentChange: (Float) -> Unit,
    onHorizontalMarginChange: (Float) -> Unit,
    onJustifyChange: (Boolean) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val prefs = state.preferences

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "字体与排版",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.textPrimary,
            )
            OutlinedButton(
                onClick = onImportFontClick,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("导入字体", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Imported fonts strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.importedFonts.forEach { font: ImportedFont ->
                val selected = font.filePath == prefs.customFontPath
                Surface(
                    modifier = Modifier.bounceClickable { onSelectFont(font.filePath) },
                    shape = CircleShape,
                    color = if (selected) tokens.accentSoft else tokens.background,
                    border = BorderStroke(
                        width = tokens.borderWidth,
                        color = if (selected) tokens.accent else tokens.border,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = font.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) tokens.accent else tokens.textPrimary,
                        )
                        if (!font.isSystemDefault) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "删除字体",
                                tint = tokens.textSecondary,
                                modifier = Modifier
                                    .size(14.dp)
                                    .bounceClickable { onDeleteFont(font.id) },
                            )
                        }
                    }
                }
            }
        }

        SheetSliderRow(
            label = "字号",
            valueText = "${prefs.fontSizeSp.roundToInt()}sp",
            value = prefs.fontSizeSp,
            range = 12f..32f,
            onValueChange = onFontSizeChange,
        )
        SheetSliderRow(
            label = "行高",
            valueText = String.format("%.2f", prefs.lineHeightMultiplier),
            value = prefs.lineHeightMultiplier,
            range = 1.35f..2.10f,
            onValueChange = onLineHeightChange,
        )
        SheetSliderRow(
            label = "段距",
            valueText = String.format("%.2fem", prefs.paragraphSpacingEm),
            value = prefs.paragraphSpacingEm,
            range = 0.2f..1.5f,
            onValueChange = onParagraphSpacingChange,
        )
        SheetSliderRow(
            label = "左右边距",
            valueText = "${prefs.horizontalMarginDp.roundToInt()}dp",
            value = prefs.horizontalMarginDp,
            range = 12f..36f,
            onValueChange = onHorizontalMarginChange,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("首行缩进", style = MaterialTheme.typography.titleSmall, color = tokens.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0f to "无", 2f to "2em").forEach { (indent, label) ->
                    val selected = (prefs.firstLineIndentEm > 0.5f) == (indent > 0.5f)
                    Surface(
                        modifier = Modifier.bounceClickable { onFirstLineIndentChange(indent) },
                        shape = CircleShape,
                        color = if (selected) tokens.accent else tokens.background,
                        border = BorderStroke(tokens.borderWidth, if (selected) Color.Transparent else tokens.border),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) tokens.onAccent else tokens.textSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        SheetToggleRow(
            title = "两端对齐",
            checked = prefs.justifyText,
            onCheckedChange = onJustifyChange,
        )

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun BehaviorAndPurifySheetContent(
    state: TextReaderUiState,
    onSelectPageTurnMode: (PageTurnMode) -> Unit,
    onToggleVolumeKey: (Boolean) -> Unit,
    onToggleSingleTapLookup: (Boolean) -> Unit,
    onAddRule: (name: String, pattern: String, replacement: String, isRegex: Boolean, isBookScoped: Boolean) -> Unit,
    onToggleRule: (ruleId: String, isBookScoped: Boolean) -> Unit,
    onDeleteRule: (ruleId: String, isBookScoped: Boolean) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    var newPattern by remember { mutableStateOf("") }
    var newReplacement by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(true) }
    var isBookScoped by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "翻页与正文净化",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                PageTurnMode.SLIDE to "平移",
                PageTurnMode.SMOOTH_SCROLL to "上下滚动",
                PageTurnMode.NONE_EINK to "无动画",
            ).forEach { (mode, label) ->
                val selected = state.preferences.pageTurnMode == mode
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .bounceClickable { onSelectPageTurnMode(mode) },
                    shape = CircleShape,
                    color = if (selected) tokens.accent else tokens.background,
                    border = BorderStroke(tokens.borderWidth, if (selected) Color.Transparent else tokens.border),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) tokens.onAccent else tokens.textSecondary,
                        )
                    }
                }
            }
        }

        SheetToggleRow(
            title = "音量键翻页",
            checked = state.effectiveSettings.volumeKeyPageTurn,
            onCheckedChange = onToggleVolumeKey,
        )

        SheetToggleRow(
            title = "单点取词预览（关闭时仅长按取词）",
            checked = state.singleTapWordLookup,
            onCheckedChange = onToggleSingleTapLookup,
        )

        Text(
            text = "正文替换净化规则",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tokens.textPrimary,
        )

        OutlinedTextField(
            value = newPattern,
            onValueChange = { newPattern = it },
            label = { Text("匹配文本或正则") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = newReplacement,
            onValueChange = { newReplacement = it },
            label = { Text("替换为（留空即删除）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniChoicePill("正则", isRegex) { isRegex = !isRegex }
                MiniChoicePill(if (isBookScoped) "仅本书" else "全局", isBookScoped) { isBookScoped = !isBookScoped }
            }
            Button(
                onClick = {
                    if (newPattern.isNotEmpty()) {
                        onAddRule(newPattern.take(12), newPattern, newReplacement, isRegex, isBookScoped)
                        newPattern = ""
                        newReplacement = ""
                    }
                },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("添加规则")
            }
        }

        val bookRules = state.bookOverride.bookReplaceRules
        val globalRules = state.globalRules
        if (bookRules.isEmpty() && globalRules.isEmpty()) {
            Text(
                text = "暂无净化规则",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
            )
        } else {
            bookRules.forEach { rule ->
                ReplaceRuleRow(
                    rule = rule,
                    scopeLabel = "本书",
                    onToggle = { onToggleRule(rule.id, true) },
                    onDelete = { onDeleteRule(rule.id, true) },
                )
            }
            globalRules.forEach { rule ->
                ReplaceRuleRow(
                    rule = rule,
                    scopeLabel = "全局",
                    onToggle = { onToggleRule(rule.id, false) },
                    onDelete = { onDeleteRule(rule.id, false) },
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun MoreSettingsSheetContent(
    state: TextReaderUiState,
    onSelectCharset: (String?) -> Unit,
    onToggleMergeHardLineBreaks: (Boolean) -> Unit,
    onToggleOverrideBookStyles: (Boolean) -> Unit,
    onSelectOrientation: (ScreenOrientationLock) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onResetBookFormatting: () -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "单书设置",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        if (state.isEpub) {
            SheetToggleRow(
                title = "覆盖原书样式（防错位与暗色护眼）",
                checked = state.effectiveSettings.overrideBookStyles,
                onCheckedChange = onToggleOverrideBookStyles,
            )
        } else {
            Text(
                text = "TXT 编码（当前：${state.openedBook?.charsetName ?: "自动"}）",
                style = MaterialTheme.typography.titleSmall,
                color = tokens.textPrimary,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MiniChoicePill("自动", state.effectiveSettings.manualCharsetName == null) { onSelectCharset(null) }
                TxtEncodingDetector.supportedCharsets().forEach { cs ->
                    MiniChoicePill(cs, state.effectiveSettings.manualCharsetName.equals(cs, ignoreCase = true)) {
                        onSelectCharset(cs)
                    }
                }
            }
            SheetToggleRow(
                title = "智能合并异常硬换行",
                checked = state.effectiveSettings.mergeHardLineBreaks,
                onCheckedChange = onToggleMergeHardLineBreaks,
            )
        }

        Text("屏幕方向锁定", style = MaterialTheme.typography.titleSmall, color = tokens.textPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                ScreenOrientationLock.SYSTEM to "跟随系统",
                ScreenOrientationLock.PORTRAIT to "竖屏",
                ScreenOrientationLock.LANDSCAPE to "横屏",
            ).forEach { (lock, label) ->
                val selected = state.effectiveSettings.screenOrientationLock == lock
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .bounceClickable { onSelectOrientation(lock) },
                    shape = CircleShape,
                    color = if (selected) tokens.accent else tokens.background,
                    border = BorderStroke(tokens.borderWidth, if (selected) Color.Transparent else tokens.border),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) tokens.onAccent else tokens.textSecondary,
                        )
                    }
                }
            }
        }

        SheetToggleRow(
            title = "阅读时保持屏幕常亮",
            checked = state.effectiveSettings.keepScreenOn,
            onCheckedChange = onToggleKeepScreenOn,
        )

        OutlinedButton(
            onClick = onResetBookFormatting,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("重置当前书排版与编码")
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
fun InBookSearchSheetContent(
    state: TextReaderUiState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onCancelIndexing: () -> Unit,
    onRetryIndexing: () -> Unit,
    onSelectHit: (BookSearchHit) -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 500.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "书内全文搜索（FTS4）",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                placeholder = { Text("输入中文或英文关键词…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onSearch,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent),
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "搜索", modifier = Modifier.size(18.dp))
            }
        }

        when (val idx = state.indexingState) {
            is IndexingState.Indexing -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "后台建索引中：${idx.current}/${idx.total}",
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = tokens.textSecondary,
                    )
                    TextButton(onClick = onCancelIndexing) { Text("取消") }
                }
                LinearProgressIndicator(
                    progress = { if (idx.total > 0) idx.current.toFloat() / idx.total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is IndexingState.Failed -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "索引失败：${idx.message}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE11D48),
                    )
                    TextButton(onClick = onRetryIndexing) { Text("重试") }
                }
            }
            IndexingState.Ready -> Unit
            IndexingState.Idle -> Unit
        }

        if (state.isSearching) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!state.isSearching && state.searchHits.isEmpty() && state.searchQuery.isNotBlank()) {
                item {
                    Text(
                        text = "未找到匹配结果",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
            }
            items(state.searchHits) { hit ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bounceClickable { onSelectHit(hit) },
                    shape = RoundedCornerShape(tokens.radii.cover),
                    color = tokens.background,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = hit.chapterTitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val highlighted = buildAnnotatedString {
                            val start = hit.matchStartInSnippet.coerceIn(0, hit.snippet.length)
                            val end = hit.matchEndInSnippet.coerceIn(start, hit.snippet.length)
                            append(hit.snippet.substring(0, start))
                            withStyle(SpanStyle(background = tokens.highlightFor("lemon"), fontWeight = FontWeight.Bold)) {
                                append(hit.snippet.substring(start, end))
                            }
                            append(hit.snippet.substring(end))
                        }
                        Text(
                            text = highlighted,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = tokens.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SheetSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = tokens.textPrimary)
            Text(valueText, style = MaterialTheme.typography.labelSmall.tabularNumbers(), color = tokens.textSecondary)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun MiniChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Surface(
        modifier = Modifier.bounceClickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) tokens.accent else tokens.background,
        border = BorderStroke(tokens.borderWidth, if (selected) Color.Transparent else tokens.border),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) tokens.onAccent else tokens.textSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ReplaceRuleRow(
    rule: ReplaceRule,
    scopeLabel: String,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.radii.cover),
        color = tokens.background,
        border = BorderStroke(tokens.borderWidth, tokens.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "[$scopeLabel${if (rule.isRegex) "·正则" else ""}] ${rule.pattern}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "→ ${rule.replacement.ifEmpty { "（删除）" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                )
            }
            Switch(checked = rule.isEnabled, onCheckedChange = { onToggle() })
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "删除规则",
                tint = tokens.textSecondary,
                modifier = Modifier
                    .size(20.dp)
                    .bounceClickable(onClick = onDelete),
            )
        }
    }
}
