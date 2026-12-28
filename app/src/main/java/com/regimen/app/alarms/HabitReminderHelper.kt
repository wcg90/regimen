package com.regimen.app.alarms

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.TimeBlock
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

data class PendingHabitReminder(
    val habit: Habit,
    val currentValue: Double
)

enum class HabitSlotPrimaryAction {
    DONE_SINGLE,
    LOG_SINGLE,
    DONE_ALL,
    OPEN_HABITS
}

data class HabitSlotNotificationCopy(
    val title: String,
    val body: String,
    val publicBody: String,
    val expandedLines: List<String>,
    val expandedSummary: String?,
    val primaryActionLabel: String,
    val primaryAction: HabitSlotPrimaryAction,
    val snoozeActionLabel: String?,
    val skipActionLabel: String?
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

object HabitSlotSnoozePolicy {
    private const val KEY_PREFIX = "habit_slot_snooze_"

    fun keyName(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): String {
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        return "${KEY_PREFIX}${dateEpochDay}_${timeBlock.name}_${safeMinutes}"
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

    fun findPendingHabitsForSlot(
        habits: List<Habit>,
        weekLogs: List<HabitLog>,
        date: LocalDate,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        reminderSettings: ReminderSettings
    ): List<PendingHabitReminder> {
        val dateEpochDay = date.toEpochDay()
        val logsByHabit = weekLogs.groupBy { it.habitId }
        return habits
            .asSequence()
            .filter { habit ->
                !habit.isArchived &&
                    habit.reminderTimeMinutes == timeMinutes &&
                    reminderSettings.deriveTimeBlock(timeMinutes) == timeBlock
            }
            .sortedWith(compareBy<Habit> { it.sortOrder }.thenBy { it.id })
            .mapNotNull { habit ->
                val logsForHabit = logsByHabit[habit.id].orEmpty()
                val todayLog = logsForHabit.firstOrNull { it.dateEpochDay == dateEpochDay }
                if (shouldSuppressReminder(habit, date, todayLog, logsForHabit)) {
                    null
                } else {
                    PendingHabitReminder(
                        habit = habit,
                        currentValue = todayLog?.value ?: 0.0
                    )
                }
            }
            .toList()
    }

    fun formatSlotCopy(
        timeBlock: TimeBlock,
        pendingHabits: List<PendingHabitReminder>,
        snoozeMinutes: Int,
        snoozeCount: Int = 0,
        isSnoozed: Boolean = false,
        maxSnoozeCount: Int = AlarmConstants.MAX_SNOOZE_COUNT
    ): HabitSlotNotificationCopy {
        require(pendingHabits.isNotEmpty()) { "pendingHabits must not be empty" }
        val safeSnooze = ReminderSettings.sanitizeSnoozeMinutes(snoozeMinutes)
        val canSnooze = SlotSnoozePolicy.canSnooze(snoozeCount, maxSnoozeCount)
        val statusSuffix = when {
            isSnoozed && snoozeCount > 0 && !canSnooze ->
                " • Final snooze ($snoozeCount/$maxSnoozeCount)"
            isSnoozed && snoozeCount > 0 ->
                " • Snoozed ($snoozeCount/$maxSnoozeCount)"
            isSnoozed -> " • Snoozed"
            else -> ""
        }

        if (pendingHabits.size == 1) {
            val single = pendingHabits.first()
            val singleCopy = formatCopy(
                habit = single.habit,
                currentValue = single.currentValue,
                snoozeMinutes = snoozeMinutes,
                snoozeCount = snoozeCount,
                isSnoozed = isSnoozed,
                maxSnoozeCount = maxSnoozeCount
            )
            return HabitSlotNotificationCopy(
                title = singleCopy.title,
                body = singleCopy.body,
                publicBody = "${timeBlock.displayName} habit reminder$statusSuffix",
                expandedLines = emptyList(),
                expandedSummary = null,
                primaryActionLabel = singleCopy.primaryActionLabel,
                primaryAction = if (singleCopy.isNumericLogAction) {
                    HabitSlotPrimaryAction.LOG_SINGLE
                } else {
                    HabitSlotPrimaryAction.DONE_SINGLE
                },
                snoozeActionLabel = singleCopy.snoozeActionLabel,
                skipActionLabel = singleCopy.skipActionLabel
            )
        }

        val count = pendingHabits.size
        val title = "${timeBlock.displayName} Habits"
        val namesPreview = pendingHabits.joinToString(", ") { it.habit.name }
        val formattedLines = pendingHabits.map { pending ->
            val habit = pending.habit
            if (habit.type == HabitType.NUMERIC) {
                val target = (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
                val unitPart = habit.unit?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                "${habit.name} (${MedFormatters.formatQuantity(pending.currentValue)} / ${MedFormatters.formatQuantity(target)}$unitPart)"
            } else {
                habit.name
            }
        }
        val expandedLines = if (formattedLines.size <= 6) {
            formattedLines
        } else {
            formattedLines.take(5) + "+${formattedLines.size - 5} more"
        }
        val allYesNo = pendingHabits.all { it.habit.type == HabitType.YES_NO }

        return HabitSlotNotificationCopy(
            title = title,
            body = "$count left: $namesPreview$statusSuffix",
            publicBody = "$count ${timeBlock.displayName.lowercase()} habits remaining$statusSuffix",
            expandedLines = expandedLines,
            expandedSummary = "$count habits remaining$statusSuffix",
            primaryActionLabel = if (allYesNo) "Done All" else "Open",
            primaryAction = if (allYesNo) {
                HabitSlotPrimaryAction.DONE_ALL
            } else {
                HabitSlotPrimaryAction.OPEN_HABITS
            },
            snoozeActionLabel = if (canSnooze) "Snooze ${safeSnooze}m" else null,
            skipActionLabel = "Skip All"
        )
    }
}
