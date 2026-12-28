package com.regimen.app.data

import com.regimen.app.data.entity.Habit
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
    fun scheduleNextHabitReminder(habit: Habit) {}
    fun cancelHabitReminder(habitId: Long) {}
    suspend fun onHabitResolvedForToday(habitId: Long, dateEpochDay: Long) {}
    suspend fun syncHabitSlotNotification(
        database: RegimenDatabase,
        dateEpochDay: Long,
        timeMinutes: Int
    ) {}
    suspend fun onMedicationSupplyChanged(
        database: RegimenDatabase,
        crossedLowSupplyMedIds: Set<Long>
    ) {}
}
