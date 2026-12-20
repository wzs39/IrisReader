package com.iris.reader.feature.source

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.LocalIrisTokens

@Composable
fun ExplorePlaceholderScreen(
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
                    text = "探索与插件",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "开放插件接口预览",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Policy,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "纯净空壳工具声明",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "IrisReader 是纯空壳本地阅读工具，不内置任何外部书源、站点 URL 或 API Key。M5 阶段将开放 OPDS / JSON / REST 插件接口供用户自行接入。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }

            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Extension,
                                contentDescription = null,
                                tint = tokens.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "预留插件协议（已在 :core:model 定义）",
                                style = MaterialTheme.typography.titleSmall,
                                color = tokens.textPrimary,
                            )
                        }
                        Text(
                            text = "• ContentSource + ContentPayload (Text / ImageList / FileStream)\n• external_sources Room 配置表（支持增量同步字段）\n• Tink / Android Keystore 加密凭证存储",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }
        }
    }
}
