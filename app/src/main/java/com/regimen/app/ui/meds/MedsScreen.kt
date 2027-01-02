package com.regimen.app.ui.meds

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.TimeBlock
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedsScreen(
    viewModel: MedsViewModel,
    reminderSettings: ReminderSettings = ReminderSettings(),
    glp1LinkedMedicationId: Long? = null,
    onLogLinkedGlp1Dose: ((ScheduledDoseItem) -> Unit)? = null,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showEditor by remember { mutableStateOf(false) }
    var editingTarget by remember { mutableStateOf<MedicationWithSchedules?>(null) }
    var showManageDialog by remember { mutableStateOf(false) }
    var showPrnDialog by remember { mutableStateOf(false) }
    var prnDialogDate by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var preselectedPrnId by remember { mutableStateOf<Long?>(null) }
    var refillTarget by remember { mutableStateOf<Medication?>(null) }
    var showDateCalendarSheet by remember { mutableStateOf(false) }
    var detailMedId by remember { mutableStateOf<Long?>(null) }
    var prnExpanded by rememberSaveable { mutableStateOf(false) }
    val blockExpandOverrides = remember(state.selectedDate) {
        mutableStateMapOf<Pair<TimeBlock, Boolean>, Boolean>()
    }

    val detailMed = detailMedId?.let { id ->
        state.allMedications.firstOrNull { it.medication.id == id }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Meds",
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
                    if (state.allMedications.isNotEmpty()) {
                        TextButton(onClick = { showManageDialog = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Manage")
                        }
                    }
                    TextButton(
                        onClick = {
                            editingTarget = null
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
            if (state.hasAnyActiveMedication) {
                ExtendedFloatingActionButton(
                    onClick = {
                        preselectedPrnId = null
                        prnDialogDate = state.selectedDate
                        showPrnDialog = true
                    },
                    icon = { Icon(Icons.Rounded.Medication, contentDescription = null) },
                    text = { Text("Log Dose") }
                )
            } else {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingTarget = null
                        showEditor = true
                    },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add Med") }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "date_switcher") {
                val earliestDate = remember(state.todayDate) {
                    state.todayDate.minusMonths(12).withDayOfMonth(1)
                }
                MedsDateSwitcherRow(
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

            if (!state.canScheduleExactAlarms || !hasNotificationPermission) {
                item(key = "permission_banner") {
                    PermissionWarningCard(
                        needsNotifications = !hasNotificationPermission,
                        needsExactAlarms = !state.canScheduleExactAlarms,
                        onRequestNotifications = onRequestNotificationPermission,
                        onRequestExactAlarms = onRequestExactAlarmPermission
                    )
                }
            }

            if (state.totalScheduledToday > 0) {
                item(key = "adherence_summary") {
                    DailyProgressCard(
                        taken = state.takenScheduledToday,
                        skipped = state.skippedScheduledToday,
                        total = state.totalScheduledToday,
                        isViewingToday = state.isViewingToday
                    )
                }
            }

            if (state.allMedications.isEmpty()) {
                item(key = "empty_state") {
                    EmptyTodayCard(
                        onAddMedication = {
                            editingTarget = null
                            showEditor = true
                        }
                    )
                }
            } else if (
                state.timeBlockGroups.isEmpty() &&
                state.prnMedications.isEmpty() &&
                state.todayPrnLogs.isEmpty()
            ) {
                item(key = "empty_day_state") {
                    NoDosesTodayCard(
                        isViewingToday = state.isViewingToday,
                        canLogOffSchedule = state.hasAnyActiveMedication,
                        onLogOffSchedule = {
                            preselectedPrnId = null
                            prnDialogDate = state.selectedDate
                            showPrnDialog = true
                        }
                    )
                }
            }

            state.timeBlockGroups.forEach { group ->
                val isAllResolved = group.pendingCount == 0
                val isExpanded = blockExpandOverrides[group.timeBlock to isAllResolved] ?: !isAllResolved

                item(key = "header_${group.timeBlock.name}") {
                    TimeBlockHeader(
                        group = group,
                        isExpanded = isExpanded,
                        onToggleExpand = {
                            blockExpandOverrides[group.timeBlock to isAllResolved] = !isExpanded
                        },
                        onTakeAll = {
                            val pendingDoses = group.doses.filter { !it.isResolved }
                            blockExpandOverrides.remove(group.timeBlock to true)
                            viewModel.takeAllInBlock(group)
                            if (pendingDoses.isNotEmpty()) {
                                val count = pendingDoses.size
                                val label = if (count == 1) "dose" else "doses"
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val result = snackbarHostState.showSnackbar(
                                        message = "Marked $count ${group.timeBlock.displayName.lowercase()} $label taken",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        viewModel.clearDoseLogs(pendingDoses)
                                    }
                                }
                            }
                        }
                    )
                }
                if (isExpanded) {
                    items(
                        items = group.doses,
                        key = { "dose_${it.schedule.id}" }
                    ) { dose ->
                        ScheduledDoseCard(
                            dose = dose,
                            onToggle = {
                                if (!dose.isTaken &&
                                    glp1LinkedMedicationId != null &&
                                    dose.medication.id == glp1LinkedMedicationId &&
                                    onLogLinkedGlp1Dose != null
                                ) {
                                    onLogLinkedGlp1Dose(dose)
                                } else {
                                    blockExpandOverrides.remove(group.timeBlock to true)
                                    viewModel.toggleDose(dose)
                                }
                            },
                            onSkip = {
                                val wasTaken = dose.isTaken
                                blockExpandOverrides.remove(group.timeBlock to true)
                                viewModel.skipDose(dose)
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val result = snackbarHostState.showSnackbar(
                                        message = "Skipped ${dose.medication.name}",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        if (wasTaken) {
                                            viewModel.markDoseTaken(dose)
                                        } else {
                                            viewModel.clearDoseLog(dose)
                                        }
                                    }
                                }
                            },
                            onUndo = { viewModel.clearDoseLog(dose) },
                            onRefill = { refillTarget = dose.medication },
                            onOpenCalendar = { detailMedId = dose.medication.id },
                            onLogExtraDose = {
                                preselectedPrnId = dose.medication.id
                                prnDialogDate = state.selectedDate
                                showPrnDialog = true
                            },
                            onEdit = {
                                val match = state.allMedications.firstOrNull {
                                    it.medication.id == dose.medication.id
                                }
                                if (match != null) {
                                    editingTarget = match
                                    showEditor = true
                                }
                            }
                        )
                    }
                }
            }

            if (state.prnMedications.isNotEmpty()) {
                item(key = "prn_header") {
                    val prnCount = state.prnMedications.size
                    val lowSupplyCount = state.prnMedications.count { it.isLowSupply() }
                    val prnOnlyLoggedCount = state.todayPrnLogs.count { it.isPrnMedication }
                    val prnSubtitle = buildString {
                        append(if (prnCount == 1) "1 medication" else "$prnCount medications")
                        if (lowSupplyCount > 0) {
                            append(" • $lowSupplyCount low supply")
                        }
                        if (prnOnlyLoggedCount > 0) {
                            append(" • $prnOnlyLoggedCount logged")
                        }
                    }

                    OutlinedCard(
                        onClick = { prnExpanded = !prnExpanded },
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "As Needed (PRN)",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = prnSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (lowSupplyCount > 0) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        preselectedPrnId = null
                                        prnDialogDate = state.selectedDate
                                        showPrnDialog = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Log")
                                }
                                Icon(
                                    imageVector = if (prnExpanded) {
                                        Icons.Rounded.ExpandLess
                                    } else {
                                        Icons.Rounded.ExpandMore
                                    },
                                    contentDescription = if (prnExpanded) {
                                        "Collapse PRN medications"
                                    } else {
                                        "Expand PRN medications"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (prnExpanded) {
                    items(
                        items = state.prnMedications,
                        key = { "prn_med_${it.id}" }
                    ) { med ->
                        PrnMedicationCard(
                            medication = med,
                            onLog = {
                                preselectedPrnId = med.id
                                prnDialogDate = state.selectedDate
                                showPrnDialog = true
                            },
                            onRefill = { refillTarget = med },
                            onOpenCalendar = { detailMedId = med.id },
                            onEdit = {
                                val match = state.allMedications.firstOrNull {
                                    it.medication.id == med.id
                                }
                                if (match != null) {
                                    editingTarget = match
                                    showEditor = true
                                }
                            }
                        )
                    }
                }
            }

            if (state.todayPrnLogs.isNotEmpty()) {
                item(key = "prn_logs_label") {
                    val hasPrn = state.todayPrnLogs.any { it.isPrnMedication }
                    val hasOffSchedule = state.todayPrnLogs.any { !it.isPrnMedication }
                    val suffix = when {
                        hasPrn && hasOffSchedule -> "PRN & Off-Schedule"
                        hasOffSchedule -> "Off-Schedule"
                        else -> "PRN"
                    }
                    Text(
                        text = if (state.isViewingToday) {
                            "Logged Today ($suffix)"
                        } else {
                            "Logged on ${state.dateLabel} ($suffix)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(
                    items = state.todayPrnLogs,
                    key = { "prn_log_${it.log.id}" }
                ) { item ->
                    PrnLogRow(
                        item = item,
                        onUndo = { viewModel.deletePrnLog(item.log.id) }
                    )
                }
            }
        }
    }

    if (showEditor) {
        MedicationEditorDialog(
            initialMedication = editingTarget?.medication,
            initialSchedules = editingTarget?.schedules.orEmpty(),
            reminderSettings = reminderSettings,
            onDismiss = { showEditor = false },
            onSave = { med, schedules ->
                viewModel.saveMedicationWithSchedules(med, schedules)
                showEditor = false
            }
        )
    }

    if (showPrnDialog && state.hasAnyActiveMedication) {
        PrnLogDialog(
            prnMedications = state.prnMedications,
            scheduledMedications = state.activeScheduledMedications,
            preselectedMedId = preselectedPrnId,
            defaultDate = prnDialogDate ?: state.selectedDate,
            onDismiss = { showPrnDialog = false },
            onConfirm = { medId, qty, ts ->
                viewModel.logPrnDose(medId, qty, ts)
                showPrnDialog = false
            }
        )
    }

    if (showDateCalendarSheet) {
        MedsCalendarPickerSheet(
            selectedDate = state.selectedDate,
            today = state.todayDate,
            medications = state.allMedications.map { it.medication },
            schedules = state.allMedications.flatMap { it.schedules },
            logs = state.recentMedLogs,
            onSelectDate = { date -> viewModel.selectDate(date) },
            onJumpToToday = { viewModel.jumpToToday() },
            onDismiss = { showDateCalendarSheet = false }
        )
    }

    detailMed?.let { medWithSchedules ->
        MedicationDetailSheet(
            medicationWithSchedules = medWithSchedules,
            allMedications = state.allMedications.map { it.medication },
            allSchedules = state.allMedications.flatMap { it.schedules },
            allLogs = state.recentMedLogs,
            initialDate = state.selectedDate,
            today = state.todayDate,
            onDismiss = { detailMedId = null },
            onEdit = {
                detailMedId = null
                editingTarget = medWithSchedules
                showEditor = true
            },
            onRefill = { refillTarget = medWithSchedules.medication },
            onMarkScheduleTaken = { schedule, date ->
                viewModel.markScheduleTakenOnDate(schedule, date)
            },
            onSkipSchedule = { schedule, date ->
                viewModel.skipScheduleOnDate(schedule, date)
            },
            onClearScheduleLog = { schedule, date ->
                viewModel.clearScheduleLogOnDate(schedule, date)
            },
            onLogPrnOnDate = { date ->
                detailMedId = null
                preselectedPrnId = medWithSchedules.medication.id
                prnDialogDate = date
                showPrnDialog = true
            },
            onDeletePrnLog = { logId -> viewModel.deletePrnLog(logId) }
        )
    }

    refillTarget?.let { target ->
        RefillDialog(
            medication = target,
            onDismiss = { refillTarget = null },
            onConfirm = { added ->
                viewModel.refillMedication(target.id, added)
                refillTarget = null
            }
        )
    }

    if (showManageDialog) {
        ManageMedicationsDialog(
            items = state.allMedications,
            onDismiss = { showManageDialog = false },
            onOpenCalendar = { item ->
                showManageDialog = false
                detailMedId = item.medication.id
            },
            onEdit = { item ->
                showManageDialog = false
                editingTarget = item
                showEditor = true
            },
            onRefill = { med ->
                showManageDialog = false
                refillTarget = med
            },
            onLogDose = { med ->
                showManageDialog = false
                preselectedPrnId = med.id
                prnDialogDate = state.selectedDate
                showPrnDialog = true
            },
            onToggleActive = { med ->
                viewModel.setMedicationActive(med.id, !med.isActive)
            },
            onDelete = { med ->
                viewModel.deleteMedication(med.id)
            }
        )
    }
}

@Composable
private fun PermissionWarningCard(
    needsNotifications: Boolean,
    needsExactAlarms: Boolean,
    onRequestNotifications: () -> Unit,
    onRequestExactAlarms: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = "Reminder permissions needed",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Text(
                text = "Grant exact alarms and notifications so medication reminders fire reliably on time.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (needsNotifications) {
                    Button(onClick = onRequestNotifications) {
                        Text("Allow Notifications")
                    }
                }
                if (needsExactAlarms) {
                    OutlinedButton(onClick = onRequestExactAlarms) {
                        Text("Allow Exact Alarms")
                    }
                }
            }
        }
    }
}

@Composable
private fun MedsDateSwitcherRow(
    selectedDate: java.time.LocalDate,
    today: java.time.LocalDate,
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

@Composable
private fun DailyProgressCard(
    taken: Int,
    skipped: Int,
    total: Int,
    isViewingToday: Boolean
) {
    val progress = if (total > 0) {
        ((taken + skipped).toFloat() / total.toFloat()).coerceIn(0f, 1f)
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isViewingToday) "Today's Schedule" else "Day's Schedule",
                    style = MaterialTheme.typography.titleMedium
                )
                val readout = if (skipped > 0) {
                    "$taken of $total taken • $skipped skipped"
                } else {
                    "$taken of $total taken"
                }
                Text(
                    text = readout,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun EmptyTodayCard(onAddMedication: () -> Unit) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Medication,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "No medications scheduled yet",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Add your scheduled medications or as-needed (PRN) meds to track doses, supply counts, and exact-time reminders.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onAddMedication) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Add First Medication")
            }
        }
    }
}

