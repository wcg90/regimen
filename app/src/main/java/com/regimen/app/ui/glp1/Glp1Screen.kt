package com.regimen.app.ui.glp1

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vaccines
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.domain.Glp1DosingCalculator
import com.regimen.app.domain.Glp1Pharmacokinetics
import com.regimen.app.domain.Glp1StockpileSummary
import com.regimen.app.domain.TitrationPhaseSummary
import com.regimen.app.export.GeminiShareLauncher
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Glp1Screen(
    viewModel: Glp1ViewModel,
    onRequestHealthConnectPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showMenu by remember { mutableStateOf(false) }
    var showLogSheet by remember { mutableStateOf(false) }
    var editingShot by remember { mutableStateOf<Glp1ShotWithVials?>(null) }
    var showVialEditor by remember { mutableStateOf(false) }
    var editingVial by remember { mutableStateOf<Glp1Vial?>(null) }
    var showGlp1Settings by remember { mutableStateOf(false) }
    var emptyVialsExpanded by rememberSaveable { mutableStateOf(false) }

    val csvPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.parseCsvFromUri(context, uri)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("GLP-1", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${state.selectedCompound.displayName} • ${state.settings.targetIntervalDays}d interval",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showGlp1Settings = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "GLP-1 settings")
                    }
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Import CSV") },
                            leadingIcon = { Icon(Icons.Rounded.FileUpload, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                csvPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Analyze in Gemini") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                scope.launch {
                                    val payload = viewModel.buildGlp1GeminiPayload()
                                    GeminiShareLauncher.launchGemini(context, payload)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("App Settings") },
                            leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onOpenSettings()
                            }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            if (state.activeSubTab == Glp1SubTab.STOCKPILE) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingVial = null
                        showVialEditor = true
                    },
                    icon = { Icon(Icons.Rounded.Inventory2, contentDescription = null) },
                    text = { Text("Add Vial") }
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingShot = null
                        showLogSheet = true
                    },
                    icon = { Icon(Icons.Rounded.Vaccines, contentDescription = null) },
                    text = { Text("Log Shot") }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "subtab_switcher") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    Glp1SubTab.entries.forEachIndexed { index, tab ->
                        SegmentedButton(
                            selected = state.activeSubTab == tab,
                            onClick = { viewModel.selectSubTab(tab) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = Glp1SubTab.entries.size
                            )
                        ) {
                            Text(tab.label)
                        }
                    }
                }
            }

            if (state.isBusy) {
                item(key = "busy_bar") {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            when (state.activeSubTab) {
                Glp1SubTab.OVERVIEW -> {
                    if (state.allShots.isEmpty() && state.allVials.isEmpty()) {
                        item(key = "empty_onboarding") {
                            Glp1EmptyCard(
                                onLogFirstShot = {
                                    editingShot = null
                                    showLogSheet = true
                                },
                                onImportCsv = {
                                    csvPickerLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                                }
                            )
                        }
                    } else {
                        if (state.availableCompounds.size > 1) {
                            item(key = "compound_chips") {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    state.availableCompounds.forEach { c ->
                                        FilterChip(
                                            selected = state.selectedCompound == c,
                                            onClick = { viewModel.selectCompound(c) },
                                            label = { Text(c.displayName) }
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "hero_card") {
                            Glp1HeroCard(state = state)
                        }

                        item(key = "pk_chart") {
                            Glp1LevelChartCard(
                                curve = state.pkCurve,
                                shots = state.allShots.filter { it.compound == state.selectedCompound },
                                weightPoints = state.weightPoints,
                                selectedRange = state.chartRange,
                                showWeightOverlay = state.showWeightOverlay,
                                hasWeightPermission = state.hasWeightPermission,
                                weightHistoryLimited = state.weightHistoryLimited,
                                onSelectRange = viewModel::selectChartRange,
                                onToggleWeightOverlay = viewModel::toggleWeightOverlay,
                                onRequestHealthConnectPermissions = onRequestHealthConnectPermissions
                            )
                        }

                        item(key = "recent_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Recent Shots", style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { viewModel.selectSubTab(Glp1SubTab.HISTORY) }) {
                                    Text("View All")
                                }
                            }
                        }

                        items(
                            items = state.shotsWithVials.take(5),
                            key = { "recent_${it.shot.id}" }
                        ) { item ->
                            Glp1ShotRowCard(
                                item = item,
                                onClick = {
                                    editingShot = item
                                    showLogSheet = true
                                }
                            )
                        }
                    }
                }

                Glp1SubTab.STOCKPILE -> {
                    state.stockpileSummary?.let { summary ->
                        item(key = "stockpile_summary") {
                            StockpileSummaryCard(
                                summary = summary,
                                currentDoseMg = state.currentDoseMg
                            )
                        }
                    }

                    if (state.openVials.isNotEmpty()) {
                        item(key = "open_header") {
                            Text(
                                text = "Open (${state.openVials.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        items(state.openVials, key = { "open_${it.id}" }) { vial ->
                            VialCard(
                                vial = vial,
                                currentDoseMg = state.currentDoseMg,
                                onEdit = {
                                    editingVial = vial
                                    showVialEditor = true
                                },
                                onSetStatus = { newStatus ->
                                    viewModel.setVialStatus(vial.id, newStatus)
                                }
                            )
                        }
                    }

                    if (state.sealedVials.isNotEmpty()) {
                        item(key = "sealed_header") {
                            Text(
                                text = "Sealed (${state.sealedVials.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        items(state.sealedVials, key = { "sealed_${it.id}" }) { vial ->
                            VialCard(
                                vial = vial,
                                currentDoseMg = state.currentDoseMg,
                                onEdit = {
                                    editingVial = vial
                                    showVialEditor = true
                                },
                                onSetStatus = { newStatus ->
                                    viewModel.setVialStatus(vial.id, newStatus)
                                }
                            )
                        }
                    }

                    if (state.emptyVials.isNotEmpty()) {
                        item(key = "empty_header") {
                            OutlinedCard(
                                onClick = { emptyVialsExpanded = !emptyVialsExpanded },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Empty / Finished (${state.emptyVials.size})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Icon(
                                        imageVector = if (emptyVialsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null
                                    )
                                }
                            }
                        }
                        if (emptyVialsExpanded) {
                            items(state.emptyVials, key = { "empty_${it.id}" }) { vial ->
                                VialCard(
                                    vial = vial,
                                    currentDoseMg = state.currentDoseMg,
                                    onEdit = {
                                        editingVial = vial
                                        showVialEditor = true
                                    },
                                    onSetStatus = { newStatus ->
                                        viewModel.setVialStatus(vial.id, newStatus)
                                    }
                                )
                            }
                        }
                    }
                }

                Glp1SubTab.HISTORY -> {
                    if (state.titrationPhases.isNotEmpty()) {
                        item(key = "titration_card") {
                            TitrationBreakdownCard(phases = state.titrationPhases)
                        }
                    }

                    state.stockpileSummary?.takeIf { it.spendBySource.isNotEmpty() }?.let { summary ->
                        item(key = "spend_card") {
                            SpendBreakdownCard(summary = summary)
                        }
                    }

                    item(key = "all_shots_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "All Shots (${state.shotsWithVials.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (state.availableCompounds.size > 1) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    FilterChip(
                                        selected = state.historyCompoundFilter == null,
                                        onClick = { viewModel.setHistoryCompoundFilter(null) },
                                        label = { Text("All") }
                                    )
                                    state.availableCompounds.forEach { c ->
                                        FilterChip(
                                            selected = state.historyCompoundFilter == c,
                                            onClick = { viewModel.setHistoryCompoundFilter(c) },
                                            label = { Text(c.displayName) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val filteredShots = state.shotsWithVials.filter { item ->
                        state.historyCompoundFilter == null || item.shot.compound == state.historyCompoundFilter
                    }
                    items(filteredShots, key = { "hist_${it.shot.id}" }) { item ->
                        Glp1ShotRowCard(
                            item = item,
                            onClick = {
                                editingShot = item
                                showLogSheet = true
                            }
                        )
                    }
                }
            }
        }
    }

    if (showLogSheet) {
        val linkedMedName = state.medications.firstOrNull { it.id == state.settings.linkedMedicationId }?.name
        LogGlp1ShotSheet(
            initialShot = editingShot?.shot,
            initialUsages = editingShot?.usages.orEmpty(),
            defaultCompound = state.selectedCompound,
            defaultDoseMg = state.currentDoseMg ?: 15.0,
            linkedMedicationId = state.settings.linkedMedicationId,
            linkedMedicationName = linkedMedName,
            allVials = state.allVials,
            rotationSites = state.settings.rotationSites,
            siteRecommendation = state.siteRecommendation,
            onDismiss = {
                showLogSheet = false
                editingShot = null
            },
            onSave = { shot, allocations, markEmpty, syncLinked ->
                viewModel.saveShot(shot, allocations, markEmpty, syncLinked)
                showLogSheet = false
                editingShot = null
            },
            onDelete = { shotId ->
                viewModel.deleteShot(shotId)
                showLogSheet = false
                editingShot = null
            }
        )
    }

    if (showVialEditor) {
        Glp1VialEditorDialog(
            initialVial = editingVial,
            suggestedVialNumber = state.nextSuggestedVialNumber,
            defaultCompound = state.selectedCompound,
            onDismiss = {
                showVialEditor = false
                editingVial = null
            },
            onSave = { vial ->
                viewModel.saveVial(vial)
                showVialEditor = false
                editingVial = null
            },
            onDelete = { vialId ->
                viewModel.deleteVial(vialId)
                showVialEditor = false
                editingVial = null
            }
        )
    }

    if (showGlp1Settings) {
        Glp1SettingsDialog(
            settings = state.settings,
            medications = state.medications,
            availableWeightSources = state.availableWeightSources,
            onLoadWeightSources = viewModel::loadWeightSources,
            onDismiss = { showGlp1Settings = false },
            onSave = { linkedMedId, compound, interval, rotation, sourcePkg ->
                viewModel.updateSettings(linkedMedId, compound, interval, rotation, sourcePkg)
                showGlp1Settings = false
            }
        )
    }

    state.csvImportPreview?.let { preview ->
        Glp1CsvImportPreviewDialog(
            preview = preview,
            medications = state.medications,
            currentLinkedMedId = state.settings.linkedMedicationId,
            onDismiss = viewModel::dismissCsvPreview,
            onConfirmImport = { medId, createMed ->
                viewModel.confirmCsvImport(medId, createMed)
            }
        )
    }
}

@Composable
private fun Glp1EmptyCard(
    onLogFirstShot: () -> Unit,
    onImportCsv: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Vaccines,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text("Start GLP-1 Tracking", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Log shots, track vial stockpiles & overfill, view your estimated active medication curve with Health Connect weight, or import your existing CSV history.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onClick = onLogFirstShot) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Log Shot")
                }
                OutlinedButton(onClick = onImportCsv) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Import CSV")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Glp1HeroCard(state: Glp1UiState) {
    val cycle = state.cycleSummary
    val nextDueText = cycle?.nextShotDueMillis?.let { due ->
        val diffHours = (due - System.currentTimeMillis()).toDouble() / Glp1Pharmacokinetics.MILLIS_PER_HOUR.toDouble()
        when {
            diffHours < -24 -> "Overdue ${String.format(Locale.US, "%.1f", -diffHours / 24.0)}d"
            diffHours < 0 -> "Due now"
            diffHours < 24 -> "Due in ${diffHours.toInt()}h"
            else -> "Due in ${String.format(Locale.US, "%.1f", diffHours / 24.0)}d"
        }
    } ?: "—"

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Est. Active Level",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${Glp1DosingCalculator.formatDoseMg(cycle?.currentLevelMg ?: 0.0)} mg",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(nextDueText, style = MaterialTheme.typography.titleMedium)
                    cycle?.let { c ->
                        if (c.cyclePeakMg != null && c.projectedTroughMg != null) {
                            Text(
                                text = "Peak ${Glp1DosingCalculator.formatDoseMg(c.cyclePeakMg)} • Trough ${Glp1DosingCalculator.formatDoseMg(c.projectedTroughMg)} mg",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.siteRecommendation?.let { rec ->
                    val ago = rec.lastUsedDaysAgo?.let { " • ${it}d ago" } ?: " • unused"
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "Next site: ${rec.suggestedSite.shortLabel}$ago",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                state.activeOpenVialForCompound?.let { vial ->
                    val remText = if (vial.remainingMg < 0.0) {
                        "0 mg est. (+${Glp1DosingCalculator.formatDoseMg(vial.overfillDrawnMg)} overfill)"
                    } else {
                        "${Glp1DosingCalculator.formatDoseMg(vial.remainingMg)} mg left"
                    }
                    Surface(
                        color = if (state.needsSplitForCurrentDose) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = buildString {
                                append("Open ${vial.vialNumber}: $remText")
                                if (state.needsSplitForCurrentDose) append(" • Split next shot")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.needsSplitForCurrentDose) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StockpileSummaryCard(
    summary: Glp1StockpileSummary,
    currentDoseMg: Double?
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Stockpile Summary", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol("Active mg", "${Glp1DosingCalculator.formatDoseMg(summary.activeRemainingMg)} mg")
                MetricCol(
                    "Est. Doses",
                    summary.estimatedDosesRemaining?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
                )
                MetricCol(
                    "Est. Weeks",
                    summary.estimatedWeeksRemaining?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
                )
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCol(
                    "Avg $/mg",
                    summary.overallCostPerMg?.let { Glp1DosingCalculator.formatCurrency(it) } ?: "—"
                )
                MetricCol(
                    "$/Dose${currentDoseMg?.let { " (${Glp1DosingCalculator.formatDoseMg(it)})" } ?: ""}",
                    summary.activeAvgCostPerDose?.let { Glp1DosingCalculator.formatCurrency(it) } ?: "—"
                )
                MetricCol(
                    "Est. /mo",
                    summary.estimatedMonthlyCost?.let { Glp1DosingCalculator.formatCurrency(it) } ?: "—"
                )
            }
            Text(
                text = "Total spend: ${Glp1DosingCalculator.formatCurrency(summary.totalSpentAllTime)} • ${summary.openVialCount} open, ${summary.sealedVialCount} sealed, ${summary.emptyVialCount} empty",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VialCard(
    vial: Glp1Vial,
    currentDoseMg: Double?,
    onEdit: () -> Unit,
    onSetStatus: (Glp1VialStatus) -> Unit
) {
    val today = LocalDate.now()
    val progress = if (vial.initialMg > 0.0) {
        (vial.estimatedRemainingMg / vial.initialMg).toFloat().coerceIn(0f, 1f)
    } else 0f
    val unitsForCurrentDose = currentDoseMg?.let {
        Glp1DosingCalculator.u100Units(it, vial.concentrationMgPerMl)
    }

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${vial.vialNumber} • ${vial.compoundDisplayName}" +
                            (vial.concentrationMgPerMl?.let { " (${Glp1DosingCalculator.formatDoseMg(it)} mg/mL)" } ?: ""),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val meta = listOfNotNull(
                        vial.blend,
                        vial.pharmacy,
                        vial.provider,
                        vial.lotNumber?.let { "Lot $it" }
                    ).joinToString(" • ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${vial.vialNumber}")
                }
            }

            if (vial.status != Glp1VialStatus.EMPTY) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val remainingText = if (vial.remainingMg < 0.0) {
                "0 mg est. (+${Glp1DosingCalculator.formatDoseMg(vial.overfillDrawnMg)} mg overfill drawn) / ${Glp1DosingCalculator.formatDoseMg(vial.initialMg)} mg"
            } else {
                "${Glp1DosingCalculator.formatDoseMg(vial.remainingMg)} / ${Glp1DosingCalculator.formatDoseMg(vial.initialMg)} mg"
            }
            Text(text = remainingText, style = MaterialTheme.typography.bodyMedium)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (unitsForCurrentDose != null && vial.status != Glp1VialStatus.EMPTY) {
                    VialInfoChip(
                        "${Glp1DosingCalculator.formatDoseMg(currentDoseMg)} mg = ${Glp1DosingCalculator.formatUnits(unitsForCurrentDose)} units"
                    )
                }
                vial.openedEpochDay?.let { opened ->
                    val daysOpen = ChronoUnit.DAYS.between(LocalDate.ofEpochDay(opened), today).coerceAtLeast(0L)
                    VialInfoChip("Opened ${daysOpen}d ago")
                }
                vial.budEpochDay?.let { bud ->
                    val budDate = LocalDate.ofEpochDay(bud)
                    val pastBud = budDate.isBefore(today)
                    VialInfoChip(
                        text = "BUD $budDate" + if (pastBud && vial.status != Glp1VialStatus.EMPTY) " (past)" else "",
                        isWarning = pastBud && vial.status != Glp1VialStatus.EMPTY
                    )
                }
                vial.costAmount?.let { cost ->
                    val cpm = vial.costPerMg?.let { " (${Glp1DosingCalculator.formatCurrency(it)}/mg)" }.orEmpty()
                    VialInfoChip("${Glp1DosingCalculator.formatCurrency(cost, vial.costCurrency)}$cpm")
                }
                vial.notes?.let { VialInfoChip(it) }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (vial.status) {
                    Glp1VialStatus.OPEN -> {
                        OutlinedButton(onClick = { onSetStatus(Glp1VialStatus.EMPTY) }) {
                            Text("Mark Empty")
                        }
                    }
                    Glp1VialStatus.SEALED -> {
                        FilledTonalButton(onClick = { onSetStatus(Glp1VialStatus.OPEN) }) {
                            Text("Mark Open")
                        }
                        OutlinedButton(onClick = { onSetStatus(Glp1VialStatus.EMPTY) }) {
                            Text("Mark Empty")
                        }
                    }
                    Glp1VialStatus.EMPTY -> {
                        OutlinedButton(onClick = { onSetStatus(Glp1VialStatus.OPEN) }) {
                            Text("Reopen")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VialInfoChip(text: String, isWarning: Boolean = false) {
    Surface(
        color = if (isWarning) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isWarning) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun TitrationBreakdownCard(phases: List<TitrationPhaseSummary>) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Titration Phases", style = MaterialTheme.typography.titleMedium)
            phases.forEachIndexed { idx, phase ->
                if (idx > 0) HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${phase.compound.displayName} ${Glp1DosingCalculator.formatDoseMg(phase.doseMg)} mg",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${phase.startDate} → ${phase.endDate} • ${phase.shotCount} shots (${String.format(Locale.US, "%.1f", phase.durationWeeks)}w)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (phase.weightChangeLb != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            val sign = if (phase.weightChangeLb > 0) "+" else ""
                            Text(
                                text = "$sign${String.format(Locale.US, "%.1f", phase.weightChangeLb)} lb",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (phase.weightChangeLb <= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                            )
                            phase.avgLbPerWeek?.let { rate ->
                                Text(
                                    text = "${String.format(Locale.US, "%.2f", rate)} lb/wk",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpendBreakdownCard(summary: Glp1StockpileSummary) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Spend by Pharmacy / Provider", style = MaterialTheme.typography.titleMedium)
            summary.spendBySource.forEachIndexed { idx, row ->
                if (idx > 0) HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(row.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${row.vialCount} vials • ${Glp1DosingCalculator.formatDoseMg(row.totalMg)} mg",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Glp1DosingCalculator.formatCurrency(row.totalCost), style = MaterialTheme.typography.labelLarge)
                        Text(
                            text = "${Glp1DosingCalculator.formatCurrency(row.costPerMg)}/mg",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Glp1ShotRowCard(
    item: Glp1ShotWithVials,
    onClick: () -> Unit
) {
    val shot = item.shot
    val zone = ZoneId.systemDefault()
    val zdt = Instant.ofEpochMilli(shot.loggedAt).atZone(zone)
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy • h:mm a", Locale.getDefault()) }

    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${shot.compoundDisplayName} ${Glp1DosingCalculator.formatDoseMg(shot.doseMg)} mg",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = zdt.format(dateFmt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (shot.isIncomplete) {
                    VialInfoChip("Complete site & vial", isWarning = true)
                }
                shot.site?.let { VialInfoChip(it.shortLabel) }
                shot.pain?.let { VialInfoChip(it.displayName) }
                item.vialLabels.forEach { label -> VialInfoChip(label) }
            }
            shot.notes?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun MetricCol(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}
