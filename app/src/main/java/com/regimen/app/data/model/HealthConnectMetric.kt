package com.regimen.app.data.model

enum class HealthConnectMetric(val displayName: String) {
    NONE("None"),
    MINDFULNESS("Mindfulness / Meditation"),
    WORKOUT("Workout"),
    SLEEP("Sleep"),
    NUTRITION("Nutrition"),
    HYDRATION("Hydration"),
    STEPS("Steps"),
    ACTIVE_HOURS("Active Hours"),
    DISTANCE("Distance"),
    ACTIVE_CALORIES("Active Calories"),
    FLOORS_CLIMBED("Floors Climbed"),
    WEIGHT("Weight"),
    BODY_FAT("Body Fat"),
    RESTING_HEART_RATE("Resting Heart Rate"),
    BLOOD_PRESSURE("Blood Pressure"),
    BLOOD_GLUCOSE("Blood Glucose"),
    WALK_SESSION("Walking Session");

    fun displaySummary(subtype: String? = null): String = when (this) {
        WORKOUT -> "Workout (${WorkoutSubtype.fromRaw(subtype).displayName})"
        NUTRITION -> "Nutrition (${NutritionSubtype.fromRaw(subtype).displayName})"
        ACTIVE_HOURS -> "Active Hours (${ActiveHoursSubtype.fromRaw(subtype).displayName})"
        else -> displayName
    }

    fun defaultUnitForNumeric(subtype: String? = null): String? = when (this) {
        NONE -> null
        MINDFULNESS -> "min"
        WORKOUT, WALK_SESSION -> "min"
        SLEEP -> "hrs"
        NUTRITION -> NutritionSubtype.fromRaw(subtype).defaultUnit
        HYDRATION -> "oz"
        STEPS -> "steps"
        ACTIVE_HOURS -> "hrs"
        DISTANCE -> "mi"
        ACTIVE_CALORIES -> "kcal"
        FLOORS_CLIMBED -> "floors"
        WEIGHT -> "lb"
        BODY_FAT -> "%"
        RESTING_HEART_RATE -> "bpm"
        BLOOD_PRESSURE -> "readings"
        BLOOD_GLUCOSE -> "mg/dL"
    }

    fun defaultTargetForNumeric(subtype: String? = null): Double = when (this) {
        NONE -> 1.0
        MINDFULNESS -> 10.0
        WORKOUT, WALK_SESSION -> 30.0
        SLEEP -> 7.5
        NUTRITION -> NutritionSubtype.fromRaw(subtype).defaultTarget
        HYDRATION -> 64.0
        STEPS -> 8000.0
        ACTIVE_HOURS -> 8.0
        DISTANCE -> 3.0
        ACTIVE_CALORIES -> 400.0
        FLOORS_CLIMBED -> 10.0
        WEIGHT -> 180.0
        BODY_FAT -> 20.0
        RESTING_HEART_RATE -> 65.0
        BLOOD_PRESSURE -> 1.0
        BLOOD_GLUCOSE -> 100.0
    }
}
