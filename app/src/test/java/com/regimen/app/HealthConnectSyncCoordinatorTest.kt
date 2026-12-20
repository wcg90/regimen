package com.regimen.app.healthconnect

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HealthConnectSyncCoordinatorTest {

    private val day = LocalDate.of(2026, 12, 20)

    @Test
    fun metricReadFailureOnNutritionDoesNotInterruptStepsOrBloodPressure() = runBlocking {
        val nutrition = Habit(1L, "Protein", HabitType.NUMERIC, 100.0, "g", healthConnectMetric = HealthConnectMetric.NUTRITION)
        val steps = Habit(2L, "Steps", HabitType.NUMERIC, 8000.0, "steps", healthConnectMetric = HealthConnectMetric.STEPS)
        val bp = Habit(3L, "BP", HabitType.YES_NO, healthConnectMetric = HealthConnectMetric.BLOOD_PRESSURE)

        val appliedHabitIds = mutableListOf<Long>()
        val outcome = HealthConnectSyncCoordinator.evaluateHabitsIsolated(
            habits = listOf(nutrition, steps, bp),
            startDate = day,
            endDate = day,
            hasPermission = { true },
            isMetricSupported = { true },
            metricErrors = mapOf(HealthConnectMetric.NUTRITION to IllegalStateException("Nutrition API timeout")),
            evaluateDay = { habit, epochDay ->
                HcDailyEvaluation(habit.id, epochDay, value = 1.0, completed = true)
            },
            applyEvaluation = { eval ->
                appliedHabitIds.add(eval.habitId)
                true
            },
            nowMillis = 1234L
        )

        assertEquals(setOf(2L, 3L), outcome.summary.succeededHabitIds)
        assertTrue(outcome.summary.skippedHabitIds.isEmpty())
        assertEquals(setOf(1L), outcome.summary.errors.keys)
        assertEquals(2, outcome.summary.logsSynced)
        assertEquals(HabitSyncIssueKind.SYNC_ERROR, outcome.summary.errors[1L]?.kind)
        assertTrue(outcome.summary.errors[1L]?.message?.contains("Nutrition API timeout") == true)
        assertEquals(listOf(2L, 3L), appliedHabitIds)
    }

    @Test
    fun exceptionDuringHabitEvaluationOrApplyIsIsolatedPerHabit() = runBlocking {
        val failingEval = Habit(1L, "Sleep", HabitType.NUMERIC, 7.5, "hrs", healthConnectMetric = HealthConnectMetric.SLEEP)
        val failingApply = Habit(2L, "Hydration", HabitType.NUMERIC, 64.0, "oz", healthConnectMetric = HealthConnectMetric.HYDRATION)
        val healthy = Habit(3L, "Steps", HabitType.NUMERIC, 8000.0, "steps", healthConnectMetric = HealthConnectMetric.STEPS)

        val outcome = HealthConnectSyncCoordinator.evaluateHabitsIsolated(
            habits = listOf(failingEval, failingApply, healthy),
            startDate = day,
            endDate = day,
            hasPermission = { true },
            isMetricSupported = { true },
            metricErrors = emptyMap(),
            evaluateDay = { habit, epochDay ->
                if (habit.id == 1L) throw RuntimeException("Bad sleep record")
                HcDailyEvaluation(habit.id, epochDay, value = 1.0, completed = true)
            },
            applyEvaluation = { eval ->
                if (eval.habitId == 2L) throw SecurityException("Revoked mid-sync")
                true
            },
            nowMillis = 5678L
        )

        assertEquals(setOf(3L), outcome.summary.succeededHabitIds)
        assertEquals(setOf(1L, 2L), outcome.summary.errors.keys)
        assertEquals(HabitSyncIssueKind.SYNC_ERROR, outcome.summary.errors[1L]?.kind)
        assertEquals(HabitSyncIssueKind.MISSING_PERMISSION, outcome.summary.errors[2L]?.kind)
        assertEquals(1, outcome.summary.logsSynced)
        assertEquals(setOf(3L), outcome.updatedHabitIds)
    }

    @Test
    fun unpermittedAndUnsupportedMetricsAreSkippedWithoutBlockingPermittedHabits() = runBlocking {
        val mindfulness = Habit(1L, "Meditate", HabitType.YES_NO, healthConnectMetric = HealthConnectMetric.MINDFULNESS)
        val nutrition = Habit(2L, "Calories", HabitType.NUMERIC, 2000.0, "kcal", healthConnectMetric = HealthConnectMetric.NUTRITION)
        val steps = Habit(3L, "Steps", HabitType.NUMERIC, 8000.0, "steps", healthConnectMetric = HealthConnectMetric.STEPS)

        val outcome = HealthConnectSyncCoordinator.evaluateHabitsIsolated(
            habits = listOf(mindfulness, nutrition, steps),
            startDate = day,
            endDate = day,
            hasPermission = { it != HealthConnectMetric.NUTRITION },
            isMetricSupported = { it != HealthConnectMetric.MINDFULNESS },
            metricErrors = emptyMap(),
            evaluateDay = { habit, epochDay ->
                HcDailyEvaluation(habit.id, epochDay, value = 9000.0, completed = true)
            },
            applyEvaluation = { true }
        )

        assertEquals(setOf(3L), outcome.summary.succeededHabitIds)
        assertEquals(setOf(1L, 2L), outcome.summary.skippedHabitIds)
        assertTrue(outcome.summary.errors.isEmpty())
        assertEquals(1, outcome.summary.logsSynced)
    }

    @Test(expected = CancellationException::class)
    fun cancellationExceptionIsPropagatedNotSwallowed() = runBlocking {
        val steps = Habit(1L, "Steps", HabitType.NUMERIC, 8000.0, "steps", healthConnectMetric = HealthConnectMetric.STEPS)
        HealthConnectSyncCoordinator.evaluateHabitsIsolated(
            habits = listOf(steps),
            startDate = day,
            endDate = day,
            hasPermission = { true },
            isMetricSupported = { true },
            metricErrors = emptyMap(),
            evaluateDay = { _, _ -> throw CancellationException("Cancelled") },
            applyEvaluation = { true }
        )
        Unit
    }

    @Test
    fun resolveEffectiveHabitIssuePrioritizesLiveStatusAndFallsBackToLastError() {
        val manualHabit = Habit(1L, "Read", HabitType.YES_NO, healthConnectMetric = HealthConnectMetric.NONE)
        val mindfulnessHabit = Habit(2L, "Meditate", HabitType.YES_NO, healthConnectMetric = HealthConnectMetric.MINDFULNESS)
        val stepsHabit = Habit(3L, "Steps", HabitType.NUMERIC, 8000.0, "steps", healthConnectMetric = HealthConnectMetric.STEPS)

        val cachedError = HabitSyncIssue(
            habitId = 3L,
            habitName = "Steps",
            metric = HealthConnectMetric.STEPS,
            kind = HabitSyncIssueKind.SYNC_ERROR,
            message = "Transient failure"
        )
        val cachedErrors = mapOf(3L to cachedError)

        assertNull(
            HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
                habit = manualHabit,
                isHealthConnectSupported = true,
                isMindfulnessSupported = true,
                hasPermissionForMetric = { false },
                lastSyncErrors = cachedErrors
            )
        )

        val unsupported = HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
            habit = mindfulnessHabit,
            isHealthConnectSupported = true,
            isMindfulnessSupported = false,
            hasPermissionForMetric = { true },
            lastSyncErrors = emptyMap()
        )
        assertEquals(HabitSyncIssueKind.UNSUPPORTED_METRIC, unsupported?.kind)

        val missingPerm = HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
            habit = stepsHabit,
            isHealthConnectSupported = true,
            isMindfulnessSupported = true,
            hasPermissionForMetric = { false },
            lastSyncErrors = cachedErrors
        )
        assertEquals(HabitSyncIssueKind.MISSING_PERMISSION, missingPerm?.kind)

        val fallbackError = HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
            habit = stepsHabit,
            isHealthConnectSupported = true,
            isMindfulnessSupported = true,
            hasPermissionForMetric = { true },
            lastSyncErrors = cachedErrors
        )
        assertNotNull(fallbackError)
        assertEquals(cachedError, fallbackError)

        assertNull(
            HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
                habit = stepsHabit,
                isHealthConnectSupported = true,
                isMindfulnessSupported = true,
                hasPermissionForMetric = { true },
                lastSyncErrors = emptyMap()
            )
        )
    }
}
