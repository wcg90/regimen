package com.regimen.app.ui.habits

import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.model.TimeBlock

object HabitTimeBlockGrouper {
    fun group(
        items: List<HabitItemUi>,
        reminderSettings: ReminderSettings
    ): List<HabitTimeBlockGroup> {
        if (items.isEmpty()) return emptyList()
        return items
            .groupBy { item ->
                item.habit.reminderTimeMinutes?.let { reminderSettings.deriveTimeBlock(it) }
            }
            .entries
            .map { (block, groupItems) ->
                HabitTimeBlockGroup(
                    timeBlock = block,
                    habits = groupItems.sortedWith(
                        compareBy<HabitItemUi> { it.isResolvedToday }
                            .thenBy { it.habit.reminderTimeMinutes ?: Int.MAX_VALUE }
                            .thenBy { it.habit.sortOrder }
                            .thenBy { it.habit.id }
                    )
                )
            }
            .sortedWith(
                compareBy<HabitTimeBlockGroup> { it.isAllResolved }
                    .thenBy { it.timeBlock?.sortOrder ?: TimeBlock.entries.size }
            )
    }
}
