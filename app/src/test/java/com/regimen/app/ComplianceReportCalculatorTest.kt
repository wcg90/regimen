package com.regimen.app.domain

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ComplianceReportCalculatorTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun calculates7DayMedicationAdherencePrnCountsAndLowSupply() {
        val today = LocalDate.of(2026, 12, 13) // Sunday; 7-day window = Dec 7..Dec 13
        val med1 = Medication(
            id = 1L,
            name = "Lisinopril",
            currentDosage = "20",
            unit = "mg",
            isPrn = false,
            pillCount = 5.0,
            refillThreshold = 7.0,
            isActive = true
        )
        val med2 = Medication(
            id = 2L,
            name = "Ibuprofen",
            currentDosage = "400",
            unit = "mg",
            isPrn = true,
            pillCount = 20.0,
            refillThreshold = 5.0,
            isActive = true
        )
        val schedule = MedSchedule(
            id = 10L,
            medId = 1L,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = 480,
            daysOfWeekMask = DaysOfWeekMask.ALL_DAYS,
            nagIntervalMinutes = 10
        )

        // 5 taken, 1 skipped, 1 missed out of 7 expected; 2 PRN doses in window + 1 PRN outside window
        val medLogs = listOf(
            scheduledLog(1L, 1L, 10L, today.minusDays(6), MedLogStatus.TAKEN),
            scheduledLog(2L, 1L, 10L, today.minusDays(5), MedLogStatus.TAKEN),
            scheduledLog(3L, 1L, 10L, today.minusDays(4), MedLogStatus.TAKEN),
            scheduledLog(4L, 1L, 10L, today.minusDays(3), MedLogStatus.TAKEN),
            scheduledLog(5L, 1L, 10L, today.minusDays(2), MedLogStatus.TAKEN),
            scheduledLog(6L, 1L, 10L, today.minusDays(1), MedLogStatus.SKIPPED),
            prnLog(7L, 2L, today.minusDays(2)),
            prnLog(8L, 2L, today),
            prnLog(9L, 2L, today.minusDays(10))
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = listOf(med1, med2),
            schedules = listOf(schedule),
            medLogs = medLogs,
            habits = emptyList(),
            habitLogs = emptyList(),
            today = today,
            zoneId = utc
        )

        assertEquals(7, report.totalScheduledExpected)
        assertEquals(5, report.totalScheduledTaken)
        assertEquals(71, report.overallMedAdherencePercent)
        assertEquals(2, report.totalPrnDoses)
        assertEquals(1, report.lowSupplyMedCount)

        val medSummary = report.medSummaries.single()
        assertEquals(5, medSummary.takenCount)
        assertEquals(1, medSummary.skippedCount)
        assertEquals(1, medSummary.missedCount)
        assertTrue(medSummary.isLowSupply)
    }

    @Test
    fun calculates30DayFlexibleHabitTargetsAndStreaks() {
        val today = LocalDate.of(2026, 12, 13) // Sunday (end of ISO week Dec 7..Dec 13)
        val createdAt = today.minusDays(40).atStartOfDay(utc).toInstant().toEpochMilli()

        val weekdayHabit = Habit(
            id = 1L,
            name = "Stretch",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.WEEKDAYS,
            healthConnectMetric = HealthConnectMetric.NONE,
            createdAt = createdAt
        )
        val weeklyHabit = Habit(
            id = 2L,
            name = "Walk 30m",
            type = HabitType.NUMERIC,
            targetValue = 30.0,
            unit = "min",
            frequencyType = HabitFrequencyType.X_PER_WEEK,
            frequencyTarget = 3,
            healthConnectMetric = HealthConnectMetric.WALK_SESSION,
            createdAt = createdAt
        )

        val habitLogs = listOf(
            // Dec 7..11 (Mon..Fri): all 5 weekdays completed for Stretch
            HabitLog(1L, 1L, LocalDate.of(2026, 12, 7).toEpochDay(), 1.0, true, source = HabitLogSource.MANUAL),
            HabitLog(2L, 1L, LocalDate.of(2026, 12, 8).toEpochDay(), 1.0, true, source = HabitLogSource.MANUAL),
            HabitLog(3L, 1L, LocalDate.of(2026, 12, 9).toEpochDay(), 1.0, true, source = HabitLogSource.MANUAL),
            HabitLog(4L, 1L, LocalDate.of(2026, 12, 10).toEpochDay(), 1.0, true, source = HabitLogSource.MANUAL),
            HabitLog(5L, 1L, LocalDate.of(2026, 12, 11).toEpochDay(), 1.0, true, source = HabitLogSource.MANUAL),
            // Week Dec 7..13: 3 walking sessions completed -> meets 3/week target
            HabitLog(6L, 2L, LocalDate.of(2026, 12, 8).toEpochDay(), 35.0, true, source = HabitLogSource.HEALTH_CONNECT),
            HabitLog(7L, 2L, LocalDate.of(2026, 12, 10).toEpochDay(), 40.0, true, source = HabitLogSource.HEALTH_CONNECT),
            HabitLog(8L, 2L, LocalDate.of(2026, 12, 12).toEpochDay(), 30.0, true, source = HabitLogSource.HEALTH_CONNECT)
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_30,
            medications = emptyList(),
            schedules = emptyList(),
            medLogs = emptyList(),
            habits = listOf(weekdayHabit, weeklyHabit),
            habitLogs = habitLogs,
            today = today,
            zoneId = utc
        )

        assertEquals(2, report.habitSummaries.size)
        assertEquals(2, report.activeStreakCount)

        val stretchSummary = report.habitSummaries[0]
        assertEquals(5, stretchSummary.completedCount)
        assertEquals(5, stretchSummary.currentStreak)
        assertFalse(stretchSummary.isHealthConnectLinked)

        val walkSummary = report.habitSummaries[1]
        assertEquals(3, walkSummary.completedCount)
        assertEquals(1, walkSummary.currentStreak)
        assertTrue(walkSummary.isWeeklyTarget)
        assertTrue(walkSummary.isHealthConnectLinked)
    }

    private fun scheduledLog(
        id: Long,
        medId: Long,
        scheduleId: Long,
        date: LocalDate,
        status: MedLogStatus
    ): MedLog {
        val ts = date.atTime(8, 0).atZone(utc).toInstant().toEpochMilli()
        return MedLog(
            id = id,
            medId = medId,
            scheduleId = scheduleId,
            scheduledFor = ts,
            loggedAt = ts,
            status = status,
            dosageSnapshot = "20 mg",
            quantityTaken = if (status == MedLogStatus.TAKEN) 1.0 else 0.0
        )
    }

    private fun prnLog(id: Long, medId: Long, date: LocalDate): MedLog {
        val ts = date.atTime(14, 0).atZone(utc).toInstant().toEpochMilli()
        return MedLog(
            id = id,
            medId = medId,
            scheduleId = null,
            scheduledFor = ts,
            loggedAt = ts,
            status = MedLogStatus.TAKEN,
            dosageSnapshot = "400 mg",
            quantityTaken = 1.0
        )
    }
}
