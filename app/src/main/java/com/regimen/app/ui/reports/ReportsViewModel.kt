package com.regimen.app.ui.reports

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.backup.AutoBackupPreferences
import com.regimen.app.backup.AutoBackupSettings
import com.regimen.app.backup.BackupManager
import com.regimen.app.backup.DailyAutoBackupPolicy
import com.regimen.app.backup.DailyAutoBackupScheduler
import com.regimen.app.data.RegimenRepository
import com.regimen.app.ui.theme.ThemeMode
import com.regimen.app.ui.theme.ThemePreferences
import com.regimen.app.ui.theme.ThemeSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReportsUiState(
    val medicationCount: Int = 0,
    val scheduleCount: Int = 0,
    val logCount: Int = 0,
    val canScheduleExactAlarms: Boolean = true,
    val themeSettings: ThemeSettings = ThemeSettings(),
    val autoBackupSettings: AutoBackupSettings = AutoBackupSettings(),
    val isBusy: Boolean = false,
    val isAutoBackupRunning: Boolean = false,
    val statusMessage: String? = null
)

class ReportsViewModel(
    private val repository: RegimenRepository,
    private val backupManager: BackupManager,
    private val autoBackupPreferences: AutoBackupPreferences,
    private val dailyAutoBackupScheduler: DailyAutoBackupScheduler,
    private val alarmScheduler: AlarmScheduler,
    private val themePreferences: ThemePreferences
) : ViewModel() {

    private val exactAlarmState = MutableStateFlow(alarmScheduler.canScheduleExactAlarms())
    private val busyState = MutableStateFlow(false)
    private val autoBackupRunningState = MutableStateFlow(false)
    private val statusState = MutableStateFlow<String?>(null)

    private val flagsFlow = combine(
        exactAlarmState,
        busyState,
        autoBackupRunningState,
        statusState
    ) { exact, busy, autoRunning, status ->
        Quad(exact, busy, autoRunning, status)
    }

    val uiState: StateFlow<ReportsUiState> = combine(
        repository.observeAllMedications(),
        repository.observeAllSchedules(),
        repository.observeTotalLogCount(),
        combine(themePreferences.settings, autoBackupPreferences.settingsFlow) { theme, autoBackup ->
            theme to autoBackup
        },
        flagsFlow
    ) { meds, schedules, logCount, settingsPair, flags ->
        ReportsUiState(
            medicationCount = meds.size,
            scheduleCount = schedules.size,
            logCount = logCount,
            canScheduleExactAlarms = flags.first,
            themeSettings = settingsPair.first,
            autoBackupSettings = settingsPair.second,
            isBusy = flags.second,
            isAutoBackupRunning = flags.third,
            statusMessage = flags.fourth
        )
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
    }

    fun exportBackup(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyState.value = true
            statusState.value = null
            val result = backupManager.exportToUri(context, uri)
            busyState.value = false
            statusState.value = result.fold(
                onSuccess = { summary ->
                    "Backup exported: ${summary.medicationCount} meds, ${summary.habitCount} habits, ${summary.logCount + summary.habitLogCount} logs."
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
                    "Backup restored: ${summary.medicationCount} meds, ${summary.habitCount} habits, ${summary.logCount + summary.habitLogCount} logs."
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
    }

    fun setDynamicColor(enabled: Boolean) {
        themePreferences.setDynamicColor(enabled)
    }

    private data class Quad<A, B, C, D>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ReportsViewModel(
                        repository = container.repository,
                        backupManager = container.backupManager,
                        autoBackupPreferences = container.autoBackupPreferences,
                        dailyAutoBackupScheduler = container.dailyAutoBackupScheduler,
                        alarmScheduler = container.alarmScheduler,
                        themePreferences = container.themePreferences
                    ) as T
                }
            }
    }
}
