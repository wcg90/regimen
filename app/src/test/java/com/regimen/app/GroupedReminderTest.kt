package com.regimen.app.alarms

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GroupedReminderTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun formatterProducesBlockOnlyCopyWithoutMedicationNamesOrDosages() {
        val singleCopy = GroupedReminderFormatter.format(
            timeBlock = TimeBlock.MORNING,
            pendingCount = 1,
            nagCount = 0,
            isSnoozed = false,
            snoozeMinutes = 15
        )
        assertEquals("Morning Meds", singleCopy.title)
        assertEquals("Time to take your morning meds (1 dose due)", singleCopy.body)
        assertEquals("Taken", singleCopy.primaryActionLabel)
        assertEquals("Snooze 15m", singleCopy.snoozeActionLabel)
        assertEquals("Skip", singleCopy.skipActionLabel)

        val multiCopy = GroupedReminderFormatter.format(
            timeBlock = TimeBlock.BEDTIME,
            pendingCount = 4,
            nagCount = 2,
            isSnoozed = false,
            snoozeMinutes = 30
        )
        assertEquals("Bedtime Meds", multiCopy.title)
        assertEquals("Time to take your bedtime meds (4 doses due) • Reminder 2/4", multiCopy.body)
        assertEquals("Take All", multiCopy.primaryActionLabel)
        assertEquals("Snooze 30m", multiCopy.snoozeActionLabel)
        assertEquals("Skip All", multiCopy.skipActionLabel)
        assertFalse(multiCopy.title.contains("mg", ignoreCase = true))
        assertFalse(multiCopy.body.contains("mg", ignoreCase = true))

        val snoozedFallback = GroupedReminderFormatter.format(
            timeBlock = TimeBlock.AFTERNOON,
            pendingCount = 2,
            nagCount = 1,
            isSnoozed = true,
            snoozeMinutes = 999
        )
        assertEquals("Afternoon Meds", snoozedFallback.title)
        assertTrue(snoozedFallback.body.endsWith("• Snoozed"))
        assertEquals("Snooze 15m", snoozedFallback.snoozeActionLabel)
        assertEquals("Skip All", snoozedFallback.skipActionLabel)
    }

    @Test
    fun snoozePolicyCapsRepeatsAndHidesSnoozeActionAtMax() {
        assertTrue(SlotSnoozePolicy.canSnooze(0, maxSnoozeCount = 3))
        assertTrue(SlotSnoozePolicy.canSnooze(2, maxSnoozeCount = 3))
        assertFalse(SlotSnoozePolicy.canSnooze(3, maxSnoozeCount = 3))

        val midSnooze = GroupedReminderFormatter.format(
            timeBlock = TimeBlock.BEDTIME,
            pendingCount = 2,
            nagCount = 0,
            isSnoozed = true,
            snoozeMinutes = 15,
            snoozeCount = 2,
            maxSnoozeCount = 3
        )
        assertTrue(midSnooze.body.endsWith("• Snoozed (2/3)"))
        assertEquals("Snooze 15m", midSnooze.snoozeActionLabel)
        assertEquals("Skip All", midSnooze.skipActionLabel)

        val finalSnooze = GroupedReminderFormatter.format(
            timeBlock = TimeBlock.BEDTIME,
            pendingCount = 2,
            nagCount = 0,
            isSnoozed = true,
            snoozeMinutes = 15,
            snoozeCount = 3,
            maxSnoozeCount = 3
        )
        assertTrue(finalSnooze.body.endsWith("• Final snooze (3/3)"))
        assertNull(finalSnooze.snoozeActionLabel)
        assertEquals("Skip All", finalSnooze.skipActionLabel)
    }

    @Test
    fun slotSnoozeKeyFormattingAndStalePruningWorkCorrectly() {
        val today = 20_800L
        val keyToday = SlotSnoozePolicy.keyName(today, TimeBlock.BEDTIME, 1320)
        val keyRecent = SlotSnoozePolicy.keyName(today - 2, TimeBlock.MORNING, 510)
        val keyStale = SlotSnoozePolicy.keyName(today - 3, TimeBlock.EVENING, 1080)

        assertEquals(today, SlotSnoozePolicy.parseEpochDay(keyToday))
        assertNull(SlotSnoozePolicy.parseEpochDay("snooze_minutes"))
        assertFalse(SlotSnoozePolicy.isStaleKey(keyToday, today))
        assertFalse(SlotSnoozePolicy.isStaleKey(keyRecent, today))
        assertTrue(SlotSnoozePolicy.isStaleKey(keyStale, today))
        assertFalse(SlotSnoozePolicy.isStaleKey("morning_time_minutes", today))
    }

    @Test
    fun resolverReturnsOnlyActiveUnresolvedMatchingSlotSchedules() {
        val today = LocalDate.of(2026, 12, 14) // Monday
        val active1 = Medication(1L, "Lisinopril", "20", "mg", isPrn = false, isActive = true)
        val active2 = Medication(2L, "Vitamin D", "2000", "IU", isPrn = false, isActive = true)
        val inactiveMed = Medication(3L, "Old Med", "10", "mg", isPrn = false, isActive = false)
        val prnMed = Medication(4L, "Ibuprofen", "400", "mg", isPrn = true, isActive = true)

        val s1 = MedSchedule(10L, 1L, TimeBlock.MORNING, 510, DaysOfWeekMask.ALL_DAYS)
        val s2 = MedSchedule(11L, 2L, TimeBlock.MORNING, 510, DaysOfWeekMask.ALL_DAYS)
        val sDifferentTime = MedSchedule(12L, 2L, TimeBlock.MORNING, 540, DaysOfWeekMask.ALL_DAYS)
        val sWrongDay = MedSchedule(13L, 2L, TimeBlock.MORNING, 510, DaysOfWeekMask.SUNDAY)
        val sInactive = MedSchedule(14L, 3L, TimeBlock.MORNING, 510, DaysOfWeekMask.ALL_DAYS)
        val sPrn = MedSchedule(15L, 4L, TimeBlock.MORNING, 510, DaysOfWeekMask.ALL_DAYS)

        val ts = today.atTime(8, 30).atZone(utc).toInstant().toEpochMilli()
        val resolvedLog = MedLog(1L, 1L, 10L, ts, ts, MedLogStatus.TAKEN, "20 mg", 1.0)

        val unresolvedBoth = GroupedReminderResolver.findPendingSchedulesForSlot(
            medications = listOf(active1, active2, inactiveMed, prnMed),
            schedules = listOf(s1, s2, sDifferentTime, sWrongDay, sInactive, sPrn),
            dayLogs = emptyList(),
            date = today,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = 510
        )
        assertEquals(listOf(10L, 11L), unresolvedBoth.map { it.id })

        val oneTaken = GroupedReminderResolver.findPendingSchedulesForSlot(
            medications = listOf(active1, active2, inactiveMed, prnMed),
            schedules = listOf(s1, s2, sDifferentTime, sWrongDay, sInactive, sPrn),
            dayLogs = listOf(resolvedLog),
            date = today,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = 510
        )
        assertEquals(listOf(11L), oneTaken.map { it.id })
    }

    @Test
    fun reminderSettingsDefaultsSanitizationAndSlotIdsWorkPredictably() {
        val defaults = ReminderSettings()
        assertEquals(15, defaults.snoozeMinutes)
        assertEquals(510, defaults.defaultMinutesFor(TimeBlock.MORNING))
        assertEquals(780, defaults.defaultMinutesFor(TimeBlock.AFTERNOON))
        assertEquals(1080, defaults.defaultMinutesFor(TimeBlock.EVENING))
        assertEquals(1320, defaults.defaultMinutesFor(TimeBlock.BEDTIME))

        assertEquals(10, ReminderSettings.sanitizeSnoozeMinutes(10))
        assertEquals(15, ReminderSettings.sanitizeSnoozeMinutes(null))
        assertEquals(15, ReminderSettings.sanitizeSnoozeMinutes(42))

        assertEquals(TimeBlock.MORNING, defaults.deriveTimeBlock(510))
        assertEquals(TimeBlock.AFTERNOON, defaults.deriveTimeBlock(780))
        assertEquals(TimeBlock.EVENING, defaults.deriveTimeBlock(1080))
        assertEquals(TimeBlock.BEDTIME, defaults.deriveTimeBlock(1320))

        assertEquals(TimeBlock.MORNING, defaults.matchingPresetBlock(510))
        assertEquals(TimeBlock.AFTERNOON, defaults.matchingPresetBlock(780))
        assertEquals(TimeBlock.EVENING, defaults.matchingPresetBlock(1080))
        assertEquals(TimeBlock.BEDTIME, defaults.matchingPresetBlock(1320))
        assertEquals(null, defaults.matchingPresetBlock(7 * 60 + 15))

        val customBedtime = ReminderSettings(bedtimeTimeMinutes = 20 * 60 + 30)
        assertEquals(TimeBlock.BEDTIME, customBedtime.matchingPresetBlock(20 * 60 + 30))
        assertEquals(TimeBlock.BEDTIME, customBedtime.deriveTimeBlock(20 * 60 + 30))

        val day = LocalDate.of(2026, 12, 13).toEpochDay()
        val morningSlotId = AlarmConstants.slotNotificationId(day, TimeBlock.MORNING, 510)
        val morningSlotId2 = AlarmConstants.slotNotificationId(day, TimeBlock.MORNING, 510)
        val eveningSlotId = AlarmConstants.slotNotificationId(day, TimeBlock.EVENING, 1080)
        assertEquals(morningSlotId, morningSlotId2)
        assertNotEquals(morningSlotId, eveningSlotId)

        assertNotEquals(
            AlarmConstants.slotNagRequestCode(TimeBlock.MORNING, 510, 1),
            AlarmConstants.slotSnoozeRequestCode(TimeBlock.MORNING, 510)
        )
    }
}
