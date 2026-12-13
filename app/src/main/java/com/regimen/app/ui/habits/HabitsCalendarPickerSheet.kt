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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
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
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.domain.HabitCalendarHelper
import com.regimen.app.domain.HabitDayStatus
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HabitsCalendarPickerSheet(
    selectedDate: LocalDate,
    today: LocalDate,
    habits: List<Habit>,
    logs: List<HabitLog>,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToToday: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentMonth = remember(today) { YearMonth.from(today) }
    val earliestMonth = remember(currentMonth) { currentMonth.minusMonths(12) }
    var displayedMonth by remember(selectedDate) { mutableStateOf(YearMonth.from(selectedDate)) }

    val zone = ZoneId.systemDefault()
    val daySummaries = remember(displayedMonth, habits, logs, today) {
        HabitCalendarHelper.summarizeDaysForMonth(
            yearMonth = displayedMonth,
            habits = habits,
            logs = logs,
            today = today,
            zoneId = zone
        )
    }
    val monthSummary = remember(daySummaries) {
        HabitCalendarHelper.summarizeOverallMonth(daySummaries)
    }

    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
    val weeks = remember(displayedMonth) {
        HabitCalendarHelper.buildMonthGrid(displayedMonth).chunked(7)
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
                        text = "Habits Calendar",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "Tap any day to view or log habits",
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
                            onClick = { displayedMonth = displayedMonth.minusMonths(1) },
                            enabled = displayedMonth > earliestMonth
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
                            val summaryText = buildString {
                                append("${monthSummary.allDoneDays} full")
                                if (monthSummary.partialDays > 0) append(" • ${monthSummary.partialDays} partial")
                                if (monthSummary.skippedDays > 0) append(" • ${monthSummary.skippedDays} skipped")
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { displayedMonth = displayedMonth.plusMonths(1) },
                            enabled = displayedMonth < currentMonth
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
                        HABIT_WEEKDAY_LABELS.forEach { label ->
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
                                        val status = daySummaries[date]?.status ?: HabitDayStatus.NONE
                                        HabitMonthDayCell(
                                            date = date,
                                            status = status,
                                            isToday = date == today,
                                            isSelected = date == selectedDate,
                                            isFuture = date.isAfter(today),
                                            onClick = {
                                                onSelectDate(date)
                                                onDismiss()
                                            },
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
                        HabitLegendSwatch("Done", MaterialTheme.colorScheme.primary, null)
                        HabitLegendSwatch("Partial", MaterialTheme.colorScheme.primaryContainer, null)
                        HabitLegendSwatch("Skipped", MaterialTheme.colorScheme.tertiaryContainer, null)
                        HabitLegendSwatch("Missed", MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f), null)
                        HabitLegendSwatch("Today", Color.Transparent, MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitMonthDayCell(
    date: LocalDate,
    status: HabitDayStatus,
    isToday: Boolean,
    isSelected: Boolean,
    isFuture: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = when {
        isFuture -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        status == HabitDayStatus.ALL_DONE -> MaterialTheme.colorScheme.primary
        status == HabitDayStatus.PARTIAL -> MaterialTheme.colorScheme.primaryContainer
        status == HabitDayStatus.SKIPPED -> MaterialTheme.colorScheme.tertiaryContainer
        status == HabitDayStatus.MISSED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }

    val textColor = when {
        isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        status == HabitDayStatus.ALL_DONE -> MaterialTheme.colorScheme.onPrimary
        status == HabitDayStatus.PARTIAL -> MaterialTheme.colorScheme.onPrimaryContainer
        status == HabitDayStatus.SKIPPED -> MaterialTheme.colorScheme.onTertiaryContainer
        status == HabitDayStatus.MISSED -> MaterialTheme.colorScheme.onErrorContainer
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
            fontWeight = if (status == HabitDayStatus.ALL_DONE || isToday || isSelected) {
                FontWeight.SemiBold
            } else {
                FontWeight.Normal
            },
            color = textColor
        )
    }
}

@Composable
private fun HabitLegendSwatch(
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

private val HABIT_WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
