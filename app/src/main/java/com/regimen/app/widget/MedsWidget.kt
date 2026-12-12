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
import com.regimen.app.alarms.AlarmTimeCalculator
import com.regimen.app.data.model.DaysOfWeekMask
import com.regimen.app.data.model.MedLogStatus
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.ui.meds.MedFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

private data class WidgetDoseRow(
    val scheduleId: Long,
    val medName: String,
    val dosage: String,
    val timeLabel: String,
    val scheduledFor: Long,
    val isLowSupply: Boolean
)

private data class MedsWidgetSnapshot(
    val activeBlock: TimeBlock?,
    val remainingDoses: List<WidgetDoseRow>,
    val totalTodayCount: Int,
    val takenTodayCount: Int
)

class MedsWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = withContext(Dispatchers.IO) {
            loadSnapshot(context)
        }

        provideContent {
            RegimenGlanceTheme.Apply {
                MedsWidgetContent(snapshot)
            }
        }
    }

    private suspend fun loadSnapshot(context: Context): MedsWidgetSnapshot {
        val db = (context.applicationContext as RegimenApplication).container.database
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val medsById = db.medicationDao().getAll().associateBy { it.id }
        val schedules = db.medScheduleDao().getActiveSchedules()
        val todayLogsBySchedule = db.medLogDao().getAll()
            .filter { it.scheduleId != null && it.scheduledFor >= dayStart && it.scheduledFor < dayEnd }
            .associateBy { it.scheduleId!! }

        val todayItems = schedules
            .filter { DaysOfWeekMask.contains(it.daysOfWeekMask, today.dayOfWeek) }
            .mapNotNull { schedule ->
                val med = medsById[schedule.medId] ?: return@mapNotNull null
                val log = todayLogsBySchedule[schedule.id]
                val scheduledFor = AlarmTimeCalculator.scheduledForDateMillis(
                    date = today,
                    timeMinutes = schedule.timeMinutes,
                    zoneId = zone
                )
                Triple(schedule, med, log to scheduledFor)
            }

        val takenToday = todayItems.count { it.third.first?.status == MedLogStatus.TAKEN }
        val pendingByBlock = todayItems
            .filter { it.third.first == null }
            .groupBy { it.first.timeBlock }

        val activeBlock = TimeBlock.entries
            .sortedBy { it.sortOrder }
            .firstOrNull { block -> !pendingByBlock[block].isNullOrEmpty() }

        val rows = if (activeBlock != null) {
            pendingByBlock[activeBlock].orEmpty()
                .sortedBy { it.first.timeMinutes }
                .map { (schedule, med, pair) ->
                    WidgetDoseRow(
                        scheduleId = schedule.id,
                        medName = med.name,
                        dosage = med.formattedDosage(),
                        timeLabel = MedFormatters.formatMinutesOfDay(schedule.timeMinutes),
                        scheduledFor = pair.second,
                        isLowSupply = med.isLowSupply()
                    )
                }
        } else {
            emptyList()
        }

        return MedsWidgetSnapshot(
            activeBlock = activeBlock,
            remainingDoses = rows,
            totalTodayCount = todayItems.size,
            takenTodayCount = takenToday
        )
    }

    @Composable
    private fun MedsWidgetContent(snapshot: MedsWidgetSnapshot) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.background)
                .cornerRadius(16.dp)
                .padding(12.dp)
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .clickable(actionStartActivity<MainActivity>())
                ) {
                    Text(
                        text = snapshot.activeBlock?.displayName ?: "Today's Meds",
                        style = TextStyle(
                            color = GlanceTheme.colors.onBackground,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "${snapshot.takenTodayCount}/${snapshot.totalTodayCount} taken today",
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    )
                }

                if (snapshot.activeBlock != null && snapshot.remainingDoses.isNotEmpty()) {
                    Button(
                        text = "Take All",
                        onClick = actionRunCallback<TakeAllBlockWidgetAction>(
                            actionParametersOf(
                                PARAM_TIME_BLOCK to snapshot.activeBlock.name
                            )
                        )
                    )
                }
            }

            Spacer(GlanceModifier.height(8.dp))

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
            } else if (snapshot.remainingDoses.isEmpty()) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "All caught up for today",
                        style = TextStyle(
                            color = GlanceTheme.colors.primary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }
            } else {
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(snapshot.remainingDoses, itemId = { it.scheduleId }) { dose ->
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
                                    text = if (dose.dosage.isNotEmpty()) {
                                        "${dose.medName} • ${dose.dosage}"
                                    } else {
                                        dose.medName
                                    },
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                                val subtitle = if (dose.isLowSupply) {
                                    "${dose.timeLabel} • Low supply"
                                } else {
                                    dose.timeLabel
                                }
                                Text(
                                    text = subtitle,
                                    style = TextStyle(
                                        color = if (dose.isLowSupply) {
                                            GlanceTheme.colors.tertiary
                                        } else {
                                            GlanceTheme.colors.onSurfaceVariant
                                        },
                                        fontSize = 11.sp
                                    )
                                )
                            }

                            Spacer(GlanceModifier.width(8.dp))

                            Button(
                                text = "Take",
                                onClick = actionRunCallback<TakeDoseWidgetAction>(
                                    actionParametersOf(
                                        PARAM_SCHEDULE_ID to dose.scheduleId,
                                        PARAM_SCHEDULED_FOR to dose.scheduledFor
                                    )
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        val PARAM_SCHEDULE_ID = ActionParameters.Key<Long>("schedule_id")
        val PARAM_SCHEDULED_FOR = ActionParameters.Key<Long>("scheduled_for")
        val PARAM_TIME_BLOCK = ActionParameters.Key<String>("time_block")
    }
}

class TakeDoseWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val scheduleId = parameters[MedsWidget.PARAM_SCHEDULE_ID] ?: return
        val scheduledFor = parameters[MedsWidget.PARAM_SCHEDULED_FOR] ?: return
        val app = context.applicationContext as RegimenApplication
        app.container.repository.markScheduledDoseTaken(
            scheduleId = scheduleId,
            scheduledFor = scheduledFor
        )
        RegimenWidgetUpdater.refreshAll(context)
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

        val targets = withContext(Dispatchers.IO) {
            db.medScheduleDao().getActiveSchedules()
                .filter {
                    it.timeBlock == block &&
                        DaysOfWeekMask.contains(it.daysOfWeekMask, today.dayOfWeek)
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
