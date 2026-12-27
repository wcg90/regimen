package com.regimen.app.ui.habits

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.regimen.app.AppContainer
import com.regimen.app.alarms.ReminderPreferences
import com.regimen.app.data.RegimenRepository
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.domain.HabitStatsCalculator
import com.regimen.app.healthconnect.HabitSyncIssue
import com.regimen.app.healthconnect.HealthConnectBackgroundSyncScheduler
import com.regimen.app.healthconnect.HealthConnectEvaluator
import com.regimen.app.healthconnect.HealthConnectHabitSyncManager
import com.regimen.app.healthconnect.HealthConnectPermissions
import com.regimen.app.healthconnect.HealthConnectSourceOption
import com.regimen.app.healthconnect.HealthConnectSyncCoordinator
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
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class HabitsViewModel(
    private val appContext: Context,
    private val repository: RegimenRepository,
    private val healthConnectSyncManager: HealthConnectHabitSyncManager,
    private val reminderPreferences: ReminderPreferences,
    private val healthConnectBackgroundSyncScheduler: HealthConnectBackgroundSyncScheduler? = null
) : ViewModel() {

    private val hcSupportedState = MutableStateFlow(HealthConnectPermissions.isSupported(appContext))
    private val hcRefreshTick = MutableStateFlow(0)
    private val hcSyncingState = MutableStateFlow(false)
    private val hcStatusMessageState = MutableStateFlow<String?>(null)
    private val selectedDateState = MutableStateFlow<LocalDate?>(null)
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

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<HabitsUiState> = currentDateFlow.flatMapLatest { today ->
        val zone = ZoneId.systemDefault()
        val earliestDate = today.minusMonths(12).withDayOfMonth(1)
        val lookbackStartEpochDay = earliestDate.toEpochDay()

        val hcFlagsFlow = combine(
            hcSupportedState,
            hcRefreshTick,
            hcSyncingState,
            hcStatusMessageState,
            healthConnectSyncManager.lastSyncErrors
        ) { supported, tick, syncing, message, syncErrors ->
            HcFlags(supported, tick, syncing, message, syncErrors)
        }

        combine(
            repository.observeAllHabits(),
            repository.observeHabitLogsFrom(lookbackStartEpochDay),
            hcFlagsFlow,
            selectedDateState,
            reminderPreferences.settingsFlow
        ) { allHabits, logs, hcFlags, selectedOverride, reminderSettings ->
            val activeDate = when {
                selectedOverride == null -> today
                selectedOverride.isAfter(today) -> today
                selectedOverride.isBefore(earliestDate) -> earliestDate
                else -> selectedOverride
            }
            val activeEpochDay = activeDate.toEpochDay()
            val dateLabel = activeDate.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))

            val logsByHabit = logs.groupBy { it.habitId }
            val active = allHabits.filter { !it.isArchived }
            val archived = allHabits.filter { it.isArchived }
            val hasLinkedHc = active.any { it.healthConnectMetric != HealthConnectMetric.NONE }
            val missingHcMetrics = if (hcFlags.supported) {
                HealthConnectPermissions.missingMetricsForHabits(appContext, active)
            } else {
                emptyList()
            }
            val hasHcAccess = hcFlags.supported &&
                HealthConnectPermissions.hasAnyPermissionForHabits(appContext, active)

            val isMindfulnessSupported = hcFlags.supported && HealthConnectPermissions.isMindfulnessSupported()
            val activeItems = active
                .map { habit ->
                    val habitLogs = logsByHabit[habit.id].orEmpty()
                    val selectedDayLog = habitLogs.firstOrNull { it.dateEpochDay == activeEpochDay }
                    val stats = HabitStatsCalculator.calculate(
                        habit = habit,
                        logs = habitLogs,
                        today = today,
                        zoneId = zone
                    )
                    val syncIssue = HealthConnectSyncCoordinator.resolveEffectiveHabitIssue(
                        habit = habit,
                        isHealthConnectSupported = hcFlags.supported,
                        isMindfulnessSupported = isMindfulnessSupported,
                        hasPermissionForMetric = { metric ->
                            HealthConnectPermissions.hasPermissionForMetric(appContext, metric)
                        },
                        lastSyncErrors = hcFlags.syncErrors
                    )
                    HabitItemUi(
                        habit = habit,
                        todayLog = selectedDayLog,
                        stats = stats,
                        logsByEpochDay = habitLogs.associateBy { it.dateEpochDay },
                        syncIssue = syncIssue
                    )
                }
                .sortedWith(
                    compareBy<HabitItemUi> { it.isResolvedToday }
                        .thenBy { it.habit.reminderTimeMinutes ?: Int.MAX_VALUE }
                        .thenBy { it.habit.sortOrder }
                        .thenBy { it.habit.id }
                )

            val timeBlockGroups = HabitTimeBlockGrouper.group(activeItems, reminderSettings)

            HabitsUiState(
                dateLabel = dateLabel,
                selectedDate = activeDate,
                todayDate = today,
                activeHabits = activeItems,
                timeBlockGroups = timeBlockGroups,
                archivedHabits = archived,
                allRecentLogs = logs,
                completedTodayCount = activeItems.count { it.isCompletedToday },
                skippedTodayCount = activeItems.count { it.isSkippedToday },
                totalActiveCount = activeItems.size,
                isHealthConnectSupported = hcFlags.supported,
                hasHealthConnectPermissions = hasHcAccess,
                hasLinkedHealthConnectHabits = hasLinkedHc,
                missingHealthConnectMetrics = missingHcMetrics,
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
        hcRefreshTick.value += 1
    }

    fun syncOnTabOpened() {
        refreshHealthConnectStatus()
        if (!hcSupportedState.value || !HealthConnectPermissions.hasAnyCorePermission(appContext)) return
        viewModelScope.launch {
            hcSyncingState.value = true
            runCatching {
                healthConnectSyncManager.syncRecentDays(
                    days = 3,
                    requireBackgroundPermission = false,
                    force = false
                )
            }.onSuccess { result ->
                if (result.updatedCount > 0 || result.summary.hasIssues) {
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

    fun selectDate(date: LocalDate) {
        val today = LocalDate.now()
        val earliest = today.minusMonths(12).withDayOfMonth(1)
        val clamped = when {
            date.isAfter(today) -> today
            date.isBefore(earliest) -> earliest
            else -> date
        }
        selectedDateState.value = if (clamped == today) null else clamped
    }

    fun stepSelectedDate(deltaDays: Long) {
        selectDate(uiState.value.selectedDate.plusDays(deltaDays))
    }

    fun jumpToToday() {
        selectedDateState.value = null
    }

    fun toggleYesNo(habitId: Long) {
        val targetEpochDay = uiState.value.selectedDate.toEpochDay()
        viewModelScope.launch {
            repository.toggleYesNoHabit(
                habitId = habitId,
                dateEpochDay = targetEpochDay
            )
        }
    }

    fun adjustNumeric(item: HabitItemUi, delta: Double) {
        val next = (item.todayValue + delta).coerceAtLeast(0.0)
        setNumericValue(item.habit.id, next)
    }

    fun setNumericValue(habitId: Long, value: Double) {
        val targetEpochDay = uiState.value.selectedDate.toEpochDay()
        viewModelScope.launch {
            repository.updateNumericHabitValue(
                habitId = habitId,
                dateEpochDay = targetEpochDay,
                newValue = value
            )
        }
    }

    suspend fun discoverHealthConnectSources(
        metric: HealthConnectMetric
    ): List<HealthConnectSourceOption> {
        return runCatching {
            healthConnectSyncManager.discoverSourcesForMetric(metric)
        }.getOrElse { emptyList() }
    }

    fun resyncHabit(habitId: Long) {
        refreshHealthConnectStatus()
        if (!hcSupportedState.value) {
            hcStatusMessageState.value = "Health Connect requires Android 14+"
            return
        }
        viewModelScope.launch {
            resyncHabitInternal(habitId)
        }
    }

    private suspend fun resyncHabitInternal(habitId: Long) {
        hcSyncingState.value = true
        val result = runCatching {
            healthConnectSyncManager.resyncHabit(habitId)
        }
        hcSyncingState.value = false
        hcStatusMessageState.value = result.fold(
            onSuccess = { it.message },
            onFailure = { "Re-sync failed: ${it.message ?: "Unknown error"}" }
        )
    }

    fun saveHabit(habit: Habit) {
        viewModelScope.launch {
            val previous = if (habit.id > 0L) repository.getHabitById(habit.id) else null
            val savedId = repository.saveHabit(habit)
            healthConnectBackgroundSyncScheduler?.syncSchedule()
            val savedHabit = repository.getHabitById(savedId)
            if (savedHabit != null &&
                HealthConnectEvaluator.shouldResyncHabitAfterEdit(previous, savedHabit) &&
                hcSupportedState.value &&
                HealthConnectPermissions.hasPermissionForMetric(appContext, savedHabit.healthConnectMetric)
            ) {
                resyncHabitInternal(savedId)
            }
        }
    }

    fun archiveHabit(habitId: Long) {
        viewModelScope.launch {
            repository.setHabitArchived(habitId, isArchived = true)
            healthConnectBackgroundSyncScheduler?.syncSchedule()
        }
    }

    fun unarchiveHabit(habitId: Long) {
        viewModelScope.launch {
            repository.setHabitArchived(habitId, isArchived = false)
            healthConnectBackgroundSyncScheduler?.syncSchedule()
        }
    }

    fun deleteHabit(habitId: Long) {
        viewModelScope.launch {
            repository.deleteHabit(habitId)
            healthConnectBackgroundSyncScheduler?.syncSchedule()
        }
    }

    fun skipHabitToday(habitId: Long) {
        val targetEpochDay = uiState.value.selectedDate.toEpochDay()
        viewModelScope.launch {
            repository.skipHabitForDate(
                habitId = habitId,
                dateEpochDay = targetEpochDay
            )
        }
    }

    fun unskipHabitToday(habitId: Long) {
        val targetEpochDay = uiState.value.selectedDate.toEpochDay()
        viewModelScope.launch {
            repository.unskipHabitForDate(
                habitId = habitId,
                dateEpochDay = targetEpochDay
            )
        }
    }

    fun restoreHabitAfterSkipUndo(
        habitId: Long,
        dateEpochDay: Long,
        previousCompleted: Boolean,
        previousValue: Double,
        isNumeric: Boolean
    ) {
        viewModelScope.launch {
            when {
                isNumeric && previousValue > 0.0 -> {
                    repository.updateNumericHabitValue(
                        habitId = habitId,
                        dateEpochDay = dateEpochDay,
                        newValue = previousValue
                    )
                }
                previousCompleted -> {
                    repository.markHabitCompletedForDate(
                        habitId = habitId,
                        dateEpochDay = dateEpochDay
                    )
                }
                else -> {
                    repository.unskipHabitForDate(
                        habitId = habitId,
                        dateEpochDay = dateEpochDay
                    )
                }
            }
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
        val refreshTick: Int,
        val isSyncing: Boolean,
        val message: String?,
        val syncErrors: Map<Long, HabitSyncIssue>
    )

    companion object {
        fun factory(appContext: Context, container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HabitsViewModel(
                        appContext = appContext.applicationContext,
                        repository = container.repository,
                        healthConnectSyncManager = container.healthConnectSyncManager,
                        reminderPreferences = container.reminderPreferences,
                        healthConnectBackgroundSyncScheduler = container.healthConnectBackgroundSyncScheduler
                    ) as T
                }
            }
    }
}
