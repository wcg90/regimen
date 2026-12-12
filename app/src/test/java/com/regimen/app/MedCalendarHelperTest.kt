package com.regimen.app.domain

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MedCalendarHelperTest {

    private val utc = ZoneId.of("UTC")

    private fun epochMillis(date: LocalDate, hour: Int = 8): Long =
        date.atTime(hour, 0).atZone(utc).toInstant().toEpochMilli()

    @Test
    fun classifiesAllTakenPartialSkippedMissedAndFutureDaysCorrectly() {
        val med1 = Medication(id = 1L, name = "Lisinopril", currentDosage = "20", unit = "mg")
        val med2 = Medication(id = 2L, name = "Magnesium", currentDosage = "400", unit = "mg")
        val morning = MedSchedule(10L, 1L, TimeBlock.MORNING, 8 * 60, DaysOfWeekMask.ALL_DAYS)
        val evening = MedSchedule(11L, 2L, TimeBlock.EVENING, 20 * 60, DaysOfWeekMask.ALL_DAYS)

        val dec1 = LocalDate.of(2026, 12, 1) // all taken
        val dec2 = LocalDate.of(2026, 12, 2) // 1 taken, 1 missed -> partial
        val dec3 = LocalDate.of(2026, 12, 3) // all skipped
        val dec4 = LocalDate.of(2026, 12, 4) // 0 logs -> missed
        val dec5 = LocalDate.of(2026, 12, 5) // future

        val logs = listOf(
            MedLog(1L, 1L, 10L, epochMillis(dec1, 8), epochMillis(dec1, 8), MedLogStatus.TAKEN, "20 mg", 1.0),
            MedLog(2L, 2L, 11L, epochMillis(dec1, 20), epochMillis(dec1, 20), MedLogStatus.TAKEN, "400 mg", 1.0),
            MedLog(3L, 1L, 10L, epochMillis(dec2, 8), epochMillis(dec2, 8), MedLogStatus.TAKEN, "20 mg", 1.0),
            MedLog(4L, 1L, 10L, epochMillis(dec3, 8), epochMillis(dec3, 8), MedLogStatus.SKIPPED, "20 mg", 0.0),
            MedLog(5L, 2L, 11L, epochMillis(dec3, 20), epochMillis(dec3, 20), MedLogStatus.SKIPPED, "400 mg", 0.0)
        )

        val days = MedCalendarHelper.summarizeDaysForMonth(
            yearMonth = YearMonth.of(2026, 12),
            medications = listOf(med1, med2),
            schedules = listOf(morning, evening),
            logs = logs,
            today = dec4,
            zoneId = utc
        )

        assertEquals(MedDayStatus.ALL_TAKEN, days[dec1]?.status)
        assertEquals(MedDayStatus.PARTIAL, days[dec2]?.status)
        assertEquals(MedDayStatus.SKIPPED, days[dec3]?.status)
        assertEquals(MedDayStatus.MISSED, days[dec4]?.status)
        assertEquals(MedDayStatus.NONE, days[dec5]?.status)

        val monthSummary = MedCalendarHelper.summarizeMonth(days)
        assertEquals(1, monthSummary.allTakenDays)
        assertEquals(1, monthSummary.partialDays)
        assertEquals(1, monthSummary.skippedDays)
    }

    @Test
    fun supportsFilteringBySingleScheduledOrPrnMedication() {
        val scheduledMed = Medication(id = 1L, name = "Vitamin D", currentDosage = "2000", unit = "IU")
        val prnMed = Medication(id = 2L, name = "Ibuprofen", currentDosage = "400", unit = "mg", isPrn = true)
        val schedule = MedSchedule(10L, 1L, TimeBlock.MORNING, 8 * 60, DaysOfWeekMask.ALL_DAYS)

        val dec1 = LocalDate.of(2026, 12, 1)
        val dec2 = LocalDate.of(2026, 12, 2)

        val logs = listOf(
            MedLog(1L, 1L, 10L, epochMillis(dec1, 8), epochMillis(dec1, 8), MedLogStatus.TAKEN, "2000 IU", 1.0),
            MedLog(2L, 2L, null, epochMillis(dec2, 14), epochMillis(dec2, 14), MedLogStatus.TAKEN, "400 mg", 1.0)
        )

        val prnDays = MedCalendarHelper.summarizeDaysForMonth(
            yearMonth = YearMonth.of(2026, 12),
            medications = listOf(scheduledMed, prnMed),
            schedules = listOf(schedule),
            logs = logs,
            today = dec2,
            zoneId = utc,
            filterMedId = 2L
        )

        assertEquals(MedDayStatus.NONE, prnDays[dec1]?.status)
        assertEquals(MedDayStatus.ALL_TAKEN, prnDays[dec2]?.status)
        assertEquals(1, prnDays[dec2]?.prnCount)
        assertEquals(1, MedCalendarHelper.summarizeMonth(prnDays).totalPrnLogs)
    }
}
