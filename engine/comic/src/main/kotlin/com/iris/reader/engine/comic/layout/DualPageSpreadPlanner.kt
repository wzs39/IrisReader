package com.iris.reader.engine.comic.layout

import kotlinx.serialization.Serializable

@Serializable
enum class ComicReadingDirection {
    LTR,
    RTL,
    VERTICAL_WEBTOON,
}

@Serializable
data class ComicSpread(
    val spreadIndex: Int,
    val leftPageIndex: Int?,
    val rightPageIndex: Int?,
    val isDoubleSlot: Boolean,
    val primaryPageIndex: Int,
)

data class SpreadPlan(
    val readingDirection: ComicReadingDirection,
    val isDualPageEnabled: Boolean,
    val coverPageOffset: Boolean,
    val spreads: List<ComicSpread>,
) {
    private val pageToSpread: Map<Int, Int> = buildMap {
        for (spread in spreads) {
            spread.leftPageIndex?.let { put(it, spread.spreadIndex) }
            spread.rightPageIndex?.let { put(it, spread.spreadIndex) }
        }
    }

    val spreadCount: Int get() = spreads.size

    fun spreadIndexForPage(pageIndex: Int): Int =
        pageToSpread[pageIndex] ?: if (spreads.isEmpty()) 0 else pageIndex.coerceIn(0, spreads.lastIndex)

    fun primaryPageForSpread(spreadIndex: Int): Int =
        spreads.getOrNull(spreadIndex)?.primaryPageIndex ?: 0

    fun getSpread(spreadIndex: Int): ComicSpread? = spreads.getOrNull(spreadIndex)
}

/**
 * Computes single-page and dual-page comic spreads while keeping native wide spreads solo,
 * honoring optional cover offset, and ordering LTR/RTL page slots accurately.
 */
object DualPageSpreadPlanner {

    fun plan(
        pageCount: Int,
        isDualPageEnabled: Boolean,
        coverPageOffset: Boolean = true,
        readingDirection: ComicReadingDirection = ComicReadingDirection.RTL,
        isWidePage: (Int) -> Boolean = { false },
    ): SpreadPlan {
        if (pageCount <= 0) {
            return SpreadPlan(
                readingDirection = readingDirection,
                isDualPageEnabled = isDualPageEnabled,
                coverPageOffset = coverPageOffset,
                spreads = emptyList(),
            )
        }

        val spreads = mutableListOf<ComicSpread>()
        if (!isDualPageEnabled || readingDirection == ComicReadingDirection.VERTICAL_WEBTOON) {
            for (pageIndex in 0 until pageCount) {
                spreads.add(
                    ComicSpread(
                        spreadIndex = pageIndex,
                        leftPageIndex = pageIndex,
                        rightPageIndex = null,
                        isDoubleSlot = false,
                        primaryPageIndex = pageIndex,
                    ),
                )
            }
            return SpreadPlan(readingDirection, isDualPageEnabled, coverPageOffset, spreads)
        }

        var cursor = 0
        if (coverPageOffset && pageCount > 0) {
            spreads.add(
                ComicSpread(
                    spreadIndex = spreads.size,
                    leftPageIndex = 0,
                    rightPageIndex = null,
                    isDoubleSlot = false,
                    primaryPageIndex = 0,
                ),
            )
            cursor = 1
        }

        while (cursor < pageCount) {
            val currentWide = isWidePage(cursor)
            val canPairNext = !currentWide &&
                (cursor + 1 < pageCount) &&
                !isWidePage(cursor + 1)

            if (canPairNext) {
                val first = cursor
                val second = cursor + 1
                val (left, right) = if (readingDirection == ComicReadingDirection.RTL) {
                    second to first
                } else {
                    first to second
                }
                spreads.add(
                    ComicSpread(
                        spreadIndex = spreads.size,
                        leftPageIndex = left,
                        rightPageIndex = right,
                        isDoubleSlot = true,
                        primaryPageIndex = first,
                    ),
                )
                cursor += 2
            } else {
                spreads.add(
                    ComicSpread(
                        spreadIndex = spreads.size,
                        leftPageIndex = cursor,
                        rightPageIndex = null,
                        isDoubleSlot = false,
                        primaryPageIndex = cursor,
                    ),
                )
                cursor += 1
            }
        }

        return SpreadPlan(readingDirection, isDualPageEnabled, coverPageOffset, spreads)
    }
}
