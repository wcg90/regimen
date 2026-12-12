package com.regimen.app.widget

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class NextUpQueueBuilderTest {

    private val today = LocalDate.of(2026, 12, 14) // Monday
    private val utc = ZoneId.of("UTC")

    @Test
    fun excludesTakenAndSkippedDosesAndHidesFullySkippedTimeBlock() {
        val med1 = Medication(id = 1L, name = "Med A", currentDosage = "10", unit = "mg")
        val med2 = Medication(id = 2L, name = "Med B", currentDosage = "20", unit = "mg")
        val morning1 = MedSchedule(10L, 1L, TimeBlock.MORNING, 8 * 60, DaysOfWeekMask.ALL_DAYS)
        val morning2 = MedSchedule(11L, 2L, TimeBlock.MORNING, 8 * 60, DaysOfWeekMask.ALL_DAYS)
        val evening1 = MedSchedule(12L, 1L, TimeBlock.EVENING, 18 * 60, DaysOfWeekMask.ALL_DAYS)

        val tsMorning = today.atTime(8, 0).atZone(utc).toInstant().toEpochMilli()
        val logs = listOf(
            MedLog(1L, 1L, 10L, tsMorning, tsMorning, MedLogStatus.SKIPPED, "10 mg", 0.0),
            MedLog(2L, 2L, 11L, tsMorning, tsMorning, MedLogStatus.SKIPPED, "20 mg", 0.0)
        )

        // At 12:00 PM: Morning block is completely skipped, so ONLY Evening block appears and is NOT overdue.
        val queue = NextUpQueueBuilder.buildQueue(
            medications = listOf(med1, med2),
            schedules = listOf(morning1, morning2, evening1),
            todayMedLogs = logs,
            habits = emptyList(),
            todayHabitLogs = emptyList(),
            today = today,
            nowMinutes = 12 * 60
        )

        assertEquals(1, queue.size)
        val item = queue.single() as NextUpItem.MedGroup
        assertEquals(TimeBlock.EVENING, item.timeBlock)
        assertEquals(1, item.pendingCount)
        assertFalse(item.isOverdue)
    }

    @Test
    fun ordersOverdueThenUpcomingTimedThenUntimedAndExcludesCompletedHabits() {
        val med = Medication(id = 1L, name = "Lisinopril", currentDosage = "20", unit = "mg")
        val afternoonSchedule = MedSchedule(10L, 1L, TimeBlock.AFTERNOON, 13 * 60, DaysOfWeekMask.ALL_DAYS)
        val bedtimeSchedule = MedSchedule(11L, 1L, TimeBlock.BEDTIME, 22 * 60, DaysOfWeekMask.ALL_DAYS)

        val overdueHabit = Habit(
            id = 100L,
            name = "Morning Stretch",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            sortOrder = 2,
            reminderTimeMinutes = 9 * 60
        )
        val completedHabit = Habit(
            id = 101L,
            name = "Weigh In",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            sortOrder = 0,
            reminderTimeMinutes = 7 * 60
        )
        val upcomingHabit = Habit(
            id = 102L,
            name = "Evening Walk",
            type = HabitType.NUMERIC,
            targetValue = 30.0,
            unit = "min",
            frequencyType = HabitFrequencyType.DAILY,
            sortOrder = 1,
            reminderTimeMinutes = 17 * 60
        )
        val untimedHabit = Habit(
            id = 103L,
            name = "Hydrate",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            sortOrder = 0,
            reminderTimeMinutes = null
        )

        val habitLogs = listOf(
            HabitLog(1L, 101L, today.toEpochDay(), 1.0, completed = true)
        )

        // At 14:00 (2:00 PM):
        // Overdue: Morning Stretch (9:00), Afternoon Meds (13:00)
        // Upcoming timed: Evening Walk (17:00), Bedtime Meds (22:00)
        // Untimed: Hydrate
        val queue = NextUpQueueBuilder.buildQueue(
            medications = listOf(med),
            schedules = listOf(afternoonSchedule, bedtimeSchedule),
            todayMedLogs = emptyList(),
            habits = listOf(overdueHabit, completedHabit, upcomingHabit, untimedHabit),
            todayHabitLogs = habitLogs,
            today = today,
            nowMinutes = 14 * 60
        )

        assertEquals(5, queue.size)
        assertEquals("Morning Stretch", (queue[0] as NextUpItem.HabitTask).name)
        assertTrue(queue[0].isOverdue)
        assertEquals(TimeBlock.AFTERNOON, (queue[1] as NextUpItem.MedGroup).timeBlock)
        assertTrue(queue[1].isOverdue)
        assertEquals("Evening Walk", (queue[2] as NextUpItem.HabitTask).name)
        assertFalse(queue[2].isOverdue)
        assertEquals(TimeBlock.BEDTIME, (queue[3] as NextUpItem.MedGroup).timeBlock)
        assertFalse(queue[3].isOverdue)
        assertEquals("Hydrate", (queue[4] as NextUpItem.HabitTask).name)
    }

    @Test
    fun excludesSkippedHabitsFromQueue() {
        val skippedHabit = Habit(
            id = 200L,
            name = "Cold Shower",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            sortOrder = 0,
            reminderTimeMinutes = 8 * 60
        )
        val pendingHabit = Habit(
            id = 201L,
            name = "Stretch",
            type = HabitType.YES_NO,
            frequencyType = HabitFrequencyType.DAILY,
            sortOrder = 1,
            reminderTimeMinutes = 9 * 60
        )

        val logs = listOf(
            HabitLog(10L, 200L, today.toEpochDay(), value = 0.0, completed = false, skipped = true)
        )

        val queue = NextUpQueueBuilder.buildQueue(
            medications = emptyList(),
            schedules = emptyList(),
            todayMedLogs = emptyList(),
            habits = listOf(skippedHabit, pendingHabit),
            todayHabitLogs = logs,
            today = today,
            nowMinutes = 10 * 60
        )

        assertEquals(1, queue.size)
        val task = queue.single() as NextUpItem.HabitTask
        assertEquals(201L, task.habitId)
        assertEquals("Stretch", task.name)
    }
}
