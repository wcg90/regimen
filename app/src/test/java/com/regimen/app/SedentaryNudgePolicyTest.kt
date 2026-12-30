package com.regimen.app

import com.regimen.app.alarms.SedentaryNudgePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class SedentaryNudgePolicyTest {

    private fun eval(
        enabled: Boolean = true,
        hour: Int = 14,
        minute: Int = 10,
        windowStart: Int = 9,
        windowEnd: Int = 20,
        minInactive: Int = 2,
        lastNudgeMs: Long = 0L,
        nowMs: Long = 10 * 60 * 60 * 1000L,
        completed: Boolean = false,
        hourlySteps: IntArray = IntArray(24),
        workoutMask: Int = 0,
        minSteps: Int = 250,
        includeWorkouts: Boolean = true,
    ) = SedentaryNudgePolicy.evaluate(
        enabled = enabled,
        now = LocalDateTime.of(2026, 12, 29, hour, minute),
        windowStartHour = windowStart,
        windowEndHour = windowEnd,
        minInactiveHours = minInactive,
        lastNudgeEpochMs = lastNudgeMs,
        nowEpochMs = nowMs,
        habitCompletedToday = completed,
        hourlyStepsToday = hourlySteps,
        workoutHourMaskToday = workoutMask,
        minStepsPerHour = minSteps,
        includeWorkouts = includeWorkouts,
        activeHoursSoFar = 2,
        targetHours = 8,
    )

    @Test
    fun disabledSuppressesNudge() {
        assertFalse(eval(enabled = false).shouldNotify)
    }

    @Test
    fun completedHabitSuppressesNudge() {
        assertFalse(eval(completed = true).shouldNotify)
    }

    @Test
    fun outsideWindowSuppressesNudge() {
        assertFalse(eval(hour = 8).shouldNotify)
        assertFalse(eval(hour = 20).shouldNotify)
    }

    @Test
    fun cooldownSuppressesDuplicateNudgeWithinTwoHours() {
        val nowMs = 10 * 60 * 60 * 1000L
        assertFalse(eval(lastNudgeMs = nowMs - 60 * 60 * 1000L, nowMs = nowMs).shouldNotify)
        assertTrue(eval(lastNudgeMs = nowMs - 2 * 60 * 60 * 1000L, nowMs = nowMs).shouldNotify)
    }

    @Test
    fun triggersOnlyAfterConsecutiveInactiveHours() {
        val steps = IntArray(24)
        // At 14:10, completed hours checked backwards are 13, 12, 11...
        steps[12] = 300
        val onlyOneStill = eval(hour = 14, minInactive = 2, hourlySteps = steps)
        assertFalse(onlyOneStill.shouldNotify)
        assertEquals(1, onlyOneStill.inactiveHours)

        val twoStill = eval(hour = 15, minInactive = 2, hourlySteps = steps)
        assertTrue(twoStill.shouldNotify)
        assertEquals(2, twoStill.inactiveHours)
    }

    @Test
    fun workoutHourResetsSedentaryStreakWhenEnabled() {
        val workoutMask = 1 shl 13 // 1 PM workout with 0 steps
        assertFalse(eval(hour = 14, workoutMask = workoutMask, includeWorkouts = true).shouldNotify)
        assertTrue(eval(hour = 14, workoutMask = workoutMask, includeWorkouts = false).shouldNotify)
    }
}