@Composable
private fun NoDosesTodayCard(
    isViewingToday: Boolean,
    canLogOffSchedule: Boolean,
    onLogOffSchedule: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Medication,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = if (isViewingToday) "No doses scheduled today" else "No doses scheduled on this day",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Your recurring medications aren't scheduled for this day. You can still log an extra or makeup dose off-schedule.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (canLogOffSchedule) {
                FilledTonalButton(onClick = onLogOffSchedule) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Log Off-Schedule Dose")
                }
            }
        }
    }
}

@Composable
private fun TimeBlockHeader(
    group: TimeBlockGroup,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onTakeAll: () -> Unit
) {
    val icon = when (group.timeBlock) {
        TimeBlock.MORNING -> Icons.Rounded.WbSunny
        TimeBlock.AFTERNOON -> Icons.Rounded.WbTwilight
        TimeBlock.EVENING -> Icons.Rounded.NightsStay
        TimeBlock.BEDTIME -> Icons.Rounded.Bedtime
    }
    val isAllResolved = group.pendingCount == 0
    val skippedCount = group.doses.count { it.isSkipped }
    val lowSupplyCount = group.doses.count { it.medication.isLowSupply() }
    val subtitle = buildString {
        append("${group.takenCount}/${group.doses.size} taken")
        if (skippedCount > 0) {
            append(" • $skippedCount skipped")
        } else if (isAllResolved) {
            append(" • Done")
        }
        if (!isExpanded && lowSupplyCount > 0) {
            append(" • Low supply")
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
                        text = group.timeBlock.displayName,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (!isExpanded && lowSupplyCount > 0) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (group.pendingCount > 0) {
                    FilledTonalButton(onClick = onTakeAll) {
                        Icon(
                            Icons.Rounded.DoneAll,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Take All")
                    }
                }
                Icon(
                    imageVector = if (isExpanded) {
                        Icons.Rounded.ExpandLess
                    } else {
                        Icons.Rounded.ExpandMore
                    },
                    contentDescription = if (isExpanded) {
                        "Collapse ${group.timeBlock.displayName}"
                    } else {
                        "Expand ${group.timeBlock.displayName}"
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ScheduledDoseCard(
    dose: ScheduledDoseItem,
    onToggle: () -> Unit,
    onSkip: () -> Unit,
    onUndo: () -> Unit,
    onRefill: () -> Unit,
    onOpenCalendar: () -> Unit,
    onLogExtraDose: () -> Unit,
    onEdit: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val med = dose.medication
    val displayedDosage = dose.log?.dosageSnapshot ?: med.formattedDosage()

    Card(
        onClick = onToggle,
        colors = CardDefaults.cardColors(
            containerColor = if (dose.isResolved) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggle) {
                    Icon(
                        imageVector = if (dose.isTaken) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.RadioButtonUnchecked
                        },
                        contentDescription = if (dose.isTaken) "Mark not taken" else "Mark taken",
                        tint = if (dose.isTaken) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(28.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append(med.name)
                            if (displayedDosage.isNotEmpty()) {
                                append(" • ")
                                append(displayedDosage)
                            }
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            textDecoration = if (dose.isResolved) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = if (dose.isResolved) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    val statusSubtitle = when {
                        dose.isTaken && dose.log != null ->
                            "Taken at ${MedFormatters.formatEpochTime(dose.log.loggedAt)}"
                        dose.isSkipped ->
                            "Skipped • Scheduled ${MedFormatters.formatMinutesOfDay(dose.schedule.timeMinutes)}"
                        else ->
                            "${MedFormatters.formatMinutesOfDay(dose.schedule.timeMinutes)} • ${DaysOfWeekMask.formatSummary(dose.schedule.daysOfWeekMask)}"
                    }
                    Text(
                        text = statusSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!dose.isResolved) {
                    TextButton(
                        onClick = onSkip,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Skip")
                    }
                } else if (dose.isSkipped) {
                    TextButton(
                        onClick = onUndo,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("Undo")
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("History / Calendar") },
                            leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenCalendar()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Log extra dose") },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onLogExtraDose()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit med / dosage") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            }
                        )
                        if (!dose.isSkipped) {
                            DropdownMenuItem(
                                text = { Text("Skip dose") },
                                onClick = {
                                    menuExpanded = false
                                    onSkip()
                                }
                            )
                        }
                        if (dose.isResolved) {
                            DropdownMenuItem(
                                text = { Text("Clear log (undo)") },
                                onClick = {
                                    menuExpanded = false
                                    onUndo()
                                }
                            )
                        }
                    }
                }
            }

            SupplyBadgeRow(
                medication = med,
                onRefill = onRefill
            )
        }
    }
}

@Composable
private fun PrnMedicationCard(
    medication: Medication,
    onLog: () -> Unit,
    onRefill: () -> Unit,
    onOpenCalendar: () -> Unit,
    onEdit: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val dosage = medication.formattedDosage()
                    Text(
                        text = if (dosage.isNotEmpty()) "${medication.name} • $dosage" else medication.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "As Needed (PRN)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenCalendar) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = "History for ${medication.name}")
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit ${medication.name}")
                    }
                    FilledTonalButton(onClick = onLog) {
                        Text("Log")
                    }
                }
            }

            SupplyBadgeRow(
                medication = medication,
                onRefill = onRefill
            )
        }
    }
}

