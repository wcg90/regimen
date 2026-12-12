package com.regimen.app.backup

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.regimen.app.RegimenApplication

class DailyAutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as RegimenApplication).container
        val preferences = container.autoBackupPreferences
        val backupManager = container.backupManager
        val scheduler = container.dailyAutoBackupScheduler

        val settings = preferences.getSettings()
        val uriString = settings.autoBackupUri
        if (!settings.autoBackupEnabled || uriString.isNullOrBlank()) {
            return Result.success()
        }

        val decision = if (!backupManager.hasPersistedWritePermission(applicationContext, uriString)) {
            DailyAutoBackupPolicy.onFailure(
                throwable = SecurityException("Persisted write permission missing for $uriString"),
                runAttemptCount = runAttemptCount
            )
        } else {
            // Best-effort Health Connect refresh before writing backup JSON when background read is allowed.
            runCatching {
                container.healthConnectSyncManager.syncRecentDays(
                    days = 3,
                    requireBackgroundPermission = true,
                    force = true
                )
            }
            val exportResult = backupManager.exportToUri(applicationContext, Uri.parse(uriString))
            exportResult.fold(
                onSuccess = { DailyAutoBackupPolicy.onSuccess() },
                onFailure = { error ->
                    DailyAutoBackupPolicy.onFailure(error, runAttemptCount)
                }
            )
        }

        if (decision.recordSuccessTimestamp) {
            preferences.recordSuccess(System.currentTimeMillis())
        } else if (decision.errorToRecord != null) {
            preferences.recordError(decision.errorToRecord)
        }

        if (decision.shouldScheduleTomorrow) {
            scheduler.scheduleNext(
                hour = settings.autoBackupHour,
                minute = settings.autoBackupMinute,
                forceNextDay = true
            )
        }

        return when (decision.outcome) {
            BackupWorkerOutcome.SUCCESS -> Result.success()
            BackupWorkerOutcome.RETRY -> Result.retry()
            BackupWorkerOutcome.FAILURE -> Result.failure()
        }
    }
}
