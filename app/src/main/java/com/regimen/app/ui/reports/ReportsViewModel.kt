package com.regimen.app.ui.reports

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.alarms.ReminderPreferences
import com.regimen.app.alarms.ReminderSettings
import com.regimen.app.backup.AutoBackupPreferences
import com.regimen.app.backup.AutoBackupSettings
import com.regimen.app.backup.BackupManager
import com.regimen.app.backup.DailyAutoBackupPolicy
import com.regimen.app.backup.DailyAutoBackupScheduler
import com.regimen.app.data.RegimenDatabase
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.domain.ComplianceReport
import com.regimen.app.domain.ComplianceReportCalculator
import com.regimen.app.domain.ReportWindow
import com.regimen.app.export.RegimenReportFormatter
import com.regimen.app.healthconnect.HabitSyncIssue
import com.regimen.app.healthconnect.HealthConnectHabitSyncManager
import com.regimen.app.healthconnect.HealthConnectPermissions
import com.regimen.app.healthconnect.HealthConnectSyncCoordinator
import com.regimen.app.ui.theme.ThemeMode
import com.regimen.app.ui.theme.ThemePreferences
import com.regimen.app.ui.theme.ThemeSettings
import com.regimen.app.widget.RegimenWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

data class ReportsUiState(
    val selectedWindow: ReportWindow = ReportWindow.DAYS_7,
    val complianceReport: ComplianceReport? = null,
    val medicationCount: Int = 0,
    val scheduleCount: Int = 0,
    val logCount: Int = 0,
    val canScheduleExactAlarms: Boolean = true,
    val isHealthConnectSupported: Boolean = false,
    val hasAnyHealthConnectPermission: Boolean = false,
    val hasHealthConnectHistoryPermission: Boolean = false,
    val missingHealthConnectMetrics: List<HealthConnectMetric> = emptyList(),
    val healthConnectSyncIssues: List<HabitSyncIssue> = emptyList(),
    val hasLinkedHealthConnectHabits: Boolean = false,
    val isBackfillingHealthConnect: Boolean = false,
    val backfillStatusMessage: String? = null,
    val themeSettings: ThemeSettings = ThemeSettings(),
    val autoBackupSettings: AutoBackupSettings = AutoBackupSettings(),
    val reminderSettings: ReminderSettings = ReminderSettings(),
    val isBusy: Boolean = false,
    val isAutoBackupRunning: Boolean = false,
    val statusMessage: String? = null
)

