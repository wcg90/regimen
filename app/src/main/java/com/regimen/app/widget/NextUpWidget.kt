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
import androidx.glance.action.actionParametersOf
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
        val app = context.applicationContext as RegimenApplication
        val themeSettings = app.container.themePreferences.settings.value
        val queue = withContext(Dispatchers.IO) {
            loadQueue(context)
        }

        provideContent {
            RegimenGlanceTheme.Apply(themeSettings) {
                val size = LocalSize.current
                val showSingleCard = size.height < 120.dp
                val isCompactWidth = size.width < 160.dp
                NextUpContent(
                    queue = queue,
                    showSingleCard = showSingleCard,
                    isCompactWidth = isCompactWidth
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
    internal fun NextUpContent(
        queue: List<NextUpItem>,
        showSingleCard: Boolean,
        isCompactWidth: Boolean,
        openActionOverride: Action? = null
    ) {
        if (queue.isEmpty()) {
            val openMedsAction = openActionOverride
                ?: openTabAction(LocalContext.current, RegimenDestination.MEDS.route)
            Box(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(14.dp)
            ) {
                WidgetEmptyState(
                    title = "All caught up",
                    subtitle = "No meds or habits due",
                    onClick = openMedsAction
                )
            }
        } else if (showSingleCard) {
            NextUpRow(
                item = queue.first(),
                moreCount = (queue.size - 1).coerceAtLeast(0),
                isSingleCard = true,
                isCompactWidth = isCompactWidth,
                modifier = GlanceModifier.regimenWidgetSurface(),
                openActionOverride = openActionOverride
            )
        } else {
            Column(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(12.dp)
            ) {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(queue, itemId = { it.stableId }) { item ->
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            NextUpRow(
                                item = item,
                                isSingleCard = false,
                                isCompactWidth = isCompactWidth,
                                modifier = GlanceModifier.fillMaxWidth(),
                                openActionOverride = openActionOverride
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun NextUpRow(
        item: NextUpItem,
        moreCount: Int = 0,
        isSingleCard: Boolean,
        isCompactWidth: Boolean,
        modifier: GlanceModifier = GlanceModifier,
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
                .background(GlanceTheme.colors.surfaceVariant)
                .cornerRadius(16.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        }
        val targetRoute = when (item) {
            is NextUpItem.MedGroup -> RegimenDestination.MEDS.route
            is NextUpItem.HabitTask -> RegimenDestination.HABITS.route
        }
        val openItemAction = openActionOverride
            ?: openTabAction(LocalContext.current, targetRoute)
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openItemAction)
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
                val baseSubtitle = when (item) {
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
                Text(
                    text = baseSubtitle,
                    maxLines = 1,
                    style = TextStyle(
                        color = if (item.isOverdue) {
                            GlanceTheme.colors.tertiary
                        } else {
                            GlanceTheme.colors.onSurfaceVariant
                        },
                        fontSize = when {
                            isSingleCard && isCompactWidth -> 11.sp
                            isSingleCard -> 12.sp
                            else -> 11.sp
                        },
                        fontWeight = if (isSingleCard) FontWeight.Medium else FontWeight.Normal
                    )
                )
                if (isSingleCard && moreCount > 0) {
                    Text(
                        text = "+$moreCount more",
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = if (isCompactWidth) 10.sp else 11.sp,
                            fontWeight = FontWeight.Normal
                        )
                    )
                }
            }

            Spacer(GlanceModifier.width(if (isSingleCard && !isCompactWidth) 10.dp else 6.dp))

            val compactButton = !isSingleCard || isCompactWidth
            when (item) {
                is NextUpItem.MedGroup -> {
                    WidgetActionButton(
                        text = if (item.pendingCount > 1) "Take All" else "Take",
                        onClick = actionRunCallback<TakeAllBlockWidgetAction>(
                            actionParametersOf(
                                MedsWidget.PARAM_TIME_BLOCK to item.timeBlock.name
                            )
                        ),
                        compact = compactButton
                    )
                }
                is NextUpItem.HabitTask -> {
                    when (item.type) {
                        HabitType.YES_NO -> {
                            WidgetActionButton(
                                text = "Done",
                                onClick = actionRunCallback<ToggleHabitWidgetAction>(
                                    actionParametersOf(
                                        HabitsWidget.PARAM_HABIT_ID to item.habitId
                                    )
                                ),
                                compact = compactButton
                            )
                        }
                        HabitType.NUMERIC -> {
                            WidgetActionButton(
                                text = "+1",
                                onClick = actionRunCallback<IncrementHabitWidgetAction>(
                                    actionParametersOf(
                                        HabitsWidget.PARAM_HABIT_ID to item.habitId,
                                        HabitsWidget.PARAM_CURRENT_VALUE to item.currentValue
                                    )
                                ),
                                isCircular = true,
                                compact = compactButton
                            )
                        }
                    }
                }
            }
        }
    }
}

class NextUpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextUpWidget()
}
