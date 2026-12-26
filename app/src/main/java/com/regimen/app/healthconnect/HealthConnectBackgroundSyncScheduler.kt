package com.regimen.app.healthconnect

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.regimen.app.data.RegimenDatabase
import java.util.concurrent.TimeUnit

class HealthConnectBackgroundSyncScheduler(
    context: Context,
    private val database: RegimenDatabase
) {
    private val appContext = context.applicationContext

    suspend fun syncSchedule() {
        val supported = HealthConnectPermissions.isSupported(appContext)
        val hasBgPerm = supported && HealthConnectPermissions.hasBackgroundReadPermission(appContext)
        val hasActiveHcHabits = hasBgPerm && database.habitDao().getActiveHealthConnectHabits().isNotEmpty()

        val workManager = WorkManager.getInstance(appContext)
        if (hasActiveHcHabits) {
            val request = PeriodicWorkRequestBuilder<HealthConnectBackgroundSyncWorker>(
                SYNC_INTERVAL_HOURS,
                TimeUnit.HOURS
            )
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } else {
            workManager.cancelUniqueWork(WORK_NAME)
        }
    }

    companion object {
        const val WORK_NAME = "regimen_hc_background_sync"
        private const val SYNC_INTERVAL_HOURS = 1L
    }
}
