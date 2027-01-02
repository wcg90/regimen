package com.regimen.app.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.regimen.app.RegimenApplication
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val nowMillis = System.currentTimeMillis()
        val scheduleId = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULE_ID, -1L)
        val habitId = intent.getLongExtra(AlarmConstants.EXTRA_HABIT_ID, -1L)
        val timeBlockName = intent.getStringExtra(AlarmConstants.EXTRA_TIME_BLOCK)
        val timeMinutes = intent.getIntExtra(AlarmConstants.EXTRA_TIME_MINUTES, -1)
        val epochDayExtra = intent.getLongExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, Long.MIN_VALUE)
        val scheduledFor = intent.getLongExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, nowMillis)
        val nagCount = intent.getIntExtra(AlarmConstants.EXTRA_NAG_COUNT, 0)

        val isHabitAction = action in setOf(
            AlarmConstants.ACTION_HABIT_NOTIFICATION_DONE,
            AlarmConstants.ACTION_HABIT_NOTIFICATION_SKIP,
            AlarmConstants.ACTION_HABIT_NOTIFICATION_SNOOZE
        )
        if (isHabitAction) {
            if (habitId <= 0L && (timeBlockName == null || timeMinutes < 0)) return
        } else if (scheduleId <= 0L && (timeBlockName == null || timeMinutes < 0)) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as RegimenApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val container = app.container
                val db = container.database
                val zone = ZoneId.systemDefault()

                var slotBlock = timeBlockName?.let {
                    runCatching { TimeBlock.valueOf(it) }.getOrNull()
                }
                var slotMinutes = timeMinutes
                val date = if (epochDayExtra != Long.MIN_VALUE) {
                    LocalDate.ofEpochDay(epochDayExtra)
                } else {
                    Instant.ofEpochMilli(scheduledFor).atZone(zone).toLocalDate()
                }

                if ((slotBlock == null || slotMinutes < 0) && scheduleId > 0L) {
                    val schedule = db.medScheduleDao().getById(scheduleId)
                    if (schedule != null) {
                        slotBlock = schedule.timeBlock
                        slotMinutes = schedule.timeMinutes
                    }
                }

                when (action) {
                    AlarmConstants.ACTION_HABIT_NOTIFICATION_DONE -> {
                        val dateEpochDay = if (epochDayExtra != Long.MIN_VALUE) {
                            epochDayExtra
                        } else {
                            Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()
                        }
                        if (habitId > 0L) {
                            container.repository.markHabitCompletedForDate(
                                habitId = habitId,
                                dateEpochDay = dateEpochDay,
                                nowMillis = nowMillis
                            )
                            container.alarmScheduler.onHabitResolvedForToday(habitId, dateEpochDay)
                            if (slotBlock != null && slotMinutes >= 0) {
                                container.alarmScheduler.syncHabitSlotNotification(
                                    database = db,
                                    dateEpochDay = dateEpochDay,
                                    timeMinutes = slotMinutes
                                )
                            }
                            RegimenWidgetUpdater.refreshAll(context)
                        } else if (slotBlock != null && slotMinutes >= 0) {
                            val pending = resolvePendingHabitsForSlot(
                                db = db,
                                settings = container.reminderPreferences.getSettings(),
                                dateEpochDay = dateEpochDay,
                                slotBlock = slotBlock,
                                slotMinutes = slotMinutes
                            )
                            val yesNoIds = pending
                                .filter { it.habit.type == HabitType.YES_NO }
                                .map { it.habit.id }
                            if (yesNoIds.isNotEmpty()) {
                                container.repository.markHabitsCompletedForDate(
                                    habitIds = yesNoIds,
                                    dateEpochDay = dateEpochDay,
                                    nowMillis = nowMillis
                                )
                            }
                            container.alarmScheduler.syncHabitSlotNotification(
                                database = db,
                                dateEpochDay = dateEpochDay,
                                timeMinutes = slotMinutes
                            )
                            RegimenWidgetUpdater.refreshAll(context)
                        }
                    }

                    AlarmConstants.ACTION_HABIT_NOTIFICATION_SKIP -> {
                        val dateEpochDay = if (epochDayExtra != Long.MIN_VALUE) {
                            epochDayExtra
                        } else {
                            Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()
                        }
                        if (habitId > 0L) {
                            container.repository.skipHabitForDate(
                                habitId = habitId,
                                dateEpochDay = dateEpochDay,
                                nowMillis = nowMillis
                            )
                            container.alarmScheduler.onHabitResolvedForToday(habitId, dateEpochDay)
                            if (slotBlock != null && slotMinutes >= 0) {
                                container.alarmScheduler.syncHabitSlotNotification(
                                    database = db,
                                    dateEpochDay = dateEpochDay,
                                    timeMinutes = slotMinutes
                                )
                            }
                            RegimenWidgetUpdater.refreshAll(context)
                        } else if (slotBlock != null && slotMinutes >= 0) {
                            val pendingIds = resolvePendingHabitsForSlot(
                                db = db,
                                settings = container.reminderPreferences.getSettings(),
                                dateEpochDay = dateEpochDay,
                                slotBlock = slotBlock,
                                slotMinutes = slotMinutes
                            ).map { it.habit.id }
                            if (pendingIds.isNotEmpty()) {
                                container.repository.skipHabitsForDate(
                                    habitIds = pendingIds,
                                    dateEpochDay = dateEpochDay,
                                    nowMillis = nowMillis
                                )
                            }
                            container.alarmScheduler.cancelHabitSlotSnoozeAndNotification(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            container.reminderPreferences.clearHabitSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            RegimenWidgetUpdater.refreshAll(context)
                        }
                    }

                    AlarmConstants.ACTION_HABIT_NOTIFICATION_SNOOZE -> {
                        val dateEpochDay = if (epochDayExtra != Long.MIN_VALUE) {
                            epochDayExtra
                        } else {
                            Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().toEpochDay()
                        }
                        if (slotBlock != null && slotMinutes >= 0) {
                            val currentSnoozeCount = container.reminderPreferences.getHabitSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            if (!SlotSnoozePolicy.canSnooze(currentSnoozeCount)) {
                                container.alarmScheduler.cancelHabitSlotSnoozeAndNotification(
                                    dateEpochDay = dateEpochDay,
                                    timeBlock = slotBlock,
                                    timeMinutes = slotMinutes
                                )
                                return@launch
                            }
                            val nextSnoozeCount = container.reminderPreferences.incrementHabitSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            val snoozeMinutes = container.reminderPreferences.getSettings().snoozeMinutes
                            container.alarmScheduler.cancelHabitSlotSnoozeAndNotification(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            container.alarmScheduler.scheduleHabitSlotSnoozeAlarm(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes,
                                triggerAtMillis = nowMillis + (snoozeMinutes * 60_000L),
                                snoozeCount = nextSnoozeCount
                            )
                        } else if (habitId > 0L) {
                            val currentSnoozeCount = container.reminderPreferences.getHabitSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                habitId = habitId
                            )
                            if (!SlotSnoozePolicy.canSnooze(currentSnoozeCount)) {
                                container.alarmScheduler.cancelHabitSnoozeAndNotification(habitId)
                                return@launch
                            }
                            val nextSnoozeCount = container.reminderPreferences.incrementHabitSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                habitId = habitId
                            )
                            val snoozeMinutes = container.reminderPreferences.getSettings().snoozeMinutes
                            container.alarmScheduler.cancelHabitSnoozeAndNotification(habitId)
                            container.alarmScheduler.scheduleHabitSnoozeAlarm(
                                habitId = habitId,
                                dateEpochDay = dateEpochDay,
                                triggerAtMillis = nowMillis + (snoozeMinutes * 60_000L),
                                snoozeCount = nextSnoozeCount
                            )
                        }
                    }

                    AlarmConstants.ACTION_NOTIFICATION_TAKEN -> {
                        val glp1Settings = container.glp1Preferences.getSettings()
                        val linkedMedId = glp1Settings.linkedMedicationId
                        if (slotBlock != null && slotMinutes >= 0) {
                            val dateEpochDay = date.toEpochDay()
                            val targets = resolveSlotTargets(
                                db = db,
                                date = date,
                                slotBlock = slotBlock,
                                slotMinutes = slotMinutes,
                                scheduleId = scheduleId,
                                scheduledFor = scheduledFor,
                                zone = zone
                            )

                            if (targets.isNotEmpty()) {
                                container.repository.takeAllForTimeBlock(targets, nowMillis)
                                if (linkedMedId != null) {
                                    val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor, zone)
                                    for ((targetScheduleId, _) in targets) {
                                        val sched = db.medScheduleDao().getById(targetScheduleId) ?: continue
                                        if (sched.medId == linkedMedId) {
                                            val medLog = db.medLogDao().getLogForScheduleInRange(
                                                scheduleId = targetScheduleId,
                                                startMillis = dayStart,
                                                endMillis = dayEnd
                                            )
                                            if (medLog != null) {
                                                container.repository.ensureLinkedGlp1ShotForMedLog(
                                                    medId = linkedMedId,
                                                    medLogId = medLog.id,
                                                    dosageSnapshot = medLog.dosageSnapshot,
                                                    loggedAt = medLog.loggedAt,
                                                    defaultCompound = glp1Settings.activeCompound
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            container.alarmScheduler.cancelSlotNagsAndSnooze(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            container.reminderPreferences.clearSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            RegimenWidgetUpdater.refreshAll(context)
                        } else if (scheduleId > 0L) {
                            val changed = container.repository.markScheduledDoseTaken(
                                scheduleId = scheduleId,
                                scheduledFor = scheduledFor,
                                nowMillis = nowMillis
                            )
                            if (changed) {
                                if (linkedMedId != null) {
                                    val sched = db.medScheduleDao().getById(scheduleId)
                                    if (sched?.medId == linkedMedId) {
                                        val (dayStart, dayEnd) = AlarmTimeCalculator.dayRangeMillis(scheduledFor, zone)
                                        val medLog = db.medLogDao().getLogForScheduleInRange(
                                            scheduleId = scheduleId,
                                            startMillis = dayStart,
                                            endMillis = dayEnd
                                        )
                                        if (medLog != null) {
                                            container.repository.ensureLinkedGlp1ShotForMedLog(
                                                medId = linkedMedId,
                                                medLogId = medLog.id,
                                                dosageSnapshot = medLog.dosageSnapshot,
                                                loggedAt = medLog.loggedAt,
                                                defaultCompound = glp1Settings.activeCompound
                                            )
                                        }
                                    }
                                }
                                RegimenWidgetUpdater.refreshAll(context)
                            }
                        }
                    }

                    AlarmConstants.ACTION_NOTIFICATION_SKIP_BLOCK -> {
                        if (slotBlock != null && slotMinutes >= 0) {
                            val dateEpochDay = date.toEpochDay()
                            val targets = resolveSlotTargets(
                                db = db,
                                date = date,
                                slotBlock = slotBlock,
                                slotMinutes = slotMinutes,
                                scheduleId = scheduleId,
                                scheduledFor = scheduledFor,
                                zone = zone
                            )

                            if (targets.isNotEmpty()) {
                                container.repository.skipAllForTimeBlock(targets, nowMillis)
                            }
                            container.alarmScheduler.cancelSlotNagsAndSnooze(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            container.reminderPreferences.clearSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            RegimenWidgetUpdater.refreshAll(context)
                        } else if (scheduleId > 0L) {
                            container.repository.markScheduledDoseSkipped(
                                scheduleId = scheduleId,
                                scheduledFor = scheduledFor,
                                nowMillis = nowMillis
                            )
                            RegimenWidgetUpdater.refreshAll(context)
                        }
                    }

                    AlarmConstants.ACTION_NOTIFICATION_SNOOZE -> {
                        val snoozeMinutes = container.reminderPreferences.getSettings().snoozeMinutes
                        val triggerAtMillis = nowMillis + (snoozeMinutes * 60_000L)

                        if (slotBlock != null && slotMinutes >= 0) {
                            val dateEpochDay = date.toEpochDay()
                            val currentSnoozeCount = container.reminderPreferences.getSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            if (!SlotSnoozePolicy.canSnooze(currentSnoozeCount)) {
                                container.alarmScheduler.cancelSlotNagsAndSnooze(
                                    dateEpochDay = dateEpochDay,
                                    timeBlock = slotBlock,
                                    timeMinutes = slotMinutes
                                )
                                return@launch
                            }
                            val nextSnoozeCount = container.reminderPreferences.incrementSlotSnoozeCount(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            container.alarmScheduler.cancelSlotNagsAndSnooze(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes
                            )
                            container.alarmScheduler.scheduleSlotSnoozeAlarm(
                                dateEpochDay = dateEpochDay,
                                timeBlock = slotBlock,
                                timeMinutes = slotMinutes,
                                scheduledFor = scheduledFor,
                                nagCount = nagCount,
                                triggerAtMillis = triggerAtMillis,
                                snoozeCount = nextSnoozeCount
                            )
                        } else if (scheduleId > 0L) {
                            container.alarmScheduler.cancelPendingNagsAndSnooze(scheduleId)
                            val resolvedMedId = db.medScheduleDao().getById(scheduleId)?.medId ?: -1L
                            if (resolvedMedId > 0L) {
                                container.alarmScheduler.scheduleSnoozeAlarm(
                                    scheduleId = scheduleId,
                                    medId = resolvedMedId,
                                    scheduledFor = scheduledFor,
                                    nagCount = nagCount,
                                    triggerAtMillis = triggerAtMillis
                                )
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun resolvePendingHabitsForSlot(
        db: com.regimen.app.data.RegimenDatabase,
        settings: ReminderSettings,
        dateEpochDay: Long,
        slotBlock: TimeBlock,
        slotMinutes: Int
    ): List<PendingHabitReminder> {
        val targetDate = LocalDate.ofEpochDay(dateEpochDay)
        val weekStart = targetDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)
        val allHabits = db.habitDao().getAll()
        val weekLogs = db.habitLogDao().getLogsInRange(
            startEpochDay = weekStart.toEpochDay(),
            endEpochDay = weekEnd.toEpochDay()
        )
        return HabitReminderHelper.findPendingHabitsForSlot(
            habits = allHabits,
            weekLogs = weekLogs,
            date = targetDate,
            timeBlock = slotBlock,
            timeMinutes = slotMinutes,
            reminderSettings = settings
        )
    }

    private suspend fun resolveSlotTargets(
        db: com.regimen.app.data.RegimenDatabase,
        date: LocalDate,
        slotBlock: TimeBlock,
        slotMinutes: Int,
        scheduleId: Long,
        scheduledFor: Long,
        zone: ZoneId
    ): List<Pair<Long, Long>> {
        val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val medications = db.medicationDao().getAll()
        val schedules = db.medScheduleDao().getActiveSchedules()
        val dayLogs = db.medLogDao().getLogsInRange(dayStart, dayEnd)
        val pending = GroupedReminderResolver.findPendingSchedulesForSlot(
            medications = medications,
            schedules = schedules,
            dayLogs = dayLogs,
            date = date,
            timeBlock = slotBlock,
            timeMinutes = slotMinutes
        )
        val slotScheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
            date = date,
            timeMinutes = slotMinutes,
            zoneId = zone
        )
        return when {
            pending.isNotEmpty() -> pending.map { it.id to slotScheduledFor }
            scheduleId > 0L -> listOf(scheduleId to scheduledFor)
            else -> emptyList()
        }
    }
}
