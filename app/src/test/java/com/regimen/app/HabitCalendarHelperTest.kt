package com.regimen.app.domain

import com.regimen.app.data.entity.HabitLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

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
}
