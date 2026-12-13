package com.regimen.app.data.model

enum class WorkoutSubtype(val displayName: String) {
    ANY("Any Workout"),
    WALKING("Walking"),
    RUNNING("Running"),
    BIKING("Biking"),
    STRENGTH_TRAINING("Strength Training"),
    YOGA("Yoga"),
    SWIMMING("Swimming"),
    HIKING("Hiking"),
    STRETCHING("Stretching");

    companion object {
        fun fromRaw(raw: String?): WorkoutSubtype {
            if (raw.isNullOrBlank()) return ANY
            return entries.firstOrNull { it.name == raw } ?: ANY
        }
    }
}

enum class NutritionSubtype(
    val displayName: String,
    val defaultUnit: String,
    val defaultTarget: Double
) {
    ANY_LOG("Any Logged Food", "meals", 1.0),
    CALORIES_KCAL("Calories (kcal)", "kcal", 2000.0),
    PROTEIN_G("Protein (g)", "g", 100.0),
    FIBER_G("Fiber (g)", "g", 30.0),
    CARBS_G("Carbs (g)", "g", 250.0),
    FAT_G("Fat (g)", "g", 70.0);

    companion object {
        fun fromRaw(raw: String?): NutritionSubtype {
            if (raw.isNullOrBlank()) return ANY_LOG
            return entries.firstOrNull { it.name == raw } ?: ANY_LOG
        }
    }
}
