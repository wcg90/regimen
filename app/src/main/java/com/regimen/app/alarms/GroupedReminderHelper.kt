package com.regimen.app.alarms

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.TimeBlock
import java.time.LocalDate

data class GroupedNotificationCopy(
    val title: String,
    val body: String,
    val primaryActionLabel: String,
    val snoozeActionLabel: String?,
    val skipActionLabel: String
)

object SlotSnoozePolicy {
    private const val KEY_PREFIX = "slot_snooze_"

    fun canSnooze(
        currentSnoozeCount: Int,
        maxSnoozeCount: Int = AlarmConstants.MAX_SNOOZE_COUNT
    ): Boolean = currentSnoozeCount < maxSnoozeCount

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

object GroupedReminderFormatter {

    fun format(
        timeBlock: TimeBlock,
        pendingCount: Int,
        nagCount: Int,
        isSnoozed: Boolean,
        snoozeMinutes: Int,
        snoozeCount: Int = 0,
        maxSnoozeCount: Int = AlarmConstants.MAX_SNOOZE_COUNT
    ): GroupedNotificationCopy {
        val safePending = pendingCount.coerceAtLeast(1)
        val safeSnooze = ReminderSettings.sanitizeSnoozeMinutes(snoozeMinutes)
        val canSnooze = SlotSnoozePolicy.canSnooze(snoozeCount, maxSnoozeCount)
        val title = "${timeBlock.displayName} Meds"
        val doseWord = if (safePending == 1) "1 dose due" else "$safePending doses due"
        val statusSuffix = when {
            isSnoozed && snoozeCount > 0 && !canSnooze ->
                " • Final snooze ($snoozeCount/$maxSnoozeCount)"
            isSnoozed && snoozeCount > 0 ->
                " • Snoozed ($snoozeCount/$maxSnoozeCount)"
            isSnoozed -> " • Snoozed"
            nagCount > 0 -> " • Reminder $nagCount/${AlarmConstants.MAX_NAG_COUNT}"
            else -> ""
        }
        val body = "Time to take your ${timeBlock.displayName.lowercase()} meds ($doseWord)$statusSuffix"
        val primaryActionLabel = if (safePending >= 2) "Take All" else "Taken"
        val snoozeActionLabel = if (canSnooze) "Snooze ${safeSnooze}m" else null
        val skipActionLabel = if (safePending >= 2) "Skip All" else "Skip"
        return GroupedNotificationCopy(
            title = title,
            body = body,
            primaryActionLabel = primaryActionLabel,
            snoozeActionLabel = snoozeActionLabel,
            skipActionLabel = skipActionLabel
        )
    }
}

object GroupedReminderResolver {

    fun findPendingSchedulesForSlot(
        medications: List<Medication>,
        schedules: List<MedSchedule>,
        dayLogs: List<MedLog>,
        date: LocalDate,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): List<MedSchedule> {
        val activeMedIds = medications
            .asSequence()
            .filter { it.isActive && !it.isPrn }
            .map { it.id }
            .toSet()

        val resolvedScheduleIds = dayLogs
            .asSequence()
            .mapNotNull { it.scheduleId }
            .toSet()

        return schedules
            .asSequence()
            .filter { schedule ->
                schedule.medId in activeMedIds &&
                    schedule.timeBlock == timeBlock &&
                    schedule.timeMinutes == timeMinutes &&
                    DaysOfWeekMask.contains(schedule.daysOfWeekMask, date.dayOfWeek) &&
                    schedule.id !in resolvedScheduleIds
            }
            .sortedBy { it.id }
            .toList()
    }
}
