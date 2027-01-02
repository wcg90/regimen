package com.regimen.app.ui.settings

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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Vaccines
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.alarms.SedentaryNudgePolicy
import com.regimen.app.backup.AutoBackupSettings
import com.regimen.app.backup.BackupManager
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.healthconnect.HabitSyncIssueKind
import com.regimen.app.healthconnect.HealthConnectPermissions
import com.regimen.app.ui.glp1.Glp1CsvImportPreviewDialog
import com.regimen.app.ui.glp1.Glp1ViewModel
import com.regimen.app.ui.meds.MedFormatters
import com.regimen.app.ui.reports.ReportsViewModel
import com.regimen.app.ui.theme.ThemeMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: ReportsViewModel,
    glp1ViewModel: Glp1ViewModel? = null,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onRequestHealthConnectPermissions: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val glp1State = glp1ViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var showAutoBackupTimePicker by remember { mutableStateOf(false) }
    var editingDefaultBlock by remember { mutableStateOf<TimeBlock?>(null) }
    var showBackfillPicker by remember { mutableStateOf(false) }
    var testNotificationStatus by remember { mutableStateOf<String?>(null) }
    var isBatteryUnrestricted by remember {
        mutableStateOf(SettingsDiagnosticsHelper.isIgnoringBatteryOptimizations(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryUnrestricted = SettingsDiagnosticsHelper.isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    val importGlp1CsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            glp1ViewModel?.parseCsvFromUri(context, uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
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

            item(key = "alarms_and_hc_permissions") {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Alarms & Health Connect",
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Battery Usage (Unrestricted)",
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Text(
                                    text = if (isBatteryUnrestricted) {
                                        "Unrestricted"
                                    } else {
                                        "Optimized (may delay alarms)"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isBatteryUnrestricted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
                                )
                            }
                            if (!isBatteryUnrestricted) {
                                TextButton(
                                    onClick = {
                                        SettingsDiagnosticsHelper.openBatteryOptimizationSettings(context)
                                    }
                                ) {
                                    Text("Open Settings")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val sent = SettingsDiagnosticsHelper.sendTestReminderNotification(context)
                                testNotificationStatus = if (sent) {
                                    "Test notification sent"
                                } else {
                                    "Grant notification permission first"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Send Test Notification")
                        }
                        testNotificationStatus?.let { status ->
                            Text(
                                text = status,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        HorizontalDivider()
                        Text(
                            text = "Snooze Duration",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ReminderSettings.ALLOWED_SNOOZE_OPTIONS.forEach { minutes ->
                                FilterChip(
                                    selected = state.reminderSettings.snoozeMinutes == minutes,
                                    onClick = { viewModel.setSnoozeMinutes(minutes) },
                                    label = { Text("${minutes}m") }
                                )
                            }
                        }
                        Text(
                            text = "Default Time Blocks",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Shared preset times for medications and habits",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            TimeBlock.entries.forEach { block ->
                                val blockMinutes = state.reminderSettings.defaultMinutesFor(block)
                                Surface(
                                    onClick = { editingDefaultBlock = block },
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = block.displayName,
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        Text(
                                            text = MedFormatters.formatMinutesOfDay(blockMinutes),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                        if (state.isHealthConnectSupported) {
                            HorizontalDivider()
                            val hcRowGranted = state.hasAnyHealthConnectPermission &&
                                state.missingHealthConnectMetrics.isEmpty()
                            PermissionRow(
                                label = "Health Connect Access",
                                granted = hcRowGranted,
                                actionLabel = if (state.hasAnyHealthConnectPermission) "Manage" else "Connect",
                                onAction = onRequestHealthConnectPermissions
                            )
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Movement Nudges",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Gentle alert after consecutive inactive hours when you have an Active Hours habit",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.reminderSettings.sedentaryNudgeEnabled,
                                    onCheckedChange = viewModel::setSedentaryNudgeEnabled
                                )
                            }
                            if (state.reminderSettings.sedentaryNudgeEnabled) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    SedentaryNudgePolicy.ALLOWED_THRESHOLD_HOURS.forEach { hours ->
                                        FilterChip(
                                            selected = state.reminderSettings.sedentaryNudgeThresholdHours == hours,
                                            onClick = { viewModel.setSedentaryNudgeThresholdHours(hours) },
                                            label = { Text("After ${hours}h still") }
                                        )
                                    }
                                    val isDefaultWindow =
                                        state.reminderSettings.sedentaryNudgeStartHour == 9 &&
                                            state.reminderSettings.sedentaryNudgeEndHour == 20
                                    FilterChip(
                                        selected = isDefaultWindow,
                                        onClick = { viewModel.setSedentaryNudgeWindow(9, 20) },
                                        label = { Text("9a–8p") }
                                    )
                                    FilterChip(
                                        selected = state.reminderSettings.sedentaryNudgeStartHour == 8 &&
                                            state.reminderSettings.sedentaryNudgeEndHour == 18,
                                        onClick = { viewModel.setSedentaryNudgeWindow(8, 18) },
                                        label = { Text("8a–6p") }
                                    )
                                    FilterChip(
                                        selected = state.reminderSettings.sedentaryNudgeStartHour == 10 &&
                                            state.reminderSettings.sedentaryNudgeEndHour == 21,
                                        onClick = { viewModel.setSedentaryNudgeWindow(10, 21) },
                                        label = { Text("10a–9p") }
                                    )
                                }
                            }
                            if (state.healthConnectSyncIssues.isNotEmpty()) {
                                val hasSyncError = state.healthConnectSyncIssues.any {
                                    it.kind == HabitSyncIssueKind.SYNC_ERROR
                                }
                                val badgeContainer = if (hasSyncError) {
                                    MaterialTheme.colorScheme.errorContainer
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                }
                                val badgeContent = if (hasSyncError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                }
                                Surface(
                                    color = badgeContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = badgeContent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "Rule sync warnings (${state.healthConnectSyncIssues.size})",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = badgeContent
                                            )
                                            state.healthConnectSyncIssues.forEach { issue ->
                                                Text(
                                                    text = "${issue.habitName}: ${issue.message}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = badgeContent
                                                )
                                            }
                                        }
                                    }
                                }
                            }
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
                                    Text("Backfill / Re-sync")
                                }
                                OutlinedButton(
                                    onClick = { HealthConnectPermissions.openManagePermissions(context) },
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

            if (glp1ViewModel != null && glp1State != null) {
                item(key = "glp1_tracking") {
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
                                        text = "GLP-1 Tracking",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Show the dedicated GLP-1 tab for shots, vial stockpiles, PK curves, and titration analytics.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = glp1State.settings.glp1TabEnabled,
                                    onCheckedChange = glp1ViewModel::setGlp1TabEnabled
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    importGlp1CsvLauncher.launch(
                                        arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Vaccines,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Import GLP-1 CSV")
                            }
                            glp1State.statusMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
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

            item {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        FeedbackSupportContent(showHeaderTitle = true)
                    }
                }
            }
        }
    }

    editingDefaultBlock?.let { block ->
        val initialMinutes = state.reminderSettings.defaultMinutesFor(block)
        val pickerState = rememberTimePickerState(
            initialHour = initialMinutes / 60,
            initialMinute = initialMinutes % 60,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { editingDefaultBlock = null },
            title = { Text("Default ${block.displayName} Time") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setDefaultTimeBlockMinutes(
                            block = block,
                            timeMinutes = pickerState.hour * 60 + pickerState.minute
                        )
                        editingDefaultBlock = null
                    }
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingDefaultBlock = null }) {
                    Text("Cancel")
                }
            }
        )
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
                HealthConnectPermissions.openManagePermissions(context)
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Restore Backup?") },
            text = {
                Text(
                    "Restoring will replace all current medications, schedules, habits, GLP-1 records, and logs in Regimen with the data in this backup file."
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

    if (glp1ViewModel != null && glp1State?.csvImportPreview != null) {
        Glp1CsvImportPreviewDialog(
            preview = glp1State.csvImportPreview,
            medications = glp1State.medications,
            currentLinkedMedId = glp1State.settings.linkedMedicationId,
            onDismiss = glp1ViewModel::dismissCsvPreview,
            onConfirmImport = { medId, createMed ->
                glp1ViewModel.confirmCsvImport(medId, createMed)
            }
        )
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
        title = { Text("Backfill / Re-sync Health Connect") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Import past Health Connect data and re-evaluate linked habits under each habit's selected source filter. Stale Health Connect logs that no longer qualify are removed without touching manual logs.",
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
