package com.regimen.app.healthconnect

import android.content.Context
import android.health.connect.AggregateRecordsGroupedByPeriodResponse
import android.health.connect.AggregateRecordsRequest
import android.health.connect.AggregateRecordsResponse
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.LocalTimeRangeFilter
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.ActiveCaloriesBurnedRecord
import android.health.connect.datatypes.AggregationType
import android.health.connect.datatypes.BloodGlucoseRecord
import android.health.connect.datatypes.BloodPressureRecord
import android.health.connect.datatypes.BodyFatRecord
import android.health.connect.datatypes.DistanceRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.ExerciseSessionType
import android.health.connect.datatypes.FloorsClimbedRecord
import android.health.connect.datatypes.HydrationRecord
import android.health.connect.datatypes.MindfulnessSessionRecord
import android.health.connect.datatypes.NutritionRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.RestingHeartRateRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.WeightRecord
import android.health.connect.datatypes.units.Energy
import android.health.connect.datatypes.units.Mass
import android.os.Build
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.NutritionSubtype
import com.regimen.app.data.model.WorkoutSubtype
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class HealthConnectSyncResult(
    val supported: Boolean,
    val updatedCount: Int,
    val message: String? = null,
    val summary: SyncResult = SyncResult()
)

data class HealthConnectBackfillResult(
    val supported: Boolean,
    val habitsUpdatedCount: Int,
    val logsSyncedCount: Int,
    val daysProcessed: Int,
    val message: String,
    val summary: SyncResult = SyncResult()
)

