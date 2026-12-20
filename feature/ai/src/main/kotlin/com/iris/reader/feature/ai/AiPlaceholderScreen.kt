package com.iris.reader.feature.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.reader.core.model.AiSlot
import com.iris.reader.core.ui.components.AdaptiveSplitPane
import com.iris.reader.core.ui.components.GlassHudSurface
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable

@Composable
fun AiPlaceholderScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current

    MeshGlowBackground(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(16.dp),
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
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBackIosNew,
                            contentDescription = "返回",
                            tint = tokens.textPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = "AI 伴读工作台（M5 预览）",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            AdaptiveSplitPane(
                primaryPane = {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.radii.card),
                        color = tokens.card,
                        border = BorderStroke(tokens.borderWidth, tokens.border),
                        shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = tokens.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "BYOK OpenAI 兼容分槽接口",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.textPrimary,
                                )
                            }
                            Text(
                                text = "当前阶段不发起任何网络请求，API Key 将通过 Tink + Android Keystore 本地加密保存。",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                            AiSlot.entries.forEach { slot ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(tokens.radii.cover),
                                    color = tokens.background,
                                    border = BorderStroke(tokens.borderWidth, tokens.border),
                                ) {
                                    Text(
                                        text = "${slot.name} · 待配置（M5 开放）",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = tokens.textSecondary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }
                },
                secondaryPane = {
                    GlassHudSurface(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 12.dp),
                        shape = RoundedCornerShape(tokens.radii.card),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "AI 交互画板（宽屏分屏区）",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "M5 将在此承载解释卡片、互动 HTML 与分镜预览",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                },
            )
        }
    }
}
