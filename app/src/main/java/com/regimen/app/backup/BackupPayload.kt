package com.regimen.app.backup

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import org.json.JSONArray
import org.json.JSONObject

data class BackupData(
    val schemaVersion: Int = BackupPayload.CURRENT_SCHEMA_VERSION,
    val exportedAt: Long,
    val medications: List<Medication>,
    val schedules: List<MedSchedule>,
    val logs: List<MedLog>,
    val habits: List<Habit> = emptyList(),
    val habitLogs: List<HabitLog> = emptyList()
)

data class BackupSummary(
    val medicationCount: Int,
    val scheduleCount: Int,
    val logCount: Int,
    val habitCount: Int = 0,
    val habitLogCount: Int = 0
)

object BackupPayload {
    const val CURRENT_SCHEMA_VERSION = 7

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
                        put("createdAt", med.createdAt)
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

            val habitsArray = JSONArray()
            for (habit in data.habits) {
                habitsArray.put(
                    JSONObject().apply {
                        put("id", habit.id)
                        put("name", habit.name)
                        put("type", habit.type.name)
                        if (habit.targetValue != null) {
                            put("targetValue", habit.targetValue)
                        } else {
                            put("targetValue", JSONObject.NULL)
                        }
                        if (habit.unit != null) {
                            put("unit", habit.unit)
                        } else {
                            put("unit", JSONObject.NULL)
                        }
                        put("frequencyType", habit.frequencyType.name)
                        put("frequencyTarget", habit.frequencyTarget)
                        put("healthConnectMetric", habit.healthConnectMetric.name)
                        put("sortOrder", habit.sortOrder)
                        put("isArchived", habit.isArchived)
                        put("createdAt", habit.createdAt)
                        if (habit.reminderTimeMinutes != null) {
                            put("reminderTimeMinutes", habit.reminderTimeMinutes)
                        } else {
                            put("reminderTimeMinutes", JSONObject.NULL)
                        }
                        if (habit.healthConnectSubtype != null) {
                            put("healthConnectSubtype", habit.healthConnectSubtype)
                        } else {
                            put("healthConnectSubtype", JSONObject.NULL)
                        }
                        put("comparisonMode", habit.comparisonMode.name)
                        if (habit.healthConnectSourcePackage != null) {
                            put("healthConnectSourcePackage", habit.healthConnectSourcePackage)
                        } else {
                            put("healthConnectSourcePackage", JSONObject.NULL)
                        }
                    }
                )
            }
            put("habits", habitsArray)

