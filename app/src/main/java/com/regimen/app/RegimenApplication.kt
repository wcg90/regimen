package com.regimen.app

import android.app.Application
import com.regimen.app.alarms.NotificationHelper
import com.regimen.app.feedback.LocalCrashReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RegimenApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        LocalCrashReporter.install(this)
        container = AppContainer(this)
        NotificationHelper.ensureChannel(this)
        container.alarmScheduler.scheduleMidnightRollover()
        appScope.launch {
            container.dailyAutoBackupScheduler.syncSchedule()
            container.healthConnectBackgroundSyncScheduler.syncSchedule()
        }
    }
}
