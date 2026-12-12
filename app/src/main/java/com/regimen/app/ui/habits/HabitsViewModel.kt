package com.regimen.app.ui.habits

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.entity.Habit
import com.regimen.app.domain.HabitStatsCalculator
import com.regimen.app.healthconnect.HealthConnectHabitSyncManager
import com.regimen.app.healthconnect.HealthConnectPermissions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class HabitsViewModel(
    private val appContext: Context,
    private val repository: RegimenRepository,
    private val healthConnectSyncManager: HealthConnectHabitSyncManager
) : ViewModel() {

    private val hcSupportedState = MutableStateFlow(HealthConnectPermissions.isSupported(appContext))
    private val hcPermissionState = MutableStateFlow(
        HealthConnectPermissions.hasAnyCorePermission(appContext)
    )
    private val hcSyncingState = MutableStateFlow(false)
    private val hcStatusMessageState = MutableStateFlow<String?>(null)

    private val currentDateFlow = flow {
        while (true) {
            val today = LocalDate.now()
            emit(today)
            val zone = ZoneId.systemDefault()
            val nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val waitMillis = (nextMidnight - System.currentTimeMillis() + 500L).coerceAtLeast(1_000L)
            delay(waitMillis)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HabitsUiState> = currentDateFlow.flatMapLatest { today ->
        val zone = ZoneId.systemDefault()
        val lookbackStartEpochDay = today.minusMonths(12).withDayOfMonth(1).toEpochDay()
        val todayEpochDay = today.toEpochDay()
        val dateLabel = today.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))

        val hcFlagsFlow = combine(
            hcSupportedState,
            hcPermissionState,
            hcSyncingState,
            hcStatusMessageState
        ) { supported, hasPerms, syncing, message ->
            HcFlags(supported, hasPerms, syncing, message)
        }

        combine(
            repository.observeAllHabits(),
            repository.observeHabitLogsFrom(lookbackStartEpochDay),
            hcFlagsFlow
        ) { allHabits, logs, hcFlags ->
            val logsByHabit = logs.groupBy { it.habitId }
            val active = allHabits.filter { !it.isArchived }
            val archived = allHabits.filter { it.isArchived }

            val activeItems = active
                .map { habit ->
                    val habitLogs = logsByHabit[habit.id].orEmpty()
                    val todayLog = habitLogs.firstOrNull { it.dateEpochDay == todayEpochDay }
                    val stats = HabitStatsCalculator.calculate(
                        habit = habit,
                        logs = habitLogs,
                        today = today,
                        zoneId = zone
                    )
                    HabitItemUi(
                        habit = habit,
                        todayLog = todayLog,
                        stats = stats,
                        logsByEpochDay = habitLogs.associateBy { it.dateEpochDay }
                    )
                }
                .sortedWith(
                    compareBy<HabitItemUi> { it.isResolvedToday }
                        .thenBy { it.habit.reminderTimeMinutes ?: Int.MAX_VALUE }
                        .thenBy { it.habit.sortOrder }
                        .thenBy { it.habit.id }
                )

            HabitsUiState(
                dateLabel = dateLabel,
                activeHabits = activeItems,
                archivedHabits = archived,
                completedTodayCount = activeItems.count { it.isCompletedToday },
                skippedTodayCount = activeItems.count { it.isSkippedToday },
                totalActiveCount = activeItems.size,
                isHealthConnectSupported = hcFlags.supported,
                hasHealthConnectPermissions = hcFlags.hasPermissions,
                isSyncingHealthConnect = hcFlags.isSyncing,
                healthConnectStatusMessage = hcFlags.message
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HabitsUiState(
            dateLabel = LocalDate.now()
                .format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())),
            isHealthConnectSupported = HealthConnectPermissions.isSupported(appContext),
            hasHealthConnectPermissions = HealthConnectPermissions.hasAnyCorePermission(appContext)
        )
    )

    fun refreshHealthConnectStatus() {
        hcSupportedState.value = HealthConnectPermissions.isSupported(appContext)
        hcPermissionState.value = HealthConnectPermissions.hasAnyCorePermission(appContext)
    }

    fun syncOnTabOpened() {
        refreshHealthConnectStatus()
        if (!hcSupportedState.value || !hcPermissionState.value) return
        viewModelScope.launch {
            hcSyncingState.value = true
            runCatching {
                healthConnectSyncManager.syncRecentDays(
                    days = 3,
                    requireBackgroundPermission = false,
                    force = false
                )
            }.onSuccess { result ->
                if (result.updatedCount > 0) {
                    hcStatusMessageState.value = result.message
                }
            }
            hcSyncingState.value = false
        }
    }

    fun syncNow() {
        refreshHealthConnectStatus()
        if (!hcSupportedState.value) {
            hcStatusMessageState.value = "Health Connect requires Android 14+"
            return
        }
        viewModelScope.launch {
            hcSyncingState.value = true
            val result = runCatching {
                healthConnectSyncManager.syncRecentDays(
                    days = 3,
                    requireBackgroundPermission = false,
                    force = true
                )
            }
            hcSyncingState.value = false
            hcStatusMessageState.value = result.fold(
                onSuccess = { it.message ?: "Health Connect synced" },
                onFailure = { "Sync failed: ${it.message ?: "Unknown error"}" }
            )
        }
    }

    fun toggleYesNo(habitId: Long) {
        viewModelScope.launch {
            repository.toggleYesNoHabit(
                habitId = habitId,
                dateEpochDay = LocalDate.now().toEpochDay()
            )
        }
    }

    fun adjustNumeric(item: HabitItemUi, delta: Double) {
        val next = (item.todayValue + delta).coerceAtLeast(0.0)
        setNumericValue(item.habit.id, next)
    }

    fun setNumericValue(habitId: Long, value: Double) {
        viewModelScope.launch {
            repository.updateNumericHabitValue(
                habitId = habitId,
                dateEpochDay = LocalDate.now().toEpochDay(),
                newValue = value
            )
        }
    }

    fun saveHabit(habit: Habit) {
        viewModelScope.launch {
            repository.saveHabit(habit)
        }
    }

    fun archiveHabit(habitId: Long) {
        viewModelScope.launch {
            repository.setHabitArchived(habitId, isArchived = true)
        }
    }

    fun unarchiveHabit(habitId: Long) {
        viewModelScope.launch {
            repository.setHabitArchived(habitId, isArchived = false)
        }
    }

    fun deleteHabit(habitId: Long) {
        viewModelScope.launch {
            repository.deleteHabit(habitId)
        }
    }

    fun skipHabitToday(habitId: Long) {
        viewModelScope.launch {
            repository.skipHabitForDate(
                habitId = habitId,
                dateEpochDay = LocalDate.now().toEpochDay()
            )
        }
    }

    fun unskipHabitToday(habitId: Long) {
        viewModelScope.launch {
            repository.unskipHabitForDate(
                habitId = habitId,
                dateEpochDay = LocalDate.now().toEpochDay()
            )
        }
    }

    fun markHabitCompletedOnDate(habitId: Long, dateEpochDay: Long) {
        viewModelScope.launch {
            repository.markHabitCompletedForDate(
                habitId = habitId,
                dateEpochDay = dateEpochDay
            )
        }
    }

    fun skipHabitOnDate(habitId: Long, dateEpochDay: Long) {
        viewModelScope.launch {
            repository.skipHabitForDate(
                habitId = habitId,
                dateEpochDay = dateEpochDay
            )
        }
    }

    fun markHabitMissedOnDate(habitId: Long, dateEpochDay: Long) {
        viewModelScope.launch {
            repository.markHabitMissedForDate(
                habitId = habitId,
                dateEpochDay = dateEpochDay
            )
        }
    }

    fun setNumericValueOnDate(habitId: Long, dateEpochDay: Long, value: Double) {
        viewModelScope.launch {
            repository.updateNumericHabitValue(
                habitId = habitId,
                dateEpochDay = dateEpochDay,
                newValue = value
            )
        }
    }

    private data class HcFlags(
        val supported: Boolean,
        val hasPermissions: Boolean,
        val isSyncing: Boolean,
        val message: String?
    )

    companion object {
        fun factory(appContext: Context, container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HabitsViewModel(
                        appContext = appContext.applicationContext,
                        repository = container.repository,
                        healthConnectSyncManager = container.healthConnectSyncManager
                    ) as T
                }
            }
    }
}
