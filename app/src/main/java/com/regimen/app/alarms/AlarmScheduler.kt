package com.regimen.app.alarms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.ScheduleAlarmCoordinator
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.model.TimeBlock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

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
        scheduleAlarm(triggerMillis, pendingIntent)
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
        scheduleAlarm(triggerAtMillis, pendingIntent)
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
        scheduleAlarm(triggerAtMillis, pendingIntent)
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
        scheduleAlarm(triggerAtMillis, pendingIntent)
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
        scheduleAlarm(triggerAtMillis, pendingIntent)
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

    override fun scheduleNextHabitReminder(habit: Habit) {
        scheduleNextHabitReminder(habit, ZonedDateTime.now())
    }

    fun scheduleNextHabitReminder(habit: Habit, after: ZonedDateTime) {
        val triggerMillis = HabitReminderHelper.nextTriggerMillis(habit, after)
        if (triggerMillis == null) {
            cancelHabitReminder(habit.id)
            return
        }
        val intent = Intent(context, HabitAlarmReceiver::class.java).apply {
            action = AlarmConstants.ACTION_HABIT_ALARM
            putExtra(AlarmConstants.EXTRA_HABIT_ID, habit.id)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.habitPrimaryRequestCode(habit.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(triggerMillis, pendingIntent)
    }

    fun scheduleHabitSnoozeAlarm(
        habitId: Long,
        dateEpochDay: Long,
        triggerAtMillis: Long,
        snoozeCount: Int
    ) {
        val intent = Intent(context, HabitAlarmReceiver::class.java).apply {
            action = AlarmConstants.ACTION_HABIT_SNOOZE_ALARM
            putExtra(AlarmConstants.EXTRA_HABIT_ID, habitId)
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, snoozeCount)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.habitSnoozeRequestCode(habitId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(triggerAtMillis, pendingIntent)
    }

    override fun cancelHabitReminder(habitId: Long) {
        cancelReceiverPendingIntent(
            receiverClass = HabitAlarmReceiver::class.java,
            action = AlarmConstants.ACTION_HABIT_ALARM,
            requestCode = AlarmConstants.habitPrimaryRequestCode(habitId)
        )
        cancelHabitSnoozeAndNotification(habitId)
    }

    fun cancelHabitSnoozeAndNotification(habitId: Long) {
        cancelReceiverPendingIntent(
            receiverClass = HabitAlarmReceiver::class.java,
            action = AlarmConstants.ACTION_HABIT_SNOOZE_ALARM,
            requestCode = AlarmConstants.habitSnoozeRequestCode(habitId)
        )
        NotificationHelper.dismissHabitNotification(context, habitId)
    }

    override suspend fun onHabitResolvedForToday(habitId: Long, dateEpochDay: Long) {
        cancelHabitSnoozeAndNotification(habitId)
        reminderPreferences.clearHabitSnoozeCount(dateEpochDay, habitId)
    }

    fun scheduleHabitSlotSnoozeAlarm(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        triggerAtMillis: Long,
        snoozeCount: Int
    ) {
        val intent = Intent(context, HabitAlarmReceiver::class.java).apply {
            action = AlarmConstants.ACTION_HABIT_SNOOZE_ALARM
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
            putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            putExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, snoozeCount)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.habitSlotSnoozeRequestCode(timeBlock, timeMinutes),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        scheduleAlarm(triggerAtMillis, pendingIntent)
    }

    fun cancelHabitSlotSnoozeAndNotification(
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        cancelReceiverPendingIntent(
            receiverClass = HabitAlarmReceiver::class.java,
            action = AlarmConstants.ACTION_HABIT_SNOOZE_ALARM,
            requestCode = AlarmConstants.habitSlotSnoozeRequestCode(timeBlock, timeMinutes)
        )
        NotificationHelper.dismissHabitSlotNotification(context, dateEpochDay, timeBlock, timeMinutes)
    }

    override suspend fun syncHabitSlotNotification(
        database: RegimenDatabase,
        dateEpochDay: Long,
        timeMinutes: Int
    ) {
        val date = LocalDate.ofEpochDay(dateEpochDay)
        val weekStart = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)
        val settings = reminderPreferences.getSettings()
        val timeBlock = settings.deriveTimeBlock(timeMinutes)

        val habits = database.habitDao().getAll()
        val weekLogs = database.habitLogDao().getLogsInRange(
            startEpochDay = weekStart.toEpochDay(),
            endEpochDay = weekEnd.toEpochDay()
        )
        val pending = HabitReminderHelper.findPendingHabitsForSlot(
            habits = habits,
            weekLogs = weekLogs,
            date = date,
            timeBlock = timeBlock,
            timeMinutes = timeMinutes,
            reminderSettings = settings
        )

        val slotId = AlarmConstants.habitSlotNotificationId(dateEpochDay, timeBlock, timeMinutes)
        if (pending.isEmpty()) {
            cancelHabitSlotSnoozeAndNotification(dateEpochDay, timeBlock, timeMinutes)
            reminderPreferences.clearHabitSlotSnoozeCount(dateEpochDay, timeBlock, timeMinutes)
        } else if (NotificationHelper.isNotificationActive(context, slotId)) {
            val snoozeCount = reminderPreferences.getHabitSlotSnoozeCount(
                dateEpochDay = dateEpochDay,
                timeBlock = timeBlock,
                timeMinutes = timeMinutes
            )
            NotificationHelper.showGroupedHabitReminder(
                context = context,
                dateEpochDay = dateEpochDay,
                timeBlock = timeBlock,
                timeMinutes = timeMinutes,
                pendingHabits = pending,
                snoozeMinutes = settings.snoozeMinutes,
                snoozeCount = snoozeCount,
                isSnoozed = snoozeCount > 0,
                onlyAlertOnce = true
            )
        }
    }

    override suspend fun onMedicationSupplyChanged(
        database: RegimenDatabase,
        crossedLowSupplyMedIds: Set<Long>
    ) {
        val activeMeds = database.medicationDao().getAll().filter { it.isActive }
        val previouslyAlerted = reminderPreferences.getAlertedLowSupplyMedIds()
        val transition = RefillAlertHelper.computeTransition(
            activeMeds = activeMeds,
            previouslyAlertedIds = previouslyAlerted,
            crossedLowSupplyMedIds = crossedLowSupplyMedIds
        )
        if (transition.updatedAlertedIds != previouslyAlerted) {
            reminderPreferences.setAlertedLowSupplyMedIds(transition.updatedAlertedIds)
        }
        if (transition.shouldDismiss) {
            NotificationHelper.dismissLowSupplyAlert(context)
        } else if (transition.shouldNotify) {
            NotificationHelper.showLowSupplyAlert(context, transition.totalLowSupplyCount)
        }
    }

    fun scheduleMidnightRollover(after: ZonedDateTime = ZonedDateTime.now()) {
        val nextMidnightMillis = after.toLocalDate()
            .plusDays(1)
            .atStartOfDay(after.zone)
            .plusSeconds(2)
            .toInstant()
            .toEpochMilli()
        val intent = Intent(context, MidnightRolloverReceiver::class.java).apply {
            action = AlarmConstants.ACTION_MIDNIGHT_ROLLOVER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.MIDNIGHT_ROLLOVER_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                nextMidnightMillis,
                pendingIntent
            )
        } catch (_: SecurityException) {
            // Fail safely if alarm scheduling is restricted.
        }
    }

    suspend fun rescheduleAllActiveAlarms(database: RegimenDatabase) {
        val activeSchedules = database.medScheduleDao().getActiveSchedules()
        val now = ZonedDateTime.now()
        for (schedule in activeSchedules) {
            scheduleNextPrimaryAlarm(schedule, now)
        }
        val allHabits = database.habitDao().getAll()
        for (habit in allHabits) {
            if (!habit.isArchived && habit.reminderTimeMinutes != null) {
                scheduleNextHabitReminder(habit, now)
            } else {
                cancelHabitReminder(habit.id)
            }
        }
        scheduleMidnightRollover(now)
    }

    private fun scheduleAlarm(triggerAtMillis: Long, pendingIntent: PendingIntent): Boolean {
        if (canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
                return true
            } catch (_: SecurityException) {
                // Fall through to inexact alarm fallback.
            }
        }
        return try {
            alarmManager.setAndAllowWhileIdle(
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
        cancelReceiverPendingIntent(MedAlarmReceiver::class.java, action, requestCode)
    }

    private fun cancelReceiverPendingIntent(
        receiverClass: Class<*>,
        action: String,
        requestCode: Int
    ) {
        val intent = Intent(context, receiverClass).apply {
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
