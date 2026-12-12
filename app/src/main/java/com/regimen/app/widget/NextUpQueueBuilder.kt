package com.regimen.app.widget

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.TimeBlock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

sealed class NextUpItem {
    abstract val stableId: Long
    abstract val dueMinutes: Int?
    abstract val isOverdue: Boolean

    data class MedGroup(
        val timeBlock: TimeBlock,
        override val dueMinutes: Int,
        val pendingCount: Int,
        override val isOverdue: Boolean,
        val medNamesSummary: String
    ) : NextUpItem() {
        override val stableId: Long = -(timeBlock.ordinal + 1L)
    }

    data class HabitTask(
        val habitId: Long,
        val name: String,
        val type: HabitType,
        override val dueMinutes: Int?,
        override val isOverdue: Boolean,
        val currentValue: Double,
        val targetValue: Double,
        val unit: String?,
        val sortOrder: Int
    ) : NextUpItem() {
        override val stableId: Long = habitId
    }
}

object NextUpQueueBuilder {

    fun buildQueue(
        medications: List<Medication>,
        schedules: List<MedSchedule>,
        todayMedLogs: List<MedLog>,
        habits: List<Habit>,
        todayHabitLogs: List<HabitLog>,
        allRecentHabitLogs: List<HabitLog> = todayHabitLogs,
        today: LocalDate,
        nowMinutes: Int
    ): List<NextUpItem> {
        val items = mutableListOf<NextUpItem>()

        val activeScheduledMeds = medications
            .filter { it.isActive && !it.isPrn }
            .associateBy { it.id }
        val resolvedScheduleIdsToday = todayMedLogs
            .mapNotNull { it.scheduleId }
            .toSet()

        val pendingSchedulesByBlock = schedules
            .filter { schedule ->
                schedule.medId in activeScheduledMeds &&
                    DaysOfWeekMask.contains(schedule.daysOfWeekMask, today.dayOfWeek) &&
                    schedule.id !in resolvedScheduleIdsToday
            }
            .groupBy { it.timeBlock }

        for ((block, blockSchedules) in pendingSchedulesByBlock) {
            val earliestDue = blockSchedules.minOf { it.timeMinutes }
            val names = blockSchedules
                .sortedBy { it.timeMinutes }
                .mapNotNull { activeScheduledMeds[it.medId]?.name }
                .distinct()
            val summary = when {
                names.isEmpty() -> "${blockSchedules.size} due"
                names.size <= 2 -> names.joinToString(", ")
                else -> "${names[0]}, ${names[1]} +${names.size - 2}"
            }
            items.add(
                NextUpItem.MedGroup(
                    timeBlock = block,
                    dueMinutes = earliestDue,
                    pendingCount = blockSchedules.size,
                    isOverdue = earliestDue <= nowMinutes,
                    medNamesSummary = summary
                )
            )
        }

        val todayHabitLogByHabit = todayHabitLogs.associateBy { it.habitId }
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)
        val completedThisWeekByHabit = allRecentHabitLogs
            .filter { log ->
                log.completed && !LocalDate.ofEpochDay(log.dateEpochDay).isBefore(weekStart) &&
                    !LocalDate.ofEpochDay(log.dateEpochDay).isAfter(weekEnd)
            }
            .groupingBy { it.habitId }
            .eachCount()

        val isWeekday = today.dayOfWeek != DayOfWeek.SATURDAY && today.dayOfWeek != DayOfWeek.SUNDAY

        for (habit in habits) {
            if (habit.isArchived) continue
            val todayLog = todayHabitLogByHabit[habit.id]
            if (todayLog?.completed == true || todayLog?.skipped == true) continue

            val scheduledToday = when (habit.frequencyType) {
                HabitFrequencyType.DAILY -> true
                HabitFrequencyType.WEEKDAYS -> isWeekday
                HabitFrequencyType.X_PER_WEEK -> {
                    (completedThisWeekByHabit[habit.id] ?: 0) < habit.frequencyTarget.coerceIn(1, 7)
                }
            }
            if (!scheduledToday) continue

            val due = habit.reminderTimeMinutes
            items.add(
                NextUpItem.HabitTask(
                    habitId = habit.id,
                    name = habit.name,
                    type = habit.type,
                    dueMinutes = due,
                    isOverdue = due != null && due <= nowMinutes,
                    currentValue = todayLog?.value ?: 0.0,
                    targetValue = (habit.targetValue ?: 1.0).coerceAtLeast(0.1),
                    unit = habit.unit,
                    sortOrder = habit.sortOrder
                )
            )
        }

        return items.sortedWith { a, b ->
            val aTier = tierFor(a)
            val bTier = tierFor(b)
            if (aTier != bTier) return@sortedWith aTier.compareTo(bTier)

            val aMinutes = a.dueMinutes ?: Int.MAX_VALUE
            val bMinutes = b.dueMinutes ?: Int.MAX_VALUE
            if (aMinutes != bMinutes) return@sortedWith aMinutes.compareTo(bMinutes)

            // Prefer medication groups over habits at identical timestamps.
            val aIsMed = if (a is NextUpItem.MedGroup) 0 else 1
            val bIsMed = if (b is NextUpItem.MedGroup) 0 else 1
            if (aIsMed != bIsMed) return@sortedWith aIsMed.compareTo(bIsMed)

            val aSort = (a as? NextUpItem.HabitTask)?.sortOrder ?: Int.MIN_VALUE
            val bSort = (b as? NextUpItem.HabitTask)?.sortOrder ?: Int.MIN_VALUE
            if (aSort != bSort) return@sortedWith aSort.compareTo(bSort)

            a.stableId.compareTo(b.stableId)
        }
    }

    private fun tierFor(item: NextUpItem): Int = when {
        item.isOverdue -> 0
        item.dueMinutes != null -> 1
        else -> 2
    }
}
