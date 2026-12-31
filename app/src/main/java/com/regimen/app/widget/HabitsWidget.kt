package com.regimen.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.regimen.app.MainActivity
import com.regimen.app.RegimenApplication
import com.regimen.app.data.model.HabitType
import com.regimen.app.ui.meds.MedFormatters
import com.regimen.app.ui.navigation.RegimenDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

internal data class WidgetHabitRow(
    val habitId: Long,
    val name: String,
    val type: HabitType,
    val completed: Boolean,
    val currentValue: Double,
    val targetValue: Double,
    val unit: String?,
    val reminderTimeMinutes: Int?
)

internal data class HabitsWidgetSnapshot(
    val habits: List<WidgetHabitRow>,
    val completedCount: Int,
    val totalActiveCount: Int
)

class HabitsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(110.dp, 56.dp),
            DpSize(210.dp, 56.dp),
            DpSize(210.dp, 130.dp)
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as RegimenApplication
        val themeSettings = app.container.themePreferences.settings.value
        val snapshot = withContext(Dispatchers.IO) {
            loadSnapshot(context)
        }

        provideContent {
            RegimenGlanceTheme.Apply(themeSettings) {
                val size = LocalSize.current
                val showSingleCard = size.height < 120.dp
                val isCompactWidth = size.width < 160.dp
                HabitsWidgetContent(
                    snapshot = snapshot,
                    showSingleCard = showSingleCard,
                    isCompactWidth = isCompactWidth
                )
            }
        }
    }

    private suspend fun loadSnapshot(context: Context): HabitsWidgetSnapshot {
        val db = (context.applicationContext as RegimenApplication).container.database
        val todayEpochDay = LocalDate.now(ZoneId.systemDefault()).toEpochDay()

        val activeHabits = db.habitDao().getAll()
            .filter { !it.isArchived }
        val logsByHabit = db.habitLogDao().getAll()
            .filter { it.dateEpochDay == todayEpochDay }
            .associateBy { it.habitId }

        val rows = activeHabits
            .filter { logsByHabit[it.id]?.skipped != true }
            .map { habit ->
                val log = logsByHabit[habit.id]
                WidgetHabitRow(
                    habitId = habit.id,
                    name = habit.name,
                    type = habit.type,
                    completed = log?.completed == true,
                    currentValue = log?.value ?: 0.0,
                    targetValue = (habit.targetValue ?: 1.0).coerceAtLeast(0.1),
                    unit = habit.unit,
                    reminderTimeMinutes = habit.reminderTimeMinutes
                ) to habit.sortOrder
            }
            .sortedWith(
                compareBy<Pair<WidgetHabitRow, Int>> { it.first.completed }
                    .thenBy { it.first.reminderTimeMinutes ?: Int.MAX_VALUE }
                    .thenBy { it.second }
                    .thenBy { it.first.habitId }
            )
            .map { it.first }

        return HabitsWidgetSnapshot(
            habits = rows,
            completedCount = rows.count { it.completed },
            totalActiveCount = activeHabits.size
        )
    }

    @Composable
    internal fun HabitsWidgetContent(
        snapshot: HabitsWidgetSnapshot,
        showSingleCard: Boolean,
        isCompactWidth: Boolean,
        openActionOverride: Action? = null
    ) {
        val openHabitsAction = openActionOverride
            ?: openTabAction(LocalContext.current, RegimenDestination.HABITS.route)
        if (snapshot.totalActiveCount == 0) {
            Box(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(14.dp)
            ) {
                WidgetEmptyState(
                    title = "No active habits",
                    onClick = openHabitsAction
                )
            }
        } else if (snapshot.habits.isEmpty() || (showSingleCard && snapshot.habits.none { !it.completed })) {
            Box(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(14.dp)
            ) {
                WidgetEmptyState(
                    title = "All caught up",
                    subtitle = if (snapshot.habits.isEmpty()) {
                        "All habits skipped today"
                    } else {
                        "${snapshot.completedCount}/${snapshot.habits.size} done today"
                    },
                    onClick = openHabitsAction
                )
            }
        } else if (showSingleCard) {
            val pendingHabits = snapshot.habits.filter { !it.completed }
            val nextHabit = pendingHabits.first()
            HabitRow(
                habit = nextHabit,
                moreCount = (pendingHabits.size - 1).coerceAtLeast(0),
                isSingleCard = true,
                isCompactWidth = isCompactWidth,
                modifier = GlanceModifier.regimenWidgetSurface(),
                openActionOverride = openHabitsAction
            )
        } else {
            Column(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(12.dp)
            ) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(openHabitsAction),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Habits",
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "${snapshot.completedCount}/${snapshot.habits.size}",
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.habits, itemId = { it.habitId }) { habit ->
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            HabitRow(
                                habit = habit,
                                isSingleCard = false,
                                isCompactWidth = isCompactWidth,
                                modifier = GlanceModifier.fillMaxWidth(),
                                openActionOverride = openHabitsAction
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun HabitRow(
        habit: WidgetHabitRow,
        moreCount: Int = 0,
        isSingleCard: Boolean,
        isCompactWidth: Boolean,
        modifier: GlanceModifier,
        openActionOverride: Action? = null
    ) {
        val rowModifier = if (isSingleCard) {
            modifier.padding(
                start = if (isCompactWidth) 10.dp else 18.dp,
                end = if (isCompactWidth) 10.dp else 12.dp,
                top = 12.dp,
                bottom = 12.dp
            )
        } else {
            modifier
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(16.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        }
        val openHabitsAction = openActionOverride
            ?: openTabAction(LocalContext.current, RegimenDestination.HABITS.route)
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openHabitsAction)
            ) {
                val titleColor = when {
                    isSingleCard -> GlanceTheme.colors.onPrimaryContainer
                    habit.completed -> GlanceTheme.colors.primary
                    else -> GlanceTheme.colors.onSurface
                }
                Text(
                    text = habit.name,
                    maxLines = 1,
                    style = TextStyle(
                        color = titleColor,
                        fontSize = when {
                            isSingleCard && isCompactWidth -> 13.sp
                            isSingleCard -> 15.sp
                            else -> 14.sp
                        },
                        fontWeight = if (isSingleCard) FontWeight.Bold else FontWeight.Medium
                    )
                )
                if (isSingleCard) {
                    Spacer(GlanceModifier.height(2.dp))
                }
                val statusPart = when (habit.type) {
                    HabitType.YES_NO -> if (habit.completed) "Done" else "Pending"
                    HabitType.NUMERIC -> {
                        val unitSuffix = habit.unit?.let { " $it" }.orEmpty()
                        "${MedFormatters.formatQuantity(habit.currentValue)}/${MedFormatters.formatQuantity(habit.targetValue)}$unitSuffix"
                    }
                }
                val baseDetail = habit.reminderTimeMinutes?.let {
                    "${MedFormatters.formatMinutesOfDay(it)} • $statusPart"
                } ?: statusPart
                val detail = if (moreCount > 0) "$baseDetail • +$moreCount more" else baseDetail
                Text(
                    text = detail,
                    maxLines = if (isSingleCard) 2 else 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = when {
                            isSingleCard && isCompactWidth -> 11.sp
                            isSingleCard -> 12.sp
                            else -> 11.sp
                        },
                        fontWeight = if (isSingleCard) FontWeight.Medium else FontWeight.Normal
                    )
                )
            }

            Spacer(GlanceModifier.width(if (isSingleCard && !isCompactWidth) 10.dp else 6.dp))

            val compactButton = !isSingleCard || isCompactWidth
            when (habit.type) {
                HabitType.YES_NO -> {
                    WidgetActionButton(
                        text = if (habit.completed) "Undo" else "Done",
                        onClick = actionRunCallback<ToggleHabitWidgetAction>(
                            actionParametersOf(PARAM_HABIT_ID to habit.habitId)
                        ),
                        isSecondary = habit.completed,
                        compact = compactButton
                    )
                }
                HabitType.NUMERIC -> {
                    WidgetActionButton(
                        text = "+1",
                        onClick = actionRunCallback<IncrementHabitWidgetAction>(
                            actionParametersOf(
                                PARAM_HABIT_ID to habit.habitId,
                                PARAM_CURRENT_VALUE to habit.currentValue
                            )
                        ),
                        isCircular = true,
                        compact = compactButton
                    )
                }
            }
        }
    }

    companion object {
        val PARAM_HABIT_ID = ActionParameters.Key<Long>("habit_id")
        val PARAM_CURRENT_VALUE = ActionParameters.Key<Double>("current_value")
    }
}

class ToggleHabitWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val habitId = parameters[HabitsWidget.PARAM_HABIT_ID] ?: return
        val app = context.applicationContext as RegimenApplication
        app.container.repository.toggleYesNoHabit(
            habitId = habitId,
            dateEpochDay = LocalDate.now(ZoneId.systemDefault()).toEpochDay()
        )
        RegimenWidgetUpdater.refreshAll(context)
    }
}

class IncrementHabitWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val habitId = parameters[HabitsWidget.PARAM_HABIT_ID] ?: return
        val currentValue = parameters[HabitsWidget.PARAM_CURRENT_VALUE] ?: 0.0
        val app = context.applicationContext as RegimenApplication
        app.container.repository.updateNumericHabitValue(
            habitId = habitId,
            dateEpochDay = LocalDate.now(ZoneId.systemDefault()).toEpochDay(),
            newValue = currentValue + 1.0
        )
        RegimenWidgetUpdater.refreshAll(context)
    }
}

class HabitsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitsWidget()
}
