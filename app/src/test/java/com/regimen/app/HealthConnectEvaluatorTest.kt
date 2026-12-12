package com.regimen.app.healthconnect

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HealthConnectEvaluatorTest {

    private val date = LocalDate.of(2026, 12, 12)

    @Test
    fun stepsEvaluationSumsDailyRecordsAndUsesDefaultOrCustomTarget() {
        val habit = Habit(
            id = 1L,
            name = "Daily Steps",
            type = HabitType.NUMERIC,
            targetValue = null,
            unit = "steps",
            healthConnectMetric = HealthConnectMetric.STEPS
        )
        val samples = listOf(
            HcStepsSample(date = date, count = 3500L),
            HcStepsSample(date = date, count = 4800L),
            HcStepsSample(date = date.minusDays(1), count = 12000L)
        )

        val eval = HealthConnectEvaluator.evaluateForHabit(
            habit = habit,
            date = date,
            weights = emptyList(),
            steps = samples,
            walks = emptyList()
        )
        assertNotNull(eval)
        assertEquals(8300.0, eval!!.value, 0.01)
        assertTrue(eval.completed)
    }

    @Test
    fun weightEvaluationConvertsGramsToKgOrPoundsUsingLatestSample() {
        val habitLb = Habit(
            id = 2L,
            name = "Weigh In",
            type = HabitType.NUMERIC,
            targetValue = 170.0,
            unit = "lb",
            healthConnectMetric = HealthConnectMetric.WEIGHT
        )
        val weights = listOf(
            HcWeightSample(date = date, timeMillis = 100L, grams = 78_000.0),
            HcWeightSample(date = date, timeMillis = 200L, grams = 77_110.7)
        )

        val eval = HealthConnectEvaluator.evaluateForHabit(
            habit = habitLb,
            date = date,
            weights = weights,
            steps = emptyList(),
            walks = emptyList()
        )
        assertNotNull(eval)
        assertEquals(170.0, eval!!.value, 0.1)
        assertTrue(eval.completed)
    }

    @Test
    fun walkSessionEvaluationHandlesYesNoAndNumericTargets() {
        val numericWalk = Habit(
            id = 3L,
            name = "Walk 30m",
            type = HabitType.NUMERIC,
            targetValue = 30.0,
            unit = "min",
            healthConnectMetric = HealthConnectMetric.WALK_SESSION
        )
        val walks = listOf(
            HcWalkSessionSample(date = date, durationMinutes = 15.0),
            HcWalkSessionSample(date = date, durationMinutes = 20.0)
        )

        val eval = HealthConnectEvaluator.evaluateForHabit(
            habit = numericWalk,
            date = date,
            weights = emptyList(),
            steps = emptyList(),
            walks = walks
        )
        assertNotNull(eval)
        assertEquals(35.0, eval!!.value, 0.01)
        assertTrue(eval.completed)

        val emptyEval = HealthConnectEvaluator.evaluateForHabit(
            habit = numericWalk,
            date = date.minusDays(2),
            weights = emptyList(),
            steps = emptyList(),
            walks = walks
        )
        assertNull(emptyEval)
    }

    @Test
    fun manualLogIsNeverOverwrittenByHealthConnectSync() {
        val evaluation = HcDailyEvaluation(
            habitId = 1L,
            dateEpochDay = date.toEpochDay(),
            value = 9000.0,
            completed = true
        )

        val manualLog = HabitLog(
            id = 10L,
            habitId = 1L,
            dateEpochDay = date.toEpochDay(),
            value = 0.0,
            completed = false,
            source = HabitLogSource.MANUAL
        )
        assertFalse(HealthConnectEvaluator.shouldApplyHealthConnectUpdate(manualLog, evaluation))

        val hcLog = manualLog.copy(source = HabitLogSource.HEALTH_CONNECT)
        assertTrue(HealthConnectEvaluator.shouldApplyHealthConnectUpdate(hcLog, evaluation))
        assertFalse(
            HealthConnectEvaluator.shouldApplyHealthConnectUpdate(
                hcLog.copy(value = 9000.0, completed = true),
                evaluation
            )
        )
    }
}
