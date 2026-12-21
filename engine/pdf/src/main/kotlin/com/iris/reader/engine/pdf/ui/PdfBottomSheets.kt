package com.iris.reader.engine.pdf.ui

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
import com.iris.reader.core.datastore.EffectivePdfReaderSettings
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfCropMargins
import com.iris.reader.core.model.PdfLocator
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.ui.reader.ReadingGestureZone
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import com.iris.reader.engine.pdf.model.PdfOutlineItem
import kotlin.math.roundToInt

@Composable
internal fun PdfOutlineJumpSheet(
    totalPages: Int,
    currentPageIndex: Int,
    outline: List<PdfOutlineItem>,
    onJumpToPage: (Int) -> Unit,
    notes: List<NoteAnnotation> = emptyList(),
    onSelectNote: (NoteAnnotation) -> Unit = {},
) {
    val tokens = LocalIrisTokens.current
    var pageInput by remember(currentPageIndex) { mutableStateOf((currentPageIndex + 1).toString()) }
    var showNotesTab by remember { mutableStateOf(false) }
    val flattened = remember(outline) { flattenOutline(outline) }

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
                    text = "目录 ($totalPages)",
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

        if (showNotesTab) {
            if (notes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无笔记，长按页面查词或贴区域便签吧",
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
                        val loc = note.locator as? PdfLocator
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
                                        text = if (loc != null) "第 ${loc.pageIndex + 1} 页" else "PDF 批注",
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

            if (flattened.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "该 PDF 未内置目录大纲，可直接使用上方页码快跳。",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textSecondary,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(flattened) { item ->
                        val selected = item.pageIndex == currentPageIndex
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bounceClickable { onJumpToPage(item.pageIndex) },
                            shape = RoundedCornerShape(tokens.radii.tag),
                            color = if (selected) tokens.accentSoft else Color.Transparent,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = (12 + item.level.coerceAtMost(4) * 16).dp,
                                        end = 12.dp,
                                        top = 10.dp,
                                        bottom = 10.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (selected || item.level == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                    color = if (selected) tokens.accent else tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "P.${item.pageIndex + 1}",
                                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                                    color = tokens.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
internal fun PdfLayoutCropSheet(
    settings: EffectivePdfReaderSettings,
    currentMargins: PdfCropMargins,
    currentParityIsOdd: Boolean,
    hasCustomCrop: Boolean,
    onSelectMode: (PdfReadingMode) -> Unit,
    onDualColumnOverlapChange: (Float) -> Unit,
    onUpdateCurrentParityCrop: (PdfCropMargins) -> Unit,
    onClearCustomCrop: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    var showFineCrop by remember { mutableStateOf(hasCustomCrop) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "版式与奇偶切边",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val modes = listOf(
                PdfReadingMode.ORIGINAL to "原版",
                PdfReadingMode.AUTO_CROP to "自动切白边",
                PdfReadingMode.DUAL_COLUMN to "双栏 Z 字",
            )
            modes.forEach { (mode, label) ->
                val selected = mode == settings.readingMode
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .bounceClickable { onSelectMode(mode) },
                    shape = CircleShape,
                    color = if (selected) tokens.accent else tokens.background,
                    border = BorderStroke(tokens.borderWidth, if (selected) tokens.accent else tokens.border),
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 9.dp),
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

        if (settings.readingMode == PdfReadingMode.DUAL_COLUMN) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "双栏垂直重叠防截断",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = "${(settings.dualColumnOverlap * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium.tabularNumbers(),
                        color = tokens.textSecondary,
                    )
                }
                Slider(
                    value = settings.dualColumnOverlap.coerceIn(0.05f, 0.20f),
                    onValueChange = onDualColumnOverlapChange,
                    valueRange = 0.05f..0.20f,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val parityText = if (currentParityIsOdd) "当前微调：奇数页" else "当前微调：偶数页"
            Text(
                text = parityText,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = tokens.textPrimary,
            )
            OutlinedButton(
                onClick = { showFineCrop = !showFineCrop },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                modifier = Modifier.height(28.dp),
            ) {
                Text(if (showFineCrop) "收起微调" else "展开微调", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (showFineCrop) {
            MarginSliderRow("左边距", currentMargins.left, 0f..0.35f) {
                onUpdateCurrentParityCrop(currentMargins.copy(left = it.coerceAtMost(currentMargins.right - 0.30f)))
            }
            MarginSliderRow("右边距", 1f - currentMargins.right, 0f..0.35f) {
                onUpdateCurrentParityCrop(currentMargins.copy(right = (1f - it).coerceAtLeast(currentMargins.left + 0.30f)))
            }
            MarginSliderRow("上边距", currentMargins.top, 0f..0.25f) {
                onUpdateCurrentParityCrop(currentMargins.copy(top = it.coerceAtMost(currentMargins.bottom - 0.30f)))
            }
            MarginSliderRow("下边距", 1f - currentMargins.bottom, 0f..0.25f) {
                onUpdateCurrentParityCrop(currentMargins.copy(bottom = (1f - it).coerceAtLeast(currentMargins.top + 0.30f)))
            }
            OutlinedButton(
                onClick = onClearCustomCrop,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
            ) {
                Text("恢复自动奇偶页切边")
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
internal fun PdfFilterBrightnessSheet(
    settings: EffectivePdfReaderSettings,
    brightnessOverride: Float?,
    onSelectFilter: (PdfColorFilterMode) -> Unit,
    onFollowSystemDarkChange: (Boolean) -> Unit,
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
            text = "护眼滤镜与亮度",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val filters = listOf(
                Triple(PdfColorFilterMode.ORIGINAL, "原色", Color(0xFFFFFFFF)),
                Triple(PdfColorFilterMode.NIGHT_SOFT_INVERT, "墨夜反色", Color(0xFF1D1D1D)),
                Triple(PdfColorFilterMode.PARCHMENT_WARM, "羊皮暖色", Color(0xFFF2E5C7)),
                Triple(PdfColorFilterMode.HIGH_CONTRAST_EINK, "高对比", Color(0xFFE5E7EB)),
            )
            filters.forEach { (mode, label, swatchColor) ->
                val selected = mode == settings.colorFilterMode
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.bounceClickable { onSelectFilter(mode) },
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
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
                                tint = if (mode == PdfColorFilterMode.NIGHT_SOFT_INVERT) Color.White else Color(0xFF1F2329),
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

        PdfSwitchRow(
            title = "跟随系统深色自动反色",
            subtitle = "原色模式下进入系统深色时自动启用墨夜柔和反色",
            checked = settings.followSystemDarkFilter,
            onCheckedChange = onFollowSystemDarkChange,
        )

        Column {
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
                    onBrightnessChange(value.coerceIn(ReadingGestureZone.MIN_BRIGHTNESS, ReadingGestureZone.MAX_BRIGHTNESS))
                },
                valueRange = ReadingGestureZone.MIN_BRIGHTNESS..ReadingGestureZone.MAX_BRIGHTNESS,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
internal fun PdfMoreSheet(
    settings: EffectivePdfReaderSettings,
    singleTapWordLookup: Boolean,
    isEncrypted: Boolean,
    onVolumeKeyChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onSingleTapLookupChange: (Boolean) -> Unit,
    onOrientationLockChange: (ScreenOrientationLock) -> Unit,
    onClearSavedPassword: () -> Unit,
    onResetBookSettings: () -> Unit,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "更多设置",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.textPrimary,
        )

        PdfSwitchRow("音量键翻页", "双栏模式下自动按 Z 字分栏步进", settings.volumeKeyPageTurn, onVolumeKeyChange)
        PdfSwitchRow("保持屏幕常亮", "看教材与推导公式时防止熄屏", settings.keepScreenOn, onKeepScreenOnChange)
        PdfSwitchRow("单点查词", "开启后轻点英文论文单词直接查词", singleTapWordLookup, onSingleTapLookupChange)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                ScreenOrientationLock.SYSTEM to "跟随系统",
                ScreenOrientationLock.PORTRAIT to "竖屏",
                ScreenOrientationLock.LANDSCAPE to "横屏",
            ).forEach { (lock, label) ->
                val selected = lock == settings.screenOrientationLock
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .bounceClickable { onOrientationLockChange(lock) },
                    shape = CircleShape,
                    color = if (selected) tokens.accent else tokens.background,
                    border = BorderStroke(tokens.borderWidth, if (selected) tokens.accent else tokens.border),
                ) {
                    Box(modifier = Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) tokens.onAccent else tokens.textPrimary,
                        )
                    }
                }
            }
        }

        if (isEncrypted) {
            OutlinedButton(
                onClick = onClearSavedPassword,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
            ) {
                Text("清除已保存密码")
            }
        }

        OutlinedButton(
            onClick = onResetBookSettings,
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.textPrimary),
        ) {
            Text("一键重置当前书排版")
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun MarginSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = tokens.textSecondary,
            modifier = Modifier.width(44.dp),
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${(value * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall.tabularNumbers(),
            color = tokens.textSecondary,
            modifier = Modifier.width(34.dp),
        )
    }
}

@Composable
private fun PdfSwitchRow(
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
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun flattenOutline(items: List<PdfOutlineItem>): List<PdfOutlineItem> {
    val out = ArrayList<PdfOutlineItem>()
    for (item in items) {
        out.add(item)
        if (item.children.isNotEmpty()) {
            out.addAll(flattenOutline(item.children))
        }
    }
    return out
}
