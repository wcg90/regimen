package com.regimen.app.data

import androidx.room.withTransaction
import com.regimen.app.alarms.AlarmTimeCalculator
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.MedLogStatus
import kotlinx.coroutines.flow.Flow

class RegimenRepository(
    private val database: RegimenDatabase,
    private val alarmCoordinator: ScheduleAlarmCoordinator
) {
    private val medicationDao = database.medicationDao()
    private val scheduleDao = database.medScheduleDao()
    private val logDao = database.medLogDao()

    fun observeAllMedications(): Flow<List<Medication>> = medicationDao.observeAll()

    fun observeAllSchedules(): Flow<List<MedSchedule>> = scheduleDao.observeAll()

    fun observeLogsInRange(startMillis: Long, endMillis: Long): Flow<List<MedLog>> =
        logDao.observeLogsInRange(startMillis, endMillis)

    fun observeTotalLogCount(): Flow<Int> = logDao.observeAllCount()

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
                // Update in place so existing MedLog rows & dosageSnapshots remain untouched.
                medicationDao.update(cleanMed)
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

        return savedMedId
    }

    suspend fun toggleScheduledDose(
        scheduleId: Long,
        scheduledFor: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
        var shouldCancelNags = false

        database.withTransaction {
            val schedule = scheduleDao.getById(scheduleId) ?: return@withTransaction
            val med = medicationDao.getById(schedule.medId) ?: return@withTransaction
            val existing = logDao.getLogForScheduleInRange(scheduleId, dayStart, dayEnd)

            when (existing?.status) {
                MedLogStatus.TAKEN -> {
                    logDao.deleteById(existing.id)
                    val restored = (med.pillCount + existing.quantityTaken).coerceAtLeast(0.0)
                    medicationDao.updatePillCount(med.id, restored)
                }
                MedLogStatus.SKIPPED -> {
                    logDao.update(
                        existing.copy(
                            loggedAt = nowMillis,
                            status = MedLogStatus.TAKEN,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 1.0
                        )
                    )
                    val updatedCount = (med.pillCount - 1.0).coerceAtLeast(0.0)
                    medicationDao.updatePillCount(med.id, updatedCount)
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
                    shouldCancelNags = true
                }
            }
        }

        if (shouldCancelNags) {
            alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        }
    }

    suspend fun markScheduledDoseTaken(
        scheduleId: Long,
        scheduledFor: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
        var changed = false

        database.withTransaction {
            val schedule = scheduleDao.getById(scheduleId) ?: return@withTransaction
            val med = medicationDao.getById(schedule.medId) ?: return@withTransaction
            val existing = logDao.getLogForScheduleInRange(scheduleId, dayStart, dayEnd)

            if (existing?.status == MedLogStatus.TAKEN) {
                return@withTransaction
            }

            if (existing != null) {
                logDao.update(
                    existing.copy(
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

            val updatedCount = (med.pillCount - 1.0).coerceAtLeast(0.0)
            medicationDao.updatePillCount(med.id, updatedCount)
            changed = true
        }

        alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        return changed
    }

    suspend fun markScheduledDoseSkipped(
        scheduleId: Long,
        scheduledFor: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)

        database.withTransaction {
            val schedule = scheduleDao.getById(scheduleId) ?: return@withTransaction
            val med = medicationDao.getById(schedule.medId) ?: return@withTransaction
            val existing = logDao.getLogForScheduleInRange(scheduleId, dayStart, dayEnd)

            when (existing?.status) {
                MedLogStatus.SKIPPED -> return@withTransaction
                MedLogStatus.TAKEN -> {
                    val restored = (med.pillCount + existing.quantityTaken).coerceAtLeast(0.0)
                    medicationDao.updatePillCount(med.id, restored)
                    logDao.update(
                        existing.copy(
                            loggedAt = nowMillis,
                            status = MedLogStatus.SKIPPED,
                            dosageSnapshot = med.formattedDosage(),
                            quantityTaken = 0.0
                        )
                    )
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
                }
            }
        }

        alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
    }

    suspend fun clearScheduledDoseLog(
        scheduleId: Long,
        scheduledFor: Long
    ) {
        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)

        database.withTransaction {
            val existing = logDao.getLogForScheduleInRange(scheduleId, dayStart, dayEnd)
                ?: return@withTransaction
            val med = medicationDao.getById(existing.medId)
            logDao.deleteById(existing.id)
            if (existing.status == MedLogStatus.TAKEN && med != null) {
                val restored = (med.pillCount + existing.quantityTaken).coerceAtLeast(0.0)
                medicationDao.updatePillCount(med.id, restored)
            }
        }
    }

    suspend fun takeAllForTimeBlock(
        doses: List<Pair<Long, Long>>,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (doses.isEmpty()) return
        val resolvedScheduleIds = mutableListOf<Long>()

        database.withTransaction {
            for ((scheduleId, scheduledFor) in doses) {
                val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor)
                val schedule = scheduleDao.getById(scheduleId) ?: continue
                val med = medicationDao.getById(schedule.medId) ?: continue
                val existing = logDao.getLogForScheduleInRange(scheduleId, dayStart, dayEnd)

                if (existing?.status == MedLogStatus.TAKEN) {
                    resolvedScheduleIds.add(scheduleId)
                    continue
                }

                if (existing != null) {
                    logDao.update(
                        existing.copy(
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

                val updatedCount = (med.pillCount - 1.0).coerceAtLeast(0.0)
                medicationDao.updatePillCount(med.id, updatedCount)
                resolvedScheduleIds.add(scheduleId)
            }
        }

        for (scheduleId in resolvedScheduleIds) {
            alarmCoordinator.cancelPendingNagsAndSnooze(scheduleId)
        }
    }

    suspend fun logPrnDose(
        medId: Long,
        quantityTaken: Double,
        timestampMillis: Long
    ) {
        val qty = quantityTaken.coerceAtLeast(0.1)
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
        }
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
    }

    suspend fun refillMedication(medId: Long, addedQuantity: Double) {
        if (addedQuantity <= 0.0) return
        database.withTransaction {
            val med = medicationDao.getById(medId) ?: return@withTransaction
            medicationDao.updatePillCount(medId, (med.pillCount + addedQuantity).coerceAtLeast(0.0))
        }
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
    }

    suspend fun deleteMedication(medId: Long) {
        val schedules = scheduleDao.getByMedId(medId)
        schedules.forEach { alarmCoordinator.cancelAllForSchedule(it.id) }
        medicationDao.deleteById(medId)
    }
}
