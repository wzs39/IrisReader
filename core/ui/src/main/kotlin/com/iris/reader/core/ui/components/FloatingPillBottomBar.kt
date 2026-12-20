package com.iris.reader.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iris.reader.core.ui.theme.IrisMotionSpec
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable

enum class IrisMainTab(
    val label: String,
    val icon: ImageVector,
) {
    SHELF("书架", Icons.Rounded.AutoStories),
    NOTES("笔记", Icons.Rounded.EditNote),
    EXPLORE("探索", Icons.Rounded.Explore),
    PROFILE("我的", Icons.Rounded.Person),
}

@Composable
fun FloatingPillBottomBar(
    selectedTab: IrisMainTab,
    onSelectTab: (IrisMainTab) -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalIrisTokens.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassHudSurface(
            modifier = Modifier.weight(1f, fill = false),
            shape = CircleShape,
            shadowElevation = tokens.elevationShadow,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IrisMainTab.entries.forEach { tab ->
                    val selected = tab == selectedTab
                    val pillColor by animateColorAsState(
                        targetValue = when {
                            selected && tokens.isEInkMode -> tokens.textPrimary
                            selected -> tokens.accentSoft
                            else -> Color.Transparent
                        },
                        animationSpec = IrisMotionSpec.bouncySpring(isEInkMode = tokens.isEInkMode),
                        label = "tab_pill_bg",
                    )
                    val contentColor by animateColorAsState(
                        targetValue = when {
                            selected && tokens.isEInkMode -> Color.White
                            selected -> tokens.accent
                            else -> tokens.textSecondary
                        },
                        animationSpec = IrisMotionSpec.bouncySpring(isEInkMode = tokens.isEInkMode),
                        label = "tab_pill_fg",
                    )

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillColor)
                            .bounceClickable(
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = contentColor,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        GlassHudSurface(
            modifier = Modifier
                .size(56.dp)
                .bounceClickable(
                    role = Role.Button,
                    onClickLabel = "导入书籍",
                    onClick = onAddClick,
                ),
            shape = CircleShape,
            containerColor = if (tokens.isEInkMode) tokens.card else tokens.accent,
            borderColor = if (tokens.isEInkMode) tokens.border else tokens.hudBorder,
            shadowElevation = tokens.elevationShadow,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "导入书籍",
                    tint = if (tokens.isEInkMode) tokens.textPrimary else tokens.onAccent,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}
