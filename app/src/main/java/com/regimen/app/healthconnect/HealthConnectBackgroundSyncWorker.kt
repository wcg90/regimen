package com.regimen.app.healthconnect

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.regimen.app.RegimenApplication
import com.regimen.app.alarms.NotificationHelper
import com.regimen.app.alarms.SedentaryNudgePolicy
import com.regimen.app.data.model.ActiveHoursSubtype
import com.regimen.app.data.model.HealthConnectMetric
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt

class HealthConnectBackgroundSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as RegimenApplication).container
        if (!HealthConnectPermissions.isSupported(applicationContext)) {
            return Result.success()
        }
        if (!HealthConnectPermissions.hasBackgroundReadPermission(applicationContext)) {
            return Result.success()
        }
        val activeHcHabits = container.database.habitDao().getActiveHealthConnectHabits()
        if (activeHcHabits.isEmpty()) {
            return Result.success()
        }

        runCatching {
            container.healthConnectSyncManager.syncRecentDays(
                days = 2,
                requireBackgroundPermission = true,
                force = true
            )
        }

        runCatching {
            maybeSendSedentaryNudge(container, activeHcHabits)
        }
        return Result.success()
    }

    private suspend fun maybeSendSedentaryNudge(
        container: com.regimen.app.AppContainer,
        activeHcHabits: List<com.regimen.app.data.entity.Habit>
    ) {
        val settings = container.reminderPreferences.getSettings()
        if (!settings.sedentaryNudgeEnabled) return
        val activeHoursHabit = activeHcHabits.firstOrNull {
            it.healthConnectMetric == HealthConnectMetric.ACTIVE_HOURS
        } ?: return

        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val todayEpochDay = LocalDate.now(zone).toEpochDay()
        val todayLog = container.database.habitLogDao().getByHabitAndDate(activeHoursHabit.id, todayEpochDay)
        val subtype = ActiveHoursSubtype.fromRaw(activeHoursHabit.healthConnectSubtype)
        val sourcePkg = HealthConnectEvaluator.normalizeSourcePackage(activeHoursHabit.healthConnectSourcePackage)
        val activity = container.healthConnectSyncManager.readTodayHourlyActivity(
            sourcePackage = sourcePkg,
            includeWorkouts = subtype.includeWorkouts,
            zone = zone
        ) ?: return
        val (hourlySteps, workoutMask) = activity

        val activeHoursSoFar = (0 until 24).count { h ->
            hourlySteps[h] >= subtype.minStepsPerHour ||
                (subtype.includeWorkouts && (workoutMask and (1 shl h)) != 0)
        }
        val targetHours = (activeHoursHabit.targetValue ?: HealthConnectEvaluator.DEFAULT_ACTIVE_HOURS_TARGET)
            .roundToInt()
            .coerceAtLeast(1)
        val nowMs = System.currentTimeMillis()
        val lastNudgeMs = container.reminderPreferences.getLastSedentaryNudgeEpochMs()

        val decision = SedentaryNudgePolicy.evaluate(
            enabled = settings.sedentaryNudgeEnabled,
            now = now,
            windowStartHour = settings.sedentaryNudgeStartHour,
            windowEndHour = settings.sedentaryNudgeEndHour,
            minInactiveHours = settings.sedentaryNudgeThresholdHours,
            lastNudgeEpochMs = lastNudgeMs,
            nowEpochMs = nowMs,
            habitCompletedToday = todayLog?.completed == true || todayLog?.skipped == true,
            hourlyStepsToday = hourlySteps,
            workoutHourMaskToday = workoutMask,
            minStepsPerHour = subtype.minStepsPerHour,
            includeWorkouts = subtype.includeWorkouts,
            activeHoursSoFar = activeHoursSoFar,
            targetHours = targetHours
        )
        if (decision.shouldNotify) {
            NotificationHelper.showSedentaryNudge(
                context = applicationContext,
                inactiveHours = decision.inactiveHours,
                activeHoursSoFar = decision.activeHoursSoFar,
                targetHours = decision.targetHours
            )
            container.reminderPreferences.setLastSedentaryNudgeEpochMs(nowMs)
        }
    }
}
