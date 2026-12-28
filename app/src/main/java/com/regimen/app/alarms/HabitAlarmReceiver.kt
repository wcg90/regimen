package com.regimen.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.healthconnect.HealthConnectPermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
        val extraTimeBlockName = intent.getStringExtra(AlarmConstants.EXTRA_TIME_BLOCK)
        val extraTimeMinutes = intent.getIntExtra(AlarmConstants.EXTRA_TIME_MINUTES, -1)
        if (habitId <= 0L && (extraTimeBlockName == null || extraTimeMinutes < 0)) return

        val extraEpochDay = intent.getLongExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, Long.MIN_VALUE)
        val extraSnoozeCount = intent.getIntExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, 0)
        val nowMillis = System.currentTimeMillis()

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                slotMutex.withLock {
                    val container = app.container
                    val db = container.database
                    val zone = ZoneId.systemDefault()
                    val settings = container.reminderPreferences.getSettings()
                    val today = if (extraEpochDay != Long.MIN_VALUE && action == AlarmConstants.ACTION_HABIT_SNOOZE_ALARM) {
                        LocalDate.ofEpochDay(extraEpochDay)
                    } else {
                        Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
                    }
                    val todayEpochDay = today.toEpochDay()

                    var resolvedBlock = extraTimeBlockName?.let {
                        runCatching { TimeBlock.valueOf(it) }.getOrNull()
                    }
                    var resolvedMinutes = extraTimeMinutes

                    if (habitId > 0L) {
                        val habit = db.habitDao().getById(habitId)
                        if (habit == null || habit.isArchived || habit.reminderTimeMinutes == null) {
                            container.alarmScheduler.cancelHabitReminder(habitId)
                            return@withLock
                        }

                        if (action == AlarmConstants.ACTION_HABIT_ALARM) {
                            container.alarmScheduler.scheduleNextHabitReminder(
                                habit = habit,
                                after = Instant.ofEpochMilli(nowMillis).atZone(zone)
                            )
                        }

                        if (resolvedMinutes < 0) {
                            resolvedMinutes = habit.reminderTimeMinutes
                        }
                        if (resolvedBlock == null) {
                            resolvedBlock = settings.deriveTimeBlock(resolvedMinutes)
                        }
                    }

                    val slotBlock = resolvedBlock ?: return@withLock
                    if (resolvedMinutes < 0) return@withLock

                    val slotId = AlarmConstants.habitSlotNotificationId(todayEpochDay, slotBlock, resolvedMinutes)
                    val alreadyActive = NotificationHelper.isNotificationActive(context, slotId)
                    val onlyAlertOnce = action == AlarmConstants.ACTION_HABIT_ALARM && alreadyActive

                    val allHabits = db.habitDao().getAll()
                    val hasHealthConnectHabitInSlot = allHabits.any { habit ->
                        !habit.isArchived &&
                            habit.reminderTimeMinutes == resolvedMinutes &&
                            settings.deriveTimeBlock(resolvedMinutes) == slotBlock &&
                            habit.healthConnectMetric != HealthConnectMetric.NONE
                    }

                    if (hasHealthConnectHabitInSlot &&
                        HealthConnectPermissions.hasBackgroundReadPermission(context) &&
                        (action == AlarmConstants.ACTION_HABIT_SNOOZE_ALARM || !alreadyActive)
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
                    val weekLogs = db.habitLogDao().getLogsInRange(
                        startEpochDay = weekStart.toEpochDay(),
                        endEpochDay = weekEnd.toEpochDay()
                    )

                    val pendingHabits = HabitReminderHelper.findPendingHabitsForSlot(
                        habits = allHabits,
                        weekLogs = weekLogs,
                        date = today,
                        timeBlock = slotBlock,
                        timeMinutes = resolvedMinutes,
                        reminderSettings = settings
                    )

                    if (pendingHabits.isEmpty()) {
                        container.alarmScheduler.cancelHabitSlotSnoozeAndNotification(
                            dateEpochDay = todayEpochDay,
                            timeBlock = slotBlock,
                            timeMinutes = resolvedMinutes
                        )
                        container.reminderPreferences.clearHabitSlotSnoozeCount(
                            dateEpochDay = todayEpochDay,
                            timeBlock = slotBlock,
                            timeMinutes = resolvedMinutes
                        )
                        if (habitId > 0L) {
                            container.alarmScheduler.onHabitResolvedForToday(habitId, todayEpochDay)
                        }
                        return@withLock
                    }

                    val persistedSnoozeCount = container.reminderPreferences.getHabitSlotSnoozeCount(
                        dateEpochDay = todayEpochDay,
                        timeBlock = slotBlock,
                        timeMinutes = resolvedMinutes
                    )
                    val effectiveSnoozeCount = maxOf(extraSnoozeCount, persistedSnoozeCount)

                    NotificationHelper.showGroupedHabitReminder(
                        context = context,
                        dateEpochDay = todayEpochDay,
                        timeBlock = slotBlock,
                        timeMinutes = resolvedMinutes,
                        pendingHabits = pendingHabits,
                        snoozeMinutes = settings.snoozeMinutes,
                        snoozeCount = effectiveSnoozeCount,
                        isSnoozed = action == AlarmConstants.ACTION_HABIT_SNOOZE_ALARM,
                        onlyAlertOnce = onlyAlertOnce
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val slotMutex = Mutex()
    }
}
