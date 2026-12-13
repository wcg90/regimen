package com.regimen.app.data.model

enum class HabitComparisonMode(
    val displayName: String,
    val symbol: String
) {
    AT_LEAST("At least (≥)", "≥"),
    AT_MOST("At most (≤)", "≤");

    fun isMet(value: Double, target: Double): Boolean = when (this) {
        AT_LEAST -> value >= target
        AT_MOST -> value > 0.0 && value <= target
    }

    companion object {
        fun fromRaw(raw: String?): HabitComparisonMode {
            if (raw.isNullOrBlank()) return AT_LEAST
            return entries.firstOrNull { it.name == raw } ?: AT_LEAST
        }
    }
}
