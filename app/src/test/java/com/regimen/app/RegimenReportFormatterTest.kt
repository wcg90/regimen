package com.regimen.app.export

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.domain.ComplianceReportCalculator
import com.regimen.app.domain.ReportWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class RegimenReportFormatterTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun csvEscapeQuotesCommasQuotesAndNewlines() {
        assertEquals("plain", RegimenReportFormatter.csvEscape("plain"))
        assertEquals("\"Vitamin D, 2000 IU\"", RegimenReportFormatter.csvEscape("Vitamin D, 2000 IU"))
        assertEquals("\"Med \"\"A\"\"\"", RegimenReportFormatter.csvEscape("Med \"A\""))
        assertEquals("\"Line1\nLine2\"", RegimenReportFormatter.csvEscape("Line1\nLine2"))
    }

    @Test
    fun geminiPayloadAndRawCsvPreserveDosageSnapshot() {
        val today = LocalDate.of(2026, 12, 13)
        // Current dosage is now 20 mg, while historical log snapshot was 10 mg
        val med = Medication(
            id = 1L,
            name = "Med, With Comma",
            currentDosage = "20",
            unit = "mg",
            pillCount = 12.0,
            refillThreshold = 5.0
        )
        val schedule = MedSchedule(
            id = 10L,
            medId = 1L,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = 480,
            daysOfWeekMask = DaysOfWeekMask.ALL_DAYS
        )
        val ts = today.atTime(8, 15).atZone(utc).toInstant().toEpochMilli()
        val medLog = MedLog(
            id = 100L,
            medId = 1L,
            scheduleId = 10L,
            scheduledFor = ts,
            loggedAt = ts,
            status = MedLogStatus.TAKEN,
            dosageSnapshot = "10 mg",
            quantityTaken = 1.0
        )
        val habit = Habit(
            id = 2L,
            name = "Hydrate",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            createdAt = today.minusDays(5).atStartOfDay(utc).toInstant().toEpochMilli()
        )
        val habitLog = HabitLog(
            id = 200L,
            habitId = 2L,
            dateEpochDay = today.toEpochDay(),
            value = 1.0,
            completed = true,
            source = HabitLogSource.MANUAL,
            updatedAt = ts
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = listOf(med),
            schedules = listOf(schedule),
            medLogs = listOf(medLog),
            habits = listOf(habit),
            habitLogs = listOf(habitLog),
            today = today,
            zoneId = utc
        )

        val geminiPayload = RegimenReportFormatter.formatGeminiPayload(
            report = report,
            medications = listOf(med),
            schedules = listOf(schedule),
            medLogs = listOf(medLog),
            habits = listOf(habit),
            habitLogs = listOf(habitLog),
            zoneId = utc
        )
        assertTrue(geminiPayload.contains("MEDS_SUMMARY_CSV"))
        assertTrue(geminiPayload.contains("DAILY_MED_LOGS_CSV"))
        assertTrue(geminiPayload.contains("HABIT_SUMMARY_CSV"))
        assertTrue(geminiPayload.contains("DAILY_HABIT_LOGS_CSV"))
        assertTrue(geminiPayload.contains("\"Med, With Comma\",10 mg,MORNING,TAKEN"))

        val rawCsv = RegimenReportFormatter.formatRawCsv(
            report = report,
            medications = listOf(med),
            schedules = listOf(schedule),
            medLogs = listOf(medLog),
            habits = listOf(habit),
            habitLogs = listOf(habitLog),
            zoneId = utc
        )
        assertTrue(rawCsv.startsWith("record_type,date,timestamp,name,dosage_or_unit,block_or_frequency,status,quantity_or_value,source"))
        assertTrue(rawCsv.contains("MEDICATION,2026-12-13"))
        assertTrue(rawCsv.contains("10 mg"))
        assertTrue(rawCsv.contains("HABIT,2026-12-13"))
    }

    @Test
    fun formattersHandleEmptyStateGracefully() {
        val today = LocalDate.of(2026, 12, 13)
        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = emptyList(),
            schedules = emptyList(),
            medLogs = emptyList(),
            habits = emptyList(),
            habitLogs = emptyList(),
            today = today,
            zoneId = utc
        )

        val geminiPayload = RegimenReportFormatter.formatGeminiPayload(
            report = report,
            medications = emptyList(),
            schedules = emptyList(),
            medLogs = emptyList(),
            habits = emptyList(),
            habitLogs = emptyList(),
            zoneId = utc
        )
        assertTrue(geminiPayload.contains("MedAdherence=0% (0/0)"))
        assertTrue(geminiPayload.contains("DAILY_HABIT_LOGS_CSV"))

        val rawCsv = RegimenReportFormatter.formatRawCsv(
            report = report,
            medications = emptyList(),
            schedules = emptyList(),
            medLogs = emptyList(),
            habits = emptyList(),
            habitLogs = emptyList(),
            zoneId = utc
        )
        val lines = rawCsv.trim().lines()
        assertEquals(1, lines.size)
    }

    @Test
    fun backdatedScheduledMedLogUsesScheduledForDateAndHabitExportsIncludeSkipped() {
        val today = LocalDate.of(2026, 12, 13)
        val twoDaysAgo = today.minusDays(2)
        val tenDaysAgo = today.minusDays(10)
        val med = Medication(
            id = 1L,
            name = "Aspirin",
            currentDosage = "81",
            unit = "mg",
            createdAt = tenDaysAgo.atStartOfDay(utc).toInstant().toEpochMilli()
        )
        val schedule = MedSchedule(10L, 1L, TimeBlock.MORNING, 480, DaysOfWeekMask.ALL_DAYS)
        val loggedTodayTs = today.atTime(19, 0).atZone(utc).toInstant().toEpochMilli()
        val inWindowBackdated = MedLog(
            id = 1L,
            medId = 1L,
            scheduleId = 10L,
            scheduledFor = twoDaysAgo.atTime(8, 0).atZone(utc).toInstant().toEpochMilli(),
            loggedAt = loggedTodayTs,
            status = MedLogStatus.TAKEN,
            dosageSnapshot = "81 mg",
            quantityTaken = 1.0
        )
        val outsideWindowBackdated = MedLog(
            id = 2L,
            medId = 1L,
            scheduleId = 10L,
            scheduledFor = tenDaysAgo.atTime(8, 0).atZone(utc).toInstant().toEpochMilli(),
            loggedAt = loggedTodayTs,
            status = MedLogStatus.TAKEN,
            dosageSnapshot = "81 mg",
            quantityTaken = 1.0
        )
        val habit = Habit(
            id = 2L,
            name = "Stretch",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            createdAt = twoDaysAgo.atStartOfDay(utc).toInstant().toEpochMilli()
        )
        val skippedHabitLog = HabitLog(
            id = 20L,
            habitId = 2L,
            dateEpochDay = twoDaysAgo.toEpochDay(),
            value = 0.0,
            completed = false,
            skipped = true,
            source = HabitLogSource.MANUAL,
            updatedAt = loggedTodayTs
        )

        val report = ComplianceReportCalculator.calculate(
            window = ReportWindow.DAYS_7,
            medications = listOf(med),
            schedules = listOf(schedule),
            medLogs = listOf(inWindowBackdated, outsideWindowBackdated),
            habits = listOf(habit),
            habitLogs = listOf(skippedHabitLog),
            today = today,
            zoneId = utc
        )

        val gemini = RegimenReportFormatter.formatGeminiPayload(
            report = report,
            medications = listOf(med),
            schedules = listOf(schedule),
            medLogs = listOf(inWindowBackdated, outsideWindowBackdated),
            habits = listOf(habit),
            habitLogs = listOf(skippedHabitLog),
            zoneId = utc
        )
        assertTrue(gemini.contains("2026-12-11,2026-12-13T19:00:00Z,Aspirin,81 mg,MORNING,TAKEN"))
        assertTrue(!gemini.contains("2026-12-03,"))
        assertTrue(gemini.contains("habit_name,completed,target,skipped,completion_pct,current_streak,hc_linked"))
        assertTrue(gemini.contains("date,habit_name,completed,skipped,value,source"))
        assertTrue(gemini.contains("2026-12-11,Stretch,false,true,0,MANUAL"))

        val rawCsv = RegimenReportFormatter.formatRawCsv(
            report = report,
            medications = listOf(med),
            schedules = listOf(schedule),
            medLogs = listOf(inWindowBackdated, outsideWindowBackdated),
            habits = listOf(habit),
            habitLogs = listOf(skippedHabitLog),
            zoneId = utc
        )
        assertTrue(rawCsv.contains("MEDICATION,2026-12-11,2026-12-13T19:00:00Z,Aspirin"))
        assertTrue(!rawCsv.contains("MEDICATION,2026-12-03"))
        assertTrue(rawCsv.contains("HABIT,2026-12-11,2026-12-13T19:00:00Z,Stretch,,DAILY,SKIPPED"))
    }

    @Test
    fun distinguishesOffScheduleScheduledMedLogsFromPrnInExports() {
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
        val tuesdayOffScheduleTs = tuesday.atTime(18, 0).atZone(utc).toInstant().toEpochMilli()
        val tuesdayPrnTs = tuesday.atTime(12, 0).atZone(utc).toInstant().toEpochMilli()

        val medLogs = listOf(
            MedLog(1L, 1L, 10L, sundaySkippedTs, sundaySkippedTs, MedLogStatus.SKIPPED, "50000 IU", 0.0),
            MedLog(2L, 1L, null, tuesdayOffScheduleTs, tuesdayOffScheduleTs, MedLogStatus.TAKEN, "50000 IU", 1.0),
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

        val gemini = RegimenReportFormatter.formatGeminiPayload(
            report = report,
            medications = listOf(weeklyMed, prnMed),
            schedules = listOf(sundaySchedule),
            medLogs = medLogs,
            habits = emptyList(),
            habitLogs = emptyList(),
            zoneId = utc
        )
        assertTrue(gemini.contains("PRNDoses=1, OffScheduleDoses=1"))
        assertTrue(gemini.contains("med_name,current_dosage,taken,expected,skipped,missed,off_schedule,adherence_pct,low_supply,pill_count"))
        assertTrue(gemini.contains("Vitamin D,50000 IU,0,1,1,0,1,0,false,3"))
        assertTrue(gemini.contains("2026-12-29,2026-12-29T18:00:00Z,Vitamin D,50000 IU,OFF_SCHEDULE,TAKEN,1,false"))
        assertTrue(gemini.contains("2026-12-29,2026-12-29T12:00:00Z,Ibuprofen,400 mg,PRN,TAKEN,1,true"))

        val rawCsv = RegimenReportFormatter.formatRawCsv(
            report = report,
            medications = listOf(weeklyMed, prnMed),
            schedules = listOf(sundaySchedule),
            medLogs = medLogs,
            habits = emptyList(),
            habitLogs = emptyList(),
            zoneId = utc
        )
        assertTrue(rawCsv.contains("MEDICATION,2026-12-29,2026-12-29T18:00:00Z,Vitamin D,50000 IU,OFF_SCHEDULE,TAKEN,1,OFF_SCHEDULE"))
        assertTrue(rawCsv.contains("MEDICATION,2026-12-29,2026-12-29T12:00:00Z,Ibuprofen,400 mg,PRN,TAKEN,1,PRN"))
    }

    @Test
    fun formatGlp1GeminiPayloadIncludesTitrationVialsAndShots() {
        val vial = com.regimen.app.data.entity.Glp1Vial(
            id = 9L,
            vialNumber = "#9",
            compound = com.regimen.app.data.model.Glp1Compound.TIRZEPATIDE,
            blend = "Tirzepatide and Vitamin B6",
            concentrationMgPerMl = 17.0,
            initialMg = 68.0,
            remainingMg = 11.9,
            status = com.regimen.app.data.model.Glp1VialStatus.OPEN,
            provider = "Pomegranate",
            pharmacy = "BPI Labs",
            costAmount = 114.75
        )
        val shotDate = LocalDate.of(2026, 12, 29)
        val shot = com.regimen.app.data.entity.Glp1Shot(
            id = 1L,
            compound = com.regimen.app.data.model.Glp1Compound.TIRZEPATIDE,
            doseMg = 15.0,
            loggedAt = shotDate.atTime(17, 15).atZone(utc).toInstant().toEpochMilli(),
            site = com.regimen.app.data.model.InjectionSite.THIGH_RIGHT,
            pain = com.regimen.app.data.model.InjectionPain.NONE
        )
        val usage = com.regimen.app.data.entity.Glp1ShotVialUsage(
            id = 1L,
            shotId = 1L,
            vialId = 9L,
            amountMg = 15.0,
            unitsDrawn = 88.24
        )
        val payload = RegimenReportFormatter.formatGlp1GeminiPayload(
            activeCompound = com.regimen.app.data.model.Glp1Compound.TIRZEPATIDE,
            targetIntervalDays = 7,
            glp1Shots = listOf(shot),
            glp1Vials = listOf(vial),
            glp1Usages = listOf(usage),
            zoneId = utc
        )
        assertTrue(payload.contains("GLP1_OVERVIEW:"))
        assertTrue(payload.contains("GLP1_TITRATION_CSV"))
        assertTrue(payload.contains("GLP1_VIALS_CSV"))
        assertTrue(payload.contains("GLP1_SHOTS_CSV"))
        assertTrue(payload.contains("#9,Tirzepatide"))
        assertTrue(payload.contains("Thigh: Right,No pain,#9"))
    }
}
