package com.regimen.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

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

        val scheduleId = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULE_ID, -1L)
        if (scheduleId <= 0L) return

        val nowMillis = System.currentTimeMillis()
        val scheduledFor = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, nowMillis)
        val nagCount = intent.getIntExtra(AlarmConstants.EXTRA_NAG_COUNT, 0)

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = app.container
                val db = container.database
                val alarmScheduler = container.alarmScheduler

                val schedule = db.medScheduleDao().getById(scheduleId) ?: return@launch
                val medication = db.medicationDao().getById(schedule.medId) ?: return@launch

                if (!medication.isActive || medication.isPrn) {
                    alarmScheduler.cancelAllForSchedule(scheduleId)
                    return@launch
                }

                if (action == AlarmConstants.ACTION_PRIMARY_ALARM) {
                    val anchorMillis = maxOf(nowMillis, scheduledFor)
                    val anchorZdt = Instant.ofEpochMilli(anchorMillis)
                        .atZone(ZoneId.systemDefault())
                    alarmScheduler.scheduleNextPrimaryAlarm(schedule, anchorZdt)
                }

                val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
                val existingLog = db.medLogDao().getLogForScheduleInRange(
                    scheduleId = scheduleId,
                    startMillis = dayStart,
                    endMillis = dayEnd
                )
                if (existingLog != null) {
                    alarmScheduler.cancelPendingNagsAndSnooze(scheduleId)
                    return@launch
                }

                NotificationHelper.showMedicationReminder(
                    context = context,
                    medication = medication,
                    schedule = schedule,
                    scheduledFor = scheduledFor,
                    nagCount = nagCount,
                    isSnoozed = action == AlarmConstants.ACTION_SNOOZE_ALARM
                )

                val nagInterval = schedule.nagIntervalMinutes
                if (nagInterval > 0) {
                    val nextNagNumber = when (action) {
                        AlarmConstants.ACTION_PRIMARY_ALARM -> 1
                        AlarmConstants.ACTION_NAG_ALARM -> nagCount + 1
                        AlarmConstants.ACTION_SNOOZE_ALARM -> nagCount + 1
                        else -> Int.MAX_VALUE
                    }
                    if (nextNagNumber in 1..AlarmConstants.MAX_NAG_COUNT) {
                        alarmScheduler.scheduleNagAlarm(
                            schedule = schedule,
                            scheduledFor = scheduledFor,
                            nagNumber = nextNagNumber,
                            triggerAtMillis = nowMillis + (nagInterval * 60_000L)
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
