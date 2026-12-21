package com.iris.reader.feature.notes.poster

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.feature.notes.export.ExportFileSharer
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuotePosterSheet(
    baseContent: QuotePosterContent,
    onDismiss: () -> Unit,
    onFeedback: (String) -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTemplate by remember { mutableStateOf(QuotePosterTemplate.CLOUD_POLAROID) }
    var includeComment by remember(baseContent.commentText) {
        mutableStateOf(baseContent.commentText.isNotBlank())
    }
    var showSourceLocation by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }

    val previewContent = remember(baseContent, includeComment, showSourceLocation) {
        baseContent.copy(
            includeComment = includeComment,
            showSourceLocation = showSourceLocation,
        )
    }
    val accentArgb = remember(tokens.accent) { tokens.accent.toArgb().toLong() and 0xFFFFFFFFL }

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "生成书摘海报",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.textPrimary,
            )

            // Live proportional preview card
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                QuotePosterPreviewCard(
                    content = previewContent,
                    template = selectedTemplate,
                    accentColorArgb = accentArgb,
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .aspectRatio(0.74f),
                )
            }

            // 3 template switcher pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuotePosterTemplate.entries.forEach { tpl ->
                    val selected = tpl == selectedTemplate
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .bounceClickable { selectedTemplate = tpl },
                        shape = RoundedCornerShape(tokens.radii.cover),
                        color = if (selected) tokens.accentSoft else tokens.background,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else tokens.borderWidth,
                            color = if (selected) (if (isEInkMode) tokens.textPrimary else tokens.accent) else tokens.border,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = tpl.displayName,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = tokens.textPrimary,
                                maxLines = 1,
                            )
                            Text(
                                text = tpl.subtitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = tokens.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Options
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (baseContent.commentText.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "包含我的批注",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textPrimary,
                        )
                        Switch(
                            checked = includeComment,
                            onCheckedChange = { includeComment = it },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "显示出处位置",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textPrimary,
                    )
                    Switch(
                        checked = showSourceLocation,
                        onCheckedChange = { showSourceLocation = it },
                    )
                }
            }

            // Save & share buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        if (isExporting) return@OutlinedButton
                        scope.launch {
                            isExporting = true
                            val result = QuotePosterRenderer.saveToGallery(
                                context = context,
                                content = previewContent,
                                template = selectedTemplate,
                                accentColorArgb = accentArgb,
                            )
                            isExporting = false
                            result.onSuccess { msg -> onFeedback(msg) }
                                .onFailure { err -> onFeedback("保存海报失败：${err.message ?: "未知错误"}") }
                        }
                    },
                    enabled = !isExporting,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f),
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("保存到相册")
                }

                Button(
                    onClick = {
                        if (isExporting) return@Button
                        scope.launch {
                            isExporting = true
                            val result = QuotePosterRenderer.writeShareablePng(
                                context = context,
                                content = previewContent,
                                template = selectedTemplate,
                                accentColorArgb = accentArgb,
                            )
                            isExporting = false
                            result.onSuccess { uri ->
                                runCatching {
                                    ExportFileSharer.launchShareIntent(
                                        context = context,
                                        uri = uri,
                                        mimeType = "image/png",
                                        chooserTitle = "分享书摘海报",
                                    )
                                }.onFailure { err ->
                                    onFeedback("拉起分享失败：${err.message ?: "未知错误"}")
                                }
                            }.onFailure { err ->
                                onFeedback("生成分享图片失败：${err.message ?: "未知错误"}")
                            }
                        }
                    },
                    enabled = !isExporting,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isEInkMode) tokens.textPrimary else tokens.accent,
                        contentColor = if (isEInkMode) Color.White else tokens.onAccent,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("分享海报")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun QuotePosterPreviewCard(
    content: QuotePosterContent,
    template: QuotePosterTemplate,
    accentColorArgb: Long,
    modifier: Modifier = Modifier,
) {
    val palette = remember(template, accentColorArgb) {
        QuotePosterLayoutSpec.paletteFor(template, accentColorArgb)
    }
    val mildliner = remember(content.highlightColorKey, palette.isDark) {
        Color(QuotePosterLayoutSpec.mildlinerArgb(content.highlightColorKey, palette.isDark))
    }
    val bgBrush = remember(palette, mildliner, template) {
        when (template) {
            QuotePosterTemplate.CLOUD_POLAROID -> Brush.linearGradient(
                listOf(Color(palette.glowArgb), Color(palette.backgroundArgb), mildliner.copy(alpha = 0.25f)),
            )
            QuotePosterTemplate.EDITORIAL_MAGAZINE -> Brush.verticalGradient(
                listOf(Color(palette.backgroundArgb), Color(palette.backgroundArgb)),
            )
            QuotePosterTemplate.OBSIDIAN_GLOW -> Brush.linearGradient(
                listOf(Color(palette.glowArgb).copy(alpha = 0.35f), Color(palette.backgroundArgb), mildliner.copy(alpha = 0.16f)),
            )
        }
    }
    val cardShape = when (template) {
        QuotePosterTemplate.CLOUD_POLAROID -> RoundedCornerShape(18.dp)
        QuotePosterTemplate.EDITORIAL_MAGAZINE -> RoundedCornerShape(4.dp)
        QuotePosterTemplate.OBSIDIAN_GLOW -> RoundedCornerShape(16.dp)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bgBrush)
            .border(1.dp, Color(palette.borderArgb), RoundedCornerShape(16.dp))
            .padding(18.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = cardShape,
            color = Color(palette.cardArgb),
            border = BorderStroke(1.dp, Color(palette.borderArgb)),
            shadowElevation = if (template == QuotePosterTemplate.CLOUD_POLAROID) 4.dp else 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (template) {
                        QuotePosterTemplate.CLOUD_POLAROID -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(mildliner, CircleShape),
                            )
                            Text(
                                text = "READING NOTE",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(palette.textSecondaryArgb),
                                letterSpacing = 1.sp,
                            )
                        }

                        QuotePosterTemplate.EDITORIAL_MAGAZINE -> Text(
                            text = "“",
                            fontSize = 36.sp,
                            lineHeight = 30.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            color = Color(palette.accentArgb),
                        )

                        QuotePosterTemplate.OBSIDIAN_GLOW -> Surface(
                            shape = CircleShape,
                            color = mildliner.copy(alpha = 0.2f),
                        ) {
                            Text(
                                text = "EXCERPT",
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                color = mildliner,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(68.dp)
                                .clip(CircleShape)
                                .background(mildliner),
                        )
                        Text(
                            text = content.quoteText.ifBlank { "无摘录内容" },
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontFamily = if (template == QuotePosterTemplate.EDITORIAL_MAGAZINE) {
                                FontFamily.Serif
                            } else {
                                FontFamily.SansSerif
                            },
                            color = Color(palette.textPrimaryArgb),
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (content.includeComment && content.commentText.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (palette.isDark) Color.White.copy(alpha = 0.08f) else Color(0x0A18191C),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = content.commentText,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = Color(palette.textSecondaryArgb),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HorizontalDivider(color = Color(palette.borderArgb), thickness = 1.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "《${content.bookTitle.ifBlank { "IrisReader" }}》",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(palette.textPrimaryArgb),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = buildList {
                                if (content.bookAuthor.isNotBlank()) add(content.bookAuthor)
                                if (content.showSourceLocation && content.locatorLabel.isNotBlank()) {
                                    add(content.locatorLabel)
                                }
                            }.joinToString(" · ")
                            if (sub.isNotEmpty()) {
                                Text(
                                    text = sub,
                                    fontSize = 8.sp,
                                    color = Color(palette.textSecondaryArgb),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "IrisReader",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(palette.textSecondaryArgb).copy(alpha = 0.72f),
                        )
                    }
                }
            }
        }
    }
}
