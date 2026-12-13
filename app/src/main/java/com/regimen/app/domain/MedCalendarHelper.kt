package com.regimen.app.domain

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class MedDayStatus {
    ALL_TAKEN,
    PARTIAL,
    SKIPPED,
    MISSED,
    NONE
}

data class MedDaySummary(
    val date: LocalDate,
    val expectedCount: Int,
    val takenCount: Int,
    val skippedCount: Int,
    val prnCount: Int,
    val status: MedDayStatus
)

data class MedMonthSummary(
    val allTakenDays: Int,
    val partialDays: Int,
    val skippedDays: Int,
    val totalPrnLogs: Int
)

object MedCalendarHelper {

    fun summarizeDaysForMonth(
        yearMonth: YearMonth,
        medications: List<Medication>,
        schedules: List<MedSchedule>,
        logs: List<MedLog>,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
        filterMedId: Long? = null
    ): Map<LocalDate, MedDaySummary> {
        val scheduledMedIds = if (filterMedId != null) {
            medications
                .filter { it.id == filterMedId && !it.isPrn }
                .map { it.id }
                .toSet()
        } else {
            medications
                .filter { it.isActive && !it.isPrn }
                .map { it.id }
                .toSet()
        }

        val relevantSchedules = schedules.filter { it.medId in scheduledMedIds }

        val scheduledLogByKey = HashMap<Pair<Long, LocalDate>, MedLog>()
        val earliestLogDateBySchedule = HashMap<Long, LocalDate>()
        val prnCountByDate = HashMap<LocalDate, Int>()

        for (log in logs) {
            val scheduleId = log.scheduleId
            if (scheduleId != null) {
                if (filterMedId != null && log.medId != filterMedId) continue
                val date = Instant.ofEpochMilli(log.scheduledFor).atZone(zoneId).toLocalDate()
                val existingEarliest = earliestLogDateBySchedule[scheduleId]
                if (existingEarliest == null || date.isBefore(existingEarliest)) {
                    earliestLogDateBySchedule[scheduleId] = date
                }
                if (YearMonth.from(date) == yearMonth) {
                    val key = scheduleId to date
                    val existing = scheduledLogByKey[key]
                    if (existing == null || log.loggedAt >= existing.loggedAt) {
                        scheduledLogByKey[key] = log
                    }
                }
            } else {
                if (log.status != MedLogStatus.TAKEN) continue
                if (filterMedId != null && log.medId != filterMedId) continue
                val date = Instant.ofEpochMilli(log.loggedAt).atZone(zoneId).toLocalDate()
                if (YearMonth.from(date) == yearMonth) {
                    prnCountByDate[date] = (prnCountByDate[date] ?: 0) + 1
                }
            }
        }

        val daysInMonth = yearMonth.lengthOfMonth()
        val result = LinkedHashMap<LocalDate, MedDaySummary>(daysInMonth)

        for (day in 1..daysInMonth) {
            val date = yearMonth.atDay(day)
            if (date.isAfter(today)) {
                result[date] = MedDaySummary(
                    date = date,
                    expectedCount = 0,
                    takenCount = 0,
                    skippedCount = 0,
                    prnCount = 0,
                    status = MedDayStatus.NONE
                )
                continue
            }

            var expected = 0
            var taken = 0
            var skipped = 0

            for (schedule in relevantSchedules) {
                if (!DaysOfWeekMask.contains(schedule.daysOfWeekMask, date.dayOfWeek)) {
                    continue
                }
                if (date.isBefore(today)) {
                    val earliest = earliestLogDateBySchedule[schedule.id]
                    if (earliest == null || date.isBefore(earliest)) {
                        continue
                    }
                }
                expected++
                when (scheduledLogByKey[schedule.id to date]?.status) {
                    MedLogStatus.TAKEN -> taken++
                    MedLogStatus.SKIPPED -> skipped++
                    null -> Unit
                }
            }

            val prnCount = prnCountByDate[date] ?: 0
            val status = when {
                expected == 0 -> if (prnCount > 0) MedDayStatus.ALL_TAKEN else MedDayStatus.NONE
                taken == expected -> MedDayStatus.ALL_TAKEN
                taken > 0 -> MedDayStatus.PARTIAL
                skipped == expected -> MedDayStatus.SKIPPED
                skipped > 0 -> MedDayStatus.PARTIAL
                else -> MedDayStatus.MISSED
            }

            result[date] = MedDaySummary(
                date = date,
                expectedCount = expected,
                takenCount = taken,
                skippedCount = skipped,
                prnCount = prnCount,
                status = status
            )
        }

        return result
    }

    fun summarizeMonth(days: Map<LocalDate, MedDaySummary>): MedMonthSummary {
        var allTaken = 0
        var partial = 0
        var skipped = 0
        var prnLogs = 0

        for (day in days.values) {
            prnLogs += day.prnCount
            when (day.status) {
                MedDayStatus.ALL_TAKEN -> allTaken++
                MedDayStatus.PARTIAL -> partial++
                MedDayStatus.SKIPPED -> skipped++
                MedDayStatus.MISSED, MedDayStatus.NONE -> Unit
            }
        }

        return MedMonthSummary(
            allTakenDays = allTaken,
            partialDays = partial,
            skippedDays = skipped,
            totalPrnLogs = prnLogs
        )
    }
}