class ReportsViewModel(
    private val appContext: Context,
    private val database: RegimenDatabase,
    private val repository: RegimenRepository,
    private val backupManager: BackupManager,
    private val autoBackupPreferences: AutoBackupPreferences,
    private val dailyAutoBackupScheduler: DailyAutoBackupScheduler,
    private val healthConnectSyncManager: HealthConnectHabitSyncManager,
    private val alarmScheduler: AlarmScheduler,
    private val themePreferences: ThemePreferences,
    private val reminderPreferences: ReminderPreferences
) : ViewModel() {

    private val selectedWindowState = MutableStateFlow(ReportWindow.DAYS_7)
    private val exactAlarmState = MutableStateFlow(alarmScheduler.canScheduleExactAlarms())
    private val hcSupportedState = MutableStateFlow(HealthConnectPermissions.isSupported(appContext))
    private val hcAnyPermState = MutableStateFlow(HealthConnectPermissions.hasAnyCorePermission(appContext))
    private val hcHistoryPermState = MutableStateFlow(HealthConnectPermissions.hasHistoryReadPermission(appContext))
    private val hcRefreshTick = MutableStateFlow(0)
    private val hcBackfillingState = MutableStateFlow(false)
    private val hcBackfillStatusState = MutableStateFlow<String?>(null)
    private val busyState = MutableStateFlow(false)
    private val autoBackupRunningState = MutableStateFlow(false)
    private val statusState = MutableStateFlow<String?>(null)
    private val resumeDateState = MutableStateFlow(LocalDate.now())

    private val midnightTickFlow = flow {
        while (true) {
            val today = LocalDate.now()
            emit(today)
            val zone = ZoneId.systemDefault()
            val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val waitMillis = (nextMidnight - System.currentTimeMillis() + 500L).coerceAtLeast(1_000L)
            delay(waitMillis)
        }
    }
    private val currentDateFlow = merge(midnightTickFlow, resumeDateState).distinctUntilChanged()

    fun refreshDateIfNeeded() {
        resumeDateState.value = LocalDate.now()
    }

    private val hcFlagsFlow = combine(
        combine(
            hcSupportedState,
            hcAnyPermState,
            hcHistoryPermState,
            hcRefreshTick
        ) { supported, anyPerm, historyPerm, tick ->
            Triple(supported, anyPerm, historyPerm) to tick
        },
        hcBackfillingState,
        hcBackfillStatusState,
        healthConnectSyncManager.lastSyncErrors
    ) { permsAndTick, backfilling, backfillStatus, syncErrors ->
        HcReportFlags(
            supported = permsAndTick.first.first,
            anyPermission = permsAndTick.first.second,
            historyPermission = permsAndTick.first.third,
            refreshTick = permsAndTick.second,
            backfilling = backfilling,
            backfillStatus = backfillStatus,
            syncErrors = syncErrors
        )
    }

    private val flagsFlow = combine(
        selectedWindowState,
        exactAlarmState,
        busyState,
        autoBackupRunningState,
        statusState,
        hcFlagsFlow
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ReportFlags(
            window = values[0] as ReportWindow,
            exactAlarms = values[1] as Boolean,
            busy = values[2] as Boolean,
            autoRunning = values[3] as Boolean,
            status = values[4] as String?,
            hcFlags = values[5] as HcReportFlags
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ReportsUiState> = currentDateFlow.flatMapLatest { today ->
        val zone = ZoneId.systemDefault()
        val medStartMillis = today.minusDays(29).atStartOfDay(zone).toInstant().toEpochMilli()
        val medEndMillis = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val habitLookbackEpochDay = today.minusDays(365).toEpochDay()

        val dataFlow = combine(
            repository.observeAllMedications(),
            repository.observeAllSchedules(),
            repository.observeLogsInRange(medStartMillis, medEndMillis),
            repository.observeAllHabits(),
            repository.observeHabitLogsFrom(habitLookbackEpochDay)
        ) { meds, schedules, medLogs, habits, habitLogs ->
            ReportDataSnapshot(meds, schedules, medLogs, habits, habitLogs)
        }

        combine(
            dataFlow,
            repository.observeTotalLogCount(),
            themePreferences.settings,
            autoBackupPreferences.settingsFlow,
            reminderPreferences.settingsFlow,
            flagsFlow
        ) { values ->
            val snapshot = values[0] as ReportDataSnapshot
            val totalMedLogs = values[1] as Int
            val theme = values[2] as ThemeSettings
            val autoBackup = values[3] as AutoBackupSettings
            val reminderSettings = values[4] as ReminderSettings
            val flags = values[5] as ReportFlags

            val report = ComplianceReportCalculator.calculate(
                window = flags.window,
                medications = snapshot.medications,
                schedules = snapshot.schedules,
                medLogs = snapshot.medLogs,
                habits = snapshot.habits,
                habitLogs = snapshot.habitLogs,
                today = today,
                zoneId = zone
            )
            val activeHabits = snapshot.habits.filter { !it.isArchived }
            val hasLinkedHc = activeHabits.any { it.healthConnectMetric != HealthConnectMetric.NONE }
            val missingHcMetrics = if (flags.hcFlags.supported) {
                HealthConnectPermissions.missingMetricsForHabits(appContext, activeHabits)
            } else {
                emptyList()
            }
            val isMindfulnessSupported = flags.hcFlags.supported &&
                HealthConnectPermissions.isMindfulnessSupported()
            val hcSyncIssues = activeHabits.mapNotNull { habit ->
                HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
                    habit = habit,
                    isHealthConnectSupported = flags.hcFlags.supported,
                    isMindfulnessSupported = isMindfulnessSupported,
                    hasPermissionForMetric = { metric ->
                        HealthConnectPermissions.hasPermissionForMetric(appContext, metric)
                    },
                    lastSyncErrors = flags.hcFlags.syncErrors
                )
            }
            val hasEffectiveHcPermission = flags.hcFlags.supported &&
                HealthConnectPermissions.hasAnyPermissionForHabits(appContext, activeHabits)

            ReportsUiState(
                selectedWindow = flags.window,
                complianceReport = report,
                medicationCount = snapshot.medications.size,
                scheduleCount = snapshot.schedules.size,
                logCount = totalMedLogs,
                canScheduleExactAlarms = flags.exactAlarms,
                isHealthConnectSupported = flags.hcFlags.supported,
                hasAnyHealthConnectPermission = hasEffectiveHcPermission,
                hasHealthConnectHistoryPermission = flags.hcFlags.historyPermission,
                missingHealthConnectMetrics = missingHcMetrics,
                healthConnectSyncIssues = hcSyncIssues,
                hasLinkedHealthConnectHabits = hasLinkedHc,
                isBackfillingHealthConnect = flags.hcFlags.backfilling,
                backfillStatusMessage = flags.hcFlags.backfillStatus,
                themeSettings = theme,
                autoBackupSettings = autoBackup,
                reminderSettings = reminderSettings,
                isBusy = flags.busy,
                isAutoBackupRunning = flags.autoRunning,
                statusMessage = flags.status
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ReportsUiState(
            canScheduleExactAlarms = alarmScheduler.canScheduleExactAlarms(),
            themeSettings = themePreferences.settings.value
        )
    )

    fun refreshPermissions() {
        exactAlarmState.value = alarmScheduler.canScheduleExactAlarms()
        hcSupportedState.value = HealthConnectPermissions.isSupported(appContext)
        hcAnyPermState.value = HealthConnectPermissions.hasAnyCorePermission(appContext)
        hcHistoryPermState.value = HealthConnectPermissions.hasHistoryReadPermission(appContext)
        hcRefreshTick.value += 1
    }

    fun runHealthConnectBackfill(daysBack: Int) {
        viewModelScope.launch {
            hcBackfillingState.value = true
            hcBackfillStatusState.value = null
            val result = runCatching {
                healthConnectSyncManager.backfillRange(daysBack)
            }
            hcBackfillingState.value = false
            hcBackfillStatusState.value = result.fold(
                onSuccess = { it.message },
                onFailure = { error ->
                    "Historical backfill failed: ${error.message ?: "Unknown error"}"
                }
            )
        }
    }

    fun selectWindow(window: ReportWindow) {
        selectedWindowState.value = window
    }

    fun showStatusMessage(message: String) {
        statusState.value = message
    }

    suspend fun buildGeminiSharePayload(): String = withContext(Dispatchers.IO) {
        val window = selectedWindowState.value
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val medications = database.medicationDao().getAll()
        val schedules = database.medScheduleDao().getAll()
        val medLogs = database.medLogDao().getAll()
        val habits = database.habitDao().getAll()
        val habitLogs = database.habitLogDao().getAll()
        val glp1Vials = database.glp1Dao().getAllVials()
        val glp1Shots = database.glp1Dao().getAllShots()
        val glp1Usages = database.glp1Dao().getAllShotVialUsages()
        val report = ComplianceReportCalculator.calculate(
            window = window,
            medications = medications,
            schedules = schedules,
            medLogs = medLogs,
            habits = habits,
            habitLogs = habitLogs,
            today = today,
            zoneId = zone
        )
        RegimenReportFormatter.formatGeminiPayload(
            report = report,
            medications = medications,
            schedules = schedules,
            medLogs = medLogs,
            habits = habits,
            habitLogs = habitLogs,
            zoneId = zone,
            glp1Shots = glp1Shots,
            glp1Vials = glp1Vials,
            glp1Usages = glp1Usages
        )
    }

    fun exportCsvToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyState.value = true
            statusState.value = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val window = selectedWindowState.value
                    val today = LocalDate.now()
                    val zone = ZoneId.systemDefault()
                    val medications = database.medicationDao().getAll()
                    val schedules = database.medScheduleDao().getAll()
                    val medLogs = database.medLogDao().getAll()
                    val habits = database.habitDao().getAll()
                    val habitLogs = database.habitLogDao().getAll()
                    val report = ComplianceReportCalculator.calculate(
                        window = window,
                        medications = medications,
                        schedules = schedules,
                        medLogs = medLogs,
                        habits = habits,
                        habitLogs = habitLogs,
                        today = today,
                        zoneId = zone
                    )
                    val csv = RegimenReportFormatter.formatRawCsv(
                        report = report,
                        medications = medications,
                        schedules = schedules,
                        medLogs = medLogs,
                        habits = habits,
                        habitLogs = habitLogs,
                        zoneId = zone
                    )
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: context.contentResolver.openOutputStream(uri)
                        ?: error("Unable to open CSV destination")
                    stream.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                    window.label
                }
            }
            busyState.value = false
            statusState.value = result.fold(
                onSuccess = { label -> "Exported $label CSV report." },
                onFailure = { error -> "CSV export failed: ${error.message ?: "Unknown error"}" }
            )
        }
    }

    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyState.value = true
            statusState.value = null
            val result = backupManager.exportToUri(context, uri)
            busyState.value = false
            statusState.value = result.fold(
                onSuccess = { summary ->
                    val glp1Suffix = if (summary.glp1ShotCount > 0 || summary.glp1VialCount > 0) {
                        ", ${summary.glp1ShotCount} GLP-1 shots, ${summary.glp1VialCount} vials"
                    } else ""
                    "Backup exported: ${summary.medicationCount} meds, ${summary.habitCount} habits, ${summary.logCount + summary.habitLogCount} logs$glp1Suffix."
                },
                onFailure = { error ->
                    "Export failed: ${error.message ?: "Unknown error"}"
                }
            )
        }
    }

    fun importBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyState.value = true
            statusState.value = null
            val result = backupManager.importFromUri(context, uri)
            busyState.value = false
            statusState.value = result.fold(
                onSuccess = { summary ->
                    val glp1Suffix = if (summary.glp1ShotCount > 0 || summary.glp1VialCount > 0) {
                        ", ${summary.glp1ShotCount} GLP-1 shots, ${summary.glp1VialCount} vials"
                    } else ""
                    "Backup restored: ${summary.medicationCount} meds, ${summary.habitCount} habits, ${summary.logCount + summary.habitLogCount} logs$glp1Suffix."
                },
                onFailure = { error ->
                    "Restore failed: ${error.message ?: "Invalid backup file"}"
                }
            )
        }
    }

    fun selectAutoBackupFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            val persisted = backupManager.persistSafUriPermission(context, uri)
            if (!persisted) {
                autoBackupPreferences.recordError(DailyAutoBackupPolicy.ACCESS_EXPIRED_ERROR)
                return@launch
            }
            val displayName = backupManager.resolveDisplayName(context, uri)
            autoBackupPreferences.setTargetFile(uri.toString(), displayName)
            dailyAutoBackupScheduler.syncSchedule()
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            autoBackupPreferences.setEnabled(enabled)
            dailyAutoBackupScheduler.syncSchedule()
        }
    }

    fun setAutoBackupTime(hour: Int, minute: Int) {
        viewModelScope.launch {
            autoBackupPreferences.setScheduleTime(hour, minute)
            dailyAutoBackupScheduler.syncSchedule()
        }
    }

    fun runAutoBackupNow(context: Context) {
        viewModelScope.launch {
            val settings = autoBackupPreferences.getSettings()
            val uriString = settings.autoBackupUri ?: return@launch

            autoBackupRunningState.value = true
            if (!backupManager.hasPersistedWritePermission(context, uriString)) {
                autoBackupPreferences.recordError(DailyAutoBackupPolicy.ACCESS_EXPIRED_ERROR)
                dailyAutoBackupScheduler.cancel()
                autoBackupRunningState.value = false
                return@launch
            }

            val result = backupManager.exportToUri(context, Uri.parse(uriString))
            result.fold(
                onSuccess = {
                    autoBackupPreferences.recordSuccess(System.currentTimeMillis())
                    if (settings.autoBackupEnabled) {
                        dailyAutoBackupScheduler.syncSchedule(forceNextDay = true)
                    }
                },
                onFailure = { error ->
                    val decision = DailyAutoBackupPolicy.onFailure(
                        throwable = error,
                        runAttemptCount = DailyAutoBackupPolicy.MAX_RETRY_ATTEMPTS
                    )
                    if (!decision.shouldScheduleTomorrow) {
                        autoBackupPreferences.recordError(
                            decision.errorToRecord ?: DailyAutoBackupPolicy.ACCESS_EXPIRED_ERROR
                        )
                        dailyAutoBackupScheduler.cancel()
                    } else {
                        autoBackupPreferences.recordError(
                            decision.errorToRecord ?: "Auto-backup failed: ${error.message ?: "Unknown error"}"
                        )
                    }
                }
            )
            autoBackupRunningState.value = false
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        themePreferences.setThemeMode(mode)
        viewModelScope.launch {
            RegimenWidgetUpdater.refreshAll(appContext)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        themePreferences.setDynamicColor(enabled)
        viewModelScope.launch {
            RegimenWidgetUpdater.refreshAll(appContext)
        }
    }

    fun setSnoozeMinutes(minutes: Int) {
        viewModelScope.launch {
            reminderPreferences.setSnoozeMinutes(minutes)
        }
    }

    fun setDefaultTimeBlockMinutes(block: TimeBlock, timeMinutes: Int) {
        viewModelScope.launch {
            reminderPreferences.setDefaultTimeForBlock(block, timeMinutes)
        }
    }

    fun setSedentaryNudgeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            reminderPreferences.setSedentaryNudgeEnabled(enabled)
        }
    }

    fun setSedentaryNudgeThresholdHours(hours: Int) {
        viewModelScope.launch {
            reminderPreferences.setSedentaryNudgeThresholdHours(hours)
        }
    }

    fun setSedentaryNudgeWindow(startHour: Int, endHour: Int) {
        viewModelScope.launch {
            reminderPreferences.setSedentaryNudgeWindow(startHour, endHour)
        }
    }

    private data class ReportDataSnapshot(
        val medications: List<com.regimen.app.data.entity.Medication>,
        val schedules: List<com.regimen.app.data.entity.MedSchedule>,
        val medLogs: List<com.regimen.app.data.entity.MedLog>,
        val habits: List<com.regimen.app.data.entity.Habit>,
        val habitLogs: List<com.regimen.app.data.entity.HabitLog>
    )

    private data class HcReportFlags(
        val supported: Boolean,
        val anyPermission: Boolean,
        val historyPermission: Boolean,
        val refreshTick: Int,
        val backfilling: Boolean,
        val backfillStatus: String?,
        val syncErrors: Map<Long, HabitSyncIssue>
    )

    private data class ReportFlags(
        val window: ReportWindow,
        val exactAlarms: Boolean,
        val busy: Boolean,
        val autoRunning: Boolean,
        val status: String?,
        val hcFlags: HcReportFlags
    )

    companion object {
        fun factory(appContext: Context, container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ReportsViewModel(
                        appContext = appContext.applicationContext,
                        database = container.database,
                        repository = container.repository,
                        backupManager = container.backupManager,
                        autoBackupPreferences = container.autoBackupPreferences,
                        dailyAutoBackupScheduler = container.dailyAutoBackupScheduler,
                        healthConnectSyncManager = container.healthConnectSyncManager,
                        alarmScheduler = container.alarmScheduler,
                        themePreferences = container.themePreferences,
                        reminderPreferences = container.reminderPreferences
                    ) as T
                }
            }
    }
}
