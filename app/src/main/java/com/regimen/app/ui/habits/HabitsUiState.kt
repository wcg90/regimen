package com.regimen.app.ui.habits

import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.HabitLog
import com.regimen.app.data.model.HabitLogSource
import com.regimen.app.data.model.HealthConnectMetric
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.domain.HabitStats
import com.regimen.app.healthconnect.HabitSyncIssue
import java.time.LocalDate

data class HabitItemUi(
    val habit: Habit,
    val todayLog: HabitLog?,
    val stats: HabitStats,
    val logsByEpochDay: Map<Long, HabitLog> = emptyMap(),
    val syncIssue: HabitSyncIssue? = null
) {
    val isCompletedToday: Boolean get() = todayLog?.completed == true
    val isSkippedToday: Boolean get() = todayLog?.skipped == true
    val isResolvedToday: Boolean get() = isCompletedToday || isSkippedToday
    val todayValue: Double get() = todayLog?.value ?: 0.0
    val isFromHealthConnectToday: Boolean get() = todayLog?.source == HabitLogSource.HEALTH_CONNECT
}

data class HabitTimeBlockGroup(
    val timeBlock: TimeBlock?,
    val habits: List<HabitItemUi>
) {
    val displayName: String get() = timeBlock?.displayName ?: "Anytime"
    val completedCount: Int get() = habits.count { it.isCompletedToday }
    val skippedCount: Int get() = habits.count { it.isSkippedToday }
    val pendingCount: Int get() = habits.count { !it.isResolvedToday }
    val isAllResolved: Boolean get() = pendingCount == 0
    val stableKey: String get() = timeBlock?.name ?: "ANYTIME"
}

data class HabitsUiState(
    val dateLabel: String = "",
    val selectedDate: LocalDate = LocalDate.now(),
    val todayDate: LocalDate = LocalDate.now(),
    val activeHabits: List<HabitItemUi> = emptyList(),
    val timeBlockGroups: List<HabitTimeBlockGroup> = emptyList(),
    val archivedHabits: List<Habit> = emptyList(),
    val allRecentLogs: List<HabitLog> = emptyList(),
    val completedTodayCount: Int = 0,
    val skippedTodayCount: Int = 0,
    val totalActiveCount: Int = 0,
    val isHealthConnectSupported: Boolean = false,
    val hasHealthConnectPermissions: Boolean = false,
    val hasLinkedHealthConnectHabits: Boolean = false,
    val missingHealthConnectMetrics: List<HealthConnectMetric> = emptyList(),
    val isSyncingHealthConnect: Boolean = false,
    val healthConnectStatusMessage: String? = null
) {
    val isViewingToday: Boolean get() = selectedDate == todayDate
}
