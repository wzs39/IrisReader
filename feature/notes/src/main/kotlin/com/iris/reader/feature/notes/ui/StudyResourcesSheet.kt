package com.iris.reader.feature.notes.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.model.ImportedDictionary
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import com.iris.reader.feature.notes.mlkit.MlKitTranslationService
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyResourcesSheet(
    dictionaries: List<ImportedDictionary>,
    isImportingDictionary: Boolean,
    languagePacks: List<TranslationLanguagePack>,
    isLoadingLanguagePacks: Boolean,
    downloadingLangCodes: Set<String>,
    preferences: UserPreferences,
    onImportDictionaryZip: () -> Unit,
    onImportDictionaryFolder: () -> Unit,
    onToggleDictionaryEnabled: (id: String, enabled: Boolean) -> Unit,
    onMoveDictionaryUp: (id: String) -> Unit,
    onMoveDictionaryDown: (id: String) -> Unit,
    onDeleteDictionary: (id: String) -> Unit,
    onRefreshLanguagePacks: () -> Unit,
    onDownloadLanguagePack: (langCode: String) -> Unit,
    onDeleteLanguagePack: (langCode: String) -> Unit,
    onSelectTargetLanguage: (langCode: String) -> Unit,
    onToggleAutoTranslate: (enabled: Boolean) -> Unit,
    onSelectOcrScript: (script: OcrScript) -> Unit,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "词典与离线包管理",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.textPrimary,
            )

            // Section 1: StarDict Offline Dictionaries
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "StarDict 离线词典",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = "已导入 ${dictionaries.size} 本",
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = tokens.textSecondary,
                    )
                }

                if (dictionaries.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(tokens.radii.card),
                        color = tokens.background,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "当前未导入本地词典",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = "IrisReader 不内置版权词库，请自行导入标准 StarDict 三件套（.ifo + .idx + .dict / .dict.dz）。",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                } else {
                    dictionaries.forEachIndexed { index, dict ->
                        DictionaryItemCard(
                            dictionary = dict,
                            canMoveUp = index > 0,
                            canMoveDown = index < dictionaries.lastIndex,
                            onToggleEnabled = { onToggleDictionaryEnabled(dict.id, it) },
                            onMoveUp = { onMoveDictionaryUp(dict.id) },
                            onMoveDown = { onMoveDictionaryDown(dict.id) },
                            onDelete = { onDeleteDictionary(dict.id) },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onImportDictionaryZip,
                        enabled = !isImportingDictionary,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (isImportingDictionary) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("导入 ZIP 包", maxLines = 1)
                    }
                    Button(
                        onClick = onImportDictionaryFolder,
                        enabled = !isImportingDictionary,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isEInkMode) tokens.textPrimary else tokens.accent,
                            contentColor = if (isEInkMode) Color.White else tokens.onAccent,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("导入文件夹", maxLines = 1)
                    }
                }
            }

            HorizontalDivider(color = tokens.border, thickness = 1.dp)

            // Section 2: ML Kit Offline Translation & OCR Preferences
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "离线翻译与局部 OCR",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "目标翻译语言",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        items(MlKitTranslationService.COMMON_LANGUAGES, key = { it.first }) { (code, name) ->
                            val selected = preferences.translationTargetLanguage.equals(code, ignoreCase = true)
                            Surface(
                                shape = CircleShape,
                                color = if (selected) {
                                    if (isEInkMode) tokens.textPrimary else tokens.accent
                                } else {
                                    tokens.background
                                },
                                border = BorderStroke(tokens.borderWidth, if (selected) Color.Transparent else tokens.border),
                                modifier = Modifier.bounceClickable { onSelectTargetLanguage(code) },
                            ) {
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) {
                                        if (isEInkMode) Color.White else tokens.onAccent
                                    } else {
                                        tokens.textPrimary
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "查词未命中自动离线翻译",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = "仅使用已下载的本地 ML Kit 模型，绝不静默联网",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = preferences.autoTranslateOnLookupMiss,
                        onCheckedChange = onToggleAutoTranslate,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "默认局部 OCR 识别语种",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val scripts = listOf(
                            OcrScript.CHINESE to "中英混排",
                            OcrScript.JAPANESE to "日英（日漫）",
                            OcrScript.LATIN to "拉丁欧美",
                        )
                        scripts.forEach { (script, label) ->
                            val selected = preferences.ocrScript == script
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .bounceClickable { onSelectOcrScript(script) },
                                shape = CircleShape,
                                color = if (selected) tokens.accentSoft else tokens.background,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else tokens.borderWidth,
                                    color = if (selected) (if (isEInkMode) tokens.textPrimary else tokens.accent) else tokens.border,
                                ),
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
                                        color = tokens.textPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = tokens.border, thickness = 1.dp)

            // Section 3: Common Offline Language Packs
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "常用离线翻译语言包",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tokens.textPrimary,
                    )
                    IconButton(onClick = onRefreshLanguagePacks, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新语言包状态",
                            tint = tokens.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (isLoadingLanguagePacks && languagePacks.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                } else {
                    languagePacks.forEach { pack ->
                        val isDownloading = pack.languageCode in downloadingLangCodes
                        LanguagePackRow(
                            pack = pack,
                            isDownloading = isDownloading,
                            onDownload = { onDownloadLanguagePack(pack.languageCode) },
                            onDelete = { onDeleteLanguagePack(pack.languageCode) },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun DictionaryItemCard(
    dictionary: ImportedDictionary,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.background,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dictionary.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = tokens.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${dictionary.wordCount} 词 · ${formatBytes(dictionary.sizeBytes)}",
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = tokens.textSecondary,
                    )
                }
                Switch(
                    checked = dictionary.isEnabled,
                    onCheckedChange = onToggleEnabled,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = "提高优先级",
                        tint = if (canMoveUp) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "降低优先级",
                        tint = if (canMoveDown) tokens.textPrimary else tokens.textSecondary.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除词典",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguagePackRow(
    pack: TranslationLanguagePack,
    isDownloading: Boolean,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    Surface(
        shape = RoundedCornerShape(tokens.radii.cover),
        color = tokens.background,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${pack.displayName} (${pack.languageCode})",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = tokens.textPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (pack.isDownloaded) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (isEInkMode) tokens.textPrimary else tokens.accent,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "已下载 · 离线可用",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                        )
                    } else {
                        Text(
                            text = if (isDownloading) "正在下载…" else "未下载",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }

            when {
                isDownloading -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )

                pack.isDownloaded -> IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除语言包",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }

                else -> OutlinedButton(
                    onClick = onDownload,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp),
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("下载", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
