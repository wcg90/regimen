package com.regimen.app.alarms

import com.regimen.app.data.model.DaysOfWeekMask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmTimeCalculatorTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun nextTriggerSameDayWhenTimeIsInFuture() {
        val now = ZonedDateTime.of(2026, 12, 14, 7, 30, 0, 0, utc) // Monday
        val trigger = AlarmTimeCalculator.nextTriggerMillis(
            timeMinutes = 8 * 60,
            daysOfWeekMask = DaysOfWeekMask.ALL_DAYS,
            after = now
        )
        val expected = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun nextTriggerAdvancesToNextMatchingWeekday() {
        // Friday 2026-12-18 at 10:00 AM; schedule is Weekdays at 08:00 AM -> Monday 2026-12-21
        val now = ZonedDateTime.of(2026, 12, 18, 10, 0, 0, 0, utc)
        val trigger = AlarmTimeCalculator.nextTriggerMillis(
            timeMinutes = 8 * 60,
            daysOfWeekMask = DaysOfWeekMask.WEEKDAYS,
            after = now
        )
        val expected = ZonedDateTime.of(2026, 12, 21, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun nextTriggerWrapsToSameWeekdayNextWeekWhenOnlyOneDayEnabled() {
        // Monday 2026-12-14 at 08:00:00 exact -> next Monday 2026-12-21 at 08:00:00
        val now = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, utc)
        val trigger = AlarmTimeCalculator.nextTriggerMillis(
            timeMinutes = 8 * 60,
            daysOfWeekMask = DaysOfWeekMask.MONDAY,
            after = now
        )
        val expected = ZonedDateTime.of(2026, 12, 21, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun nextTriggerReturnsNullForEmptyMask() {
        val now = ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, utc)
        assertNull(AlarmTimeCalculator.nextTriggerMillis(480, 0, now))
    }
}
