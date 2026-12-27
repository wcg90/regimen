package com.regimen.app.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.domain.HabitCalendarHelper
import com.regimen.app.healthconnect.HabitSyncIssue
import com.regimen.app.healthconnect.HabitSyncIssueKind
import com.regimen.app.healthconnect.HealthConnectEvaluator
import com.regimen.app.ui.meds.MedFormatters
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HabitDetailSheet(
    item: HabitItemUi,
    initialDate: LocalDate = LocalDate.now(),
    reminderSettings: ReminderSettings = ReminderSettings(),
    onDismiss: () -> Unit,
    onMarkDateDone: (Long) -> Unit,
    onSkipDate: (Long) -> Unit,
    onMarkDateMissed: (Long) -> Unit,
    onSetNumericDateValue: (Long, Double) -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    isSyncingHealthConnect: Boolean = false,
    onResyncHealthConnect: (() -> Unit)? = null,
    onManageHealthConnectPermissions: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val habit = item.habit
    val stats = item.stats

    val today = remember { LocalDate.now() }
    val currentMonth = remember(today) { YearMonth.from(today) }
    val earliestMonth = remember(currentMonth) { currentMonth.minusMonths(12) }

    var displayedMonth by remember(habit.id, initialDate) {
        mutableStateOf(YearMonth.from(initialDate))
    }
    var selectedDate by remember(habit.id, initialDate) { mutableStateOf(initialDate) }
    var showNumericDateDialog by remember(habit.id) { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = habit.name,
                    style = MaterialTheme.typography.headlineMedium
                )
                val frequencyLabel = when (habit.frequencyType) {
                    HabitFrequencyType.DAILY -> "Daily"
                    HabitFrequencyType.WEEKDAYS -> "Weekdays (Mon–Fri)"
                    HabitFrequencyType.X_PER_WEEK -> "${habit.frequencyTarget}x per week"
                }
                val subtitle = buildString {
                    append(frequencyLabel)
                    val timeMinutes = habit.reminderTimeMinutes
                    if (timeMinutes != null) {
                        val block = reminderSettings.deriveTimeBlock(timeMinutes)
                        append(" • ${block.displayName} (${MedFormatters.formatMinutesOfDay(timeMinutes)})")
                    } else {
                        append(" • Anytime")
                    }
                    if (habit.healthConnectMetric != HealthConnectMetric.NONE) {
                        append(" • Health Connect: ${habit.healthConnectMetric.displaySummary(habit.healthConnectSubtype)}")
                        habit.healthConnectSourcePackage?.let { pkg ->
                            append(" (${HealthConnectEvaluator.resolveSourceDisplayName(pkg)})")
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item.syncIssue?.let { issue ->
                HabitSyncWarningBadge(
                    issue = issue,
                    onManagePermissions = if (issue.kind == HabitSyncIssueKind.MISSING_PERMISSION) {
                        onManageHealthConnectPermissions
                    } else {
                        null
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val streakUnit = if (habit.frequencyType == HabitFrequencyType.X_PER_WEEK) {
                    "wk"
                } else {
                    "d"
                }
                MetricTile(
                    label = "Current Streak",
                    value = "${stats.currentStreak}$streakUnit",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "Longest Streak",
                    value = "${stats.longestStreak}$streakUnit",
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "30d Adherence",
                    value = "${stats.adherence30DayPercent}%",
                    modifier = Modifier.weight(1f)
                )
            }

            HabitMonthlyCalendarCard(
                habit = habit,
                logsByEpochDay = item.logsByEpochDay,
                displayedMonth = displayedMonth,
                selectedDate = selectedDate,
                today = today,
                canGoPrevious = displayedMonth > earliestMonth,
                canGoNext = displayedMonth < currentMonth,
                onPreviousMonth = {
                    val prev = displayedMonth.minusMonths(1)
                    displayedMonth = prev
                    selectedDate = minOf(prev.atEndOfMonth(), today)
                },
                onNextMonth = {
                    val next = displayedMonth.plusMonths(1)
                    displayedMonth = next
                    selectedDate = if (next == currentMonth) today else next.atDay(1)
                },
                onSelectDate = { date -> selectedDate = date },
                onMarkDateDone = onMarkDateDone,
                onSkipDate = onSkipDate,
                onMarkDateMissed = onMarkDateMissed,
                onOpenNumericDateDialog = { showNumericDateDialog = true }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onEdit,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Edit")
                }
                OutlinedButton(
                    onClick = onArchive,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Archive, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Archive")
                }
            }

            if (habit.healthConnectMetric != HealthConnectMetric.NONE && onResyncHealthConnect != null) {
                OutlinedButton(
                    onClick = onResyncHealthConnect,
                    enabled = !isSyncingHealthConnect,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSyncingHealthConnect) "Re-syncing…" else "Re-sync Health Connect")
                }
            }

            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier.align(Alignment.End)
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Delete Habit")
            }
        }
    }

    if (showNumericDateDialog && habit.type == HabitType.NUMERIC) {
        val selectedEpochDay = selectedDate.toEpochDay()
        val selectedLog = item.logsByEpochDay[selectedEpochDay]
        NumericDateValueDialog(
            habit = habit,
            date = selectedDate,
            initialValue = selectedLog?.value ?: 0.0,
            onDismiss = { showNumericDateDialog = false },
            onConfirm = { parsed ->
                onSetNumericDateValue(selectedEpochDay, parsed)
                showNumericDateDialog = false
            }
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    OutlinedCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitMonthlyCalendarCard(
    habit: Habit,
    logsByEpochDay: Map<Long, HabitLog>,
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onMarkDateDone: (Long) -> Unit,
    onSkipDate: (Long) -> Unit,
    onMarkDateMissed: (Long) -> Unit,
    onOpenNumericDateDialog: () -> Unit
) {
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
    val dayFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }

    val summary = remember(displayedMonth, logsByEpochDay) {
        HabitCalendarHelper.summarizeMonth(displayedMonth, logsByEpochDay)
    }
    val weeks = remember(displayedMonth) {
        HabitCalendarHelper.buildMonthGrid(displayedMonth).chunked(7)
    }

    OutlinedCard(
        colors = CardDefaults.outlinedCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPreviousMonth,
                    enabled = canGoPrevious
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = "Previous month"
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = displayedMonth.format(monthFormatter),
                        style = MaterialTheme.typography.titleMedium
                    )
                    val summaryLabel = buildString {
                        append("${summary.completedCount} done")
                        if (summary.skippedCount > 0) {
                            append(" • ${summary.skippedCount} skipped")
                        }
                    }
                    Text(
                        text = summaryLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onNextMonth,
                    enabled = canGoNext
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = "Next month"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                WEEKDAY_LABELS.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                weeks.forEach { weekDates ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        weekDates.forEach { date ->
                            if (date == null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                )
                            } else {
                                val log = logsByEpochDay[date.toEpochDay()]
                                CalendarDayCell(
                                    date = date,
                                    log = log,
                                    isNumeric = habit.type == HabitType.NUMERIC,
                                    isToday = date == today,
                                    isSelected = date == selectedDate,
                                    isFuture = date.isAfter(today),
                                    onClick = { onSelectDate(date) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendSwatch(
                    label = "Done",
                    fillColor = MaterialTheme.colorScheme.primary,
                    borderColor = null
                )
                LegendSwatch(
                    label = "Skipped",
                    fillColor = MaterialTheme.colorScheme.tertiaryContainer,
                    borderColor = null
                )
                LegendSwatch(
                    label = "Missed",
                    fillColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    borderColor = null
                )
                LegendSwatch(
                    label = "Today",
                    fillColor = Color.Transparent,
                    borderColor = MaterialTheme.colorScheme.primary
                )
            }

            HorizontalDivider()

            val selectedEpochDay = selectedDate.toEpochDay()
            val selectedLog = logsByEpochDay[selectedEpochDay]
            val isSelectedDone = selectedLog?.completed == true
            val isSelectedSkipped = selectedLog?.skipped == true
            val isSelectedPartial = !isSelectedDone && !isSelectedSkipped &&
                habit.type == HabitType.NUMERIC && (selectedLog?.value ?: 0.0) > 0.0

            val dateTitle = if (selectedDate == today) {
                "${selectedDate.format(dayFormatter)} (Today)"
            } else {
                "${selectedDate.format(dayFormatter)}, ${selectedDate.year}"
            }

            val detailLine = buildString {
                append(
                    when {
                        isSelectedDone -> "Done"
                        isSelectedSkipped -> "Skipped"
                        isSelectedPartial -> "In progress"
                        else -> "Not logged"
                    }
                )
                if (habit.type == HabitType.NUMERIC) {
                    val target = (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
                    val unitSuffix = habit.unit?.let { " $it" }.orEmpty()
                    val currentVal = selectedLog?.value ?: 0.0
                    append(" • ${MedFormatters.formatQuantity(currentVal)} / ${MedFormatters.formatQuantity(target)}$unitSuffix")
                }
                if (selectedLog?.source == HabitLogSource.HEALTH_CONNECT) {
                    append(" • Health Connect")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = dateTitle,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = detailLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = isSelectedDone,
                        onClick = { onMarkDateDone(selectedEpochDay) },
                        label = { Text("Done") }
                    )
                    FilterChip(
                        selected = isSelectedSkipped,
                        onClick = { onSkipDate(selectedEpochDay) },
                        label = { Text("Skip") }
                    )
                    FilterChip(
                        selected = !isSelectedDone && !isSelectedSkipped,
                        onClick = { onMarkDateMissed(selectedEpochDay) },
                        label = { Text("Missed") }
                    )
                    if (habit.type == HabitType.NUMERIC) {
                        AssistChip(
                            onClick = onOpenNumericDateDialog,
                            label = { Text("Edit Value") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    log: HabitLog?,
    isNumeric: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDone = log?.completed == true
    val isSkipped = log?.skipped == true
    val isPartial = !isDone && !isSkipped && isNumeric && (log?.value ?: 0.0) > 0.0

    val containerColor = when {
        isDone -> MaterialTheme.colorScheme.primary
        isSkipped -> MaterialTheme.colorScheme.tertiaryContainer
        isPartial -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        isFuture -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    val textColor = when {
        isDone -> MaterialTheme.colorScheme.onPrimary
        isSkipped -> MaterialTheme.colorScheme.onTertiaryContainer
        isPartial -> MaterialTheme.colorScheme.onPrimaryContainer
        isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    val shape = RoundedCornerShape(10.dp)
    val borderedModifier = when {
        isSelected -> Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, shape)
        isToday -> Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, shape)
        else -> Modifier
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(containerColor)
            .then(borderedModifier)
            .then(if (!isFuture) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = date.dayOfMonth.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isDone || isToday || isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor
        )
    }
}

@Composable
private fun LegendSwatch(
    label: String,
    fillColor: Color,
    borderColor: Color?
) {
    val shape = RoundedCornerShape(3.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(shape)
                .background(fillColor)
                .then(
                    if (borderColor != null) {
                        Modifier.border(1.5.dp, borderColor, shape)
                    } else {
                        Modifier
                    }
                )
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NumericDateValueDialog(
    habit: Habit,
    date: LocalDate,
    initialValue: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var valueText by remember(habit.id, date) {
        mutableStateOf(
            if (initialValue > 0.0) MedFormatters.formatQuantity(initialValue) else ""
        )
    }
    val dateLabel = remember(date) {
        date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
    }
    val unitLabel = habit.unit?.let { " ($it)" }.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${habit.name} • $dateLabel") },
        text = {
            OutlinedTextField(
                value = valueText,
                onValueChange = { valueText = it },
                label = { Text("Value$unitLabel") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = valueText.trim().toDoubleOrNull() ?: 0.0
                    onConfirm(parsed)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun HabitSyncWarningBadge(
    issue: HabitSyncIssue,
    onManagePermissions: (() -> Unit)?
) {
    val isError = issue.kind == HabitSyncIssueKind.SYNC_ERROR
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val title = when (issue.kind) {
        HabitSyncIssueKind.MISSING_PERMISSION -> "Health Connect permission required"
        HabitSyncIssueKind.UNSUPPORTED_METRIC -> "Metric unsupported on this device"
        HabitSyncIssueKind.SYNC_ERROR -> "Last Health Connect sync failed"
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor
                )
                Text(
                    text = issue.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
            if (onManagePermissions != null) {
                TextButton(onClick = onManagePermissions) {
                    Text(text = "Grant", color = contentColor)
                }
            }
        }
    }
}

private val WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
