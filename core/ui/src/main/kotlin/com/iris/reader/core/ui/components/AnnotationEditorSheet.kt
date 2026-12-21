package com.iris.reader.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable

val MILDLINER_SEMANTIC_LABELS: List<String> = listOf("重点", "定义", "疑问", "考据", "金句")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationEditorSheet(
    excerpt: String,
    initialColorIndex: Int = 0,
    initialNoteContent: String = "",
    isEditingExisting: Boolean = false,
    onSave: (colorIndex: Int, noteContent: String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val tokens = LocalIrisTokens.current
    val isEInkMode = LocalEInkMode.current
    var selectedColorIndex by remember(initialColorIndex) {
        mutableIntStateOf(initialColorIndex.coerceIn(0, MILDLINER_SEMANTIC_LABELS.lastIndex))
    }
    var noteText by remember(initialNoteContent) { mutableStateOf(initialNoteContent) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        shape = RoundedCornerShape(topStart = tokens.radii.sheet, topEnd = tokens.radii.sheet),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (isEditingExisting) "编辑批注" else "添加高亮与批注",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tokens.textPrimary,
            )

            // Excerpt preview with Mildliner accent strip
            val selectedSwatch = tokens.mildlinerPalette.colorAt(selectedColorIndex)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = tokens.background,
                border = BorderStroke(tokens.borderWidth, tokens.border),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(if (isEInkMode) tokens.textPrimary else selectedSwatch),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = excerpt.ifBlank { "无摘录原文" },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textPrimary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Mildliner 5-color swatch selector + semantic label
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (index in MILDLINER_SEMANTIC_LABELS.indices) {
                        val swatchColor = tokens.mildlinerPalette.colorAt(index)
                        val isSelected = index == selectedColorIndex
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = when {
                                        isSelected && isEInkMode -> tokens.textPrimary
                                        isSelected -> tokens.accent
                                        else -> tokens.border
                                    },
                                    shape = CircleShape,
                                )
                                .bounceClickable { selectedColorIndex = index },
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(tokens.radii.tag),
                    color = if (isEInkMode) tokens.card else tokens.accentSoft,
                    border = if (isEInkMode) BorderStroke(1.dp, tokens.border) else null,
                ) {
                    Text(
                        text = MILDLINER_SEMANTIC_LABELS[selectedColorIndex],
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (isEInkMode) tokens.textPrimary else tokens.accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            // Multi-line note input
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                placeholder = { Text("写下你的想法、疑问或复习要点…") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(tokens.radii.card),
                modifier = Modifier.fillMaxWidth(),
            )

            // Bottom action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (isEditingExisting && onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(
                            text = "删除",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", color = tokens.textSecondary)
                    }
                    Button(
                        onClick = { onSave(selectedColorIndex, noteText.trim()) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isEInkMode) tokens.textPrimary else tokens.accent,
                            contentColor = if (isEInkMode) Color.White else tokens.onAccent,
                        ),
                    ) {
                        Text("保存批注")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