class HealthConnectHabitSyncManager(
    context: Context,
    private val database: RegimenDatabase,
    private val repository: RegimenRepository
) {
    private val appContext = context.applicationContext
    private val syncMutex = Mutex()
    private val _lastSyncErrors = MutableStateFlow<Map<Long, HabitSyncIssue>>(emptyMap())
    val lastSyncErrors: StateFlow<Map<Long, HabitSyncIssue>> = _lastSyncErrors.asStateFlow()

    @Volatile
    private var lastAutoSyncAtMillis: Long = 0L

    suspend fun syncRecentDays(
        days: Int = 3,
        requireBackgroundPermission: Boolean = false,
        force: Boolean = false
    ): HealthConnectSyncResult = syncMutex.withLock {
        if (!HealthConnectPermissions.isSupported(appContext)) {
            return@withLock HealthConnectSyncResult(
                supported = false,
                updatedCount = 0,
                message = "Health Connect platform API requires Android 14+"
            )
        }

        if (requireBackgroundPermission &&
            !HealthConnectPermissions.hasBackgroundReadPermission(appContext)
        ) {
            return@withLock HealthConnectSyncResult(
                supported = true,
                updatedCount = 0,
                message = "Background Health Connect read permission not granted"
            )
        }

        val now = System.currentTimeMillis()
        if (!force && (now - lastAutoSyncAtMillis) < THROTTLE_MILLIS) {
            return@withLock HealthConnectSyncResult(
                supported = true,
                updatedCount = 0
            )
        }

        val habits = database.habitDao().getActiveHealthConnectHabits()
        if (habits.isEmpty()) {
            lastAutoSyncAtMillis = now
            _lastSyncErrors.value = emptyMap()
            return@withLock HealthConnectSyncResult(
                supported = true,
                updatedCount = 0
            )
        }

        val hasEligibleHabit = habits.any { habit ->
            isMetricSupportedOnDevice(habit.healthConnectMetric) &&
                HealthConnectPermissions.hasPermissionForMetric(appContext, habit.healthConnectMetric)
        }
        if (!hasEligibleHabit) {
            _lastSyncErrors.value = emptyMap()
            val missing = HealthConnectPermissions.missingMetricsForHabits(appContext, habits)
                .joinToString(", ") { it.displayName }
            val skippedSummary = SyncResult(skippedHabitIds = habits.map { it.id }.toSet())
            return@withLock HealthConnectSyncResult(
                supported = true,
                updatedCount = 0,
                message = "Missing Health Connect access for: $missing",
                summary = skippedSummary
            )
        }

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startDate = today.minusDays((days - 1).coerceAtLeast(0).toLong())
        val outcome = syncDateRange(
            habits = habits,
            startDate = startDate,
            endDate = today,
            zone = zone
        )

        lastAutoSyncAtMillis = now
        _lastSyncErrors.value = outcome.summary.errors
        if (outcome.summary.logsSynced > 0) {
            RegimenWidgetUpdater.refreshAll(appContext)
        }
        val errorSuffix = if (outcome.summary.hasIssues) {
            val count = outcome.summary.errorCount
            " ($count rule${if (count == 1) "" else "s"} failed)"
        } else {
            ""
        }
        val message = when {
            outcome.summary.logsSynced > 0 ->
                "Synced ${outcome.summary.logsSynced} habit update(s) from Health Connect$errorSuffix"
            outcome.summary.hasIssues ->
                "Health Connect synced with ${outcome.summary.errorCount} rule error(s)"
            else ->
                "Health Connect up to date"
        }
        HealthConnectSyncResult(
            supported = true,
            updatedCount = outcome.summary.logsSynced,
            message = message,
            summary = outcome.summary
        )
    }

    suspend fun backfillRange(daysBack: Int): HealthConnectBackfillResult = syncMutex.withLock {
        if (!HealthConnectPermissions.isSupported(appContext)) {
            return@withLock HealthConnectBackfillResult(
                supported = false,
                habitsUpdatedCount = 0,
                logsSyncedCount = 0,
                daysProcessed = 0,
                message = "Health Connect platform API requires Android 14+"
            )
        }

        val effectiveDays = if (daysBack > 30 &&
            !HealthConnectPermissions.hasHistoryReadPermission(appContext)
        ) {
            30
        } else {
            daysBack.coerceAtLeast(1)
        }

        val habits = database.habitDao().getActiveHealthConnectHabits()
        if (habits.isEmpty()) {
            _lastSyncErrors.value = emptyMap()
            return@withLock HealthConnectBackfillResult(
                supported = true,
                habitsUpdatedCount = 0,
                logsSyncedCount = 0,
                daysProcessed = effectiveDays,
                message = "No active habits linked to Health Connect."
            )
        }

        val hasEligibleHabit = habits.any { habit ->
            isMetricSupportedOnDevice(habit.healthConnectMetric) &&
                HealthConnectPermissions.hasPermissionForMetric(appContext, habit.healthConnectMetric)
        }
        if (!hasEligibleHabit) {
            _lastSyncErrors.value = emptyMap()
            val missing = HealthConnectPermissions.missingMetricsForHabits(appContext, habits)
                .joinToString(", ") { it.displayName }
            val skippedSummary = SyncResult(skippedHabitIds = habits.map { it.id }.toSet())
            return@withLock HealthConnectBackfillResult(
                supported = true,
                habitsUpdatedCount = 0,
                logsSyncedCount = 0,
                daysProcessed = effectiveDays,
                message = "Missing Health Connect permissions for active habits ($missing).",
                summary = skippedSummary
            )
        }

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val chunks = HealthConnectEvaluator.buildDateChunks(
            daysBack = effectiveDays,
            today = today,
            chunkSizeDays = HealthConnectEvaluator.DEFAULT_CHUNK_DAYS
        )

        val updatedHabitIds = mutableSetOf<Long>()
        val earliestSyncedDateByHabit = mutableMapOf<Long, LocalDate>()
        val mergedSucceeded = mutableSetOf<Long>()
        val mergedSkipped = mutableSetOf<Long>()
        val mergedErrors = mutableMapOf<Long, HabitSyncIssue>()
        var totalLogsSynced = 0

        for (chunk in chunks) {
            val chunkOutcome = syncDateRange(
                habits = habits,
                startDate = chunk.startDate,
                endDate = chunk.endDate,
                zone = zone
            )
            totalLogsSynced += chunkOutcome.summary.logsSynced
            updatedHabitIds.addAll(chunkOutcome.updatedHabitIds)
            mergedSucceeded.addAll(chunkOutcome.summary.succeededHabitIds)
            mergedSkipped.addAll(chunkOutcome.summary.skippedHabitIds)
            mergedErrors.putAll(chunkOutcome.summary.errors)
            for ((habitId, earliest) in chunkOutcome.earliestSyncedDateByHabit) {
                val existingEarliest = earliestSyncedDateByHabit[habitId]
                if (existingEarliest == null || earliest.isBefore(existingEarliest)) {
                    earliestSyncedDateByHabit[habitId] = earliest
                }
            }
        }
        mergedSucceeded.removeAll(mergedErrors.keys)
        mergedSkipped.removeAll(mergedErrors.keys)
        mergedSkipped.removeAll(mergedSucceeded)
        _lastSyncErrors.value = mergedErrors

        for ((habitId, earliestDate) in earliestSyncedDateByHabit) {
            val earliestMillis = earliestDate.atStartOfDay(zone).toInstant().toEpochMilli()
            database.habitDao().updateCreatedAtIfEarlier(habitId, earliestMillis)
        }

        RegimenWidgetUpdater.refreshAll(appContext)

        val mergedSummary = SyncResult(
            succeededHabitIds = mergedSucceeded,
            skippedHabitIds = mergedSkipped,
            errors = mergedErrors,
            logsSynced = totalLogsSynced
        )
        val errorSuffix = if (mergedSummary.hasIssues) {
            val count = mergedSummary.errorCount
            " ($count rule${if (count == 1) "" else "s"} failed)"
        } else {
            ""
        }
        val summary = when {
            totalLogsSynced > 0 ->
                "Backfilled $totalLogsSynced log(s) across ${updatedHabitIds.size} habit(s) ($effectiveDays days)$errorSuffix."
            mergedSummary.hasIssues ->
                "Backfill finished with ${mergedSummary.errorCount} rule error(s) in the last $effectiveDays days."
            else ->
                "No new Health Connect logs found in the last $effectiveDays days."
        }

        HealthConnectBackfillResult(
            supported = true,
            habitsUpdatedCount = updatedHabitIds.size,
            logsSyncedCount = totalLogsSynced,
            daysProcessed = effectiveDays,
            message = summary,
            summary = mergedSummary
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun syncDateRange(
        habits: List<Habit>,
        startDate: LocalDate,
        endDate: LocalDate,
        zone: ZoneId
    ): HabitSyncBatchOutcome {
        val startInstant = startDate.atStartOfDay(zone).toInstant()
        val endInstant = endDate.plusDays(1).atStartOfDay(zone).toInstant()
        val neededMetrics = habits.map { it.healthConnectMetric }.toSet()
        val metricErrors = mutableMapOf<HealthConnectMetric, Throwable>()
        val manager = appContext.getSystemService(HealthConnectManager::class.java)
        if (manager == null) {
            val unavailable = IllegalStateException("Health Connect service unavailable")
            for (metric in neededMetrics) {
                if (isMetricSupportedOnDevice(metric) &&
                    HealthConnectPermissions.hasPermissionForMetric(appContext, metric)
                ) {
                    metricErrors[metric] = unavailable
                }
            }
            return HealthConnectSyncCoordinator.evaluateHabitsIsolated(
                habits = habits,
                startDate = startDate,
                endDate = endDate,
                hasPermission = { HealthConnectPermissions.hasPermissionForMetric(appContext, it) },
                isMetricSupported = ::isMetricSupportedOnDevice,
                metricErrors = metricErrors,
                evaluateDay = { _, _ -> null },
                applyEvaluation = { false },
                classifyError = ::classifyPlatformError
            )
        }

        val weightSamplesByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.WEIGHT)) {
            runMetricRead(neededMetrics, HealthConnectMetric.WEIGHT, metricErrors = metricErrors, fallback = emptyMap()) {
                readWeightSamplesByDate(startInstant, endInstant, zone)
            }
        } else emptyMap()

        val stepsByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.STEPS)) {
            runMetricRead(neededMetrics, HealthConnectMetric.STEPS, metricErrors = metricErrors, fallback = emptyMap()) {
                aggregateDailyPeriod(manager, startDate, endDate, StepsRecord.STEPS_COUNT_TOTAL) { it }
            }
        } else emptyMap()

        val exerciseSessionsByDate = if (
            canReadMetric(neededMetrics, HealthConnectMetric.WORKOUT) ||
            canReadMetric(neededMetrics, HealthConnectMetric.WALK_SESSION)
        ) {
            runMetricRead(
                neededMetrics,
                HealthConnectMetric.WORKOUT,
                HealthConnectMetric.WALK_SESSION,
                metricErrors = metricErrors,
                fallback = emptyMap()
            ) {
                readExerciseSessionsByDate(startInstant, endInstant, zone)
            }
        } else emptyMap()

        val bloodPressureReadingsByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.BLOOD_PRESSURE)) {
            runMetricRead(neededMetrics, HealthConnectMetric.BLOOD_PRESSURE, metricErrors = metricErrors, fallback = emptyMap()) {
                readBloodPressureCountsByDate(startInstant, endInstant, zone)
            }
        } else emptyMap()

        val mindfulnessMinutesByDate = if (
            canReadMetric(neededMetrics, HealthConnectMetric.MINDFULNESS) &&
            HealthConnectPermissions.isMindfulnessSupported()
        ) {
            runMetricRead(neededMetrics, HealthConnectMetric.MINDFULNESS, metricErrors = metricErrors, fallback = emptyMap()) {
                MindfulnessReader.readMinutesByDate(
                    syncManager = this,
                    manager = manager,
                    startDate = startDate,
                    endDate = endDate,
                    startInstant = startInstant,
                    endInstant = endInstant,
                    zone = zone
                )
            }
        } else emptyMap()

        val sleepHoursByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.SLEEP)) {
            runMetricRead(neededMetrics, HealthConnectMetric.SLEEP, metricErrors = metricErrors, fallback = emptyMap()) {
                readSleepHoursByWakeDate(manager, startDate, endDate, zone)
            }
        } else emptyMap()

        val nutritionHabits = habits.filter { it.healthConnectMetric == HealthConnectMetric.NUTRITION }
        val (nutritionLogCountByDate, nutritionTotalsByDate) = if (
            canReadMetric(neededMetrics, HealthConnectMetric.NUTRITION)
        ) {
            runMetricRead(
                neededMetrics,
                HealthConnectMetric.NUTRITION,
                metricErrors = metricErrors,
                fallback = emptyMap<Long, Int>() to emptyMap<Long, DailyNutritionTotals>()
            ) {
                readNutritionData(manager, nutritionHabits, startDate, endDate, startInstant, endInstant, zone)
            }
        } else emptyMap<Long, Int>() to emptyMap()

        val hydrationOzByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.HYDRATION)) {
            runMetricRead(neededMetrics, HealthConnectMetric.HYDRATION, metricErrors = metricErrors, fallback = emptyMap()) {
                aggregateDailyPeriod(manager, startDate, endDate, HydrationRecord.VOLUME_TOTAL) { volume ->
                    volume.inLiters * US_FL_OZ_PER_LITER
                }
            }
        } else emptyMap()

        val distanceMilesByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.DISTANCE)) {
            runMetricRead(neededMetrics, HealthConnectMetric.DISTANCE, metricErrors = metricErrors, fallback = emptyMap()) {
                aggregateDailyPeriod(manager, startDate, endDate, DistanceRecord.DISTANCE_TOTAL) { length ->
                    length.inMeters / METERS_PER_MILE
                }
            }
        } else emptyMap()

        val activeCaloriesKcalByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.ACTIVE_CALORIES)) {
            runMetricRead(neededMetrics, HealthConnectMetric.ACTIVE_CALORIES, metricErrors = metricErrors, fallback = emptyMap()) {
                aggregateDailyPeriod(
                    manager,
                    startDate,
                    endDate,
                    ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL
                ) { energy ->
                    energy.inCalories / SMALL_CALORIES_PER_KCAL
                }
            }
        } else emptyMap()

        val floorsClimbedByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.FLOORS_CLIMBED)) {
            runMetricRead(neededMetrics, HealthConnectMetric.FLOORS_CLIMBED, metricErrors = metricErrors, fallback = emptyMap()) {
                aggregateDailyPeriod(manager, startDate, endDate, FloorsClimbedRecord.FLOORS_CLIMBED_TOTAL) { it }
            }
        } else emptyMap()

        val bodyFatPercentByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.BODY_FAT)) {
            runMetricRead(neededMetrics, HealthConnectMetric.BODY_FAT, metricErrors = metricErrors, fallback = emptyMap()) {
                readBodyFatPercentByDate(startInstant, endInstant, zone)
            }
        } else emptyMap()

        val restingHeartRateBpmByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.RESTING_HEART_RATE)) {
            runMetricRead(neededMetrics, HealthConnectMetric.RESTING_HEART_RATE, metricErrors = metricErrors, fallback = emptyMap()) {
                aggregateDailyPeriod(manager, startDate, endDate, RestingHeartRateRecord.BPM_AVG) { it.toDouble() }
            }
        } else emptyMap()

        val bloodGlucoseByDate = if (canReadMetric(neededMetrics, HealthConnectMetric.BLOOD_GLUCOSE)) {
            runMetricRead(neededMetrics, HealthConnectMetric.BLOOD_GLUCOSE, metricErrors = metricErrors, fallback = emptyMap()) {
                readBloodGlucoseByDate(startInstant, endInstant, zone)
            }
        } else emptyMap()

        val dailyData = HealthConnectDailyData(
            weightSamplesByDate = weightSamplesByDate,
            stepsByDate = stepsByDate,
            exerciseSessionsByDate = exerciseSessionsByDate,
            bloodPressureReadingsByDate = bloodPressureReadingsByDate,
            mindfulnessMinutesByDate = mindfulnessMinutesByDate,
            sleepHoursByDate = sleepHoursByDate,
            nutritionLogCountByDate = nutritionLogCountByDate,
            nutritionTotalsByDate = nutritionTotalsByDate,
            hydrationOzByDate = hydrationOzByDate,
            distanceMilesByDate = distanceMilesByDate,
            activeCaloriesKcalByDate = activeCaloriesKcalByDate,
            floorsClimbedByDate = floorsClimbedByDate,
            bodyFatPercentByDate = bodyFatPercentByDate,
            restingHeartRateBpmByDate = restingHeartRateBpmByDate,
            bloodGlucoseByDate = bloodGlucoseByDate
        )

        return HealthConnectSyncCoordinator.evaluateHabitsIsolated(
            habits = habits,
            startDate = startDate,
            endDate = endDate,
            hasPermission = { HealthConnectPermissions.hasPermissionForMetric(appContext, it) },
            isMetricSupported = ::isMetricSupportedOnDevice,
            metricErrors = metricErrors,
            evaluateDay = { habit, epochDay ->
                HealthConnectEvaluator.evaluate(
                    habit = habit,
                    dateEpochDay = epochDay,
                    data = dailyData
                )
            },
            applyEvaluation = { evaluation ->
                repository.upsertHealthConnectHabitLog(
                    habitId = evaluation.habitId,
                    dateEpochDay = evaluation.dateEpochDay,
                    value = evaluation.value,
                    completed = evaluation.completed
                )
            },
            classifyError = ::classifyPlatformError
        )
    }

    private fun isMetricSupportedOnDevice(metric: HealthConnectMetric): Boolean {
        return metric != HealthConnectMetric.MINDFULNESS ||
            HealthConnectPermissions.isMindfulnessSupported()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun classifyPlatformError(
        metric: HealthConnectMetric,
        throwable: Throwable
    ): Pair<HabitSyncIssueKind, String> {
        if (throwable is HealthConnectException &&
            throwable.errorCode == HealthConnectException.ERROR_SECURITY
        ) {
            return HabitSyncIssueKind.MISSING_PERMISSION to "Permission missing for ${metric.displayName}"
        }
        return HealthConnectSyncCoordinator.defaultClassifyError(metric, throwable)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun canReadMetric(
        neededMetrics: Set<HealthConnectMetric>,
        metric: HealthConnectMetric
    ): Boolean {
        return metric in neededMetrics &&
            isMetricSupportedOnDevice(metric) &&
            HealthConnectPermissions.hasPermissionForMetric(appContext, metric)
    }

    private inline fun <T> runMetricRead(
        neededMetrics: Set<HealthConnectMetric>,
        vararg metrics: HealthConnectMetric,
        metricErrors: MutableMap<HealthConnectMetric, Throwable>,
        fallback: T,
        block: () -> T
    ): T {
        return runCatching(block).getOrElse { throwable ->
            if (throwable is CancellationException) throw throwable
            for (metric in metrics) {
                if (metric in neededMetrics) {
                    metricErrors[metric] = throwable
                }
            }
            fallback
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readWeightSamplesByDate(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): Map<Long, List<Pair<Long, Double>>> {
        val records = readAllPages(WeightRecord::class.java, start, end)
        return records.groupBy(
            keySelector = { record ->
                val recordZone = record.zoneOffset ?: zone
                record.time.atZone(recordZone).toLocalDate().toEpochDay()
            },
            valueTransform = { record ->
                record.time.toEpochMilli() to record.weight.inGrams
            }
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readExerciseSessionsByDate(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): Map<Long, List<ExerciseSessionSample>> {
        val records = readAllPages(ExerciseSessionRecord::class.java, start, end)
        return records.groupBy(
            keySelector = { record ->
                val recordZone = record.startZoneOffset ?: zone
                record.startTime.atZone(recordZone).toLocalDate().toEpochDay()
            },
            valueTransform = { record ->
                val durationMinutes = Duration.between(record.startTime, record.endTime)
                    .toMillis()
                    .coerceAtLeast(0L) / 60_000.0
                ExerciseSessionSample(
                    subtypes = mapExerciseSessionType(record.exerciseType),
                    durationMinutes = durationMinutes,
                    startMillis = record.startTime.toEpochMilli(),
                    endMillis = record.endTime.toEpochMilli()
                )
            }
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readBloodPressureCountsByDate(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): Map<Long, Int> {
        val records = readAllPages(BloodPressureRecord::class.java, start, end)
        return records.groupingBy { record ->
            val recordZone = record.zoneOffset ?: zone
            record.time.atZone(recordZone).toLocalDate().toEpochDay()
        }.eachCount()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readBodyFatPercentByDate(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): Map<Long, Double> {
        val records = readAllPages(BodyFatRecord::class.java, start, end)
        return records
            .groupBy { record ->
                val recordZone = record.zoneOffset ?: zone
                record.time.atZone(recordZone).toLocalDate().toEpochDay()
            }
            .mapValues { (_, list) ->
                list.maxBy { it.time.toEpochMilli() }.percentage.value
            }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readBloodGlucoseByDate(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): Map<Long, DailyBloodGlucose> {
        val records = readAllPages(BloodGlucoseRecord::class.java, start, end)
        return records
            .groupBy { record ->
                val recordZone = record.zoneOffset ?: zone
                record.time.atZone(recordZone).toLocalDate().toEpochDay()
            }
            .mapValues { (_, list) ->
                val latest = list.maxBy { it.time.toEpochMilli() }
                DailyBloodGlucose(
                    readingCount = list.size,
                    latestMgDl = latest.level.inMillimolesPerLiter * MG_DL_PER_MMOL_L
                )
            }
    }

    /**
     * Sleep sessions are anchored to the local wake-up date (endTime in zone) so an
     * overnight sleep from 11 PM to 7 AM counts toward the morning it finishes.
     */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readSleepHoursByWakeDate(
        manager: HealthConnectManager,
        startDate: LocalDate,
        endDate: LocalDate,
        zone: ZoneId
    ): Map<Long, Double> {
        val queryStart = startDate.minusDays(1).atStartOfDay(zone).toInstant()
        val queryEnd = endDate.plusDays(1).atStartOfDay(zone).toInstant()
        val records = readAllPages(SleepSessionRecord::class.java, queryStart, queryEnd)
        if (records.isEmpty()) return emptyMap()

        val sessionsByWakeDate = records
            .groupBy { record ->
                val endZone = record.endZoneOffset ?: zone
                record.endTime.atZone(endZone).toLocalDate()
            }
            .filterKeys { wakeDate -> !wakeDate.isBefore(startDate) && !wakeDate.isAfter(endDate) }

        val hoursByDate = mutableMapOf<Long, Double>()
        for ((wakeDate, daySessions) in sessionsByWakeDate) {
            val minStart = daySessions.minOf { it.startTime }
            val maxEnd = daySessions.maxOf { it.endTime }
            if (!maxEnd.isAfter(minStart)) continue

            val durationMillis = try {
                val filter = TimeInstantRangeFilter.Builder()
                    .setStartTime(minStart)
                    .setEndTime(maxEnd)
                    .build()
                val req = AggregateRecordsRequest.Builder<Long>(filter)
                    .addAggregationType(SleepSessionRecord.SLEEP_DURATION_TOTAL)
                    .build()
                aggregateSingle(manager, req).get(SleepSessionRecord.SLEEP_DURATION_TOTAL)
            } catch (_: Exception) {
                null
            } ?: HealthConnectEvaluator.mergedDurationMillis(
                daySessions.map { it.startTime.toEpochMilli() to it.endTime.toEpochMilli() }
            )

            if (durationMillis > 0L) {
                hoursByDate[wakeDate.toEpochDay()] = durationMillis / MILLIS_PER_HOUR
            }
        }
        return hoursByDate
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readNutritionData(
        manager: HealthConnectManager,
        nutritionHabits: List<Habit>,
        startDate: LocalDate,
        endDate: LocalDate,
        startInstant: Instant,
        endInstant: Instant,
        zone: ZoneId
    ): Pair<Map<Long, Int>, Map<Long, DailyNutritionTotals>> {
        val needsCounts = nutritionHabits.any { habit ->
            habit.type == HabitType.YES_NO ||
                NutritionSubtype.fromRaw(habit.healthConnectSubtype) == NutritionSubtype.ANY_LOG
        }
        val neededSubtypes = nutritionHabits
            .filter { it.type == HabitType.NUMERIC }
            .map { NutritionSubtype.fromRaw(it.healthConnectSubtype) }
            .toSet()

        val logCounts = if (needsCounts) {
            readAllPages(NutritionRecord::class.java, startInstant, endInstant)
                .groupingBy { record ->
                    val recordZone = record.startZoneOffset ?: zone
                    record.startTime.atZone(recordZone).toLocalDate().toEpochDay()
                }
                .eachCount()
        } else {
            emptyMap()
        }

        val caloriesByDay: Map<Long, Double> = if (NutritionSubtype.CALORIES_KCAL in neededSubtypes) {
            aggregateDailyPeriod(manager, startDate, endDate, NutritionRecord.ENERGY_TOTAL) { energy: Energy ->
                energy.inCalories / SMALL_CALORIES_PER_KCAL
            }
        } else emptyMap()

        val massAggregations = mutableListOf<AggregationType<Mass>>()
        if (NutritionSubtype.PROTEIN_G in neededSubtypes) massAggregations.add(NutritionRecord.PROTEIN_TOTAL)
        if (NutritionSubtype.FIBER_G in neededSubtypes) massAggregations.add(NutritionRecord.DIETARY_FIBER_TOTAL)
        if (NutritionSubtype.CARBS_G in neededSubtypes) massAggregations.add(NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL)
        if (NutritionSubtype.FAT_G in neededSubtypes) massAggregations.add(NutritionRecord.TOTAL_FAT_TOTAL)

        val proteinByDay = mutableMapOf<Long, Double>()
        val fiberByDay = mutableMapOf<Long, Double>()
        val carbsByDay = mutableMapOf<Long, Double>()
        val fatByDay = mutableMapOf<Long, Double>()

        if (massAggregations.isNotEmpty()) {
            val buckets = aggregateDailyBuckets(manager, startDate, endDate, massAggregations)
            for ((epochDay, response) in buckets) {
                if (NutritionSubtype.PROTEIN_G in neededSubtypes) {
                    response.get(NutritionRecord.PROTEIN_TOTAL)?.inGrams?.let {
                        if (it > 0.0) proteinByDay[epochDay] = it
                    }
                }
                if (NutritionSubtype.FIBER_G in neededSubtypes) {
                    response.get(NutritionRecord.DIETARY_FIBER_TOTAL)?.inGrams?.let {
                        if (it > 0.0) fiberByDay[epochDay] = it
                    }
                }
                if (NutritionSubtype.CARBS_G in neededSubtypes) {
                    response.get(NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL)?.inGrams?.let {
                        if (it > 0.0) carbsByDay[epochDay] = it
                    }
                }
                if (NutritionSubtype.FAT_G in neededSubtypes) {
                    response.get(NutritionRecord.TOTAL_FAT_TOTAL)?.inGrams?.let {
                        if (it > 0.0) fatByDay[epochDay] = it
                    }
                }
            }
        }

        val allDays = caloriesByDay.keys + proteinByDay.keys + fiberByDay.keys + carbsByDay.keys + fatByDay.keys
        val totalsByDay = allDays.associateWith { day ->
            DailyNutritionTotals(
                caloriesKcal = caloriesByDay[day] ?: 0.0,
                proteinGrams = proteinByDay[day] ?: 0.0,
                fiberGrams = fiberByDay[day] ?: 0.0,
                carbsGrams = carbsByDay[day] ?: 0.0,
                fatGrams = fatByDay[day] ?: 0.0
            )
        }

        return logCounts to totalsByDay
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T, R> aggregateDailyPeriod(
        manager: HealthConnectManager,
        startDate: LocalDate,
        endDate: LocalDate,
        aggregationType: AggregationType<T>,
        transform: (T) -> R
    ): Map<Long, R> {
        val responses = aggregateDailyBuckets(manager, startDate, endDate, listOf(aggregationType))
        val mapped = mutableMapOf<Long, R>()
        for ((epochDay, response) in responses) {
            val value = response.get(aggregationType) ?: continue
            mapped[epochDay] = transform(value)
        }
        return mapped
    }

    private interface DayAggregationLookup<T> {
        fun get(type: AggregationType<T>): T?
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T> aggregateDailyBuckets(
        manager: HealthConnectManager,
        startDate: LocalDate,
        endDate: LocalDate,
        aggregationTypes: List<AggregationType<T>>
    ): Map<Long, DayAggregationLookup<T>> {
        val rangeFilter = LocalTimeRangeFilter.Builder()
            .setStartTime(startDate.atStartOfDay())
            .setEndTime(endDate.plusDays(1).atStartOfDay())
            .build()
        val requestBuilder = AggregateRecordsRequest.Builder<T>(rangeFilter)
        for (type in aggregationTypes) {
            requestBuilder.addAggregationType(type)
        }
        val groupRequest = requestBuilder.build()

        return try {
            val buckets = aggregateByPeriod(manager, groupRequest)
            buckets.associate { bucket ->
                bucket.startTime.toLocalDate().toEpochDay() to object : DayAggregationLookup<T> {
                    override fun get(type: AggregationType<T>): T? = bucket.get(type)
                }
            }
        } catch (sec: SecurityException) {
            throw sec
        } catch (hc: HealthConnectException) {
            if (hc.errorCode == HealthConnectException.ERROR_SECURITY) throw hc
            aggregatePerDayFallback(manager, startDate, endDate, aggregationTypes)
        } catch (_: Exception) {
            aggregatePerDayFallback(manager, startDate, endDate, aggregationTypes)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T> aggregatePerDayFallback(
        manager: HealthConnectManager,
        startDate: LocalDate,
        endDate: LocalDate,
        aggregationTypes: List<AggregationType<T>>
    ): Map<Long, DayAggregationLookup<T>> {
        val out = mutableMapOf<Long, DayAggregationLookup<T>>()
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val dayFilter = LocalTimeRangeFilter.Builder()
                .setStartTime(cursor.atStartOfDay())
                .setEndTime(cursor.plusDays(1).atStartOfDay())
                .build()
            val reqBuilder = AggregateRecordsRequest.Builder<T>(dayFilter)
            for (type in aggregationTypes) {
                reqBuilder.addAggregationType(type)
            }
            val response = aggregateSingle(manager, reqBuilder.build())
            out[cursor.toEpochDay()] = object : DayAggregationLookup<T> {
                override fun get(type: AggregationType<T>): T? = response.get(type)
            }
            cursor = cursor.plusDays(1)
        }
        return out
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T> aggregateByPeriod(
        manager: HealthConnectManager,
        request: AggregateRecordsRequest<T>
    ): List<AggregateRecordsGroupedByPeriodResponse<T>> =
        suspendCancellableCoroutine { continuation ->
            manager.aggregateGroupByPeriod(
                request,
                Period.ofDays(1),
                Dispatchers.IO.asExecutor(),
                object : OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<T>>, HealthConnectException> {
                    override fun onResult(result: List<AggregateRecordsGroupedByPeriodResponse<T>>) {
                        if (continuation.isActive) {
                            continuation.resume(result)
                        }
                    }

                    override fun onError(error: HealthConnectException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(error)
                        }
                    }
                }
            )
        }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T> aggregateSingle(
        manager: HealthConnectManager,
        request: AggregateRecordsRequest<T>
    ): AggregateRecordsResponse<T> = suspendCancellableCoroutine { continuation ->
        manager.aggregate(
            request,
            Dispatchers.IO.asExecutor(),
            object : OutcomeReceiver<AggregateRecordsResponse<T>, HealthConnectException> {
                override fun onResult(result: AggregateRecordsResponse<T>) {
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }

                override fun onError(error: HealthConnectException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
            }
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T : Record> readAllPages(
        recordClass: Class<T>,
        start: Instant,
        end: Instant
    ): List<T> {
        val manager = appContext.getSystemService(HealthConnectManager::class.java)
            ?: return emptyList()
        val timeFilter = TimeInstantRangeFilter.Builder()
            .setStartTime(start)
            .setEndTime(end)
            .build()

        val all = mutableListOf<T>()
        var pageToken: Long? = null

        do {
            val builder = ReadRecordsRequestUsingFilters.Builder(recordClass)
                .setTimeRangeFilter(timeFilter)
                .setPageSize(1000)
            if (pageToken != null) {
                builder.setPageToken(pageToken)
            }

            val response = readPage(manager, builder.build())
            all.addAll(response.records)
            val next = response.nextPageToken
            pageToken = if (next > 0L) next else null
        } while (pageToken != null)

        return all
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T : Record> readPage(
        manager: HealthConnectManager,
        request: ReadRecordsRequestUsingFilters<T>
    ): ReadRecordsResponse<T> = suspendCancellableCoroutine { continuation ->
        val executor = Dispatchers.IO.asExecutor()
        manager.readRecords(
            request,
            executor,
            object : OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException> {
                override fun onResult(result: ReadRecordsResponse<T>) {
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }

                override fun onError(error: HealthConnectException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
            }
        )
    }

    /**
     * Isolated helper so Android 14/15 devices without SDK extension 15+ never resolve
     * MindfulnessSessionRecord at class-load time.
     */
    private object MindfulnessReader {
        @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        suspend fun readMinutesByDate(
            syncManager: HealthConnectHabitSyncManager,
            manager: HealthConnectManager,
            startDate: LocalDate,
            endDate: LocalDate,
            startInstant: Instant,
            endInstant: Instant,
            zone: ZoneId
        ): Map<Long, Double> {
            val aggregated = try {
                syncManager.aggregateDailyPeriod(
                    manager = manager,
                    startDate = startDate,
                    endDate = endDate,
                    aggregationType = MindfulnessSessionRecord.MINDFULNESS_DURATION_TOTAL
                ) { millis -> millis / MILLIS_PER_MINUTE }
            } catch (_: Exception) {
                emptyMap()
            }
            if (aggregated.isNotEmpty()) return aggregated

            val records = syncManager.readAllPages(MindfulnessSessionRecord::class.java, startInstant, endInstant)
            if (records.isEmpty()) return emptyMap()
            return records
                .groupBy { record ->
                    val recordZone = record.startZoneOffset ?: zone
                    record.startTime.atZone(recordZone).toLocalDate().toEpochDay()
                }
                .mapValues { (_, dayRecords) ->
                    val intervals = dayRecords.map {
                        it.startTime.toEpochMilli() to it.endTime.toEpochMilli()
                    }
                    HealthConnectEvaluator.mergedDurationMillis(intervals) / MILLIS_PER_MINUTE
                }
                .filterValues { it > 0.0 }
        }
    }

    companion object {
        private const val THROTTLE_MILLIS = 60_000L
        private const val SMALL_CALORIES_PER_KCAL = 1000.0
        private const val METERS_PER_MILE = 1609.344
        private const val US_FL_OZ_PER_LITER = 33.8140227
        private const val MILLIS_PER_MINUTE = 60_000.0
        private const val MILLIS_PER_HOUR = 3_600_000.0
        private const val MG_DL_PER_MMOL_L = 18.0182

        fun mapExerciseSessionType(exerciseType: Int): Set<WorkoutSubtype> {
            return when (exerciseType) {
                ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING -> setOf(WorkoutSubtype.WALKING)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING,
                ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING_TREADMILL -> setOf(WorkoutSubtype.RUNNING)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING,
                ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING_STATIONARY -> setOf(WorkoutSubtype.BIKING)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_STRENGTH_TRAINING,
                ExerciseSessionType.EXERCISE_SESSION_TYPE_WEIGHTLIFTING -> setOf(WorkoutSubtype.STRENGTH_TRAINING)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_YOGA -> setOf(WorkoutSubtype.YOGA)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_POOL,
                ExerciseSessionType.EXERCISE_SESSION_TYPE_SWIMMING_OPEN_WATER -> setOf(WorkoutSubtype.SWIMMING)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_HIKING -> setOf(WorkoutSubtype.HIKING)
                ExerciseSessionType.EXERCISE_SESSION_TYPE_STRETCHING -> setOf(WorkoutSubtype.STRETCHING)
                else -> emptySet()
            }
        }
    }
}