@Composable
private fun SupplyBadgeRow(
    medication: Medication,
    onRefill: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (medication.isLowSupply()) {
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = "Low supply: ${MedFormatters.formatQuantity(medication.pillCount)} left",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        } else {
            Text(
                text = "Supply: ${MedFormatters.formatQuantity(medication.pillCount)} left",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AssistChip(
            onClick = onRefill,
            label = { Text("+ Refill") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            colors = AssistChipDefaults.assistChipColors()
        )
    }
}

@Composable
private fun PrnLogRow(
    item: PrnLogItem,
    onUndo: () -> Unit
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = buildString {
                        append(item.medicationName)
                        if (item.log.dosageSnapshot.isNotEmpty()) {
                            append(" • ")
                            append(item.log.dosageSnapshot)
                        }
                    },
                    style = MaterialTheme.typography.titleMedium
                )
                val subtitle = buildString {
                    if (!item.isPrnMedication) {
                        append("Off-schedule • ")
                    }
                    append("Qty ${MedFormatters.formatQuantity(item.log.quantityTaken)} • ${MedFormatters.formatEpochTime(item.log.loggedAt)}")
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onUndo) {
                Text("Undo")
            }
        }
    }
}

@Composable
private fun ManageMedicationsDialog(
    items: List<MedicationWithSchedules>,
    onDismiss: () -> Unit,
    onOpenCalendar: (MedicationWithSchedules) -> Unit,
    onEdit: (MedicationWithSchedules) -> Unit,
    onRefill: (Medication) -> Unit,
    onLogDose: (Medication) -> Unit,
    onToggleActive: (Medication) -> Unit,
    onDelete: (Medication) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage Medications") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.medication.id }) { item ->
                    val med = item.medication
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${med.name} ${med.formattedDosage()}".trim(),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    val meta = buildString {
                                        append(if (med.isPrn) "PRN" else "${item.schedules.size} schedule(s)")
                                        append(" • Supply: ${MedFormatters.formatQuantity(med.pillCount)}")
                                        if (!med.isActive) append(" • Paused")
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onOpenCalendar(item) }) {
                                    Icon(Icons.Rounded.CalendarMonth, contentDescription = "History for ${med.name}")
                                }
                                IconButton(onClick = { onEdit(item) }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${med.name}")
                                }
                                IconButton(onClick = { onDelete(med) }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Delete ${med.name}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (med.isActive) {
                                    TextButton(onClick = { onLogDose(med) }) {
                                        Text("Log dose")
                                    }
                                }
                                TextButton(onClick = { onRefill(med) }) {
                                    Text("+ Refill")
                                }
                                TextButton(onClick = { onToggleActive(med) }) {
                                    Text(if (med.isActive) "Pause" else "Activate")
                                }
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
