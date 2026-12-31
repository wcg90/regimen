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
import com.regimen.app.alarms.AlarmTimeCalculator
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.ui.meds.MedFormatters
import com.regimen.app.ui.navigation.RegimenDestination
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

internal data class WidgetMedGroupRow(
    val timeBlock: TimeBlock,
    val dueMinutes: Int,
    val pendingCount: Int,
    val isOverdue: Boolean,
    val medNamesSummary: String
)

internal data class MedsWidgetSnapshot(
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
                MedsWidgetContent(
                    snapshot = snapshot,
                    showSingleCard = showSingleCard,
                    isCompactWidth = isCompactWidth
                )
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
    internal fun MedsWidgetContent(
        snapshot: MedsWidgetSnapshot,
        showSingleCard: Boolean,
        isCompactWidth: Boolean,
        openActionOverride: Action? = null
    ) {
        val openMedsAction = openActionOverride
            ?: openTabAction(LocalContext.current, RegimenDestination.MEDS.route)
        if (snapshot.totalTodayCount == 0) {
            Box(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(14.dp)
            ) {
                WidgetEmptyState(
                    title = "No doses scheduled today",
                    onClick = openMedsAction
                )
            }
        } else if (snapshot.pendingGroups.isEmpty()) {
            Box(
                modifier = GlanceModifier
                    .regimenWidgetSurface()
                    .padding(14.dp)
            ) {
                WidgetEmptyState(
                    title = "All caught up",
                    subtitle = "${snapshot.takenTodayCount}/${snapshot.totalTodayCount} taken today",
                    onClick = openMedsAction
                )
            }
        } else if (showSingleCard) {
            MedGroupRow(
                group = snapshot.pendingGroups.first(),
                moreCount = (snapshot.pendingGroups.size - 1).coerceAtLeast(0),
                isSingleCard = true,
                isCompactWidth = isCompactWidth,
                modifier = GlanceModifier.regimenWidgetSurface(),
                openActionOverride = openMedsAction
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
                        .clickable(openMedsAction),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Meds",
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "${snapshot.takenTodayCount}/${snapshot.totalTodayCount}",
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
                Spacer(GlanceModifier.height(6.dp))
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.pendingGroups, itemId = { it.timeBlock.ordinal.toLong() }) { group ->
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            MedGroupRow(
                                group = group,
                                isSingleCard = false,
                                isCompactWidth = isCompactWidth,
                                modifier = GlanceModifier.fillMaxWidth(),
                                openActionOverride = openMedsAction
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MedGroupRow(
        group: WidgetMedGroupRow,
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
        val openMedsAction = openActionOverride
            ?: openTabAction(LocalContext.current, RegimenDestination.MEDS.route)
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(openMedsAction)
            ) {
                Text(
                    text = "${group.timeBlock.displayName} (${group.pendingCount})",
                    maxLines = 1,
                    style = TextStyle(
                        color = if (isSingleCard) {
                            GlanceTheme.colors.onPrimaryContainer
                        } else {
                            GlanceTheme.colors.onSurface
                        },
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
                    maxLines = if (isSingleCard) 2 else 1,
                    style = TextStyle(
                        color = if (group.isOverdue) {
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
            }

            Spacer(GlanceModifier.width(if (isSingleCard && !isCompactWidth) 10.dp else 6.dp))

            WidgetActionButton(
                text = if (group.pendingCount > 1) "Take All" else "Take",
                onClick = actionRunCallback<TakeAllBlockWidgetAction>(
                    actionParametersOf(
                        PARAM_TIME_BLOCK to group.timeBlock.name
                    )
                ),
                compact = !isSingleCard || isCompactWidth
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
