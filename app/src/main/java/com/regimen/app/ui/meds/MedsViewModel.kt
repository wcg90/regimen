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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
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
    private val selectedDateState = MutableStateFlow<LocalDate?>(null)
    private val resumeDateState = MutableStateFlow(LocalDate.now())

    // Re-emits if the local calendar date rolls over while the app stays open or resumes from Doze.
    private val midnightTickFlow = flow {
        while (true) {
            val today = LocalDate.now()
            emit(today)
            val zone = ZoneId.systemDefault()
            val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val waitMillis = (nextMidnight - System.currentTimeMillis() + 500L).coerceAtLeast(1_000L)
            delay(waitMillis)
        }
    }
    private val currentDateFlow = merge(midnightTickFlow, resumeDateState).distinctUntilChanged()

    fun refreshDateIfNeeded() {
        resumeDateState.value = LocalDate.now()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MedsUiState> = currentDateFlow.flatMapLatest { today ->
        val zone = ZoneId.systemDefault()
        val earliestDate = today.minusMonths(12).withDayOfMonth(1)
        val lookbackStartMillis = earliestDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val tomorrowStartMillis = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        combine(
            repository.observeAllMedications(),
            repository.observeAllSchedules(),
            repository.observeLogsInRange(lookbackStartMillis, tomorrowStartMillis),
            exactAlarmPermissionState,
            selectedDateState
        ) { medications, schedules, logs, canScheduleExact, selectedOverride ->
            val activeDate = when {
                selectedOverride == null -> today
                selectedOverride.isAfter(today) -> today
                selectedOverride.isBefore(earliestDate) -> earliestDate
                else -> selectedOverride
            }
            val startMillis = activeDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMillis = activeDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val dateLabel = activeDate.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))

            val medMap = medications.associateBy { it.id }
            val schedulesByMed = schedules.groupBy { it.medId }
            val logsBySchedule = logs
                .filter { it.scheduleId != null && it.scheduledFor >= startMillis && it.scheduledFor < endMillis }
                .sortedBy { it.loggedAt }
                .associateBy { it.scheduleId!! }

            val todayDoses = schedules
                .mapNotNull { schedule ->
                    val med = medMap[schedule.medId] ?: return@mapNotNull null
                    if (!med.isActive || med.isPrn) return@mapNotNull null
                    if (!DaysOfWeekMask.contains(schedule.daysOfWeekMask, activeDate.dayOfWeek)) {
                        return@mapNotNull null
                    }
                    val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                        date = activeDate,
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
            val activeScheduledMeds = medications.filter { it.isActive && !it.isPrn }
            val todayPrnLogs = logs
                .filter { it.scheduleId == null && it.loggedAt >= startMillis && it.loggedAt < endMillis }
                .sortedByDescending { it.loggedAt }
                .mapNotNull { log ->
                    val med = medMap[log.medId] ?: return@mapNotNull null
                    PrnLogItem(
                        log = log,
                        medicationName = med.name,
                        unit = med.unit,
                        isPrnMedication = med.isPrn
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
                selectedDate = activeDate,
                todayDate = today,
                timeBlockGroups = timeBlockGroups,
                prnMedications = prnMeds,
                activeScheduledMedications = activeScheduledMeds,
                todayPrnLogs = todayPrnLogs,
                allMedications = allMedsWithSchedules,
                recentMedLogs = logs,
                totalScheduledToday = todayDoses.size,
                takenScheduledToday = todayDoses.count { it.isTaken },
                skippedScheduledToday = todayDoses.count { it.isSkipped },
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

    fun selectDate(date: LocalDate) {
        val today = LocalDate.now()
        val earliest = today.minusMonths(12).withDayOfMonth(1)
        val clamped = when {
            date.isAfter(today) -> today
            date.isBefore(earliest) -> earliest
            else -> date
        }
        selectedDateState.value = if (clamped == today) null else clamped
    }

    fun stepSelectedDate(deltaDays: Long) {
        selectDate(uiState.value.selectedDate.plusDays(deltaDays))
    }

    fun jumpToToday() {
        selectedDateState.value = null
    }

    fun markScheduleTakenOnDate(schedule: MedSchedule, date: LocalDate) {
        viewModelScope.launch {
            val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                date = date,
                timeMinutes = schedule.timeMinutes,
                zoneId = ZoneId.systemDefault()
            )
            repository.markScheduledDoseTaken(
                scheduleId = schedule.id,
                scheduledFor = scheduledFor
            )
        }
    }

    fun skipScheduleOnDate(schedule: MedSchedule, date: LocalDate) {
        viewModelScope.launch {
            val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                date = date,
                timeMinutes = schedule.timeMinutes,
                zoneId = ZoneId.systemDefault()
            )
            repository.markScheduledDoseSkipped(
                scheduleId = schedule.id,
                scheduledFor = scheduledFor
            )
        }
    }

    fun clearScheduleLogOnDate(schedule: MedSchedule, date: LocalDate) {
        viewModelScope.launch {
            val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                date = date,
                timeMinutes = schedule.timeMinutes,
                zoneId = ZoneId.systemDefault()
            )
            repository.clearScheduledDoseLog(
                scheduleId = schedule.id,
                scheduledFor = scheduledFor
            )
        }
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

    fun clearDoseLogs(doses: List<ScheduledDoseItem>) {
        if (doses.isEmpty()) return
        viewModelScope.launch {
            for (dose in doses) {
                repository.clearScheduledDoseLog(
                    scheduleId = dose.schedule.id,
                    scheduledFor = dose.scheduledFor
                )
            }
        }
    }

    fun markDoseTaken(dose: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.markScheduledDoseTaken(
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
