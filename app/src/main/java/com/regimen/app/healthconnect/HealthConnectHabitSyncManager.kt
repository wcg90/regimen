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
import android.health.connect.datatypes.BloodPressureRecord
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.ExerciseSessionType
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.StepsRecord
import android.health.connect.datatypes.WeightRecord
import android.os.Build
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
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
    val message: String? = null
)

data class HealthConnectBackfillResult(
    val supported: Boolean,
    val habitsUpdatedCount: Int,
    val logsSyncedCount: Int,
    val daysProcessed: Int,
    val message: String
)

class HealthConnectHabitSyncManager(
    private val context: Context,
    private val database: RegimenDatabase,
    private val repository: RegimenRepository
) {
    private val appContext = context.applicationContext
    private val syncMutex = Mutex()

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
            return@withLock HealthConnectSyncResult(
                supported = true,
                updatedCount = 0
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
        if (outcome.logsSynced > 0) {
            RegimenWidgetUpdater.refreshAll(appContext)
        }
        HealthConnectSyncResult(
            supported = true,
            updatedCount = outcome.logsSynced,
            message = if (outcome.logsSynced > 0) {
                "Synced ${outcome.logsSynced} habit update(s) from Health Connect"
            } else {
                "Health Connect up to date"
            }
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
            return@withLock HealthConnectBackfillResult(
                supported = true,
                habitsUpdatedCount = 0,
                logsSyncedCount = 0,
                daysProcessed = effectiveDays,
                message = "No active habits linked to Health Connect."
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
        var totalLogsSynced = 0

        for (chunk in chunks) {
            val chunkOutcome = syncDateRange(
                habits = habits,
                startDate = chunk.startDate,
                endDate = chunk.endDate,
                zone = zone
            )
            totalLogsSynced += chunkOutcome.logsSynced
            updatedHabitIds.addAll(chunkOutcome.updatedHabitIds)
            for ((habitId, earliest) in chunkOutcome.earliestSyncedDateByHabit) {
                val existingEarliest = earliestSyncedDateByHabit[habitId]
                if (existingEarliest == null || earliest.isBefore(existingEarliest)) {
                    earliestSyncedDateByHabit[habitId] = earliest
                }
            }
        }

        for ((habitId, earliestDate) in earliestSyncedDateByHabit) {
            val earliestMillis = earliestDate.atStartOfDay(zone).toInstant().toEpochMilli()
            database.habitDao().updateCreatedAtIfEarlier(habitId, earliestMillis)
        }

        RegimenWidgetUpdater.refreshAll(appContext)

        val summary = if (totalLogsSynced > 0) {
            "Backfilled $totalLogsSynced log(s) across ${updatedHabitIds.size} habit(s) ($effectiveDays days)."
        } else {
            "No new Health Connect logs found in the last $effectiveDays days."
        }

        HealthConnectBackfillResult(
            supported = true,
            habitsUpdatedCount = updatedHabitIds.size,
            logsSyncedCount = totalLogsSynced,
            daysProcessed = effectiveDays,
            message = summary
        )
    }

    private data class RangeSyncOutcome(
        val logsSynced: Int,
        val updatedHabitIds: Set<Long>,
        val earliestSyncedDateByHabit: Map<Long, LocalDate>
    )

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun syncDateRange(
        habits: List<Habit>,
        startDate: LocalDate,
        endDate: LocalDate,
        zone: ZoneId
    ): RangeSyncOutcome {
        val startInstant = startDate.atStartOfDay(zone).toInstant()
        val endInstant = endDate.plusDays(1).atStartOfDay(zone).toInstant()

        val neededMetrics = habits.map { it.healthConnectMetric }.toSet()

        val weights = if (HealthConnectMetric.WEIGHT in neededMetrics &&
            HealthConnectPermissions.hasPermission(appContext, HealthConnectPermissions.READ_WEIGHT)
        ) {
            readWeightSamples(startInstant, endInstant, zone)
        } else {
            emptyList()
        }

        val steps = if (HealthConnectMetric.STEPS in neededMetrics &&
            HealthConnectPermissions.hasPermission(appContext, HealthConnectPermissions.READ_STEPS)
        ) {
            readAggregatedStepsSamples(startDate, endDate)
        } else {
            emptyList()
        }

        val walks = if (HealthConnectMetric.WALK_SESSION in neededMetrics &&
            HealthConnectPermissions.hasPermission(appContext, HealthConnectPermissions.READ_EXERCISE)
        ) {
            readWalkSamples(startInstant, endInstant, zone)
        } else {
            emptyList()
        }

        val bloodPressures = if (HealthConnectMetric.BLOOD_PRESSURE in neededMetrics &&
            HealthConnectPermissions.hasPermission(appContext, HealthConnectPermissions.READ_BLOOD_PRESSURE)
        ) {
            readBloodPressureSamples(startInstant, endInstant, zone)
        } else {
            emptyList()
        }

        var syncedCount = 0
        val updatedHabitIds = mutableSetOf<Long>()
        val earliestDateByHabit = mutableMapOf<Long, LocalDate>()

        for (habit in habits) {
            if (!HealthConnectPermissions.hasPermissionForMetric(appContext, habit.healthConnectMetric)) {
                continue
            }
            var cursor = startDate
            while (!cursor.isAfter(endDate)) {
                val evaluation = HealthConnectEvaluator.evaluateForHabit(
                    habit = habit,
                    date = cursor,
                    weights = weights,
                    steps = steps,
                    walks = walks,
                    bloodPressures = bloodPressures
                )
                if (evaluation != null) {
                    val applied = repository.upsertHealthConnectHabitLog(
                        habitId = evaluation.habitId,
                        dateEpochDay = evaluation.dateEpochDay,
                        value = evaluation.value,
                        completed = evaluation.completed
                    )
                    if (applied) {
                        syncedCount++
                        updatedHabitIds.add(habit.id)
                        val prevEarliest = earliestDateByHabit[habit.id]
                        if (prevEarliest == null || cursor.isBefore(prevEarliest)) {
                            earliestDateByHabit[habit.id] = cursor
                        }
                    }
                }
                cursor = cursor.plusDays(1)
            }
        }

        return RangeSyncOutcome(
            logsSynced = syncedCount,
            updatedHabitIds = updatedHabitIds,
            earliestSyncedDateByHabit = earliestDateByHabit
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readWeightSamples(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): List<HcWeightSample> {
        val records = readAllPages(WeightRecord::class.java, start, end)
        return records.map { record ->
            val recordZone = record.zoneOffset ?: zone
            val localDate = record.time.atZone(recordZone).toLocalDate()
            HcWeightSample(
                date = localDate,
                timeMillis = record.time.toEpochMilli(),
                grams = record.weight.inGrams
            )
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readAggregatedStepsSamples(
        startDate: LocalDate,
        endDate: LocalDate
    ): List<HcStepsSample> {
        val manager = appContext.getSystemService(HealthConnectManager::class.java)
            ?: return emptyList()

        val rangeFilter = LocalTimeRangeFilter.Builder()
            .setStartTime(startDate.atStartOfDay())
            .setEndTime(endDate.plusDays(1).atStartOfDay())
            .build()
        val groupRequest = AggregateRecordsRequest.Builder<Long>(rangeFilter)
            .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL)
            .build()

        return try {
            val buckets = aggregateStepsByPeriod(manager, groupRequest)
            buckets.mapNotNull { bucket ->
                val total = bucket.get(StepsRecord.STEPS_COUNT_TOTAL) ?: 0L
                if (total > 0L) {
                    HcStepsSample(
                        date = bucket.startTime.toLocalDate(),
                        count = total
                    )
                } else {
                    null
                }
            }
        } catch (sec: SecurityException) {
            throw sec
        } catch (hc: HealthConnectException) {
            if (hc.errorCode == HealthConnectException.ERROR_SECURITY) throw hc
            readAggregatedStepsPerDayFallback(manager, startDate, endDate)
        } catch (_: Exception) {
            readAggregatedStepsPerDayFallback(manager, startDate, endDate)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readAggregatedStepsPerDayFallback(
        manager: HealthConnectManager,
        startDate: LocalDate,
        endDate: LocalDate
    ): List<HcStepsSample> {
        val samples = mutableListOf<HcStepsSample>()
        var cursor = startDate
        while (!cursor.isAfter(endDate)) {
            val dayFilter = LocalTimeRangeFilter.Builder()
                .setStartTime(cursor.atStartOfDay())
                .setEndTime(cursor.plusDays(1).atStartOfDay())
                .build()
            val dayRequest = AggregateRecordsRequest.Builder<Long>(dayFilter)
                .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL)
                .build()
            val response = aggregateSteps(manager, dayRequest)
            val total = response.get(StepsRecord.STEPS_COUNT_TOTAL) ?: 0L
            if (total > 0L) {
                samples.add(HcStepsSample(date = cursor, count = total))
            }
            cursor = cursor.plusDays(1)
        }
        return samples
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun aggregateStepsByPeriod(
        manager: HealthConnectManager,
        request: AggregateRecordsRequest<Long>
    ): List<AggregateRecordsGroupedByPeriodResponse<Long>> =
        suspendCancellableCoroutine { continuation ->
            manager.aggregateGroupByPeriod(
                request,
                Period.ofDays(1),
                Dispatchers.IO.asExecutor(),
                object : OutcomeReceiver<List<AggregateRecordsGroupedByPeriodResponse<Long>>, HealthConnectException> {
                    override fun onResult(result: List<AggregateRecordsGroupedByPeriodResponse<Long>>) {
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
    private suspend fun aggregateSteps(
        manager: HealthConnectManager,
        request: AggregateRecordsRequest<Long>
    ): AggregateRecordsResponse<Long> = suspendCancellableCoroutine { continuation ->
        manager.aggregate(
            request,
            Dispatchers.IO.asExecutor(),
            object : OutcomeReceiver<AggregateRecordsResponse<Long>, HealthConnectException> {
                override fun onResult(result: AggregateRecordsResponse<Long>) {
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
    private suspend fun readWalkSamples(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): List<HcWalkSessionSample> {
        val records = readAllPages(ExerciseSessionRecord::class.java, start, end)
        return records
            .filter { it.exerciseType == ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING }
            .map { record ->
                val recordZone = record.startZoneOffset ?: zone
                val localDate = record.startTime.atZone(recordZone).toLocalDate()
                val durationMinutes = Duration.between(record.startTime, record.endTime)
                    .toMillis()
                    .coerceAtLeast(0L) / 60_000.0
                HcWalkSessionSample(
                    date = localDate,
                    durationMinutes = durationMinutes
                )
            }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun readBloodPressureSamples(
        start: Instant,
        end: Instant,
        zone: ZoneId
    ): List<HcBloodPressureSample> {
        val records = readAllPages(BloodPressureRecord::class.java, start, end)
        return records.map { record ->
            val recordZone = record.zoneOffset ?: zone
            val localDate = record.time.atZone(recordZone).toLocalDate()
            HcBloodPressureSample(
                date = localDate,
                timeMillis = record.time.toEpochMilli()
            )
        }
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

    companion object {
        private const val THROTTLE_MILLIS = 60_000L
    }
}
