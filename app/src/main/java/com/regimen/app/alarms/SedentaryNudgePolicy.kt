package com.regimen.app.alarms

import java.time.LocalDateTime

data class SedentaryNudgeDecision(
    val shouldNotify: Boolean,
    val inactiveHours: Int,
    val activeHoursSoFar: Int,
    val targetHours: Int
)

/**
 * Pure-Kotlin decision policy for opt-in sedentary nudges.
 * Only notifies during the configured daytime window when an Active Hours habit is still
 * incomplete, at least [minInactiveHours] consecutive completed clock hours had no qualifying
 * movement, and the cooldown window has elapsed since the previous nudge.
 */
object SedentaryNudgePolicy {
    const val DEFAULT_START_HOUR = 9
    const val DEFAULT_END_HOUR = 20
    const val DEFAULT_MIN_INACTIVE_HOURS = 2
    const val COOLDOWN_MILLIS = 2 * 60 * 60 * 1000L
    val ALLOWED_THRESHOLD_HOURS: List<Int> = listOf(2, 3)

    fun sanitizeThresholdHours(value: Int?): Int {
        return if (value != null && value in ALLOWED_THRESHOLD_HOURS) {
            value
        } else {
            DEFAULT_MIN_INACTIVE_HOURS
        }
    }

    fun evaluate(
        enabled: Boolean,
        now: LocalDateTime,
        windowStartHour: Int,
        windowEndHour: Int,
        minInactiveHours: Int,
        lastNudgeEpochMs: Long,
        nowEpochMs: Long,
        habitCompletedToday: Boolean,
        hourlyStepsToday: IntArray,
        workoutHourMaskToday: Int,
        minStepsPerHour: Int,
        includeWorkouts: Boolean,
        activeHoursSoFar: Int,
        targetHours: Int
    ): SedentaryNudgeDecision {
        val suppressed = SedentaryNudgeDecision(
            shouldNotify = false,
            inactiveHours = 0,
            activeHoursSoFar = activeHoursSoFar,
            targetHours = targetHours
        )
        if (!enabled || habitCompletedToday) return suppressed
        val safeStart = windowStartHour.coerceIn(5, 18)
        val safeEnd = windowEndHour.coerceIn(safeStart + 1, 23)
        if (now.hour < safeStart || now.hour >= safeEnd) return suppressed
        if (lastNudgeEpochMs > 0L && (nowEpochMs - lastNudgeEpochMs) < COOLDOWN_MILLIS) return suppressed

        val threshold = sanitizeThresholdHours(minInactiveHours)
        var consecutiveInactive = 0
        var h = now.hour - 1
        while (h >= safeStart) {
            val steps = if (h in hourlyStepsToday.indices) hourlyStepsToday[h] else 0
            val workoutActive = includeWorkouts && (workoutHourMaskToday and (1 shl h)) != 0
            if (steps >= minStepsPerHour || workoutActive) {
                break
            }
            consecutiveInactive += 1
            h -= 1
        }

        return SedentaryNudgeDecision(
            shouldNotify = consecutiveInactive >= threshold,
            inactiveHours = consecutiveInactive,
            activeHoursSoFar = activeHoursSoFar,
            targetHours = targetHours
        )
    }
}
