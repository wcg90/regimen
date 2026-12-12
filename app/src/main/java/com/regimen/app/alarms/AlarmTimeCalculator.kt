package com.regimen.app.alarms

import com.regimen.app.data.model.DaysOfWeekMask
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

object AlarmTimeCalculator {

    fun nextTriggerMillis(
        timeMinutes: Int,
        daysOfWeekMask: Int,
        after: ZonedDateTime
    ): Long? {
        if ((daysOfWeekMask and DaysOfWeekMask.ALL_DAYS) == 0) return null
        val safeMinutes = timeMinutes.coerceIn(0, 23 * 60 + 59)
        val hour = safeMinutes / 60
        val minute = safeMinutes % 60
        val baseDate = after.toLocalDate()

        for (offset in 0L..7L) {
            val candidateDate = baseDate.plusDays(offset)
            if (!DaysOfWeekMask.contains(daysOfWeekMask, candidateDate.dayOfWeek)) {
                continue
            }
            val candidate = candidateDate.atTime(hour, minute).atZone(after.zone)
            if (candidate.isAfter(after)) {
                return candidate.toInstant().toEpochMilli()
            }
        }
        return null
    }

    fun dayRangeMillis(
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        val start = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        return start to end
    }

    fun scheduledForDateMillis(
        date: LocalDate,
        timeMinutes: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val safeMinutes = timeMinutes.coerceIn(0, 23 * 60 + 59)
        return date.atTime(safeMinutes / 60, safeMinutes % 60)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
    }
}
