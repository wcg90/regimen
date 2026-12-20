package com.regimen.app.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.ScheduleAlarmCoordinator
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.model.TimeBlock
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmScheduler(
    private val context: Context,
    private val reminderPreferences: ReminderPreferences = ReminderPreferences(context)
) : ScheduleAlarmCoordinator {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    }

    override fun scheduleNextPrimaryAlarm(schedule: MedSchedule) {
        scheduleNextPrimaryAlarm(schedule, ZonedDateTime.now())
    }

    fun scheduleNextPrimaryAlarm(schedule: MedSchedule, after: ZonedDateTime) {
        val triggerMillis = AlarmTimeCalculator.nextTriggerMillis(
            timeMinutes = schedule.timeMinutes,
            daysOfWeekMask = schedule.daysOfWeekMask,
            after = after
        ) ?: return

        val pendingIntent = buildReceiverPendingIntent(
            action = AlarmConstants.ACTION_PRIMARY_ALARM,
            requestCode = AlarmConstants.primaryRequestCode(schedule.id),
            scheduleId = schedule.id,
            medId = schedule.medId,
            scheduledFor = triggerMillis,
            nagCount = 0
        )
        scheduleExact(triggerMillis, pendingIntent)
    }

    fun scheduleNagAlarm(
        schedule: MedSchedule,
        scheduledFor: Long,
        nagNumber: Int,
        triggerAtMillis: Long
    ) {
        if (nagNumber !in 1..AlarmConstants.MAX_NAG_COUNT) return
        val pendingIntent = buildReceiverPendingIntent(
            action = AlarmConstants.ACTION_NAG_ALARM,
            requestCode = AlarmConstants.nagRequestCode(schedule.id, nagNumber),
            scheduleId = schedule.id,
            medId = schedule.medId,
            scheduledFor = scheduledFor,
            nagCount = nagNumber
        )
        scheduleExact(triggerAtMillis, pendingIntent)
    }

    fun scheduleSnoozeAlarm(
        scheduleId: Long,
        medId: Long,
        scheduledFor: Long,
        nagCount: Int,
        triggerAtMillis: Long
    ) {
        val pendingIntent = buildReceiverPendingIntent(
            action = AlarmConstants.ACTION_SNOOZE_ALARM,
            requestCode = AlarmConstants.snoozeRequestCode(scheduleId),
            scheduleId = scheduleId,
            medId = medId,
            scheduledFor = scheduledFor,
            nagCount = nagCount
        )
        scheduleExact(triggerAtMillis, pendingIntent)
    }

    fun scheduleSlotNagAlarm(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        scheduledFor: Long,
        nagNumber: Int,
        triggerAtMillis: Long
    ) {
        if (nagNumber !in 1..AlarmConstants.MAX_NAG_COUNT) return
        val pendingIntent = buildSlotReceiverPendingIntent(
            action = AlarmConstants.ACTION_NAG_ALARM,
            requestCode = AlarmConstants.slotNagRequestCode(timeBlock, timeMinutes, nagNumber),
            dateEpochDay = dateEpochDay,
            timeBlock = timeBlock,
            timeMinutes = timeMinutes,
            scheduledFor = scheduledFor,
            nagCount = nagNumber
        )
        scheduleExact(triggerAtMillis, pendingIntent)
    }

    fun scheduleSlotSnoozeAlarm(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        scheduledFor: Long,
        nagCount: Int,
        triggerAtMillis: Long,
        snoozeCount: Int = 0
    ) {
        val pendingIntent = buildSlotReceiverPendingIntent(
            action = AlarmConstants.ACTION_SNOOZE_ALARM,
            requestCode = AlarmConstants.slotSnoozeRequestCode(timeBlock, timeMinutes),
            dateEpochDay = dateEpochDay,
            timeBlock = timeBlock,
            timeMinutes = timeMinutes,
            scheduledFor = scheduledFor,
            nagCount = nagCount,
            snoozeCount = snoozeCount
        )
        scheduleExact(triggerAtMillis, pendingIntent)
    }

    fun cancelSlotNagsAndSnooze(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        for (nagNumber in 1..AlarmConstants.MAX_NAG_COUNT) {
            cancelPendingIntent(
                action = AlarmConstants.ACTION_NAG_ALARM,
                requestCode = AlarmConstants.slotNagRequestCode(timeBlock, timeMinutes, nagNumber)
            )
        }
        cancelPendingIntent(
            action = AlarmConstants.ACTION_SNOOZE_ALARM,
            requestCode = AlarmConstants.slotSnoozeRequestCode(timeBlock, timeMinutes)
        )
        NotificationHelper.dismissSlotNotification(context, dateEpochDay, timeBlock, timeMinutes)
    }

    override suspend fun syncSlotNotification(
        database: RegimenDatabase,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        val zone = ZoneId.systemDefault()
        val date = LocalDate.ofEpochDay(dateEpochDay)
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val medications = database.medicationDao().getAll()
        val schedules = database.medScheduleDao().getActiveSchedules()
        val dayLogs = database.medLogDao().getLogsInRange(dayStart, dayEnd)

        val pending = GroupedReminderResolver.findPendingSchedulesForSlot(
            medications = medications,
            schedules = schedules,
            dayLogs = dayLogs,
            date = date,
            timeBlock = timeBlock,
            timeMinutes = timeMinutes
        )

        val slotId = AlarmConstants.slotNotificationId(dateEpochDay, timeBlock, timeMinutes)
        if (pending.isEmpty()) {
            cancelSlotNagsAndSnooze(dateEpochDay, timeBlock, timeMinutes)
            reminderPreferences.clearSlotSnoozeCount(dateEpochDay, timeBlock, timeMinutes)
        } else if (NotificationHelper.isNotificationActive(context, slotId)) {
            val snoozeMinutes = reminderPreferences.getSettings().snoozeMinutes
            val snoozeCount = reminderPreferences.getSlotSnoozeCount(dateEpochDay, timeBlock, timeMinutes)
            val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(date, timeMinutes, zone)
            NotificationHelper.showGroupedMedicationReminder(
                context = context,
                dateEpochDay = dateEpochDay,
                timeBlock = timeBlock,
                timeMinutes = timeMinutes,
                scheduledFor = scheduledFor,
                pendingCount = pending.size,
                nagCount = 0,
                isSnoozed = snoozeCount > 0,
                snoozeMinutes = snoozeMinutes,
                onlyAlertOnce = true,
                snoozeCount = snoozeCount
            )
        }
    }

    override fun cancelPendingNagsAndSnooze(scheduleId: Long) {
        for (nagNumber in 1..AlarmConstants.MAX_NAG_COUNT) {
            cancelPendingIntent(
                action = AlarmConstants.ACTION_NAG_ALARM,
                requestCode = AlarmConstants.nagRequestCode(scheduleId, nagNumber)
            )
        }
        cancelPendingIntent(
            action = AlarmConstants.ACTION_SNOOZE_ALARM,
            requestCode = AlarmConstants.snoozeRequestCode(scheduleId)
        )
        NotificationHelper.dismissNotification(context, scheduleId)
    }

    override fun cancelAllForSchedule(scheduleId: Long) {
        cancelPendingIntent(
            action = AlarmConstants.ACTION_PRIMARY_ALARM,
            requestCode = AlarmConstants.primaryRequestCode(scheduleId)
        )
        cancelPendingNagsAndSnooze(scheduleId)
    }

    suspend fun rescheduleAllActiveAlarms(database: RegimenDatabase) {
        val activeSchedules = database.medScheduleDao().getActiveSchedules()
        val now = ZonedDateTime.now()
        for (schedule in activeSchedules) {
            scheduleNextPrimaryAlarm(schedule, now)
        }
    }

    private fun scheduleExact(triggerAtMillis: Long, pendingIntent: PendingIntent): Boolean {
        if (!canScheduleExactAlarms()) return false
        return try {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun cancelPendingIntent(action: String, requestCode: Int) {
        val intent = Intent(context, MedAlarmReceiver::class.java).apply {
            this.action = action
        }
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    private fun buildReceiverPendingIntent(
        action: String,
        requestCode: Int,
        scheduleId: Long,
        medId: Long,
        scheduledFor: Long,
        nagCount: Int
    ): PendingIntent {
        val intent = Intent(context, MedAlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmConstants.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(AlarmConstants.EXTRA_MED_ID, medId)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
            putExtra(AlarmConstants.EXTRA_NAG_COUNT, nagCount)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildSlotReceiverPendingIntent(
        action: String,
        requestCode: Int,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        scheduledFor: Long,
        nagCount: Int,
        snoozeCount: Int = 0
    ): PendingIntent {
        val intent = Intent(context, MedAlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
            putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
            putExtra(AlarmConstants.EXTRA_NAG_COUNT, nagCount)
            putExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, snoozeCount)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
