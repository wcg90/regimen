package com.regimen.app

import android.content.Context
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.alarms.ReminderPreferences
import com.regimen.app.backup.AutoBackupPreferences
import com.regimen.app.backup.BackupManager
import com.regimen.app.backup.DailyAutoBackupScheduler
import com.regimen.app.data.Glp1Preferences
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.RegimenRepository
import com.regimen.app.healthconnect.HealthConnectBackgroundSyncScheduler
import com.regimen.app.healthconnect.HealthConnectHabitSyncManager
import com.regimen.app.ui.theme.ThemePreferences
import com.regimen.app.widget.RegimenWidgetUpdater

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: RegimenDatabase by lazy {
        RegimenDatabase.getInstance(appContext)
    }

    val glp1Preferences: Glp1Preferences by lazy {
        Glp1Preferences(appContext)
    }

    val reminderPreferences: ReminderPreferences by lazy {
        ReminderPreferences(appContext)
    }

    val alarmScheduler: AlarmScheduler by lazy {
        AlarmScheduler(appContext, reminderPreferences)
    }

    val repository: RegimenRepository by lazy {
        RegimenRepository(
            database = database,
            alarmCoordinator = alarmScheduler,
            onDataChanged = { RegimenWidgetUpdater.refreshAll(appContext) }
        )
    }

    val backupManager: BackupManager by lazy {
        BackupManager(
            database = database,
            alarmScheduler = alarmScheduler
        )
    }

    val autoBackupPreferences: AutoBackupPreferences by lazy {
        AutoBackupPreferences(appContext)
    }

    val dailyAutoBackupScheduler: DailyAutoBackupScheduler by lazy {
        DailyAutoBackupScheduler(
            context = appContext,
            preferences = autoBackupPreferences,
            backupManager = backupManager
        )
    }

    val healthConnectSyncManager: HealthConnectHabitSyncManager by lazy {
        HealthConnectHabitSyncManager(
            context = appContext,
            database = database,
            repository = repository
        )
    }

    val healthConnectBackgroundSyncScheduler: HealthConnectBackgroundSyncScheduler by lazy {
        HealthConnectBackgroundSyncScheduler(
            context = appContext,
            database = database
        )
    }

    val themePreferences: ThemePreferences by lazy {
        ThemePreferences(appContext)
    }
}
