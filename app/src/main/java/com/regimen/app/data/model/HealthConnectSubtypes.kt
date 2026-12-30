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

enum class ActiveHoursSubtype(
    val displayName: String,
    val minStepsPerHour: Int,
    val includeWorkouts: Boolean
) {
    STEPS_250("250+ steps/hr (incl. workouts)", 250, true),
    STEPS_200("200+ steps/hr (incl. workouts)", 200, true),
    STEPS_150("150+ steps/hr (incl. workouts)", 150, true),
    STEPS_250_ONLY("250+ steps/hr (steps only)", 250, false);

    companion object {
        fun fromRaw(raw: String?): ActiveHoursSubtype {
            if (raw.isNullOrBlank()) return STEPS_250
            return entries.firstOrNull { it.name == raw } ?: STEPS_250
        }
    }
}
