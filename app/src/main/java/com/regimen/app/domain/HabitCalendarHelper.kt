package com.regimen.app.domain

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

data class MonthSummary(
    val completedCount: Int,
    val skippedCount: Int
)

enum class HabitDayStatus {
    ALL_DONE,
    PARTIAL,
    SKIPPED,
    MISSED,
    NONE
}

data class HabitDaySummary(
    val date: LocalDate,
    val expectedCount: Int,
    val completedCount: Int,
    val skippedCount: Int,
    val status: HabitDayStatus
)

data class HabitMonthOverallSummary(
    val allDoneDays: Int,
    val partialDays: Int,
    val skippedDays: Int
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

    fun summarizeDaysForMonth(
        yearMonth: YearMonth,
        habits: List<Habit>,
        logs: List<HabitLog>,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Map<LocalDate, HabitDaySummary> {
        val activeHabits = habits.filter { !it.isArchived }
        val logByHabitAndEpoch = HashMap<Pair<Long, Long>, HabitLog>()
        val earliestLogByHabit = HashMap<Long, LocalDate>()
        val completedDatesByHabit = HashMap<Long, MutableSet<LocalDate>>()

        for (log in logs) {
            val date = LocalDate.ofEpochDay(log.dateEpochDay)
            logByHabitAndEpoch[log.habitId to log.dateEpochDay] = log
            val prevEarliest = earliestLogByHabit[log.habitId]
            if (prevEarliest == null || date.isBefore(prevEarliest)) {
                earliestLogByHabit[log.habitId] = date
            }
            if (log.completed) {
                completedDatesByHabit.getOrPut(log.habitId) { HashSet() }.add(date)
            }
        }

        val effectiveStartByHabit = activeHabits.associate { habit ->
            val createdDate = Instant.ofEpochMilli(habit.createdAt).atZone(zoneId).toLocalDate()
            val earliestLog = earliestLogByHabit[habit.id]
            habit.id to if (earliestLog != null && earliestLog.isBefore(createdDate)) earliestLog else createdDate
        }

        val currentWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val daysInMonth = yearMonth.lengthOfMonth()
        val result = LinkedHashMap<LocalDate, HabitDaySummary>(daysInMonth)

        for (day in 1..daysInMonth) {
            val date = yearMonth.atDay(day)
            if (date.isAfter(today)) {
                result[date] = HabitDaySummary(
                    date = date,
                    expectedCount = 0,
                    completedCount = 0,
                    skippedCount = 0,
                    status = HabitDayStatus.NONE
                )
                continue
            }

            val epochDay = date.toEpochDay()
            val isWeekday = date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY
            var expected = 0
            var completed = 0
            var skipped = 0

            for (habit in activeHabits) {
                val effectiveStart = effectiveStartByHabit[habit.id] ?: today
                val log = logByHabitAndEpoch[habit.id to epochDay]
                val loggedResolved = log?.completed == true || log?.skipped == true

                val isExpected = when (habit.frequencyType) {
                    HabitFrequencyType.DAILY ->
                        !date.isBefore(effectiveStart) || date == today || loggedResolved
                    HabitFrequencyType.WEEKDAYS ->
                        isWeekday && (!date.isBefore(effectiveStart) || date == today || loggedResolved)
                    HabitFrequencyType.X_PER_WEEK -> {
                        if (loggedResolved) {
                            true
                        } else if (date == today) {
                            val weekCompletions = completedDatesByHabit[habit.id]
                                ?.count { !it.isBefore(currentWeekStart) && !it.isAfter(today) } ?: 0
                            weekCompletions < habit.frequencyTarget.coerceIn(1, 7)
                        } else {
                            false
                        }
                    }
                }

                if (!isExpected) continue
                expected++
                if (log?.completed == true) {
                    completed++
                } else if (log?.skipped == true) {
                    skipped++
                }
            }

            val status = when {
                expected == 0 -> HabitDayStatus.NONE
                completed == expected -> HabitDayStatus.ALL_DONE
                completed > 0 -> HabitDayStatus.PARTIAL
                skipped == expected -> HabitDayStatus.SKIPPED
                skipped > 0 -> HabitDayStatus.PARTIAL
                else -> HabitDayStatus.MISSED
            }

            result[date] = HabitDaySummary(
                date = date,
                expectedCount = expected,
                completedCount = completed,
                skippedCount = skipped,
                status = status
            )
        }

        return result
    }

    fun summarizeOverallMonth(days: Map<LocalDate, HabitDaySummary>): HabitMonthOverallSummary {
        var allDone = 0
        var partial = 0
        var skipped = 0
        for (day in days.values) {
            when (day.status) {
                HabitDayStatus.ALL_DONE -> allDone++
                HabitDayStatus.PARTIAL -> partial++
                HabitDayStatus.SKIPPED -> skipped++
                HabitDayStatus.MISSED, HabitDayStatus.NONE -> Unit
            }
        }
        return HabitMonthOverallSummary(
            allDoneDays = allDone,
            partialDays = partial,
            skippedDays = skipped
        )
    }
}
