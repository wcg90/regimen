package com.regimen.app.backup

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.json.JSONArray
import org.json.JSONObject

data class BackupData(
    val schemaVersion: Int = BackupPayload.CURRENT_SCHEMA_VERSION,
    val exportedAt: Long,
    val medications: List<Medication>,
    val schedules: List<MedSchedule>,
    val logs: List<MedLog>
)

data class BackupSummary(
    val medicationCount: Int,
    val scheduleCount: Int,
    val logCount: Int
)

object BackupPayload {
    const val CURRENT_SCHEMA_VERSION = 1

    fun toJson(data: BackupData): String {
        val root = JSONObject().apply {
            put("schemaVersion", data.schemaVersion)
            put("exportedAt", data.exportedAt)

            val medsArray = JSONArray()
            for (med in data.medications) {
                medsArray.put(
                    JSONObject().apply {
                        put("id", med.id)
                        put("name", med.name)
                        put("currentDosage", med.currentDosage)
                        put("unit", med.unit)
                        put("isPrn", med.isPrn)
                        put("pillCount", med.pillCount)
                        put("refillThreshold", med.refillThreshold)
                        put("isActive", med.isActive)
                    }
                )
            }
            put("medications", medsArray)

            val schedulesArray = JSONArray()
            for (schedule in data.schedules) {
                schedulesArray.put(
                    JSONObject().apply {
                        put("id", schedule.id)
                        put("medId", schedule.medId)
                        put("timeBlock", schedule.timeBlock.name)
                        put("timeMinutes", schedule.timeMinutes)
                        put("daysOfWeekMask", schedule.daysOfWeekMask)
                        put("nagIntervalMinutes", schedule.nagIntervalMinutes)
                    }
                )
            }
            put("schedules", schedulesArray)

            val logsArray = JSONArray()
            for (log in data.logs) {
                logsArray.put(
                    JSONObject().apply {
                        put("id", log.id)
                        put("medId", log.medId)
                        if (log.scheduleId != null) {
                            put("scheduleId", log.scheduleId)
                        } else {
                            put("scheduleId", JSONObject.NULL)
                        }
                        put("scheduledFor", log.scheduledFor)
                        put("loggedAt", log.loggedAt)
                        put("status", log.status.name)
                        put("dosageSnapshot", log.dosageSnapshot)
                        put("quantityTaken", log.quantityTaken)
                    }
                )
            }
            put("logs", logsArray)
        }
        return root.toString(2)
    }

    fun fromJson(jsonString: String): BackupData {
        val root = try {
            JSONObject(jsonString)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON backup file: ${e.message}", e)
        }

        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == CURRENT_SCHEMA_VERSION) {
            "Unsupported backup schemaVersion: $schemaVersion"
        }

        val exportedAt = root.optLong("exportedAt", 0L)

        val medsArray = root.optJSONArray("medications")
            ?: throw IllegalArgumentException("Backup missing 'medications' array")
        val medications = mutableListOf<Medication>()
        val medIds = HashSet<Long>(medsArray.length())

        for (i in 0 until medsArray.length()) {
            val obj = medsArray.getJSONObject(i)
            val id = obj.getLong("id")
            require(id > 0L) { "Medication at index $i has invalid id: $id" }
            require(medIds.add(id)) { "Duplicate medication id: $id" }
            val name = obj.getString("name").trim()
            require(name.isNotEmpty()) { "Medication $id has empty name" }

            medications.add(
                Medication(
                    id = id,
                    name = name,
                    currentDosage = obj.getString("currentDosage"),
                    unit = obj.getString("unit"),
                    isPrn = obj.getBoolean("isPrn"),
                    pillCount = obj.getDouble("pillCount"),
                    refillThreshold = obj.getDouble("refillThreshold"),
                    isActive = obj.getBoolean("isActive")
                )
            )
        }

        val schedulesArray = root.optJSONArray("schedules")
            ?: throw IllegalArgumentException("Backup missing 'schedules' array")
        val schedules = mutableListOf<MedSchedule>()
        val scheduleIds = HashSet<Long>(schedulesArray.length())

        for (i in 0 until schedulesArray.length()) {
            val obj = schedulesArray.getJSONObject(i)
            val id = obj.getLong("id")
            require(id > 0L) { "Schedule at index $i has invalid id: $id" }
            require(scheduleIds.add(id)) { "Duplicate schedule id: $id" }
            val medId = obj.getLong("medId")
            require(medId in medIds) { "Schedule $id references missing medication $medId" }

            val timeBlockName = obj.getString("timeBlock")
            val timeBlock = try {
                TimeBlock.valueOf(timeBlockName)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("Schedule $id has invalid timeBlock: $timeBlockName")
            }

            schedules.add(
                MedSchedule(
                    id = id,
                    medId = medId,
                    timeBlock = timeBlock,
                    timeMinutes = obj.getInt("timeMinutes"),
                    daysOfWeekMask = obj.getInt("daysOfWeekMask"),
                    nagIntervalMinutes = obj.getInt("nagIntervalMinutes")
                )
            )
        }

        val logsArray = root.optJSONArray("logs")
            ?: throw IllegalArgumentException("Backup missing 'logs' array")
        val logs = mutableListOf<MedLog>()
        val logIds = HashSet<Long>(logsArray.length())

        for (i in 0 until logsArray.length()) {
            val obj = logsArray.getJSONObject(i)
            val id = obj.getLong("id")
            require(id > 0L) { "Log at index $i has invalid id: $id" }
            require(logIds.add(id)) { "Duplicate log id: $id" }

            val medId = obj.getLong("medId")
            require(medId in medIds) { "Log $id references missing medication $medId" }

            val scheduleId = if (obj.isNull("scheduleId")) null else obj.getLong("scheduleId")
            if (scheduleId != null) {
                require(scheduleId in scheduleIds) {
                    "Log $id references missing schedule $scheduleId"
                }
            }

            val statusName = obj.getString("status")
            val status = try {
                MedLogStatus.valueOf(statusName)
            } catch (_: IllegalArgumentException) {
                throw IllegalArgumentException("Log $id has invalid status: $statusName")
            }

            logs.add(
                MedLog(
                    id = id,
                    medId = medId,
                    scheduleId = scheduleId,
                    scheduledFor = obj.getLong("scheduledFor"),
                    loggedAt = obj.getLong("loggedAt"),
                    status = status,
                    dosageSnapshot = obj.getString("dosageSnapshot"),
                    quantityTaken = obj.getDouble("quantityTaken")
                )
            )
        }

        return BackupData(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            medications = medications,
            schedules = schedules,
            logs = logs
        )
    }
}
