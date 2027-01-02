package com.regimen.app.ui.glp1

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.Glp1Vial
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.Glp1SupplyType
import com.regimen.app.data.model.Glp1VialStatus
import com.regimen.app.domain.Glp1DosingCalculator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private enum class VialDateTarget { RECEIVED, OPENED, BUD }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun Glp1VialEditorDialog(
    initialVial: Glp1Vial?,
    suggestedVialNumber: String,
    defaultCompound: Glp1Compound,
    onDismiss: () -> Unit,
    onSave: (Glp1Vial) -> Unit,
    onDelete: ((Long) -> Unit)? = null
) {
    val isEditing = initialVial != null
    var vialNumber by remember { mutableStateOf(initialVial?.vialNumber ?: suggestedVialNumber) }
    var supplyType by remember { mutableStateOf(initialVial?.supplyType ?: Glp1SupplyType.VIAL) }
    var compound by remember { mutableStateOf(initialVial?.compound ?: defaultCompound) }
    var blend by remember { mutableStateOf(initialVial?.blend.orEmpty()) }
    var concentrationText by remember {
        mutableStateOf(initialVial?.concentrationMgPerMl?.let { Glp1DosingCalculator.formatDoseMg(it) }.orEmpty())
    }
    var initialMgText by remember {
        mutableStateOf(initialVial?.let { Glp1DosingCalculator.formatDoseMg(it.initialMg) } ?: "60")
    }
    var remainingMgText by remember {
        mutableStateOf(initialVial?.let { Glp1DosingCalculator.formatDoseMg(it.remainingMg) } ?: "60")
    }
    var status by remember { mutableStateOf(initialVial?.status ?: Glp1VialStatus.SEALED) }
    var receivedDay by remember { mutableStateOf(initialVial?.receivedEpochDay ?: LocalDate.now().toEpochDay()) }
    var openedDay by remember { mutableStateOf(initialVial?.openedEpochDay) }
    var budDay by remember { mutableStateOf(initialVial?.budEpochDay) }
    var provider by remember { mutableStateOf(initialVial?.provider.orEmpty()) }
    var pharmacy by remember { mutableStateOf(initialVial?.pharmacy.orEmpty()) }
    var lotNumber by remember { mutableStateOf(initialVial?.lotNumber.orEmpty()) }
    var costText by remember {
        mutableStateOf(initialVial?.costAmount?.let { String.format(java.util.Locale.US, "%.2f", it) }.orEmpty())
    }
    var notes by remember { mutableStateOf(initialVial?.notes.orEmpty()) }
    var datePickerTarget by remember { mutableStateOf<VialDateTarget?>(null) }

    val dateFmt = remember { DateTimeFormatter.ISO_LOCAL_DATE }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit ${initialVial!!.vialNumber}" else "Add Vial / Pen") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = vialNumber,
                        onValueChange = { vialNumber = it },
                        label = { Text("Vial #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = concentrationText,
                        onValueChange = { concentrationText = it },
                        label = { Text("mg/mL") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Glp1SupplyType.entries.forEach { t ->
                        FilterChip(
                            selected = supplyType == t,
                            onClick = { supplyType = t },
                            label = { Text(t.displayName) }
                        )
                    }
                    Glp1VialStatus.entries.forEach { s ->
                        FilterChip(
                            selected = status == s,
                            onClick = {
                                status = s
                                if (s == Glp1VialStatus.OPEN && openedDay == null) {
                                    openedDay = LocalDate.now().toEpochDay()
                                }
                            },
                            label = { Text(s.displayName) }
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Glp1Compound.entries.forEach { c ->
                        FilterChip(
                            selected = compound == c,
                            onClick = { compound = c },
                            label = { Text(c.displayName) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = initialMgText,
                        onValueChange = {
                            initialMgText = it
                            if (!isEditing) remainingMgText = it
                        },
                        label = { Text("Initial (mg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = remainingMgText,
                        onValueChange = { remainingMgText = it },
                        label = { Text("Remaining (mg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = blend,
                    onValueChange = { blend = it },
                    label = { Text("Blend / Additive (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { datePickerTarget = VialDateTarget.RECEIVED },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Rcv: ${LocalDate.ofEpochDay(receivedDay).format(dateFmt)}", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { datePickerTarget = VialDateTarget.BUD },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            "BUD: ${budDay?.let { LocalDate.ofEpochDay(it).format(dateFmt) } ?: "Set"}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                OutlinedButton(
                    onClick = { datePickerTarget = VialDateTarget.OPENED },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Opened: ${openedDay?.let { LocalDate.ofEpochDay(it).format(dateFmt) } ?: "Not opened yet"}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = provider,
                        onValueChange = { provider = it },
                        label = { Text("Provider") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = pharmacy,
                        onValueChange = { pharmacy = it },
                        label = { Text("Pharmacy") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = lotNumber,
                        onValueChange = { lotNumber = it },
                        label = { Text("Lot #") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = costText,
                        onValueChange = { costText = it },
                        label = { Text("Cost (USD)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (e.g., Red cap)") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (isEditing && onDelete != null) {
                    TextButton(onClick = { onDelete(initialVial!!.id) }) {
                        Text("Delete Vial", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val initMg = (initialMgText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                    val remMg = remainingMgText.toDoubleOrNull() ?: initMg
                    val vial = Glp1Vial(
                        id = initialVial?.id ?: 0L,
                        vialNumber = vialNumber.trim().ifEmpty { suggestedVialNumber },
                        supplyType = supplyType,
                        compound = compound,
                        customCompoundName = initialVial?.customCompoundName,
                        blend = blend.trim().ifEmpty { null },
                        concentrationMgPerMl = concentrationText.toDoubleOrNull()?.takeIf { it > 0.0 },
                        initialMg = initMg,
                        remainingMg = remMg,
                        status = status,
                        receivedEpochDay = receivedDay,
                        openedEpochDay = openedDay,
                        budEpochDay = budDay,
                        provider = provider.trim().ifEmpty { null },
                        pharmacy = pharmacy.trim().ifEmpty { null },
                        lotNumber = lotNumber.trim().ifEmpty { null },
                        costAmount = costText.toDoubleOrNull()?.takeIf { it >= 0.0 },
                        costCurrency = initialVial?.costCurrency ?: "USD",
                        notes = notes.trim().ifEmpty { null },
                        createdAt = initialVial?.createdAt ?: System.currentTimeMillis()
                    )
                    onSave(vial)
                }
            ) {
                Text(if (isEditing) "Save" else "Add Vial")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    datePickerTarget?.let { target ->
        val existingEpochDay = when (target) {
            VialDateTarget.RECEIVED -> receivedDay
            VialDateTarget.OPENED -> openedDay ?: LocalDate.now().toEpochDay()
            VialDateTarget.BUD -> budDay ?: LocalDate.now().toEpochDay()
        }
        val initialUtcMillis = LocalDate.ofEpochDay(existingEpochDay)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { datePickerTarget = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                            when (target) {
                                VialDateTarget.RECEIVED -> receivedDay = day
                                VialDateTarget.OPENED -> openedDay = day
                                VialDateTarget.BUD -> budDay = day
                            }
                        }
                        datePickerTarget = null
                    }
                ) { Text("Set Date") }
            },
            dismissButton = {
                TextButton(onClick = { datePickerTarget = null }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}
