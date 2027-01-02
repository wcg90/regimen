package com.regimen.app.data

import androidx.room.withTransaction
import com.regimen.app.alarms.AlarmTimeCalculator
import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1ShotVialUsage
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.ActiveHoursSubtype
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.NutritionSubtype
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.data.model.WorkoutSubtype
import com.regimen.app.domain.Glp1CsvImportPreview
import com.regimen.app.domain.Glp1DosingCalculator
import com.regimen.app.healthconnect.HealthConnectEvaluator
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ShotVialAllocationInput(
    val vialId: Long,
    val amountMg: Double,
    val unitsDrawn: Double? = null
)

data class Glp1CsvImportResult(
    val vialsInserted: Int,
    val shotsInserted: Int,
    val usagesInserted: Int,
    val linkedMedicationId: Long?,
    val createdMedication: Boolean
)

class RegimenRepository(
    private val database: RegimenDatabase,
    private val alarmCoordinator: ScheduleAlarmCoordinator,
    private val onDataChanged: suspend () -> Unit = {}
) {
    private val medicationDao = database.medicationDao()
    private val scheduleDao = database.medScheduleDao()
    private val logDao = database.medLogDao()
    private val habitDao = database.habitDao()
    private val habitLogDao = database.habitLogDao()
    private val glp1Dao = database.glp1Dao()

    fun observeAllMedications(): Flow<List<Medication>> = medicationDao.observeAll()

    fun observeAllSchedules(): Flow<List<MedSchedule>> = scheduleDao.observeAll()

    fun observeLogsInRange(startMillis: Long, endMillis: Long): Flow<List<MedLog>> =
        logDao.observeLogsInRange(startMillis, endMillis)

    fun observeTotalLogCount(): Flow<Int> = logDao.observeAllCount()

    fun observeActiveHabits(): Flow<List<Habit>> = habitDao.observeActive()

    fun observeAllHabits(): Flow<List<Habit>> = habitDao.observeAll()

    fun observeHabitLogsFrom(startEpochDay: Long): Flow<List<HabitLog>> =
        habitLogDao.observeLogsFrom(startEpochDay)

    fun observeHabitLogsForHabit(habitId: Long): Flow<List<HabitLog>> =
        habitLogDao.observeLogsForHabit(habitId)

    fun observeTotalHabitLogCount(): Flow<Int> = habitLogDao.observeAllCount()

    suspend fun saveMedicationWithSchedules(
        medication: Medication,
        schedules: List<MedSchedule>
    ): Long {
        val cleanMed = medication.copy(
            name = medication.name.trim(),
            currentDosage = medication.currentDosage.trim(),
            unit = medication.unit.trim(),
            pillCount = medication.pillCount.coerceAtLeast(0.0),
            refillThreshold = medication.refillThreshold.coerceAtLeast(0.0)
        )

        var savedMedId = cleanMed.id
        val removedScheduleIds = mutableListOf<Long>()
        val activeSchedulesToArm = mutableListOf<MedSchedule>()

        database.withTransaction {
            if (cleanMed.id == 0L) {
                savedMedId = medicationDao.insert(cleanMed)
            } else {
                // Update in place so existing MedLog rows, dosageSnapshots, and createdAt remain intact.
                val existing = medicationDao.getById(cleanMed.id)
                val preservedCreatedAt = if (existing != null && existing.createdAt > 0L) {
                    if (cleanMed.createdAt > 0L) minOf(existing.createdAt, cleanMed.createdAt) else existing.createdAt
                } else {
                    cleanMed.createdAt
                }
                medicationDao.update(cleanMed.copy(createdAt = preservedCreatedAt))
                savedMedId = cleanMed.id
            }

            val existingSchedules = scheduleDao.getByMedId(savedMedId)

            if (cleanMed.isPrn) {
                for (existing in existingSchedules) {
                    removedScheduleIds.add(existing.id)
                    scheduleDao.deleteById(existing.id)
                }
            } else {
                val incomingIds = schedules.mapNotNull { it.id.takeIf { id -> id > 0L } }.toSet()
                for (existing in existingSchedules) {
                    if (existing.id !in incomingIds) {
                        removedScheduleIds.add(existing.id)
                        scheduleDao.deleteById(existing.id)
                    }
                }

                for (incoming in schedules) {
                    val normalized = incoming.copy(
                        medId = savedMedId,
                        timeMinutes = incoming.timeMinutes.coerceIn(0, 23 * 60 + 59),
                        nagIntervalMinutes = incoming.nagIntervalMinutes.coerceAtLeast(0)
                    )
                    val resultingSchedule = if (normalized.id > 0L) {
                        scheduleDao.update(normalized)
                        normalized
                    } else {
                        val newId = scheduleDao.insert(normalized)
                        normalized.copy(id = newId)
                    }
                    if (cleanMed.isActive) {
                        activeSchedulesToArm.add(resultingSchedule)
                    } else {
                        removedScheduleIds.add(resultingSchedule.id)
                    }
                }
            }
        }

        for (id in removedScheduleIds.distinct()) {
            alarmCoordinator.cancelAllForSchedule(id)
        }
        for (schedule in activeSchedulesToArm) {
            alarmCoordinator.scheduleNextPrimaryAlarm(schedule)
        }
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()

        return savedMedId
    }

    suspend fun toggleScheduledDose(
        scheduleId: Long,
        scheduledFor: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
        var shouldCancelNags = false
        var affectedSlot: Triple<Long, TimeBlock, Int>? = null
        val crossedLowSupplyMedIds = mutableSetOf<Long>()

        database.withTransaction {
            val schedule = scheduleDao.getById(scheduleId) ?: return@withTransaction
            val med = medicationDao.getById(schedule.medId) ?: return@withTransaction
            val dateEpochDay = Instant.ofEpochMilli(scheduledFor).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            affectedSlot = Triple(dateEpochDay, schedule.timeBlock, schedule.timeMinutes)
            val existingLogs = logDao.getLogsForScheduleInRange(scheduleId, dayStart, dayEnd)
            val primary = existingLogs.firstOrNull()
            val extras = existingLogs.drop(1)

            when (primary?.status) {
                MedLogStatus.TAKEN -> {
                    val restoredQty = cleanupExtraScheduleLogs(existingLogs)
                    if (restoredQty > 0.0) {
                        val restored = (med.pillCount + restoredQty).coerceAtLeast(0.0)
                        medicationDao.updatePillCount(med.id, restored)
                    }
                }
                MedLogStatus.SKIPPED -> {
                    val extraTakenQty = cleanupExtraScheduleLogs(extras)
                    logDao.update(
                        primary.copy(
                            loggedAt = nowMillis,
                            status = MedLogStatus.TAKEN,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 1.0
                        )
                    )
                    val updatedCount = (med.pillCount + extraTakenQty - 1.0).coerceAtLeast(0.0)
                    medicationDao.updatePillCount(med.id, updatedCount)
                    medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                    if (med.isActive && med.pillCount > med.refillThreshold && updatedCount <= med.refillThreshold) {
                        crossedLowSupplyMedIds.add(med.id)
                    }
                    shouldCancelNags = true
                }
                null -> {
                    logDao.insert(
                        MedLog(
                            medId = med.id,
                            scheduleId = scheduleId,
                            scheduledFor = scheduledFor,
                            loggedAt = nowMillis,
                            status = MedLogStatus.TAKEN,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 1.0
                        )
                    )
                    val updatedCount = (med.pillCount - 1.0).coerceAtLeast(0.0)
                    medicationDao.updatePillCount(med.id, updatedCount)
                    medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                    if (med.isActive && med.pillCount > med.refillThreshold && updatedCount <= med.refillThreshold) {
                        crossedLowSupplyMedIds.add(med.id)
                    }
                    shouldCancelNags = true
                }
            }
        }

        if (shouldCancelNags) {
            alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        }
        affectedSlot?.let { (epochDay, block, minutes) ->
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        alarmCoordinator.onMedicationSupplyChanged(database, crossedLowSupplyMedIds)
        onDataChanged()
    }

    suspend fun markScheduledDoseTaken(
        scheduleId: Long,
        scheduledFor: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
        var changed = false
        var affectedSlot: Triple<Long, TimeBlock, Int>? = null
        val crossedLowSupplyMedIds = mutableSetOf<Long>()

        database.withTransaction {
            val schedule = scheduleDao.getById(scheduleId) ?: return@withTransaction
            val med = medicationDao.getById(schedule.medId) ?: return@withTransaction
            val dateEpochDay = Instant.ofEpochMilli(scheduledFor).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            affectedSlot = Triple(dateEpochDay, schedule.timeBlock, schedule.timeMinutes)
            val existingLogs = logDao.getLogsForScheduleInRange(scheduleId, dayStart, dayEnd)
            val primary = existingLogs.firstOrNull()
            val extras = existingLogs.drop(1)

            if (primary?.status == MedLogStatus.TAKEN) {
                val extraTakenQty = cleanupExtraScheduleLogs(extras)
                if (extraTakenQty > 0.0) {
                    medicationDao.updatePillCount(med.id, (med.pillCount + extraTakenQty).coerceAtLeast(0.0))
                }
                changed = extras.isNotEmpty()
                return@withTransaction
            }

            val extraTakenQty = cleanupExtraScheduleLogs(extras)
            if (primary != null) {
                logDao.update(
                    primary.copy(
                        loggedAt = nowMillis,
                        status = MedLogStatus.TAKEN,
                        dosageSnapshot = med.formattedDosage(),
                        quantityTaken = 1.0
                    )
                )
            } else {
                logDao.insert(
                    MedLog(
                        medId = med.id,
                        scheduleId = scheduleId,
                        scheduledFor = scheduledFor,
                        loggedAt = nowMillis,
                        status = MedLogStatus.TAKEN,
                        dosageSnapshot = med.formattedDosage(),
                        quantityTaken = 1.0
                    )
                )
            }

            val updatedCount = (med.pillCount + extraTakenQty - 1.0).coerceAtLeast(0.0)
            medicationDao.updatePillCount(med.id, updatedCount)
            medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
            if (med.isActive && med.pillCount > med.refillThreshold && updatedCount <= med.refillThreshold) {
                crossedLowSupplyMedIds.add(med.id)
            }
            changed = true
        }

        alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        affectedSlot?.let { (epochDay, block, minutes) ->
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        alarmCoordinator.onMedicationSupplyChanged(database, crossedLowSupplyMedIds)
        if (changed) {
            onDataChanged()
        }
        return changed
    }

    suspend fun markScheduledDoseSkipped(
        scheduleId: Long,
        scheduledFor: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
        var affectedSlot: Triple<Long, TimeBlock, Int>? = null

        database.withTransaction {
            val schedule = scheduleDao.getById(scheduleId) ?: return@withTransaction
            val med = medicationDao.getById(schedule.medId) ?: return@withTransaction
            val dateEpochDay = Instant.ofEpochMilli(scheduledFor).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            affectedSlot = Triple(dateEpochDay, schedule.timeBlock, schedule.timeMinutes)
            val existingLogs = logDao.getLogsForScheduleInRange(scheduleId, dayStart, dayEnd)
            val primary = existingLogs.firstOrNull()
            val extras = existingLogs.drop(1)

            when (primary?.status) {
                MedLogStatus.SKIPPED -> {
                    val extraTakenQty = cleanupExtraScheduleLogs(extras)
                    if (extraTakenQty > 0.0) {
                        medicationDao.updatePillCount(med.id, (med.pillCount + extraTakenQty).coerceAtLeast(0.0))
                    }
                    return@withTransaction
                }
                MedLogStatus.TAKEN -> {
                    val extraTakenQty = cleanupExtraScheduleLogs(extras)
                    val restored = (med.pillCount + primary.quantityTaken + extraTakenQty).coerceAtLeast(0.0)
                    medicationDao.updatePillCount(med.id, restored)
                    logDao.update(
                        primary.copy(
                            loggedAt = nowMillis,
                            status = MedLogStatus.SKIPPED,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 0.0
                        )
                    )
                    medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                }
                null -> {
                    logDao.insert(
                        MedLog(
                            medId = med.id,
                            scheduleId = scheduleId,
                            scheduledFor = scheduledFor,
                            loggedAt = nowMillis,
                            status = MedLogStatus.SKIPPED,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 0.0
                        )
                    )
                    medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                }
            }
        }

        alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        affectedSlot?.let { (epochDay, block, minutes) ->
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()
    }

    suspend fun clearScheduledDoseLog(
        scheduleId: Long,
        scheduledFor: Long
    ) {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
        var affectedSlot: Triple<Long, TimeBlock, Int>? = null

        database.withTransaction {
            val existingLogs = logDao.getLogsForScheduleInRange(scheduleId, dayStart, dayEnd)
            if (existingLogs.isEmpty()) return@withTransaction
            val schedule = scheduleDao.getById(scheduleId)
            if (schedule != null) {
                val dateEpochDay = Instant.ofEpochMilli(scheduledFor).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
                affectedSlot = Triple(dateEpochDay, schedule.timeBlock, schedule.timeMinutes)
            }
            val medId = existingLogs.first().medId
            val med = medicationDao.getById(medId)
            val restoredQty = cleanupExtraScheduleLogs(existingLogs)
            if (restoredQty > 0.0 && med != null) {
                val restored = (med.pillCount + restoredQty).coerceAtLeast(0.0)
                medicationDao.updatePillCount(med.id, restored)
            }
        }
        affectedSlot?.let { (epochDay, block, minutes) ->
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()
    }

    suspend fun takeAllForTimeBlock(
        doses: List<Pair<Long, Long>>,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (doses.isEmpty()) return
        val resolvedScheduleIds = mutableListOf<Long>()
        val affectedSlots = LinkedHashSet<Triple<Long, TimeBlock, Int>>()
        val crossedLowSupplyMedIds = mutableSetOf<Long>()
        val zone = ZoneId.systemDefault()

        database.withTransaction {
            for ((scheduleId, scheduledFor) in doses) {
                val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
                val schedule = scheduleDao.getById(scheduleId) ?: continue
                val med = medicationDao.getById(schedule.medId) ?: continue
                val dateEpochDay = Instant.ofEpochMilli(scheduledFor).atZone(zone).toLocalDate().toEpochDay()
                affectedSlots.add(Triple(dateEpochDay, schedule.timeBlock, schedule.timeMinutes))
                val existingLogs = logDao.getLogsForScheduleInRange(scheduleId, dayStart, dayEnd)
                val primary = existingLogs.firstOrNull()
                val extras = existingLogs.drop(1)

                if (primary?.status == MedLogStatus.TAKEN) {
                    val extraTakenQty = cleanupExtraScheduleLogs(extras)
                    if (extraTakenQty > 0.0) {
                        medicationDao.updatePillCount(med.id, (med.pillCount + extraTakenQty).coerceAtLeast(0.0))
                    }
                    resolvedScheduleIds.add(scheduleId)
                    continue
                }

                val extraTakenQty = cleanupExtraScheduleLogs(extras)
                if (primary != null) {
                    logDao.update(
                        primary.copy(
                            loggedAt = nowMillis,
                            status = MedLogStatus.TAKEN,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 1.0
                        )
                    )
                } else {
                    logDao.insert(
                        MedLog(
                            medId = med.id,
                            scheduleId = scheduleId,
                            scheduledFor = scheduledFor,
                            loggedAt = nowMillis,
                            status = MedLogStatus.TAKEN,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 1.0
                        )
                    )
                }

                val updatedCount = (med.pillCount + extraTakenQty - 1.0).coerceAtLeast(0.0)
                medicationDao.updatePillCount(med.id, updatedCount)
                medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                if (med.isActive && med.pillCount > med.refillThreshold && updatedCount <= med.refillThreshold) {
                    crossedLowSupplyMedIds.add(med.id)
                }
                resolvedScheduleIds.add(scheduleId)
            }
        }

        for (scheduleId in resolvedScheduleIds) {
            alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        }
        for ((epochDay, block, minutes) in affectedSlots) {
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        alarmCoordinator.onMedicationSupplyChanged(database, crossedLowSupplyMedIds)
        onDataChanged()
    }

    suspend fun skipAllForTimeBlock(
        doses: List<Pair<Long, Long>>,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (doses.isEmpty()) return
        val resolvedScheduleIds = mutableListOf<Long>()
        val affectedSlots = LinkedHashSet<Triple<Long, TimeBlock, Int>>()
        val zone = ZoneId.systemDefault()

        database.withTransaction {
            for ((scheduleId, scheduledFor) in doses) {
                val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
                val schedule = scheduleDao.getById(scheduleId) ?: continue
                val med = medicationDao.getById(schedule.medId) ?: continue
                val dateEpochDay = Instant.ofEpochMilli(scheduledFor).atZone(zone).toLocalDate().toEpochDay()
                affectedSlots.add(Triple(dateEpochDay, schedule.timeBlock, schedule.timeMinutes))
                val existingLogs = logDao.getLogsForScheduleInRange(scheduleId, dayStart, dayEnd)
                val primary = existingLogs.firstOrNull()
                val extras = existingLogs.drop(1)

                if (primary?.status == MedLogStatus.TAKEN) {
                    continue
                }

                val extraTakenQty = cleanupExtraScheduleLogs(extras)
                if (extraTakenQty > 0.0) {
                    medicationDao.updatePillCount(med.id, (med.pillCount + extraTakenQty).coerceAtLeast(0.0))
                }
                if (primary == null) {
                    logDao.insert(
                        MedLog(
                            medId = med.id,
                            scheduleId = scheduleId,
                            scheduledFor = scheduledFor,
                            loggedAt = nowMillis,
                            status = MedLogStatus.SKIPPED,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 0.0
                        )
                    )
                    medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                } else if (primary.status != MedLogStatus.SKIPPED) {
                    logDao.update(
                        primary.copy(
                            loggedAt = nowMillis,
                            status = MedLogStatus.SKIPPED,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 0.0
                        )
                    )
                    medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                }
                resolvedScheduleIds.add(scheduleId)
            }
        }

        for (scheduleId in resolvedScheduleIds) {
            alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        }
        for ((epochDay, block, minutes) in affectedSlots) {
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        onDataChanged()
    }

    private suspend fun cleanupExtraScheduleLogs(logs: List<MedLog>): Double {
        var takenQty = 0.0
        for (log in logs) {
            logDao.deleteById(log.id)
            if (log.status == MedLogStatus.TAKEN) {
                takenQty += log.quantityTaken
            }
        }
        return takenQty
    }

    suspend fun logPrnDose(
        medId: Long,
        quantityTaken: Double,
        timestampMillis: Long
    ) {
        val qty = quantityTaken.coerceAtLeast(0.1)
        val crossedLowSupplyMedIds = mutableSetOf<Long>()
        database.withTransaction {
            val med = medicationDao.getById(medId) ?: return@withTransaction
            logDao.insert(
                MedLog(
                    medId = med.id,
                    scheduleId = null,
                    scheduledFor = timestampMillis,
                    loggedAt = timestampMillis,
                    status = MedLogStatus.TAKEN,
                    dosageSnapshot = med.formattedDosage(),
                    quantityTaken = qty
                )
            )
            val updatedCount = (med.pillCount - qty).coerceAtLeast(0.0)
            medicationDao.updatePillCount(med.id, updatedCount)
            medicationDao.updateCreatedAtIfEarlier(med.id, timestampMillis)
            if (med.isActive && med.pillCount > med.refillThreshold && updatedCount <= med.refillThreshold) {
                crossedLowSupplyMedIds.add(med.id)
            }
        }
        alarmCoordinator.onMedicationSupplyChanged(database, crossedLowSupplyMedIds)
        onDataChanged()
    }

    suspend fun deletePrnLog(logId: Long) {
        database.withTransaction {
            val existing = logDao.getById(logId) ?: return@withTransaction
            val med = medicationDao.getById(existing.medId)
            logDao.deleteById(logId)
            if (existing.status == MedLogStatus.TAKEN && med != null) {
                val restored = (med.pillCount + existing.quantityTaken).coerceAtLeast(0.0)
                medicationDao.updatePillCount(med.id, restored)
            }
        }
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()
    }

    suspend fun refillMedication(medId: Long, addedQuantity: Double) {
        if (addedQuantity <= 0.0) return
        database.withTransaction {
            val med = medicationDao.getById(medId) ?: return@withTransaction
            medicationDao.updatePillCount(medId, (med.pillCount + addedQuantity).coerceAtLeast(0.0))
        }
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()
    }

    suspend fun setMedicationActive(medId: Long, isActive: Boolean) {
        var schedules: List<MedSchedule> = emptyList()
        var isPrn = false
        database.withTransaction {
            val med = medicationDao.getById(medId) ?: return@withTransaction
            medicationDao.update(med.copy(isActive = isActive))
            isPrn = med.isPrn
            schedules = scheduleDao.getByMedId(medId)
        }

        if (!isActive || isPrn) {
            schedules.forEach { alarmCoordinator.cancelAllForSchedule(it.id) }
        } else {
            schedules.forEach { alarmCoordinator.scheduleNextPrimaryAlarm(it) }
        }
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()
    }

    suspend fun deleteMedication(medId: Long) {
        val schedules = scheduleDao.getByMedId(medId)
        schedules.forEach { alarmCoordinator.cancelAllForSchedule(it.id) }
        medicationDao.deleteById(medId)
        alarmCoordinator.onMedicationSupplyChanged(database, emptySet())
        onDataChanged()
    }

    suspend fun getHabitById(habitId: Long): Habit? = habitDao.getById(habitId)

    suspend fun saveHabit(habit: Habit): Long {
        val cleanName = habit.name.trim()
        val cleanUnit = habit.unit?.trim()?.takeIf { it.isNotEmpty() }
        val cleanTarget = if (habit.type == HabitType.NUMERIC) {
            (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
        } else {
            habit.targetValue?.takeIf { it > 0.0 }
        }
        val cleanFrequencyTarget = habit.frequencyTarget.coerceIn(1, 7)
        val cleanReminderTime = habit.reminderTimeMinutes?.coerceIn(0, 23 * 60 + 59)
        val cleanSubtype = when (habit.healthConnectMetric) {
            HealthConnectMetric.WORKOUT -> WorkoutSubtype.fromRaw(habit.healthConnectSubtype).name
            HealthConnectMetric.NUTRITION -> NutritionSubtype.fromRaw(habit.healthConnectSubtype).name
            HealthConnectMetric.ACTIVE_HOURS -> ActiveHoursSubtype.fromRaw(habit.healthConnectSubtype).name
            else -> null
        }
        val cleanSourcePackage = if (habit.healthConnectMetric == HealthConnectMetric.NONE) {
            null
        } else {
            HealthConnectEvaluator.normalizeSourcePackage(habit.healthConnectSourcePackage)
        }
        val cleanComparisonMode = if (habit.type == HabitType.NUMERIC) {
            habit.comparisonMode
        } else {
            HabitComparisonMode.AT_LEAST
        }

        var previousReminderTime: Int? = null
        var savedHabit: Habit? = null
        val savedId = database.withTransaction {
            if (habit.id == 0L) {
                val sortOrder = if (habit.sortOrder > 0) habit.sortOrder else habitDao.getNextSortOrder()
                val draft = habit.copy(
                    name = cleanName,
                    targetValue = cleanTarget,
                    unit = cleanUnit,
                    frequencyTarget = cleanFrequencyTarget,
                    sortOrder = sortOrder,
                    reminderTimeMinutes = cleanReminderTime,
                    healthConnectSubtype = cleanSubtype,
                    comparisonMode = cleanComparisonMode,
                    healthConnectSourcePackage = cleanSourcePackage
                )
                val id = habitDao.insert(draft)
                savedHabit = draft.copy(id = id)
                id
            } else {
                previousReminderTime = habitDao.getById(habit.id)?.reminderTimeMinutes
                val updated = habit.copy(
                    name = cleanName,
                    targetValue = cleanTarget,
                    unit = cleanUnit,
                    frequencyTarget = cleanFrequencyTarget,
                    reminderTimeMinutes = cleanReminderTime,
                    healthConnectSubtype = cleanSubtype,
                    comparisonMode = cleanComparisonMode,
                    healthConnectSourcePackage = cleanSourcePackage
                )
                habitDao.update(updated)
                savedHabit = updated
                updated.id
            }
        }
        val todayEpochDay = LocalDate.now().toEpochDay()
        savedHabit?.let { resulting ->
            if (!resulting.isArchived && resulting.reminderTimeMinutes != null) {
                alarmCoordinator.scheduleNextHabitReminder(resulting)
            } else {
                alarmCoordinator.cancelHabitReminder(resulting.id)
            }
            val affectedTimes = listOfNotNull(previousReminderTime, resulting.reminderTimeMinutes).distinct()
            for (minutes in affectedTimes) {
                alarmCoordinator.syncHabitSlotNotification(database, todayEpochDay, minutes)
            }
        }
        onDataChanged()
        return savedId
    }

    suspend fun setHabitArchived(habitId: Long, isArchived: Boolean) {
        var habit: Habit? = null
        database.withTransaction {
            habitDao.setArchived(habitId, isArchived)
            habit = habitDao.getById(habitId)
        }
        if (isArchived) {
            alarmCoordinator.cancelHabitReminder(habitId)
        } else {
            habit?.takeIf { it.reminderTimeMinutes != null }?.let {
                alarmCoordinator.scheduleNextHabitReminder(it)
            }
        }
        habit?.reminderTimeMinutes?.let { minutes ->
            alarmCoordinator.syncHabitSlotNotification(database, LocalDate.now().toEpochDay(), minutes)
        }
        onDataChanged()
    }

    suspend fun deleteHabit(habitId: Long) {
        val existingReminderTime = habitDao.getById(habitId)?.reminderTimeMinutes
        alarmCoordinator.cancelHabitReminder(habitId)
        database.withTransaction {
            habitDao.deleteById(habitId)
        }
        existingReminderTime?.let { minutes ->
            alarmCoordinator.syncHabitSlotNotification(database, LocalDate.now().toEpochDay(), minutes)
        }
        onDataChanged()
    }

    suspend fun toggleYesNoHabit(
        habitId: Long,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        var resolvedToday = false
        var reminderTimeMinutes: Int? = null
        database.withTransaction {
            val habit = habitDao.getById(habitId) ?: return@withTransaction
            reminderTimeMinutes = habit.reminderTimeMinutes
            val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay)
            val nextCompleted = !(existing?.completed ?: false)
            val nextValue = if (nextCompleted) 1.0 else 0.0

            if (existing == null) {
                habitLogDao.insert(
                    HabitLog(
                        habitId = habitId,
                        dateEpochDay = dateEpochDay,
                        value = nextValue,
                        completed = nextCompleted,
                        skipped = false,
                        source = HabitLogSource.MANUAL,
                        updatedAt = nowMillis
                    )
                )
            } else {
                habitLogDao.update(
                    existing.copy(
                        value = nextValue,
                        completed = nextCompleted,
                        skipped = false,
                        source = HabitLogSource.MANUAL,
                        updatedAt = nowMillis
                    )
                )
            }
            resolvedToday = nextCompleted && dateEpochDay == LocalDate.now().toEpochDay()
        }
        if (resolvedToday) {
            alarmCoordinator.onHabitResolvedForToday(habitId, dateEpochDay)
        }
        if (dateEpochDay == LocalDate.now().toEpochDay()) {
            reminderTimeMinutes?.let { minutes ->
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        onDataChanged()
    }

    suspend fun updateNumericHabitValue(
        habitId: Long,
        dateEpochDay: Long,
        newValue: Double,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val safeValue = newValue.coerceAtLeast(0.0)
        var resolvedToday = false
        var reminderTimeMinutes: Int? = null
        database.withTransaction {
            val habit = habitDao.getById(habitId) ?: return@withTransaction
            reminderTimeMinutes = habit.reminderTimeMinutes
            val target = (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
            val isCompleted = habit.comparisonMode.isMet(safeValue, target)
            val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay)

            if (existing == null) {
                habitLogDao.insert(
                    HabitLog(
                        habitId = habitId,
                        dateEpochDay = dateEpochDay,
                        value = safeValue,
                        completed = isCompleted,
                        skipped = false,
                        source = HabitLogSource.MANUAL,
                        updatedAt = nowMillis
                    )
                )
            } else {
                habitLogDao.update(
                    existing.copy(
                        value = safeValue,
                        completed = isCompleted,
                        skipped = false,
                        source = HabitLogSource.MANUAL,
                        updatedAt = nowMillis
                    )
                )
            }
            resolvedToday = isCompleted && dateEpochDay == LocalDate.now().toEpochDay()
        }
        if (resolvedToday) {
            alarmCoordinator.onHabitResolvedForToday(habitId, dateEpochDay)
        }
        if (dateEpochDay == LocalDate.now().toEpochDay()) {
            reminderTimeMinutes?.let { minutes ->
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        onDataChanged()
    }

    suspend fun skipHabitForDate(
        habitId: Long,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        skipHabitsForDate(listOf(habitId), dateEpochDay, nowMillis)
    }

    suspend fun skipHabitsForDate(
        habitIds: List<Long>,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (habitIds.isEmpty()) return
        val affectedTimes = linkedSetOf<Int>()
        val skippedIds = mutableListOf<Long>()
        database.withTransaction {
            for (habitId in habitIds) {
                val habit = habitDao.getById(habitId) ?: continue
                habit.reminderTimeMinutes?.let { affectedTimes.add(it) }
                skippedIds.add(habitId)
                val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay)
                if (existing == null) {
                    habitLogDao.insert(
                        HabitLog(
                            habitId = habitId,
                            dateEpochDay = dateEpochDay,
                            value = 0.0,
                            completed = false,
                            skipped = true,
                            source = HabitLogSource.MANUAL,
                            updatedAt = nowMillis
                        )
                    )
                } else {
                    habitLogDao.update(
                        existing.copy(
                            completed = false,
                            skipped = true,
                            source = HabitLogSource.MANUAL,
                            updatedAt = nowMillis
                        )
                    )
                }
            }
        }
        if (dateEpochDay == LocalDate.now().toEpochDay()) {
            for (habitId in skippedIds) {
                alarmCoordinator.onHabitResolvedForToday(habitId, dateEpochDay)
            }
            for (minutes in affectedTimes) {
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        onDataChanged()
    }

    suspend fun unskipHabitForDate(
        habitId: Long,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        var reminderTimeMinutes: Int? = null
        database.withTransaction {
            val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay) ?: return@withTransaction
            if (existing.skipped) {
                reminderTimeMinutes = habitDao.getById(habitId)?.reminderTimeMinutes
                habitLogDao.update(
                    existing.copy(
                        skipped = false,
                        source = HabitLogSource.MANUAL,
                        updatedAt = nowMillis
                    )
                )
            }
        }
        if (dateEpochDay == LocalDate.now().toEpochDay()) {
            reminderTimeMinutes?.let { minutes ->
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        onDataChanged()
    }

    suspend fun markHabitCompletedForDate(
        habitId: Long,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        markHabitsCompletedForDate(listOf(habitId), dateEpochDay, nowMillis)
    }

    suspend fun markHabitsCompletedForDate(
        habitIds: List<Long>,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (habitIds.isEmpty()) return
        val affectedTimes = linkedSetOf<Int>()
        val completedIds = mutableListOf<Long>()
        database.withTransaction {
            for (habitId in habitIds) {
                val habit = habitDao.getById(habitId) ?: continue
                habit.reminderTimeMinutes?.let { affectedTimes.add(it) }
                completedIds.add(habitId)
                val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay)
                val targetValue = if (habit.type == HabitType.NUMERIC) {
                    (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
                } else {
                    1.0
                }
                val nextValue = if (habit.type == HabitType.NUMERIC) {
                    if (habit.comparisonMode == HabitComparisonMode.AT_MOST) {
                        val existingVal = existing?.value
                        if (existingVal != null && habit.comparisonMode.isMet(existingVal, targetValue)) {
                            existingVal
                        } else {
                            targetValue
                        }
                    } else {
                        maxOf(existing?.value ?: 0.0, targetValue)
                    }
                } else {
                    1.0
                }

                if (existing == null) {
                    habitLogDao.insert(
                        HabitLog(
                            habitId = habitId,
                            dateEpochDay = dateEpochDay,
                            value = nextValue,
                            completed = true,
                            skipped = false,
                            source = HabitLogSource.MANUAL,
                            updatedAt = nowMillis
                        )
                    )
                } else {
                    habitLogDao.update(
                        existing.copy(
                            value = nextValue,
                            completed = true,
                            skipped = false,
                            source = HabitLogSource.MANUAL,
                            updatedAt = nowMillis
                        )
                    )
                }
            }
        }
        if (dateEpochDay == LocalDate.now().toEpochDay()) {
            for (habitId in completedIds) {
                alarmCoordinator.onHabitResolvedForToday(habitId, dateEpochDay)
            }
            for (minutes in affectedTimes) {
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        onDataChanged()
    }

    suspend fun markHabitMissedForDate(
        habitId: Long,
        dateEpochDay: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        var reminderTimeMinutes: Int? = null
        database.withTransaction {
            val habit = habitDao.getById(habitId) ?: return@withTransaction
            reminderTimeMinutes = habit.reminderTimeMinutes
            val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay) ?: return@withTransaction
            if (existing.source == HabitLogSource.MANUAL) {
                habitLogDao.deleteById(existing.id)
            } else {
                habitLogDao.update(
                    existing.copy(
                        value = 0.0,
                        completed = false,
                        skipped = false,
                        source = HabitLogSource.MANUAL,
                        updatedAt = nowMillis
                    )
                )
            }
        }
        if (dateEpochDay == LocalDate.now().toEpochDay()) {
            reminderTimeMinutes?.let { minutes ->
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        onDataChanged()
    }

    suspend fun upsertHealthConnectHabitLog(
        habitId: Long,
        dateEpochDay: Long,
        value: Double,
        completed: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        var reminderTimeMinutes: Int? = null
        val updated = database.withTransaction {
            val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay)
            if (existing?.source == HabitLogSource.MANUAL || existing?.skipped == true) {
                return@withTransaction false
            }
            if (existing != null && existing.value == value && existing.completed == completed) {
                return@withTransaction false
            }
            reminderTimeMinutes = habitDao.getById(habitId)?.reminderTimeMinutes

            if (existing == null) {
                habitLogDao.insert(
                    HabitLog(
                        habitId = habitId,
                        dateEpochDay = dateEpochDay,
                        value = value,
                        completed = completed,
                        source = HabitLogSource.HEALTH_CONNECT,
                        updatedAt = nowMillis
                    )
                )
            } else {
                habitLogDao.update(
                    existing.copy(
                        value = value,
                        completed = completed,
                        source = HabitLogSource.HEALTH_CONNECT,
                        updatedAt = nowMillis
                    )
                )
            }
            true
        }
        if (updated && dateEpochDay == LocalDate.now().toEpochDay()) {
            if (completed) {
                alarmCoordinator.onHabitResolvedForToday(habitId, dateEpochDay)
            }
            reminderTimeMinutes?.let { minutes ->
                alarmCoordinator.syncHabitSlotNotification(database, dateEpochDay, minutes)
            }
        }
        return updated
    }

    suspend fun deleteStaleHealthConnectHabitLog(
        habitId: Long,
        dateEpochDay: Long
    ): Boolean = database.withTransaction {
        val existing = habitLogDao.getByHabitAndDate(habitId, dateEpochDay) ?: return@withTransaction false
        if (!HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(existing)) {
            return@withTransaction false
        }
        habitLogDao.deleteById(existing.id)
        true
    }

    // region GLP-1 Tracking

    fun observeAllGlp1Vials(): Flow<List<Glp1Vial>> = glp1Dao.observeAllVials()

    fun observeAllGlp1Shots(): Flow<List<Glp1Shot>> = glp1Dao.observeAllShots()

    fun observeAllGlp1ShotVialUsages(): Flow<List<Glp1ShotVialUsage>> =
        glp1Dao.observeAllShotVialUsages()

    suspend fun saveGlp1Vial(vial: Glp1Vial): Long {
        val clean = vial.copy(
            vialNumber = vial.vialNumber.trim().ifEmpty { "#1" },
            customCompoundName = vial.customCompoundName?.trim()?.takeIf { it.isNotEmpty() },
            blend = vial.blend?.trim()?.takeIf { it.isNotEmpty() },
            provider = vial.provider?.trim()?.takeIf { it.isNotEmpty() },
            pharmacy = vial.pharmacy?.trim()?.takeIf { it.isNotEmpty() },
            lotNumber = vial.lotNumber?.trim()?.takeIf { it.isNotEmpty() },
            notes = vial.notes?.trim()?.takeIf { it.isNotEmpty() },
            costCurrency = vial.costCurrency.trim().uppercase().ifEmpty { "USD" }
        )
        val savedId = database.withTransaction {
            if (clean.id == 0L) {
                glp1Dao.insertVial(clean)
            } else {
                glp1Dao.updateVial(clean)
                clean.id
            }
        }
        onDataChanged()
        return savedId
    }

    suspend fun setGlp1VialStatus(vialId: Long, status: Glp1VialStatus) {
        database.withTransaction {
            val existing = glp1Dao.getVialById(vialId) ?: return@withTransaction
            val openedDay = if (status == Glp1VialStatus.OPEN && existing.openedEpochDay == null) {
                LocalDate.now().toEpochDay()
            } else {
                existing.openedEpochDay
            }
            glp1Dao.updateVial(existing.copy(status = status, openedEpochDay = openedDay))
        }
        onDataChanged()
    }

    suspend fun deleteGlp1Vial(vialId: Long) {
        database.withTransaction {
            glp1Dao.deleteVialById(vialId)
        }
        onDataChanged()
    }

    /**
     * Saves or updates a GLP-1 shot atomically:
     * - Reverses prior vial usages on edit before applying new allocations.
     * - Never clamps remainingMg at 0 and NEVER auto-marks vials EMPTY (overfill-safe).
     * - Transitions SEALED -> OPEN when drawn from and records openedEpochDay if unset.
     * - Marks vials EMPTY only when explicitly included in [markEmptyVialIds].
     * - Optionally syncs a linked Medication's MedLog so alarms & widgets stay in sync.
     */
    suspend fun saveGlp1Shot(
        shot: Glp1Shot,
        allocations: List<ShotVialAllocationInput>,
        markEmptyVialIds: Set<Long> = emptySet(),
        syncLinkedMedication: Boolean = true,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        var resolvedScheduleIdToCancel: Long? = null
        var affectedSlot: Triple<Long, TimeBlock, Int>? = null
        var savedShotId = shot.id
        val shotDate = Instant.ofEpochMilli(shot.loggedAt).atZone(zoneId).toLocalDate()
        val shotEpochDay = shotDate.toEpochDay()
        val dosageSnapshot = "${Glp1DosingCalculator.formatDoseMg(shot.doseMg)} mg"

        database.withTransaction {
            // Reverse prior vial deductions when editing an existing shot.
            if (shot.id > 0L) {
                val previousUsages = glp1Dao.getUsagesForShot(shot.id)
                for (oldUsage in previousUsages) {
                    val vial = glp1Dao.getVialById(oldUsage.vialId) ?: continue
                    glp1Dao.updateVial(vial.copy(remainingMg = vial.remainingMg + oldUsage.amountMg))
                }
                glp1Dao.deleteUsagesForShot(shot.id)
            }

            val cleanShot = shot.copy(
                customCompoundName = shot.customCompoundName?.trim()?.takeIf { it.isNotEmpty() },
                notes = shot.notes?.trim()?.takeIf { it.isNotEmpty() }
            )

            savedShotId = if (cleanShot.id == 0L) {
                glp1Dao.insertShot(cleanShot)
            } else {
                glp1Dao.updateShot(cleanShot)
                cleanShot.id
            }

            // Apply vial allocations (allow remainingMg to go negative for overfill tracking).
            for (allocation in allocations) {
                if (allocation.amountMg <= 0.0) continue
                val vial = glp1Dao.getVialById(allocation.vialId) ?: continue
                val computedUnits = allocation.unitsDrawn ?: Glp1DosingCalculator.u100Units(
                    doseMg = allocation.amountMg,
                    concentrationMgPerMl = vial.concentrationMgPerMl
                )
                glp1Dao.insertUsage(
                    Glp1ShotVialUsage(
                        shotId = savedShotId,
                        vialId = vial.id,
                        amountMg = allocation.amountMg,
                        unitsDrawn = computedUnits
                    )
                )
                val updatedStatus = when {
                    vial.id in markEmptyVialIds -> Glp1VialStatus.EMPTY
                    vial.status == Glp1VialStatus.SEALED -> Glp1VialStatus.OPEN
                    else -> vial.status
                }
                val updatedOpenedDay = if (vial.openedEpochDay == null && updatedStatus == Glp1VialStatus.OPEN) {
                    shotEpochDay
                } else {
                    vial.openedEpochDay
                }
                glp1Dao.updateVial(
                    vial.copy(
                        remainingMg = Glp1DosingCalculator.roundTo2(vial.remainingMg - allocation.amountMg),
                        status = updatedStatus,
                        openedEpochDay = updatedOpenedDay
                    )
                )
            }

            // Also honor explicit markEmpty requests even if remaining wasn't decremented.
            for (emptyId in markEmptyVialIds) {
                val vial = glp1Dao.getVialById(emptyId) ?: continue
                if (vial.status != Glp1VialStatus.EMPTY) {
                    glp1Dao.updateVial(vial.copy(status = Glp1VialStatus.EMPTY))
                }
            }

            // Sync with linked Regimen Medication & MedLog.
            val linkedMedId = cleanShot.linkedMedicationId
            if (syncLinkedMedication && linkedMedId != null && linkedMedId > 0L) {
                val med = medicationDao.getById(linkedMedId)
                if (med != null) {
                    val existingMedLogId = cleanShot.linkedMedLogId
                    val existingMedLog = existingMedLogId?.let { logDao.getById(it) }
                    if (existingMedLog != null) {
                        logDao.update(
                            existingMedLog.copy(
                                loggedAt = cleanShot.loggedAt,
                                dosageSnapshot = dosageSnapshot,
                                status = MedLogStatus.TAKEN
                            )
                        )
                    } else {
                        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(cleanShot.loggedAt, zoneId)
                        val medSchedules = scheduleDao.getByMedId(med.id)
                            .filter { DaysOfWeekMask.contains(it.daysOfWeekMask, shotDate.dayOfWeek) }
                            .sortedBy { it.timeMinutes }

                        var matchedSchedule: MedSchedule? = null
                        var existingScheduleLog: MedLog? = null
                        for (schedule in medSchedules) {
                            val logsForDay = logDao.getLogsForScheduleInRange(schedule.id, dayStart, dayEnd)
                            val primary = logsForDay.firstOrNull()
                            if (primary?.status != MedLogStatus.TAKEN) {
                                matchedSchedule = schedule
                                existingScheduleLog = primary
                                break
                            }
                        }

                        val newMedLogId = if (matchedSchedule != null) {
                            val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                                date = shotDate,
                                timeMinutes = matchedSchedule.timeMinutes,
                                zoneId = zoneId
                            )
                            val id = if (existingScheduleLog != null) {
                                logDao.update(
                                    existingScheduleLog.copy(
                                        loggedAt = cleanShot.loggedAt,
                                        status = MedLogStatus.TAKEN,
                                        dosageSnapshot = dosageSnapshot,
                                        quantityTaken = 1.0
                                    )
                                )
                                existingScheduleLog.id
                            } else {
                                logDao.insert(
                                    MedLog(
                                        medId = med.id,
                                        scheduleId = matchedSchedule.id,
                                        scheduledFor = scheduledFor,
                                        loggedAt = cleanShot.loggedAt,
                                        status = MedLogStatus.TAKEN,
                                        dosageSnapshot = dosageSnapshot,
                                        quantityTaken = 1.0
                                    )
                                )
                            }
                            medicationDao.updateCreatedAtIfEarlier(med.id, scheduledFor)
                            resolvedScheduleIdToCancel = matchedSchedule.id
                            affectedSlot = Triple(shotEpochDay, matchedSchedule.timeBlock, matchedSchedule.timeMinutes)
                            id
                        } else {
                            val id = logDao.insert(
                                MedLog(
                                    medId = med.id,
                                    scheduleId = null,
                                    scheduledFor = cleanShot.loggedAt,
                                    loggedAt = cleanShot.loggedAt,
                                    status = MedLogStatus.TAKEN,
                                    dosageSnapshot = dosageSnapshot,
                                    quantityTaken = 1.0
                                )
                            )
                            medicationDao.updateCreatedAtIfEarlier(med.id, cleanShot.loggedAt)
                            id
                        }

                        val savedShot = glp1Dao.getShotById(savedShotId)
                        if (savedShot != null) {
                            glp1Dao.updateShot(savedShot.copy(linkedMedLogId = newMedLogId))
                        }
                    }
                }
            }
        }

        if (resolvedScheduleIdToCancel != null) {
            alarmCoordinator.cancelPendingNagsAndSnooze(resolvedScheduleIdToCancel!!)
        }
        affectedSlot?.let { (epochDay, block, minutes) ->
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        onDataChanged()
        return savedShotId
    }

    suspend fun deleteGlp1Shot(
        shotId: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ) {
        var affectedSlot: Triple<Long, TimeBlock, Int>? = null
        database.withTransaction {
            val shot = glp1Dao.getShotById(shotId) ?: return@withTransaction
            val usages = glp1Dao.getUsagesForShot(shotId)
            for (usage in usages) {
                val vial = glp1Dao.getVialById(usage.vialId) ?: continue
                glp1Dao.updateVial(
                    vial.copy(remainingMg = Glp1DosingCalculator.roundTo2(vial.remainingMg + usage.amountMg))
                )
            }
            val linkedMedLogId = shot.linkedMedLogId
            glp1Dao.deleteShotById(shotId)
            if (linkedMedLogId != null) {
                val medLog = logDao.getById(linkedMedLogId)
                if (medLog != null) {
                    val scheduleId = medLog.scheduleId
                    if (scheduleId != null) {
                        val schedule = scheduleDao.getById(scheduleId)
                        if (schedule != null) {
                            val epochDay = Instant.ofEpochMilli(medLog.scheduledFor).atZone(zoneId).toLocalDate().toEpochDay()
                            affectedSlot = Triple(epochDay, schedule.timeBlock, schedule.timeMinutes)
                        }
                    }
                    logDao.deleteById(medLog.id)
                }
            }
        }
        affectedSlot?.let { (epochDay, block, minutes) ->
            alarmCoordinator.syncSlotNotification(database, epochDay, block, minutes)
        }
        onDataChanged()
    }

    suspend fun ensureLinkedGlp1ShotForMedLog(
        medId: Long,
        medLogId: Long,
        dosageSnapshot: String,
        loggedAt: Long,
        defaultCompound: Glp1Compound = Glp1Compound.TIRZEPATIDE
    ): Long? {
        val parsedDose = Regex("""([0-9]+(?:\.[0-9]+)?)""")
            .find(dosageSnapshot)
            ?.value
            ?.toDoubleOrNull()
            ?.takeIf { it > 0.0 }
        val savedId = database.withTransaction {
            val existing = glp1Dao.getShotByLinkedMedLogId(medLogId)
            if (existing != null) return@withTransaction existing.id
            val latestShot = glp1Dao.getAllShots().lastOrNull { it.linkedMedicationId == medId }
            val compound = latestShot?.compound ?: defaultCompound
            val doseMg = parsedDose ?: latestShot?.doseMg ?: return@withTransaction null
            glp1Dao.insertShot(
                Glp1Shot(
                    compound = compound,
                    doseMg = doseMg,
                    loggedAt = loggedAt,
                    site = null,
                    pain = null,
                    notes = null,
                    linkedMedicationId = medId,
                    linkedMedLogId = medLogId
                )
            )
        }
        if (savedId != null) {
            onDataChanged()
        }
        return savedId
    }

    suspend fun importGlp1Csv(
        preview: Glp1CsvImportPreview,
        linkToMedicationId: Long?,
        createWeeklyMedForActiveCompound: Boolean,
        activeCompound: Glp1Compound
    ): Glp1CsvImportResult {
        var resolvedMedId = linkToMedicationId?.takeIf { it > 0L }
        var createdMed = false
        var newScheduleToArm: MedSchedule? = null
        var usagesInserted = 0

        database.withTransaction {
            if (resolvedMedId == null && createWeeklyMedForActiveCompound && preview.newShots.isNotEmpty()) {
                val latestCompoundShot = preview.newShots
                    .filter { it.compound == activeCompound }
                    .maxByOrNull { it.loggedAt }
                    ?: preview.newShots.maxByOrNull { it.loggedAt }
                if (latestCompoundShot != null) {
                    val shotDate = Instant.ofEpochMilli(latestCompoundShot.loggedAt)
                        .atZone(preview.zoneId)
                        .toLocalDate()
                    val shotLocalTime = Instant.ofEpochMilli(latestCompoundShot.loggedAt)
                        .atZone(preview.zoneId)
                        .toLocalTime()
                    val timeMinutes = (shotLocalTime.hour * 60 + shotLocalTime.minute).coerceIn(0, 1439)
                    val block = when {
                        timeMinutes < 12 * 60 -> TimeBlock.MORNING
                        timeMinutes < 17 * 60 -> TimeBlock.AFTERNOON
                        timeMinutes < 21 * 60 -> TimeBlock.EVENING
                        else -> TimeBlock.BEDTIME
                    }
                    val med = Medication(
                        name = latestCompoundShot.compound.displayName,
                        currentDosage = Glp1DosingCalculator.formatDoseMg(latestCompoundShot.doseMg),
                        unit = "mg",
                        isPrn = false,
                        pillCount = 4.0,
                        refillThreshold = 1.0,
                        isActive = true,
                        createdAt = System.currentTimeMillis()
                    )
                    val medId = medicationDao.insert(med)
                    val schedule = MedSchedule(
                        medId = medId,
                        timeBlock = block,
                        timeMinutes = timeMinutes,
                        daysOfWeekMask = DaysOfWeekMask.bitFor(shotDate.dayOfWeek),
                        nagIntervalMinutes = 15
                    )
                    val schedId = scheduleDao.insert(schedule)
                    newScheduleToArm = schedule.copy(id = schedId)
                    resolvedMedId = medId
                    createdMed = true
                }
            }

            // Build lookup of existing + newly inserted vials by normalized vialNumber.
            val vialIdByNumber = mutableMapOf<String, Glp1Vial>()
            for (existing in glp1Dao.getAllVials()) {
                vialIdByNumber[existing.vialNumber.trim().lowercase()] = existing
            }
            for (parsedVial in preview.newVials) {
                val vialEntity = Glp1Vial(
                    vialNumber = parsedVial.vialNumber,
                    supplyType = parsedVial.supplyType,
                    compound = parsedVial.compound,
                    customCompoundName = parsedVial.customCompoundName,
                    blend = parsedVial.blend,
                    concentrationMgPerMl = parsedVial.concentrationMgPerMl,
                    initialMg = parsedVial.initialMg,
                    // Preserve authoritative remainingMg from CSV directly.
                    remainingMg = parsedVial.remainingMg,
                    status = parsedVial.status,
                    receivedEpochDay = parsedVial.receivedEpochDay,
                    openedEpochDay = parsedVial.openedEpochDay,
                    budEpochDay = parsedVial.budEpochDay,
                    provider = parsedVial.provider,
                    pharmacy = parsedVial.pharmacy,
                    lotNumber = parsedVial.lotNumber,
                    costAmount = parsedVial.costAmount,
                    costCurrency = parsedVial.costCurrency,
                    notes = parsedVial.notes
                )
                val id = glp1Dao.insertVial(vialEntity)
                vialIdByNumber[parsedVial.vialNumber.trim().lowercase()] = vialEntity.copy(id = id)
            }

            // Insert shots & link split vials WITHOUT decrementing imported vial remainingMg.
            for (parsedShot in preview.newShots.sortedBy { it.loggedAt }) {
                val shotEntity = Glp1Shot(
                    compound = parsedShot.compound,
                    customCompoundName = parsedShot.customCompoundName,
                    doseMg = parsedShot.doseMg,
                    loggedAt = parsedShot.loggedAt,
                    site = parsedShot.site,
                    pain = parsedShot.pain,
                    notes = parsedShot.notes,
                    linkedMedicationId = if (parsedShot.compound == activeCompound) resolvedMedId else null,
                    linkedMedLogId = null
                )
                val shotId = glp1Dao.insertShot(shotEntity)
                val matchedVials = parsedShot.vialNumbers.mapNotNull { token ->
                    vialIdByNumber[token.trim().lowercase()]
                }
                if (matchedVials.isNotEmpty()) {
                    val shareMg = Glp1DosingCalculator.roundTo2(parsedShot.doseMg / matchedVials.size.toDouble())
                    for (vial in matchedVials) {
                        glp1Dao.insertUsage(
                            Glp1ShotVialUsage(
                                shotId = shotId,
                                vialId = vial.id,
                                amountMg = shareMg,
                                unitsDrawn = Glp1DosingCalculator.u100Units(shareMg, vial.concentrationMgPerMl)
                            )
                        )
                        usagesInserted++
                    }
                }
            }
        }

        newScheduleToArm?.let { alarmCoordinator.scheduleNextPrimaryAlarm(it) }
        onDataChanged()

        return Glp1CsvImportResult(
            vialsInserted = preview.newVials.size,
            shotsInserted = preview.newShots.size,
            usagesInserted = usagesInserted,
            linkedMedicationId = resolvedMedId,
            createdMedication = createdMed
        )
    }

    // endregion
}
