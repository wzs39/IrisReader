package com.iris.reader.feature.shelf.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import com.iris.reader.feature.shelf.ingest.AiPromptTemplate
import com.iris.reader.feature.shelf.ingest.LanServerState

@Composable
fun LanIngestBottomSheetContent(
    state: LanServerState,
    onToggleServer: (Boolean) -> Unit,
    onRefreshToken: () -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "局域网 Wi-Fi 传书 & AI 推送",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )
                Text(
                    text = if (state.isRunning) "服务运行中 · 仅限当前局域网" else "开启后可从电脑浏览器或 curl 直接推送",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
                checked = state.isRunning,
                onCheckedChange = onToggleServer,
            )
        }

        if (!state.errorMessage.isNullOrBlank()) {
            Text(
                text = state.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (state.isRunning) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(tokens.radii.card),
                color = tokens.background,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "访问地址",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            Text(
                                text = state.baseUrl,
                                style = MaterialTheme.typography.titleSmall.tabularNumbers().copy(fontWeight = FontWeight.Bold),
                                color = tokens.accent,
                            )
                        }
                        Surface(
                            modifier = Modifier.bounceClickable { onCopyText("服务地址", state.baseUrl) },
                            shape = CircleShape,
                            color = tokens.accentSoft,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "复制地址",
                                    tint = tokens.accent,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "复制",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.accent,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = "安全 PIN 码（X-Iris-Token）",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            Text(
                                text = state.token,
                                style = MaterialTheme.typography.headlineMedium.tabularNumbers().copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 4.sp,
                                ),
                                color = tokens.textPrimary,
                            )
                        }
                        Surface(
                            modifier = Modifier.bounceClickable(onClick = onRefreshToken),
                            shape = CircleShape,
                            color = tokens.card,
                            border = BorderStroke(tokens.borderWidth, tokens.border),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "刷新 PIN",
                                    tint = tokens.textPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "刷新 PIN",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = tokens.textPrimary,
                                )
                            }
                        }
                    }

                    Text(
                        text = buildString {
                            append("本次已接收 ")
                            append(state.receivedCount)
                            append(" 份")
                            if (!state.lastReceivedTitle.isNullOrBlank()) {
                                append(" · 最新：《")
                                append(state.lastReceivedTitle)
                                append("》")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                        color = tokens.textSecondary,
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val curl = """curl -X POST "${state.baseUrl}/api/v1/ingest" -H "X-Iris-Token: ${state.token}" -H "Content-Type: application/json" -d '{"title":"AI 讲义","slug":"demo-note","content":"# 你好 IrisReader"}'"""
                    onCopyText("curl 推送命令", curl)
                },
                shape = CircleShape,
                border = BorderStroke(tokens.borderWidth, tokens.border),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Terminal,
                    contentDescription = null,
                    tint = tokens.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("复制 curl 推送命令", color = tokens.textPrimary)
            }
        }

        Button(
            onClick = { onCopyText("给 AI 的排版提示词", AiPromptTemplate.STUDY_CONTENT_PROMPT) },
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (tokens.isEInkMode) tokens.textPrimary else tokens.accent,
                contentColor = if (tokens.isEInkMode) Color.White else tokens.onAccent,
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("复制「给 AI 的排版提示词」")
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}
