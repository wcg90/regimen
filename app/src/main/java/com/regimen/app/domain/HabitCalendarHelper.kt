package com.regimen.app.domain

import com.regimen.app.data.entity.HabitLog
import java.time.LocalDate
import java.time.YearMonth

data class MonthSummary(
    val completedCount: Int,
    val skippedCount: Int
)

object HabitCalendarHelper {

    fun buildMonthGrid(yearMonth: YearMonth): List<LocalDate?> {
        val firstDay = yearMonth.atDay(1)
        val leadingBlanks = firstDay.dayOfWeek.value % 7
        val totalDays = yearMonth.lengthOfMonth()

        val cells = ArrayList<LocalDate?>(42)
        repeat(leadingBlanks) {
            cells.add(null)
        }
        for (day in 1..totalDays) {
            cells.add(yearMonth.atDay(day))
        }
        while (cells.size % 7 != 0) {
            cells.add(null)
        }
        return cells
    }

    fun summarizeMonth(
        yearMonth: YearMonth,
        logsByEpochDay: Map<Long, HabitLog>
    ): MonthSummary {
        val startEpoch = yearMonth.atDay(1).toEpochDay()
        val endEpoch = yearMonth.atEndOfMonth().toEpochDay()
        var completed = 0
        var skipped = 0
        for (epochDay in startEpoch..endEpoch) {
            val log = logsByEpochDay[epochDay] ?: continue
            if (log.completed) {
                completed++
            } else if (log.skipped) {
                skipped++
            }
        }
        return MonthSummary(
            completedCount = completed,
            skippedCount = skipped
        )
    }
}
