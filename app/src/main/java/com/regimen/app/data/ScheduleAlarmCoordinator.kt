package com.regimen.app.data

import com.regimen.app.data.entity.MedSchedule

interface ScheduleAlarmCoordinator {
    fun scheduleNextPrimaryAlarm(schedule: MedSchedule)
    fun cancelPendingNagsAndSnooze(scheduleId: Long)
    fun cancelAllForSchedule(scheduleId: Long)
}
