package com.regimen.app.healthconnect

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import java.time.LocalDate
import kotlin.math.roundToInt

data class HcWeightSample(
    val date: LocalDate,
    val timeMillis: Long,
    val grams: Double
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
    const val DEFAULT_CHUNK_DAYS = 30
    private const val GRAMS_PER_KG = 1000.0
    private const val GRAMS_PER_LB = 453.59237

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

    fun evaluateForHabit(
        habit: Habit,
        date: LocalDate,
        weights: List<HcWeightSample>,
        steps: List<HcStepsSample>,
        walks: List<HcWalkSessionSample>,
        bloodPressures: List<HcBloodPressureSample> = emptyList()
    ): HcDailyEvaluation? {
        if (habit.isArchived || habit.healthConnectMetric == HealthConnectMetric.NONE) {
            return null
        }
        val epochDay = date.toEpochDay()

        return when (habit.healthConnectMetric) {
            HealthConnectMetric.NONE -> null
            HealthConnectMetric.WEIGHT -> {
                val latest = weights
                    .filter { it.date == date }
                    .maxByOrNull { it.timeMillis } ?: return null
                val numericValue = if (habit.type == HabitType.NUMERIC) {
                    val usePounds = habit.unit?.trim()?.lowercase()?.startsWith("lb") == true
                    val raw = if (usePounds) {
                        latest.grams / GRAMS_PER_LB
                    } else {
                        latest.grams / GRAMS_PER_KG
                    }
                    roundOneDecimal(raw)
                } else {
                    1.0
                }
                HcDailyEvaluation(
                    habitId = habit.id,
                    dateEpochDay = epochDay,
                    value = numericValue,
                    completed = true
                )
            }
            HealthConnectMetric.STEPS -> {
                val dailySteps = steps.filter { it.date == date }
                if (dailySteps.isEmpty()) return null
                val totalSteps = dailySteps.sumOf { it.count }.toDouble()
                val threshold = habit.targetValue ?: DEFAULT_STEPS_TARGET
                HcDailyEvaluation(
                    habitId = habit.id,
                    dateEpochDay = epochDay,
                    value = totalSteps,
                    completed = totalSteps >= threshold
                )
            }
            HealthConnectMetric.WALK_SESSION -> {
                val dailyWalks = walks.filter { it.date == date }
                if (dailyWalks.isEmpty()) return null
                if (habit.type == HabitType.NUMERIC) {
                    val totalMinutes = roundOneDecimal(dailyWalks.sumOf { it.durationMinutes })
                    val targetMinutes = habit.targetValue ?: 1.0
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = epochDay,
                        value = totalMinutes,
                        completed = totalMinutes >= targetMinutes
                    )
                } else {
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = epochDay,
                        value = 1.0,
                        completed = true
                    )
                }
            }
            HealthConnectMetric.BLOOD_PRESSURE -> {
                val dailyReadings = bloodPressures.filter { it.date == date }
                if (dailyReadings.isEmpty()) return null
                if (habit.type == HabitType.NUMERIC) {
                    val count = dailyReadings.size.toDouble()
                    val target = habit.targetValue ?: 1.0
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = epochDay,
                        value = count,
                        completed = count >= target
                    )
                } else {
                    HcDailyEvaluation(
                        habitId = habit.id,
                        dateEpochDay = epochDay,
                        value = 1.0,
                        completed = true
                    )
                }
            }
        }
    }

    fun shouldApplyHealthConnectUpdate(
        existingLog: HabitLog?,
        evaluation: HcDailyEvaluation
    ): Boolean {
        if (existingLog?.source == HabitLogSource.MANUAL) {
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
}
