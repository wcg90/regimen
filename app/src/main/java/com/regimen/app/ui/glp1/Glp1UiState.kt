package com.regimen.app.ui.glp1

import com.regimen.app.data.Glp1Settings
import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1ShotVialUsage
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.domain.DailyWeightPoint
import com.regimen.app.domain.Glp1CsvImportPreview
import com.regimen.app.domain.Glp1CycleSummary
import com.regimen.app.domain.Glp1PkCurve
import com.regimen.app.domain.Glp1StockpileSummary
import com.regimen.app.domain.SiteRecommendation
import com.regimen.app.domain.TitrationPhaseSummary
import com.regimen.app.healthconnect.HealthConnectSourceOption

enum class Glp1SubTab(val label: String) {
    OVERVIEW("Overview"),
    STOCKPILE("Stockpile"),
    HISTORY("History")
}

enum class Glp1ChartRange(val label: String, val days: Int?) {
    DAYS_30("30D", 30),
    DAYS_90("90D", 90),
    YEAR_1("1Y", 365),
    ALL("All", null)
}

data class Glp1ShotWithVials(
    val shot: Glp1Shot,
    val usages: List<Glp1ShotVialUsage>,
    val vialLabels: List<String>
)

data class Glp1UiState(
    val settings: Glp1Settings = Glp1Settings(),
    val activeSubTab: Glp1SubTab = Glp1SubTab.OVERVIEW,
    val selectedCompound: Glp1Compound = Glp1Compound.TIRZEPATIDE,
    val historyCompoundFilter: Glp1Compound? = null,
    val chartRange: Glp1ChartRange = Glp1ChartRange.DAYS_90,
    val showWeightOverlay: Boolean = true,
    val allVials: List<Glp1Vial> = emptyList(),
    val openVials: List<Glp1Vial> = emptyList(),
    val sealedVials: List<Glp1Vial> = emptyList(),
    val emptyVials: List<Glp1Vial> = emptyList(),
    val allShots: List<Glp1Shot> = emptyList(),
    val shotsWithVials: List<Glp1ShotWithVials> = emptyList(),
    val allUsages: List<Glp1ShotVialUsage> = emptyList(),
    val medications: List<Medication> = emptyList(),
    val availableCompounds: List<Glp1Compound> = listOf(Glp1Compound.TIRZEPATIDE),
    val currentDoseMg: Double? = null,
    val cycleSummary: Glp1CycleSummary? = null,
    val pkCurve: Glp1PkCurve = Glp1PkCurve(emptyList(), emptyList(), 0.0),
    val siteRecommendation: SiteRecommendation? = null,
    val stockpileSummary: Glp1StockpileSummary? = null,
    val titrationPhases: List<TitrationPhaseSummary> = emptyList(),
    val weightPoints: List<DailyWeightPoint> = emptyList(),
    val isHealthConnectSupported: Boolean = false,
    val hasWeightPermission: Boolean = false,
    val hasHistoryPermission: Boolean = false,
    val weightHistoryLimited: Boolean = false,
    val availableWeightSources: List<HealthConnectSourceOption> = emptyList(),
    val csvImportPreview: Glp1CsvImportPreview? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null
) {
    val activeOpenVialForCompound: Glp1Vial?
        get() = openVials.firstOrNull { it.compound == selectedCompound } ?: openVials.firstOrNull()

    val nextSuggestedVialNumber: String
        get() {
            val maxNum = allVials.mapNotNull { vial ->
                Regex("""([0-9]+)""").find(vial.vialNumber)?.value?.toIntOrNull()
            }.maxOrNull() ?: 0
            return "#${maxNum + 1}"
        }

    val needsSplitForCurrentDose: Boolean
        get() {
            val vial = activeOpenVialForCompound ?: return false
            val dose = currentDoseMg ?: return false
            return vial.remainingMg > 0.005 && vial.remainingMg + 0.005 < dose
        }
}
