package com.regimen.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.healthconnect.HealthConnectPermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

class HabitAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != AlarmConstants.ACTION_HABIT_ALARM &&
            action != AlarmConstants.ACTION_HABIT_SNOOZE_ALARM
        ) {
            return
        }

        val habitId = intent.getLongExtra(AlarmConstants.EXTRA_HABIT_ID, -1L)
        if (habitId <= 0L) return

        val extraEpochDay = intent.getLongExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, Long.MIN_VALUE)
        val extraSnoozeCount = intent.getIntExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, 0)
        val nowMillis = System.currentTimeMillis()

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = app.container
                val db = container.database
                val zone = ZoneId.systemDefault()
                val today = if (extraEpochDay != Long.MIN_VALUE && action == AlarmConstants.ACTION_HABIT_SNOOZE_ALARM) {
                    LocalDate.ofEpochDay(extraEpochDay)
                } else {
                    Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
                }
                val todayEpochDay = today.toEpochDay()

                val habit = db.habitDao().getById(habitId)
                if (habit == null || habit.isArchived || habit.reminderTimeMinutes == null) {
                    container.alarmScheduler.cancelHabitReminder(habitId)
                    return@launch
                }

                if (action == AlarmConstants.ACTION_HABIT_ALARM) {
                    container.alarmScheduler.scheduleNextHabitReminder(
                        habit = habit,
                        after = Instant.ofEpochMilli(nowMillis).atZone(zone)
                    )
                }

                if (habit.healthConnectMetric != HealthConnectMetric.NONE &&
                    HealthConnectPermissions.hasBackgroundReadPermission(context)
                ) {
                    withTimeoutOrNull(4_000L) {
                        runCatching {
                            container.healthConnectSyncManager.syncRecentDays(
                                days = 1,
                                requireBackgroundPermission = true,
                                force = true
                            )
                        }
                    }
                }

                val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val weekEnd = weekStart.plusDays(6)
                val todayLog = db.habitLogDao().getByHabitAndDate(habitId, todayEpochDay)
                val weekLogs = db.habitLogDao().getLogsForHabitInRange(
                    habitId = habitId,
                    startEpochDay = weekStart.toEpochDay(),
                    endEpochDay = weekEnd.toEpochDay()
                )

                if (HabitReminderHelper.shouldSuppressReminder(habit, today, todayLog, weekLogs)) {
                    container.alarmScheduler.onHabitResolvedForToday(habitId, todayEpochDay)
                    return@launch
                }

                val snoozeMinutes = container.reminderPreferences.getSettings().snoozeMinutes
                val persistedSnoozeCount = container.reminderPreferences.getHabitSnoozeCount(
                    dateEpochDay = todayEpochDay,
                    habitId = habitId
                )
                val effectiveSnoozeCount = maxOf(extraSnoozeCount, persistedSnoozeCount)

                NotificationHelper.showHabitReminder(
                    context = context,
                    habit = habit,
                    dateEpochDay = todayEpochDay,
                    currentValue = todayLog?.value ?: 0.0,
                    snoozeMinutes = snoozeMinutes,
                    snoozeCount = effectiveSnoozeCount,
                    isSnoozed = action == AlarmConstants.ACTION_HABIT_SNOOZE_ALARM
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
