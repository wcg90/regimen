package com.regimen.app.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.domain.HeatmapCell
import com.regimen.app.ui.meds.MedFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitDetailSheet(
    item: HabitItemUi,
    onDismiss: () -> Unit,
    onSkipToday: () -> Unit,
    onUnskipToday: () -> Unit,
    onEdit: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val habit = item.habit
    val stats = item.stats

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                    habit.reminderTimeMinutes?.let {
                        append(" • ${MedFormatters.formatMinutesOfDay(it)}")
                    }
                    if (habit.healthConnectMetric != HealthConnectMetric.NONE) {
                        append(" • Health Connect: ${habit.healthConnectMetric.displayName}")
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
                        Text(
                            text = "12-Week Activity",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${stats.heatmap84Days.count { it.completed }} / 84 days",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    ContributionHeatmapGrid(cells = stats.heatmap84Days)
                }
            }

            if (item.isSkippedToday) {
                FilledTonalButton(
                    onClick = onUnskipToday,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Undo Skip Today")
                }
            } else if (!item.isCompletedToday) {
                OutlinedButton(
                    onClick = onSkipToday,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Skip Today")
                }
            }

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

@Composable
private fun ContributionHeatmapGrid(cells: List<HeatmapCell>) {
    // 12 columns (weeks) x 7 rows (days), ordered chronologically left-to-right, top-to-bottom.
    val columns = cells.chunked(7)
    val completedColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        columns.forEach { weekCells ->
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                weekCells.forEach { cell ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (cell.completed) completedColor else emptyColor)
                    )
                }
            }
        }
    }
}
