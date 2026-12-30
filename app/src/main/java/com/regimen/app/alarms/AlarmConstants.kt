package com.regimen.app.alarms

import com.regimen.app.data.model.TimeBlock

object AlarmConstants {
    const val CHANNEL_ID_MED_REMINDERS = "regimen_med_reminders"
    const val CHANNEL_ID_HABIT_REMINDERS = "regimen_habit_reminders"
    const val CHANNEL_ID_REFILL_ALERTS = "regimen_refill_alerts"
    const val MAX_NAG_COUNT = 4
    const val MAX_SNOOZE_COUNT = 3
    const val SNOOZE_MINUTES = 15

    const val ACTION_PRIMARY_ALARM = "com.regimen.app.alarms.ACTION_PRIMARY_ALARM"
    const val ACTION_NAG_ALARM = "com.regimen.app.alarms.ACTION_NAG_ALARM"
    const val ACTION_SNOOZE_ALARM = "com.regimen.app.alarms.ACTION_SNOOZE_ALARM"
    const val ACTION_NOTIFICATION_TAKEN = "com.regimen.app.alarms.ACTION_NOTIFICATION_TAKEN"
    const val ACTION_NOTIFICATION_SNOOZE = "com.regimen.app.alarms.ACTION_NOTIFICATION_SNOOZE"
    const val ACTION_NOTIFICATION_SKIP_BLOCK = "com.regimen.app.alarms.ACTION_NOTIFICATION_SKIP_BLOCK"

    const val ACTION_HABIT_ALARM = "com.regimen.app.alarms.ACTION_HABIT_ALARM"
    const val ACTION_HABIT_SNOOZE_ALARM = "com.regimen.app.alarms.ACTION_HABIT_SNOOZE_ALARM"
    const val ACTION_HABIT_NOTIFICATION_DONE = "com.regimen.app.alarms.ACTION_HABIT_NOTIFICATION_DONE"
    const val ACTION_HABIT_NOTIFICATION_SNOOZE = "com.regimen.app.alarms.ACTION_HABIT_NOTIFICATION_SNOOZE"
    const val ACTION_HABIT_NOTIFICATION_SKIP = "com.regimen.app.alarms.ACTION_HABIT_NOTIFICATION_SKIP"
    const val ACTION_MIDNIGHT_ROLLOVER = "com.regimen.app.alarms.ACTION_MIDNIGHT_ROLLOVER"

    const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
    const val EXTRA_MED_ID = "extra_med_id"
    const val EXTRA_SCHEDULED_FOR = "extra_scheduled_for"
    const val EXTRA_NAG_COUNT = "extra_nag_count"
    const val EXTRA_DATE_EPOCH_DAY = "extra_date_epoch_day"
    const val EXTRA_TIME_BLOCK = "extra_time_block"
    const val EXTRA_TIME_MINUTES = "extra_time_minutes"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
    const val EXTRA_SNOOZE_COUNT = "extra_snooze_count"
    const val EXTRA_HABIT_ID = "extra_habit_id"
    const val EXTRA_NAV_DESTINATION = "extra_nav_destination"
    const val EXTRA_OPEN_NUMERIC_HABIT_ID = "extra_open_numeric_habit_id"

    const val REFILL_ALERT_NOTIFICATION_ID = 60_000_001
    const val MIDNIGHT_ROLLOVER_REQUEST_CODE = 60_000_010
    const val SEDENTARY_NUDGE_NOTIFICATION_ID = 60_000_020

    private const val STRIDE = 100

    fun primaryRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE)

    fun nagRequestCode(scheduleId: Long, nagNumber: Int): Int {
        require(nagNumber in 1..MAX_NAG_COUNT) { "nagNumber must be in 1..$MAX_NAG_COUNT" }
        return (scheduleId.toInt() * STRIDE) + nagNumber
    }

    fun snoozeRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 50

    fun takenActionRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 80

    fun snoozeActionRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 81

    fun skipActionRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 82

    fun notificationId(scheduleId: Long): Int = 10_000 + scheduleId.toInt()

    fun slotNotificationId(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val dayBucket = ((dateEpochDay % 366L) + 366L) % 366L
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        return 2_000_000 + ((dayBucket * 4L + timeBlock.ordinal) * 1440L + safeMinutes).toInt()
    }

    fun slotTakenActionRequestCode(slotNotificationId: Int): Int = slotNotificationId * 3

    fun slotSnoozeActionRequestCode(slotNotificationId: Int): Int = slotNotificationId * 3 + 1

    fun slotSkipActionRequestCode(slotNotificationId: Int): Int = slotNotificationId * 3 + 2

    fun slotNagRequestCode(
        timeBlock: TimeBlock,
        timeMinutes: Int,
        nagNumber: Int
    ): Int {
        require(nagNumber in 1..MAX_NAG_COUNT) { "nagNumber must be in 1..$MAX_NAG_COUNT" }
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        return 10_000_000 + ((timeBlock.ordinal * 1440 + safeMinutes) * 10) + nagNumber
    }

    fun slotSnoozeRequestCode(
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        return 10_000_000 + ((timeBlock.ordinal * 1440 + safeMinutes) * 10) + 9
    }

    fun habitPrimaryRequestCode(habitId: Long): Int = 30_000_000 + (habitId.toInt() * 10)

    fun habitSnoozeRequestCode(habitId: Long): Int = 30_000_000 + (habitId.toInt() * 10) + 1

    fun habitNotificationId(habitId: Long): Int = 40_000_000 + habitId.toInt()

    fun habitDoneActionRequestCode(habitId: Long): Int = 50_000_000 + (habitId.toInt() * 10)

    fun habitSnoozeActionRequestCode(habitId: Long): Int = 50_000_000 + (habitId.toInt() * 10) + 1

    fun habitSkipActionRequestCode(habitId: Long): Int = 50_000_000 + (habitId.toInt() * 10) + 2

    fun habitLogActionRequestCode(habitId: Long): Int = 50_000_000 + (habitId.toInt() * 10) + 3

    fun habitSlotNotificationId(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val dayBucket = ((dateEpochDay % 366L) + 366L) % 366L
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        return 70_000_000 + ((dayBucket * 4L + timeBlock.ordinal) * 1440L + safeMinutes).toInt()
    }

    fun habitSlotSnoozeRequestCode(
        timeBlock: TimeBlock,
        timeMinutes: Int
    ): Int {
        val safeMinutes = timeMinutes.coerceIn(0, 1439)
        return 80_000_000 + (timeBlock.ordinal * 1440 + safeMinutes)
    }

    fun habitSlotDoneActionRequestCode(slotNotificationId: Int): Int =
        90_000_000 + (slotNotificationId - 70_000_000) * 4

    fun habitSlotSnoozeActionRequestCode(slotNotificationId: Int): Int =
        90_000_000 + (slotNotificationId - 70_000_000) * 4 + 1

    fun habitSlotSkipActionRequestCode(slotNotificationId: Int): Int =
        90_000_000 + (slotNotificationId - 70_000_000) * 4 + 2

    fun habitSlotLogActionRequestCode(slotNotificationId: Int): Int =
        90_000_000 + (slotNotificationId - 70_000_000) * 4 + 3
}
