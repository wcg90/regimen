package com.regimen.app.ui.meds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.TimeBlock

private data class ScheduleDraft(
    val id: Long = 0L,
    val timeBlock: TimeBlock = TimeBlock.MORNING,
    val timeMinutes: Int = ReminderSettings.DEFAULT_MORNING_MINUTES,
    val daysOfWeekMask: Int = DaysOfWeekMask.ALL_DAYS,
    val nagIntervalMinutes: Int = 10
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicationEditorDialog(
    initialMedication: Medication?,
    initialSchedules: List<MedSchedule>,
    reminderSettings: ReminderSettings = ReminderSettings(),
    onDismiss: () -> Unit,
    onSave: (Medication, List<MedSchedule>) -> Unit
) {
    val isEditing = initialMedication != null
    var name by remember { mutableStateOf(initialMedication?.name.orEmpty()) }
    var dosage by remember { mutableStateOf(initialMedication?.currentDosage.orEmpty()) }
    var unit by remember { mutableStateOf(initialMedication?.unit ?: "mg") }
    var isPrn by remember { mutableStateOf(initialMedication?.isPrn ?: false) }
    var isActive by remember { mutableStateOf(initialMedication?.isActive ?: true) }
    var pillCountText by remember {
        mutableStateOf(
            initialMedication?.let { MedFormatters.formatQuantity(it.pillCount) } ?: "30"
        )
    }
    var thresholdText by remember {
        mutableStateOf(
            initialMedication?.let { MedFormatters.formatQuantity(it.refillThreshold) } ?: "7"
        )
    }

    val scheduleDrafts = remember {
        mutableStateListOf<ScheduleDraft>().apply {
            if (initialSchedules.isNotEmpty()) {
                addAll(
                    initialSchedules.map {
                        ScheduleDraft(
                            id = it.id,
                            timeBlock = it.timeBlock,
                            timeMinutes = it.timeMinutes,
                            daysOfWeekMask = it.daysOfWeekMask,
                            nagIntervalMinutes = it.nagIntervalMinutes
                        )
                    }
                )
            } else if (initialMedication == null || !initialMedication.isPrn) {
                add(ScheduleDraft(timeMinutes = reminderSettings.morningTimeMinutes))
            }
        }
    }

    var editingTimeIndex by remember { mutableIntStateOf(-1) }
    var nameError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) "Edit Medication" else "Add Medication",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (nameError && it.isNotBlank()) nameError = false
                    },
                    label = { Text("Medication name") },
                    placeholder = { Text("e.g., Lisinopril") },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text("Name is required") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = dosage,
                        onValueChange = { dosage = it },
                        label = { Text("Dosage") },
                        placeholder = { Text("20") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unit") },
                        placeholder = { Text("mg") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("mg", "mcg", "mL", "IU", "tab", "cap").forEach { preset ->
                        FilterChip(
                            selected = unit.equals(preset, ignoreCase = true),
                            onClick = { unit = preset },
                            label = { Text(preset) }
                        )
                    }
                }

                if (isEditing) {
                    Text(
                        text = "Editing dosage updates future doses; past logs keep their original dosage snapshot.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = pillCountText,
                        onValueChange = { pillCountText = it },
                        label = { Text("Pill count") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = thresholdText,
                        onValueChange = { thresholdText = it },
                        label = { Text("Low threshold") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "As Needed (PRN)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Log on demand instead of fixed reminder times",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isPrn,
                        onCheckedChange = { checked ->
                            isPrn = checked
                            if (!checked && scheduleDrafts.isEmpty()) {
                                scheduleDrafts.add(
                                    ScheduleDraft(timeMinutes = reminderSettings.morningTimeMinutes)
                                )
                            }
                        }
                    )
                }

                if (isEditing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Active",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Inactive medications are hidden from Today and alarms",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isActive,
                            onCheckedChange = { isActive = it }
                        )
                    }
                }

                if (!isPrn) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Schedules",
                            style = MaterialTheme.typography.titleMedium
                        )
                        TextButton(
                            onClick = {
                                val nextBlock = TimeBlock.entries[
                                    scheduleDrafts.size % TimeBlock.entries.size
                                ]
                                scheduleDrafts.add(
                                    ScheduleDraft(
                                        timeBlock = nextBlock,
                                        timeMinutes = reminderSettings.defaultMinutesFor(nextBlock)
                                    )
                                )
                            }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Add time")
                        }
                    }

                    scheduleDrafts.forEachIndexed { index, draft ->
                        ScheduleDraftCard(
                            draft = draft,
                            reminderSettings = reminderSettings,
                            canRemove = scheduleDrafts.size > 1,
                            onUpdate = { updated -> scheduleDrafts[index] = updated },
                            onPickTime = { editingTimeIndex = index },
                            onRemove = { scheduleDrafts.removeAt(index) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) {
                        nameError = true
                        return@Button
                    }
                    val med = Medication(
                        id = initialMedication?.id ?: 0L,
                        name = trimmedName,
                        currentDosage = dosage.trim(),
                        unit = unit.trim(),
                        isPrn = isPrn,
                        pillCount = (pillCountText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
                        refillThreshold = (thresholdText.toDoubleOrNull() ?: 7.0).coerceAtLeast(0.0),
                        isActive = isActive,
                        createdAt = initialMedication?.createdAt ?: System.currentTimeMillis()
                    )
                    val schedules = if (isPrn) {
                        emptyList()
                    } else {
                        scheduleDrafts.map {
                            MedSchedule(
                                id = it.id,
                                medId = med.id,
                                timeBlock = it.timeBlock,
                                timeMinutes = it.timeMinutes,
                                daysOfWeekMask = it.daysOfWeekMask,
                                nagIntervalMinutes = it.nagIntervalMinutes
                            )
                        }
                    }
                    onSave(med, schedules)
                }
            ) {
                Text(if (isEditing) "Save Changes" else "Save Medication")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (editingTimeIndex in scheduleDrafts.indices) {
        val target = scheduleDrafts[editingTimeIndex]
        val pickerState = rememberTimePickerState(
            initialHour = target.timeMinutes / 60,
            initialMinute = target.timeMinutes % 60,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { editingTimeIndex = -1 },
            title = { Text("Select Reminder Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val minutes = pickerState.hour * 60 + pickerState.minute
                        val derivedBlock = reminderSettings.deriveTimeBlock(minutes)
                        scheduleDrafts[editingTimeIndex] = target.copy(
                            timeBlock = derivedBlock,
                            timeMinutes = minutes
                        )
                        editingTimeIndex = -1
                    }
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTimeIndex = -1 }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleDraftCard(
    draft: ScheduleDraft,
    reminderSettings: ReminderSettings,
    canRemove: Boolean,
    onUpdate: (ScheduleDraft) -> Unit,
    onPickTime: () -> Unit,
    onRemove: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                KeepStyleTimeSelector(
                    selectedLabel = "${draft.timeBlock.displayName} • ${MedFormatters.formatMinutesOfDay(draft.timeMinutes)}",
                    reminderSettings = reminderSettings,
                    allowAnytime = false,
                    onSelectBlockPreset = { block, mins ->
                        onUpdate(draft.copy(timeBlock = block, timeMinutes = mins))
                    },
                    onPickCustomTime = onPickTime,
                    modifier = Modifier.weight(1f)
                )
                if (canRemove) {
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Remove schedule",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TimeBlock.entries.forEach { block ->
                    FilterChip(
                        selected = draft.timeBlock == block,
                        onClick = {
                            val currentDefault = reminderSettings.defaultMinutesFor(draft.timeBlock)
                            val updatedTime = if (draft.id == 0L &&
                                (draft.timeMinutes == currentDefault ||
                                    draft.timeMinutes == draft.timeBlock.defaultTimeMinutes)
                            ) {
                                reminderSettings.defaultMinutesFor(block)
                            } else {
                                draft.timeMinutes
                            }
                            onUpdate(draft.copy(timeBlock = block, timeMinutes = updatedTime))
                        },
                        label = { Text(block.displayName) }
                    )
                }
            }

            Text(
                text = "Days",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DaysOfWeekMask.orderedDays.forEach { day ->
                    val selected = DaysOfWeekMask.contains(draft.daysOfWeekMask, day)
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdate(
                                draft.copy(
                                    daysOfWeekMask = DaysOfWeekMask.toggle(
                                        draft.daysOfWeekMask,
                                        day
                                    )
                                )
                            )
                        },
                        label = { Text(DaysOfWeekMask.singleCharLabel(day)) }
                    )
                }
            }

            Text(
                text = "Persistent nag interval (up to 4 reminders)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(0 to "Off", 5 to "5m", 10 to "10m", 15 to "15m", 30 to "30m")
                    .forEach { (minutes, label) ->
                        FilterChip(
                            selected = draft.nagIntervalMinutes == minutes,
                            onClick = { onUpdate(draft.copy(nagIntervalMinutes = minutes)) },
                            label = { Text(label) }
                        )
                    }
            }
        }
    }
}
