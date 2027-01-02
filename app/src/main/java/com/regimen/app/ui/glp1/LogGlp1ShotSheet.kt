package com.regimen.app.ui.glp1

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.data.ShotVialAllocationInput
import com.regimen.app.data.entity.Glp1Shot
import com.regimen.app.data.entity.Glp1ShotVialUsage
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.data.model.InjectionPain
import com.regimen.app.data.model.InjectionSite
import com.regimen.app.domain.Glp1DosingCalculator
import com.regimen.app.domain.SiteRecommendation
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LogGlp1ShotSheet(
    initialShot: Glp1Shot? = null,
    initialUsages: List<Glp1ShotVialUsage> = emptyList(),
    defaultCompound: Glp1Compound = Glp1Compound.TIRZEPATIDE,
    defaultDoseMg: Double = 15.0,
    defaultTimestampMillis: Long = System.currentTimeMillis(),
    linkedMedicationId: Long? = null,
    linkedMedicationName: String? = null,
    allVials: List<Glp1Vial>,
    rotationSites: List<InjectionSite>,
    siteRecommendation: SiteRecommendation?,
    onDismiss: () -> Unit,
    onSave: (
        shot: Glp1Shot,
        allocations: List<ShotVialAllocationInput>,
        markEmptyVialIds: Set<Long>,
        syncLinkedMedication: Boolean
    ) -> Unit,
    onDelete: ((Long) -> Unit)? = null
) {
    val isEditing = initialShot != null
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val zone = ZoneId.systemDefault()

    var compound by remember { mutableStateOf(initialShot?.compound ?: defaultCompound) }
    var doseText by remember {
        mutableStateOf(
            Glp1DosingCalculator.formatDoseMg(initialShot?.doseMg ?: defaultDoseMg)
        )
    }
    var timestampMillis by remember { mutableLongStateOf(initialShot?.loggedAt ?: defaultTimestampMillis) }
    var selectedSite by remember {
        mutableStateOf(initialShot?.site ?: siteRecommendation?.suggestedSite)
    }
    var selectedPain by remember { mutableStateOf(initialShot?.pain ?: InjectionPain.NONE) }
    var notes by remember { mutableStateOf(initialShot?.notes.orEmpty()) }
    var syncLinkedMed by remember { mutableStateOf(linkedMedicationId != null || initialShot?.linkedMedicationId != null) }

    // Available non-empty vials (plus any vial already linked to an edited shot).
    val existingUsageVialIds = remember(initialUsages) { initialUsages.map { it.vialId }.toSet() }
    val selectableVials = remember(allVials, compound, existingUsageVialIds) {
        val matching = allVials.filter {
            it.id in existingUsageVialIds || (it.status != Glp1VialStatus.EMPTY && it.compound == compound)
        }
        val ordered = matching.sortedWith(
            compareBy<Glp1Vial> {
                when (it.status) {
                    Glp1VialStatus.OPEN -> 0
                    Glp1VialStatus.SEALED -> 1
                    Glp1VialStatus.EMPTY -> 2
                }
            }.thenBy { it.openedEpochDay ?: Long.MAX_VALUE }
        )
        ordered.ifEmpty { allVials.filter { it.status != Glp1VialStatus.EMPTY } }
    }

    val initialPrimaryVial = remember(initialUsages, selectableVials) {
        initialUsages.firstOrNull()?.let { u -> allVials.firstOrNull { it.id == u.vialId } }
            ?: selectableVials.firstOrNull { it.status == Glp1VialStatus.OPEN }
            ?: selectableVials.firstOrNull()
    }
    val initialSecondaryVial = remember(initialUsages, selectableVials, initialPrimaryVial) {
        initialUsages.getOrNull(1)?.let { u -> allVials.firstOrNull { it.id == u.vialId } }
            ?: selectableVials.firstOrNull { it.id != initialPrimaryVial?.id }
    }

    var primaryVialId by remember { mutableStateOf(initialPrimaryVial?.id) }
    var secondaryVialId by remember { mutableStateOf(initialSecondaryVial?.id) }

    val parsedDoseMg = doseText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val primaryVial = selectableVials.firstOrNull { it.id == primaryVialId }
    val secondaryVial = selectableVials.firstOrNull { it.id == secondaryVialId && it.id != primaryVialId }

    val shouldAutoSuggestSplit = remember(initialUsages, initialPrimaryVial, defaultDoseMg) {
        initialUsages.size >= 2 || (
            initialUsages.isEmpty() &&
                initialPrimaryVial != null &&
                initialPrimaryVial.remainingMg > 0.005 &&
                initialPrimaryVial.remainingMg + 0.005 < defaultDoseMg
            )
    }
    var useSplitVial by remember { mutableStateOf(shouldAutoSuggestSplit) }

    var primaryMgText by remember {
        mutableStateOf(
            when {
                initialUsages.isNotEmpty() -> Glp1DosingCalculator.formatDoseMg(initialUsages.first().amountMg)
                shouldAutoSuggestSplit && initialPrimaryVial != null ->
                    Glp1DosingCalculator.formatDoseMg(initialPrimaryVial.remainingMg.coerceAtLeast(0.0))
                else -> doseText
            }
        )
    }
    var primaryUnitsText by remember {
        mutableStateOf(
            primaryMgText.toDoubleOrNull()?.let { mg ->
                Glp1DosingCalculator.u100Units(mg, initialPrimaryVial?.concentrationMgPerMl)
            }?.let { Glp1DosingCalculator.formatUnits(it) }.orEmpty()
        )
    }
    // Always unchecked by default (never auto-archive vials!).
    var markPrimaryEmpty by remember { mutableStateOf(false) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    val displayedPrimaryMg = if (useSplitVial) {
        primaryMgText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    } else {
        parsedDoseMg
    }
    val displayedSecondaryMg = if (useSplitVial) {
        Glp1DosingCalculator.roundTo2((parsedDoseMg - displayedPrimaryMg).coerceAtLeast(0.0))
    } else {
        0.0
    }

    val siteOrder = remember(rotationSites) {
        (rotationSites + InjectionSite.entries).distinct()
    }

    val dateTimeFmtDate = remember { DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault()) }
    val dateTimeFmtTime = remember { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
    val currentZdt = Instant.ofEpochMilli(timestampMillis).atZone(zone)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEditing) "Edit GLP-1 Shot" else "Log GLP-1 Shot",
                    style = MaterialTheme.typography.headlineSmall
                )
                if (isEditing && onDelete != null) {
                    TextButton(onClick = { onDelete(initialShot!!.id) }) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Compound chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Glp1Compound.entries.forEach { option ->
                    FilterChip(
                        selected = compound == option,
                        onClick = { compound = option },
                        label = { Text(option.displayName) }
                    )
                }
            }

            // Dose input + presets
            OutlinedTextField(
                value = doseText,
                onValueChange = { doseText = it },
                label = { Text("Dose (mg)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                compound.defaultDosePresets.forEach { preset ->
                    val label = Glp1DosingCalculator.formatDoseMg(preset)
                    FilterChip(
                        selected = doseText == label,
                        onClick = {
                            doseText = label
                            if (!useSplitVial) {
                                primaryMgText = label
                                primaryUnitsText = Glp1DosingCalculator.u100Units(preset, primaryVial?.concentrationMgPerMl)
                                    ?.let { Glp1DosingCalculator.formatUnits(it) }.orEmpty()
                            }
                        },
                        label = { Text("$label mg") }
                    )
                }
            }

            // Date & time buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(currentZdt.toLocalDate().format(dateTimeFmtDate))
                }
                OutlinedButton(onClick = { showTimePicker = true }) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(currentZdt.toLocalTime().format(dateTimeFmtTime))
                }
            }

            HorizontalDivider()

            // Injection site rotation
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Injection Site",
                    style = MaterialTheme.typography.titleMedium
                )
                siteRecommendation?.let { rec ->
                    val ago = rec.lastUsedDaysAgo?.let { "${it}d ago" } ?: "unused"
                    Text(
                        text = "Next: ${rec.suggestedSite.shortLabel} ($ago)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                siteOrder.forEach { site ->
                    val isSuggested = siteRecommendation?.suggestedSite == site
                    val daysAgo = siteRecommendation?.historyBySite?.get(site)?.daysSinceUsed
                    val label = buildString {
                        append(site.shortLabel)
                        if (isSuggested) append(" ★")
                        else if (daysAgo != null) append(" (${daysAgo}d)")
                    }
                    FilterChip(
                        selected = selectedSite == site,
                        onClick = { selectedSite = if (selectedSite == site) null else site },
                        label = { Text(label) }
                    )
                }
            }

            // Pain chips
            Text(
                text = "Pain",
                style = MaterialTheme.typography.titleSmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InjectionPain.entries.forEach { pain ->
                    FilterChip(
                        selected = selectedPain == pain,
                        onClick = { selectedPain = pain },
                        label = { Text(pain.displayName) }
                    )
                }
            }

            HorizontalDivider()

            // Vial & U-100 syringe calculator
            if (selectableVials.isNotEmpty()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vial & U-100 Units",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (selectableVials.size >= 2) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Split 2 vials",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Switch(
                                        checked = useSplitVial,
                                        onCheckedChange = { checked ->
                                            useSplitVial = checked
                                            if (checked && primaryVial != null) {
                                                val suggestedMg = primaryVial.remainingMg
                                                    .takeIf { it > 0.0 && it < parsedDoseMg }
                                                    ?: parsedDoseMg
                                                primaryMgText = Glp1DosingCalculator.formatDoseMg(suggestedMg)
                                                primaryUnitsText = Glp1DosingCalculator.u100Units(
                                                    suggestedMg,
                                                    primaryVial.concentrationMgPerMl
                                                )?.let { Glp1DosingCalculator.formatUnits(it) }.orEmpty()
                                                if (secondaryVialId == null || secondaryVialId == primaryVialId) {
                                                    secondaryVialId = selectableVials.firstOrNull { it.id != primaryVialId }?.id
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Primary vial chips
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilterChip(
                                selected = primaryVialId == null,
                                onClick = { primaryVialId = null },
                                label = { Text("None") }
                            )
                            selectableVials.forEach { vial ->
                                val remLabel = if (vial.remainingMg < 0.0) {
                                    "0+${Glp1DosingCalculator.formatDoseMg(vial.overfillDrawnMg)}mg"
                                } else {
                                    "${Glp1DosingCalculator.formatDoseMg(vial.remainingMg)}mg"
                                }
                                FilterChip(
                                    selected = primaryVialId == vial.id,
                                    onClick = {
                                        primaryVialId = vial.id
                                        val mg = primaryMgText.toDoubleOrNull() ?: parsedDoseMg
                                        primaryUnitsText = Glp1DosingCalculator.u100Units(mg, vial.concentrationMgPerMl)
                                            ?.let { Glp1DosingCalculator.formatUnits(it) }.orEmpty()
                                    },
                                    label = { Text("${vial.vialNumber} ($remLabel)") }
                                )
                            }
                        }

                        if (primaryVial != null) {
                            if (useSplitVial) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = primaryMgText,
                                        onValueChange = { raw ->
                                            primaryMgText = raw
                                            val mg = raw.toDoubleOrNull()
                                            if (mg != null) {
                                                primaryUnitsText = Glp1DosingCalculator.u100Units(
                                                    mg,
                                                    primaryVial.concentrationMgPerMl
                                                )?.let { Glp1DosingCalculator.formatUnits(it) }.orEmpty()
                                            }
                                        },
                                        label = { Text("${primaryVial.vialNumber} mg") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = primaryUnitsText,
                                        onValueChange = { raw ->
                                            primaryUnitsText = raw
                                            val units = raw.toDoubleOrNull()
                                            if (units != null) {
                                                val mg = Glp1DosingCalculator.mgFromU100Units(
                                                    units,
                                                    primaryVial.concentrationMgPerMl
                                                )
                                                if (mg != null) {
                                                    primaryMgText = Glp1DosingCalculator.formatDoseMg(mg)
                                                }
                                            }
                                        },
                                        label = { Text("${primaryVial.vialNumber} units") },
                                        enabled = primaryVial.concentrationMgPerMl != null,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                // Secondary vial selector
                                Text(
                                    text = "Second vial (remainder: ${Glp1DosingCalculator.formatDoseMg(displayedSecondaryMg)} mg)",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    selectableVials.filter { it.id != primaryVialId }.forEach { vial ->
                                        val units = Glp1DosingCalculator.u100Units(
                                            displayedSecondaryMg,
                                            vial.concentrationMgPerMl
                                        )
                                        FilterChip(
                                            selected = secondaryVialId == vial.id,
                                            onClick = { secondaryVialId = vial.id },
                                            label = {
                                                Text(
                                                    "${vial.vialNumber}" +
                                                        (units?.let { " • ${Glp1DosingCalculator.formatUnits(it)}u" } ?: "")
                                                )
                                            }
                                        )
                                    }
                                }

                                secondaryVial?.let { sec ->
                                    val secUnits = Glp1DosingCalculator.u100Units(displayedSecondaryMg, sec.concentrationMgPerMl)
                                    val secMl = Glp1DosingCalculator.volumeMl(displayedSecondaryMg, sec.concentrationMgPerMl)
                                    if (secUnits != null && secMl != null) {
                                        Text(
                                            text = "Draw from ${sec.vialNumber}: ${Glp1DosingCalculator.formatDoseMg(displayedSecondaryMg)} mg = ${Glp1DosingCalculator.formatUnits(secUnits)} units (${Glp1DosingCalculator.formatMl(secMl)} mL)",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            } else {
                                val units = Glp1DosingCalculator.u100Units(parsedDoseMg, primaryVial.concentrationMgPerMl)
                                val ml = Glp1DosingCalculator.volumeMl(parsedDoseMg, primaryVial.concentrationMgPerMl)
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (units != null && ml != null) {
                                            "${Glp1DosingCalculator.formatDoseMg(parsedDoseMg)} mg @ ${Glp1DosingCalculator.formatDoseMg(primaryVial.concentrationMgPerMl!!)} mg/mL = ${Glp1DosingCalculator.formatUnits(units)} units (${Glp1DosingCalculator.formatMl(ml)} mL)"
                                        } else {
                                            "Add concentration (mg/mL) to ${primaryVial.vialNumber} for U-100 unit math."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            val afterPrimary = Glp1DosingCalculator.roundTo2(primaryVial.remainingMg - displayedPrimaryMg)
                            val overfillHint = if (afterPrimary < 0.0) {
                                " (${primaryVial.vialNumber} stays Open — overfill: +${Glp1DosingCalculator.formatDoseMg(-afterPrimary)} mg)"
                            } else {
                                " (${Glp1DosingCalculator.formatDoseMg(afterPrimary)} mg est. left)"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = markPrimaryEmpty,
                                    onCheckedChange = { markPrimaryEmpty = it }
                                )
                                Text(
                                    text = "Mark ${primaryVial.vialNumber} empty after this shot$overfillHint",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            if (linkedMedicationId != null && !isEditing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sync with ${linkedMedicationName ?: "linked medication"}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Resolves scheduled dose & cancels pending reminders",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = syncLinkedMed, onCheckedChange = { syncLinkedMed = it })
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Shot notes (optional)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        if (parsedDoseMg <= 0.0) return@Button
                        val allocations = mutableListOf<ShotVialAllocationInput>()
                        if (primaryVial != null && displayedPrimaryMg > 0.0) {
                            allocations.add(
                                ShotVialAllocationInput(
                                    vialId = primaryVial.id,
                                    amountMg = displayedPrimaryMg,
                                    unitsDrawn = Glp1DosingCalculator.u100Units(
                                        displayedPrimaryMg,
                                        primaryVial.concentrationMgPerMl
                                    )
                                )
                            )
                        }
                        if (useSplitVial && secondaryVial != null && displayedSecondaryMg > 0.0) {
                            allocations.add(
                                ShotVialAllocationInput(
                                    vialId = secondaryVial.id,
                                    amountMg = displayedSecondaryMg,
                                    unitsDrawn = Glp1DosingCalculator.u100Units(
                                        displayedSecondaryMg,
                                        secondaryVial.concentrationMgPerMl
                                    )
                                )
                            )
                        }
                        val markEmpty = if (markPrimaryEmpty && primaryVial != null) {
                            setOf(primaryVial.id)
                        } else {
                            emptySet()
                        }
                        val shot = Glp1Shot(
                            id = initialShot?.id ?: 0L,
                            compound = compound,
                            customCompoundName = initialShot?.customCompoundName,
                            doseMg = parsedDoseMg,
                            loggedAt = timestampMillis,
                            site = selectedSite,
                            pain = selectedPain,
                            notes = notes.trim().ifEmpty { null },
                            linkedMedicationId = initialShot?.linkedMedicationId ?: if (syncLinkedMed) linkedMedicationId else null,
                            linkedMedLogId = initialShot?.linkedMedLogId
                        )
                        onSave(shot, allocations, markEmpty, syncLinkedMed)
                    },
                    enabled = parsedDoseMg > 0.0,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isEditing) "Save Changes" else "Log Shot")
                }
            }
        }
    }

    if (showDatePicker) {
        val initialUtcMillis = currentZdt.toLocalDate()
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val pickedUtc = pickerState.selectedDateMillis
                        if (pickedUtc != null) {
                            val newDate = Instant.ofEpochMilli(pickedUtc).atZone(ZoneOffset.UTC).toLocalDate()
                            timestampMillis = newDate.atTime(currentZdt.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
                        }
                        showDatePicker = false
                    }
                ) { Text("Set Date") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = currentZdt.hour,
            initialMinute = currentZdt.minute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select Shot Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        timestampMillis = currentZdt.toLocalDate()
                            .atTime(LocalTime.of(pickerState.hour, pickerState.minute))
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                        showTimePicker = false
                    }
                ) { Text("Set Time") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            }
        )
    }
}
