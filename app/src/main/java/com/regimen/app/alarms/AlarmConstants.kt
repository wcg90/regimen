package com.regimen.app.alarms

object AlarmConstants {
    const val CHANNEL_ID_MED_REMINDERS = "regimen_med_reminders"
    const val MAX_NAG_COUNT = 4
    const val SNOOZE_MINUTES = 15

    const val ACTION_PRIMARY_ALARM = "com.regimen.app.alarms.ACTION_PRIMARY_ALARM"
    const val ACTION_NAG_ALARM = "com.regimen.app.alarms.ACTION_NAG_ALARM"
    const val ACTION_SNOOZE_ALARM = "com.regimen.app.alarms.ACTION_SNOOZE_ALARM"
    const val ACTION_NOTIFICATION_TAKEN = "com.regimen.app.alarms.ACTION_NOTIFICATION_TAKEN"
    const val ACTION_NOTIFICATION_SNOOZE = "com.regimen.app.alarms.ACTION_NOTIFICATION_SNOOZE"

    const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
    const val EXTRA_MED_ID = "extra_med_id"
    const val EXTRA_SCHEDULED_FOR = "extra_scheduled_for"
    const val EXTRA_NAG_COUNT = "extra_nag_count"

    private const val STRIDE = 100

    fun primaryRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE)

    fun nagRequestCode(scheduleId: Long, nagNumber: Int): Int {
        require(nagNumber in 1..MAX_NAG_COUNT) { "nagNumber must be in 1..$MAX_NAG_COUNT" }
        return (scheduleId.toInt() * STRIDE) + nagNumber
    }

    fun snoozeRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 50

    fun takenActionRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 80

    fun snoozeActionRequestCode(scheduleId: Long): Int = (scheduleId.toInt() * STRIDE) + 81

    fun notificationId(scheduleId: Long): Int = 10_000 + scheduleId.toInt()
}
