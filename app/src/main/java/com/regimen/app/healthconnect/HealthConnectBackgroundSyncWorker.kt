package com.regimen.app.healthconnect

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.regimen.app.RegimenApplication

class HealthConnectBackgroundSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as RegimenApplication).container
        if (!HealthConnectPermissions.isSupported(applicationContext)) {
            return Result.success()
        }
        if (!HealthConnectPermissions.hasBackgroundReadPermission(applicationContext)) {
            return Result.success()
        }
        val activeHcHabits = container.database.habitDao().getActiveHealthConnectHabits()
        if (activeHcHabits.isEmpty()) {
            return Result.success()
        }

        runCatching {
            container.healthConnectSyncManager.syncRecentDays(
                days = 2,
                requireBackgroundPermission = true,
                force = true
            )
        }
        return Result.success()
    }
}
