package com.regimen.app.domain

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.MedLogStatus
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

enum class ReportWindow(
    val days: Int,
    val label: String
) {
    DAYS_7(7, "7 Days"),
    DAYS_30(30, "30 Days")
}

data class MedComplianceSummary(
    val medId: Long,
    val name: String,
    val currentDosage: String,
    val takenCount: Int,
    val expectedCount: Int,
    val skippedCount: Int,
    val missedCount: Int,
    val adherencePercent: Int,
    val isLowSupply: Boolean,
    val pillCount: Double,
    val offScheduleCount: Int = 0
)

data class HabitComplianceSummary(
    val habitId: Long,
    val name: String,
    val completedCount: Int,
    val targetCount: Int,
    val completionPercent: Int,
    val currentStreak: Int,
    val isWeeklyTarget: Boolean,
    val isHealthConnectLinked: Boolean,
    val skippedCount: Int = 0
)

data class ComplianceReport(
    val window: ReportWindow,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val overallMedAdherencePercent: Int,
    val totalScheduledTaken: Int,
    val totalScheduledExpected: Int,
    val totalPrnDoses: Int,
    val totalOffScheduleDoses: Int = 0,
    val lowSupplyMedCount: Int,
    val medSummaries: List<MedComplianceSummary>,
    val overallHabitCompletionPercent: Int,
    val totalHabitCompleted: Int,
    val totalHabitTarget: Int,
    val activeStreakCount: Int,
    val habitSummaries: List<HabitComplianceSummary>
)

object ComplianceReportCalculator {

