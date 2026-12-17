package com.cornerstone.bible.feature.plans

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReadingStreakTest {

    private fun computeStreak(dates: List<String>, today: LocalDate): Int {
        if (dates.isEmpty()) return 0
        val parsed = dates.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.distinct().sortedDescending()
        if (parsed.isEmpty()) return 0
        var expected = today
        if (parsed.first() == today.minusDays(1)) expected = today.minusDays(1)
        else if (parsed.first() != today) return 0
        var streak = 0
        for (d in parsed) {
            if (d == expected) {
                streak++
                expected = expected.minusDays(1)
            } else if (d.isBefore(expected)) break
        }
        return streak
    }

    @Test
    fun `computes consecutive day streak accurately`() {
        val today = LocalDate.of(2026, 12, 17)
        val dates = listOf("2026-12-17", "2026-12-16", "2026-12-15", "2026-12-12")
        assertEquals(3, computeStreak(dates, today))
    }

    @Test
    fun `returns zero when streak is broken by two or more days`() {
        val today = LocalDate.of(2026, 12, 17)
        val dates = listOf("2026-12-14", "2026-12-13")
        assertEquals(0, computeStreak(dates, today))
    }
}
