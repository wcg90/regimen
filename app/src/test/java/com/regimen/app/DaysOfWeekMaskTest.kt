package com.regimen.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek

class DaysOfWeekMaskTest {

    @Test
    fun weekdaysAndWeekendsMasksDoNotOverlapAndCoverAllDays() {
        assertEquals(0, DaysOfWeekMask.WEEKDAYS and DaysOfWeekMask.WEEKENDS)
        assertEquals(DaysOfWeekMask.ALL_DAYS, DaysOfWeekMask.WEEKDAYS or DaysOfWeekMask.WEEKENDS)
    }

    @Test
    fun containsChecksIndividualDaysCorrectly() {
        val mwf = DaysOfWeekMask.MONDAY or DaysOfWeekMask.WEDNESDAY or DaysOfWeekMask.FRIDAY
        assertTrue(DaysOfWeekMask.contains(mwf, DayOfWeek.MONDAY))
        assertFalse(DaysOfWeekMask.contains(mwf, DayOfWeek.TUESDAY))
        assertTrue(DaysOfWeekMask.contains(mwf, DayOfWeek.WEDNESDAY))
        assertTrue(DaysOfWeekMask.contains(mwf, DayOfWeek.FRIDAY))
        assertFalse(DaysOfWeekMask.contains(mwf, DayOfWeek.SUNDAY))
    }

    @Test
    fun toggleNeverRemovesLastRemainingDay() {
        val mondayOnly = DaysOfWeekMask.MONDAY
        assertEquals(mondayOnly, DaysOfWeekMask.toggle(mondayOnly, DayOfWeek.MONDAY))
    }

    @Test
    fun formatSummaryReturnsExpectedLabels() {
        assertEquals("Daily", DaysOfWeekMask.formatSummary(DaysOfWeekMask.ALL_DAYS))
        assertEquals("Weekdays", DaysOfWeekMask.formatSummary(DaysOfWeekMask.WEEKDAYS))
        assertEquals("Weekends", DaysOfWeekMask.formatSummary(DaysOfWeekMask.WEEKENDS))
        val mwf = DaysOfWeekMask.MONDAY or DaysOfWeekMask.WEDNESDAY or DaysOfWeekMask.FRIDAY
        assertEquals("Mon, Wed, Fri", DaysOfWeekMask.formatSummary(mwf))
    }
}
