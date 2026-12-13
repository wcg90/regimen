package com.regimen.app.data

import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.model.TimeBlock

interface ScheduleAlarmCoordinator {
    fun scheduleNextPrimaryAlarm(schedule: MedSchedule)
    fun cancelPendingNagsAndSnooze(scheduleId: Long)
    fun cancelAllForSchedule(scheduleId: Long)
    suspend fun syncSlotNotification(
        database: RegimenDatabase,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    )
}
