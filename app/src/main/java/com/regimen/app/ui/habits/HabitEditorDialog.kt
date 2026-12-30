package com.regimen.app.ui.habits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.ActiveHoursSubtype
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.NutritionSubtype
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.data.model.WorkoutSubtype
import com.regimen.app.healthconnect.HealthConnectEvaluator
import com.regimen.app.healthconnect.HealthConnectSourceOption
import com.regimen.app.ui.meds.KeepStyleTimeSelector
import com.regimen.app.ui.meds.MedFormatters

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HabitEditorDialog(
    initialHabit: Habit?,
    reminderSettings: ReminderSettings = ReminderSettings(),
    onLoadHealthConnectSources: (suspend (HealthConnectMetric) -> List<HealthConnectSourceOption>)? = null,
    onDismiss: () -> Unit,
    onSave: (Habit) -> Unit
) {
    val isEditing = initialHabit != null
    var name by remember { mutableStateOf(initialHabit?.name.orEmpty()) }
    var type by remember { mutableStateOf(initialHabit?.type ?: HabitType.YES_NO) }
    var comparisonMode by remember {
        mutableStateOf(initialHabit?.comparisonMode ?: HabitComparisonMode.AT_LEAST)
    }
    var targetText by remember {
        mutableStateOf(
            initialHabit?.targetValue?.let { MedFormatters.formatQuantity(it) } ?: "8000"
        )
    }
    var unit by remember { mutableStateOf(initialHabit?.unit.orEmpty()) }
    var lastAutoUnit by remember {
        mutableStateOf<String?>(initialHabit?.healthConnectMetric?.defaultUnitForNumeric(initialHabit.healthConnectSubtype))
    }
    var lastAutoTarget by remember {
        mutableStateOf<String?>(
            initialHabit?.healthConnectMetric?.takeIf { it != HealthConnectMetric.NONE }
                ?.defaultTargetForNumeric(initialHabit.healthConnectSubtype)
                ?.let { MedFormatters.formatQuantity(it) }
                ?: "8000"
        )
    }
    var frequencyType by remember {
        mutableStateOf(initialHabit?.frequencyType ?: HabitFrequencyType.DAILY)
    }
    var frequencyTarget by remember {
        mutableIntStateOf(initialHabit?.frequencyTarget ?: 3)
    }
    var healthConnectMetric by remember {
        mutableStateOf(initialHabit?.healthConnectMetric ?: HealthConnectMetric.NONE)
    }
    var healthConnectSubtype by remember {
        mutableStateOf(initialHabit?.healthConnectSubtype)
    }
    var healthConnectSourcePackage by remember {
        mutableStateOf(initialHabit?.healthConnectSourcePackage)
    }
    var discoveredSources by remember { mutableStateOf<List<HealthConnectSourceOption>>(emptyList()) }
    var isLoadingSources by remember { mutableStateOf(false) }
    var showMetricMenu by remember { mutableStateOf(false) }
    var showSubtypeMenu by remember { mutableStateOf(false) }
    var showSourceMenu by remember { mutableStateOf(false) }
    var showManualSourceDialog by remember { mutableStateOf(false) }
    var reminderTimeMinutes by remember { mutableStateOf(initialHabit?.reminderTimeMinutes) }
    var showTimePicker by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf(false) }

    LaunchedEffect(healthConnectMetric, onLoadHealthConnectSources) {
        if (healthConnectMetric == HealthConnectMetric.NONE || onLoadHealthConnectSources == null) {
            discoveredSources = emptyList()
            isLoadingSources = false
        } else {
            isLoadingSources = true
            discoveredSources = onLoadHealthConnectSources(healthConnectMetric)
            isLoadingSources = false
        }
    }

    val availableMetrics = remember(initialHabit?.healthConnectMetric) {
        HealthConnectMetric.entries.filter { metric ->
            metric != HealthConnectMetric.WALK_SESSION ||
                initialHabit?.healthConnectMetric == HealthConnectMetric.WALK_SESSION
        }
    }

    fun applyAutoDefaults(metric: HealthConnectMetric, subtype: String?) {
        if (metric == HealthConnectMetric.NONE) return
        val newUnit = metric.defaultUnitForNumeric(subtype)
        val newTarget = MedFormatters.formatQuantity(metric.defaultTargetForNumeric(subtype))
        if (newUnit != null && (unit.isBlank() || unit == lastAutoUnit)) {
            unit = newUnit
        }
        if (targetText.isBlank() || targetText == lastAutoTarget || targetText == "8000") {
            targetText = newTarget
        }
        lastAutoUnit = newUnit
        lastAutoTarget = newTarget
    }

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
                    placeholder = { Text("e.g., Meditate 10 min or 8,000 steps") },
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
                            onClick = {
                                type = option
                                if (option == HabitType.NUMERIC) {
                                    applyAutoDefaults(healthConnectMetric, healthConnectSubtype)
                                }
                            },
                            label = { Text(option.displayName) }
                        )
                    }
                }

                if (type == HabitType.NUMERIC) {
                    Text(
                        text = "Goal rule",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HabitComparisonMode.entries.forEach { mode ->
                            FilterChip(
                                selected = comparisonMode == mode,
                                onClick = { comparisonMode = mode },
                                label = { Text(mode.displayName) }
                            )
                        }
                    }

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
                            placeholder = { Text("min, hrs, oz, kcal") },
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
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { showMetricMenu = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FavoriteBorder, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = healthConnectMetric.displayName,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = showMetricMenu,
                        onDismissRequest = { showMetricMenu = false },
                        modifier = Modifier.heightIn(max = 320.dp)
                    ) {
                        availableMetrics.forEach { metric ->
                            DropdownMenuItem(
                                text = { Text(metric.displayName) },
                                trailingIcon = if (healthConnectMetric == metric) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else null,
                                onClick = {
                                    showMetricMenu = false
                                    val previousMetric = healthConnectMetric
                                    healthConnectMetric = metric
                                    if (previousMetric != metric) {
                                        healthConnectSourcePackage = null
                                    }
                                    val nextSubtype = when (metric) {
                                        HealthConnectMetric.WORKOUT ->
                                            WorkoutSubtype.fromRaw(healthConnectSubtype).name
                                        HealthConnectMetric.NUTRITION ->
                                            NutritionSubtype.fromRaw(healthConnectSubtype).name
                                        HealthConnectMetric.ACTIVE_HOURS ->
                                            ActiveHoursSubtype.fromRaw(healthConnectSubtype).name
                                        else -> null
                                    }
                                    healthConnectSubtype = nextSubtype
                                    if (type == HabitType.NUMERIC) {
                                        applyAutoDefaults(metric, nextSubtype)
                                    }
                                }
                            )
                        }
                    }
                }

                if (healthConnectMetric == HealthConnectMetric.WORKOUT) {
                    val selectedWorkout = WorkoutSubtype.fromRaw(healthConnectSubtype)
                    Text(
                        text = "Workout type",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showSubtypeMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = selectedWorkout.displayName,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = showSubtypeMenu,
                            onDismissRequest = { showSubtypeMenu = false },
                            modifier = Modifier.heightIn(max = 300.dp)
                        ) {
                            WorkoutSubtype.entries.forEach { subtype ->
                                DropdownMenuItem(
                                    text = { Text(subtype.displayName) },
                                    trailingIcon = if (selectedWorkout == subtype) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        showSubtypeMenu = false
                                        healthConnectSubtype = subtype.name
                                    }
                                )
                            }
                        }
                    }
                } else if (healthConnectMetric == HealthConnectMetric.NUTRITION) {
                    val selectedNutrition = NutritionSubtype.fromRaw(healthConnectSubtype)
                    Text(
                        text = "Nutrition metric",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showSubtypeMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = selectedNutrition.displayName,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = showSubtypeMenu,
                            onDismissRequest = { showSubtypeMenu = false },
                            modifier = Modifier.heightIn(max = 300.dp)
                        ) {
                            NutritionSubtype.entries.forEach { subtype ->
                                DropdownMenuItem(
                                    text = { Text(subtype.displayName) },
                                    trailingIcon = if (selectedNutrition == subtype) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        showSubtypeMenu = false
                                        healthConnectSubtype = subtype.name
                                        if (type == HabitType.NUMERIC) {
                                            applyAutoDefaults(healthConnectMetric, subtype.name)
                                        }
                                    }
                                )
                            }
                        }
                    }
                } else if (healthConnectMetric == HealthConnectMetric.ACTIVE_HOURS) {
                    val selectedActiveHours = ActiveHoursSubtype.fromRaw(healthConnectSubtype)
                    Text(
                        text = "Hourly threshold",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showSubtypeMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = selectedActiveHours.displayName,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = showSubtypeMenu,
                            onDismissRequest = { showSubtypeMenu = false },
                            modifier = Modifier.heightIn(max = 300.dp)
                        ) {
                            ActiveHoursSubtype.entries.forEach { subtype ->
                                DropdownMenuItem(
                                    text = { Text(subtype.displayName) },
                                    trailingIcon = if (selectedActiveHours == subtype) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        showSubtypeMenu = false
                                        healthConnectSubtype = subtype.name
                                    }
                                )
                            }
                        }
                    }
                }

                if (healthConnectMetric != HealthConnectMetric.NONE) {
                    val selectedOption = discoveredSources.firstOrNull {
                        it.packageName == healthConnectSourcePackage
                    }
                    val selectedSourceLabel = when {
                        healthConnectSourcePackage == null -> "All sources"
                        selectedOption != null -> selectedOption.displayName
                        else -> HealthConnectEvaluator.resolveSourceDisplayName(healthConnectSourcePackage!!)
                    }
                    Text(
                        text = "Health Connect source",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showSourceMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isLoadingSources && discoveredSources.isEmpty()) {
                                    "$selectedSourceLabel (checking…)"
                                } else {
                                    selectedSourceLabel
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = showSourceMenu,
                            onDismissRequest = { showSourceMenu = false },
                            modifier = Modifier.heightIn(max = 320.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text("All sources (default)") },
                                trailingIcon = if (healthConnectSourcePackage == null) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else null,
                                onClick = {
                                    showSourceMenu = false
                                    healthConnectSourcePackage = null
                                }
                            )
                            discoveredSources.forEach { option ->
                                val countLabel = option.recordCount?.let { count ->
                                    " • $count record${if (count == 1) "" else "s"}"
                                }.orEmpty()
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(option.displayName)
                                            Text(
                                                text = "${option.packageName}$countLabel",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    trailingIcon = if (healthConnectSourcePackage == option.packageName) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else null,
                                    onClick = {
                                        showSourceMenu = false
                                        healthConnectSourcePackage = option.packageName
                                    }
                                )
                            }
                            if (healthConnectSourcePackage != null && selectedOption == null) {
                                val pkg = healthConnectSourcePackage!!
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(HealthConnectEvaluator.resolveSourceDisplayName(pkg))
                                            Text(
                                                text = pkg,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    trailingIcon = { Icon(Icons.Rounded.Check, contentDescription = null) },
                                    onClick = { showSourceMenu = false }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Enter package name…") },
                                onClick = {
                                    showSourceMenu = false
                                    showManualSourceDialog = true
                                }
                            )
                        }
                    }
                    Text(
                        text = "Choose your primary app (e.g., Fitbit) to ignore echoed or stale records from secondary apps. Changing source re-syncs Health Connect logs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                val selectedPresetBlock = reminderTimeMinutes?.let { reminderSettings.matchingPresetBlock(it) }
                val isCustomReminderTime = reminderTimeMinutes != null && selectedPresetBlock == null
                val selectedReminderLabel = reminderTimeMinutes?.let { mins ->
                    val block = reminderSettings.deriveTimeBlock(mins)
                    "${block.displayName} • ${MedFormatters.formatMinutesOfDay(mins)}"
                } ?: "Anytime (No reminder)"

                Text(
                    text = "Reminder time",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                KeepStyleTimeSelector(
                    selectedLabel = selectedReminderLabel,
                    reminderSettings = reminderSettings,
                    allowAnytime = true,
                    onSelectAnytime = { reminderTimeMinutes = null },
                    onSelectBlockPreset = { _, mins -> reminderTimeMinutes = mins },
                    onPickCustomTime = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = reminderTimeMinutes == null,
                        onClick = { reminderTimeMinutes = null },
                        label = { Text("Anytime") }
                    )
                    TimeBlock.entries.forEach { block ->
                        FilterChip(
                            selected = selectedPresetBlock == block,
                            onClick = { reminderTimeMinutes = reminderSettings.defaultMinutesFor(block) },
                            label = { Text(block.displayName) }
                        )
                    }
                    FilterChip(
                        selected = isCustomReminderTime,
                        onClick = { showTimePicker = true },
                        label = {
                            Text(
                                if (isCustomReminderTime) {
                                    "Custom • ${MedFormatters.formatMinutesOfDay(reminderTimeMinutes!!)}"
                                } else {
                                    "Custom…"
                                }
                            )
                        }
                    )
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
                        reminderTimeMinutes = reminderTimeMinutes,
                        healthConnectSubtype = when (healthConnectMetric) {
                            HealthConnectMetric.WORKOUT ->
                                WorkoutSubtype.fromRaw(healthConnectSubtype).name
                            HealthConnectMetric.NUTRITION ->
                                NutritionSubtype.fromRaw(healthConnectSubtype).name
                            HealthConnectMetric.ACTIVE_HOURS ->
                                ActiveHoursSubtype.fromRaw(healthConnectSubtype).name
                            else -> null
                        },
                        comparisonMode = if (type == HabitType.NUMERIC) {
                            comparisonMode
                        } else {
                            HabitComparisonMode.AT_LEAST
                        },
                        healthConnectSourcePackage = if (healthConnectMetric == HealthConnectMetric.NONE) {
                            null
                        } else {
                            HealthConnectEvaluator.normalizeSourcePackage(healthConnectSourcePackage)
                        }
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
        val initialMinutes = reminderTimeMinutes ?: reminderSettings.morningTimeMinutes
        val pickerState = rememberTimePickerState(
            initialHour = initialMinutes / 60,
            initialMinute = initialMinutes % 60,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Habit Reminder Time") },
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

    if (showManualSourceDialog) {
        var packageText by remember(healthConnectSourcePackage) {
            mutableStateOf(healthConnectSourcePackage.orEmpty())
        }
        AlertDialog(
            onDismissRequest = { showManualSourceDialog = false },
            title = { Text("Source Package Name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the Android package name writing records to Health Connect (for example, com.fitbit.FitbitMobile). Leave blank to allow all sources.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = packageText,
                        onValueChange = { packageText = it },
                        label = { Text("Package name") },
                        placeholder = { Text("com.fitbit.FitbitMobile") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        healthConnectSourcePackage = HealthConnectEvaluator.normalizeSourcePackage(packageText)
                        showManualSourceDialog = false
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualSourceDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
