package com.regimen.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import com.regimen.app.data.model.TimeBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MedAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(
                AlarmConstants.ACTION_PRIMARY_ALARM,
                AlarmConstants.ACTION_NAG_ALARM,
                AlarmConstants.ACTION_SNOOZE_ALARM
            )
        ) {
            return
        }

        val nowMillis = System.currentTimeMillis()
        val scheduleId = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULE_ID, -1L)
        val extraTimeBlockName = intent.getStringExtra(AlarmConstants.EXTRA_TIME_BLOCK)
        val extraTimeMinutes = intent.getIntExtra(AlarmConstants.EXTRA_TIME_MINUTES, -1)
        val extraEpochDay = intent.getLongExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, Long.MIN_VALUE)
        val scheduledFor = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, nowMillis)
        val nagCount = intent.getIntExtra(AlarmConstants.EXTRA_NAG_COUNT, 0)
        val extraSnoozeCount = intent.getIntExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, 0)

        if (scheduleId <= 0L && (extraTimeBlockName == null || extraTimeMinutes < 0)) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                slotMutex.withLock {
                    val container = app.container
                    val db = container.database
                    val alarmScheduler = container.alarmScheduler
                    val zone = ZoneId.systemDefault()

                    var resolvedBlock = extraTimeBlockName?.let {
                        runCatching { TimeBlock.valueOf(it) }.getOrNull()
                    }
                    var resolvedMinutes = extraTimeMinutes
                    var resolvedDate = if (extraEpochDay != Long.MIN_VALUE) {
                        LocalDate.ofEpochDay(extraEpochDay)
                    } else {
                        Instant.ofEpochMilli(scheduledFor).atZone(zone).toLocalDate()
                    }

                    if (scheduleId > 0L) {
                        val schedule = db.medScheduleDao().getById(scheduleId)
                        val medication = schedule?.let { db.medicationDao().getById(it.medId) }
                        if (schedule == null || medication == null) return@withLock

                        if (!medication.isActive || medication.isPrn) {
                            alarmScheduler.cancelAllForSchedule(scheduleId)
                            return@withLock
                        }

                        if (action == AlarmConstants.ACTION_PRIMARY_ALARM) {
                            val anchorMillis = maxOf(nowMillis, scheduledFor)
                            val anchorZdt = Instant.ofEpochMilli(anchorMillis).atZone(zone)
                            alarmScheduler.scheduleNextPrimaryAlarm(schedule, anchorZdt)
                        }

                        if (resolvedBlock == null) resolvedBlock = schedule.timeBlock
                        if (resolvedMinutes < 0) resolvedMinutes = schedule.timeMinutes
                        resolvedDate = Instant.ofEpochMilli(scheduledFor).atZone(zone).toLocalDate()
                    }

                    val slotBlock = resolvedBlock ?: return@withLock
                    if (resolvedMinutes < 0) return@withLock
                    val dateEpochDay = resolvedDate.toEpochDay()

                    val dayStart = resolvedDate.atStartOfDay(zone).toInstant().toEpochMilli()
                    val dayEnd = resolvedDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

                    val medications = db.medicationDao().getAll()
                    val schedules = db.medScheduleDao().getActiveSchedules()
                    val dayLogs = db.medLogDao().getLogsInRange(dayStart, dayEnd)

                    val pendingSchedules = GroupedReminderResolver.findPendingSchedulesForSlot(
                        medications = medications,
                        schedules = schedules,
                        dayLogs = dayLogs,
                        date = resolvedDate,
                        timeBlock = slotBlock,
                        timeMinutes = resolvedMinutes
                    )

                    if (pendingSchedules.isEmpty()) {
                        alarmScheduler.cancelSlotNagsAndSnooze(dateEpochDay, slotBlock, resolvedMinutes)
                        container.reminderPreferences.clearSlotSnoozeCount(
                            dateEpochDay = dateEpochDay,
                            timeBlock = slotBlock,
                            timeMinutes = resolvedMinutes
                        )
                        return@withLock
                    }

                    val slotId = AlarmConstants.slotNotificationId(dateEpochDay, slotBlock, resolvedMinutes)
                    val alreadyActive = NotificationHelper.isNotificationActive(context, slotId)
                    val onlyAlertOnce = action == AlarmConstants.ACTION_PRIMARY_ALARM && alreadyActive
                    val snoozeMinutes = container.reminderPreferences.getSettings().snoozeMinutes
                    val persistedSnoozeCount = container.reminderPreferences.getSlotSnoozeCount(
                        dateEpochDay = dateEpochDay,
                        timeBlock = slotBlock,
                        timeMinutes = resolvedMinutes
                    )
                    val effectiveSnoozeCount = maxOf(extraSnoozeCount, persistedSnoozeCount)

                    NotificationHelper.showGroupedMedicationReminder(
                        context = context,
                        dateEpochDay = dateEpochDay,
                        timeBlock = slotBlock,
                        timeMinutes = resolvedMinutes,
                        scheduledFor = scheduledFor,
                        pendingCount = pendingSchedules.size,
                        nagCount = nagCount,
                        isSnoozed = action == AlarmConstants.ACTION_SNOOZE_ALARM,
                        snoozeMinutes = snoozeMinutes,
                        onlyAlertOnce = onlyAlertOnce,
                        snoozeCount = effectiveSnoozeCount
                    )

                    val minNagInterval = pendingSchedules
                        .map { it.nagIntervalMinutes }
                        .filter { it > 0 }
                        .minOrNull() ?: 0

                    if (minNagInterval > 0) {
                        val nextNagNumber = when (action) {
                            AlarmConstants.ACTION_PRIMARY_ALARM -> 1
                            AlarmConstants.ACTION_NAG_ALARM -> nagCount + 1
                            AlarmConstants.ACTION_SNOOZE_ALARM -> nagCount + 1
                            else -> Int.MAX_VALUE
                        }
                        if (nextNagNumber in 1..AlarmConstants.MAX_NAG_COUNT) {
                            alarmScheduler.scheduleSlotNagAlarm(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = resolvedMinutes,
                                scheduledFor = scheduledFor,
                                nagNumber = nextNagNumber,
                                triggerAtMillis = nowMillis + (minNagInterval * 60_000L)
                            )
                        }
                    }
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
