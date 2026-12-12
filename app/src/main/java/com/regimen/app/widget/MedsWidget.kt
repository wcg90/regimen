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
import com.regimen.app.alarms.AlarmTimeCalculator
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.ui.meds.MedFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private data class WidgetMedGroupRow(
    val timeBlock: TimeBlock,
    val dueMinutes: Int,
    val pendingCount: Int,
    val isOverdue: Boolean,
    val medNamesSummary: String
)

private data class MedsWidgetSnapshot(
    val pendingGroups: List<WidgetMedGroupRow>,
    val totalTodayCount: Int,
    val takenTodayCount: Int
)

class MedsWidget : GlanceAppWidget() {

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
                MedsWidgetContent(snapshot = snapshot, showSingleCard = showSingleCard)
            }
        }
    }

    private suspend fun loadSnapshot(context: Context): MedsWidgetSnapshot {
        val db = (context.applicationContext as RegimenApplication).container.database
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val nowTime = LocalTime.now(zone)
        val nowMinutes = nowTime.hour * 60 + nowTime.minute
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val medsById = db.medicationDao().getAll()
            .filter { it.isActive && !it.isPrn }
            .associateBy { it.id }
        val schedules = db.medScheduleDao().getActiveSchedules()
        val todayLogsBySchedule = db.medLogDao().getAll()
            .filter { it.scheduleId != null && it.scheduledFor >= dayStart && it.scheduledFor < dayEnd }
            .associateBy { it.scheduleId!! }

        val todaySchedules = schedules.filter {
            it.medId in medsById && DaysOfWeekMask.contains(it.daysOfWeekMask, today.dayOfWeek)
        }

        val takenToday = todaySchedules.count { todayLogsBySchedule[it.id]?.status == MedLogStatus.TAKEN }

        // Only include schedules with NO log today (neither TAKEN nor SKIPPED).
        val pendingGroups = todaySchedules
            .filter { todayLogsBySchedule[it.id] == null }
            .groupBy { it.timeBlock }
            .entries
            .map { (block, blockSchedules) ->
                val earliestDue = blockSchedules.minOf { it.timeMinutes }
                val names = blockSchedules
                    .sortedBy { it.timeMinutes }
                    .mapNotNull { medsById[it.medId]?.name }
                    .distinct()
                val summary = when {
                    names.isEmpty() -> "${blockSchedules.size} due"
                    names.size <= 2 -> names.joinToString(", ")
                    else -> "${names[0]}, ${names[1]} +${names.size - 2}"
                }
                WidgetMedGroupRow(
                    timeBlock = block,
                    dueMinutes = earliestDue,
                    pendingCount = blockSchedules.size,
                    isOverdue = earliestDue <= nowMinutes,
                    medNamesSummary = summary
                )
            }
            .sortedWith(
                compareByDescending<WidgetMedGroupRow> { it.isOverdue }
                    .thenBy { it.dueMinutes }
                    .thenBy { it.timeBlock.sortOrder }
            )

        return MedsWidgetSnapshot(
            pendingGroups = pendingGroups,
            totalTodayCount = todaySchedules.size,
            takenTodayCount = takenToday
        )
    }

    @Composable
    private fun MedsWidgetContent(
        snapshot: MedsWidgetSnapshot,
        showSingleCard: Boolean
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.background)
                .cornerRadius(16.dp)
                .padding(10.dp)
        ) {
            if (snapshot.totalTodayCount == 0) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No doses scheduled today",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    )
                }
            } else if (snapshot.pendingGroups.isEmpty()) {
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
                        text = "${snapshot.takenTodayCount}/${snapshot.totalTodayCount} taken today",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    )
                }
            } else if (showSingleCard) {
                MedGroupRow(
                    group = snapshot.pendingGroups.first(),
                    moreCount = (snapshot.pendingGroups.size - 1).coerceAtLeast(0),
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
                        text = "Meds",
                        style = TextStyle(
                            color = GlanceTheme.colors.onBackground,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "${snapshot.takenTodayCount}/${snapshot.totalTodayCount}",
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.pendingGroups, itemId = { it.timeBlock.ordinal.toLong() }) { group ->
                        MedGroupRow(
                            group = group,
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
    private fun MedGroupRow(
        group: WidgetMedGroupRow,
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
                    text = "${group.timeBlock.displayName} (${group.pendingCount})",
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                )
                val timeLabel = MedFormatters.formatMinutesOfDay(group.dueMinutes)
                val baseSubtitle = if (group.isOverdue) {
                    "Overdue • $timeLabel • ${group.medNamesSummary}"
                } else {
                    "Due $timeLabel • ${group.medNamesSummary}"
                }
                val subtitle = if (moreCount > 0) {
                    "$baseSubtitle • +$moreCount more"
                } else {
                    baseSubtitle
                }
                Text(
                    text = subtitle,
                    maxLines = 1,
                    style = TextStyle(
                        color = if (group.isOverdue) {
                            GlanceTheme.colors.tertiary
                        } else {
                            GlanceTheme.colors.onSurfaceVariant
                        },
                        fontSize = 11.sp
                    )
                )
            }

            Spacer(GlanceModifier.width(6.dp))

            Button(
                text = if (group.pendingCount > 1) "Take All" else "Take",
                onClick = actionRunCallback<TakeAllBlockWidgetAction>(
                    actionParametersOf(
                        PARAM_TIME_BLOCK to group.timeBlock.name
                    )
                )
            )
        }
    }

    companion object {
        val PARAM_TIME_BLOCK = ActionParameters.Key<String>("time_block")
    }
}

class TakeAllBlockWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val blockName = parameters[MedsWidget.PARAM_TIME_BLOCK] ?: return
        val block = runCatching { TimeBlock.valueOf(blockName) }.getOrNull() ?: return
        val app = context.applicationContext as RegimenApplication
        val db = app.container.database

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val targets = withContext(Dispatchers.IO) {
            val resolvedIdsToday = db.medLogDao().getAll()
                .filter { it.scheduleId != null && it.scheduledFor >= dayStart && it.scheduledFor < dayEnd }
                .mapNotNull { it.scheduleId }
                .toSet()

            // Never mark explicitly SKIPPED doses as TAKEN via widget Take All.
            db.medScheduleDao().getActiveSchedules()
                .filter {
                    it.timeBlock == block &&
                        DaysOfWeekMask.contains(it.daysOfWeekMask, today.dayOfWeek) &&
                        it.id !in resolvedIdsToday
                }
                .map { schedule ->
                    val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                        date = today,
                        timeMinutes = schedule.timeMinutes,
                        zoneId = zone
                    )
                    schedule.id to scheduledFor
                }
        }

        if (targets.isNotEmpty()) {
            app.container.repository.takeAllForTimeBlock(targets)
        }
        RegimenWidgetUpdater.refreshAll(context)
    }
}

class MedsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MedsWidget()
}
