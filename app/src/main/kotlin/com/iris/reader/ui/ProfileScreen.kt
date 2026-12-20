package com.iris.reader.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.reader.BuildConfig
import com.iris.reader.LocalCrashLogger
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.AccentTheme
import com.iris.reader.core.ui.components.MeshGlowBackground
import com.iris.reader.core.ui.theme.IrisColorTokens
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable
import com.iris.reader.core.ui.theme.tabularNumbers
import kotlinx.coroutines.launch

private val ACCENT_LABELS = mapOf(
    AccentTheme.SEA_SALT_BLUE to "海盐蓝",
    AccentTheme.SODA_MINT to "薄荷青",
    AccentTheme.TARO_NEBULA to "香芋紫",
    AccentTheme.PEACH_POP to "元气粉",
)

@Composable
fun ProfileScreen(
    preferences: UserPreferences,
    preferencesRepository: UserPreferencesRepository,
    onOpenAiPreview: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val crashCount = remember { LocalCrashLogger.crashLogCount(context) }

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
                    text = "我的与外观",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = tokens.textPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "实时预览换肤、深浅色与全局 E-Ink 模式",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
            }

            // 4 AccentTheme dots
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "轻多巴胺主题色",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround,
                        ) {
                            AccentTheme.entries.forEach { theme ->
                                val selected = preferences.accentTheme == theme
                                val dotColor = IrisColorTokens.accentColor(theme, darkTheme = tokens.isDark)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.bounceClickable {
                                        scope.launch {
                                            preferencesRepository.setUseDynamicColor(false)
                                            preferencesRepository.setAccentTheme(theme)
                                        }
                                    },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                            .then(
                                                if (selected) {
                                                    Modifier.border(3.dp, tokens.textPrimary, CircleShape)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = ACCENT_LABELS[theme].orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) tokens.textPrimary else tokens.textSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dark mode override selector
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "深浅色外观",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = tokens.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                null to "跟随系统",
                                false to "浅色",
                                true to "深色",
                            ).forEach { (value, label) ->
                                val selected = preferences.darkModeOverride == value
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .bounceClickable {
                                            scope.launch { preferencesRepository.setDarkModeOverride(value) }
                                        },
                                    shape = CircleShape,
                                    color = when {
                                        selected && tokens.isEInkMode -> tokens.textPrimary
                                        selected -> tokens.accent
                                        else -> tokens.background
                                    },
                                    border = BorderStroke(
                                        width = tokens.borderWidth,
                                        color = if (selected) Color.Transparent else tokens.border,
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = when {
                                                selected && tokens.isEInkMode -> Color.White
                                                selected -> tokens.onAccent
                                                else -> tokens.textSecondary
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic color & E-Ink switches
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Android 动态取色",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        "跟随系统壁纸生成强调色"
                                    } else {
                                        "当前系统低于 Android 12，将使用预设主题色"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }
                            Switch(
                                checked = preferences.useDynamicColor,
                                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !preferences.isEInkMode,
                                onCheckedChange = { enabled ->
                                    scope.launch { preferencesRepository.setUseDynamicColor(enabled) }
                                },
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "全局 E-Ink 墨水屏模式",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "关闭全部动效与弥散阴影，切为纯白 + 实线描边",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }
                            Switch(
                                checked = preferences.isEInkMode,
                                onCheckedChange = { enabled ->
                                    scope.launch { preferencesRepository.setEInkMode(enabled) }
                                },
                            )
                        }
                    }
                }
            }

            // AI preview entry
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .bounceClickable(onClick = onOpenAiPreview),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                    shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = tokens.accent,
                            )
                            Column {
                                Text(
                                    text = "AI 伴读工作台预览",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = tokens.textPrimary,
                                )
                                Text(
                                    text = "BYOK 多槽接口与宽屏双栏占位（M5）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = tokens.textSecondary,
                        )
                    }
                }
            }

            // Version & local crash log status
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(tokens.radii.card),
                    color = tokens.card,
                    border = BorderStroke(tokens.borderWidth, tokens.border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "版本 ${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                            color = tokens.textSecondary,
                        )
                        Text(
                            text = "本地脱敏崩溃日志：$crashCount 份",
                            style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                            color = tokens.textSecondary,
                        )
                    }
                }
            }
        }
    }
}
