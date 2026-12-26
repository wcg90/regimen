package com.regimen.app

import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.domain.HabitStats
import com.regimen.app.ui.habits.HabitItemUi
import com.regimen.app.ui.habits.HabitTimeBlockGrouper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitTimeBlockGrouperTest {

    private fun habitItem(
        id: Long,
        name: String,
        reminderTimeMinutes: Int?,
        sortOrder: Int = 0,
        completed: Boolean = false,
        skipped: Boolean = false
    ): HabitItemUi {
        val log = if (completed || skipped) {
            HabitLog(
                id = id,
                habitId = id,
                dateEpochDay = 20_000L,
                value = if (completed) 1.0 else 0.0,
                completed = completed,
                skipped = skipped
            )
        } else {
            null
        }
        return HabitItemUi(
            habit = Habit(
                id = id,
                name = name,
                sortOrder = sortOrder,
                reminderTimeMinutes = reminderTimeMinutes
            ),
            todayLog = log,
            stats = HabitStats(
                currentStreak = 0,
                longestStreak = 0,
                adherence30DayPercent = 0,
                weekCompletedCount = 0,
                weekTargetCount = 1,
                heatmap84Days = emptyList()
            )
        )
    }

    @Test
    fun emptyListReturnsEmptyGroups() {
        assertTrue(HabitTimeBlockGrouper.group(emptyList(), ReminderSettings()).isEmpty())
    }

    @Test
    fun groupsAcrossAllBlocksAndAnytimeInCanonicalOrder() {
        val settings = ReminderSettings()
        val items = listOf(
            habitItem(id = 1, name = "Journal", reminderTimeMinutes = null, sortOrder = 1),
            habitItem(id = 2, name = "Sleep prep", reminderTimeMinutes = settings.bedtimeTimeMinutes),
            habitItem(id = 3, name = "Stretch", reminderTimeMinutes = settings.eveningTimeMinutes),
            habitItem(id = 4, name = "Walk", reminderTimeMinutes = settings.afternoonTimeMinutes),
            habitItem(id = 5, name = "Meditate", reminderTimeMinutes = settings.morningTimeMinutes)
        )

        val groups = HabitTimeBlockGrouper.group(items, settings)

        assertEquals(
            listOf(
                TimeBlock.MORNING,
                TimeBlock.AFTERNOON,
                TimeBlock.EVENING,
                TimeBlock.BEDTIME,
                null
            ),
            groups.map { it.timeBlock }
        )
        assertEquals(
            listOf("Morning", "Afternoon", "Evening", "Bedtime", "Anytime"),
            groups.map { it.displayName }
        )
        assertEquals(
            listOf("MORNING", "AFTERNOON", "EVENING", "BEDTIME", "ANYTIME"),
            groups.map { it.stableKey }
        )
    }

    @Test
    fun omitsEmptyBlocks() {
        val settings = ReminderSettings()
        val items = listOf(
            habitItem(id = 1, name = "Vitamins", reminderTimeMinutes = settings.morningTimeMinutes),
            habitItem(id = 2, name = "Read", reminderTimeMinutes = null)
        )

        val groups = HabitTimeBlockGrouper.group(items, settings)

        assertEquals(listOf(TimeBlock.MORNING, null), groups.map { it.timeBlock })
    }

    @Test
    fun customTimeGroupsIntoDerivedBlockAndOrdersChronologically() {
        val settings = ReminderSettings()
        val earlyCustom = 7 * 60 + 15 // 7:15 AM
        val items = listOf(
            habitItem(id = 1, name = "Morning preset", reminderTimeMinutes = settings.morningTimeMinutes),
            habitItem(id = 2, name = "Early walk", reminderTimeMinutes = earlyCustom)
        )

        val groups = HabitTimeBlockGrouper.group(items, settings)

        assertEquals(1, groups.size)
        assertEquals(TimeBlock.MORNING, groups[0].timeBlock)
        assertEquals(listOf("Early walk", "Morning preset"), groups[0].habits.map { it.habit.name })
    }

    @Test
    fun respectsCustomReminderSettingsPresetTime() {
        val customBedtime = 20 * 60 + 30 // 8:30 PM (normally EVENING by threshold)
        val settings = ReminderSettings(bedtimeTimeMinutes = customBedtime)
        val items = listOf(
            habitItem(id = 1, name = "Wind down", reminderTimeMinutes = customBedtime)
        )

        val groups = HabitTimeBlockGrouper.group(items, settings)

        assertEquals(1, groups.size)
        assertEquals(TimeBlock.BEDTIME, groups[0].timeBlock)
    }

    @Test
    fun resolvedItemsSortBottomAndResolvedGroupsSortAfterUnresolved() {
        val settings = ReminderSettings()
        val items = listOf(
            habitItem(id = 1, name = "Morning done", reminderTimeMinutes = settings.morningTimeMinutes, completed = true),
            habitItem(id = 2, name = "Evening done", reminderTimeMinutes = settings.eveningTimeMinutes, completed = true),
            habitItem(id = 3, name = "Evening pending", reminderTimeMinutes = settings.eveningTimeMinutes, sortOrder = 2),
            habitItem(id = 4, name = "Evening skipped", reminderTimeMinutes = settings.eveningTimeMinutes, skipped = true),
            habitItem(id = 5, name = "Anytime pending", reminderTimeMinutes = null)
        )

        val groups = HabitTimeBlockGrouper.group(items, settings)

        assertEquals(
            listOf(TimeBlock.EVENING, null, TimeBlock.MORNING),
            groups.map { it.timeBlock }
        )

        val evening = groups[0]
        assertEquals(1, evening.completedCount)
        assertEquals(1, evening.skippedCount)
        assertEquals(1, evening.pendingCount)
        assertEquals(false, evening.isAllResolved)
        assertEquals(
            listOf("Evening pending", "Evening done", "Evening skipped"),
            evening.habits.map { it.habit.name }
        )

        val morning = groups[2]
        assertEquals(true, morning.isAllResolved)
        assertEquals(0, morning.pendingCount)
    }
}
