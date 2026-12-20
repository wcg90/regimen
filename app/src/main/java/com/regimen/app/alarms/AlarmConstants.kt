package com.regimen.app.alarms

import com.regimen.app.data.model.TimeBlock

object AlarmConstants {
    const val CHANNEL_ID_MED_REMINDERS = "regimen_med_reminders"
    const val MAX_NAG_COUNT = 4
    const val MAX_SNOOZE_COUNT = 3
    const val SNOOZE_MINUTES = 15

    const val ACTION_PRIMARY_ALARM = "com.regimen.app.alarms.ACTION_PRIMARY_ALARM"
    const val ACTION_NAG_ALARM = "com.regimen.app.alarms.ACTION_NAG_ALARM"
    const val ACTION_SNOOZE_ALARM = "com.regimen.app.alarms.ACTION_SNOOZE_ALARM"
    const val ACTION_NOTIFICATION_TAKEN = "com.regimen.app.alarms.ACTION_NOTIFICATION_TAKEN"
    const val ACTION_NOTIFICATION_SNOOZE = "com.regimen.app.alarms.ACTION_NOTIFICATION_SNOOZE"
    const val ACTION_NOTIFICATION_SKIP_BLOCK = "com.regimen.app.alarms.ACTION_NOTIFICATION_SKIP_BLOCK"

    const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
    const val EXTRA_MED_ID = "extra_med_id"
    const val EXTRA_SCHEDULED_FOR = "extra_scheduled_for"
    const val EXTRA_NAG_COUNT = "extra_nag_count"
    const val EXTRA_DATE_EPOCH_DAY = "extra_date_epoch_day"
    const val EXTRA_TIME_BLOCK = "extra_time_block"
    const val EXTRA_TIME_MINUTES = "extra_time_minutes"
    const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
    const val EXTRA_SNOOZE_COUNT = "extra_snooze_count"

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
}
