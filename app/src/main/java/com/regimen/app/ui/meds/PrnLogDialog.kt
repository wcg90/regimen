package com.regimen.app.ui.meds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.Medication
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PrnLogDialog(
    prnMedications: List<Medication>,
    scheduledMedications: List<Medication> = emptyList(),
    preselectedMedId: Long?,
    defaultDate: LocalDate = LocalDate.now(),
    onDismiss: () -> Unit,
    onConfirm: (medId: Long, quantity: Double, timestampMillis: Long) -> Unit
) {
    val allMedications = remember(prnMedications, scheduledMedications) {
        prnMedications + scheduledMedications
    }
    if (allMedications.isEmpty()) return

    var selectedMedId by remember(preselectedMedId, allMedications) {
        mutableLongStateOf(
            preselectedMedId?.takeIf { id -> allMedications.any { it.id == id } }
                ?: prnMedications.firstOrNull()?.id
                ?: scheduledMedications.first().id
        )
    }
    var quantityText by remember { mutableStateOf("1") }
    var timestampMillis by remember(defaultDate) {
        val zone = ZoneId.systemDefault()
        val nowTime = LocalTime.now(zone)
        mutableLongStateOf(
            defaultDate.atTime(nowTime).atZone(zone).toInstant().toEpochMilli()
        )
    }
    var showTimePicker by remember { mutableStateOf(false) }

    val selectedMed = allMedications.firstOrNull { it.id == selectedMedId } ?: allMedications.first()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (selectedMed.isPrn) "Log As-Needed (PRN) Dose" else "Log Off-Schedule Dose"
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (prnMedications.isNotEmpty()) {
                    Text(
                        text = if (scheduledMedications.isEmpty()) "Medication" else "As Needed (PRN)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        prnMedications.forEach { med ->
                            FilterChip(
                                selected = med.id == selectedMed.id,
                                onClick = { selectedMedId = med.id },
                                label = {
                                    val dosage = med.formattedDosage()
                                    Text(if (dosage.isNotEmpty()) "${med.name} ($dosage)" else med.name)
                                }
                            )
                        }
                    }
                }

                if (scheduledMedications.isNotEmpty()) {
                    Text(
                        text = "Scheduled (Off-Schedule / Extra)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        scheduledMedications.forEach { med ->
                            FilterChip(
                                selected = med.id == selectedMed.id,
                                onClick = { selectedMedId = med.id },
                                label = {
                                    val dosage = med.formattedDosage()
                                    Text(if (dosage.isNotEmpty()) "${med.name} ($dosage)" else med.name)
                                }
                            )
                        }
                    }
                }

                if (!selectedMed.isPrn) {
                    Text(
                        text = "Logs an extra or makeup dose without changing your recurring schedule.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it },
                    label = { Text("Quantity taken") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("0.5", "1", "2").forEach { preset ->
                        FilterChip(
                            selected = quantityText == preset,
                            onClick = { quantityText = preset },
                            label = { Text(preset) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    val datePrefix = if (defaultDate != LocalDate.now()) {
                        "${defaultDate.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))} • "
                    } else {
                        ""
                    }
                    Text("Time: $datePrefix${MedFormatters.formatEpochTime(timestampMillis)}")
                }

                Text(
                    text = "Supply after log: ${
                        MedFormatters.formatQuantity(
                            (selectedMed.pillCount - (quantityText.toDoubleOrNull() ?: 1.0))
                                .coerceAtLeast(0.0)
                        )
                    } remaining",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = (quantityText.toDoubleOrNull() ?: 1.0).coerceAtLeast(0.1)
                    onConfirm(selectedMed.id, qty, timestampMillis)
                }
            ) {
                Text("Log Dose")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showTimePicker) {
        val currentLocalTime = Instant.ofEpochMilli(timestampMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
        val pickerState = rememberTimePickerState(
            initialHour = currentLocalTime.hour,
            initialMinute = currentLocalTime.minute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Adjust Dose Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val zone = ZoneId.systemDefault()
                        timestampMillis = defaultDate
                            .atTime(LocalTime.of(pickerState.hour, pickerState.minute))
                            .atZone(zone)
                            .toInstant()
                            .toEpochMilli()
                        showTimePicker = false
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
