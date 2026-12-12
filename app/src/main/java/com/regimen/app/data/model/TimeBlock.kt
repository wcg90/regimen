package com.regimen.app.data.model

enum class TimeBlock(
    val displayName: String,
    val defaultTimeMinutes: Int,
    val sortOrder: Int
) {
    MORNING("Morning", 8 * 60, 0),
    AFTERNOON("Afternoon", 13 * 60, 1),
    EVENING("Evening", 18 * 60, 2),
    BEDTIME("Bedtime", 22 * 60, 3)
}
