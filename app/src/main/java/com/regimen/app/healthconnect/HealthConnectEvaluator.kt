package com.regimen.app.healthconnect

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.ActiveHoursSubtype
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.NutritionSubtype
import com.regimen.app.data.model.WorkoutSubtype
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class HcWeightSample(
    val date: LocalDate,
    val timeMillis: Long,
    val grams: Double,
    val sourcePackage: String? = null
)

data class WeightRecordSample(
    val timeMillis: Long,
    val grams: Double,
    val sourcePackage: String? = null
)

data class HcStepsSample(
    val date: LocalDate,
    val count: Long
)

data class HcWalkSessionSample(
    val date: LocalDate,
    val durationMinutes: Double
)

data class HcBloodPressureSample(
    val date: LocalDate,
    val timeMillis: Long
)

data class ExerciseSessionSample(
    val subtypes: Set<WorkoutSubtype>,
    val durationMinutes: Double,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
    val sourcePackage: String? = null
)

data class DailyNutritionTotals(
    val caloriesKcal: Double = 0.0,
    val proteinGrams: Double = 0.0,
    val fiberGrams: Double = 0.0,
    val carbsGrams: Double = 0.0,
    val fatGrams: Double = 0.0
)

data class DailyBloodGlucose(
    val readingCount: Int,
    val latestMgDl: Double
)

data class HealthConnectDailyData(
    val weightSamplesByDate: Map<Long, List<Pair<Long, Double>>> = emptyMap(),
    val weightRecordsByDate: Map<Long, List<WeightRecordSample>> = emptyMap(),
    val stepsByDate: Map<Long, Long> = emptyMap(),
    val hourlyStepsByDate: Map<Long, IntArray> = emptyMap(),
    val exerciseSessionsByDate: Map<Long, List<ExerciseSessionSample>> = emptyMap(),
    val bloodPressureReadingsByDate: Map<Long, Int> = emptyMap(),
    val mindfulnessMinutesByDate: Map<Long, Double> = emptyMap(),
    val sleepHoursByDate: Map<Long, Double> = emptyMap(),
    val nutritionLogCountByDate: Map<Long, Int> = emptyMap(),
    val nutritionTotalsByDate: Map<Long, DailyNutritionTotals> = emptyMap(),
    val hydrationOzByDate: Map<Long, Double> = emptyMap(),
    val distanceMilesByDate: Map<Long, Double> = emptyMap(),
    val activeCaloriesKcalByDate: Map<Long, Double> = emptyMap(),
    val floorsClimbedByDate: Map<Long, Double> = emptyMap(),
    val bodyFatPercentByDate: Map<Long, Double> = emptyMap(),
    val restingHeartRateBpmByDate: Map<Long, Double> = emptyMap(),
    val bloodGlucoseByDate: Map<Long, DailyBloodGlucose> = emptyMap()
)

data class DateRangeChunk(
    val startDate: LocalDate,
    val endDate: LocalDate
)

data class HcDailyEvaluation(
    val habitId: Long,
    val dateEpochDay: Long,
    val value: Double,
    val completed: Boolean
)

object HealthConnectEvaluator {

    const val DEFAULT_STEPS_TARGET = 8000.0
    const val DEFAULT_ACTIVE_HOURS_TARGET = 8.0
    const val MIN_WORKOUT_OVERLAP_MILLIS_FOR_ACTIVE_HOUR = 5 * 60_000L
    const val DEFAULT_CHUNK_DAYS = 30
    private const val GRAMS_PER_KG = 1000.0
    private const val GRAMS_PER_LB = 453.59237
    private const val MG_DL_PER_MMOL_L = 18.0182

    fun buildDateChunks(
        daysBack: Int,
        today: LocalDate,
        chunkSizeDays: Int = DEFAULT_CHUNK_DAYS
    ): List<DateRangeChunk> {
        if (daysBack <= 0) return emptyList()
        val safeChunkSize = chunkSizeDays.coerceAtLeast(1)
        val overallStart = today.minusDays((daysBack - 1).toLong())
        val chunks = mutableListOf<DateRangeChunk>()

        var cursorStart = overallStart
        while (!cursorStart.isAfter(today)) {
            val candidateEnd = cursorStart.plusDays((safeChunkSize - 1).toLong())
            val chunkEnd = if (candidateEnd.isAfter(today)) today else candidateEnd
            chunks.add(DateRangeChunk(startDate = cursorStart, endDate = chunkEnd))
            cursorStart = chunkEnd.plusDays(1)
        }
        return chunks
    }

