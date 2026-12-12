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

    @Test
    fun bloodPressureEvaluationHandlesYesNoAndNumericReadingsCount() {
        val yesNoBp = Habit(
            id = 4L,
            name = "Check Blood Pressure",
            type = HabitType.YES_NO,
            healthConnectMetric = HealthConnectMetric.BLOOD_PRESSURE
        )
        val numericBp = Habit(
            id = 5L,
            name = "BP Readings",
            type = HabitType.NUMERIC,
            targetValue = 2.0,
            unit = "readings",
            healthConnectMetric = HealthConnectMetric.BLOOD_PRESSURE
        )
        val readings = listOf(
            HcBloodPressureSample(date = date, timeMillis = 1_000L),
            HcBloodPressureSample(date = date, timeMillis = 2_000L),
            HcBloodPressureSample(date = date.minusDays(1), timeMillis = 500L)
        )

        val yesNoEval = HealthConnectEvaluator.evaluateForHabit(
            habit = yesNoBp,
            date = date,
            weights = emptyList(),
            steps = emptyList(),
            walks = emptyList(),
            bloodPressures = readings
        )
        assertNotNull(yesNoEval)
        assertEquals(1.0, yesNoEval!!.value, 0.01)
        assertTrue(yesNoEval.completed)

        val numericEval = HealthConnectEvaluator.evaluateForHabit(
            habit = numericBp,
            date = date,
            weights = emptyList(),
            steps = emptyList(),
            walks = emptyList(),
            bloodPressures = readings
        )
        assertNotNull(numericEval)
        assertEquals(2.0, numericEval!!.value, 0.01)
        assertTrue(numericEval.completed)

        val partialEval = HealthConnectEvaluator.evaluateForHabit(
            habit = numericBp,
            date = date.minusDays(1),
            weights = emptyList(),
            steps = emptyList(),
            walks = emptyList(),
            bloodPressures = readings
        )
        assertNotNull(partialEval)
        assertEquals(1.0, partialEval!!.value, 0.01)
        assertFalse(partialEval.completed)

        val emptyEval = HealthConnectEvaluator.evaluateForHabit(
            habit = yesNoBp,
            date = date.minusDays(3),
            weights = emptyList(),
            steps = emptyList(),
            walks = emptyList(),
            bloodPressures = readings
        )
        assertNull(emptyEval)
    }

    @Test
    fun buildDateChunksSplitsRangeIntoContiguous30DayChunks() {
        val chunks30 = HealthConnectEvaluator.buildDateChunks(daysBack = 30, today = date)
        assertEquals(1, chunks30.size)
        assertEquals(date.minusDays(29), chunks30.first().startDate)
        assertEquals(date, chunks30.first().endDate)

        val chunks90 = HealthConnectEvaluator.buildDateChunks(daysBack = 90, today = date)
        assertEquals(3, chunks90.size)
        assertEquals(date.minusDays(89), chunks90.first().startDate)
        assertEquals(date, chunks90.last().endDate)
        for (i in 0 until chunks90.lastIndex) {
            assertEquals(chunks90[i].endDate.plusDays(1), chunks90[i + 1].startDate)
        }

        val chunks365 = HealthConnectEvaluator.buildDateChunks(daysBack = 365, today = date)
        assertEquals(13, chunks365.size)
        assertEquals(date.minusDays(364), chunks365.first().startDate)
        assertEquals(date, chunks365.last().endDate)
        for (chunk in chunks365) {
            val span = chunk.endDate.toEpochDay() - chunk.startDate.toEpochDay() + 1
            assertTrue(span in 1..30)
        }
    }

    @Test
    fun aggregatedDailyStepTotalCorrectsInflatedHealthConnectLogButNeverManualLog() {
        val stepsHabit = Habit(
            id = 6L,
            name = "Daily Steps",
            type = HabitType.NUMERIC,
            targetValue = 8000.0,
            unit = "steps",
            healthConnectMetric = HealthConnectMetric.STEPS
        )
        val deduplicatedEval = HealthConnectEvaluator.evaluateForHabit(
            habit = stepsHabit,
            date = date,
            weights = emptyList(),
            steps = listOf(HcStepsSample(date = date, count = 9450L)),
            walks = emptyList()
        )
        assertNotNull(deduplicatedEval)
        assertEquals(9450.0, deduplicatedEval!!.value, 0.01)
        assertTrue(deduplicatedEval.completed)

        val inflatedHcLog = HabitLog(
            id = 20L,
            habitId = 6L,
            dateEpochDay = date.toEpochDay(),
            value = 68000.0,
            completed = true,
            source = HabitLogSource.HEALTH_CONNECT
        )
        assertTrue(
            HealthConnectEvaluator.shouldApplyHealthConnectUpdate(inflatedHcLog, deduplicatedEval)
        )

        val manualLog = inflatedHcLog.copy(source = HabitLogSource.MANUAL, value = 5000.0, completed = false)
        assertFalse(
            HealthConnectEvaluator.shouldApplyHealthConnectUpdate(manualLog, deduplicatedEval)
        )
    }
}
