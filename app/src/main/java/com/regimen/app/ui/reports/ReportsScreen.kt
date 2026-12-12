package com.regimen.app.ui.reports

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.regimen.app.backup.AutoBackupSettings
import com.regimen.app.backup.BackupManager
import com.regimen.app.domain.ComplianceReport
import com.regimen.app.domain.ReportWindow
import com.regimen.app.export.GeminiShareLauncher
import com.regimen.app.ui.meds.MedFormatters
import com.regimen.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onRequestHealthConnectPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showAutoBackupTimePicker by remember { mutableStateOf(false) }
    var showBackfillPicker by remember { mutableStateOf(false) }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCsvToUri(context, uri)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackup(context, uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
        }
    }

    val createAutoBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.selectAutoBackupFile(context, uri)
        }
    }

    val openAutoBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.selectAutoBackupFile(context, uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Reports",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "compliance_dashboard") {
                ComplianceDashboardCard(
                    selectedWindow = state.selectedWindow,
                    report = state.complianceReport,
                    isBusy = state.isBusy,
                    statusMessage = state.statusMessage,
                    onSelectWindow = { viewModel.selectWindow(it) },
                    onAnalyzeInGemini = {
                        scope.launch {
                            val payload = viewModel.buildGeminiSharePayload()
                            GeminiShareLauncher.launchGemini(context, payload)
                        }
                    },
                    onGenericShare = {
                        scope.launch {
                            val payload = viewModel.buildGeminiSharePayload()
                            GeminiShareLauncher.launchGenericShare(context, payload)
                        }
                    },
                    onCopyForGemini = {
                        scope.launch {
                            val payload = viewModel.buildGeminiSharePayload()
                            GeminiShareLauncher.copyToClipboard(context, payload)
                            viewModel.showStatusMessage("Copied ${state.selectedWindow.label} Gemini report to clipboard.")
                        }
                    },
                    onExportCsv = {
                        exportCsvLauncher.launch("regimen-report-${LocalDate.now()}.csv")
                    }
                )
            }

            state.complianceReport?.let { report ->
                if (report.medSummaries.isNotEmpty() || report.totalPrnDoses > 0) {
                    item(key = "med_breakdown") {
                        MedBreakdownCard(report = report)
                    }
                }
                if (report.habitSummaries.isNotEmpty()) {
                    item(key = "habit_breakdown") {
                        HabitBreakdownCard(report = report)
                    }
                }
            }

            item(key = "auto_daily_backup") {
                AutoDailyBackupCard(
                    settings = state.autoBackupSettings,
                    isRunning = state.isAutoBackupRunning,
                    onToggleEnabled = { enabled ->
                        if (enabled && state.autoBackupSettings.autoBackupUri.isNullOrBlank()) {
                            viewModel.setAutoBackupEnabled(true)
                            createAutoBackupFileLauncher.launch(BackupManager.DEFAULT_AUTO_BACKUP_FILENAME)
                        } else {
                            viewModel.setAutoBackupEnabled(enabled)
                        }
                    },
                    onCreateTargetFile = {
                        createAutoBackupFileLauncher.launch(BackupManager.DEFAULT_AUTO_BACKUP_FILENAME)
                    },
                    onPickExistingFile = {
                        openAutoBackupFileLauncher.launch(
                            arrayOf("application/json", "text/plain", "*/*")
                        )
                    },
                    onPickTime = { showAutoBackupTimePicker = true },
                    onBackUpNow = { viewModel.runAutoBackupNow(context) }
                )
            }

            item(key = "backup_restore") {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Manual Backup & Restore (JSON)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Export a one-time snapshot or restore all medications, schedules, habits, and logs via Android Storage Access Framework.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (state.isBusy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    val defaultName = "regimen-backup-${LocalDate.now()}.json"
                                    exportLauncher.launch(defaultName)
                                },
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Backup, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Export")
                            }
                            OutlinedButton(
                                onClick = {
                                    importLauncher.launch(
                                        arrayOf("application/json", "text/plain", "*/*")
                                    )
                                },
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Restore")
                            }
                        }

                        state.statusMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item(key = "alarms_permissions") {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Alarm & Notification Reliability",
                            style = MaterialTheme.typography.titleMedium
                        )
                        PermissionRow(
                            label = "Notifications (POST_NOTIFICATIONS)",
                            granted = hasNotificationPermission,
                            actionLabel = "Grant",
                            onAction = onRequestNotificationPermission
                        )
                        PermissionRow(
                            label = "Exact Alarms (SCHEDULE_EXACT_ALARM)",
                            granted = state.canScheduleExactAlarms,
                            actionLabel = "Configure",
                            onAction = onRequestExactAlarmPermission
                        )
                        if (state.isHealthConnectSupported) {
                            HorizontalDivider()
                            PermissionRow(
                                label = "Health Connect Access",
                                granted = state.hasAnyHealthConnectPermission,
                                actionLabel = "Connect",
                                onAction = onRequestHealthConnectPermissions
                            )
                            if (state.hasAnyHealthConnectPermission && !state.hasHealthConnectHistoryPermission) {
                                Text(
                                    text = "History access (READ_HEALTH_DATA_HISTORY) is not granted yet — backfill is limited to 30 days until enabled in Health Connect.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (state.isBackfillingHealthConnect) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { showBackfillPicker = true },
                                    enabled = state.hasAnyHealthConnectPermission && !state.isBackfillingHealthConnect,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Backfill History")
                                }
                                OutlinedButton(
                                    onClick = onRequestHealthConnectPermissions,
                                    enabled = !state.isBackfillingHealthConnect
                                ) {
                                    Text("Permissions")
                                }
                            }
                            state.backfillStatusMessage?.let { message ->
                                Text(
                                    text = message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            item(key = "appearance") {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Appearance",
                            style = MaterialTheme.typography.titleMedium
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.themeSettings.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Material You dynamic color",
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    Text(
                                        text = "Adapt palette to your wallpaper colors",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.themeSettings.dynamicColor,
                                    onCheckedChange = { viewModel.setDynamicColor(it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAutoBackupTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = state.autoBackupSettings.autoBackupHour,
            initialMinute = state.autoBackupSettings.autoBackupMinute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showAutoBackupTimePicker = false },
            title = { Text("Daily Auto-Backup Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setAutoBackupTime(pickerState.hour, pickerState.minute)
                        showAutoBackupTimePicker = false
                    }
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAutoBackupTimePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showBackfillPicker) {
        BackfillRangePickerDialog(
            hasHistoryPermission = state.hasHealthConnectHistoryPermission,
            onDismiss = { showBackfillPicker = false },
            onSelectDays = { days ->
                showBackfillPicker = false
                viewModel.runHealthConnectBackfill(days)
            },
            onGrantHistoryAccess = {
                showBackfillPicker = false
                onRequestHealthConnectPermissions()
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore Backup?") },
            text = {
                Text(
                    "Restoring will replace all current medications, schedules, habits, and logs in Regimen with the data in this backup file."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreUri = null
                        viewModel.importBackup(context, uri)
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ComplianceDashboardCard(
    selectedWindow: ReportWindow,
    report: ComplianceReport?,
    isBusy: Boolean,
    statusMessage: String?,
    onSelectWindow: (ReportWindow) -> Unit,
    onAnalyzeInGemini: () -> Unit,
    onGenericShare: () -> Unit,
    onCopyForGemini: () -> Unit,
    onExportCsv: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Compliance Reports",
                    style = MaterialTheme.typography.titleMedium
                )
                if (report != null) {
                    Text(
                        text = "${report.startDate} – ${report.endDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ReportWindow.entries.forEachIndexed { index, window ->
                    SegmentedButton(
                        selected = selectedWindow == window,
                        onClick = { onSelectWindow(window) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = ReportWindow.entries.size
                        )
                    ) {
                        Text(window.label)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatPill(
                    label = "Med Adherence",
                    value = report?.let { "${it.overallMedAdherencePercent}%" } ?: "—"
                )
                StatPill(
                    label = "Habit Completion",
                    value = report?.let { "${it.overallHabitCompletionPercent}%" } ?: "—"
                )
                StatPill(
                    label = "Streaks / Alerts",
                    value = report?.let { "${it.activeStreakCount} / ${it.lowSupplyMedCount}" } ?: "—"
                )
            }

            Button(
                onClick = onAnalyzeInGemini,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Analyze in Gemini")
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onGenericShare,
                    enabled = !isBusy
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                FilledTonalButton(
                    onClick = onCopyForGemini,
                    enabled = !isBusy
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy")
                }
                OutlinedButton(
                    onClick = onExportCsv,
                    enabled = !isBusy
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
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

@Composable
private fun MedBreakdownCard(report: ComplianceReport) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Medications (${report.window.label})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "PRN doses: ${report.totalPrnDoses}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            report.medSummaries.forEachIndexed { index, med ->
                if (index > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (med.currentDosage.isNotEmpty()) {
                                "${med.name} • ${med.currentDosage}"
                            } else {
                                med.name
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${med.adherencePercent}%",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${med.takenCount}/${med.expectedCount} taken • ${med.skippedCount} skipped • ${med.missedCount} missed",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (med.isLowSupply) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "Low: ${MedFormatters.formatQuantity(med.pillCount)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitBreakdownCard(report: ComplianceReport) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Habits (${report.window.label})",
                style = MaterialTheme.typography.titleMedium
            )

            report.habitSummaries.forEachIndexed { index, habit ->
                if (index > 0) HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = habit.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            if (habit.isHealthConnectLinked) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = "HC",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${habit.completedCount}/${habit.targetCount} completed (${habit.completionPercent}%)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (habit.currentStreak > 0) {
                        val suffix = if (habit.isWeeklyTarget) "w" else "d"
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
                                    text = "${habit.currentStreak}$suffix",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoDailyBackupCard(
    settings: AutoBackupSettings,
    isRunning: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onCreateTargetFile: () -> Unit,
    onPickExistingFile: () -> Unit,
    onPickTime: () -> Unit,
    onBackUpNow: () -> Unit
) {
    val hasFile = !settings.autoBackupUri.isNullOrBlank()
    val scheduledMinutes = settings.autoBackupHour * 60 + settings.autoBackupMinute

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Automatic Daily Backup",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Overwrites your selected Google Drive or local SAF file daily when connected.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoBackupEnabled,
                    onCheckedChange = onToggleEnabled
                )
            }

            if (isRunning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Backup Destination File",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = settings.autoBackupDisplayName
                        ?: if (hasFile) "Selected SAF file" else "No Drive/local file selected",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (hasFile) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onCreateTargetFile,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create File")
                }
                OutlinedButton(
                    onClick = onPickExistingFile,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pick Existing")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickTime,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Daily: ${MedFormatters.formatMinutesOfDay(scheduledMinutes)}")
                }
                Button(
                    onClick = onBackUpNow,
                    enabled = hasFile && !isRunning,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Back Up Now")
                }
            }

            settings.lastAutoBackupError?.let { error ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            settings.lastAutoBackupAt?.let { timestamp ->
                val formatted = remember(timestamp) {
                    val formatter = DateTimeFormatter.ofPattern("MMM d, yyyy 'at' h:mm a", Locale.getDefault())
                    Instant.ofEpochMilli(timestamp)
                        .atZone(ZoneId.systemDefault())
                        .format(formatter)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Last auto-backup: $formatted",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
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

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = if (granted) "Granted" else "Action required",
                style = MaterialTheme.typography.bodyMedium,
                color = if (granted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.tertiary
                }
            )
        }
        if (!granted) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun BackfillRangePickerDialog(
    hasHistoryPermission: Boolean,
    onDismiss: () -> Unit,
    onSelectDays: (Int) -> Unit,
    onGrantHistoryAccess: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backfill Health Connect History") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Import past Weight, Steps, Walking Sessions, and Blood Pressure readings into linked habits without overwriting any manual logs.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = { onSelectDays(30) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("30 Days")
                }

                FilledTonalButton(
                    onClick = { onSelectDays(90) },
                    enabled = hasHistoryPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("90 Days")
                }

                FilledTonalButton(
                    onClick = { onSelectDays(365) },
                    enabled = hasHistoryPermission,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("1 Year (365 Days)")
                }

                if (!hasHistoryPermission) {
                    Text(
                        text = "Grant Health Connect History access (READ_HEALTH_DATA_HISTORY) to unlock 90-day and 1-year backfill.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    TextButton(
                        onClick = onGrantHistoryAccess,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Grant History Access")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
