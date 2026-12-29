package com.regimen.app.ui.meds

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.regimen.app.data.entity.MedLog
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.domain.HabitCalendarHelper
import com.regimen.app.domain.MedCalendarHelper
import com.regimen.app.domain.MedDayStatus
import com.regimen.app.domain.MedDaySummary
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedsCalendarPickerSheet(
    selectedDate: LocalDate,
    today: LocalDate,
    medications: List<Medication>,
    schedules: List<MedSchedule>,
    logs: List<MedLog>,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToToday: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentMonth = remember(today) { YearMonth.from(today) }
    val earliestMonth = remember(currentMonth) { currentMonth.minusMonths(12) }
    var displayedMonth by remember(selectedDate) { mutableStateOf(YearMonth.from(selectedDate)) }

    val zone = ZoneId.systemDefault()
    val daySummaries = remember(displayedMonth, medications, schedules, logs, today) {
        MedCalendarHelper.summarizeDaysForMonth(
            yearMonth = displayedMonth,
            medications = medications,
            schedules = schedules,
            logs = logs,
            today = today,
            zoneId = zone,
            filterMedId = null
        )
    }
    val monthSummary = remember(daySummaries) {
        MedCalendarHelper.summarizeMonth(daySummaries)
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Medication Calendar",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Tap any day to view or log doses",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectedDate != today) {
                    TextButton(
                        onClick = {
                            onJumpToToday()
                            onDismiss()
                        }
                    ) {
                        Text("Today")
                    }
                }
            }

            MedMonthCalendarCard(
                displayedMonth = displayedMonth,
                selectedDate = selectedDate,
                today = today,
                daySummaries = daySummaries,
                summarySubtitle = buildString {
                    append("${monthSummary.allTakenDays} full")
                    if (monthSummary.partialDays > 0) append(" • ${monthSummary.partialDays} partial")
                    if (monthSummary.skippedDays > 0) append(" • ${monthSummary.skippedDays} skipped")
                },
                canGoPrevious = displayedMonth > earliestMonth,
                canGoNext = displayedMonth < currentMonth,
                onPreviousMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
                onSelectDate = { date ->
                    onSelectDate(date)
                    onDismiss()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicationDetailSheet(
    medicationWithSchedules: MedicationWithSchedules,
    allMedications: List<Medication>,
    allSchedules: List<MedSchedule>,
    allLogs: List<MedLog>,
    initialDate: LocalDate,
    today: LocalDate,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onRefill: () -> Unit,
    onMarkScheduleTaken: (MedSchedule, LocalDate) -> Unit,
    onSkipSchedule: (MedSchedule, LocalDate) -> Unit,
    onClearScheduleLog: (MedSchedule, LocalDate) -> Unit,
    onLogPrnOnDate: (LocalDate) -> Unit,
    onDeletePrnLog: (Long) -> Unit
) {
    val med = medicationWithSchedules.medication
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentMonth = remember(today) { YearMonth.from(today) }
    val earliestMonth = remember(currentMonth) { currentMonth.minusMonths(12) }

    var displayedMonth by remember(med.id) { mutableStateOf(YearMonth.from(initialDate)) }
    var selectedDate by remember(med.id) { mutableStateOf(initialDate) }

    val zone = ZoneId.systemDefault()
    val daySummaries = remember(med.id, displayedMonth, allMedications, allSchedules, allLogs, today) {
        MedCalendarHelper.summarizeDaysForMonth(
            yearMonth = displayedMonth,
            medications = allMedications,
            schedules = allSchedules,
            logs = allLogs,
            today = today,
            zoneId = zone,
            filterMedId = med.id
        )
    }
    val monthSummary = remember(daySummaries) {
        MedCalendarHelper.summarizeMonth(daySummaries)
    }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val dosage = med.formattedDosage()
                    Text(
                        text = if (dosage.isNotEmpty()) "${med.name} • $dosage" else med.name,
                        style = MaterialTheme.typography.headlineSmall
                    )
                    val subtitle = buildString {
                        append(
                            if (med.isPrn) {
                                "As Needed (PRN)"
                            } else {
                                "${medicationWithSchedules.schedules.size} scheduled dose(s)"
                            }
                        )
                        append(" • Supply: ${MedFormatters.formatQuantity(med.pillCount)}")
                        if (!med.isActive) append(" • Paused")
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    TextButton(onClick = onRefill) {
                        Text("+ Refill")
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit ${med.name}")
                    }
                }
            }

            MedMonthCalendarCard(
                displayedMonth = displayedMonth,
                selectedDate = selectedDate,
                today = today,
                daySummaries = daySummaries,
                summarySubtitle = buildString {
                    if (med.isPrn) {
                        append("${monthSummary.totalPrnLogs} logged")
                    } else {
                        append("${monthSummary.allTakenDays} full")
                        if (monthSummary.partialDays > 0) append(" • ${monthSummary.partialDays} partial")
                        if (monthSummary.skippedDays > 0) append(" • ${monthSummary.skippedDays} skipped")
                        if (monthSummary.totalPrnLogs > 0) append(" • +${monthSummary.totalPrnLogs} off-schedule")
                    }
                },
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
                onSelectDate = { selectedDate = it }
            ) {
                HorizontalDivider()

                val dayFormatter = remember {
                    DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
                }
                val dateTitle = if (selectedDate == today) {
                    "${selectedDate.format(dayFormatter)} (Today)"
                } else {
                    "${selectedDate.format(dayFormatter)}, ${selectedDate.year}"
                }
                Text(
                    text = dateTitle,
                    style = MaterialTheme.typography.titleSmall
                )

                val dayStart = selectedDate.atStartOfDay(zone).toInstant().toEpochMilli()
                val dayEnd = selectedDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

                if (!med.isPrn) {
                    val schedulesForDay = medicationWithSchedules.schedules
                        .filter { DaysOfWeekMask.contains(it.daysOfWeekMask, selectedDate.dayOfWeek) }
                    val logsBySchedule = allLogs
                        .filter {
                            it.medId == med.id &&
                                it.scheduleId != null &&
                                it.scheduledFor >= dayStart &&
                                it.scheduledFor < dayEnd
                        }
                        .sortedBy { it.loggedAt }
                        .associateBy { it.scheduleId!! }

                    if (schedulesForDay.isEmpty()) {
                        Text(
                            text = "Not scheduled on this day",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            schedulesForDay.forEach { schedule ->
                                val log = logsBySchedule[schedule.id]
                                val isTaken = log?.status == MedLogStatus.TAKEN
                                val isSkipped = log?.status == MedLogStatus.SKIPPED
                                val isMissed = log == null

                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${schedule.timeBlock.displayName} • ${MedFormatters.formatMinutesOfDay(schedule.timeMinutes)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        FilterChip(
                                            selected = isTaken,
                                            onClick = { onMarkScheduleTaken(schedule, selectedDate) },
                                            label = { Text("Taken") }
                                        )
                                        FilterChip(
                                            selected = isSkipped,
                                            onClick = { onSkipSchedule(schedule, selectedDate) },
                                            label = { Text("Skip") }
                                        )
                                        FilterChip(
                                            selected = isMissed,
                                            onClick = { onClearScheduleLog(schedule, selectedDate) },
                                            label = { Text("Missed") }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val offScheduleLogsForDay = allLogs
                        .filter {
                            it.medId == med.id &&
                                it.scheduleId == null &&
                                it.loggedAt >= dayStart &&
                                it.loggedAt < dayEnd
                        }
                        .sortedByDescending { it.loggedAt }

                    if (offScheduleLogsForDay.isNotEmpty()) {
                        Text(
                            text = "Off-schedule doses",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            offScheduleLogsForDay.forEach { log ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Qty ${MedFormatters.formatQuantity(log.quantityTaken)} • ${MedFormatters.formatEpochTime(log.loggedAt)}",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        TextButton(onClick = { onDeletePrnLog(log.id) }) {
                                            Text("Undo")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (med.isActive) {
                        FilledTonalButton(
                            onClick = { onLogPrnOnDate(selectedDate) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (schedulesForDay.isEmpty()) "Log Off-Schedule Dose" else "Log Extra Dose")
                        }
                    }
                } else {
                    val prnLogsForDay = allLogs
                        .filter {
                            it.medId == med.id &&
                                it.scheduleId == null &&
                                it.loggedAt >= dayStart &&
                                it.loggedAt < dayEnd
                        }
                        .sortedByDescending { it.loggedAt }

                    if (prnLogsForDay.isEmpty()) {
                        Text(
                            text = "No PRN doses logged on this day",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            prnLogsForDay.forEach { log ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Qty ${MedFormatters.formatQuantity(log.quantityTaken)} • ${MedFormatters.formatEpochTime(log.loggedAt)}",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        TextButton(onClick = { onDeletePrnLog(log.id) }) {
                                            Text("Undo")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = { onLogPrnOnDate(selectedDate) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Log PRN Dose on This Day")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MedMonthCalendarCard(
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    daySummaries: Map<LocalDate, MedDaySummary>,
    summarySubtitle: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    footerContent: (@Composable () -> Unit)? = null
) {
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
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
                    Text(
                        text = summarySubtitle,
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
                MED_WEEKDAY_LABELS.forEach { label ->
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
                                val summary = daySummaries[date]
                                MedCalendarDayCell(
                                    date = date,
                                    status = summary?.status ?: MedDayStatus.NONE,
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

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MedLegendSwatch("Taken", MaterialTheme.colorScheme.primary, null)
                MedLegendSwatch("Partial", MaterialTheme.colorScheme.primaryContainer, null)
                MedLegendSwatch("Skipped", MaterialTheme.colorScheme.tertiaryContainer, null)
                MedLegendSwatch("Missed", MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f), null)
                MedLegendSwatch("Today", Color.Transparent, MaterialTheme.colorScheme.primary)
            }

            footerContent?.invoke()
        }
    }
}

@Composable
private fun MedCalendarDayCell(
    date: LocalDate,
    status: MedDayStatus,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = when {
        isFuture -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        status == MedDayStatus.ALL_TAKEN -> MaterialTheme.colorScheme.primary
        status == MedDayStatus.PARTIAL -> MaterialTheme.colorScheme.primaryContainer
        status == MedDayStatus.SKIPPED -> MaterialTheme.colorScheme.tertiaryContainer
        status == MedDayStatus.MISSED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    val textColor = when {
        isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        status == MedDayStatus.ALL_TAKEN -> MaterialTheme.colorScheme.onPrimary
        status == MedDayStatus.PARTIAL -> MaterialTheme.colorScheme.onPrimaryContainer
        status == MedDayStatus.SKIPPED -> MaterialTheme.colorScheme.onTertiaryContainer
        status == MedDayStatus.MISSED -> MaterialTheme.colorScheme.onErrorContainer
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
            fontWeight = if (status == MedDayStatus.ALL_TAKEN || isToday || isSelected) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            },
            color = textColor
        )
    }
}

@Composable
private fun MedLegendSwatch(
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

private val MED_WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
