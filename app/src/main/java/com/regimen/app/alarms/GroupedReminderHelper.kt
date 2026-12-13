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
    val snoozeActionLabel: String
)

object GroupedReminderFormatter {

    fun format(
        timeBlock: TimeBlock,
        pendingCount: Int,
        nagCount: Int,
        isSnoozed: Boolean,
        snoozeMinutes: Int
    ): GroupedNotificationCopy {
        val safePending = pendingCount.coerceAtLeast(1)
        val safeSnooze = ReminderSettings.sanitizeSnoozeMinutes(snoozeMinutes)
        val title = "${timeBlock.displayName} Meds"
        val doseWord = if (safePending == 1) "1 dose due" else "$safePending doses due"
        val statusSuffix = when {
            isSnoozed -> " • Snoozed"
            nagCount > 0 -> " • Reminder $nagCount/${AlarmConstants.MAX_NAG_COUNT}"
            else -> ""
        }
        val body = "Time to take your ${timeBlock.displayName.lowercase()} meds ($doseWord)$statusSuffix"
        val primaryActionLabel = if (safePending >= 2) "Take All" else "Taken"
        val snoozeActionLabel = "Snooze ${safeSnooze}m"
        return GroupedNotificationCopy(
            title = title,
            body = body,
            primaryActionLabel = primaryActionLabel,
            snoozeActionLabel = snoozeActionLabel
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
