package com.regimen.app.domain

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class HabitCalendarHelperTest {

    @Test
    fun buildMonthGridHandlesTuesdayStartInDecember2026() {
        val cells = HabitCalendarHelper.buildMonthGrid(YearMonth.of(2026, 12))

        // Dec 1, 2026 is a Tuesday -> Sun, Mon are null (2 leading blanks), 31 days, 2 trailing blanks = 35 cells
        assertEquals(35, cells.size)
        assertNull(cells[0])
        assertNull(cells[1])
        assertEquals(LocalDate.of(2026, 12, 1), cells[2])
        assertEquals(LocalDate.of(2026, 12, 31), cells[32])
        assertNull(cells[33])
        assertNull(cells[34])
    }

    @Test
    fun buildMonthGridHandlesSundayStartInNovember2026() {
        val cells = HabitCalendarHelper.buildMonthGrid(YearMonth.of(2026, 11))

        // Nov 1, 2026 is a Sunday -> 0 leading blanks, 30 days, 5 trailing blanks = 35 cells
        assertEquals(35, cells.size)
        assertEquals(LocalDate.of(2026, 11, 1), cells[0])
        assertEquals(LocalDate.of(2026, 11, 30), cells[29])
        assertNull(cells[30])
        assertNull(cells[34])
    }

    @Test
    fun buildMonthGridHandlesLeapAndNonLeapFebruary() {
        val leapCells = HabitCalendarHelper.buildMonthGrid(YearMonth.of(2024, 2))
        val nonLeapCells = HabitCalendarHelper.buildMonthGrid(YearMonth.of(2026, 2))

        assertEquals(29, leapCells.count { it != null })
        assertEquals(28, nonLeapCells.count { it != null })
    }

    @Test
    fun summarizeMonthCountsCompletedAndSkippedWithinTargetMonthOnly() {
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val dec5 = LocalDate.of(2026, 12, 5).toEpochDay()
        val dec12 = LocalDate.of(2026, 12, 12).toEpochDay()
        val nov30 = LocalDate.of(2026, 11, 30).toEpochDay()
        val jan1 = LocalDate.of(2027, 1, 1).toEpochDay()

        val logs = mapOf(
            nov30 to HabitLog(id = 1L, habitId = 1L, dateEpochDay = nov30, value = 1.0, completed = true),
            dec1 to HabitLog(id = 2L, habitId = 1L, dateEpochDay = dec1, value = 1.0, completed = true),
            dec5 to HabitLog(id = 3L, habitId = 1L, dateEpochDay = dec5, value = 0.0, completed = false, skipped = true),
            dec12 to HabitLog(id = 4L, habitId = 1L, dateEpochDay = dec12, value = 1.0, completed = true),
            jan1 to HabitLog(id = 5L, habitId = 1L, dateEpochDay = jan1, value = 0.0, completed = false, skipped = true)
        )

        val summary = HabitCalendarHelper.summarizeMonth(YearMonth.of(2026, 12), logs)
        assertEquals(2, summary.completedCount)
        assertEquals(1, summary.skippedCount)
    }

    @Test
    fun summarizeDaysForMonthClassifiesAllDonePartialSkippedMissedAndNone() {
        val utc = ZoneId.of("UTC")
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec2 = LocalDate.of(2026, 12, 2)
        val dec3 = LocalDate.of(2026, 12, 3)
        val dec4 = LocalDate.of(2026, 12, 4)
        val dec5 = LocalDate.of(2026, 12, 5) // Saturday -> weekday habit not expected
        val dec6 = LocalDate.of(2026, 12, 6) // Future relative to today = Dec 5

        val createdDec2 = dec2.atStartOfDay(utc).toInstant().toEpochMilli()
        val dailyHabit = Habit(
            id = 1L,
            name = "Vitamins",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            createdAt = createdDec2
        )
        val weekdayHabit = Habit(
            id = 2L,
            name = "Stretch",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.WEEKDAYS,
            createdAt = createdDec2
        )

        val logs = listOf(
            // Dec 2: both done -> ALL_DONE
            HabitLog(1L, 1L, dec2.toEpochDay(), 1.0, completed = true),
            HabitLog(2L, 2L, dec2.toEpochDay(), 1.0, completed = true),
            // Dec 3: one done, one missed -> PARTIAL
            HabitLog(3L, 1L, dec3.toEpochDay(), 1.0, completed = true),
            // Dec 4: both skipped -> SKIPPED
            HabitLog(4L, 1L, dec4.toEpochDay(), 0.0, completed = false, skipped = true),
            HabitLog(5L, 2L, dec4.toEpochDay(), 0.0, completed = false, skipped = true)
            // Dec 5 (Saturday, today): only dailyHabit expected, not logged -> MISSED
        )

        val days = HabitCalendarHelper.summarizeDaysForMonth(
            yearMonth = YearMonth.of(2026, 12),
            habits = listOf(dailyHabit, weekdayHabit),
            logs = logs,
            today = dec5,
            zoneId = utc
        )

        assertEquals(HabitDayStatus.NONE, days[dec1]?.status)
        assertEquals(HabitDayStatus.ALL_DONE, days[dec2]?.status)
        assertEquals(HabitDayStatus.PARTIAL, days[dec3]?.status)
        assertEquals(HabitDayStatus.SKIPPED, days[dec4]?.status)
        assertEquals(HabitDayStatus.MISSED, days[dec5]?.status)
        assertEquals(HabitDayStatus.NONE, days[dec6]?.status)

        val overall = HabitCalendarHelper.summarizeOverallMonth(days)
        assertEquals(1, overall.allDoneDays)
        assertEquals(1, overall.partialDays)
        assertEquals(1, overall.skippedDays)
    }
}
