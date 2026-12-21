package com.iris.reader.feature.notes.stats

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ReadingSession
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class ReadingStatsCalculatorTest {

    private fun book(id: String, category: BookCategory) = Book(
        id = id,
        fileFingerprint = "fp-$id",
        title = id,
        author = "",
        format = BookFormat.EPUB,
        category = category,
        sourceUri = "file:///tmp/$id",
        localCopyPath = null,
        coverPath = null,
        dominantColorHex = null,
        emojiTags = emptyList(),
        progress = 0f,
        lastLocatorJson = null,
        totalReadingMillis = 0L,
        lastReadAt = null,
        addedAt = 0L,
    )

    private fun session(id: String, bookId: String, date: LocalDate, minutes: Long, deleted: Boolean = false): ReadingSession {
        val start = date.atStartOfDay().plusHours(10).toInstant(ZoneOffset.UTC).toEpochMilli()
        val duration = minutes * 60_000L
        return ReadingSession(
            id = id,
            bookId = bookId,
            startedAt = start,
            endedAt = start + duration,
            durationMillis = duration,
            startProgress = 0f,
            endProgress = 0.1f,
            updatedAt = start + duration,
            isDeleted = deleted,
        )
    }

    @Test
    fun calculatesWeeklyMinutesCategoriesAndHeatmapBuckets() {
        val today = LocalDate.of(2026, 12, 21)
        val clock = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC)
        val books = listOf(
            book("novel", BookCategory.NOVEL),
            book("comic", BookCategory.COMIC),
            book("textbook", BookCategory.TEXTBOOK),
        )
        val sessions = listOf(
            session("s1", "novel", today, 60),               // level 4
            session("s2", "comic", today.minusDays(1), 30),  // level 3
            session("s3", "textbook", today.minusDays(2), 15), // level 2
            session("s4", "novel", today.minusDays(3), 5),   // level 1
            session("s5", "novel", today.minusDays(10), 90), // outside 7d weekly window
            session("s6", "comic", today, 120, deleted = true), // deleted ignored
        )

        val stats = ReadingStatsCalculator.calculate(
            sessions = sessions,
            books = books,
            totalNotesCount = 7,
            totalVocabularyCount = 12,
            clock = clock,
            zoneId = ZoneOffset.UTC,
        )

        assertEquals(110, stats.weeklyReadingMinutes)
        assertEquals(4, stats.currentStreakDays)
        assertEquals(7, stats.totalNotesCount)
        assertEquals(12, stats.totalVocabularyCount)

        assertEquals(155, stats.categoryMinutes[BookCategory.NOVEL])
        assertEquals(30, stats.categoryMinutes[BookCategory.COMIC])
        assertEquals(15, stats.categoryMinutes[BookCategory.TEXTBOOK])
        val ratioSum = stats.categoryRatios.values.sum()
        assertEquals(1f, ratioSum, 0.0001f)

        assertEquals(90, stats.heatmapDays.size)
        val byDate = stats.heatmapDays.associateBy { it.date }
        assertEquals(4, byDate[today]?.level)
        assertEquals(3, byDate[today.minusDays(1)]?.level)
        assertEquals(2, byDate[today.minusDays(2)]?.level)
        assertEquals(1, byDate[today.minusDays(3)]?.level)
        assertEquals(0, byDate[today.minusDays(4)]?.level)
    }

    @Test
    fun streakHandlesYesterdayActiveAndBrokenStreak() {
        val today = LocalDate.of(2026, 12, 21)
        val clock = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC)
        val books = listOf(book("b", BookCategory.NOVEL))

        // Read yesterday & day before, not yet today -> streak = 2
        val yesterdayActive = ReadingStatsCalculator.calculate(
            sessions = listOf(
                session("a", "b", today.minusDays(1), 20),
                session("b", "b", today.minusDays(2), 20),
            ),
            books = books,
            clock = clock,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(2, yesterdayActive.currentStreakDays)

        // Broken streak (last read 2 days ago) -> streak = 0
        val broken = ReadingStatsCalculator.calculate(
            sessions = listOf(session("c", "b", today.minusDays(2), 20)),
            books = books,
            clock = clock,
            zoneId = ZoneOffset.UTC,
        )
        assertEquals(0, broken.currentStreakDays)
    }
}
