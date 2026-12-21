package com.iris.reader.core.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.reader.core.model.LookupSource
import com.iris.reader.core.model.StudyLookupOutcome
import com.iris.reader.core.model.TranslationResult
import com.iris.reader.core.ui.theme.IrisMotionSpec
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable

data class WordLookupBubbleState(
    val word: String,
    val sentenceContext: String = "",
    val isLoading: Boolean = false,
    val lookupOutcome: StudyLookupOutcome? = null,
    val sentenceTranslation: TranslationResult? = null,
    val isTranslatingSentence: Boolean = false,
    val downloadingLangCode: String? = null,
    val isSavedInVocab: Boolean = false,
)

@Composable
fun WordLookupBubble(
    state: WordLookupBubbleState,
    onDismiss: () -> Unit,
    onToggleSaveVocab: () -> Unit,
    onTranslateSentence: () -> Unit,
    onDownloadLanguagePack: (langCode: String) -> Unit,
    onOpenAnnotationEditor: () -> Unit,
    onCopyWord: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val outcome = state.lookupOutcome
    val displayWord = outcome?.matchedWord?.takeIf { it.isNotBlank() } ?: state.word
    val primaryPhonetic = outcome?.entries?.firstOrNull { !it.phonetic.isNullOrBlank() }?.phonetic
    val sourceLabel = when (outcome?.source) {
        LookupSource.OFFLINE_STARDICT -> outcome.entries.firstOrNull()?.dictionaryName?.take(12) ?: "离线词典"
        LookupSource.OFFLINE_TRANSLATION -> "离线翻译"
        LookupSource.AI_CONTEXT -> "AI 释义"
        LookupSource.NOT_FOUND -> "未命中"
        null -> if (state.isLoading) "检索中" else "查词"
    }

    GlassHudSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.radii.noteBubble),
        shadowElevation = if (isEInkMode) 0.dp else 10.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header row: word, phonetic, source pill, save star, close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = displayWord,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = tokens.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(tokens.radii.tag),
                            color = if (isEInkMode) tokens.card else tokens.accentSoft,
                            border = if (isEInkMode) BorderStroke(1.dp, tokens.border) else null,
                        ) {
                            Text(
                                text = sourceLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                            )
                        }
                    }
                    if (!primaryPhonetic.isNullOrBlank()) {
                        Text(
                            text = primaryPhonetic,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Icon(
                    imageVector = if (state.isSavedInVocab) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (state.isSavedInVocab) "移出生词本" else "收藏生词",
                    tint = if (state.isSavedInVocab && !isEInkMode) tokens.accent else tokens.textPrimary,
                    modifier = Modifier
                        .size(34.dp)
                        .bounceClickable(onClick = onToggleSaveVocab)
                        .padding(6.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = tokens.textSecondary,
                    modifier = Modifier
                        .size(34.dp)
                        .bounceClickable(onClick = onDismiss)
                        .padding(6.dp),
                )
            }

            // Scrollable definitions & translation body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    state.isLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 8.dp),
                        ) {
                            if (!isEInkMode) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = tokens.accent,
                                )
                            }
                            Text(
                                text = "正在查询离线词典…",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }

                    outcome != null && outcome.entries.isNotEmpty() -> {
                        outcome.entries.forEachIndexed { idx, entry ->
                            if (idx > 0) {
                                HorizontalDivider(color = tokens.border, thickness = 0.8.dp)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (outcome.entries.size > 1) {
                                    Text(
                                        text = entry.dictionaryName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textSecondary,
                                    )
                                }
                                Text(
                                    text = entry.definition,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                    color = tokens.textPrimary,
                                )
                            }
                        }
                    }

                    else -> {
                        val missTr = outcome?.translation
                        if (missTr is TranslationResult.ModelNotDownloaded) {
                            ModelDownloadPrompt(
                                missing = missTr,
                                downloadingLangCode = state.downloadingLangCode,
                                onDownload = onDownloadLanguagePack,
                            )
                        } else if (missTr is TranslationResult.Failed) {
                            Text(
                                text = missTr.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        } else {
                            Text(
                                text = "离线词典未命中该词条，可尝试翻译原句或导入 StarDict 词典。",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                }

                // Sentence translation section
                AnimatedVisibility(
                    visible = state.isTranslatingSentence || state.sentenceTranslation != null,
                    enter = fadeIn(IrisMotionSpec.bouncySpring(isEInkMode)),
                    exit = fadeOut(IrisMotionSpec.bouncySpring(isEInkMode)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = if (isEInkMode) tokens.card else tokens.background.copy(alpha = 0.72f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .padding(10.dp),
                    ) {
                        when {
                            state.isTranslatingSentence -> {
                                Text(
                                    text = "正在离线翻译原句…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }

                            state.sentenceTranslation is TranslationResult.Success -> {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "原句离线译文",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textSecondary,
                                    )
                                    Text(
                                        text = state.sentenceTranslation.translatedText,
                                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                        color = tokens.textPrimary,
                                    )
                                }
                            }

                            state.sentenceTranslation is TranslationResult.ModelNotDownloaded -> {
                                ModelDownloadPrompt(
                                    missing = state.sentenceTranslation,
                                    downloadingLangCode = state.downloadingLangCode,
                                    onDownload = onDownloadLanguagePack,
                                )
                            }

                            state.sentenceTranslation is TranslationResult.UnsupportedLanguage -> {
                                Text(
                                    text = "暂不支持离线翻译语言：${state.sentenceTranslation.lang}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }

                            state.sentenceTranslation is TranslationResult.Failed -> {
                                Text(
                                    text = state.sentenceTranslation.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }

                            else -> Unit
                        }
                    }
                }
            }

            HorizontalDivider(color = tokens.border, thickness = 0.8.dp)

            // Compact bottom action bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BubbleActionChip(
                    icon = Icons.Rounded.BookmarkAdd,
                    label = "高亮/批注",
                    onClick = onOpenAnnotationEditor,
                )
                BubbleActionChip(
                    icon = Icons.Rounded.Translate,
                    label = "翻译原句",
                    onClick = onTranslateSentence,
                )
                BubbleActionChip(
                    icon = Icons.Rounded.ContentCopy,
                    label = "复制",
                    onClick = onCopyWord,
                )
            }
        }
    }
}

@Composable
private fun ModelDownloadPrompt(
    missing: TranslationResult.ModelNotDownloaded,
    downloadingLangCode: String?,
    onDownload: (String) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val targetCode = missing.sourceLang.ifBlank { missing.targetLang }
    val isDownloading = downloadingLangCode == targetCode

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "离线翻译需要先下载语言包（${missing.sourceLang} → ${missing.targetLang}）",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.textSecondary,
        )
        Surface(
            modifier = Modifier.bounceClickable(enabled = !isDownloading) { onDownload(targetCode) },
            shape = CircleShape,
            color = if (isEInkMode) tokens.card else tokens.accentSoft,
            border = BorderStroke(tokens.borderWidth, if (isEInkMode) tokens.border else tokens.accent.copy(alpha = 0.4f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isDownloading && !isEInkMode) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = tokens.accent,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = if (isEInkMode) tokens.textPrimary else tokens.accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = if (isDownloading) "下载中…" else "下载 $targetCode 离线语言包",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                )
            }
        }
    }
}

@Composable
private fun BubbleActionChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    Row(
        modifier = Modifier
            .bounceClickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tokens.textPrimary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = tokens.textPrimary,
        )
    }
}
