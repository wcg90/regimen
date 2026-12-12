package com.regimen.app.ui.meds

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object MedFormatters {
    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

    fun formatMinutesOfDay(timeMinutes: Int): String {
        val safe = timeMinutes.coerceIn(0, 23 * 60 + 59)
        return LocalTime.of(safe / 60, safe % 60).format(timeFormatter)
    }

    fun formatEpochTime(epochMillis: Long): String {
        return Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(timeFormatter)
    }

    fun formatQuantity(value: Double): String {
        return if (abs(value - value.toLong()) < 0.001) {
            value.toLong().toString()
        } else {
            String.format(Locale.getDefault(), "%.1f", value)
        }
    }
}
