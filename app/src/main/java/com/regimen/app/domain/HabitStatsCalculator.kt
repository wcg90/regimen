package com.regimen.app.domain

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

data class HeatmapCell(
    val date: LocalDate,
    val completed: Boolean,
    val value: Double
)

data class HabitStats(
    val currentStreak: Int,
    val longestStreak: Int,
    val adherence30DayPercent: Int,
    val weekCompletedCount: Int,
    val weekTargetCount: Int,
    val heatmap84Days: List<HeatmapCell>
)

object HabitStatsCalculator {

    const val HEATMAP_DAYS = 84

    fun calculate(
        habit: Habit,
        logs: List<HabitLog>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HabitStats {
        val logByDate = logs.associateBy { LocalDate.ofEpochDay(it.dateEpochDay) }
        val completedDates = logByDate.values
            .filter { it.completed }
            .map { LocalDate.ofEpochDay(it.dateEpochDay) }
            .toSet()

        val (currentStreak, longestStreak) = when (habit.frequencyType) {
            HabitFrequencyType.DAILY -> computeDailyStreaks(completedDates, today)
            HabitFrequencyType.WEEKDAYS -> computeWeekdayStreaks(completedDates, today)
            HabitFrequencyType.X_PER_WEEK -> computeWeeklyTargetStreaks(
                completedDates = completedDates,
                today = today,
                target = habit.frequencyTarget.coerceIn(1, 7)
            )
        }

        val adherence = compute30DayAdherencePercent(
            habit = habit,
            completedDates = completedDates,
            today = today,
            zoneId = zoneId
        )

        val currentWeekStart = weekStart(today)
        val currentWeekEnd = currentWeekStart.plusDays(6)
        val weekCompleted = completedDates.count { !it.isBefore(currentWeekStart) && !it.isAfter(currentWeekEnd) }
        val weekTarget = when (habit.frequencyType) {
            HabitFrequencyType.DAILY -> 7
            HabitFrequencyType.WEEKDAYS -> 5
            HabitFrequencyType.X_PER_WEEK -> habit.frequencyTarget.coerceIn(1, 7)
        }

        val heatmapStart = today.minusDays((HEATMAP_DAYS - 1).toLong())
        val heatmap = (0 until HEATMAP_DAYS).map { offset ->
            val date = heatmapStart.plusDays(offset.toLong())
            val log = logByDate[date]
            HeatmapCell(
                date = date,
                completed = log?.completed == true,
                value = log?.value ?: 0.0
            )
        }

        return HabitStats(
            currentStreak = currentStreak,
            longestStreak = longestStreak,
            adherence30DayPercent = adherence,
            weekCompletedCount = weekCompleted,
            weekTargetCount = weekTarget,
            heatmap84Days = heatmap
        )
    }

    private fun computeDailyStreaks(
        completedDates: Set<LocalDate>,
        today: LocalDate
    ): Pair<Int, Int> {
        val anchor = when {
            today in completedDates -> today
            today.minusDays(1) in completedDates -> today.minusDays(1)
            else -> null
        }

        var current = 0
        if (anchor != null) {
            var cursor: LocalDate = anchor
            while (cursor in completedDates) {
                current++
                cursor = cursor.minusDays(1)
            }
        }

        val sorted = completedDates.filter { !it.isAfter(today) }.sorted()
        var longest = 0
        var run = 0
        var prev: LocalDate? = null
        for (date in sorted) {
            run = if (prev?.plusDays(1) == date) run + 1 else 1
            if (run > longest) longest = run
            prev = date
        }

        return current to longest
    }

    private fun computeWeekdayStreaks(
        completedDates: Set<LocalDate>,
        today: LocalDate
    ): Pair<Int, Int> {
        val latestScheduledWeekday = latestWeekdayOnOrBefore(today)
        val anchor = when {
            latestScheduledWeekday in completedDates -> latestScheduledWeekday
            previousWeekday(latestScheduledWeekday) in completedDates && today == latestScheduledWeekday ->
                previousWeekday(latestScheduledWeekday)
            else -> null
        }

        var current = 0
        if (anchor != null) {
            var cursor: LocalDate = anchor
            while (cursor in completedDates) {
                current++
                cursor = previousWeekday(cursor)
            }
        }

        val sortedWeekdays = completedDates
            .filter { !it.isAfter(today) && isWeekday(it) }
            .sorted()
        var longest = 0
        var run = 0
        var prev: LocalDate? = null
        for (date in sortedWeekdays) {
            val prevDate = prev
            run = if (prevDate != null && nextWeekday(prevDate) == date) run + 1 else 1
            if (run > longest) longest = run
            prev = date
        }

        return current to longest
    }

    private fun computeWeeklyTargetStreaks(
        completedDates: Set<LocalDate>,
        today: LocalDate,
        target: Int
    ): Pair<Int, Int> {
        val countsByWeek = completedDates
            .filter { !it.isAfter(today) }
            .groupingBy { weekStart(it) }
            .eachCount()

        val thisWeek = weekStart(today)
        val prevWeek = thisWeek.minusWeeks(1)

        val anchorWeek = when {
            (countsByWeek[thisWeek] ?: 0) >= target -> thisWeek
            (countsByWeek[prevWeek] ?: 0) >= target -> prevWeek
            else -> null
        }

        var current = 0
        if (anchorWeek != null) {
            var cursor: LocalDate = anchorWeek
            while ((countsByWeek[cursor] ?: 0) >= target) {
                current++
                cursor = cursor.minusWeeks(1)
            }
        }

        val qualifyingWeeks = countsByWeek
            .filterValues { it >= target }
            .keys
            .sorted()
        var longest = 0
        var run = 0
        var prev: LocalDate? = null
        for (week in qualifyingWeeks) {
            run = if (prev?.plusWeeks(1) == week) run + 1 else 1
            if (run > longest) longest = run
            prev = week
        }

        return current to longest
    }

    private fun compute30DayAdherencePercent(
        habit: Habit,
        completedDates: Set<LocalDate>,
        today: LocalDate,
        zoneId: ZoneId
    ): Int {
        val createdDate = Instant.ofEpochMilli(habit.createdAt)
            .atZone(zoneId)
            .toLocalDate()
        val effectiveCreated = if (createdDate.isAfter(today)) today else createdDate
        val windowStart = maxOf(today.minusDays(29), effectiveCreated)

        val windowDates = generateSequence(windowStart) { d ->
            val next = d.plusDays(1)
            if (next.isAfter(today)) null else next
        }.toList()

        if (windowDates.isEmpty()) return 0

        return when (habit.frequencyType) {
            HabitFrequencyType.DAILY -> {
                val completed = windowDates.count { it in completedDates }
                ((completed.toDouble() / windowDates.size) * 100.0).roundToInt().coerceIn(0, 100)
            }
            HabitFrequencyType.WEEKDAYS -> {
                val scheduled = windowDates.filter { isWeekday(it) }
                if (scheduled.isEmpty()) return 100
                val completed = scheduled.count { it in completedDates }
                ((completed.toDouble() / scheduled.size) * 100.0).roundToInt().coerceIn(0, 100)
            }
            HabitFrequencyType.X_PER_WEEK -> {
                val target = habit.frequencyTarget.coerceIn(1, 7)
                val datesByWeek = windowDates.groupBy { weekStart(it) }
                var expectedTotal = 0
                var achievedTotal = 0
                for ((_, datesInWeek) in datesByWeek) {
                    val expectedForWeek = minOf(target, datesInWeek.size)
                    val completedInWeek = datesInWeek.count { it in completedDates }
                    expectedTotal += expectedForWeek
                    achievedTotal += minOf(completedInWeek, expectedForWeek)
                }
                if (expectedTotal == 0) 0
                else ((achievedTotal.toDouble() / expectedTotal) * 100.0).roundToInt().coerceIn(0, 100)
            }
        }
    }

    private fun isWeekday(date: LocalDate): Boolean {
        return date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY
    }

    private fun latestWeekdayOnOrBefore(date: LocalDate): LocalDate {
        var cursor = date
        while (!isWeekday(cursor)) {
            cursor = cursor.minusDays(1)
        }
        return cursor
    }

    private fun previousWeekday(date: LocalDate): LocalDate {
        var cursor = date.minusDays(1)
        while (!isWeekday(cursor)) {
            cursor = cursor.minusDays(1)
        }
        return cursor
    }

    private fun nextWeekday(date: LocalDate): LocalDate {
        var cursor = date.plusDays(1)
        while (!isWeekday(cursor)) {
            cursor = cursor.plusDays(1)
        }
        return cursor
    }

    private fun weekStart(date: LocalDate): LocalDate {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}
