package com.regimen.app.alarms

import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmConstantsTest {

    @Test
    fun requestCodesAreUniqueAcrossSchedulesAndActions() {
        val codes = mutableSetOf<Int>()
        for (scheduleId in 1L..20L) {
            codes.add(AlarmConstants.primaryRequestCode(scheduleId))
            for (nag in 1..AlarmConstants.MAX_NAG_COUNT) {
                codes.add(AlarmConstants.nagRequestCode(scheduleId, nag))
            }
            codes.add(AlarmConstants.snoozeRequestCode(scheduleId))
            codes.add(AlarmConstants.takenActionRequestCode(scheduleId))
            codes.add(AlarmConstants.snoozeActionRequestCode(scheduleId))
        }
        assertEquals(20 * (1 + AlarmConstants.MAX_NAG_COUNT + 3), codes.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nagRequestCodeRejectsNagCountAboveMax() {
        AlarmConstants.nagRequestCode(1L, AlarmConstants.MAX_NAG_COUNT + 1)
    }
}