    /**
     * Merges overlapping [startMillis, endMillis) intervals and returns total covered milliseconds.
     * Used to avoid double-counting concurrent records from multiple apps or devices.
     */
    fun mergedDurationMillis(intervals: List<Pair<Long, Long>>): Long {
        if (intervals.isEmpty()) return 0L
        val valid = intervals
            .filter { (start, end) -> end > start }
            .sortedBy { it.first }
        if (valid.isEmpty()) return 0L

        var totalMillis = 0L
        var currentStart = valid.first().first
        var currentEnd = valid.first().second

        for (i in 1 until valid.size) {
            val (nextStart, nextEnd) = valid[i]
            if (nextStart <= currentEnd) {
                if (nextEnd > currentEnd) {
                    currentEnd = nextEnd
                }
            } else {
                totalMillis += (currentEnd - currentStart)
                currentStart = nextStart
                currentEnd = nextEnd
            }
        }
        totalMillis += (currentEnd - currentStart)
        return totalMillis
    }

    fun evaluate(
        habit: Habit,
        dateEpochDay: Long,
        data: HealthConnectDailyData
    ): HcDailyEvaluation? {
        if (habit.isArchived || habit.healthConnectMetric == HealthConnectMetric.NONE) {
            return null
        }

        return when (habit.healthConnectMetric) {
            HealthConnectMetric.NONE -> null
            HealthConnectMetric.WEIGHT -> evaluateWeight(habit, dateEpochDay, data)
            HealthConnectMetric.STEPS -> evaluateSteps(habit, dateEpochDay, data)
            HealthConnectMetric.ACTIVE_HOURS -> evaluateActiveHours(habit, dateEpochDay, data)
            HealthConnectMetric.WALK_SESSION -> evaluateWorkout(
                habit = habit,
                dateEpochDay = dateEpochDay,
                data = data,
                forcedSubtype = WorkoutSubtype.WALKING
            )
            HealthConnectMetric.WORKOUT -> evaluateWorkout(
                habit = habit,
                dateEpochDay = dateEpochDay,
                data = data,
                forcedSubtype = WorkoutSubtype.fromRaw(habit.healthConnectSubtype)
            )
            HealthConnectMetric.MINDFULNESS -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.mindfulnessMinutesByDate[dateEpochDay],
                defaultTarget = 10.0,
                roundDecimals = 1
            )
            HealthConnectMetric.SLEEP -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.sleepHoursByDate[dateEpochDay],
                defaultTarget = 7.5,
                roundDecimals = 2
            )
            HealthConnectMetric.NUTRITION -> evaluateNutrition(habit, dateEpochDay, data)
            HealthConnectMetric.HYDRATION -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.hydrationOzByDate[dateEpochDay],
                defaultTarget = 64.0,
                roundDecimals = 1
            )
            HealthConnectMetric.DISTANCE -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.distanceMilesByDate[dateEpochDay],
                defaultTarget = 3.0,
                roundDecimals = 2
            )
            HealthConnectMetric.ACTIVE_CALORIES -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.activeCaloriesKcalByDate[dateEpochDay],
                defaultTarget = 400.0,
                roundDecimals = 1
            )
            HealthConnectMetric.FLOORS_CLIMBED -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.floorsClimbedByDate[dateEpochDay],
                defaultTarget = 10.0,
                roundDecimals = 1
            )
            HealthConnectMetric.BODY_FAT -> {
                val pct = data.bodyFatPercentByDate[dateEpochDay] ?: return null
                if (habit.type == HabitType.NUMERIC) {
                    val value = roundOneDecimal(pct)
                    val completed = habit.targetValue?.let { target ->
                        habit.comparisonMode.isMet(value, target)
                    } ?: true
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = dateEpochDay,
                        value = value,
                        completed = completed
                    )
                } else {
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = dateEpochDay,
                        value = 1.0,
                        completed = true
                    )
                }
            }
            HealthConnectMetric.RESTING_HEART_RATE -> evaluatePositiveTotal(
                habit = habit,
                dateEpochDay = dateEpochDay,
                rawTotal = data.restingHeartRateBpmByDate[dateEpochDay],
                defaultTarget = 65.0,
                roundDecimals = 1
            )
            HealthConnectMetric.BLOOD_PRESSURE -> {
                val count = data.bloodPressureReadingsByDate[dateEpochDay] ?: 0
                if (count <= 0) return null
                if (habit.type == HabitType.NUMERIC) {
                    val value = count.toDouble()
                    val target = habit.targetValue ?: 1.0
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = dateEpochDay,
                        value = value,
                        completed = habit.comparisonMode.isMet(value, target)
                    )
                } else {
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = dateEpochDay,
                        value = 1.0,
                        completed = true
                    )
                }
            }
            HealthConnectMetric.BLOOD_GLUCOSE -> {
                val glucose = data.bloodGlucoseByDate[dateEpochDay] ?: return null
                if (glucose.readingCount <= 0) return null
                if (habit.type == HabitType.NUMERIC) {
                    val unitLower = habit.unit?.trim()?.lowercase().orEmpty()
                    val raw = if (unitLower.contains("mmol")) {
                        glucose.latestMgDl / MG_DL_PER_MMOL_L
                    } else {
                        glucose.latestMgDl
                    }
                    val value = roundOneDecimal(raw)
                    val completed = habit.targetValue?.let { target ->
                        habit.comparisonMode.isMet(value, target)
                    } ?: true
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = dateEpochDay,
                        value = value,
                        completed = completed
                    )
                } else {
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = dateEpochDay,
                        value = 1.0,
                        completed = true
                    )
                }
            }
        }
    }

    /**
     * Legacy convenience wrapper kept for compatibility with existing unit tests.
     */
    fun evaluateForHabit(
        habit: Habit,
        date: LocalDate,
        weights: List<HcWeightSample>,
        steps: List<HcStepsSample>,
        walks: List<HcWalkSessionSample>,
        bloodPressures: List<HcBloodPressureSample> = emptyList()
    ): HcDailyEvaluation? {
        val data = HealthConnectDailyData(
            weightSamplesByDate = weights.groupBy({ it.date.toEpochDay() }, { it.timeMillis to it.grams }),
            weightRecordsByDate = weights.groupBy(
                keySelector = { it.date.toEpochDay() },
                valueTransform = {
                    WeightRecordSample(
                        timeMillis = it.timeMillis,
                        grams = it.grams,
                        sourcePackage = it.sourcePackage
                    )
                }
            ),
            stepsByDate = steps.groupBy { it.date.toEpochDay() }
                .mapValues { (_, items) -> items.sumOf { it.count } },
            exerciseSessionsByDate = walks.groupBy(
                keySelector = { it.date.toEpochDay() },
                valueTransform = {
                    ExerciseSessionSample(
                        subtypes = setOf(WorkoutSubtype.WALKING),
                        durationMinutes = it.durationMinutes
                    )
                }
            ),
            bloodPressureReadingsByDate = bloodPressures.groupingBy { it.date.toEpochDay() }.eachCount()
        )
        return evaluate(habit, date.toEpochDay(), data)
    }

    fun normalizeSourcePackage(raw: String?): String? =
        raw?.trim()?.takeIf { it.isNotEmpty() }

    fun filterWeightSamplesForHabit(
        habit: Habit,
        samples: List<WeightRecordSample>
    ): List<WeightRecordSample> {
        val allowedSource = normalizeSourcePackage(habit.healthConnectSourcePackage)
            ?: return samples
        return samples.filter { normalizeSourcePackage(it.sourcePackage) == allowedSource }
    }

    fun shouldRemoveStaleHealthConnectLog(existingLog: HabitLog?): Boolean {
        return existingLog != null &&
            existingLog.source == HabitLogSource.HEALTH_CONNECT &&
            !existingLog.skipped
    }

    fun shouldResyncHabitAfterEdit(
        previous: Habit?,
        updated: Habit
    ): Boolean {
        if (previous == null || updated.isArchived || updated.healthConnectMetric == HealthConnectMetric.NONE) {
            return false
        }
        return previous.healthConnectMetric != updated.healthConnectMetric ||
            previous.healthConnectSubtype != updated.healthConnectSubtype ||
            normalizeSourcePackage(previous.healthConnectSourcePackage) !=
            normalizeSourcePackage(updated.healthConnectSourcePackage) ||
            previous.comparisonMode != updated.comparisonMode ||
            previous.targetValue != updated.targetValue ||
            previous.unit != updated.unit ||
            previous.type != updated.type
    }

    fun resolveSourceDisplayName(
        packageName: String,
        resolvedAppLabel: String? = null
    ): String {
        val cleanLabel = resolvedAppLabel?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanLabel != null) return cleanLabel
        return KNOWN_SOURCE_LABELS[packageName] ?: packageName
    }

    private fun evaluateWeight(
        habit: Habit,
        dateEpochDay: Long,
        data: HealthConnectDailyData
    ): HcDailyEvaluation? {
        val grams = if (data.weightRecordsByDate.containsKey(dateEpochDay)) {
            val filtered = filterWeightSamplesForHabit(
                habit = habit,
                samples = data.weightRecordsByDate[dateEpochDay].orEmpty()
            )
            filtered.maxByOrNull { it.timeMillis }?.grams ?: return null
        } else {
            if (normalizeSourcePackage(habit.healthConnectSourcePackage) != null) {
                return null
            }
            data.weightSamplesByDate[dateEpochDay]
                ?.maxByOrNull { it.first }
                ?.second ?: return null
        }
        if (habit.type == HabitType.NUMERIC) {
            val usePounds = habit.unit?.trim()?.lowercase()?.startsWith("lb") == true
            val raw = if (usePounds) grams / GRAMS_PER_LB else grams / GRAMS_PER_KG
            val value = roundOneDecimal(raw)
            val completed = habit.targetValue?.let { target ->
                habit.comparisonMode.isMet(value, target)
            } ?: true
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = value,
                completed = completed
            )
        }
        return HcDailyEvaluation(
            habitId = habit.id,
            dateEpochDay = dateEpochDay,
            value = 1.0,
            completed = true
        )
    }

    private fun evaluateSteps(
        habit: Habit,
        dateEpochDay: Long,
        data: HealthConnectDailyData
    ): HcDailyEvaluation? {
        val total = data.stepsByDate[dateEpochDay] ?: return null
        if (total <= 0L) return null
        if (habit.type == HabitType.YES_NO) {
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = 1.0,
                completed = true
            )
        }
        val value = total.toDouble()
        val threshold = habit.targetValue ?: DEFAULT_STEPS_TARGET
        return HcDailyEvaluation(
            habitId = habit.id,
            dateEpochDay = dateEpochDay,
            value = value,
            completed = habit.comparisonMode.isMet(value, threshold)
        )
    }

    fun computeWorkoutHourMask(
        dateEpochDay: Long,
        sessions: List<ExerciseSessionSample>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        if (sessions.isEmpty()) return 0
        val timed = sessions.mapNotNull { sample ->
            val start = sample.startMillis
            val end = sample.endMillis
            if (start != null && end != null && end > start) start to end else null
        }
        if (timed.isEmpty()) return 0
        val sortedMerged = timed.sortedBy { it.first }.let { list ->
            val merged = mutableListOf<Pair<Long, Long>>()
            var curS = list.first().first
            var curE = list.first().second
            for (i in 1 until list.size) {
                val (ns, ne) = list[i]
                if (ns <= curE) {
                    if (ne > curE) curE = ne
                } else {
                    merged.add(curS to curE)
                    curS = ns
                    curE = ne
                }
            }
            merged.add(curS to curE)
            merged
        }
        val date = LocalDate.ofEpochDay(dateEpochDay)
        var mask = 0
        for (h in 0 until 24) {
            val hourStart = date.atTime(h, 0).atZone(zoneId).toInstant().toEpochMilli()
            val hourEnd = date.atTime(h, 0).atZone(zoneId).plusHours(1).toInstant().toEpochMilli()
            var overlap = 0L
            for ((s, e) in sortedMerged) {
                val cs = maxOf(s, hourStart)
                val ce = minOf(e, hourEnd)
                if (ce > cs) overlap += (ce - cs)
            }
            if (overlap >= MIN_WORKOUT_OVERLAP_MILLIS_FOR_ACTIVE_HOUR) {
                mask = mask or (1 shl h)
            }
        }
        return mask
    }

    private fun evaluateActiveHours(
        habit: Habit,
        dateEpochDay: Long,
        data: HealthConnectDailyData,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): HcDailyEvaluation? {
        val subtype = ActiveHoursSubtype.fromRaw(habit.healthConnectSubtype)
        val hourlySteps = data.hourlyStepsByDate[dateEpochDay]
        val allowedSource = normalizeSourcePackage(habit.healthConnectSourcePackage)
        val workoutMask = if (subtype.includeWorkouts) {
            val sessions = data.exerciseSessionsByDate[dateEpochDay]
                .orEmpty()
                .let { list ->
                    if (allowedSource == null) list
                    else list.filter { normalizeSourcePackage(it.sourcePackage) == allowedSource }
                }
            computeWorkoutHourMask(dateEpochDay, sessions, zoneId)
        } else {
            0
        }

        if (hourlySteps == null && workoutMask == 0) return null

        var activeHours = 0
        for (h in 0 until 24) {
            val steps = hourlySteps?.getOrNull(h) ?: 0
            val workoutActive = subtype.includeWorkouts && (workoutMask and (1 shl h)) != 0
            if (steps >= subtype.minStepsPerHour || workoutActive) {
                activeHours += 1
            }
        }

        if (habit.type == HabitType.YES_NO) {
            if (activeHours <= 0) return null
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = 1.0,
                completed = true
            )
        }

        val value = activeHours.toDouble()
        val threshold = habit.targetValue ?: DEFAULT_ACTIVE_HOURS_TARGET
        return HcDailyEvaluation(
            habitId = habit.id,
            dateEpochDay = dateEpochDay,
            value = value,
            completed = habit.comparisonMode.isMet(value, threshold)
        )
    }

    private fun evaluateWorkout(
        habit: Habit,
        dateEpochDay: Long,
        data: HealthConnectDailyData,
        forcedSubtype: WorkoutSubtype
    ): HcDailyEvaluation? {
        val allowedSource = normalizeSourcePackage(habit.healthConnectSourcePackage)
        val sessions = data.exerciseSessionsByDate[dateEpochDay]
            .orEmpty()
            .let { list ->
                if (allowedSource == null) list
                else list.filter { normalizeSourcePackage(it.sourcePackage) == allowedSource }
            }
        val matching = if (forcedSubtype == WorkoutSubtype.ANY) {
            sessions
        } else {
            sessions.filter { forcedSubtype in it.subtypes }
        }
        if (matching.isEmpty()) return null

        if (habit.type == HabitType.YES_NO) {
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = 1.0,
                completed = true
            )
        }

        val timedIntervals = matching.mapNotNull { sample ->
            val start = sample.startMillis
            val end = sample.endMillis
            if (start != null && end != null && end > start) start to end else null
        }
        val rawMinutes = if (timedIntervals.size == matching.size && timedIntervals.isNotEmpty()) {
            mergedDurationMillis(timedIntervals) / 60_000.0
        } else {
            matching.sumOf { it.durationMinutes }
        }
        val totalMinutes = roundOneDecimal(rawMinutes)
        val target = habit.targetValue ?: 30.0
        return HcDailyEvaluation(
            habitId = habit.id,
            dateEpochDay = dateEpochDay,
            value = totalMinutes,
            completed = habit.comparisonMode.isMet(totalMinutes, target)
        )
    }

    private fun evaluateNutrition(
        habit: Habit,
        dateEpochDay: Long,
        data: HealthConnectDailyData
    ): HcDailyEvaluation? {
        val logCount = data.nutritionLogCountByDate[dateEpochDay] ?: 0
        val totals = data.nutritionTotalsByDate[dateEpochDay]

        if (habit.type == HabitType.YES_NO) {
            val hasNutrition = logCount > 0 || (totals != null && (
                totals.caloriesKcal > 0.0 ||
                    totals.proteinGrams > 0.0 ||
                    totals.fiberGrams > 0.0 ||
                    totals.carbsGrams > 0.0 ||
                    totals.fatGrams > 0.0
                ))
            if (!hasNutrition) return null
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = 1.0,
                completed = true
            )
        }

        val subtype = NutritionSubtype.fromRaw(habit.healthConnectSubtype)
        if (subtype == NutritionSubtype.ANY_LOG) {
            if (logCount <= 0) return null
            val value = logCount.toDouble()
            val target = habit.targetValue ?: 1.0
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = value,
                completed = habit.comparisonMode.isMet(value, target)
            )
        }

        val rawValue = when (subtype) {
            NutritionSubtype.ANY_LOG -> 0.0
            NutritionSubtype.CALORIES_KCAL -> totals?.caloriesKcal ?: 0.0
            NutritionSubtype.PROTEIN_G -> totals?.proteinGrams ?: 0.0
            NutritionSubtype.FIBER_G -> totals?.fiberGrams ?: 0.0
            NutritionSubtype.CARBS_G -> totals?.carbsGrams ?: 0.0
            NutritionSubtype.FAT_G -> totals?.fatGrams ?: 0.0
        }
        if (rawValue <= 0.0) return null

        val value = roundOneDecimal(rawValue)
        val target = habit.targetValue ?: subtype.defaultTarget
        return HcDailyEvaluation(
            habitId = habit.id,
            dateEpochDay = dateEpochDay,
            value = value,
            completed = habit.comparisonMode.isMet(value, target)
        )
    }

    private fun evaluatePositiveTotal(
        habit: Habit,
        dateEpochDay: Long,
        rawTotal: Double?,
        defaultTarget: Double,
        roundDecimals: Int
    ): HcDailyEvaluation? {
        if (rawTotal == null || rawTotal <= 0.0) return null
        if (habit.type == HabitType.YES_NO) {
            return HcDailyEvaluation(
                habitId = habit.id,
                dateEpochDay = dateEpochDay,
                value = 1.0,
                completed = true
            )
        }
        val rounded = if (roundDecimals >= 2) roundTwoDecimals(rawTotal) else roundOneDecimal(rawTotal)
        val target = habit.targetValue ?: defaultTarget
        return HcDailyEvaluation(
            habitId = habit.id,
            dateEpochDay = dateEpochDay,
            value = rounded,
            completed = habit.comparisonMode.isMet(rounded, target)
        )
    }

    fun shouldApplyHealthConnectUpdate(
        existingLog: HabitLog?,
        evaluation: HcDailyEvaluation
    ): Boolean {
        if (existingLog?.source == HabitLogSource.MANUAL || existingLog?.skipped == true) {
            return false
        }
        if (existingLog != null &&
            existingLog.value == evaluation.value &&
            existingLog.completed == evaluation.completed
        ) {
            return false
        }
        return true
    }

    private fun roundOneDecimal(value: Double): Double = (value * 10.0).roundToInt() / 10.0

    private fun roundTwoDecimals(value: Double): Double = (value * 100.0).roundToInt() / 100.0

    private val KNOWN_SOURCE_LABELS = mapOf(
        "com.fitbit.FitbitMobile" to "Fitbit",
        "com.withings.wiscale2" to "Withings",
        "com.google.android.apps.fitness" to "Google Fit",
        "com.sec.android.app.shealth" to "Samsung Health",
        "com.garmin.android.apps.connectmobile" to "Garmin Connect",
        "com.myfitnesspal.android" to "MyFitnessPal",
        "com.fitnow.loseit" to "Lose It!",
        "com.sbs.strength" to "MacroFactor",
        "com.cronometer.android.gold" to "Cronometer",
        "com.hualai" to "Wyze",
        "com.qingniu.renpho" to "Renpho",
        "com.ouraring.oura" to "Oura",
        "com.whoop.android" to "WHOOP",
        "com.strava" to "Strava",
        "com.onepeloton.callisto" to "Peloton",
        "com.getsomeheadspace.android" to "Headspace",
        "com.calm.android" to "Calm",
        "org.wakingup.android" to "Waking Up",
        "android" to "Android System"
    )
}
