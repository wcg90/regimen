package com.regimen.app.ui.habits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.ui.meds.MedFormatters

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HabitEditorDialog(
    initialHabit: Habit?,
    onDismiss: () -> Unit,
    onSave: (Habit) -> Unit
) {
    val isEditing = initialHabit != null
    var name by remember { mutableStateOf(initialHabit?.name.orEmpty()) }
    var type by remember { mutableStateOf(initialHabit?.type ?: HabitType.YES_NO) }
    var targetText by remember {
        mutableStateOf(
            initialHabit?.targetValue?.let { MedFormatters.formatQuantity(it) } ?: "8000"
        )
    }
    var unit by remember { mutableStateOf(initialHabit?.unit.orEmpty()) }
    var frequencyType by remember {
        mutableStateOf(initialHabit?.frequencyType ?: HabitFrequencyType.DAILY)
    }
    var frequencyTarget by remember {
        mutableIntStateOf(initialHabit?.frequencyTarget ?: 3)
    }
    var healthConnectMetric by remember {
        mutableStateOf(initialHabit?.healthConnectMetric ?: HealthConnectMetric.NONE)
    }
    var reminderTimeMinutes by remember { mutableStateOf(initialHabit?.reminderTimeMinutes) }
    var showTimePicker by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit Habit" else "Add Habit") },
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
                    label = { Text("Habit name") },
                    placeholder = { Text("e.g., 8,000 steps or Weigh in") },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text("Name is required") }
                    } else null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Habit type",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HabitType.entries.forEach { option ->
                        FilterChip(
                            selected = type == option,
                            onClick = { type = option },
                            label = { Text(option.displayName) }
                        )
                    }
                }

                if (type == HabitType.NUMERIC) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = targetText,
                            onValueChange = { targetText = it },
                            label = { Text("Daily target") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = unit,
                            onValueChange = { unit = it },
                            label = { Text("Unit") },
                            placeholder = { Text("steps, oz, min") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Schedule frequency",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HabitFrequencyType.entries.forEach { option ->
                        FilterChip(
                            selected = frequencyType == option,
                            onClick = { frequencyType = option },
                            label = { Text(option.displayName) }
                        )
                    }
                }

                if (frequencyType == HabitFrequencyType.X_PER_WEEK) {
                    Text(
                        text = "Days per week",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..7).forEach { count ->
                            FilterChip(
                                selected = frequencyTarget == count,
                                onClick = { frequencyTarget = count },
                                label = { Text("${count}x") }
                            )
                        }
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Health Connect auto-complete",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HealthConnectMetric.entries.forEach { metric ->
                        FilterChip(
                            selected = healthConnectMetric == metric,
                            onClick = {
                                healthConnectMetric = metric
                                if (type == HabitType.NUMERIC) {
                                    when (metric) {
                                        HealthConnectMetric.STEPS -> {
                                            if (unit.isBlank()) unit = "steps"
                                            if (targetText.isBlank()) targetText = "8000"
                                        }
                                        HealthConnectMetric.WEIGHT -> {
                                            if (unit.isBlank()) unit = "lb"
                                        }
                                        HealthConnectMetric.WALK_SESSION -> {
                                            if (unit.isBlank()) unit = "min"
                                            if (targetText == "8000") targetText = "30"
                                        }
                                        HealthConnectMetric.BLOOD_PRESSURE -> {
                                            if (unit.isBlank()) unit = "readings"
                                            if (targetText.isBlank() || targetText == "8000") targetText = "1"
                                        }
                                        HealthConnectMetric.NONE -> Unit
                                    }
                                }
                            },
                            label = { Text(metric.displayName) }
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = "Target time (for Next Up sorting & widget)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showTimePicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            reminderTimeMinutes?.let { MedFormatters.formatMinutesOfDay(it) }
                                ?: "Anytime (optional)"
                        )
                    }
                    if (reminderTimeMinutes != null) {
                        IconButton(onClick = { reminderTimeMinutes = null }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear target time")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isEmpty()) {
                        nameError = true
                        return@Button
                    }
                    val parsedTarget = if (type == HabitType.NUMERIC) {
                        (targetText.toDoubleOrNull() ?: 1.0).coerceAtLeast(0.1)
                    } else {
                        null
                    }
                    val habit = Habit(
                        id = initialHabit?.id ?: 0L,
                        name = trimmed,
                        type = type,
                        targetValue = parsedTarget,
                        unit = unit.trim().takeIf { it.isNotEmpty() && type == HabitType.NUMERIC },
                        frequencyType = frequencyType,
                        frequencyTarget = if (frequencyType == HabitFrequencyType.X_PER_WEEK) {
                            frequencyTarget.coerceIn(1, 7)
                        } else {
                            1
                        },
                        healthConnectMetric = healthConnectMetric,
                        sortOrder = initialHabit?.sortOrder ?: 0,
                        isArchived = initialHabit?.isArchived ?: false,
                        createdAt = initialHabit?.createdAt ?: System.currentTimeMillis(),
                        reminderTimeMinutes = reminderTimeMinutes
                    )
                    onSave(habit)
                }
            ) {
                Text(if (isEditing) "Save Changes" else "Save Habit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showTimePicker) {
        val initialMinutes = reminderTimeMinutes ?: (9 * 60)
        val pickerState = rememberTimePickerState(
            initialHour = initialMinutes / 60,
            initialMinute = initialMinutes % 60,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Habit Target Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        reminderTimeMinutes = pickerState.hour * 60 + pickerState.minute
                        showTimePicker = false
                    }
                ) {
                    Text("Set Time")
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
