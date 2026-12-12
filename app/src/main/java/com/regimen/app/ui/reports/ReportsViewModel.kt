package com.regimen.app.ui.reports

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.alarms.AlarmScheduler
import com.regimen.app.backup.BackupManager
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
    val isBusy: Boolean = false,
    val statusMessage: String? = null
)

class ReportsViewModel(
    private val repository: RegimenRepository,
    private val backupManager: BackupManager,
    private val alarmScheduler: AlarmScheduler,
    private val themePreferences: ThemePreferences
) : ViewModel() {

    private val exactAlarmState = MutableStateFlow(alarmScheduler.canScheduleExactAlarms())
    private val busyState = MutableStateFlow(false)
    private val statusState = MutableStateFlow<String?>(null)

    val uiState: StateFlow<ReportsUiState> = combine(
        repository.observeAllMedications(),
        repository.observeAllSchedules(),
        repository.observeTotalLogCount(),
        themePreferences.settings,
        combine(exactAlarmState, busyState, statusState) { exact, busy, status ->
            Triple(exact, busy, status)
        }
    ) { meds, schedules, logCount, theme, flags ->
        ReportsUiState(
            medicationCount = meds.size,
            scheduleCount = schedules.size,
            logCount = logCount,
            canScheduleExactAlarms = flags.first,
            themeSettings = theme,
            isBusy = flags.second,
            statusMessage = flags.third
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
                    "Backup exported: ${summary.medicationCount} meds, ${summary.scheduleCount} schedules, ${summary.logCount} logs."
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
                    "Backup restored: ${summary.medicationCount} meds, ${summary.scheduleCount} schedules, ${summary.logCount} logs."
                },
                onFailure = { error ->
                    "Restore failed: ${error.message ?: "Invalid backup file"}"
                }
            )
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        themePreferences.setThemeMode(mode)
    }

    fun setDynamicColor(enabled: Boolean) {
        themePreferences.setDynamicColor(enabled)
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ReportsViewModel(
                        repository = container.repository,
                        backupManager = container.backupManager,
                        alarmScheduler = container.alarmScheduler,
                        themePreferences = container.themePreferences
                    ) as T
                }
            }
    }
}
