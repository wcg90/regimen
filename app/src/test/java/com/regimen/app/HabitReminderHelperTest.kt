package com.regimen.app.alarms

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.TimeBlock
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

    @Test
    fun habitSlotSnoozePolicyFormatsParsesAndDetectsStaleKeys() {
        val key = HabitSlotSnoozePolicy.keyName(20_800L, TimeBlock.MORNING, 510)
        assertEquals("habit_slot_snooze_20800_MORNING_510", key)
        assertEquals(20_800L, HabitSlotSnoozePolicy.parseEpochDay(key))
        assertNull(HabitSlotSnoozePolicy.parseEpochDay("habit_snooze_20800_42"))
        assertTrue(HabitSlotSnoozePolicy.isStaleKey(key, currentEpochDay = 20_805L))
        assertFalse(HabitSlotSnoozePolicy.isStaleKey(key, currentEpochDay = 20_802L))
        assertFalse(HabitSlotSnoozePolicy.isStaleKey("slot_snooze_20000_MORNING_480", currentEpochDay = 20_805L))
    }

    @Test
    fun findPendingHabitsForSlotGroupsFiltersAndSortsCorrectly() {
        val settings = ReminderSettings()
        val morning = settings.defaultMinutesFor(TimeBlock.MORNING) // 510
        val wednesday = LocalDate.of(2026, 12, 23)
        val saturday = LocalDate.of(2026, 12, 26)

        val h1 = Habit(id = 1L, name = "Stretch", sortOrder = 2, reminderTimeMinutes = morning)
        val h2 = Habit(
            id = 2L,
            name = "Water",
            type = HabitType.NUMERIC,
            targetValue = 64.0,
            unit = "oz",
            sortOrder = 1,
            reminderTimeMinutes = morning
        )
        val hCompleted = Habit(id = 3L, name = "Journal", sortOrder = 0, reminderTimeMinutes = morning)
        val hSkipped = Habit(id = 4L, name = "Vitamins", sortOrder = 3, reminderTimeMinutes = morning)
        val hArchived = Habit(id = 5L, name = "Old", isArchived = true, sortOrder = 0, reminderTimeMinutes = morning)
        val hOtherTime = Habit(id = 6L, name = "Walk", sortOrder = 0, reminderTimeMinutes = morning + 30)
        val hWeekday = Habit(
            id = 7L,
            name = "Standup prep",
            frequencyType = HabitFrequencyType.WEEKDAYS,
            sortOrder = 4,
            reminderTimeMinutes = morning
        )
        val hWeeklyMet = Habit(
            id = 8L,
            name = "Gym",
            frequencyType = HabitFrequencyType.X_PER_WEEK,
            frequencyTarget = 2,
            sortOrder = 5,
            reminderTimeMinutes = morning
        )

        val allHabits = listOf(h1, h2, hCompleted, hSkipped, hArchived, hOtherTime, hWeekday, hWeeklyMet)
        val weekLogs = listOf(
            HabitLog(1L, 2L, wednesday.toEpochDay(), value = 24.0, completed = false),
            HabitLog(2L, 3L, wednesday.toEpochDay(), value = 1.0, completed = true),
            HabitLog(3L, 4L, wednesday.toEpochDay(), value = 0.0, completed = false, skipped = true),
            HabitLog(4L, 8L, LocalDate.of(2026, 12, 21).toEpochDay(), value = 1.0, completed = true),
            HabitLog(5L, 8L, LocalDate.of(2026, 12, 22).toEpochDay(), value = 1.0, completed = true)
        )

        val wedPending = HabitReminderHelper.findPendingHabitsForSlot(
            habits = allHabits,
            weekLogs = weekLogs,
            date = wednesday,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = morning,
            reminderSettings = settings
        )
        assertEquals(listOf(2L, 1L, 7L), wedPending.map { it.habit.id })
        assertEquals(24.0, wedPending.first().currentValue, 0.001)

        val satPending = HabitReminderHelper.findPendingHabitsForSlot(
            habits = allHabits,
            weekLogs = weekLogs,
            date = saturday,
            timeBlock = TimeBlock.MORNING,
            timeMinutes = morning,
            reminderSettings = settings
        )
        // Weekday habit suppressed on Saturday; completed/skipped were on Wednesday so still pending on Saturday
        assertFalse(satPending.any { it.habit.id == 7L })
        assertFalse(satPending.any { it.habit.id == 8L })
    }

    @Test
    fun formatSlotCopyHandlesSingleMultiMixedTruncationAndSnoozeCap() {
        val yesNo1 = Habit(id = 1L, name = "Meditate", type = HabitType.YES_NO)
        val yesNo2 = Habit(id = 2L, name = "Stretch", type = HabitType.YES_NO)
        val numeric = Habit(
            id = 3L,
            name = "Steps",
            type = HabitType.NUMERIC,
            targetValue = 8000.0,
            unit = "steps"
        )

        // Single YES_NO
        val singleYesNo = HabitReminderHelper.formatSlotCopy(
            timeBlock = TimeBlock.MORNING,
            pendingHabits = listOf(PendingHabitReminder(yesNo1, 0.0)),
            snoozeMinutes = 15
        )
        assertEquals("Meditate", singleYesNo.title)
        assertEquals(HabitSlotPrimaryAction.DONE_SINGLE, singleYesNo.primaryAction)
        assertEquals("Done", singleYesNo.primaryActionLabel)
        assertEquals("Snooze 15m", singleYesNo.snoozeActionLabel)
        assertEquals("Skip", singleYesNo.skipActionLabel)
        assertTrue(singleYesNo.expandedLines.isEmpty())

        // Single NUMERIC
        val singleNumeric = HabitReminderHelper.formatSlotCopy(
            timeBlock = TimeBlock.MORNING,
            pendingHabits = listOf(PendingHabitReminder(numeric, 3200.0)),
            snoozeMinutes = 15
        )
        assertEquals("Steps", singleNumeric.title)
        assertTrue(singleNumeric.body.contains("3200 / 8000 steps"))
        assertEquals(HabitSlotPrimaryAction.LOG_SINGLE, singleNumeric.primaryAction)
        assertEquals("Log", singleNumeric.primaryActionLabel)
        assertEquals("Skip", singleNumeric.skipActionLabel)

        // Multiple all YES_NO -> Done All + Skip All
        val multiYesNo = HabitReminderHelper.formatSlotCopy(
            timeBlock = TimeBlock.MORNING,
            pendingHabits = listOf(PendingHabitReminder(yesNo1, 0.0), PendingHabitReminder(yesNo2, 0.0)),
            snoozeMinutes = 15
        )
        assertEquals("Morning Habits", multiYesNo.title)
        assertEquals("2 left: Meditate, Stretch", multiYesNo.body)
        assertEquals("2 morning habits remaining", multiYesNo.publicBody)
        assertEquals(HabitSlotPrimaryAction.DONE_ALL, multiYesNo.primaryAction)
        assertEquals("Done All", multiYesNo.primaryActionLabel)
        assertEquals("Snooze 15m", multiYesNo.snoozeActionLabel)
        assertEquals("Skip All", multiYesNo.skipActionLabel)
        assertEquals(listOf("Meditate", "Stretch"), multiYesNo.expandedLines)

        // Multiple mixed -> Open, shows numeric progress, capped at 5 + "+2 more" for 7 habits
        val sevenHabits = listOf(
            PendingHabitReminder(yesNo1, 0.0),
            PendingHabitReminder(yesNo2, 0.0),
            PendingHabitReminder(numeric, 3200.0),
            PendingHabitReminder(Habit(id = 4L, name = "Read"), 0.0),
            PendingHabitReminder(Habit(id = 5L, name = "Floss"), 0.0),
            PendingHabitReminder(Habit(id = 6L, name = "Tea"), 0.0),
            PendingHabitReminder(Habit(id = 7L, name = "Journal"), 0.0)
        )
        val multiMixedCapped = HabitReminderHelper.formatSlotCopy(
            timeBlock = TimeBlock.EVENING,
            pendingHabits = sevenHabits,
            snoozeMinutes = 10,
            snoozeCount = AlarmConstants.MAX_SNOOZE_COUNT,
            isSnoozed = true
        )
        assertEquals("Evening Habits", multiMixedCapped.title)
        assertEquals(HabitSlotPrimaryAction.OPEN_HABITS, multiMixedCapped.primaryAction)
        assertEquals("Open", multiMixedCapped.primaryActionLabel)
        assertNull(multiMixedCapped.snoozeActionLabel)
        assertEquals("Skip All", multiMixedCapped.skipActionLabel)
        assertTrue(multiMixedCapped.body.contains("Final snooze"))
        assertEquals(6, multiMixedCapped.expandedLines.size)
        assertEquals("Steps (3200 / 8000 steps)", multiMixedCapped.expandedLines[2])
        assertEquals("+2 more", multiMixedCapped.expandedLines.last())
    }

    @Test
    fun slotCopyAndSkipTodayRespectSnoozeCapAndNextDayRecovery() {
        val settings = ReminderSettings()
        val morning = settings.defaultMinutesFor(TimeBlock.MORNING)
        val today = LocalDate.of(2026, 12, 28)
        val tomorrow = today.plusDays(1)
        val habitA = Habit(id = 1L, name = "Meditate", type = HabitType.YES_NO, reminderTimeMinutes = morning)
        val habitB = Habit(
            id = 2L,
            name = "Water",
            type = HabitType.NUMERIC,
            targetValue = 64.0,
            unit = "oz",
            reminderTimeMinutes = morning
        )
        val pending = listOf(PendingHabitReminder(habitA, 0.0), PendingHabitReminder(habitB, 16.0))

        val midSnooze = HabitReminderHelper.formatSlotCopy(
            timeBlock = TimeBlock.MORNING,
            pendingHabits = pending,
            snoozeMinutes = 10,
            snoozeCount = 2,
            isSnoozed = true,
            maxSnoozeCount = 3
        )
        assertTrue(midSnooze.body.endsWith("• Snoozed (2/3)"))
        assertEquals("Snooze 10m", midSnooze.snoozeActionLabel)
        assertEquals("Skip All", midSnooze.skipActionLabel)

        val cappedSnooze = HabitReminderHelper.formatSlotCopy(
            timeBlock = TimeBlock.MORNING,
            pendingHabits = pending,
            snoozeMinutes = 10,
            snoozeCount = 3,
            isSnoozed = true,
            maxSnoozeCount = 3
        )
        assertTrue(cappedSnooze.body.endsWith("• Final snooze (3/3)"))
        assertNull(cappedSnooze.snoozeActionLabel)
        assertEquals("Skip All", cappedSnooze.skipActionLabel)

        val skippedTodayLogs = listOf(
            HabitLog(10L, 1L, today.toEpochDay(), value = 0.0, completed = false, skipped = true),
            HabitLog(11L, 2L, today.toEpochDay(), value = 0.0, completed = false, skipped = true)
        )
        assertTrue(
            HabitReminderHelper.findPendingHabitsForSlot(
                habits = listOf(habitA, habitB),
                weekLogs = skippedTodayLogs,
                date = today,
                timeBlock = TimeBlock.MORNING,
                timeMinutes = morning,
                reminderSettings = settings
            ).isEmpty()
        )
        assertEquals(
            listOf(1L, 2L),
            HabitReminderHelper.findPendingHabitsForSlot(
                habits = listOf(habitA, habitB),
                weekLogs = skippedTodayLogs,
                date = tomorrow,
                timeBlock = TimeBlock.MORNING,
                timeMinutes = morning,
                reminderSettings = settings
            ).map { it.habit.id }
        )
    }
}