    fun calculate(
        window: ReportWindow,
        medications: List<Medication>,
        schedules: List<MedSchedule>,
        medLogs: List<MedLog>,
        habits: List<Habit>,
        habitLogs: List<HabitLog>,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ComplianceReport {
        val startDate = today.minusDays((window.days - 1).toLong())
        val windowDates = datesBetween(startDate, today)

        val medById = medications.associateBy { it.id }
        val schedulesByMed = schedules.groupBy { it.medId }
        val scheduledLogByKey = medLogs
            .filter { it.scheduleId != null }
            .associateBy { log ->
                val date = Instant.ofEpochMilli(log.scheduledFor).atZone(zoneId).toLocalDate()
                log.scheduleId!! to date
            }
        val earliestScheduledDateByMed = HashMap<Long, LocalDate>()
        for (log in medLogs) {
            if (log.scheduleId == null) continue
            val date = Instant.ofEpochMilli(log.scheduledFor).atZone(zoneId).toLocalDate()
            val existing = earliestScheduledDateByMed[log.medId]
            if (existing == null || date.isBefore(existing)) {
                earliestScheduledDateByMed[log.medId] = date
            }
        }

        val offScheduleByMed = HashMap<Long, Int>()
        var totalPrnDoses = 0
        var totalOffScheduleDoses = 0
        for (log in medLogs) {
            if (log.scheduleId != null || log.status != MedLogStatus.TAKEN) continue
            val logDate = Instant.ofEpochMilli(log.loggedAt).atZone(zoneId).toLocalDate()
            if (logDate.isBefore(startDate) || logDate.isAfter(today)) continue
            if (medById[log.medId]?.isPrn == false) {
                offScheduleByMed[log.medId] = (offScheduleByMed[log.medId] ?: 0) + 1
                totalOffScheduleDoses++
            } else {
                totalPrnDoses++
            }
        }

        val activeScheduledMeds = medications
            .filter { it.isActive && !it.isPrn }
            .sortedBy { it.name.lowercase() }

        var totalMedTaken = 0
        var totalMedExpected = 0

        val medSummaries = activeScheduledMeds.map { med ->
            val medSchedules = schedulesByMed[med.id].orEmpty()
            val earliestLog = earliestScheduledDateByMed[med.id]
            val effectiveCreated = if (med.createdAt > 0L) {
                val createdDate = Instant.ofEpochMilli(med.createdAt).atZone(zoneId).toLocalDate()
                if (createdDate.isAfter(today)) today else createdDate
            } else {
                null
            }
            val medStartDate = when {
                earliestLog != null && effectiveCreated != null -> minOf(effectiveCreated, earliestLog)
                earliestLog != null -> earliestLog
                effectiveCreated != null -> effectiveCreated
                else -> startDate
            }
            val effectiveMedStart = maxOf(startDate, medStartDate)
            val medDates = datesBetween(effectiveMedStart, today)

            var taken = 0
            var skipped = 0
            var missed = 0
            var expected = 0

            for (schedule in medSchedules) {
                for (date in medDates) {
                    if (!DaysOfWeekMask.contains(schedule.daysOfWeekMask, date.dayOfWeek)) {
                        continue
                    }
                    expected++
                    when (scheduledLogByKey[schedule.id to date]?.status) {
                        MedLogStatus.TAKEN -> taken++
                        MedLogStatus.SKIPPED -> skipped++
                        null -> missed++
                    }
                }
            }

            totalMedTaken += taken
            totalMedExpected += expected

            val adherence = if (expected == 0) {
                0
            } else {
                ((taken.toDouble() / expected) * 100.0).roundToInt().coerceIn(0, 100)
            }

            MedComplianceSummary(
                medId = med.id,
                name = med.name,
                currentDosage = med.formattedDosage(),
                takenCount = taken,
                expectedCount = expected,
                skippedCount = skipped,
                missedCount = missed,
                adherencePercent = adherence,
                isLowSupply = med.isLowSupply(),
                pillCount = med.pillCount,
                offScheduleCount = offScheduleByMed[med.id] ?: 0
            )
        }

        val overallMedAdherence = if (totalMedExpected == 0) {
            0
        } else {
            ((totalMedTaken.toDouble() / totalMedExpected) * 100.0).roundToInt().coerceIn(0, 100)
        }

        val lowSupplyMedCount = medications.count { it.isActive && it.isLowSupply() }

        val activeHabits = habits
            .filter { !it.isArchived }
            .sortedWith(compareBy<Habit> { it.sortOrder }.thenBy { it.id })
        val habitLogsByHabit = habitLogs.groupBy { it.habitId }

        var totalHabitCompleted = 0
        var totalHabitTarget = 0

        val habitSummaries = activeHabits.map { habit ->
            val logs = habitLogsByHabit[habit.id].orEmpty()
            val stats = HabitStatsCalculator.calculate(
                habit = habit,
                logs = logs,
                today = today,
                zoneId = zoneId
            )

            val createdDate = Instant.ofEpochMilli(habit.createdAt).atZone(zoneId).toLocalDate()
            val effectiveCreated = if (createdDate.isAfter(today)) today else createdDate
            val effectiveStart = maxOf(startDate, effectiveCreated)
            val habitDates = datesBetween(effectiveStart, today)
            val completedDates = logs
                .filter { it.completed }
                .map { LocalDate.ofEpochDay(it.dateEpochDay) }
                .toSet()
            val skippedDates = logs
                .filter { it.skipped && !it.completed }
                .map { LocalDate.ofEpochDay(it.dateEpochDay) }
                .toSet()

            val skippedCount = when (habit.frequencyType) {
                HabitFrequencyType.WEEKDAYS -> habitDates.count {
                    it.dayOfWeek != DayOfWeek.SATURDAY &&
                        it.dayOfWeek != DayOfWeek.SUNDAY &&
                        it in skippedDates
                }
                HabitFrequencyType.DAILY, HabitFrequencyType.X_PER_WEEK ->
                    habitDates.count { it in skippedDates }
            }

            val (completed, target) = when (habit.frequencyType) {
                HabitFrequencyType.DAILY -> {
                    habitDates.count { it in completedDates } to habitDates.size
                }
                HabitFrequencyType.WEEKDAYS -> {
                    val weekdays = habitDates.filter {
                        it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY
                    }
                    weekdays.count { it in completedDates } to weekdays.size
                }
                HabitFrequencyType.X_PER_WEEK -> {
                    val weeklyTarget = habit.frequencyTarget.coerceIn(1, 7)
                    val byWeek = habitDates.groupBy {
                        it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    }
                    var achievedSum = 0
                    var expectedSum = 0
                    for ((_, datesInWeek) in byWeek) {
                        val expectedForWeek = minOf(weeklyTarget, datesInWeek.size)
                        val completedInWeek = datesInWeek.count { it in completedDates }
                        expectedSum += expectedForWeek
                        achievedSum += minOf(completedInWeek, expectedForWeek)
                    }
                    achievedSum to expectedSum
                }
            }

            totalHabitCompleted += completed
            totalHabitTarget += target

            val pct = if (target == 0) {
                0
            } else {
                ((completed.toDouble() / target) * 100.0).roundToInt().coerceIn(0, 100)
            }

            HabitComplianceSummary(
                habitId = habit.id,
                name = habit.name,
                completedCount = completed,
                targetCount = target,
                completionPercent = pct,
                currentStreak = stats.currentStreak,
                isWeeklyTarget = habit.frequencyType == HabitFrequencyType.X_PER_WEEK,
                isHealthConnectLinked = habit.healthConnectMetric != HealthConnectMetric.NONE,
                skippedCount = skippedCount
            )
        }

        val overallHabitCompletion = if (totalHabitTarget == 0) {
            0
        } else {
            ((totalHabitCompleted.toDouble() / totalHabitTarget) * 100.0).roundToInt().coerceIn(0, 100)
        }

        val activeStreakCount = habitSummaries.count { it.currentStreak > 0 }

        return ComplianceReport(
            window = window,
            startDate = startDate,
            endDate = today,
            overallMedAdherencePercent = overallMedAdherence,
            totalScheduledTaken = totalMedTaken,
            totalScheduledExpected = totalMedExpected,
            totalPrnDoses = totalPrnDoses,
            totalOffScheduleDoses = totalOffScheduleDoses,
            lowSupplyMedCount = lowSupplyMedCount,
            medSummaries = medSummaries,
            overallHabitCompletionPercent = overallHabitCompletion,
            totalHabitCompleted = totalHabitCompleted,
            totalHabitTarget = totalHabitTarget,
            activeStreakCount = activeStreakCount,
            habitSummaries = habitSummaries
        )
    }

    private fun datesBetween(start: LocalDate, end: LocalDate): List<LocalDate> {
        if (start.isAfter(end)) return emptyList()
        return generateSequence(start) { d ->
            val next = d.plusDays(1)
            if (next.isAfter(end)) null else next
        }.toList()
    }
}
