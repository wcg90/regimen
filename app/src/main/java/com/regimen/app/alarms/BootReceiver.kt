package com.regimen.app.alarms

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_DATE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
            )
        ) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                NotificationHelper.ensureChannel(context)
                app.container.alarmScheduler.rescheduleAllActiveAlarms(app.container.database)
                if (action != AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
                    app.container.dailyAutoBackupScheduler.syncSchedule()
                    app.container.healthConnectBackgroundSyncScheduler.syncSchedule()
                    RegimenWidgetUpdater.refreshAll(context)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
