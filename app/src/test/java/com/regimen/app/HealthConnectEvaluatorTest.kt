package com.regimen.app.healthconnect

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.NutritionSubtype
import com.regimen.app.data.model.WorkoutSubtype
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

        val skippedHcLog = inflatedHcLog.copy(skipped = true)
        assertFalse(
            HealthConnectEvaluator.shouldApplyHealthConnectUpdate(skippedHcLog, deduplicatedEval)
        )
    }

    @Test
    fun comparisonModeAtLeastAndAtMostNeverCompletesOnZero() {
        assertFalse(HabitComparisonMode.AT_MOST.isMet(0.0, 2200.0))
        assertTrue(HabitComparisonMode.AT_MOST.isMet(1850.0, 2200.0))
        assertTrue(HabitComparisonMode.AT_MOST.isMet(2200.0, 2200.0))
        assertFalse(HabitComparisonMode.AT_MOST.isMet(2201.0, 2200.0))
        assertTrue(HabitComparisonMode.AT_LEAST.isMet(100.0, 100.0))
        assertFalse(HabitComparisonMode.AT_LEAST.isMet(99.9, 100.0))

        val calorieCapHabit = Habit(
            id = 10L,
            name = "Calorie Budget",
            type = HabitType.NUMERIC,
            targetValue = 2200.0,
            unit = "kcal",
            healthConnectMetric = HealthConnectMetric.NUTRITION,
            healthConnectSubtype = NutritionSubtype.CALORIES_KCAL.name,
            comparisonMode = HabitComparisonMode.AT_MOST
        )
        val epochDay = date.toEpochDay()

        val zeroEval = HealthConnectEvaluator.evaluate(
            habit = calorieCapHabit,
            dateEpochDay = epochDay,
            data = HealthConnectDailyData(
                nutritionTotalsByDate = mapOf(epochDay to DailyNutritionTotals(caloriesKcal = 0.0))
            )
        )
        assertNull(zeroEval)

        val underEval = HealthConnectEvaluator.evaluate(
            habit = calorieCapHabit,
            dateEpochDay = epochDay,
            data = HealthConnectDailyData(
                nutritionTotalsByDate = mapOf(epochDay to DailyNutritionTotals(caloriesKcal = 1850.0))
            )
        )
        assertNotNull(underEval)
        assertEquals(1850.0, underEval!!.value, 0.01)
        assertTrue(underEval.completed)

        val overEval = HealthConnectEvaluator.evaluate(
            habit = calorieCapHabit,
            dateEpochDay = epochDay,
            data = HealthConnectDailyData(
                nutritionTotalsByDate = mapOf(epochDay to DailyNutritionTotals(caloriesKcal = 2450.0))
            )
        )
        assertNotNull(overEval)
        assertEquals(2450.0, overEval!!.value, 0.01)
        assertFalse(overEval.completed)
    }

    @Test
    fun workoutSubtypeFilteringAndLegacyWalkSessionEquivalence() {
        val epochDay = date.toEpochDay()
        val data = HealthConnectDailyData(
            exerciseSessionsByDate = mapOf(
                epochDay to listOf(
                    ExerciseSessionSample(subtypes = setOf(WorkoutSubtype.YOGA), durationMinutes = 30.0),
                    ExerciseSessionSample(subtypes = setOf(WorkoutSubtype.RUNNING), durationMinutes = 25.0),
                    ExerciseSessionSample(subtypes = setOf(WorkoutSubtype.WALKING), durationMinutes = 20.0)
                )
            )
        )

        val yogaHabit = Habit(
            id = 11L,
            name = "Yoga",
            type = HabitType.NUMERIC,
            targetValue = 20.0,
            unit = "min",
            healthConnectMetric = HealthConnectMetric.WORKOUT,
            healthConnectSubtype = WorkoutSubtype.YOGA.name
        )
        val yogaEval = HealthConnectEvaluator.evaluate(yogaHabit, epochDay, data)
        assertNotNull(yogaEval)
        assertEquals(30.0, yogaEval!!.value, 0.01)
        assertTrue(yogaEval.completed)

        val anyWorkoutHabit = Habit(
            id = 12L,
            name = "Move",
            type = HabitType.NUMERIC,
            targetValue = 60.0,
            unit = "min",
            healthConnectMetric = HealthConnectMetric.WORKOUT,
            healthConnectSubtype = WorkoutSubtype.ANY.name
        )
        val anyEval = HealthConnectEvaluator.evaluate(anyWorkoutHabit, epochDay, data)
        assertNotNull(anyEval)
        assertEquals(75.0, anyEval!!.value, 0.01)
        assertTrue(anyEval.completed)

        val swimHabit = yogaHabit.copy(id = 13L, healthConnectSubtype = WorkoutSubtype.SWIMMING.name)
        assertNull(HealthConnectEvaluator.evaluate(swimHabit, epochDay, data))

        val walkWorkoutHabit = Habit(
            id = 14L,
            name = "Walk Workout",
            type = HabitType.NUMERIC,
            targetValue = 15.0,
            unit = "min",
            healthConnectMetric = HealthConnectMetric.WORKOUT,
            healthConnectSubtype = WorkoutSubtype.WALKING.name
        )
        val legacyWalkHabit = walkWorkoutHabit.copy(
            id = 15L,
            healthConnectMetric = HealthConnectMetric.WALK_SESSION,
            healthConnectSubtype = null
        )
        val walkEval = HealthConnectEvaluator.evaluate(walkWorkoutHabit, epochDay, data)!!
        val legacyEval = HealthConnectEvaluator.evaluate(legacyWalkHabit, epochDay, data)!!
        assertEquals(walkEval.value, legacyEval.value, 0.01)
        assertEquals(walkEval.completed, legacyEval.completed)
        assertEquals(20.0, legacyEval.value, 0.01)
        assertTrue(legacyEval.completed)
    }

    @Test
    fun mindfulnessSleepAndRemainingGenericMetricsEvaluateCorrectly() {
        val merged = HealthConnectEvaluator.mergedDurationMillis(
            listOf(0L to 100L, 50L to 150L, 200L to 250L)
        )
        assertEquals(200L, merged)

        val epochDay = date.toEpochDay()
        val data = HealthConnectDailyData(
            mindfulnessMinutesByDate = mapOf(epochDay to 12.5),
            sleepHoursByDate = mapOf(epochDay to 7.75),
            nutritionLogCountByDate = mapOf(epochDay to 3),
            nutritionTotalsByDate = mapOf(epochDay to DailyNutritionTotals(proteinGrams = 115.0)),
            hydrationOzByDate = mapOf(epochDay to 72.0),
            distanceMilesByDate = mapOf(epochDay to 3.45),
            activeCaloriesKcalByDate = mapOf(epochDay to 450.0),
            floorsClimbedByDate = mapOf(epochDay to 12.0),
            bodyFatPercentByDate = mapOf(epochDay to 18.4),
            restingHeartRateBpmByDate = mapOf(epochDay to 58.0),
            bloodGlucoseByDate = mapOf(epochDay to DailyBloodGlucose(readingCount = 2, latestMgDl = 95.0))
        )

        val meditationYesNo = Habit(
            id = 20L,
            name = "Meditate",
            type = HabitType.YES_NO,
            healthConnectMetric = HealthConnectMetric.MINDFULNESS
        )
        val meditationEval = HealthConnectEvaluator.evaluate(meditationYesNo, epochDay, data)!!
        assertEquals(1.0, meditationEval.value, 0.01)
        assertTrue(meditationEval.completed)

        val meditationNumeric = Habit(
            id = 21L,
            name = "Meditate 10m",
            type = HabitType.NUMERIC,
            targetValue = 10.0,
            unit = "min",
            healthConnectMetric = HealthConnectMetric.MINDFULNESS
        )
        val medNumEval = HealthConnectEvaluator.evaluate(meditationNumeric, epochDay, data)!!
        assertEquals(12.5, medNumEval.value, 0.01)
        assertTrue(medNumEval.completed)

        val sleepHabit = Habit(
            id = 22L,
            name = "Sleep",
            type = HabitType.NUMERIC,
            targetValue = 7.5,
            unit = "hrs",
            healthConnectMetric = HealthConnectMetric.SLEEP
        )
        val sleepEval = HealthConnectEvaluator.evaluate(sleepHabit, epochDay, data)!!
        assertEquals(7.75, sleepEval.value, 0.01)
        assertTrue(sleepEval.completed)

        val proteinHabit = Habit(
            id = 23L,
            name = "Protein",
            type = HabitType.NUMERIC,
            targetValue = 100.0,
            unit = "g",
            healthConnectMetric = HealthConnectMetric.NUTRITION,
            healthConnectSubtype = NutritionSubtype.PROTEIN_G.name
        )
        assertTrue(HealthConnectEvaluator.evaluate(proteinHabit, epochDay, data)!!.completed)

        val foodYesNo = Habit(
            id = 24L,
            name = "Log Food",
            type = HabitType.YES_NO,
            healthConnectMetric = HealthConnectMetric.NUTRITION,
            healthConnectSubtype = NutritionSubtype.ANY_LOG.name
        )
        assertTrue(HealthConnectEvaluator.evaluate(foodYesNo, epochDay, data)!!.completed)

        val hydrationHabit = Habit(
            id = 25L,
            name = "Water",
            type = HabitType.NUMERIC,
            targetValue = 64.0,
            unit = "oz",
            healthConnectMetric = HealthConnectMetric.HYDRATION
        )
        assertTrue(HealthConnectEvaluator.evaluate(hydrationHabit, epochDay, data)!!.completed)

        val distanceHabit = Habit(
            id = 26L,
            name = "Distance",
            type = HabitType.NUMERIC,
            targetValue = 3.0,
            unit = "mi",
            healthConnectMetric = HealthConnectMetric.DISTANCE
        )
        assertTrue(HealthConnectEvaluator.evaluate(distanceHabit, epochDay, data)!!.completed)

        val caloriesHabit = Habit(
            id = 27L,
            name = "Active Burn",
            type = HabitType.NUMERIC,
            targetValue = 400.0,
            unit = "kcal",
            healthConnectMetric = HealthConnectMetric.ACTIVE_CALORIES
        )
        assertTrue(HealthConnectEvaluator.evaluate(caloriesHabit, epochDay, data)!!.completed)

        val floorsHabit = Habit(
            id = 28L,
            name = "Floors",
            type = HabitType.NUMERIC,
            targetValue = 10.0,
            unit = "floors",
            healthConnectMetric = HealthConnectMetric.FLOORS_CLIMBED
        )
        assertTrue(HealthConnectEvaluator.evaluate(floorsHabit, epochDay, data)!!.completed)

        val bodyFatHabit = Habit(
            id = 29L,
            name = "Body Fat",
            type = HabitType.NUMERIC,
            targetValue = 20.0,
            unit = "%",
            healthConnectMetric = HealthConnectMetric.BODY_FAT,
            comparisonMode = HabitComparisonMode.AT_MOST
        )
        assertTrue(HealthConnectEvaluator.evaluate(bodyFatHabit, epochDay, data)!!.completed)

        val rhrHabit = Habit(
            id = 30L,
            name = "Resting HR",
            type = HabitType.NUMERIC,
            targetValue = 60.0,
            unit = "bpm",
            healthConnectMetric = HealthConnectMetric.RESTING_HEART_RATE,
            comparisonMode = HabitComparisonMode.AT_MOST
        )
        assertTrue(HealthConnectEvaluator.evaluate(rhrHabit, epochDay, data)!!.completed)

        val glucoseHabit = Habit(
            id = 31L,
            name = "Blood Glucose",
            type = HabitType.NUMERIC,
            targetValue = 100.0,
            unit = "mg/dL",
            healthConnectMetric = HealthConnectMetric.BLOOD_GLUCOSE,
            comparisonMode = HabitComparisonMode.AT_MOST
        )
        val glucoseEval = HealthConnectEvaluator.evaluate(glucoseHabit, epochDay, data)!!
        assertEquals(95.0, glucoseEval.value, 0.01)
        assertTrue(glucoseEval.completed)
    }

    @Test
    fun weightSourceFilteringExcludesEchoedAndStaleSecondaryRecords() {
        val fitbitPkg = "com.fitbit.FitbitMobile"
        val secondaryPkg = "com.example.echoapp"
        val dayD = date
        val dayD1 = date.plusDays(1)
        val dayD5 = date.plusDays(5)

        val weighInHabit = Habit(
            id = 7L,
            name = "Weigh in",
            type = HabitType.YES_NO,
            healthConnectMetric = HealthConnectMetric.WEIGHT,
            healthConnectSourcePackage = fitbitPkg
        )
        val numericWeightHabit = Habit(
            id = 8L,
            name = "Morning Weight",
            type = HabitType.NUMERIC,
            targetValue = 110.0,
            unit = "kg",
            healthConnectMetric = HealthConnectMetric.WEIGHT,
            healthConnectSourcePackage = fitbitPkg,
            comparisonMode = HabitComparisonMode.AT_MOST
        )

        val dailyData = HealthConnectDailyData(
            weightRecordsByDate = mapOf(
                dayD.toEpochDay() to listOf(
                    WeightRecordSample(timeMillis = 1_000L, grams = 102_500.0, sourcePackage = fitbitPkg),
                    WeightRecordSample(timeMillis = 2_000L, grams = 104_700.0, sourcePackage = secondaryPkg)
                ),
                dayD1.toEpochDay() to listOf(
                    WeightRecordSample(timeMillis = 3_000L, grams = 104_700.0, sourcePackage = secondaryPkg)
                ),
                dayD5.toEpochDay() to listOf(
                    WeightRecordSample(timeMillis = 4_000L, grams = 104_700.0, sourcePackage = secondaryPkg)
                )
            )
        )

        // Day D counts the legitimate Fitbit reading even though the secondary app wrote a later stale timestamp.
        val dayDEval = HealthConnectEvaluator.evaluate(weighInHabit, dayD.toEpochDay(), dailyData)
        assertNotNull(dayDEval)
        assertTrue(dayDEval!!.completed)

        val dayDNumeric = HealthConnectEvaluator.evaluate(numericWeightHabit, dayD.toEpochDay(), dailyData)
        assertNotNull(dayDNumeric)
        assertEquals(102.5, dayDNumeric!!.value, 0.01)
        assertTrue(dayDNumeric.completed)

        // Echoed/carried-forward records on Day D+1 and Day D+5 are excluded.
        assertNull(HealthConnectEvaluator.evaluate(weighInHabit, dayD1.toEpochDay(), dailyData))
        assertNull(HealthConnectEvaluator.evaluate(weighInHabit, dayD5.toEpochDay(), dailyData))

        // With no source filter ("All sources"), secondary records are still accepted.
        val unfilteredHabit = weighInHabit.copy(healthConnectSourcePackage = null)
        assertNotNull(HealthConnectEvaluator.evaluate(unfilteredHabit, dayD1.toEpochDay(), dailyData))

        // evaluateForHabit preserves sourcePackage attribution on HcWeightSample.
        val legacyWrapperEval = HealthConnectEvaluator.evaluateForHabit(
            habit = weighInHabit,
            date = dayD1,
            weights = listOf(HcWeightSample(dayD1, 5_000L, 104_700.0, sourcePackage = secondaryPkg)),
            steps = emptyList(),
            walks = emptyList()
        )
        assertNull(legacyWrapperEval)

        // Fail closed if a source filter is configured and only unattributed legacy pairs are available.
        val unattributedData = HealthConnectDailyData(
            weightSamplesByDate = mapOf(dayD.toEpochDay() to listOf(1_000L to 104_700.0))
        )
        assertNull(HealthConnectEvaluator.evaluate(weighInHabit, dayD.toEpochDay(), unattributedData))
        assertNotNull(HealthConnectEvaluator.evaluate(unfilteredHabit, dayD.toEpochDay(), unattributedData))
    }

    @Test
    fun workoutSourceFilteringMatchesConfiguredPackageOnly() {
        val epochDay = date.toEpochDay()
        val data = HealthConnectDailyData(
            exerciseSessionsByDate = mapOf(
                epochDay to listOf(
                    ExerciseSessionSample(
                        subtypes = setOf(WorkoutSubtype.RUNNING),
                        durationMinutes = 30.0,
                        sourcePackage = "com.fitbit.FitbitMobile"
                    ),
                    ExerciseSessionSample(
                        subtypes = setOf(WorkoutSubtype.RUNNING),
                        durationMinutes = 45.0,
                        sourcePackage = "com.strava"
                    )
                )
            )
        )

        val fitbitRun = Habit(
            id = 40L,
            name = "Run",
            type = HabitType.NUMERIC,
            targetValue = 30.0,
            unit = "min",
            healthConnectMetric = HealthConnectMetric.WORKOUT,
            healthConnectSubtype = WorkoutSubtype.RUNNING.name,
            healthConnectSourcePackage = "com.fitbit.FitbitMobile"
        )
        val filtered = HealthConnectEvaluator.evaluate(fitbitRun, epochDay, data)
        assertNotNull(filtered)
        assertEquals(30.0, filtered!!.value, 0.01)

        val unfiltered = HealthConnectEvaluator.evaluate(
            fitbitRun.copy(healthConnectSourcePackage = null),
            epochDay,
            data
        )
        assertNotNull(unfiltered)
        assertEquals(75.0, unfiltered!!.value, 0.01)
    }

    @Test
    fun staleLogRemovalProtectsManualAndSkippedLogs() {
        val hcLog = HabitLog(
            id = 1L,
            habitId = 7L,
            dateEpochDay = date.toEpochDay(),
            value = 1.0,
            completed = true,
            skipped = false,
            source = HabitLogSource.HEALTH_CONNECT
        )
        assertTrue(HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(hcLog))
        assertFalse(HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(hcLog.copy(skipped = true)))
        assertFalse(HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(hcLog.copy(source = HabitLogSource.MANUAL)))
        assertFalse(
            HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(
                hcLog.copy(source = HabitLogSource.MANUAL, completed = false, value = 0.0)
            )
        )
        assertFalse(
            HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(
                hcLog.copy(source = HabitLogSource.MANUAL, skipped = true, completed = false)
            )
        )
        assertFalse(HealthConnectEvaluator.shouldRemoveStaleHealthConnectLog(null))
    }

    @Test
    fun shouldResyncHabitAfterEditDetectsRelevantRuleChangesOnly() {
        val base = Habit(
            id = 7L,
            name = "Weigh in",
            type = HabitType.YES_NO,
            healthConnectMetric = HealthConnectMetric.WEIGHT,
            healthConnectSourcePackage = null
        )
        assertFalse(HealthConnectEvaluator.shouldResyncHabitAfterEdit(null, base))
        assertFalse(HealthConnectEvaluator.shouldResyncHabitAfterEdit(base, base.copy(name = "Daily Weigh-in")))
        assertFalse(HealthConnectEvaluator.shouldResyncHabitAfterEdit(base, base.copy(sortOrder = 5, reminderTimeMinutes = 480)))
        assertTrue(
            HealthConnectEvaluator.shouldResyncHabitAfterEdit(
                base,
                base.copy(healthConnectSourcePackage = "com.fitbit.FitbitMobile")
            )
        )
        assertTrue(
            HealthConnectEvaluator.shouldResyncHabitAfterEdit(
                base,
                base.copy(healthConnectMetric = HealthConnectMetric.BODY_FAT)
            )
        )
        assertTrue(
            HealthConnectEvaluator.shouldResyncHabitAfterEdit(
                base,
                base.copy(type = HabitType.NUMERIC, targetValue = 100.0, unit = "kg")
            )
        )
        assertFalse(
            HealthConnectEvaluator.shouldResyncHabitAfterEdit(
                base,
                base.copy(healthConnectSourcePackage = "com.fitbit.FitbitMobile", isArchived = true)
            )
        )
        assertFalse(
            HealthConnectEvaluator.shouldResyncHabitAfterEdit(
                base,
                base.copy(healthConnectMetric = HealthConnectMetric.NONE)
            )
        )
    }

    @Test
    fun resolveSourceDisplayNameUsesLabelThenKnownMapThenPackage() {
        assertEquals(
            "My Scale App",
            HealthConnectEvaluator.resolveSourceDisplayName("com.example.scale", "My Scale App")
        )
        assertEquals(
            "Fitbit",
            HealthConnectEvaluator.resolveSourceDisplayName("com.fitbit.FitbitMobile", null)
        )
        assertEquals(
            "com.example.unknown",
            HealthConnectEvaluator.resolveSourceDisplayName("com.example.unknown", "  ")
        )
    }

    @Test
    fun activeHoursSupportsThresholdsWorkoutsAndYesNo() {
        val epochDay = date.toEpochDay()
        val zone = java.time.ZoneId.systemDefault()
        val hourly = IntArray(24)
        hourly[8] = 260
        hourly[9] = 210
        hourly[10] = 160
        hourly[14] = 300
        val workoutStart = date.atTime(18, 5).atZone(zone).toInstant().toEpochMilli()
        val workoutEnd = date.atTime(18, 45).atZone(zone).toInstant().toEpochMilli()

        val data = HealthConnectDailyData(
            hourlyStepsByDate = mapOf(epochDay to hourly),
            exerciseSessionsByDate = mapOf(
                epochDay to listOf(
                    ExerciseSessionSample(
                        subtypes = setOf(WorkoutSubtype.STRENGTH_TRAINING),
                        durationMinutes = 40.0,
                        startMillis = workoutStart,
                        endMillis = workoutEnd,
                        sourcePackage = "com.fitbit.FitbitMobile"
                    )
                )
            )
        )

        val h250 = Habit(
            id = 50L,
            name = "Active Hours",
            type = HabitType.NUMERIC,
            targetValue = 3.0,
            unit = "hrs",
            healthConnectMetric = HealthConnectMetric.ACTIVE_HOURS,
            healthConnectSubtype = "STEPS_250"
        )
        val eval250 = HealthConnectEvaluator.evaluate(h250, epochDay, data)!!
        assertEquals(3.0, eval250.value, 0.01) // 8am, 2pm, 6pm workout
        assertTrue(eval250.completed)

        val h250Only = h250.copy(healthConnectSubtype = "STEPS_250_ONLY")
        val evalOnly = HealthConnectEvaluator.evaluate(h250Only, epochDay, data)!!
        assertEquals(2.0, evalOnly.value, 0.01) // 8am, 2pm only
        assertFalse(evalOnly.completed)

        val h150 = h250.copy(healthConnectSubtype = "STEPS_150", targetValue = 5.0)
        val eval150 = HealthConnectEvaluator.evaluate(h150, epochDay, data)!!
        assertEquals(5.0, eval150.value, 0.01) // 8, 9, 10, 14, 18 workout
        assertTrue(eval150.completed)

        val yesNo = h250.copy(type = HabitType.YES_NO)
        assertTrue(HealthConnectEvaluator.evaluate(yesNo, epochDay, data)!!.completed)

        // Empty day returns null so stale logs prune
        assertNull(HealthConnectEvaluator.evaluate(h250, epochDay + 1, data))
    }
}