            val habitLogsArray = JSONArray()
            for (habitLog in data.habitLogs) {
                habitLogsArray.put(
                    JSONObject().apply {
                        put("id", habitLog.id)
                        put("habitId", habitLog.habitId)
                        put("dateEpochDay", habitLog.dateEpochDay)
                        put("value", habitLog.value)
                        put("completed", habitLog.completed)
                        put("skipped", habitLog.skipped)
                        put("source", habitLog.source.name)
                        put("updatedAt", habitLog.updatedAt)
                    }
                )
            }
            put("habitLogs", habitLogsArray)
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
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "Unsupported backup schemaVersion: $schemaVersion"
        }

        val exportedAt = root.optLong("exportedAt", 0L)

        val medsArray = root.optJSONArray("medications")
            ?: throw IllegalArgumentException("Backup missing 'medications' array")
        val medications = mutableListOf<Medication>()
        val medIds = HashSet<Long>(medsArray.length())
        val medIdsMissingCreatedAt = HashSet<Long>()

        for (i in 0 until medsArray.length()) {
            val obj = medsArray.getJSONObject(i)
            val id = obj.getLong("id")
            require(id > 0L) { "Medication at index $i has invalid id: $id" }
            require(medIds.add(id)) { "Duplicate medication id: $id" }
            val name = obj.getString("name").trim()
            require(name.isNotEmpty()) { "Medication $id has empty name" }

            val parsedCreatedAt = if (obj.has("createdAt") && !obj.isNull("createdAt")) {
                obj.getLong("createdAt").takeIf { it > 0L }
            } else {
                null
            }
            if (parsedCreatedAt == null) {
                medIdsMissingCreatedAt.add(id)
            }

            medications.add(
                Medication(
                    id = id,
                    name = name,
                    currentDosage = obj.getString("currentDosage"),
                    unit = obj.getString("unit"),
                    isPrn = obj.getBoolean("isPrn"),
                    pillCount = obj.getDouble("pillCount"),
                    refillThreshold = obj.getDouble("refillThreshold"),
                    isActive = obj.getBoolean("isActive"),
                    createdAt = parsedCreatedAt ?: 0L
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

        val habits = mutableListOf<Habit>()
        val habitIds = HashSet<Long>()
        val habitLogs = mutableListOf<HabitLog>()
        val habitLogIds = HashSet<Long>()

        if (schemaVersion >= 2) {
            val habitsArray = root.optJSONArray("habits") ?: JSONArray()
            for (i in 0 until habitsArray.length()) {
                val obj = habitsArray.getJSONObject(i)
                val id = obj.getLong("id")
                require(id > 0L) { "Habit at index $i has invalid id: $id" }
                require(habitIds.add(id)) { "Duplicate habit id: $id" }
                val name = obj.getString("name").trim()
                require(name.isNotEmpty()) { "Habit $id has empty name" }

                val typeName = obj.getString("type")
                val type = try {
                    HabitType.valueOf(typeName)
                } catch (_: IllegalArgumentException) {
                    throw IllegalArgumentException("Habit $id has invalid type: $typeName")
                }

                val freqName = obj.getString("frequencyType")
                val freqType = try {
                    HabitFrequencyType.valueOf(freqName)
                } catch (_: IllegalArgumentException) {
                    throw IllegalArgumentException("Habit $id has invalid frequencyType: $freqName")
                }

                val metricName = obj.getString("healthConnectMetric")
                val metric = try {
                    HealthConnectMetric.valueOf(metricName)
                } catch (_: IllegalArgumentException) {
                    throw IllegalArgumentException(
                        "Habit $id has invalid healthConnectMetric: $metricName"
                    )
                }

                val comparisonMode = if (!obj.has("comparisonMode") || obj.isNull("comparisonMode")) {
                    HabitComparisonMode.AT_LEAST
                } else {
                    val rawMode = obj.getString("comparisonMode").trim()
                    if (rawMode.isEmpty()) {
                        HabitComparisonMode.AT_LEAST
                    } else {
                        try {
                            HabitComparisonMode.valueOf(rawMode)
                        } catch (_: IllegalArgumentException) {
                            throw IllegalArgumentException("Habit $id has invalid comparisonMode: $rawMode")
                        }
                    }
                }

                val healthConnectSubtype = if (!obj.has("healthConnectSubtype") || obj.isNull("healthConnectSubtype")) {
                    null
                } else {
                    obj.getString("healthConnectSubtype").trim().ifEmpty { null }
                }

                val healthConnectSourcePackage = if (
                    metric == HealthConnectMetric.NONE ||
                    !obj.has("healthConnectSourcePackage") ||
                    obj.isNull("healthConnectSourcePackage")
                ) {
                    null
                } else {
                    obj.getString("healthConnectSourcePackage").trim().ifEmpty { null }
                }

                habits.add(
                    Habit(
                        id = id,
                        name = name,
                        type = type,
                        targetValue = if (obj.isNull("targetValue")) null else obj.getDouble("targetValue"),
                        unit = if (obj.isNull("unit")) null else obj.getString("unit"),
                        frequencyType = freqType,
                        frequencyTarget = obj.getInt("frequencyTarget"),
                        healthConnectMetric = metric,
                        sortOrder = obj.getInt("sortOrder"),
                        isArchived = obj.getBoolean("isArchived"),
                        createdAt = obj.getLong("createdAt"),
                        reminderTimeMinutes = if (!obj.has("reminderTimeMinutes") || obj.isNull("reminderTimeMinutes")) {
                            null
                        } else {
                            obj.getInt("reminderTimeMinutes")
                        },
                        healthConnectSubtype = healthConnectSubtype,
                        comparisonMode = comparisonMode,
                        healthConnectSourcePackage = healthConnectSourcePackage
                    )
                )
            }

            val habitLogsArray = root.optJSONArray("habitLogs") ?: JSONArray()
            for (i in 0 until habitLogsArray.length()) {
                val obj = habitLogsArray.getJSONObject(i)
                val id = obj.getLong("id")
                require(id > 0L) { "HabitLog at index $i has invalid id: $id" }
                require(habitLogIds.add(id)) { "Duplicate habitLog id: $id" }

                val habitId = obj.getLong("habitId")
                require(habitId in habitIds) { "HabitLog $id references missing habit $habitId" }

                val sourceName = obj.getString("source")
                val source = try {
                    HabitLogSource.valueOf(sourceName)
                } catch (_: IllegalArgumentException) {
                    throw IllegalArgumentException("HabitLog $id has invalid source: $sourceName")
                }

                habitLogs.add(
                    HabitLog(
                        id = id,
                        habitId = habitId,
                        dateEpochDay = obj.getLong("dateEpochDay"),
                        value = obj.getDouble("value"),
                        completed = obj.getBoolean("completed"),
                        skipped = obj.optBoolean("skipped", false),
                        source = source,
                        updatedAt = obj.getLong("updatedAt")
                    )
                )
            }
        }

        val normalizedMedications = if (medIdsMissingCreatedAt.isEmpty()) {
            medications
        } else {
            val earliestLogByMed = HashMap<Long, Long>()
            for (log in logs) {
                val ts = if (log.scheduleId != null) log.scheduledFor else log.loggedAt
                val existing = earliestLogByMed[log.medId]
                if (existing == null || ts < existing) {
                    earliestLogByMed[log.medId] = ts
                }
            }
            medications.map { med ->
                if (med.id in medIdsMissingCreatedAt) {
                    val backfilled = earliestLogByMed[med.id]
                        ?: exportedAt.takeIf { it > 0L }
                        ?: 0L
                    med.copy(createdAt = backfilled)
                } else {
                    med
                }
            }
        }

        return BackupData(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            medications = normalizedMedications,
            schedules = schedules,
            logs = logs,
            habits = habits,
            habitLogs = habitLogs
        )
    }
}
