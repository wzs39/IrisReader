package com.iris.reader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.iris.reader.core.ui.components.EditorialCoverGenerator
import com.iris.reader.core.ui.components.GlassHudSurface
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import kotlin.math.roundToInt

@Composable
fun ReaderPlaceholderScreen(
    viewModel: ReaderPlaceholderViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current
    val book by viewModel.book.collectAsStateWithLifecycle()

    MeshGlowBackground(
        dominantColorHexString = book?.dominantColorHex,
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassHudSurface(
                    modifier = Modifier
                        .size(40.dp)
                        .bounceClickable(onClick = onBack),
                    shape = RoundedCornerShape(tokens.radii.cover),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBackIosNew,
                            contentDescription = "返回书架",
                            tint = tokens.textPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = "M0 占位阅读页",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )
            }

            val current = book
            if (current == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "未找到该书籍记录",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
            } else {
                val percent = (current.progress.coerceIn(0f, 1f) * 100f).roundToInt()
                val minutes = current.totalReadingMillis / 60_000L

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 4.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(tokens.radii.tag),
                            color = tokens.accentSoft,
                        ) {
                            Text(
                                text = EditorialCoverGenerator.formatBadgeLabel(current.format),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = tokens.textPrimary,
                        )

                        Text(
                            text = "指纹前 12 位：${current.fileFingerprint.take(12)}",
                            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                            color = tokens.textSecondary,
                        )

                        Text(
                            text = "当前进度：$percent%   ·   累计阅读：$minutes 分钟",
                            style = MaterialTheme.typography.titleSmall.tabularNumbers(),
                            color = tokens.textPrimary,
                        )

                        LinearProgressIndicator(
                            progress = { current.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                            trackColor = tokens.accentSoft,
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "lastLocatorJson",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(tokens.radii.cover),
                            color = tokens.background,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Text(
                                text = current.lastLocatorJson ?: "（暂无定位器记录）",
                                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                color = tokens.textPrimary,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }

                Button(
                    onClick = viewModel::simulateReadProgressStep,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                        contentColor = if (tokens.isEInkMode) Color.White else tokens.onAccent,
                    ),
                ) {
                    Text("模拟阅读 +10%（验证 Hero 卡片实时更新）")
                }

                Text(
                    text = "提示：PDF / 漫画格式将在 M2 / M3 阶段接入真实渲染引擎。",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }
        }
    }
}
