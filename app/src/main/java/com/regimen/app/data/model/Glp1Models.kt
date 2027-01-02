package com.regimen.app.data.model

enum class Glp1Compound(
    val displayName: String,
    val halfLifeDays: Double,
    val absorptionHalfLifeDays: Double,
    val defaultDosePresets: List<Double>
) {
    TIRZEPATIDE(
        displayName = "Tirzepatide",
        halfLifeDays = 5.0,
        absorptionHalfLifeDays = 0.25,
        defaultDosePresets = listOf(2.5, 5.0, 7.5, 10.0, 12.5, 15.0)
    ),
    SEMAGLUTIDE(
        displayName = "Semaglutide",
        halfLifeDays = 7.0,
        absorptionHalfLifeDays = 0.45,
        defaultDosePresets = listOf(0.25, 0.5, 1.0, 1.25, 1.5, 2.0, 2.4)
    ),
    RETATRUTIDE(
        displayName = "Retatrutide",
        halfLifeDays = 6.0,
        absorptionHalfLifeDays = 0.35,
        defaultDosePresets = listOf(1.0, 2.0, 4.0, 6.0, 8.0, 12.0)
    ),
    LIRAGLUTIDE(
        displayName = "Liraglutide",
        halfLifeDays = 0.54,
        absorptionHalfLifeDays = 0.15,
        defaultDosePresets = listOf(0.6, 1.2, 1.8, 2.4, 3.0)
    ),
    OTHER(
        displayName = "Other",
        halfLifeDays = 5.0,
        absorptionHalfLifeDays = 0.25,
        defaultDosePresets = listOf(1.0, 2.5, 5.0, 10.0)
    );

    companion object {
        fun fromRaw(raw: String?): Glp1Compound {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return OTHER
            entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.displayName.equals(cleaned, ignoreCase = true) }?.let { return it }
            val lower = cleaned.lowercase()
            return when {
                lower.contains("tirz") || lower.contains("mounjaro") || lower.contains("zepbound") -> TIRZEPATIDE
                lower.contains("sema") || lower.contains("ozempic") || lower.contains("wegovy") -> SEMAGLUTIDE
                lower.contains("reta") -> RETATRUTIDE
                lower.contains("lira") || lower.contains("saxenda") || lower.contains("victoza") -> LIRAGLUTIDE
                else -> OTHER
            }
        }
    }
}

enum class InjectionSite(
    val csvLabel: String,
    val shortLabel: String
) {
    THIGH_LEFT("Thigh: Left", "Left Thigh"),
    THIGH_RIGHT("Thigh: Right", "Right Thigh"),
    ABDOMEN_LOWER_LEFT("Abdomen: Lower Left", "Lower Left Abd"),
    ABDOMEN_LOWER_RIGHT("Abdomen: Lower Right", "Lower Right Abd"),
    ABDOMEN_UPPER_LEFT("Abdomen: Upper Left", "Upper Left Abd"),
    ABDOMEN_UPPER_RIGHT("Abdomen: Upper Right", "Upper Right Abd"),
    ARM_LEFT("Arm: Left", "Left Arm"),
    ARM_RIGHT("Arm: Right", "Right Arm"),
    OTHER("Other", "Other");

    companion object {
        val DEFAULT_ROTATION: List<InjectionSite> = listOf(
            THIGH_LEFT,
            THIGH_RIGHT,
            ABDOMEN_LOWER_LEFT,
            ABDOMEN_LOWER_RIGHT
        )

        fun fromRaw(raw: String?): InjectionSite? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return null
            entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.csvLabel.equals(cleaned, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.shortLabel.equals(cleaned, ignoreCase = true) }?.let { return it }
            val lower = cleaned.lowercase()
            return when {
                lower.contains("thigh") && lower.contains("left") -> THIGH_LEFT
                lower.contains("thigh") && lower.contains("right") -> THIGH_RIGHT
                lower.contains("abdomen") && lower.contains("upper") && lower.contains("left") -> ABDOMEN_UPPER_LEFT
                lower.contains("abdomen") && lower.contains("upper") && lower.contains("right") -> ABDOMEN_UPPER_RIGHT
                lower.contains("abdomen") && lower.contains("left") -> ABDOMEN_LOWER_LEFT
                lower.contains("abdomen") && lower.contains("right") -> ABDOMEN_LOWER_RIGHT
                lower.contains("arm") && lower.contains("left") -> ARM_LEFT
                lower.contains("arm") && lower.contains("right") -> ARM_RIGHT
                else -> OTHER
            }
        }
    }
}

enum class InjectionPain(val displayName: String) {
    NONE("No pain"),
    MILD("Mild"),
    MODERATE("Moderate"),
    SEVERE("Severe");

    companion object {
        fun fromRaw(raw: String?): InjectionPain? {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return null
            entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.displayName.equals(cleaned, ignoreCase = true) }?.let { return it }
            val lower = cleaned.lowercase()
            return when {
                lower == "none" || lower.contains("no pain") -> NONE
                lower.contains("mild") -> MILD
                lower.contains("mod") -> MODERATE
                lower.contains("sev") || lower.contains("high") -> SEVERE
                else -> null
            }
        }
    }
}

enum class Glp1SupplyType(val displayName: String) {
    VIAL("Vial"),
    PEN("Pen");

    companion object {
        fun fromRaw(raw: String?): Glp1SupplyType {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.equals("pen", ignoreCase = true)) return PEN
            return VIAL
        }
    }
}

enum class Glp1VialStatus(val displayName: String) {
    SEALED("Sealed"),
    OPEN("Open"),
    EMPTY("Empty");

    companion object {
        fun fromRaw(raw: String?): Glp1VialStatus {
            val cleaned = raw?.trim().orEmpty()
            entries.firstOrNull { it.name.equals(cleaned, ignoreCase = true) }?.let { return it }
            entries.firstOrNull { it.displayName.equals(cleaned, ignoreCase = true) }?.let { return it }
            val lower = cleaned.lowercase()
            return when {
                lower.contains("empty") || lower.contains("finished") || lower.contains("done") -> EMPTY
                lower.contains("open") || lower.contains("active") || lower.contains("in use") -> OPEN
                else -> SEALED
            }
        }
    }
}
