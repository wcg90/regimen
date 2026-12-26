package com.regimen.app.alarms

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class HabitReminderHelperTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun nextTriggerRespectsDailyWeekdaysArchivedAndNullReminder() {
        // Friday 2026-12-25 10:00 UTC
        val fridayMorning = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, utc)

        val dailyHabit = Habit(
            id = 1L,
            name = "Hydrate",
            frequencyType = HabitFrequencyType.DAILY,
            reminderTimeMinutes = 9 * 60
        )
        val dailyNext = HabitReminderHelper.nextTriggerMillis(dailyHabit, fridayMorning)
        assertNotNull(dailyNext)
        assertEquals(
            LocalDate.of(2026, 12, 26),
            Instant.ofEpochMilli(dailyNext!!).atZone(utc).toLocalDate()
        )

        val weekdayHabit = dailyHabit.copy(frequencyType = HabitFrequencyType.WEEKDAYS)
        val weekdayNext = HabitReminderHelper.nextTriggerMillis(weekdayHabit, fridayMorning)
        assertNotNull(weekdayNext)
        // Next weekday after Friday 9 AM passed is Monday 2026-12-28
        assertEquals(
            LocalDate.of(2026, 12, 28),
            Instant.ofEpochMilli(weekdayNext!!).atZone(utc).toLocalDate()
        )

        assertNull(HabitReminderHelper.nextTriggerMillis(dailyHabit.copy(isArchived = true), fridayMorning))
        assertNull(HabitReminderHelper.nextTriggerMillis(dailyHabit.copy(reminderTimeMinutes = null), fridayMorning))
    }

    @Test
    fun suppressionRulesSkipCompletedSkippedWeekendsAndMetWeeklyTargets() {
        val saturday = LocalDate.of(2026, 12, 26)
        val wednesday = LocalDate.of(2026, 12, 23)

        val dailyHabit = Habit(
            id = 1L,
            name = "Read",
            frequencyType = HabitFrequencyType.DAILY,
            reminderTimeMinutes = 20 * 60
        )
        assertFalse(HabitReminderHelper.shouldSuppressReminder(dailyHabit, wednesday, null, emptyList()))

        val completedLog = HabitLog(
            id = 1L,
            habitId = 1L,
            dateEpochDay = wednesday.toEpochDay(),
            value = 1.0,
            completed = true
        )
        assertTrue(HabitReminderHelper.shouldSuppressReminder(dailyHabit, wednesday, completedLog, listOf(completedLog)))

        val skippedLog = completedLog.copy(completed = false, skipped = true)
        assertTrue(HabitReminderHelper.shouldSuppressReminder(dailyHabit, wednesday, skippedLog, listOf(skippedLog)))

        val weekdayHabit = dailyHabit.copy(frequencyType = HabitFrequencyType.WEEKDAYS)
        assertTrue(HabitReminderHelper.shouldSuppressReminder(weekdayHabit, saturday, null, emptyList()))

        val weeklyHabit = Habit(
            id = 2L,
            name = "Gym",
            frequencyType = HabitFrequencyType.X_PER_WEEK,
            frequencyTarget = 3,
            reminderTimeMinutes = 18 * 60
        )
        val twoThisWeek = listOf(
            HabitLog(10L, 2L, LocalDate.of(2026, 12, 21).toEpochDay(), 1.0, true),
            HabitLog(11L, 2L, LocalDate.of(2026, 12, 22).toEpochDay(), 1.0, true)
        )
        assertFalse(HabitReminderHelper.shouldSuppressReminder(weeklyHabit, wednesday, null, twoThisWeek))

        val threeThisWeek = twoThisWeek + HabitLog(12L, 2L, LocalDate.of(2026, 12, 24).toEpochDay(), 1.0, true)
        assertTrue(HabitReminderHelper.shouldSuppressReminder(weeklyHabit, wednesday, null, threeThisWeek))
    }

    @Test
    fun copyFormattingHandlesYesNoNumericAndSnoozeCap() {
        val yesNo = Habit(
            id = 1L,
            name = "Meditate",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY
        )
        val yesNoCopy = HabitReminderHelper.formatCopy(
            habit = yesNo,
            currentValue = 0.0,
            snoozeMinutes = 15,
            snoozeCount = 0,
            isSnoozed = false
        )
        assertEquals("Meditate", yesNoCopy.title)
        assertEquals("Done", yesNoCopy.primaryActionLabel)
        assertFalse(yesNoCopy.isNumericLogAction)
        assertEquals("Snooze 15m", yesNoCopy.snoozeActionLabel)
        assertEquals("Skip", yesNoCopy.skipActionLabel)

        val numeric = Habit(
            id = 2L,
            name = "Steps",
            type = HabitType.NUMERIC,
            targetValue = 8000.0,
            unit = "steps"
        )
        val numericCopy = HabitReminderHelper.formatCopy(
            habit = numeric,
            currentValue = 3200.0,
            snoozeMinutes = 10,
            snoozeCount = AlarmConstants.MAX_SNOOZE_COUNT,
            isSnoozed = true
        )
        assertEquals("Steps", numericCopy.title)
        assertEquals("Log", numericCopy.primaryActionLabel)
        assertTrue(numericCopy.isNumericLogAction)
        assertTrue(numericCopy.body.contains("3200 / 8000 steps"))
        assertTrue(numericCopy.body.contains("Final snooze"))
        assertNull(numericCopy.snoozeActionLabel)
    }

    @Test
    fun habitSnoozePolicyFormatsAndDetectsStaleKeys() {
        val key = HabitSnoozePolicy.keyName(20_800L, 42L)
        assertEquals("habit_snooze_20800_42", key)
        assertEquals(20_800L, HabitSnoozePolicy.parseEpochDay(key))
        assertTrue(HabitSnoozePolicy.isStaleKey(key, currentEpochDay = 20_805L))
        assertFalse(HabitSnoozePolicy.isStaleKey(key, currentEpochDay = 20_801L))
        assertFalse(HabitSnoozePolicy.isStaleKey("slot_snooze_20000_MORNING_480", currentEpochDay = 20_805L))
    }
}
