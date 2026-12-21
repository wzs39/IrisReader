package com.iris.reader.engine.comic.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.reader.core.datastore.EffectiveComicReaderSettings
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicLocator
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers

@Composable
internal fun ComicModeSheet(
    currentMode: ComicReadingMode,
    onSelectMode: (ComicReadingMode) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val options = listOf(
        Triple(ComicReadingMode.WEBTOON, "条漫纵滑", "上下无缝衔接，适合韩漫与长条漫画"),
        Triple(ComicReadingMode.RTL, "日漫右向左", "RTL 自然翻页，点击左侧下一页 / 右侧上一页"),
        Triple(ComicReadingMode.LTR, "美漫左向右", "LTR 常规翻页，点击右侧下一页 / 左侧上一页"),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "阅读模式",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )
        options.forEach { (mode, title, subtitle) ->
            val selected = mode == currentMode
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .bounceClickable { onSelectMode(mode) },
                shape = RoundedCornerShape(tokens.radii.card),
                color = if (selected) tokens.accentSoft else tokens.background,
                border = BorderStroke(
                    width = if (selected) 1.5.dp else tokens.borderWidth,
                    color = if (selected) tokens.accent else tokens.border,
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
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
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
internal fun ComicDisplaySheet(
    settings: EffectiveComicReaderSettings,
    brightnessOverride: Float?,
    onAutoCropChange: (Boolean) -> Unit,
    onDualPageChange: (Boolean) -> Unit,
    onCoverOffsetChange: (Boolean) -> Unit,
    onCanvasBackgroundChange: (ComicCanvasBackground) -> Unit,
    onBrightnessChange: (Float?) -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "显示与切边",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        SheetSwitchRow(
            title = "智能切白边",
            subtitle = "自动裁剪扫描白边/黑边并保留安全边距",
            checked = settings.autoCropBorders,
            onCheckedChange = onAutoCropChange,
        )
        SheetSwitchRow(
            title = "横屏双页拼接",
            subtitle = "横屏时自动两两并排显示（宽图仍单独占屏）",
            checked = settings.dualPageInLandscape,
            onCheckedChange = onDualPageChange,
        )
        SheetSwitchRow(
            title = "封面单独占页",
            subtitle = "横屏双页时让第 1 页独立展示以对齐跨页",
            checked = settings.coverPageOffset,
            onCheckedChange = onCoverOffsetChange,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "画布底色",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textPrimary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val swatches = listOf(
                    ComicCanvasBackground.PURE_BLACK to "纯黑",
                    ComicCanvasBackground.CHARCOAL to "炭灰",
                    ComicCanvasBackground.LIGHT_GRAY to "浅灰",
                )
                swatches.forEach { (bg, label) ->
                    val selected = bg == settings.canvasBackground
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.bounceClickable { onCanvasBackgroundChange(bg) },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(bg.hexColor))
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
                                    tint = if (bg == ComicCanvasBackground.LIGHT_GRAY) {
                                        Color(0xFF1F2329)
                                    } else {
                                        Color.White
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) tokens.textPrimary else tokens.textSecondary,
                        )
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "窗口亮度",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.textPrimary,
                )
                OutlinedButton(
                    onClick = { onBrightnessChange(null) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp),
                ) {
                    Text(
                        text = if (brightnessOverride == null) "当前跟随系统" else "跟随系统",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Slider(
                value = brightnessOverride ?: 0.5f,
                onValueChange = { value ->
                    onBrightnessChange(
                        value.coerceIn(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.MAX_BRIGHTNESS),
                    )
                },
                valueRange = ReadingGestureZone.MIN_BRIGHTNESS..ReadingGestureZone.MAX_BRIGHTNESS,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
internal fun ComicJumpPageSheet(
    totalPages: Int,
    currentPageIndex: Int,
    onJumpToPage: (Int) -> Unit,
    notes: List<NoteAnnotation> = emptyList(),
    onSelectNote: (NoteAnnotation) -> Unit = {},
) {
    val tokens = LocalIrisTokens.current
    var pageInput by remember(currentPageIndex) { mutableStateOf((currentPageIndex + 1).toString()) }
    var showNotesTab by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    text = "页码 ($totalPages)",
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
                    text = "图钉笔记 (${notes.size})",
                    style = MaterialTheme.typography.titleSmall.tabularNumbers().copy(
                        fontWeight = if (showNotesTab) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (showNotesTab) tokens.accent else tokens.textSecondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }

        if (showNotesTab) {
            if (notes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无图钉笔记，长按漫画画面即可贴图钉留言或 OCR 查词",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(notes, key = { it.id }) { note ->
                        val loc = note.locator as? ComicLocator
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
                                        text = if (loc != null) "第 ${loc.pageIndex + 1} 页" else "漫画图钉",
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
                                            color = tokens.textSecondary,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = pageInput,
                    onValueChange = { raw -> pageInput = raw.filter { it.isDigit() }.take(6) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("输入 1~$totalPages") },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val parsed = pageInput.toIntOrNull() ?: return@Button
                        onJumpToPage((parsed - 1).coerceIn(0, (totalPages - 1).coerceAtLeast(0)))
                    },
                    shape = RoundedCornerShape(tokens.radii.cover),
                ) {
                    Text("跳转")
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 58.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(totalPages) { idx ->
                    val selected = idx == currentPageIndex
                    Surface(
                        modifier = Modifier.bounceClickable { onJumpToPage(idx) },
                        shape = RoundedCornerShape(tokens.radii.tag),
                        color = if (selected) tokens.accent else tokens.background,
                        border = BorderStroke(
                            width = if (selected) 0.dp else tokens.borderWidth,
                            color = if (selected) Color.Transparent else tokens.border,
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(vertical = 10.dp)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                                color = if (selected) tokens.onAccent else tokens.textPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
internal fun ComicMoreSheet(
    settings: EffectiveComicReaderSettings,
    onVolumeKeyChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onOrientationLockChange: (ScreenOrientationLock) -> Unit,
    onResetBookSettings: () -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "更多设置",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        SheetSwitchRow(
            title = "音量键翻页",
            subtitle = "自动遵循当前阅读方向（RTL / LTR / 条漫）",
            checked = settings.volumeKeyPageTurn,
            onCheckedChange = onVolumeKeyChange,
        )
        SheetSwitchRow(
            title = "保持屏幕常亮",
            subtitle = "阅读漫画时防止屏幕自动熄灭",
            checked = settings.keepScreenOn,
            onCheckedChange = onKeepScreenOnChange,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "屏幕方向锁定",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textPrimary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val locks = listOf(
                    ScreenOrientationLock.SYSTEM to "跟随系统",
                    ScreenOrientationLock.PORTRAIT to "竖屏",
                    ScreenOrientationLock.LANDSCAPE to "横屏",
                )
                locks.forEach { (lock, label) ->
                    val selected = lock == settings.screenOrientationLock
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .bounceClickable { onOrientationLockChange(lock) },
                        shape = CircleShape,
                        color = if (selected) tokens.accent else tokens.background,
                        border = BorderStroke(tokens.borderWidth, if (selected) tokens.accent else tokens.border),
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) tokens.onAccent else tokens.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onResetBookSettings,
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textPrimary),
        ) {
            Text("一键重置当前漫画设置")
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun SheetSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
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
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
