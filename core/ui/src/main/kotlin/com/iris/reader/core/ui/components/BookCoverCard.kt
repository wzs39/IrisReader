package com.iris.reader.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.ui.theme.LocalIrisTokens
import com.iris.reader.core.ui.theme.bounceClickable

@Immutable
data class CoverPaletteSpec(
    val id: String,
    val startColor: Color,
    val endColor: Color,
    val titleColor: Color,
    val authorColor: Color,
    val badgeBgColor: Color,
    val badgeTextColor: Color,
)

object EditorialCoverGenerator {
    val palettes: List<CoverPaletteSpec> = listOf(
        CoverPaletteSpec(
            id = "sea_salt_cloud",
            startColor = Color(0xFFE0EEFF),
            endColor = Color(0xFFF3F8FF),
            titleColor = Color(0xFF14284B),
            authorColor = Color(0xFF4A668C),
            badgeBgColor = Color(0xFF2563EB),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "matcha_soda",
            startColor = Color(0xFFD7F5E6),
            endColor = Color(0xFFF0FBF5),
            titleColor = Color(0xFF113B2B),
            authorColor = Color(0xFF3E6E5B),
            badgeBgColor = Color(0xFF059669),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "taro_fog",
            startColor = Color(0xFFECE4FF),
            endColor = Color(0xFFF8F4FF),
            titleColor = Color(0xFF2B1B54),
            authorColor = Color(0xFF63528F),
            badgeBgColor = Color(0xFF7C3AED),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "peach_zine",
            startColor = Color(0xFFFFE4EC),
            endColor = Color(0xFFFFF5F8),
            titleColor = Color(0xFF4F182A),
            authorColor = Color(0xFF8C4E63),
            badgeBgColor = Color(0xFFE11D48),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "lemon_paper",
            startColor = Color(0xFFFFF3C7),
            endColor = Color(0xFFFFFBEF),
            titleColor = Color(0xFF4A3708),
            authorColor = Color(0xFF826A2D),
            badgeBgColor = Color(0xFFD97706),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "apricot_linen",
            startColor = Color(0xFFFFE7D4),
            endColor = Color(0xFFFFF6EE),
            titleColor = Color(0xFF4E2610),
            authorColor = Color(0xFF8A5A3E),
            badgeBgColor = Color(0xFFEA580C),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "mist_cyan",
            startColor = Color(0xFFD9F2F7),
            endColor = Color(0xFFF1FBFD),
            titleColor = Color(0xFF0E3942),
            authorColor = Color(0xFF3E6F79),
            badgeBgColor = Color(0xFF0891B2),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
        CoverPaletteSpec(
            id = "oat_editorial",
            startColor = Color(0xFFEDE6DA),
            endColor = Color(0xFFF9F6F0),
            titleColor = Color(0xFF2E2720),
            authorColor = Color(0xFF6B6055),
            badgeBgColor = Color(0xFF4B433B),
            badgeTextColor = Color(0xFFFFFFFF),
        ),
    )

    /** Deterministic FNV-1a hash mapping any fingerprint (including empty) to a cover palette. */
    fun paletteIndexFor(fileFingerprint: String): Int {
        var hash = 0x811c9dc5u
        val prime = 0x01000193u
        val normalized = fileFingerprint.trim()
        for (ch in normalized) {
            hash = hash xor ch.code.toUInt()
            hash *= prime
        }
        return (hash % palettes.size.toUInt()).toInt()
    }

    fun paletteFor(fileFingerprint: String): CoverPaletteSpec = palettes[paletteIndexFor(fileFingerprint)]

    fun formatBadgeLabel(format: BookFormat): String = when (format) {
        BookFormat.TXT -> "TXT"
        BookFormat.EPUB -> "EPUB"
        BookFormat.PDF -> "PDF"
        BookFormat.CBZ -> "CBZ"
        BookFormat.ZIP -> "ZIP"
        BookFormat.IMAGE_FOLDER -> "IMG"
        BookFormat.MARKDOWN -> "MD"
        BookFormat.HTML -> "HTML"
        BookFormat.UNKNOWN -> "BOOK"
    }
}

@Composable
fun BookCoverCard(
    title: String,
    author: String,
    format: BookFormat,
    fileFingerprint: String,
    modifier: Modifier = Modifier,
    coverPath: String? = null,
    emojiTags: List<String> = emptyList(),
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalIrisTokens.current
    val coverShape = RoundedCornerShape(tokens.radii.cover)
    val interactiveModifier = if (onClick != null) {
        modifier.bounceClickable(onClick = onClick)
    } else {
        modifier
    }

    Surface(
        modifier = interactiveModifier.aspectRatio(0.75f),
        shape = coverShape,
        color = tokens.card,
        border = BorderStroke(
            width = if (tokens.isEInkMode) 1.dp else 0.75.dp,
            color = if (tokens.isEInkMode) tokens.border else Color(0x14000000),
        ),
        shadowElevation = if (tokens.isEInkMode) 0.dp else 6.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!coverPath.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = coverPath,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        EditorialGeneratedCover(
                            title = title,
                            author = author,
                            format = format,
                            fileFingerprint = fileFingerprint,
                        )
                    },
                    error = {
                        EditorialGeneratedCover(
                            title = title,
                            author = author,
                            format = format,
                            fileFingerprint = fileFingerprint,
                        )
                    },
                )
            } else {
                EditorialGeneratedCover(
                    title = title,
                    author = author,
                    format = format,
                    fileFingerprint = fileFingerprint,
                )
            }

            // Subtle left book-spine sheen
            if (!tokens.isEInkMode) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(12.dp)
                        .align(Alignment.CenterStart)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0x18000000),
                                    Color(0x28FFFFFF),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }

            // Top-right lightweight Emoji sticker tags (up to 2)
            val visibleTags = emojiTags.filter { it.isNotBlank() }.take(2)
            if (visibleTags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    visibleTags.forEach { emoji ->
                        Surface(
                            shape = RoundedCornerShape(tokens.radii.tag),
                            color = if (tokens.isEInkMode) Color.White else Color(0xCCFFFFFF),
                            border = BorderStroke(
                                width = 0.75.dp,
                                color = if (tokens.isEInkMode) tokens.border else Color(0x14000000),
                            ),
                        ) {
                            Text(
                                text = emoji,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialGeneratedCover(
    title: String,
    author: String,
    format: BookFormat,
    fileFingerprint: String,
) {
    val tokens = LocalIrisTokens.current
    val palette = EditorialCoverGenerator.paletteFor(fileFingerprint)

    val backgroundBrush = if (tokens.isEInkMode) {
        Brush.verticalGradient(listOf(Color.White, Color.White))
    } else {
        Brush.linearGradient(listOf(palette.startColor, palette.endColor))
    }

    val titleColor = if (tokens.isEInkMode) tokens.textPrimary else palette.titleColor
    val authorColor = if (tokens.isEInkMode) tokens.textSecondary else palette.authorColor
    val badgeBg = if (tokens.isEInkMode) tokens.textPrimary else palette.badgeBgColor
    val badgeFg = if (tokens.isEInkMode) Color.White else palette.badgeTextColor

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .padding(12.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 6.dp, end = 24.dp),
        ) {
            Text(
                text = title.ifBlank { "未命名" },
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 18.sp,
                    letterSpacing = (-0.2).sp,
                ),
                color = titleColor,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (author.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = author,
                    style = MaterialTheme.typography.labelSmall,
                    color = authorColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Bottom-right slightly tilted sticker-style format badge
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .rotate(-6f),
            shape = RoundedCornerShape(tokens.radii.tag),
            color = badgeBg,
            shadowElevation = if (tokens.isEInkMode) 0.dp else 2.dp,
        ) {
            Text(
                text = EditorialCoverGenerator.formatBadgeLabel(format),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                ),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
    }
}
