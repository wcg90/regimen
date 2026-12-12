package com.regimen.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

private data class WidgetHabitRow(
    val habitId: Long,
    val name: String,
    val type: HabitType,
    val completed: Boolean,
    val currentValue: Double,
    val targetValue: Double,
    val unit: String?,
    val reminderTimeMinutes: Int?
)

private data class HabitsWidgetSnapshot(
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
        val snapshot = withContext(Dispatchers.IO) {
            loadSnapshot(context)
        }

        provideContent {
            RegimenGlanceTheme.Apply {
                val size = LocalSize.current
                val showSingleCard = size.height < 120.dp
                HabitsWidgetContent(snapshot = snapshot, showSingleCard = showSingleCard)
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
    private fun HabitsWidgetContent(
        snapshot: HabitsWidgetSnapshot,
        showSingleCard: Boolean
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.background)
                .cornerRadius(16.dp)
                .padding(10.dp)
        ) {
            if (snapshot.totalActiveCount == 0) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No active habits",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    )
                }
            } else if (snapshot.habits.isEmpty() || (showSingleCard && snapshot.habits.none { !it.completed })) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "All caught up",
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = if (snapshot.habits.isEmpty()) {
                            "All habits skipped today"
                        } else {
                            "${snapshot.completedCount}/${snapshot.habits.size} done today"
                        },
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    )
                }
            } else if (showSingleCard) {
                val pendingHabits = snapshot.habits.filter { !it.completed }
                val nextHabit = pendingHabits.first()
                HabitRow(
                    habit = nextHabit,
                    moreCount = (pendingHabits.size - 1).coerceAtLeast(0),
                    modifier = GlanceModifier.fillMaxSize()
                )
            } else {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Habits",
                        style = TextStyle(
                            color = GlanceTheme.colors.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "${snapshot.completedCount}/${snapshot.habits.size}",
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.habits, itemId = { it.habitId }) { habit ->
                        HabitRow(
                            habit = habit,
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun HabitRow(
        habit: WidgetHabitRow,
        moreCount: Int = 0,
        modifier: GlanceModifier
    ) {
        Row(
            modifier = modifier
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(12.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity<MainActivity>())
            ) {
                Text(
                    text = habit.name,
                    maxLines = 1,
                    style = TextStyle(
                        color = if (habit.completed) {
                            GlanceTheme.colors.primary
                        } else {
                            GlanceTheme.colors.onSurface
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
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
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                )
            }

            Spacer(GlanceModifier.width(6.dp))

            when (habit.type) {
                HabitType.YES_NO -> {
                    Button(
                        text = if (habit.completed) "Undo" else "Done",
                        onClick = actionRunCallback<ToggleHabitWidgetAction>(
                            actionParametersOf(PARAM_HABIT_ID to habit.habitId)
                        )
                    )
                }
                HabitType.NUMERIC -> {
                    Button(
                        text = "+1",
                        onClick = actionRunCallback<IncrementHabitWidgetAction>(
                            actionParametersOf(
                                PARAM_HABIT_ID to habit.habitId,
                                PARAM_CURRENT_VALUE to habit.currentValue
                            )
                        )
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
