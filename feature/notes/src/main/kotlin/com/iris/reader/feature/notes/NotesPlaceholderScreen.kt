package com.iris.reader.feature.notes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.tabularNumbers

@Composable
fun NotesPlaceholderScreen(
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current

    MeshGlowBackground(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "笔记与生词",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "统一管理高亮摘录、漫画图钉、教材批注与生词本（M4 里程碑落地）",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BentoStatCard(
                        icon = Icons.Rounded.BookmarkBorder,
                        label = "高亮与便签",
                        value = "0",
                        modifier = Modifier.weight(1f),
                    )
                    BentoStatCard(
                        icon = Icons.Rounded.Translate,
                        label = "生词卡片",
                        value = "0",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        color = tokens.accentSoft,
                                        shape = RoundedCornerShape(tokens.radii.tag),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoGraph,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Text(
                                text = "Mildliner 双模式高亮色盘已就绪",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("lemon", "mint", "soda_blue", "peach", "lilac").forEach { key ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(
                                            color = tokens.highlightFor(key),
                                            shape = RoundedCornerShape(tokens.radii.tag),
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoStatCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.radii.card),
        color = tokens.card,
        border = BorderStroke(tokens.borderWidth, tokens.border),
        shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tokens.accent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.displaySmall.tabularNumbers(),
                color = tokens.textPrimary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textSecondary,
            )
        }
    }
}
