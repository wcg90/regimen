package com.regimen.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val scheduleId = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULE_ID, -1L)
        if (scheduleId <= 0L) return

        val nowMillis = System.currentTimeMillis()
        val medId = intent.getLongExtra(AlarmConstants.EXTRA_MED_ID, -1L)
        val scheduledFor = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, nowMillis)
        val nagCount = intent.getIntExtra(AlarmConstants.EXTRA_NAG_COUNT, 0)

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = app.container
                when (action) {
                    AlarmConstants.ACTION_NOTIFICATION_TAKEN -> {
                        val changed = container.repository.markScheduledDoseTaken(
                            scheduleId = scheduleId,
                            scheduledFor = scheduledFor,
                            nowMillis = nowMillis
                        )
                        if (changed) {
                            RegimenWidgetUpdater.refreshAll(context)
                        }
                    }
                    AlarmConstants.ACTION_NOTIFICATION_SNOOZE -> {
                        container.alarmScheduler.cancelPendingNagsAndSnooze(scheduleId)
                        val resolvedMedId = if (medId > 0L) {
                            medId
                        } else {
                            container.database.medScheduleDao().getById(scheduleId)?.medId ?: -1L
                        }
                        if (resolvedMedId > 0L) {
                            container.alarmScheduler.scheduleSnoozeAlarm(
                                scheduleId = scheduleId,
                                medId = resolvedMedId,
                                scheduledFor = scheduledFor,
                                nagCount = nagCount,
                                triggerAtMillis = nowMillis + (AlarmConstants.SNOOZE_MINUTES * 60_000L)
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
