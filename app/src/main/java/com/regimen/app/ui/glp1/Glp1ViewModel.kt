package com.regimen.app.ui.glp1

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.data.Glp1Preferences
import com.regimen.app.data.Glp1Settings
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.ShotVialAllocationInput
import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1ShotVialUsage
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.InjectionSite
import com.regimen.app.domain.DailyWeightPoint
import com.regimen.app.domain.Glp1AnalyticsCalculator
import com.regimen.app.domain.Glp1CsvImportPreview
import com.regimen.app.domain.Glp1CsvImporter
import com.regimen.app.domain.Glp1Pharmacokinetics
import com.regimen.app.domain.InjectionSiteAdvisor
import com.regimen.app.export.RegimenReportFormatter
import com.regimen.app.healthconnect.HealthConnectHabitSyncManager
import com.regimen.app.healthconnect.HealthConnectPermissions
import com.regimen.app.healthconnect.HealthConnectSourceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class Glp1ViewModel(
    private val appContext: Context,
    private val database: RegimenDatabase,
    private val repository: RegimenRepository,
    private val glp1Preferences: Glp1Preferences,
    private val healthConnectSyncManager: HealthConnectHabitSyncManager
) : ViewModel() {

    private val activeSubTabState = MutableStateFlow(Glp1SubTab.OVERVIEW)
    private val selectedCompoundOverride = MutableStateFlow<Glp1Compound?>(null)
    private val historyCompoundFilterState = MutableStateFlow<Glp1Compound?>(null)
    private val chartRangeState = MutableStateFlow(Glp1ChartRange.DAYS_90)
    private val showWeightOverlayState = MutableStateFlow(true)
    private val weightState = MutableStateFlow(WeightLoadState())
    private val availableWeightSourcesState = MutableStateFlow<List<HealthConnectSourceOption>>(emptyList())
    private val csvPreviewState = MutableStateFlow<Glp1CsvImportPreview?>(null)
    private val busyState = MutableStateFlow(false)
    private val statusMessageState = MutableStateFlow<String?>(null)

    private val dbDataFlow = combine(
        repository.observeAllGlp1Vials(),
        repository.observeAllGlp1Shots(),
        repository.observeAllGlp1ShotVialUsages(),
        repository.observeAllMedications(),
        glp1Preferences.settingsFlow
    ) { vials, shots, usages, meds, settings ->
        Glp1DbSnapshot(vials, shots, usages, meds, settings)
    }

    private val uiControlsFlow = combine(
        activeSubTabState,
        selectedCompoundOverride,
        historyCompoundFilterState,
        chartRangeState,
        showWeightOverlayState
    ) { subTab, compoundOverride, historyFilter, chartRange, showWeight ->
        Glp1UiControls(subTab, compoundOverride, historyFilter, chartRange, showWeight)
    }

    private val extraStateFlow = combine(
        weightState,
        availableWeightSourcesState,
        csvPreviewState,
        busyState,
        statusMessageState
    ) { weight, sources, preview, busy, status ->
        Glp1ExtraState(weight, sources, preview, busy, status)
    }

    val uiState: StateFlow<Glp1UiState> = combine(
        dbDataFlow,
        uiControlsFlow,
        extraStateFlow
    ) { db, controls, extra ->
        val zone = ZoneId.systemDefault()
        val nowMillis = System.currentTimeMillis()
        val shotsAsc = db.shots.sortedBy { it.loggedAt }
        val shotsDesc = shotsAsc.asReversed()
        val vialById = db.vials.associateBy { it.id }
        val usagesByShot = db.usages.groupBy { it.shotId }

        val shotsWithVials = shotsDesc.map { shot ->
            val shotUsages = usagesByShot[shot.id].orEmpty()
            val labels = shotUsages.mapNotNull { vialById[it.vialId]?.vialNumber }
            Glp1ShotWithVials(shot = shot, usages = shotUsages, vialLabels = labels)
        }

        val compounds = (shotsAsc.map { it.compound } + db.vials.map { it.compound } + db.settings.activeCompound)
            .distinct()
            .ifEmpty { listOf(Glp1Compound.TIRZEPATIDE) }

        val selectedCompound = controls.compoundOverride
            ?: shotsAsc.lastOrNull()?.compound
            ?: db.settings.activeCompound

        val currentDoseMg = shotsAsc.lastOrNull { it.compound == selectedCompound }?.doseMg
            ?: selectedCompound.defaultDosePresets.firstOrNull()

        val cycleSummary = Glp1Pharmacokinetics.summarizeCurrentCycle(
            shots = shotsAsc,
            compound = selectedCompound,
            nowMillis = nowMillis,
            targetIntervalDays = db.settings.targetIntervalDays
        )

        val rangeDays = controls.chartRange.days
        val earliestShotMillis = shotsAsc.firstOrNull { it.compound == selectedCompound }?.loggedAt
            ?: (nowMillis - 30L * Glp1Pharmacokinetics.MILLIS_PER_DAY)
        val curveStartMillis = if (rangeDays != null) {
            nowMillis - rangeDays.toLong() * Glp1Pharmacokinetics.MILLIS_PER_DAY
        } else {
            minOf(earliestShotMillis - 2L * Glp1Pharmacokinetics.MILLIS_PER_DAY, nowMillis - 30L * Glp1Pharmacokinetics.MILLIS_PER_DAY)
        }
        val stepHours = when (controls.chartRange) {
            Glp1ChartRange.DAYS_30 -> 4
            Glp1ChartRange.DAYS_90 -> 8
            Glp1ChartRange.YEAR_1 -> 24
            Glp1ChartRange.ALL -> 48
        }
        val pkCurve = Glp1Pharmacokinetics.buildCurve(
            shots = shotsAsc,
            compound = selectedCompound,
            startMillis = curveStartMillis,
            endMillis = nowMillis,
            projectionEndMillis = nowMillis + 7L * Glp1Pharmacokinetics.MILLIS_PER_DAY,
            stepHours = stepHours
        )

        val siteRecommendation = InjectionSiteAdvisor.recommendNextSite(
            shots = shotsAsc,
            rotationSites = db.settings.rotationSites,
            nowMillis = nowMillis,
            zoneId = zone
        )

        val openVials = db.vials
            .filter { it.status == Glp1VialStatus.OPEN }
            .sortedBy { it.openedEpochDay ?: Long.MAX_VALUE }
        val sealedVials = db.vials
            .filter { it.status == Glp1VialStatus.SEALED }
            .sortedWith(compareBy({ it.budEpochDay ?: Long.MAX_VALUE }, { it.receivedEpochDay ?: Long.MAX_VALUE }))
        val emptyVials = db.vials
            .filter { it.status == Glp1VialStatus.EMPTY }
            .sortedByDescending { it.openedEpochDay ?: it.receivedEpochDay ?: 0L }

        val stockpileSummary = Glp1AnalyticsCalculator.calculateStockpileSummary(
            vials = db.vials,
            currentDoseMg = currentDoseMg,
            targetIntervalDays = db.settings.targetIntervalDays
        )

        val titrationPhases = Glp1AnalyticsCalculator.calculateTitrationPhases(
            shots = shotsAsc,
            weightPoints = extra.weight.points,
            zoneId = zone
        ).asReversed()

        Glp1UiState(
            settings = db.settings,
            activeSubTab = controls.subTab,
            selectedCompound = selectedCompound,
            historyCompoundFilter = controls.historyFilter,
            chartRange = controls.chartRange,
            showWeightOverlay = controls.showWeight,
            allVials = db.vials,
            openVials = openVials,
            sealedVials = sealedVials,
            emptyVials = emptyVials,
            allShots = shotsDesc,
            shotsWithVials = shotsWithVials,
            allUsages = db.usages,
            medications = db.meds,
            availableCompounds = compounds,
            currentDoseMg = currentDoseMg,
            cycleSummary = cycleSummary,
            pkCurve = pkCurve,
            siteRecommendation = siteRecommendation,
            stockpileSummary = stockpileSummary,
            titrationPhases = titrationPhases,
            weightPoints = extra.weight.points,
            isHealthConnectSupported = extra.weight.supported,
            hasWeightPermission = extra.weight.hasWeightPermission,
            hasHistoryPermission = extra.weight.hasHistoryPermission,
            weightHistoryLimited = extra.weight.historyLimited,
            availableWeightSources = extra.sources,
            csvImportPreview = extra.preview,
            isBusy = extra.busy,
            statusMessage = extra.status
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = Glp1UiState()
    )

    init {
        refreshHealthConnectWeights()
    }

    fun selectSubTab(tab: Glp1SubTab) {
        activeSubTabState.value = tab
    }

    fun selectCompound(compound: Glp1Compound) {
        selectedCompoundOverride.value = compound
    }

    fun setHistoryCompoundFilter(compound: Glp1Compound?) {
        historyCompoundFilterState.value = compound
    }

    fun selectChartRange(range: Glp1ChartRange) {
        chartRangeState.value = range
    }

    fun toggleWeightOverlay() {
        showWeightOverlayState.value = !showWeightOverlayState.value
    }

    fun clearStatusMessage() {
        statusMessageState.value = null
    }

    fun dismissCsvPreview() {
        csvPreviewState.value = null
    }

    fun refreshHealthConnectWeights() {
        viewModelScope.launch {
            val settings = glp1Preferences.getSettings()
            val supported = HealthConnectPermissions.isSupported(appContext)
            if (!supported) {
                weightState.value = WeightLoadState(supported = false)
                return@launch
            }
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val earliestShotDate = withContext(Dispatchers.IO) {
                database.glp1Dao().getAllShots().minOfOrNull { it.loggedAt }?.let {
                    Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
                }
            }
            val startDate = minOf(earliestShotDate ?: today.minusYears(1), today.minusDays(90))
            val result = healthConnectSyncManager.readDailyWeightsLb(
                startDate = startDate,
                endDate = today,
                sourcePackage = settings.weightSourcePackage
            )
            weightState.value = WeightLoadState(
                supported = result.supported,
                hasWeightPermission = result.hasWeightPermission,
                hasHistoryPermission = result.hasHistoryPermission,
                historyLimited = result.historyLimited,
                points = result.points
            )
        }
    }

    fun loadWeightSources() {
        viewModelScope.launch {
            val sources = healthConnectSyncManager.discoverSourcesForMetric(
                metric = HealthConnectMetric.WEIGHT,
                lookbackDays = 365
            )
            availableWeightSourcesState.value = sources
        }
    }

    fun saveShot(
        shot: Glp1Shot,
        allocations: List<ShotVialAllocationInput>,
        markEmptyVialIds: Set<Long>,
        syncLinkedMedication: Boolean
    ) {
        viewModelScope.launch {
            busyState.value = true
            runCatching {
                val settings = glp1Preferences.getSettings()
                val effectiveShot = if (shot.linkedMedicationId == null && syncLinkedMedication && shot.compound == settings.activeCompound) {
                    shot.copy(linkedMedicationId = settings.linkedMedicationId)
                } else {
                    shot
                }
                repository.saveGlp1Shot(
                    shot = effectiveShot,
                    allocations = allocations,
                    markEmptyVialIds = markEmptyVialIds,
                    syncLinkedMedication = syncLinkedMedication
                )
            }.onSuccess {
                statusMessageState.value = if (shot.id == 0L) "Shot logged." else "Shot updated."
            }.onFailure { err ->
                statusMessageState.value = "Failed to save shot: ${err.message ?: "Unknown error"}"
            }
            busyState.value = false
        }
    }

    fun deleteShot(shotId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.deleteGlp1Shot(shotId)
            }.onSuccess {
                statusMessageState.value = "Shot deleted and vial balance restored."
            }.onFailure { err ->
                statusMessageState.value = "Failed to delete shot: ${err.message ?: "Unknown error"}"
            }
        }
    }

    fun saveVial(vial: Glp1Vial) {
        viewModelScope.launch {
            runCatching {
                repository.saveGlp1Vial(vial)
            }.onSuccess {
                statusMessageState.value = if (vial.id == 0L) "Added ${vial.vialNumber}." else "Updated ${vial.vialNumber}."
            }.onFailure { err ->
                statusMessageState.value = "Failed to save vial: ${err.message ?: "Unknown error"}"
            }
        }
    }

    fun setVialStatus(vialId: Long, status: Glp1VialStatus) {
        viewModelScope.launch {
            runCatching {
                repository.setGlp1VialStatus(vialId, status)
            }.onSuccess {
                statusMessageState.value = "Vial marked ${status.displayName}."
            }
        }
    }

    fun deleteVial(vialId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.deleteGlp1Vial(vialId)
            }.onSuccess {
                statusMessageState.value = "Vial deleted."
            }
        }
    }

    fun parseCsvFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyState.value = true
            statusMessageState.value = null
            runCatching {
                withContext(Dispatchers.IO) {
                    val content = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Unable to open selected CSV file")
                    val parsed = Glp1CsvImporter.parseCsv(content)
                    val existingVials = database.glp1Dao().getAllVials()
                    val existingShots = database.glp1Dao().getAllShots()
                    Glp1CsvImporter.buildImportPreview(parsed, existingVials, existingShots)
                }
            }.onSuccess { preview ->
                csvPreviewState.value = preview
            }.onFailure { err ->
                statusMessageState.value = "CSV import error: ${err.message ?: "Invalid file"}"
            }
            busyState.value = false
        }
    }

    fun confirmCsvImport(
        linkToMedicationId: Long?,
        createWeeklyMedIfMissing: Boolean
    ) {
        val preview = csvPreviewState.value ?: return
        viewModelScope.launch {
            busyState.value = true
            runCatching {
                val activeCompound = preview.newShots.maxByOrNull { it.loggedAt }?.compound
                    ?: preview.newVials.lastOrNull()?.compound
                    ?: glp1Preferences.getSettings().activeCompound
                val result = repository.importGlp1Csv(
                    preview = preview,
                    linkToMedicationId = linkToMedicationId,
                    createWeeklyMedForActiveCompound = createWeeklyMedIfMissing,
                    activeCompound = activeCompound
                )
                glp1Preferences.setGlp1TabEnabled(true)
                glp1Preferences.setActiveCompound(activeCompound)
                if (result.linkedMedicationId != null) {
                    glp1Preferences.setLinkedMedicationId(result.linkedMedicationId)
                }
                result
            }.onSuccess { result ->
                csvPreviewState.value = null
                selectedCompoundOverride.value = null
                statusMessageState.value = buildString {
                    append("Imported ${result.shotsInserted} shots and ${result.vialsInserted} vials.")
                    if (result.createdMedication) {
                        append(" Created linked weekly schedule.")
                    }
                }
                refreshHealthConnectWeights()
            }.onFailure { err ->
                statusMessageState.value = "Import failed: ${err.message ?: "Unknown error"}"
            }
            busyState.value = false
        }
    }

    fun setGlp1TabEnabled(enabled: Boolean) {
        viewModelScope.launch {
            glp1Preferences.setGlp1TabEnabled(enabled)
        }
    }

    fun updateSettings(
        linkedMedicationId: Long?,
        activeCompound: Glp1Compound,
        targetIntervalDays: Int,
        rotationSites: List<InjectionSite>,
        weightSourcePackage: String?
    ) {
        viewModelScope.launch {
            glp1Preferences.setLinkedMedicationId(linkedMedicationId)
            glp1Preferences.setActiveCompound(activeCompound)
            glp1Preferences.setTargetIntervalDays(targetIntervalDays)
            glp1Preferences.setRotationSites(rotationSites)
            glp1Preferences.setWeightSourcePackage(weightSourcePackage)
            selectedCompoundOverride.value = activeCompound
            statusMessageState.value = "GLP-1 settings saved."
            refreshHealthConnectWeights()
        }
    }

    suspend fun buildGlp1GeminiPayload(): String = withContext(Dispatchers.IO) {
        val settings = glp1Preferences.getSettings()
        val vials = database.glp1Dao().getAllVials()
        val shots = database.glp1Dao().getAllShots()
        val usages = database.glp1Dao().getAllShotVialUsages()
        val activeCompound = selectedCompoundOverride.value ?: shots.lastOrNull()?.compound ?: settings.activeCompound
        RegimenReportFormatter.formatGlp1GeminiPayload(
            activeCompound = activeCompound,
            targetIntervalDays = settings.targetIntervalDays,
            glp1Shots = shots,
            glp1Vials = vials,
            glp1Usages = usages,
            weightPoints = weightState.value.points,
            zoneId = ZoneId.systemDefault()
        )
    }

    private data class Glp1DbSnapshot(
        val vials: List<Glp1Vial>,
        val shots: List<Glp1Shot>,
        val usages: List<Glp1ShotVialUsage>,
        val meds: List<Medication>,
        val settings: Glp1Settings
    )

    private data class Glp1UiControls(
        val subTab: Glp1SubTab,
        val compoundOverride: Glp1Compound?,
        val historyFilter: Glp1Compound?,
        val chartRange: Glp1ChartRange,
        val showWeight: Boolean
    )

    private data class WeightLoadState(
        val supported: Boolean = false,
        val hasWeightPermission: Boolean = false,
        val hasHistoryPermission: Boolean = false,
        val historyLimited: Boolean = false,
        val points: List<DailyWeightPoint> = emptyList()
    )

    private data class Glp1ExtraState(
        val weight: WeightLoadState,
        val sources: List<HealthConnectSourceOption>,
        val preview: Glp1CsvImportPreview?,
        val busy: Boolean,
        val status: String?
    )

    companion object {
        fun factory(appContext: Context, container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return Glp1ViewModel(
                        appContext = appContext.applicationContext,
                        database = container.database,
                        repository = container.repository,
                        glp1Preferences = container.glp1Preferences,
                        healthConnectSyncManager = container.healthConnectSyncManager
                    ) as T
                }
            }
    }
}
