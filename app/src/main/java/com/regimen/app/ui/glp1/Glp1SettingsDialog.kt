package com.regimen.app.ui.glp1

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.regimen.app.data.Glp1Settings
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.Glp1Compound
import com.regimen.app.data.model.InjectionSite
import com.regimen.app.healthconnect.HealthConnectSourceOption

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Glp1SettingsDialog(
    settings: Glp1Settings,
    medications: List<Medication>,
    availableWeightSources: List<HealthConnectSourceOption>,
    onLoadWeightSources: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        linkedMedicationId: Long?,
        activeCompound: Glp1Compound,
        targetIntervalDays: Int,
        rotationSites: List<InjectionSite>,
        weightSourcePackage: String?
    ) -> Unit
) {
    LaunchedEffect(Unit) {
        onLoadWeightSources()
    }

    var linkedMedId by remember { mutableStateOf(settings.linkedMedicationId) }
    var activeCompound by remember { mutableStateOf(settings.activeCompound) }
    var intervalDays by remember { mutableIntStateOf(settings.targetIntervalDays) }
    var weightSourcePackage by remember { mutableStateOf(settings.weightSourcePackage) }
    val selectedRotation = remember {
        mutableStateListOf<InjectionSite>().apply { addAll(settings.rotationSites) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GLP-1 Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Active compound", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Glp1Compound.entries.forEach { c ->
                        FilterChip(
                            selected = activeCompound == c,
                            onClick = { activeCompound = c },
                            label = { Text(c.displayName) }
                        )
                    }
                }

                Text("Target shot interval (days)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 4, 5, 6, 7, 10, 14).forEach { days ->
                        FilterChip(
                            selected = intervalDays == days,
                            onClick = { intervalDays = days },
                            label = { Text("${days}d") }
                        )
                    }
                }

                if (medications.isNotEmpty()) {
                    Text("Linked Regimen medication", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = linkedMedId == null,
                            onClick = { linkedMedId = null },
                            label = { Text("None") }
                        )
                        medications.filter { it.isActive }.forEach { med ->
                            FilterChip(
                                selected = linkedMedId == med.id,
                                onClick = { linkedMedId = med.id },
                                label = { Text(med.name) }
                            )
                        }
                    }
                }

                Text("Site rotation cycle", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    InjectionSite.entries.filter { it != InjectionSite.OTHER }.forEach { site ->
                        val isIn = site in selectedRotation
                        FilterChip(
                            selected = isIn,
                            onClick = {
                                if (isIn && selectedRotation.size > 1) {
                                    selectedRotation.remove(site)
                                } else if (!isIn) {
                                    selectedRotation.add(site)
                                }
                            },
                            label = { Text(site.shortLabel) }
                        )
                    }
                }

                if (availableWeightSources.isNotEmpty()) {
                    Text("Health Connect weight source", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = weightSourcePackage == null,
                            onClick = { weightSourcePackage = null },
                            label = { Text("All sources") }
                        )
                        availableWeightSources.forEach { src ->
                            FilterChip(
                                selected = weightSourcePackage == src.packageName,
                                onClick = { weightSourcePackage = src.packageName },
                                label = { Text(src.displayName) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        linkedMedId,
                        activeCompound,
                        intervalDays,
                        selectedRotation.toList(),
                        weightSourcePackage
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
