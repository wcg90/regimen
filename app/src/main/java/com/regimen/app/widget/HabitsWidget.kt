package com.regimen.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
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
    val unit: String?
)

private data class HabitsWidgetSnapshot(
    val habits: List<WidgetHabitRow>,
    val completedCount: Int
)

class HabitsWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = withContext(Dispatchers.IO) {
            loadSnapshot(context)
        }

        provideContent {
            RegimenGlanceTheme.Apply {
                HabitsWidgetContent(snapshot)
            }
        }
    }

    private suspend fun loadSnapshot(context: Context): HabitsWidgetSnapshot {
        val db = (context.applicationContext as RegimenApplication).container.database
        val todayEpochDay = LocalDate.now(ZoneId.systemDefault()).toEpochDay()

        val activeHabits = db.habitDao().getAll()
            .filter { !it.isArchived }
            .sortedWith(compareBy({ it.sortOrder }, { it.id }))
        val logsByHabit = db.habitLogDao().getAll()
            .filter { it.dateEpochDay == todayEpochDay }
            .associateBy { it.habitId }

        val rows = activeHabits.map { habit ->
            val log = logsByHabit[habit.id]
            WidgetHabitRow(
                habitId = habit.id,
                name = habit.name,
                type = habit.type,
                completed = log?.completed == true,
                currentValue = log?.value ?: 0.0,
                targetValue = (habit.targetValue ?: 1.0).coerceAtLeast(0.1),
                unit = habit.unit
            )
        }

        return HabitsWidgetSnapshot(
            habits = rows,
            completedCount = rows.count { it.completed }
        )
    }

    @Composable
    private fun HabitsWidgetContent(snapshot: HabitsWidgetSnapshot) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.background)
                .cornerRadius(16.dp)
                .padding(12.dp)
        ) {
            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Today's Habits",
                    style = TextStyle(
                        color = GlanceTheme.colors.onBackground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier.defaultWeight()
                )
                Text(
                    text = "${snapshot.completedCount}/${snapshot.habits.size}",
                    style = TextStyle(
                        color = GlanceTheme.colors.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
            }

            Spacer(GlanceModifier.height(8.dp))

            if (snapshot.habits.isEmpty()) {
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
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.habits, itemId = { it.habitId }) { habit ->
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .background(GlanceTheme.colors.surfaceVariant)
                                .cornerRadius(10.dp)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = GlanceModifier
                                    .defaultWeight()
                                    .clickable(actionStartActivity<MainActivity>())
                            ) {
                                Text(
                                    text = habit.name,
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
                                val detail = when (habit.type) {
                                    HabitType.YES_NO -> if (habit.completed) "Done" else "Pending"
                                    HabitType.NUMERIC -> {
                                        val unitSuffix = habit.unit?.let { " $it" }.orEmpty()
                                        "${MedFormatters.formatQuantity(habit.currentValue)} / ${MedFormatters.formatQuantity(habit.targetValue)}$unitSuffix"
                                    }
                                }
                                Text(
                                    text = detail,
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                )
                            }

                            Spacer(GlanceModifier.width(8.dp))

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
