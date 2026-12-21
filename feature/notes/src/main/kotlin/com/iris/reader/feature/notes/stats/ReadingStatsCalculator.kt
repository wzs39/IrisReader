package com.iris.reader.feature.notes.stats

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.ReadingSession
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HeatmapDayCell(
    val date: LocalDate,
    val readingMinutes: Int,
    val level: Int,
)

data class ReadingDashboardStats(
    val weeklyReadingMinutes: Int,
    val currentStreakDays: Int,
    val categoryMinutes: Map<BookCategory, Int>,
    val categoryRatios: Map<BookCategory, Float>,
    val heatmapDays: List<HeatmapDayCell>,
    val totalNotesCount: Int,
    val totalVocabularyCount: Int,
)

object ReadingStatsCalculator {
    private const val MILLIS_PER_MINUTE = 60_000L
    private const val HEATMAP_WINDOW_DAYS = 90
    private const val WEEKLY_WINDOW_DAYS = 7

    fun calculate(
        sessions: List<ReadingSession>,
        books: List<Book>,
        totalNotesCount: Int = 0,
        totalVocabularyCount: Int = 0,
        clock: Clock = Clock.systemDefaultZone(),
        zoneId: ZoneId = clock.zone,
    ): ReadingDashboardStats {
        val today = LocalDate.now(clock.withZone(zoneId))
        val booksById = books.associateBy { it.id }

        val dailyMillis = HashMap<LocalDate, Long>()
        val categoryMillis = linkedMapOf(
            BookCategory.NOVEL to 0L,
            BookCategory.COMIC to 0L,
            BookCategory.TEXTBOOK to 0L,
        )

        for (session in sessions) {
            if (session.isDeleted || session.durationMillis <= 0L) continue
            val day = Instant.ofEpochMilli(session.startedAt).atZone(zoneId).toLocalDate()
            dailyMillis[day] = (dailyMillis[day] ?: 0L) + session.durationMillis

            val category = booksById[session.bookId]?.category
            if (category != null) {
                categoryMillis[category] = (categoryMillis[category] ?: 0L) + session.durationMillis
            }
        }

        // Last 7 days inclusive: [today - 6 .. today]
        var weeklyMillis = 0L
        for (offset in 0 until WEEKLY_WINDOW_DAYS) {
            weeklyMillis += dailyMillis[today.minusDays(offset.toLong())] ?: 0L
        }
        val weeklyReadingMinutes = (weeklyMillis / MILLIS_PER_MINUTE).toInt()

        // Streak: count backwards starting from today if active today, else yesterday
        val streakStart = when {
            (dailyMillis[today] ?: 0L) > 0L -> today
            (dailyMillis[today.minusDays(1)] ?: 0L) > 0L -> today.minusDays(1)
            else -> null
        }
        var streak = 0
        if (streakStart != null) {
            var cursor: LocalDate = streakStart
            while ((dailyMillis[cursor] ?: 0L) > 0L) {
                streak++
                cursor = cursor.minusDays(1)
            }
        }

        val totalCategoryMillis = categoryMillis.values.sum()
        val categoryMinutes = categoryMillis.mapValues { (_, ms) -> (ms / MILLIS_PER_MINUTE).toInt() }
        val categoryRatios = if (totalCategoryMillis > 0L) {
            categoryMillis.mapValues { (_, ms) -> (ms.toDouble() / totalCategoryMillis.toDouble()).toFloat() }
        } else {
            categoryMillis.mapValues { 0f }
        }

        val heatmapDays = ArrayList<HeatmapDayCell>(HEATMAP_WINDOW_DAYS)
        for (i in (HEATMAP_WINDOW_DAYS - 1) downTo 0) {
            val day = today.minusDays(i.toLong())
            val minutes = ((dailyMillis[day] ?: 0L) / MILLIS_PER_MINUTE).toInt()
            heatmapDays.add(
                HeatmapDayCell(
                    date = day,
                    readingMinutes = minutes,
                    level = bucketLevel(minutes),
                ),
            )
        }

        return ReadingDashboardStats(
            weeklyReadingMinutes = weeklyReadingMinutes,
            currentStreakDays = streak,
            categoryMinutes = categoryMinutes,
            categoryRatios = categoryRatios,
            heatmapDays = heatmapDays,
            totalNotesCount = totalNotesCount,
            totalVocabularyCount = totalVocabularyCount,
        )
    }

    private fun bucketLevel(minutes: Int): Int = when {
        minutes <= 0 -> 0
        minutes < 15 -> 1
        minutes < 30 -> 2
        minutes < 60 -> 3
        else -> 4
    }
}
