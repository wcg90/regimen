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
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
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
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

class NextUpWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            DpSize(110.dp, 56.dp),  // 2x1 single-item
            DpSize(210.dp, 56.dp),  // 3x1 single-item
            DpSize(210.dp, 130.dp)  // 3x2+ expanded scrollable list
        )
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val queue = withContext(Dispatchers.IO) {
            loadQueue(context)
        }

        provideContent {
            RegimenGlanceTheme.Apply {
                val size = LocalSize.current
                val showSingleCard = size.height < 120.dp
                NextUpContent(
                    queue = queue,
                    showSingleCard = showSingleCard
                )
            }
        }
    }

    private suspend fun loadQueue(context: Context): List<NextUpItem> {
        val db = (context.applicationContext as RegimenApplication).container.database
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val nowTime = LocalTime.now(zone)
        val nowMinutes = nowTime.hour * 60 + nowTime.minute

        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val weekStartEpochDay = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()
        val todayEpochDay = today.toEpochDay()

        val medications = db.medicationDao().getAll()
        val schedules = db.medScheduleDao().getActiveSchedules()
        val todayMedLogs = db.medLogDao().getAll()
            .filter { it.scheduleId != null && it.scheduledFor >= dayStart && it.scheduledFor < dayEnd }

        val habits = db.habitDao().getAll()
        val allRecentHabitLogs = db.habitLogDao().getAll()
            .filter { it.dateEpochDay >= weekStartEpochDay }
        val todayHabitLogs = allRecentHabitLogs
            .filter { it.dateEpochDay == todayEpochDay }

        return NextUpQueueBuilder.buildQueue(
            medications = medications,
            schedules = schedules,
            todayMedLogs = todayMedLogs,
            habits = habits,
            todayHabitLogs = todayHabitLogs,
            allRecentHabitLogs = allRecentHabitLogs,
            today = today,
            nowMinutes = nowMinutes
        )
    }

    @Composable
    private fun NextUpContent(
        queue: List<NextUpItem>,
        showSingleCard: Boolean
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.background)
                .cornerRadius(16.dp)
                .padding(10.dp)
        ) {
            if (queue.isEmpty()) {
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
                        text = "No meds or habits due",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    )
                }
            } else if (showSingleCard) {
                NextUpRow(
                    item = queue.first(),
                    moreCount = (queue.size - 1).coerceAtLeast(0),
                    modifier = GlanceModifier.fillMaxSize()
                )
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(queue, itemId = { it.stableId }) { item ->
                        NextUpRow(
                            item = item,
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
    private fun NextUpRow(
        item: NextUpItem,
        moreCount: Int = 0,
        modifier: ModifierAlias = GlanceModifier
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
                val title = when (item) {
                    is NextUpItem.MedGroup -> "${item.timeBlock.displayName} Meds (${item.pendingCount})"
                    is NextUpItem.HabitTask -> item.name
                }
                Text(
                    text = title,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                val subtitle = buildString {
                    val base = when (item) {
                        is NextUpItem.MedGroup -> {
                            val timeText = MedFormatters.formatMinutesOfDay(item.dueMinutes)
                            if (item.isOverdue) "Overdue • $timeText" else "Due $timeText"
                        }
                        is NextUpItem.HabitTask -> {
                            val timePrefix = item.dueMinutes?.let { minutes ->
                                val t = MedFormatters.formatMinutesOfDay(minutes)
                                if (item.isOverdue) "Overdue • $t" else "Due $t"
                            }
                            val progressSuffix = if (item.type == HabitType.NUMERIC) {
                                val unitPart = item.unit?.let { " $it" }.orEmpty()
                                "${MedFormatters.formatQuantity(item.currentValue)}/${MedFormatters.formatQuantity(item.targetValue)}$unitPart"
                            } else {
                                null
                            }
                            listOfNotNull(timePrefix, progressSuffix).joinToString(" • ")
                                .ifEmpty { "Habit" }
                        }
                    }
                    append(base)
                    if (moreCount > 0) {
                        append(" • +$moreCount more")
                    }
                }
                Text(
                    text = subtitle,
                    maxLines = 1,
                    style = TextStyle(
                        color = if (item.isOverdue) {
                            GlanceTheme.colors.tertiary
                        } else {
                            GlanceTheme.colors.onSurfaceVariant
                        },
                        fontSize = 11.sp
                    )
                )
            }

            Spacer(GlanceModifier.width(6.dp))

            when (item) {
                is NextUpItem.MedGroup -> {
                    Button(
                        text = if (item.pendingCount > 1) "Take All" else "Take",
                        onClick = actionRunCallback<TakeAllBlockWidgetAction>(
                            actionParametersOf(
                                MedsWidget.PARAM_TIME_BLOCK to item.timeBlock.name
                            )
                        )
                    )
                }
                is NextUpItem.HabitTask -> {
                    when (item.type) {
                        HabitType.YES_NO -> {
                            Button(
                                text = "Done",
                                onClick = actionRunCallback<ToggleHabitWidgetAction>(
                                    actionParametersOf(
                                        HabitsWidget.PARAM_HABIT_ID to item.habitId
                                    )
                                )
                            )
                        }
                        HabitType.NUMERIC -> {
                            Button(
                                text = "+1",
                                onClick = actionRunCallback<IncrementHabitWidgetAction>(
                                    actionParametersOf(
                                        HabitsWidget.PARAM_HABIT_ID to item.habitId,
                                        HabitsWidget.PARAM_CURRENT_VALUE to item.currentValue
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

private typealias ModifierAlias = GlanceModifier

class NextUpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextUpWidget()
}
