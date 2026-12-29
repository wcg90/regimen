package com.regimen.app.ui.meds

import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import java.time.LocalDate

data class ScheduledDoseItem(
    val schedule: MedSchedule,
    val medication: Medication,
    val scheduledFor: Long,
    val log: MedLog?
) {
    val isTaken: Boolean get() = log?.status == MedLogStatus.TAKEN
    val isSkipped: Boolean get() = log?.status == MedLogStatus.SKIPPED
    val isResolved: Boolean get() = log != null
}

data class TimeBlockGroup(
    val timeBlock: TimeBlock,
    val doses: List<ScheduledDoseItem>
) {
    val takenCount: Int get() = doses.count { it.isTaken }
    val pendingCount: Int get() = doses.count { !it.isResolved }
}

data class PrnLogItem(
    val log: MedLog,
    val medicationName: String,
    val unit: String,
    val isPrnMedication: Boolean = true
)

data class MedicationWithSchedules(
    val medication: Medication,
    val schedules: List<MedSchedule>
)

data class MedsUiState(
    val dateLabel: String = "",
    val selectedDate: LocalDate = LocalDate.now(),
    val todayDate: LocalDate = LocalDate.now(),
    val timeBlockGroups: List<TimeBlockGroup> = emptyList(),
    val prnMedications: List<Medication> = emptyList(),
    val activeScheduledMedications: List<Medication> = emptyList(),
    val todayPrnLogs: List<PrnLogItem> = emptyList(),
    val allMedications: List<MedicationWithSchedules> = emptyList(),
    val recentMedLogs: List<MedLog> = emptyList(),
    val totalScheduledToday: Int = 0,
    val takenScheduledToday: Int = 0,
    val skippedScheduledToday: Int = 0,
    val canScheduleExactAlarms: Boolean = true
) {
    val isViewingToday: Boolean get() = selectedDate == todayDate
    val hasAnyActiveMedication: Boolean
        get() = prnMedications.isNotEmpty() || activeScheduledMedications.isNotEmpty()
}
