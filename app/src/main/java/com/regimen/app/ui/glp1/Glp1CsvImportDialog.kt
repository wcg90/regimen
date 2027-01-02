package com.regimen.app.ui.glp1

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.Medication
import com.regimen.app.domain.Glp1CsvImportPreview

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Glp1CsvImportPreviewDialog(
    preview: Glp1CsvImportPreview,
    medications: List<Medication>,
    currentLinkedMedId: Long?,
    onDismiss: () -> Unit,
    onConfirmImport: (linkToMedicationId: Long?, createWeeklyMedIfMissing: Boolean) -> Unit
) {
    val activeMeds = remember(medications) { medications.filter { it.isActive } }
    var selectedMedId by remember(currentLinkedMedId, activeMeds) {
        mutableStateOf(
            currentLinkedMedId ?: activeMeds.firstOrNull {
                val n = it.name.lowercase()
                n.contains("tirz") || n.contains("sema") || n.contains("zepbound") || n.contains("mounjaro") || n.contains("ozempic")
            }?.id
        )
    }
    var createWeeklyMed by remember(selectedMedId) { mutableStateOf(selectedMedId == null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import GLP-1 CSV Preview") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "New shots: ${preview.newShots.size}" +
                        if (preview.skippedDuplicateShotCount > 0) " (${preview.skippedDuplicateShotCount} duplicates skipped)" else "",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "New vials/pens: ${preview.newVials.size}" +
                        if (preview.skippedDuplicateVialCount > 0) " (${preview.skippedDuplicateVialCount} duplicates skipped)" else "",
                    style = MaterialTheme.typography.titleSmall
                )
                if (preview.earliestShotDate != null && preview.latestShotDate != null) {
                    Text(
                        text = "Range: ${preview.earliestShotDate} → ${preview.latestShotDate} (${preview.zoneId.id})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (preview.compoundCounts.isNotEmpty()) {
                    Text(
                        text = preview.compoundCounts.entries.joinToString(" • ") {
                            "${it.key.displayName}: ${it.value}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Weight and daily check-in columns are skipped automatically. Weight is read live from Health Connect, and each vial keeps its exact Remaining (mg) balance from the CSV.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (preview.hasChanges) {
                    if (activeMeds.isNotEmpty()) {
                        Text(
                            text = "Link active GLP-1 shots to medication:",
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = selectedMedId == null,
                                onClick = { selectedMedId = null },
                                label = { Text("None") }
                            )
                            activeMeds.forEach { med ->
                                FilterChip(
                                    selected = selectedMedId == med.id,
                                    onClick = {
                                        selectedMedId = med.id
                                        createWeeklyMed = false
                                    },
                                    label = { Text(med.name) }
                                )
                            }
                        }
                    }

                    if (selectedMedId == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = createWeeklyMed,
                                onCheckedChange = { createWeeklyMed = it }
                            )
                            Text(
                                text = "Create a linked weekly scheduled medication for reminders & widgets",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (preview.warnings.isNotEmpty()) {
                    Text(
                        text = "Warnings (${preview.warnings.size}):\n" + preview.warnings.take(4).joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmImport(selectedMedId, createWeeklyMed) },
                enabled = preview.hasChanges
            ) {
                Text(if (preview.hasChanges) "Import" else "Nothing New")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
