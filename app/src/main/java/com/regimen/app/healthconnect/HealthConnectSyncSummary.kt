package com.regimen.app.healthconnect

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HealthConnectMetric
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

enum class HabitSyncIssueKind {
    MISSING_PERMISSION,
    UNSUPPORTED_METRIC,
    SYNC_ERROR
}

data class HabitSyncIssue(
    val habitId: Long,
    val habitName: String,
    val metric: HealthConnectMetric,
    val kind: HabitSyncIssueKind,
    val message: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class SyncResult(
    val succeededHabitIds: Set<Long> = emptySet(),
    val skippedHabitIds: Set<Long> = emptySet(),
    val errors: Map<Long, HabitSyncIssue> = emptyMap(),
    val logsSynced: Int = 0,
    val logsRemoved: Int = 0
) {
    val succeededCount: Int get() = succeededHabitIds.size
    val skippedCount: Int get() = skippedHabitIds.size
    val errorCount: Int get() = errors.size
    val hasIssues: Boolean get() = errors.isNotEmpty()
}

data class HabitSyncBatchOutcome(
    val summary: SyncResult,
    val updatedHabitIds: Set<Long>,
    val earliestSyncedDateByHabit: Map<Long, LocalDate>
)

object HealthConnectSyncCoordinator {

    private const val MAX_ERROR_DETAIL_LENGTH = 80

    suspend fun evaluateHabitsIsolated(
        habits: List<Habit>,
        startDate: LocalDate,
        endDate: LocalDate,
        hasPermission: (HealthConnectMetric) -> Boolean,
        isMetricSupported: (HealthConnectMetric) -> Boolean,
        metricErrors: Map<HealthConnectMetric, Throwable>,
        evaluateDay: (Habit, Long) -> HcDailyEvaluation?,
        applyEvaluation: suspend (HcDailyEvaluation) -> Boolean,
        removeStaleLog: (suspend (habitId: Long, dateEpochDay: Long) -> Boolean)? = null,
        classifyError: (HealthConnectMetric, Throwable) -> Pair<HabitSyncIssueKind, String> = ::defaultClassifyError,
        nowMillis: Long = System.currentTimeMillis()
    ): HabitSyncBatchOutcome {
        val succeededHabitIds = mutableSetOf<Long>()
        val skippedHabitIds = mutableSetOf<Long>()
        val errors = mutableMapOf<Long, HabitSyncIssue>()
        val updatedHabitIds = mutableSetOf<Long>()
        val earliestDateByHabit = mutableMapOf<Long, LocalDate>()
        var syncedCount = 0
        var removedCount = 0

        for (habit in habits) {
            val metric = habit.healthConnectMetric
            if (!isMetricSupported(metric) || !hasPermission(metric)) {
                skippedHabitIds.add(habit.id)
                continue
            }

            val readError = metricErrors[metric]
            if (readError != null) {
                val (kind, message) = classifyError(metric, readError)
                errors[habit.id] = HabitSyncIssue(
                    habitId = habit.id,
                    habitName = habit.name,
                    metric = metric,
                    kind = kind,
                    message = message,
                    timestampMillis = nowMillis
                )
                continue
            }

            var habitLogsSynced = 0
            var habitLogsRemoved = 0
            var habitEarliest: LocalDate? = null

            val evalResult = runCatching {
                var cursor = startDate
                while (!cursor.isAfter(endDate)) {
                    val epochDay = cursor.toEpochDay()
                    val evaluation = evaluateDay(habit, epochDay)
                    if (evaluation != null) {
                        if (applyEvaluation(evaluation)) {
                            habitLogsSynced++
                            if (habitEarliest == null || cursor.isBefore(habitEarliest)) {
                                habitEarliest = cursor
                            }
                        }
                    } else if (removeStaleLog != null && removeStaleLog(habit.id, epochDay)) {
                        habitLogsRemoved++
                    }
                    cursor = cursor.plusDays(1)
                }
            }

            evalResult.fold(
                onSuccess = {
                    succeededHabitIds.add(habit.id)
                    if (habitLogsSynced > 0 || habitLogsRemoved > 0) {
                        syncedCount += habitLogsSynced
                        removedCount += habitLogsRemoved
                        updatedHabitIds.add(habit.id)
                        habitEarliest?.let { earliestDateByHabit[habit.id] = it }
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    val (kind, message) = classifyError(metric, error)
                    errors[habit.id] = HabitSyncIssue(
                        habitId = habit.id,
                        habitName = habit.name,
                        metric = metric,
                        kind = kind,
                        message = message,
                        timestampMillis = nowMillis
                    )
                }
            )
        }

        return HabitSyncBatchOutcome(
            summary = SyncResult(
                succeededHabitIds = succeededHabitIds,
                skippedHabitIds = skippedHabitIds,
                errors = errors,
                logsSynced = syncedCount,
                logsRemoved = removedCount
            ),
            updatedHabitIds = updatedHabitIds,
            earliestSyncedDateByHabit = earliestDateByHabit
        )
    }

    fun defaultClassifyError(
        metric: HealthConnectMetric,
        throwable: Throwable
    ): Pair<HabitSyncIssueKind, String> = when (throwable) {
        is SecurityException -> {
            HabitSyncIssueKind.MISSING_PERMISSION to "Permission missing for ${metric.displayName}"
        }
        is LinkageError -> {
            HabitSyncIssueKind.UNSUPPORTED_METRIC to "${metric.displayName} is not supported on this device"
        }
        else -> {
            val detail = throwable.message
                ?.replace('\n', ' ')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { raw ->
                    if (raw.length > MAX_ERROR_DETAIL_LENGTH) {
                        raw.take(MAX_ERROR_DETAIL_LENGTH - 1) + "…"
                    } else {
                        raw
                    }
                }
            val message = if (detail != null) {
                "Sync failed: $detail"
            } else {
                "Sync failed for ${metric.displayName}"
            }
            HabitSyncIssueKind.SYNC_ERROR to message
        }
    }

    fun resolveEffectiveHabitIssue(
        habit: Habit,
        isHealthConnectSupported: Boolean,
        isMindfulnessSupported: Boolean,
        hasPermissionForMetric: (HealthConnectMetric) -> Boolean,
        lastSyncErrors: Map<Long, HabitSyncIssue>
    ): HabitSyncIssue? {
        val metric = habit.healthConnectMetric
        if (metric == HealthConnectMetric.NONE || !isHealthConnectSupported) {
            return null
        }
        if (metric == HealthConnectMetric.MINDFULNESS && !isMindfulnessSupported) {
            return HabitSyncIssue(
                habitId = habit.id,
                habitName = habit.name,
                metric = metric,
                kind = HabitSyncIssueKind.UNSUPPORTED_METRIC,
                message = "${metric.displayName} requires Android 15+ / SDK extension 15+"
            )
        }
        if (!hasPermissionForMetric(metric)) {
            return HabitSyncIssue(
                habitId = habit.id,
                habitName = habit.name,
                metric = metric,
                kind = HabitSyncIssueKind.MISSING_PERMISSION,
                message = "Permission missing for ${metric.displayName}"
            )
        }
        return lastSyncErrors[habit.id]
    }
}
