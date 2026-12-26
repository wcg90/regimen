package com.regimen.app.alarms

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.ui.meds.MedFormatters
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

data class HabitNotificationCopy(
    val title: String,
    val body: String,
    val primaryActionLabel: String,
    val isNumericLogAction: Boolean,
    val snoozeActionLabel: String?,
    val skipActionLabel: String
)

object HabitSnoozePolicy {
    private const val KEY_PREFIX = "habit_snooze_"

    fun keyName(dateEpochDay: Long, habitId: Long): String {
        return "${KEY_PREFIX}${dateEpochDay}_${habitId}"
    }

    fun parseEpochDay(keyName: String): Long? {
        if (!keyName.startsWith(KEY_PREFIX)) return null
        val remainder = keyName.removePrefix(KEY_PREFIX)
        val epochToken = remainder.substringBefore('_', missingDelimiterValue = "")
        return epochToken.toLongOrNull()
    }

    fun isStaleKey(
        keyName: String,
        currentEpochDay: Long,
        retentionDays: Long = 2L
    ): Boolean {
        val keyEpochDay = parseEpochDay(keyName) ?: return false
        return keyEpochDay < (currentEpochDay - retentionDays)
    }
}

object HabitReminderHelper {

    fun daysOfWeekMaskFor(habit: Habit): Int = when (habit.frequencyType) {
        HabitFrequencyType.WEEKDAYS -> DaysOfWeekMask.WEEKDAYS
        HabitFrequencyType.DAILY, HabitFrequencyType.X_PER_WEEK -> DaysOfWeekMask.ALL_DAYS
    }

    fun nextTriggerMillis(habit: Habit, after: ZonedDateTime): Long? {
        val minutes = habit.reminderTimeMinutes ?: return null
        if (habit.isArchived) return null
        return AlarmTimeCalculator.nextTriggerMillis(
            timeMinutes = minutes,
            daysOfWeekMask = daysOfWeekMaskFor(habit),
            after = after
        )
    }

    fun shouldSuppressReminder(
        habit: Habit,
        today: LocalDate,
        todayLog: HabitLog?,
        weekLogs: List<HabitLog>
    ): Boolean {
        if (habit.isArchived || habit.reminderTimeMinutes == null) return true
        if (todayLog?.completed == true || todayLog?.skipped == true) return true

        val isWeekend = today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY
        if (habit.frequencyType == HabitFrequencyType.WEEKDAYS && isWeekend) {
            return true
        }

        if (habit.frequencyType == HabitFrequencyType.X_PER_WEEK) {
            val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekEnd = weekStart.plusDays(6)
            val completedThisWeek = weekLogs.count { log ->
                log.habitId == habit.id &&
                    log.completed &&
                    log.dateEpochDay in weekStart.toEpochDay()..weekEnd.toEpochDay()
            }
            if (completedThisWeek >= habit.frequencyTarget.coerceIn(1, 7)) {
                return true
            }
        }

        return false
    }

    fun formatCopy(
        habit: Habit,
        currentValue: Double,
        snoozeMinutes: Int,
        snoozeCount: Int = 0,
        isSnoozed: Boolean = false,
        maxSnoozeCount: Int = AlarmConstants.MAX_SNOOZE_COUNT
    ): HabitNotificationCopy {
        val safeSnooze = ReminderSettings.sanitizeSnoozeMinutes(snoozeMinutes)
        val canSnooze = SlotSnoozePolicy.canSnooze(snoozeCount, maxSnoozeCount)
        val baseBody = when (habit.type) {
            HabitType.NUMERIC -> {
                val target = (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
                val unitPart = habit.unit?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                "${MedFormatters.formatQuantity(currentValue)} / ${MedFormatters.formatQuantity(target)}$unitPart"
            }
            HabitType.YES_NO -> {
                if (habit.frequencyType == HabitFrequencyType.X_PER_WEEK) {
                    "Weekly habit reminder"
                } else {
                    "Daily habit reminder"
                }
            }
        }
        val statusSuffix = when {
            isSnoozed && snoozeCount > 0 && !canSnooze ->
                " • Final snooze ($snoozeCount/$maxSnoozeCount)"
            isSnoozed && snoozeCount > 0 ->
                " • Snoozed ($snoozeCount/$maxSnoozeCount)"
            isSnoozed -> " • Snoozed"
            else -> ""
        }
        val isNumeric = habit.type == HabitType.NUMERIC
        return HabitNotificationCopy(
            title = habit.name,
            body = "$baseBody$statusSuffix",
            primaryActionLabel = if (isNumeric) "Log" else "Done",
            isNumericLogAction = isNumeric,
            snoozeActionLabel = if (canSnooze) "Snooze ${safeSnooze}m" else null,
            skipActionLabel = "Skip"
        )
    }
}
