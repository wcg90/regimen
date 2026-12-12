package com.regimen.app.domain

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HabitStatsCalculatorTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun dailyStreaksAnd84DayHeatmapAreComputedCorrectly() {
        val today = LocalDate.of(2026, 12, 14) // Monday
        val createdAt = today.minusDays(40).atStartOfDay(utc).toInstant().toEpochMilli()
        val habit = Habit(
            id = 1L,
            name = "Vitamin D",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            createdAt = createdAt
        )

        // Older 5-day streak: days -20..-16, current 3-day streak ending yesterday (-3..-1)
        val completedOffsets = listOf(20L, 19L, 18L, 17L, 16L, 3L, 2L, 1L)
        val logs = completedOffsets.mapIndexed { idx, offset ->
            HabitLog(
                id = (idx + 1).toLong(),
                habitId = 1L,
                dateEpochDay = today.minusDays(offset).toEpochDay(),
                value = 1.0,
                completed = true,
                source = HabitLogSource.MANUAL
            )
        }

        val stats = HabitStatsCalculator.calculate(habit, logs, today, utc)
        assertEquals(3, stats.currentStreak)
        assertEquals(5, stats.longestStreak)
        assertEquals(84, stats.heatmap84Days.size)
        assertEquals(today.minusDays(83), stats.heatmap84Days.first().date)
        assertEquals(today, stats.heatmap84Days.last().date)
        assertFalse(stats.heatmap84Days.last().completed)
        assertTrue(stats.heatmap84Days[stats.heatmap84Days.lastIndex - 1].completed)
        // 8 completed days out of 30 days in window -> 27%
        assertEquals(27, stats.adherence30DayPercent)
    }

    @Test
    fun weekdaysStreakDoesNotBreakOverWeekends() {
        // Sunday 2026-12-13; Fri Dec 11, Thu Dec 10, Wed Dec 9 completed (3 weekdays).
        val sunday = LocalDate.of(2026, 12, 13)
        val createdAt = sunday.minusDays(4).atStartOfDay(utc).toInstant().toEpochMilli() // Wed Dec 9
        val habit = Habit(
            id = 2L,
            name = "Morning Stretch",
            frequencyType = HabitFrequencyType.WEEKDAYS,
            createdAt = createdAt
        )

        val logs = listOf(
            LocalDate.of(2026, 12, 9),
            LocalDate.of(2026, 12, 10),
            LocalDate.of(2026, 12, 11)
        ).mapIndexed { idx, d ->
            HabitLog(
                id = idx + 1L,
                habitId = 2L,
                dateEpochDay = d.toEpochDay(),
                value = 1.0,
                completed = true
            )
        }

        val statsOnSunday = HabitStatsCalculator.calculate(habit, logs, sunday, utc)
        assertEquals(3, statsOnSunday.currentStreak)
        assertEquals(3, statsOnSunday.longestStreak)
        assertEquals(100, statsOnSunday.adherence30DayPercent)

        // Monday 2026-12-14 before logging Monday: streak still anchored at Friday = 3.
        val monday = LocalDate.of(2026, 12, 14)
        val statsOnMonday = HabitStatsCalculator.calculate(habit, logs, monday, utc)
        assertEquals(3, statsOnMonday.currentStreak)
    }

    @Test
    fun xPerWeekCountsConsecutiveIsoWeeksMeetingTarget() {
        // Today: Wed 2026-12-16 (ISO week starting Mon Dec 14)
        val today = LocalDate.of(2026, 12, 16)
        val createdAt = LocalDate.of(2026, 11, 23).atStartOfDay(utc).toInstant().toEpochMilli()
        val habit = Habit(
            id = 3L,
            name = "Strength Training",
            frequencyType = HabitFrequencyType.X_PER_WEEK,
            frequencyTarget = 3,
            createdAt = createdAt
        )

        // Week of Nov 30: 3 logs; Week of Dec 7: 3 logs; Current week Dec 14: 2 logs so far.
        val dates = listOf(
            LocalDate.of(2026, 11, 30),
            LocalDate.of(2026, 12, 2),
            LocalDate.of(2026, 12, 4),
            LocalDate.of(2026, 12, 7),
            LocalDate.of(2026, 12, 9),
            LocalDate.of(2026, 12, 11),
            LocalDate.of(2026, 12, 14),
            LocalDate.of(2026, 12, 15)
        )
        val logs = dates.mapIndexed { idx, d ->
            HabitLog(
                id = idx + 1L,
                habitId = 3L,
                dateEpochDay = d.toEpochDay(),
                value = 1.0,
                completed = true
            )
        }

        val stats = HabitStatsCalculator.calculate(habit, logs, today, utc)
        assertEquals(2, stats.currentStreak) // Nov 30 week + Dec 7 week
        assertEquals(2, stats.longestStreak)
        assertEquals(2, stats.weekCompletedCount)
        assertEquals(3, stats.weekTargetCount)
    }
}
