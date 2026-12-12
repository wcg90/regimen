package com.regimen.app.ui.meds

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.alarms.AlarmTimeCalculator
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class MedsViewModel(
    private val repository: RegimenRepository,
    private val alarmScheduler: AlarmScheduler
) : ViewModel() {

    private val exactAlarmPermissionState = MutableStateFlow(alarmScheduler.canScheduleExactAlarms())

    // Re-emits if the local calendar date rolls over while the app stays open.
    private val currentDateFlow = flow {
        while (true) {
            val today = LocalDate.now()
            emit(today)
            val zone = ZoneId.systemDefault()
            val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val waitMillis = (nextMidnight - System.currentTimeMillis() + 500L).coerceAtLeast(1_000L)
            delay(waitMillis)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MedsUiState> = currentDateFlow.flatMapLatest { today ->
        val zone = ZoneId.systemDefault()
        val startMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMillis = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val dateLabel = today.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))

        combine(
            repository.observeAllMedications(),
            repository.observeAllSchedules(),
            repository.observeLogsInRange(startMillis, endMillis),
            exactAlarmPermissionState
        ) { medications, schedules, logs, canScheduleExact ->
            val medMap = medications.associateBy { it.id }
            val schedulesByMed = schedules.groupBy { it.medId }
            val logsBySchedule = logs
                .filter { it.scheduleId != null }
                .associateBy { it.scheduleId!! }

            val todayDoses = schedules
                .mapNotNull { schedule ->
                    val med = medMap[schedule.medId] ?: return@mapNotNull null
                    if (!med.isActive || med.isPrn) return@mapNotNull null
                    if (!DaysOfWeekMask.contains(schedule.daysOfWeekMask, today.dayOfWeek)) {
                        return@mapNotNull null
                    }
                    val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                        date = today,
                        timeMinutes = schedule.timeMinutes,
                        zoneId = zone
                    )
                    ScheduledDoseItem(
                        schedule = schedule,
                        medication = med,
                        scheduledFor = scheduledFor,
                        log = logsBySchedule[schedule.id]
                    )
                }

            val timeBlockGroups = todayDoses
                .groupBy { it.schedule.timeBlock }
                .entries
                .map { (block, items) ->
                    TimeBlockGroup(
                        timeBlock = block,
                        doses = items.sortedWith(
                            compareBy<ScheduledDoseItem> { it.isResolved }
                                .thenBy { it.schedule.timeMinutes }
                                .thenBy { it.medication.name.lowercase() }
                        )
                    )
                }
                .sortedWith(
                    compareBy<TimeBlockGroup> { group -> group.doses.all { it.isResolved } }
                        .thenBy { it.timeBlock.sortOrder }
                )

            val prnMeds = medications.filter { it.isActive && it.isPrn }
            val todayPrnLogs = logs
                .filter { it.scheduleId == null }
                .sortedByDescending { it.loggedAt }
                .mapNotNull { log ->
                    val med = medMap[log.medId] ?: return@mapNotNull null
                    PrnLogItem(
                        log = log,
                        medicationName = med.name,
                        unit = med.unit
                    )
                }

            val allMedsWithSchedules = medications.map { med ->
                MedicationWithSchedules(
                    medication = med,
                    schedules = (schedulesByMed[med.id] ?: emptyList())
                        .sortedWith(compareBy({ it.timeBlock.sortOrder }, { it.timeMinutes }))
                )
            }

            MedsUiState(
                dateLabel = dateLabel,
                timeBlockGroups = timeBlockGroups,
                prnMedications = prnMeds,
                todayPrnLogs = todayPrnLogs,
                allMedications = allMedsWithSchedules,
                totalScheduledToday = todayDoses.size,
                takenScheduledToday = todayDoses.count { it.isTaken },
                canScheduleExactAlarms = canScheduleExact
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MedsUiState(
            dateLabel = LocalDate.now()
                .format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())),
            canScheduleExactAlarms = alarmScheduler.canScheduleExactAlarms()
        )
    )

    fun refreshPermissionStatus() {
        exactAlarmPermissionState.value = alarmScheduler.canScheduleExactAlarms()
    }

    fun toggleDose(dose: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.toggleScheduledDose(
                scheduleId = dose.schedule.id,
                scheduledFor = dose.scheduledFor
            )
        }
    }

    fun takeAllInBlock(group: TimeBlockGroup) {
        viewModelScope.launch {
            val targets = group.doses
                .filter { !it.isResolved }
                .map { it.schedule.id to it.scheduledFor }
            repository.takeAllForTimeBlock(targets)
        }
    }

    fun skipDose(dose: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.markScheduledDoseSkipped(
                scheduleId = dose.schedule.id,
                scheduledFor = dose.scheduledFor
            )
        }
    }

    fun clearDoseLog(dose: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.clearScheduledDoseLog(
                scheduleId = dose.schedule.id,
                scheduledFor = dose.scheduledFor
            )
        }
    }

    fun logPrnDose(medId: Long, quantityTaken: Double, timestampMillis: Long) {
        viewModelScope.launch {
            repository.logPrnDose(
                medId = medId,
                quantityTaken = quantityTaken,
                timestampMillis = timestampMillis
            )
        }
    }

    fun deletePrnLog(logId: Long) {
        viewModelScope.launch {
            repository.deletePrnLog(logId)
        }
    }

    fun refillMedication(medId: Long, addedQuantity: Double) {
        viewModelScope.launch {
            repository.refillMedication(medId, addedQuantity)
        }
    }

    fun saveMedicationWithSchedules(medication: Medication, schedules: List<MedSchedule>) {
        viewModelScope.launch {
            repository.saveMedicationWithSchedules(medication, schedules)
        }
    }

    fun setMedicationActive(medId: Long, isActive: Boolean) {
        viewModelScope.launch {
            repository.setMedicationActive(medId, isActive)
        }
    }

    fun deleteMedication(medId: Long) {
        viewModelScope.launch {
            repository.deleteMedication(medId)
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MedsViewModel(
                        repository = container.repository,
                        alarmScheduler = container.alarmScheduler
                    ) as T
                }
            }
    }
}
