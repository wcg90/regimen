package com.regimen.app.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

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
                val habits = database.habitDao().getAll()
                val habitLogs = database.habitLogDao().getAll()

                val payload = BackupData(
                    schemaVersion = BackupPayload.CURRENT_SCHEMA_VERSION,
                    exportedAt = System.currentTimeMillis(),
                    medications = meds,
                    schedules = schedules,
                    logs = logs,
                    habits = habits,
                    habitLogs = habitLogs
                )
                val json = BackupPayload.toJson(payload)

                val stream = openWriteStream(context, uri)
                    ?: error("Unable to open destination file for writing")

                stream.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.flush()
                }

                BackupSummary(
                    medicationCount = meds.size,
                    scheduleCount = schedules.size,
                    logCount = logs.size,
                    habitCount = habits.size,
                    habitLogCount = habitLogs.size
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
                val existingHabits = database.habitDao().getAll()
                existingHabits.forEach { alarmScheduler.cancelHabitReminder(it.id) }

                database.withTransaction {
                    database.medLogDao().deleteAll()
                    database.medScheduleDao().deleteAll()
                    database.medicationDao().deleteAll()
                    database.habitLogDao().deleteAll()
                    database.habitDao().deleteAll()

                    if (data.medications.isNotEmpty()) {
                        database.medicationDao().insertAll(data.medications)
                    }
                    if (data.schedules.isNotEmpty()) {
                        database.medScheduleDao().insertAll(data.schedules)
                    }
                    if (data.logs.isNotEmpty()) {
                        database.medLogDao().insertAll(data.logs)
                    }
                    if (data.habits.isNotEmpty()) {
                        database.habitDao().insertAll(data.habits)
                    }
                    if (data.habitLogs.isNotEmpty()) {
                        database.habitLogDao().insertAll(data.habitLogs)
                    }
                }

                alarmScheduler.onMedicationSupplyChanged(database, emptySet())
                alarmScheduler.rescheduleAllActiveAlarms(database)
                RegimenWidgetUpdater.refreshAll(context)

                BackupSummary(
                    medicationCount = data.medications.size,
                    scheduleCount = data.schedules.size,
                    logCount = data.logs.size,
                    habitCount = data.habits.size,
                    habitLogCount = data.habitLogs.size
                )
            }
        }

    fun persistSafUriPermission(context: Context, uri: Uri): Boolean {
        val resolver = context.contentResolver
        return try {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            true
        } catch (_: SecurityException) {
            try {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }

    fun hasPersistedWritePermission(context: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        val targetUri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == targetUri && permission.isWritePermission
        }
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()

        return queried?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: DEFAULT_AUTO_BACKUP_FILENAME
    }

    private fun openWriteStream(context: Context, uri: Uri): OutputStream? {
        val resolver = context.contentResolver
        for (mode in listOf("wt", "w")) {
            try {
                val stream = resolver.openOutputStream(uri, mode)
                if (stream != null) return stream
            } catch (sec: SecurityException) {
                throw sec
            } catch (_: Exception) {
                // Provider may reject truncate or explicit mode; try next fallback.
            }
        }
        return resolver.openOutputStream(uri)
    }

    companion object {
        const val DEFAULT_AUTO_BACKUP_FILENAME = "regimen-auto-backup.json"
    }
}
