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

    @Test
    fun clipsNewlyAddedMedicationBeforeCreatedAtWhileTrackingMissedDaysAfterCreation() {
        val today = LocalDate.of(2026, 12, 13)
        val brandNewMed = Medication(
            id = 1L,
            name = "New Med",
            currentDosage = "5",
            unit = "mg",
            createdAt = today.atStartOfDay(utc).toInstant().toEpochMilli()
        )
        val threeDayOldMed = Medication(
            id = 2L,
            name = "Started 2 Days Ago",
            currentDosage = "10",
            unit = "mg",
            createdAt = today.minusDays(2).atStartOfDay(utc).toInstant().toEpochMilli()
        )
        val schedules = listOf(
            MedSchedule(10L, 1L, TimeBlock.MORNING, 480, DaysOfWeekMask.ALL_DAYS),
            MedSchedule(20L, 2L, TimeBlock.MORNING, 480, DaysOfWeekMask.ALL_DAYS)
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = listOf(brandNewMed, threeDayOldMed),
            schedules = schedules,
            medLogs = emptyList(),
            habits = emptyList(),
            habitLogs = emptyList(),
            today = today,
            zoneId = utc
        )

        val newMedSummary = report.medSummaries.first { it.medId == 1L }
        assertEquals(1, newMedSummary.expectedCount)
        assertEquals(1, newMedSummary.missedCount)

        val olderMedSummary = report.medSummaries.first { it.medId == 2L }
        assertEquals(3, olderMedSummary.expectedCount)
        assertEquals(3, olderMedSummary.missedCount)
    }

    @Test
    fun tracksHabitSkippedCountWhileKeepingStrictCompletionPercent() {
        val today = LocalDate.of(2026, 12, 13)
        val habit = Habit(
            id = 1L,
            name = "Journal",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            createdAt = today.minusDays(3).atStartOfDay(utc).toInstant().toEpochMilli() // 4 days total
        )
        val logs = listOf(
            HabitLog(1L, 1L, today.minusDays(3).toEpochDay(), 1.0, completed = true, skipped = false),
            HabitLog(2L, 1L, today.minusDays(2).toEpochDay(), 1.0, completed = true, skipped = false),
            HabitLog(3L, 1L, today.minusDays(1).toEpochDay(), 0.0, completed = false, skipped = true)
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = emptyList(),
            schedules = emptyList(),
            medLogs = emptyList(),
            habits = listOf(habit),
            habitLogs = logs,
            today = today,
            zoneId = utc
        )

        val summary = report.habitSummaries.single()
        assertEquals(2, summary.completedCount)
        assertEquals(4, summary.targetCount)
        assertEquals(1, summary.skippedCount)
        // Strict: 2 / 4 = 50% (skipped still lowers adherence %)
        assertEquals(50, summary.completionPercent)
    }

    @Test
    fun separatesOffScheduleScheduledMedDosesFromPrnDosesAndKeepsStrictAdherence() {
        val sunday = LocalDate.of(2026, 12, 27)
        val tuesday = LocalDate.of(2026, 12, 29)
        val createdAt = sunday.minusDays(7).atStartOfDay(utc).toInstant().toEpochMilli()

        val weeklyMed = Medication(
            id = 1L,
            name = "Vitamin D",
            currentDosage = "50000",
            unit = "IU",
            isPrn = false,
            pillCount = 3.0,
            refillThreshold = 1.0,
            isActive = true,
            createdAt = createdAt
        )
        val prnMed = Medication(
            id = 2L,
            name = "Ibuprofen",
            currentDosage = "400",
            unit = "mg",
            isPrn = true,
            pillCount = 20.0,
            refillThreshold = 5.0,
            isActive = true,
            createdAt = createdAt
        )
        val sundaySchedule = MedSchedule(
            id = 10L,
            medId = 1L,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = 480,
            daysOfWeekMask = DaysOfWeekMask.SUNDAY
        )

        val sundaySkippedTs = sunday.atTime(8, 0).atZone(utc).toInstant().toEpochMilli()
        val tuesdayMakeupTs = tuesday.atTime(18, 0).atZone(utc).toInstant().toEpochMilli()
        val tuesdayPrnTs = tuesday.atTime(12, 0).atZone(utc).toInstant().toEpochMilli()

        val medLogs = listOf(
            MedLog(1L, 1L, 10L, sundaySkippedTs, sundaySkippedTs, MedLogStatus.SKIPPED, "50000 IU", 0.0),
            MedLog(2L, 1L, null, tuesdayMakeupTs, tuesdayMakeupTs, MedLogStatus.TAKEN, "50000 IU", 1.0),
            MedLog(3L, 2L, null, tuesdayPrnTs, tuesdayPrnTs, MedLogStatus.TAKEN, "400 mg", 1.0)
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = listOf(weeklyMed, prnMed),
            schedules = listOf(sundaySchedule),
            medLogs = medLogs,
            habits = emptyList(),
            habitLogs = emptyList(),
            today = tuesday,
            zoneId = utc
        )

        assertEquals(1, report.totalScheduledExpected)
        assertEquals(0, report.totalScheduledTaken)
        assertEquals(0, report.overallMedAdherencePercent)
        assertEquals(1, report.totalPrnDoses)
        assertEquals(1, report.totalOffScheduleDoses)

        val summary = report.medSummaries.single()
        assertEquals(0, summary.takenCount)
        assertEquals(1, summary.expectedCount)
        assertEquals(1, summary.skippedCount)
        assertEquals(0, summary.missedCount)
        assertEquals(1, summary.offScheduleCount)
        assertEquals(0, summary.adherencePercent)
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
