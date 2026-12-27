package com.regimen.app.ui.habits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.regimen.app.alarms.NotificationHelper
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HabitComparisonMode
import com.regimen.app.data.model.HabitFrequencyType
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.healthconnect.HabitSyncIssueKind
import com.regimen.app.ui.meds.MedFormatters
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HabitsScreen(
    viewModel: HabitsViewModel,
    reminderSettings: ReminderSettings = ReminderSettings(),
    pendingNumericHabitId: Long? = null,
    onConsumePendingNumericHabit: () -> Unit = {},
    onRequestHealthConnectPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showEditor by remember { mutableStateOf(false) }
    var editingHabit by remember { mutableStateOf<Habit?>(null) }
    var detailHabitId by remember { mutableStateOf<Long?>(null) }
    var numericInputTarget by remember { mutableStateOf<HabitItemUi?>(null) }
    var showArchivedDialog by remember { mutableStateOf(false) }
    var showDateCalendarSheet by remember { mutableStateOf(false) }
    val blockExpandOverrides = remember(state.selectedDate) {
        mutableStateMapOf<Pair<String, Boolean>, Boolean>()
    }

    LaunchedEffect(Unit) {
        viewModel.syncOnTabOpened()
    }

    LaunchedEffect(pendingNumericHabitId, state.activeHabits) {
        val targetId = pendingNumericHabitId ?: return@LaunchedEffect
        val match = state.activeHabits.firstOrNull { it.habit.id == targetId }
        if (match != null) {
            viewModel.jumpToToday()
            numericInputTarget = match
            NotificationHelper.dismissHabitNotification(context, match.habit.id)
            onConsumePendingNumericHabit()
        }
    }

    val detailItem = detailHabitId?.let { id ->
        state.activeHabits.firstOrNull { it.habit.id == id }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Habits",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = state.dateLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (state.archivedHabits.isNotEmpty()) {
                        TextButton(onClick = { showArchivedDialog = true }) {
                            Icon(Icons.Rounded.Archive, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Archived")
                        }
                    }
                    TextButton(
                        onClick = {
                            editingHabit = null
                            showEditor = true
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingHabit = null
                    showEditor = true
                },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add Habit") }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "habits_date_switcher") {
                val earliestDate = remember(state.todayDate) {
                    state.todayDate.minusMonths(12).withDayOfMonth(1)
                }
                HabitsDateSwitcherRow(
                    selectedDate = state.selectedDate,
                    today = state.todayDate,
                    dateLabel = state.dateLabel,
                    canGoBack = state.selectedDate > earliestDate,
                    canGoForward = !state.isViewingToday,
                    onPreviousDay = { viewModel.stepSelectedDate(-1) },
                    onNextDay = { viewModel.stepSelectedDate(1) },
                    onOpenCalendar = { showDateCalendarSheet = true },
                    onJumpToToday = { viewModel.jumpToToday() }
                )
            }

            item(key = "habits_summary_header") {
                HabitsSummaryCard(
                    completedToday = state.completedTodayCount,
                    skippedToday = state.skippedTodayCount,
                    totalActive = state.totalActiveCount,
                    isViewingToday = state.isViewingToday,
                    isHealthConnectSupported = state.isHealthConnectSupported,
                    hasPermissions = state.hasHealthConnectPermissions,
                    missingMetrics = state.missingHealthConnectMetrics,
                    isSyncing = state.isSyncingHealthConnect,
                    statusMessage = state.healthConnectStatusMessage,
                    onConnectPermissions = onRequestHealthConnectPermissions,
                    onSyncNow = { viewModel.syncNow() }
                )
            }

            if (state.activeHabits.isEmpty()) {
                item(key = "empty_habits") {
                    EmptyHabitsCard(
                        onAddHabit = {
                            editingHabit = null
                            showEditor = true
                        }
                    )
                }
            } else {
                state.timeBlockGroups.forEach { group ->
                    val isAllResolved = group.isAllResolved
                    val isExpanded = blockExpandOverrides[group.stableKey to isAllResolved] ?: !isAllResolved

                    item(key = "habit_header_${group.stableKey}") {
                        HabitTimeBlockHeader(
                            group = group,
                            isExpanded = isExpanded,
                            onToggleExpand = {
                                blockExpandOverrides[group.stableKey to isAllResolved] = !isExpanded
                            }
                        )
                    }

                    if (isExpanded) {
                        items(
                            items = group.habits,
                            key = { it.habit.id }
                        ) { item ->
                            HabitCard(
                                item = item,
                                onOpenDetail = { detailHabitId = item.habit.id },
                                onToggleYesNo = {
                                    blockExpandOverrides.remove(group.stableKey to true)
                                    viewModel.toggleYesNo(item.habit.id)
                                },
                                onIncrement = { delta ->
                                    blockExpandOverrides.remove(group.stableKey to true)
                                    viewModel.adjustNumeric(item, delta)
                                },
                                onOpenNumericInput = { numericInputTarget = item },
                                onSkipToday = {
                                    val prevCompleted = item.isCompletedToday
                                    val prevValue = item.todayValue
                                    val isNumeric = item.habit.type == HabitType.NUMERIC
                                    val targetEpochDay = state.selectedDate.toEpochDay()
                                    blockExpandOverrides.remove(group.stableKey to true)
                                    viewModel.skipHabitToday(item.habit.id)
                                    scope.launch {
                                        snackbarHostState.currentSnackbarData?.dismiss()
                                        val result = snackbarHostState.showSnackbar(
                                            message = "Skipped ${item.habit.name}",
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (result == SnackbarResult.ActionPerformed) {
                                            viewModel.restoreHabitAfterSkipUndo(
                                                habitId = item.habit.id,
                                                dateEpochDay = targetEpochDay,
                                                previousCompleted = prevCompleted,
                                                previousValue = prevValue,
                                                isNumeric = isNumeric
                                            )
                                        }
                                    }
                                },
                                onUnskipToday = { viewModel.unskipHabitToday(item.habit.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        HabitEditorDialog(
            initialHabit = editingHabit,
            reminderSettings = reminderSettings,
            onLoadHealthConnectSources = { metric ->
                viewModel.discoverHealthConnectSources(metric)
            },
            onDismiss = { showEditor = false },
            onSave = { habit ->
                viewModel.saveHabit(habit)
                showEditor = false
            }
        )
    }

    if (showDateCalendarSheet) {
        HabitsCalendarPickerSheet(
            selectedDate = state.selectedDate,
            today = state.todayDate,
            habits = state.activeHabits.map { it.habit } + state.archivedHabits,
            logs = state.allRecentLogs,
            onSelectDate = { date -> viewModel.selectDate(date) },
            onJumpToToday = { viewModel.jumpToToday() },
            onDismiss = { showDateCalendarSheet = false }
        )
    }

    detailItem?.let { item ->
        HabitDetailSheet(
            item = item,
            initialDate = state.selectedDate,
            reminderSettings = reminderSettings,
            onDismiss = { detailHabitId = null },
            onMarkDateDone = { epochDay ->
                viewModel.markHabitCompletedOnDate(item.habit.id, epochDay)
            },
            onSkipDate = { epochDay ->
                viewModel.skipHabitOnDate(item.habit.id, epochDay)
            },
            onMarkDateMissed = { epochDay ->
                viewModel.markHabitMissedOnDate(item.habit.id, epochDay)
            },
            onSetNumericDateValue = { epochDay, value ->
                viewModel.setNumericValueOnDate(item.habit.id, epochDay, value)
            },
            onEdit = {
                detailHabitId = null
                editingHabit = item.habit
                showEditor = true
            },
            onArchive = {
                detailHabitId = null
                viewModel.archiveHabit(item.habit.id)
            },
            onDelete = {
                detailHabitId = null
                viewModel.deleteHabit(item.habit.id)
            },
            isSyncingHealthConnect = state.isSyncingHealthConnect,
            onResyncHealthConnect = {
                viewModel.resyncHabit(item.habit.id)
            },
            onManageHealthConnectPermissions = onRequestHealthConnectPermissions
        )
    }

    numericInputTarget?.let { target ->
        NumericValueDialog(
            item = target,
            onDismiss = { numericInputTarget = null },
            onConfirm = { value ->
                val targetGroupKey = target.habit.reminderTimeMinutes
                    ?.let { reminderSettings.deriveTimeBlock(it).name }
                    ?: "ANYTIME"
                blockExpandOverrides.remove(targetGroupKey to true)
                viewModel.setNumericValue(target.habit.id, value)
                numericInputTarget = null
            }
        )
    }

    if (showArchivedDialog) {
        ArchivedHabitsDialog(
            archived = state.archivedHabits,
            onDismiss = { showArchivedDialog = false },
            onRestore = { habit -> viewModel.unarchiveHabit(habit.id) },
            onDelete = { habit -> viewModel.deleteHabit(habit.id) }
        )
    }
}

@Composable
private fun HabitsDateSwitcherRow(
    selectedDate: LocalDate,
    today: LocalDate,
    dateLabel: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onOpenCalendar: () -> Unit,
    onJumpToToday: () -> Unit
) {
    val label = when (selectedDate) {
        today -> "Today • $dateLabel"
        today.minusDays(1) -> "Yesterday • $dateLabel"
        else -> dateLabel
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onPreviousDay, enabled = canGoBack) {
            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous day")
        }

        Surface(
            onClick = onOpenCalendar,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CalendarMonth,
                    contentDescription = "Open calendar",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall
                )
            }
        }

        IconButton(onClick = onNextDay, enabled = canGoForward) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Next day")
        }

        if (selectedDate != today) {
            TextButton(onClick = onJumpToToday) {
                Text("Today")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitsSummaryCard(
    completedToday: Int,
    skippedToday: Int,
    totalActive: Int,
    isViewingToday: Boolean,
    isHealthConnectSupported: Boolean,
    hasPermissions: Boolean,
    missingMetrics: List<HealthConnectMetric>,
    isSyncing: Boolean,
    statusMessage: String?,
    onConnectPermissions: () -> Unit,
    onSyncNow: () -> Unit
) {
    val progress = if (totalActive > 0) {
        ((completedToday + skippedToday).toFloat() / totalActive.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isViewingToday) "Today's Habits" else "Day's Habits",
                    style = MaterialTheme.typography.titleMedium
                )
                val summaryText = when {
                    totalActive <= 0 -> "No habits yet"
                    skippedToday > 0 -> "$completedToday of $totalActive done • $skippedToday skipped"
                    else -> "$completedToday of $totalActive done"
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (totalActive > 0) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (isHealthConnectSupported) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = onConnectPermissions,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                when {
                                    missingMetrics.isNotEmpty() -> "Grant Health Connect access"
                                    hasPermissions -> "Health Connect linked"
                                    else -> "Connect Health Connect"
                                }
                            )
                        }
                    )
                    if (hasPermissions) {
                        AssistChip(
                            onClick = { if (!isSyncing) onSyncNow() },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(if (isSyncing) "Syncing..." else "Sync Now") }
                        )
                    }
                }
                if (missingMetrics.isNotEmpty()) {
                    Text(
                        text = "Missing access for active habits: ${missingMetrics.joinToString(", ") { it.displayName }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                statusMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHabitsCard(onAddHabit: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Build your daily habits",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Create Yes/No or numeric habits with daily, weekday, or weekly targets, and optionally auto-complete them via Health Connect.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onAddHabit) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add First Habit")
            }
        }
    }
}

@Composable
private fun HabitTimeBlockHeader(
    group: HabitTimeBlockGroup,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val icon = when (group.timeBlock) {
        TimeBlock.MORNING -> Icons.Rounded.WbSunny
        TimeBlock.AFTERNOON -> Icons.Rounded.WbTwilight
        TimeBlock.EVENING -> Icons.Rounded.NightsStay
        TimeBlock.BEDTIME -> Icons.Rounded.Bedtime
        null -> Icons.Rounded.Schedule
    }
    val isAllResolved = group.isAllResolved
    val subtitle = buildString {
        append("${group.completedCount}/${group.habits.size} done")
        if (group.skippedCount > 0) {
            append(" • ${group.skippedCount} skipped")
        } else if (isAllResolved) {
            append(" • Done")
        }
    }

    OutlinedCard(
        onClick = onToggleExpand,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (isAllResolved) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = group.displayName,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Icon(
                imageVector = if (isExpanded) {
                    Icons.Rounded.ExpandLess
                } else {
                    Icons.Rounded.ExpandMore
                },
                contentDescription = if (isExpanded) {
                    "Collapse ${group.displayName}"
                } else {
                    "Expand ${group.displayName}"
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitCard(
    item: HabitItemUi,
    onOpenDetail: () -> Unit,
    onToggleYesNo: () -> Unit,
    onIncrement: (Double) -> Unit,
    onOpenNumericInput: () -> Unit,
    onSkipToday: () -> Unit,
    onUnskipToday: () -> Unit
) {
    val habit = item.habit
    val stats = item.stats

    Card(
        onClick = onOpenDetail,
        colors = CardDefaults.cardColors(
            containerColor = if (item.isResolvedToday) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (habit.type == HabitType.YES_NO) {
                    IconButton(onClick = onToggleYesNo) {
                        Icon(
                            imageVector = if (item.isCompletedToday) {
                                Icons.Rounded.CheckCircle
                            } else {
                                Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = if (item.isCompletedToday) "Completed" else "Mark complete",
                            tint = if (item.isCompletedToday) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = habit.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            textDecoration = if (item.isSkippedToday) {
                                TextDecoration.LineThrough
                            } else {
                                TextDecoration.None
                            }
                        ),
                        color = if (item.isResolvedToday) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    val freqText = buildString {
                        if (item.isSkippedToday) {
                            append("Skipped today")
                        } else {
                            append(
                                when (habit.frequencyType) {
                                    HabitFrequencyType.DAILY -> "Daily"
                                    HabitFrequencyType.WEEKDAYS -> "Weekdays"
                                    HabitFrequencyType.X_PER_WEEK ->
                                        "${stats.weekCompletedCount}/${stats.weekTargetCount} this week"
                                }
                            )
                            habit.reminderTimeMinutes?.let {
                                append(" • ${MedFormatters.formatMinutesOfDay(it)}")
                            }
                        }
                    }
                    Text(
                        text = freqText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!item.isResolvedToday) {
                    TextButton(
                        onClick = onSkipToday,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Skip")
                    }
                } else if (item.isSkippedToday) {
                    TextButton(
                        onClick = onUnskipToday,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Undo")
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (habit.healthConnectMetric != HealthConnectMetric.NONE) {
                        val issue = item.syncIssue
                        val badgeContainer = when (issue?.kind) {
                            HabitSyncIssueKind.SYNC_ERROR -> MaterialTheme.colorScheme.errorContainer
                            HabitSyncIssueKind.MISSING_PERMISSION,
                            HabitSyncIssueKind.UNSUPPORTED_METRIC -> MaterialTheme.colorScheme.tertiaryContainer
                            null -> MaterialTheme.colorScheme.secondaryContainer
                        }
                        val badgeContent = when (issue?.kind) {
                            HabitSyncIssueKind.SYNC_ERROR -> MaterialTheme.colorScheme.onErrorContainer
                            HabitSyncIssueKind.MISSING_PERMISSION,
                            HabitSyncIssueKind.UNSUPPORTED_METRIC -> MaterialTheme.colorScheme.onTertiaryContainer
                            null -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                        Surface(
                            color = badgeContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Text(
                                text = if (issue != null) "HC !" else "HC",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeContent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (stats.currentStreak > 0) {
                        val suffix = if (habit.frequencyType == HabitFrequencyType.X_PER_WEEK) "w" else "d"
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalFireDepartment,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${stats.currentStreak}$suffix",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (habit.type == HabitType.NUMERIC) {
                val target = (habit.targetValue ?: 1.0).coerceAtLeast(0.1)
                val progress = (item.todayValue / target).toFloat().coerceIn(0f, 1f)
                val step = when {
                    target >= 1000.0 -> 500.0
                    target >= 100.0 -> 10.0
                    else -> 1.0
                }
                val unitSuffix = habit.unit?.let { " $it" }.orEmpty()

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val targetPrefix = if (habit.comparisonMode == HabitComparisonMode.AT_MOST) "≤ " else ""
                    TextButton(onClick = onOpenNumericInput) {
                        Text(
                            text = "${MedFormatters.formatQuantity(item.todayValue)} / $targetPrefix${MedFormatters.formatQuantity(target)}$unitSuffix"
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalIconButton(
                            onClick = { onIncrement(-step) },
                            enabled = item.todayValue > 0.0
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease")
                        }
                        FilledTonalIconButton(
                            onClick = { onIncrement(step) }
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumericValueDialog(
    item: HabitItemUi,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var valueText by remember {
        mutableStateOf(
            if (item.todayValue > 0.0) MedFormatters.formatQuantity(item.todayValue) else ""
        )
    }
    val unitLabel = item.habit.unit?.let { " ($it)" }.orEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.habit.name) },
        text = {
            OutlinedTextField(
                value = valueText,
                onValueChange = { valueText = it },
                label = { Text("Today's value$unitLabel") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val parsed = (valueText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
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
private fun ArchivedHabitsDialog(
    archived: List<Habit>,
    onDismiss: () -> Unit,
    onRestore: (Habit) -> Unit,
    onDelete: (Habit) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Archived Habits") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(archived, key = { it.id }) { habit ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = habit.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onRestore(habit) }) {
                                Icon(Icons.Rounded.Unarchive, contentDescription = "Restore ${habit.name}")
                            }
                            IconButton(onClick = { onDelete(habit) }) {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = "Delete ${habit.name}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
