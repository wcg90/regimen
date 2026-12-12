package com.regimen.app.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.data.RegimenDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BackupManager(
    private val database: RegimenDatabase,
    private val alarmScheduler: AlarmScheduler
) {
    suspend fun exportToUri(context: Context, uri: Uri): Result<BackupSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val meds = database.medicationDao().getAll()
                val schedules = database.medScheduleDao().getAll()
                val logs = database.medLogDao().getAll()

                val payload = BackupData(
                    schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
                    exportedAt = System.currentTimeMillis(),
                    medications = meds,
                    schedules = schedules,
                    logs = logs
                )
                val json = BackupPayload.toJson(payload)

                val stream = context.contentResolver.openOutputStream(uri, "wt")
                    ?: context.contentResolver.openOutputStream(uri)
                    ?: error("Unable to open destination file for writing")

                stream.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.flush()
                }

                BackupSummary(
                    medicationCount = meds.size,
                    scheduleCount = schedules.size,
                    logCount = logs.size
                )
            }
        }

    suspend fun importFromUri(context: Context, uri: Uri): Result<BackupSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = context.contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Unable to open selected backup file")

                val data = BackupPayload.fromJson(json)

                val existingSchedules = database.medScheduleDao().getAll()
                existingSchedules.forEach { alarmScheduler.cancelAllForSchedule(it.id) }

                database.withTransaction {
                    database.medLogDao().deleteAll()
                    database.medScheduleDao().deleteAll()
                    database.medicationDao().deleteAll()

                    if (data.medications.isNotEmpty()) {
                        database.medicationDao().insertAll(data.medications)
                    }
                    if (data.schedules.isNotEmpty()) {
                        database.medScheduleDao().insertAll(data.schedules)
                    }
                    if (data.logs.isNotEmpty()) {
                        database.medLogDao().insertAll(data.logs)
                    }
                }

                alarmScheduler.rescheduleAllActiveAlarms(database)

                BackupSummary(
                    medicationCount = data.medications.size,
                    scheduleCount = data.schedules.size,
                    logCount = data.logs.size
                )
            }
        }
}
